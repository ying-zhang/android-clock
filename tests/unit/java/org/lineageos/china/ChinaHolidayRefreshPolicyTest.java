// SPDX-License-Identifier: Apache-2.0
package org.lineageos.china;
import org.junit.Test;
import static org.junit.Assert.*;
public class ChinaHolidayRefreshPolicyTest {
    @Test public void manualGuardIsIndependentFromAutomaticBackoff() {
        long now = 100_000_000L;
        assertTrue(ChinaHolidaySync.autoThrottled(now, true, now - 1000, now - 1000));
        assertFalse(ChinaHolidaySync.manualThrottled(now, 0));
        assertTrue(ChinaHolidaySync.manualThrottled(now, now - 4999));
        assertFalse(ChinaHolidaySync.manualThrottled(now, now - 5000));
        assertFalse(ChinaHolidaySync.manualThrottled(now, now + 1));
    }
    @Test public void automaticRetriesRetainBackoffAndStaleCacheRules() {
        long now = 100_000_000L;
        assertTrue(ChinaHolidaySync.autoThrottled(now, false, 0, now - 1000));
        assertFalse(ChinaHolidaySync.autoThrottled(now, false, now - 1000, now - 1_800_000));
        assertTrue(ChinaHolidaySync.autoThrottled(now, true, now - 43_199_999, 0));
        assertFalse(ChinaHolidaySync.autoThrottled(now, true, now - 43_200_000, 0));
    }
}
