package org.lineageos.china;

import org.junit.Test;
import java.time.LocalDate;
import java.util.Map;
import static org.junit.Assert.*;

public class ChinaHolidaySyncParserTest {
    private static final String CALENDAR = "BEGIN:VCALENDAR\r\n";
    private static String event(String type, String start, String end) {
        return "BEGIN:VEVENT\r\nDTSTART;VALUE=DATE:" + start + "\r\nDTEND;VALUE=DATE:"
                + end + "\r\nX-JIEJIARI-TYPE:" + type + "\r\nEND:VEVENT\r\n";
    }

    @Test public void blogIcsExpandsExclusiveEndAndKeepsTypes() {
        String body = CALENDAR + event("holiday", "20261231", "20270103")
                + event("makeup_workday", "20270104", "20270105") + "END:VCALENDAR\r\n";
        Map<LocalDate, ChinaHolidayData.DayInfo> days = ChinaHolidaySync.parseBlogIcs(body, 2027);
        assertEquals(3, days.size());
        assertTrue(days.get(LocalDate.of(2027, 1, 1)).dayOff);
        assertFalse(days.get(LocalDate.of(2027, 1, 4)).dayOff);
        assertFalse(days.containsKey(LocalDate.of(2026, 12, 31)));
    }

    @Test public void blogIcsRejectsBadAndOverlongRanges() {
        String body = CALENDAR + event("holiday", "20260102", "20260101")
                + event("holiday", "20260101", "20260202")
                + event("ordinary_festival", "20260101", "20260102")
                + "END:VCALENDAR\r\n";
        assertNull(ChinaHolidaySync.parseBlogIcs(body, 2026));
    }

    @Test public void appleIcsOnlyImportsExplicitHolidayKinds() {
        String body = CALENDAR + "BEGIN:VEVENT\r\nDTSTART;VALUE=DATE:20260102\r\n"
                + "DTEND;VALUE=DATE:20260104\r\nX-APPLE-SPECIAL-DAY:WORK-HOLIDAY\r\nEND:VEVENT\r\n"
                + "BEGIN:VEVENT\r\nDTSTART;VALUE=DATE:20260106\r\n"
                + "X-APPLE-SPECIAL-DAY:TRADITIONAL-HOLIDAY\r\nEND:VEVENT\r\nEND:VCALENDAR";
        Map<Integer, Map<LocalDate, ChinaHolidayData.DayInfo>> years =
                ChinaHolidaySync.parseApple(body);
        assertEquals(2, years.get(2026).size());
        assertTrue(years.get(2026).get(LocalDate.of(2026, 1, 3)).dayOff);
        assertFalse(years.get(2026).containsKey(LocalDate.of(2026, 1, 6)));
    }
}
