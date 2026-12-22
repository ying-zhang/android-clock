// SPDX-License-Identifier: Apache-2.0
package org.lineageos.china;

import org.junit.Test;
import static org.junit.Assert.*;
import java.time.LocalDate;
import java.util.Calendar;
import java.util.HashMap;
import java.util.Map;
import java.util.TimeZone;

public class ChinaHolidayDataTest {
    private static Calendar day(int year, int month, int day) {
        Calendar time = Calendar.getInstance(TimeZone.getTimeZone("Asia/Shanghai"));
        time.clear();
        time.set(year, month - 1, day, 8, 0);
        return time;
    }

    @Test public void ordinarySaturdayIsNotAnExplicitHoliday() {
        assertNull(ChinaHolidayData.get(LocalDate.of(2026, 12, 19)));
        assertTrue(ChinaHolidayData.distance(day(2026, 12, 19), false, false) > 0);
    }

    @Test public void announcedHolidayMatchesButMakeupDayDoesNot() {
        assertEquals(0, ChinaHolidayData.distance(day(2027, 1, 1), false, false));
        assertFalse(ChinaHolidayData.get(LocalDate.of(2027, 1, 31)).dayOff);
        assertEquals(0, ChinaHolidayData.distance(day(2027, 1, 31), false, true));
        assertTrue(ChinaHolidayData.distance(day(2027, 1, 31), false, false) > 0);
    }

    @Test public void unknownYearWaitsInsteadOfAssumingWeekdays() {
        assertEquals(-1, ChinaHolidayData.distance(day(2098, 1, 6), false, true));
        assertEquals(-1, ChinaHolidayData.distance(day(2098, 1, 6), false, false));
    }

    @Test public void replacementChangesCoverageAndSchedulingTogether() {
        Map<LocalDate, ChinaHolidayData.DayInfo> dates = new HashMap<>();
        LocalDate monday = LocalDate.of(2099, 1, 5);
        dates.put(monday, ChinaHolidayData.of("test", true));
        try {
            ChinaHolidayData.replaceYear(2099, dates);
            assertTrue(ChinaHolidayData.covers(2099));
            assertEquals(0, ChinaHolidayData.distance(day(2099, 1, 5), false, false));
            assertEquals(1, ChinaHolidayData.distance(day(2099, 1, 5), false, true));
        } finally {
            ChinaHolidayData.replaceYear(2099, new HashMap<>());
        }
    }
}
