package org.lineageos.china;

import android.content.Context;
import android.util.Log;
import android.os.Handler;
import android.os.Looper;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.SharedPreferences;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArraySet;
import java.util.zip.GZIPInputStream;

/** Best effort online holiday refresh. Embedded reviewed data remains the offline fallback. */
public final class ChinaHolidaySync {
    private static final String TAG = "ChinaHolidaySync";
    private static final String BLOG = "https://ying-zhang.cn/jiejiari/";
    private static final String APPLE = "https://calendars.icloud.com/holidays/cn_zh.ics";
    private static final String MIUI = "https://api.comm.miui.com/holiday/holiday.jsp";
    private static boolean initialized;
    private static boolean refreshing;
    private static long lastAttempt;
    private static long lastManualAttempt;
    public enum RefreshResult { SUCCESS, FAILED, THROTTLED }
    private static final java.util.List<java.util.function.Consumer<RefreshResult>> manualCompletions = new java.util.ArrayList<>();
    private static final String CACHE = "annualV2";
    private static final long INTERVAL = 12 * 60 * 60 * 1000L;
    private static java.util.function.Consumer<Runnable> publisher = Runnable::run;
    private static final java.util.List<Runnable> completions = new java.util.ArrayList<>();
    public static synchronized void setPublisher(java.util.function.Consumer<Runnable> callback) { publisher = callback; }
    private static final Set<Runnable> listeners = new CopyOnWriteArraySet<>();

    public static void addListener(Runnable listener) { listeners.add(listener); }
    public static void removeListener(Runnable listener) { listeners.remove(listener); }
    private ChinaHolidaySync() {}

    private static SharedPreferences prefs(Context context) {
        return context.createDeviceProtectedStorageContext()
                .getSharedPreferences("china_holidays_v1", Context.MODE_PRIVATE);
    }

    public static synchronized void initialize(Context context) {
        if (initialized) return;
        try {
            JSONObject cache = new JSONObject(prefs(context).getString(CACHE, "{}"));
            Map<Integer, Map<LocalDate, ChinaHolidayData.DayInfo>> years = new HashMap<>();
            java.util.Iterator<String> keys = cache.keys();
            while (keys.hasNext()) {
                String key = keys.next();
                try {
                    int year = Integer.parseInt(key);
                    JSONObject record = cache.getJSONObject(key);
                    if (!ChinaHolidayPolicy.cacheMatches(year, record.getString("embeddedRules"),
                            record.getLong("fetchedAt"), System.currentTimeMillis())) continue;
                    String source = record.getString("source");
                    if (!("blog".equals(source) || "apple".equals(source) || "miui".equals(source))) continue;
                    Map<LocalDate, ChinaHolidayData.DayInfo> days = new HashMap<>();
                    JSONArray rows = record.getJSONArray("days");
                    for (int i = 0; i < rows.length(); i++) {
                        JSONObject row = rows.getJSONObject(i);
                        LocalDate date = LocalDate.parse(row.getString("date"));
                        if (days.containsKey(date)) throw new IllegalArgumentException("Duplicate date");
                        days.put(date, ChinaHolidayData.of(row.getString("name"), row.getBoolean("off")));
                    }
                    boolean complete = "blog".equals(source) && record.optBoolean("complete");
                    applyKnownNames(days);
                    if (ChinaHolidayPolicy.validYear(year, days, complete)
                            && (complete || ChinaHolidayPolicy.preservesKnownDates(year, days,
                                    ChinaHolidayData.embeddedDays())))
                        years.put(year, days);
                } catch (Exception invalid) { Log.w(TAG, "Ignoring invalid cached year " + key, invalid); }
            }
            ChinaHolidayData.replaceYears(years);
        } catch (Exception failure) { Log.w(TAG, "Ignoring invalid holiday cache", failure); }
        initialized = true;
    }

    public static void start(Context context) {
        initialize(context);
        JobScheduler scheduler = context.getSystemService(JobScheduler.class);
        if (scheduler != null && scheduler.getPendingJob(24001) == null) {
            scheduler.schedule(new JobInfo.Builder(24001,
                    new ComponentName(context, ChinaHolidayJobService.class))
                    .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                    .setPeriodic(INTERVAL).setPersisted(true).build());
        }
        requestRefresh(context, null);
    }

    private static boolean hasCurrentCache(Context context) {
        try {
            JSONObject records = new JSONObject(prefs(context).getString(CACHE, "{}"));
            int year = LocalDate.now().getYear();
            for (int needed : new int[] {year, year + 1}) {
                JSONObject record = records.optJSONObject(String.valueOf(needed));
                if (record == null || !ChinaHolidayPolicy.cacheMatches(needed,
                        record.optString("embeddedRules"), record.optLong("fetchedAt", 0),
                        System.currentTimeMillis())) return false;
            }
            return true;
        } catch (Exception invalid) { return false; }
    }

    public static synchronized void requestRefresh(Context context, Runnable finished) {
        if (finished != null) completions.add(finished);
        if (refreshing) return;
        beginRefresh(context, false);
    }

    /** User requests bypass automatic backoff, with a short independent double-tap guard. */
    public static synchronized void requestManualRefresh(Context context,
            java.util.function.Consumer<RefreshResult> finished) {
        if (refreshing) {
            manualCompletions.add(finished);
            return;
        }
        long now = System.currentTimeMillis();
        if (manualThrottled(now, lastManualAttempt)) {
            new Handler(Looper.getMainLooper()).post(() -> finished.accept(RefreshResult.THROTTLED));
            return;
        }
        lastManualAttempt = now;
        manualCompletions.add(finished);
        beginRefresh(context, true);
    }

    static boolean manualThrottled(long now, long previous) {
        return previous != 0 && now >= previous && now - previous < 5_000L;
    }

    static boolean autoThrottled(long now, boolean current, long success, long attempt) {
        return (current && now >= success && now - success < INTERVAL)
                || (attempt != 0 && now >= attempt && now - attempt < 30 * 60 * 1000L);
    }

    private static void beginRefresh(Context context, boolean manual) {
        long now = System.currentTimeMillis();
        // A missing, stale or different embedded-rule binding bypasses the global success interval.
        boolean cacheCurrent = hasCurrentCache(context);
        lastAttempt = Math.max(lastAttempt, prefs(context).getLong("lastAttempt", 0));
        if (!manual && autoThrottled(now, cacheCurrent,
                prefs(context).getLong("lastSuccess", 0), lastAttempt)) {
            finishRefresh();
            return;
        }
        refreshing = true;
        lastAttempt = now;
        Context appContext = context.getApplicationContext();
        new Thread(() -> {
            // Commit before network IO: cold starts also respect failed-attempt backoff.
            if (!prefs(appContext).edit().putLong("lastAttempt", now).commit()) {
                Log.w(TAG, "Unable to persist retry backoff; skipping refresh");
                finishRefresh();
                return;
            }
            refresh(appContext);
        }, "china-holiday-sync").start();
    }

    private static void finishRefresh() { finishRefresh(RefreshResult.FAILED); }

    private static synchronized void finishRefresh(RefreshResult result) {
        refreshing = false;
        java.util.List<Runnable> callbacks = new java.util.ArrayList<>(completions);
        completions.clear();
        java.util.List<java.util.function.Consumer<RefreshResult>> manualCallbacks = new java.util.ArrayList<>(manualCompletions);
        manualCompletions.clear();
        new Handler(Looper.getMainLooper()).post(() -> {
            for (Runnable callback : callbacks) callback.run();
            for (java.util.function.Consumer<RefreshResult> callback : manualCallbacks) callback.accept(result);
        });
    }

    private static final class Annual {
        final Map<LocalDate, ChinaHolidayData.DayInfo> days;
        final String source;
        final boolean complete;
        Annual(Map<LocalDate, ChinaHolidayData.DayInfo> days, String source, boolean complete) {
            this.days = days; this.source = source; this.complete = complete;
        }
    }

    private static boolean acceptable(int year, Annual annual) {
        if (annual == null || annual.days == null) return false;
        applyKnownNames(annual.days);
        // A complete, explicitly official-style annual feed may correct previously packaged
        // dates. Fallback feeds with generic names must still preserve every known date.
        return ChinaHolidayPolicy.validYear(year, annual.days, annual.complete)
                && (annual.complete || ChinaHolidayPolicy.preservesKnownDates(year, annual.days,
                        ChinaHolidayData.currentDays()));
    }

    private static boolean isGenericName(String name) {
        return name == null || name.isEmpty() || "节假日".equals(name) || "调休".equals(name)
                || "holiday".equals(name) || "workday".equals(name);
    }

    /** Fallback feeds only carry generic labels; keep the specific name already known for a date. */
    private static void applyKnownNames(Map<LocalDate, ChinaHolidayData.DayInfo> days) {
        Map<LocalDate, ChinaHolidayData.DayInfo> embedded = ChinaHolidayData.embeddedDays();
        Map<LocalDate, ChinaHolidayData.DayInfo> current = ChinaHolidayData.currentDays();
        for (Map.Entry<LocalDate, ChinaHolidayData.DayInfo> entry : days.entrySet()) {
            ChinaHolidayData.DayInfo info = entry.getValue();
            if (info == null || !isGenericName(info.name)) continue;
            ChinaHolidayData.DayInfo known = embedded.get(entry.getKey());
            if (known == null) known = current.get(entry.getKey());
            if (known != null && !isGenericName(known.name)) {
                entry.setValue(ChinaHolidayData.of(known.name, info.dayOff));
            }
        }
    }

    private static void persist(Context context, Map<Integer, Annual> updates) throws Exception {
        JSONObject cache;
        try { cache = new JSONObject(prefs(context).getString(CACHE, "{}")); }
        catch (Exception failure) { cache = new JSONObject(); }
        int current = LocalDate.now().getYear();
        java.util.List<String> remove = new java.util.ArrayList<>();
        java.util.Iterator<String> keys = cache.keys();
        while (keys.hasNext()) {
            String key = keys.next();
            try {
                int year = Integer.parseInt(key);
                if (year < current - 5 || year > current + 1) remove.add(key);
            } catch (NumberFormatException invalid) { remove.add(key); }
        }
        for (String key : remove) cache.remove(key);
        for (Map.Entry<Integer, Annual> year : updates.entrySet()) {
            JSONArray rows = new JSONArray();
            for (Map.Entry<LocalDate, ChinaHolidayData.DayInfo> day : year.getValue().days.entrySet()) {
                rows.put(new JSONObject().put("date", day.getKey().toString())
                        .put("name", day.getValue().name).put("off", day.getValue().dayOff));
            }
            cache.put(String.valueOf(year.getKey()), new JSONObject()
                    .put("days", rows).put("source", year.getValue().source)
                    .put("complete", year.getValue().complete).put("fetchedAt", System.currentTimeMillis())
                    .put("embeddedRules", ChinaHolidayPolicy.embeddedRules(year.getKey())));
        }
        if (!prefs(context).edit().putString(CACHE, cache.toString()).remove("years")
                .putLong("lastSuccess", System.currentTimeMillis()).commit())
            throw new java.io.IOException("Unable to persist holiday cache");
    }

    private static void refresh(Context context) {
        final LocalDate now = LocalDate.now();
        final Map<Integer, Annual> accepted = new HashMap<>();
        final Map<Integer, Map<LocalDate, ChinaHolidayData.DayInfo>> updates = new HashMap<>();
        Fetch fetch = new Fetch();
        Map<Integer, Map<LocalDate, ChinaHolidayData.DayInfo>> apple = null;
        JSONObject miui = null;
        boolean triedApple = false;
        boolean triedMiui = false;
        try {
            for (int year : new int[] {now.getYear(), now.getYear() + 1, now.getYear() - 1}) {
                Annual candidate = parseBlog(fetch, year);
                if (!acceptable(year, candidate)) {
                    if (!triedApple) {
                        triedApple = true;
                        try { apple = parseApple(fetch.download(APPLE)); }
                        catch (Exception e) { Log.w(TAG, "Apple holiday source unavailable", e); }
                    }
                    candidate = new Annual(apple == null ? null : apple.get(year), "apple", false);
                }
                if (!acceptable(year, candidate)) {
                    if (!triedMiui) {
                        triedMiui = true;
                        try { miui = new JSONObject(fetch.download(MIUI)); }
                        catch (Exception e) { Log.w(TAG, "MIUI holiday source unavailable", e); }
                    }
                    candidate = new Annual(miui == null ? null : parseMiuiYear(miui, year), "miui", false);
                }
                if (acceptable(year, candidate)) {
                    accepted.put(year, candidate);
                    updates.put(year, candidate.days);
                }
            }
            if (!updates.isEmpty()) persist(context, accepted);
        } catch (Exception failure) {
            Log.w(TAG, "Holiday refresh failed; retaining previous data", failure);
            updates.clear();
        }
        new Handler(Looper.getMainLooper()).post(() -> {
            if (updates.isEmpty()) {
                finishRefresh();
                return;
            }
            ChinaHolidayData.replaceYears(updates);
            // Job completion waits for app-specific publication, including alarm scheduling.
            publisher.accept(() -> {
                try {
                    for (Runnable listener : listeners) listener.run();
                } finally { finishRefresh(RefreshResult.SUCCESS); }
            });
        });
    }

    private static Annual parseBlog(Fetch fetch, int year) {
        try {
            JSONObject root = new JSONObject(fetch.download(BLOG + year + ".json"));
            if (!root.optBoolean("complete", false) || root.optInt("year", -1) != year)
                throw new IllegalArgumentException("Incomplete JSON year");
            JSONArray rows = root.optJSONArray("exceptions");
            if (rows == null) throw new IllegalArgumentException("Missing exceptions");
            Map<LocalDate, ChinaHolidayData.DayInfo> result = new HashMap<>();
            for (int i = 0; i < rows.length(); i++) {
                JSONObject row = rows.getJSONObject(i);
                LocalDate day = LocalDate.parse(row.getString("date"));
                String type = row.getString("type");
                if (day.getYear() != year || !("holiday".equals(type)
                        || "makeup_workday".equals(type)) || result.containsKey(day))
                    throw new IllegalArgumentException("Invalid annual exception");
                result.put(day, ChinaHolidayData.of(row.optString("name", "节假日"),
                        "holiday".equals(type)));
            }
            return new Annual(result, "blog", true);
        } catch (Exception ignored) {
            try { return new Annual(parseBlogIcs(fetch.download(BLOG + year + ".ics"), year), "blog", false); }
            catch (Exception unused) { return null; }
        }
    }

    static Map<LocalDate, ChinaHolidayData.DayInfo> parseBlogIcs(String body, int year) {
        Map<LocalDate, ChinaHolidayData.DayInfo> result = new HashMap<>();
        String[] events = body.replace("\r\n ", "").replace("\n ", "").split("BEGIN:VEVENT");
        for (String event : events) {
            String type = field(event, "X-JIEJIARI-TYPE:");
            if (!("holiday".equals(type) || "makeup_workday".equals(type))) continue;
            String start = field(event, "DTSTART;VALUE=DATE:");
            String end = field(event, "DTEND;VALUE=DATE:");
            if (start.length() != 8) continue;
            try {
                LocalDate first = LocalDate.of(Integer.parseInt(start.substring(0, 4)),
                        Integer.parseInt(start.substring(4, 6)), Integer.parseInt(start.substring(6, 8)));
                LocalDate last = end.length() == 8 ? LocalDate.of(Integer.parseInt(end.substring(0, 4)),
                        Integer.parseInt(end.substring(4, 6)), Integer.parseInt(end.substring(6, 8))) : first.plusDays(1);
                if (!last.isAfter(first) || last.isAfter(first.plusDays(31))) continue;
                boolean off = "holiday".equals(type);
                for (LocalDate day = first; day.isBefore(last); day = day.plusDays(1))
                    if (day.getYear() == year) result.put(day, ChinaHolidayData.of(off ? "节假日" : "调休", off));
            } catch (RuntimeException ignored) { }
        }
        return result.isEmpty() ? null : result;
    }

    static Map<Integer, Map<LocalDate, ChinaHolidayData.DayInfo>> parseApple(String body) {
        Map<Integer, Map<LocalDate, ChinaHolidayData.DayInfo>> result = new HashMap<>();
        String[] events = body.replace("\r\n ", "").replace("\n ", "").split("BEGIN:VEVENT");
        for (String event : events) {
            String special = field(event, "X-APPLE-SPECIAL-DAY:");
            if (!("WORK-HOLIDAY".equals(special) || "ALTERNATE-WORKDAY".equals(special))) continue;
            String start = field(event, "DTSTART;VALUE=DATE:");
            String end = field(event, "DTEND;VALUE=DATE:");
            if (start.length() != 8) continue;
            try {
                LocalDate first = LocalDate.of(Integer.parseInt(start.substring(0, 4)),
                        Integer.parseInt(start.substring(4, 6)), Integer.parseInt(start.substring(6, 8)));
                LocalDate last = first.plusDays(1);
                if (end.length() == 8) last = LocalDate.of(Integer.parseInt(end.substring(0, 4)),
                        Integer.parseInt(end.substring(4, 6)), Integer.parseInt(end.substring(6, 8)));
                if (!last.isAfter(first) || last.isAfter(first.plusDays(31))) continue;
                boolean off = "WORK-HOLIDAY".equals(special);
                for (LocalDate day = first; day.isBefore(last); day = day.plusDays(1)) {
                    result.computeIfAbsent(day.getYear(), ignored -> new HashMap<>()).put(day,
                            ChinaHolidayData.of(off ? "节假日" : "调休", off));
                }
            } catch (RuntimeException ignored) { }
        }
        return result;
    }

    static Map<LocalDate, ChinaHolidayData.DayInfo> parseMiuiYear(JSONObject root, int year) {
        JSONArray years = root.optJSONArray("holiday");
        if (years == null) return null;
        for (int i = 0; i < years.length(); i++) {
            JSONObject row = years.optJSONObject(i);
            if (row == null || row.optInt("year", -1) != year) continue;
            Map<LocalDate, ChinaHolidayData.DayInfo> result = new HashMap<>();
            addDayOfYear(result, year, row.optJSONArray("freeday"), true);
            addDayOfYear(result, year, row.optJSONArray("workday"), false);
            return result;
        }
        return null;
    }

    private static void addDayOfYear(Map<LocalDate, ChinaHolidayData.DayInfo> result, int year,
            JSONArray days, boolean dayOff) {
        if (days == null) return;
        for (int i = 0; i < days.length(); i++) {
            try { result.put(LocalDate.ofYearDay(year, days.optInt(i, -1)),
                    ChinaHolidayData.of(dayOff ? "节假日" : "调休", dayOff)); }
            catch (RuntimeException ignored) { }
        }
    }

    private static String field(String event, String prefix) {
        int start = event.indexOf(prefix);
        if (start < 0) return "";
        start += prefix.length();
        int end = event.indexOf('\n', start);
        if (end < 0) end = event.length();
        return event.substring(start, end).trim().replace("\r", "");
    }

    /** One worker has at most eight requests and 40 seconds including streamed reads. */
    private static final class Fetch {
        private final long deadline = android.os.SystemClock.elapsedRealtime() + 40_000;
        private int requests;
        private int remaining() throws java.io.IOException {
            long left = deadline - android.os.SystemClock.elapsedRealtime();
            if (left <= 0) throw new java.io.IOException("Holiday refresh deadline exceeded");
            return (int) Math.min(5000L, left);
        }
        String download(String address) throws Exception {
            if (++requests > 8) throw new java.io.IOException("Holiday request budget exceeded");
            HttpURLConnection connection = (HttpURLConnection) new URL(address).openConnection();
            connection.setConnectTimeout(remaining()); connection.setReadTimeout(remaining());
            connection.setInstanceFollowRedirects(false);
            connection.setRequestProperty("Accept-Encoding", "gzip");
            connection.setRequestProperty("User-Agent", "Android-CN-Holidays");
            try (InputStream raw = connection.getInputStream()) {
                if (connection.getResponseCode() != 200) throw new java.io.IOException("Unexpected response");
                ByteArrayOutputStream output = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192]; int count;
                while (true) {
                    connection.setReadTimeout(remaining());
                    count = raw.read(buffer);
                    if (count == -1) break;
                    if (output.size() + count > 2 * 1024 * 1024)
                        throw new java.io.IOException("Holiday response too large");
                    output.write(buffer, 0, count);
                }
                byte[] bytes = output.toByteArray();
                remaining();
                if (bytes.length >= 2 && (bytes[0] & 0xff) == 0x1f && (bytes[1] & 0xff) == 0x8b)
                    bytes = readAll(new GZIPInputStream(new ByteArrayInputStream(bytes)));
                remaining();
                return new String(bytes, StandardCharsets.UTF_8);
            } finally { connection.disconnect(); }
        }
    }

    private static byte[] readAll(InputStream input) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192]; int count;
        while ((count = input.read(buffer)) != -1) {
            if (output.size() + count > 2 * 1024 * 1024)
                throw new java.io.IOException("Holiday response too large");
            output.write(buffer, 0, count);
        }
        return output.toByteArray();
    }
}
