// SPDX-License-Identifier: Apache-2.0
package org.lineageos.china;

import java.time.LocalDate;
import java.util.Map;
import java.util.TreeMap;

/** Conservative checks for complete exception calendars, not proof of official accuracy. */
final class ChinaHolidayPolicy {
    private ChinaHolidayPolicy() {}

    static boolean validYear(int year, Map<LocalDate, ChinaHolidayData.DayInfo> days,
            boolean explicitlyComplete) {
        if (days == null || days.size() < 15 || days.size() > 80) return false;
        boolean january = false, may = false, october = false;
        int off = 0, work = 0;
        for (Map.Entry<LocalDate, ChinaHolidayData.DayInfo> entry : days.entrySet()) {
            if (entry.getKey().getYear() != year || entry.getValue() == null) return false;
            if (entry.getValue().dayOff) {
                off++;
                int month = entry.getKey().getMonthValue();
                january |= month == 1; may |= month == 5; october |= month == 10;
            } else work++;
        }
        // A future complete blog year may legitimately have no makeup workdays.
        // Unversioned third-party feeds without any workdays are too ambiguous to schedule alarms.
        return off >= 15 && off <= 60 && work <= 20 && (work > 0 || explicitlyComplete)
                && january && may && october;
    }

    static boolean preservesKnownDates(int year,
            Map<LocalDate, ChinaHolidayData.DayInfo> candidate,
            Map<LocalDate, ChinaHolidayData.DayInfo> known) {
        for (Map.Entry<LocalDate, ChinaHolidayData.DayInfo> entry : known.entrySet()) {
            if (entry.getKey().getYear() != year) continue;
            ChinaHolidayData.DayInfo next = candidate.get(entry.getKey());
            if (next == null || next.dayOff != entry.getValue().dayOff) return false;
        }
        return true;
    }

    /** Exact canonical content, not a hash: changes to dates, types or names invalidate old caches. */
    static String embeddedRules(int year) {
        return rules(year, ChinaHolidayData.embeddedDays());
    }

    static String rules(int year, Map<LocalDate, ChinaHolidayData.DayInfo> days) {
        StringBuilder result = new StringBuilder();
        for (Map.Entry<LocalDate, ChinaHolidayData.DayInfo> entry : new TreeMap<>(days).entrySet()) {
            if (entry.getKey().getYear() != year) continue;
            String name = entry.getValue().name;
            result.append(entry.getKey()).append(':').append(entry.getValue().dayOff)
                    .append(':').append(name.length()).append(':').append(name).append((char) 10);
        }
        return result.toString();
    }

    static boolean cacheMatches(int year, String packagedRules, long fetchedAt, long now) {
        // Keep offline data until superseded; age alone must not erase the only known future year.
        return fetchedAt > 0 && fetchedAt <= now + 24 * 60 * 60 * 1000L
                && year >= LocalDate.now().getYear() - 5 && year <= LocalDate.now().getYear() + 1
                && embeddedRules(year).equals(packagedRules);
    }
}
