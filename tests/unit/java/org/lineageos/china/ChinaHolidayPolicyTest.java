// SPDX-License-Identifier: Apache-2.0
package org.lineageos.china;

import org.junit.Test;
import static org.junit.Assert.*;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

public class ChinaHolidayPolicyTest {
    private Map<LocalDate, ChinaHolidayData.DayInfo> year(int year, boolean workdays) {
        Map<LocalDate, ChinaHolidayData.DayInfo> days = new HashMap<>();
        for (int month : new int[] {1, 5, 10})
            for (int day = 1; day <= 7; day++)
                days.put(LocalDate.of(year, month, day), ChinaHolidayData.of("test", true));
        if (workdays) days.put(LocalDate.of(year, 2, 1), ChinaHolidayData.of("work", false));
        return days;
    }
    @Test public void incompleteUnmarkedYearIsRejected() {
        assertFalse(ChinaHolidayPolicy.validYear(2099, year(2099, false), false));
        assertTrue(ChinaHolidayPolicy.validYear(2099, year(2099, true), false));
        assertTrue(ChinaHolidayPolicy.validYear(2099, year(2099, false), true));
    }
    @Test public void missingOrChangedKnownDatesAreRejectedRatherThanMerged() {
        Map<LocalDate, ChinaHolidayData.DayInfo> known = year(2099, true);
        Map<LocalDate, ChinaHolidayData.DayInfo> candidate = year(2099, false);
        assertFalse(ChinaHolidayPolicy.preservesKnownDates(2099, candidate, known));
        candidate.put(LocalDate.of(2099, 2, 1), ChinaHolidayData.of("changed", true));
        assertFalse(ChinaHolidayPolicy.preservesKnownDates(2099, candidate, known));
        assertTrue(ChinaHolidayPolicy.preservesKnownDates(2099, known, year(2099, true)));
    }
    @Test public void boundsAndMissingMajorHolidayAreRejected() {
        Map<LocalDate, ChinaHolidayData.DayInfo> days = year(2099, true);
        days.keySet().removeIf(d -> d.getMonthValue() == 10);
        assertFalse(ChinaHolidayPolicy.validYear(2099, days, true));
        days = year(2099, true);
        days.put(LocalDate.of(2100, 1, 1), ChinaHolidayData.of("wrong year", true));
        assertFalse(ChinaHolidayPolicy.validYear(2099, days, true));
    }
    @Test public void changedPackagedRulesRejectCacheButMatchingOfflineRulesSurvive() {
        int year = LocalDate.now().getYear();
        long now = System.currentTimeMillis();
        String packaged = ChinaHolidayPolicy.embeddedRules(year);
        assertTrue(ChinaHolidayPolicy.cacheMatches(year, packaged, now - 365L * 86400000, now));
        assertFalse(ChinaHolidayPolicy.cacheMatches(year, packaged + "old", now, now));
        assertFalse(ChinaHolidayPolicy.cacheMatches(year, packaged, 0, now));
        assertFalse(ChinaHolidayPolicy.cacheMatches(year, packaged, now + 2L * 86400000, now));
    }
}
