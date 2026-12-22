// SPDX-License-Identifier: Apache-2.0
package com.android.deskclock.alarms;
import android.app.Application;
import android.content.Context;
import com.android.deskclock.data.DataModel;
import com.android.deskclock.data.Weekdays;
import com.android.deskclock.provider.Alarm;
import com.android.deskclock.provider.AlarmInstance;
import java.util.*;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = Application.class)
public class SkippedOccurrencesTest {
    @Test public void allSkippedDatesAreExcludedInAnyDatabaseOrder() {
        Context context = RuntimeEnvironment.getApplication();
        DataModel.getDataModel().init(context, context.getSharedPreferences("test", 0));
        Alarm alarm = new Alarm(8, 0);
        alarm.daysOfWeek = Weekdays.fromBits(127);
        Calendar now = Calendar.getInstance();
        now.set(2026, Calendar.DECEMBER, 21, 7, 0, 0); now.set(Calendar.MILLISECOND, 0);
        Calendar first = alarm.getNextAlarmTime(now);
        Calendar second = alarm.getNextAlarmTime(first);
        AlarmInstance one = new AlarmInstance(first, 1L);
        AlarmInstance two = new AlarmInstance(second, 1L);
        one.mAlarmState = two.mAlarmState = AlarmInstance.PREDISMISSED_STATE;
        Calendar expected = alarm.getNextAlarmTime(second);
        assertEquals(expected, AlarmStateManager.nextUnskippedAlarmTime(alarm, now, Arrays.asList(two, one)));
        assertEquals(expected, AlarmStateManager.nextUnskippedAlarmTime(alarm, now, Arrays.asList(one, two)));
    }
    @Test public void graceWindowSchedulesSystemOwnedWakeupRatherThanOnlyAnInProcessTimer() {
        Context context = RuntimeEnvironment.getApplication();
        android.app.AlarmManager manager = context.getSystemService(android.app.AlarmManager.class);
        long start = android.os.SystemClock.elapsedRealtime();
        AlarmStateManager.scheduleHolidayRecheck(context, 42, 121000);
        org.robolectric.shadows.ShadowAlarmManager shadow = org.robolectric.shadow.api.Shadow.extract(manager);
        org.robolectric.shadows.ShadowAlarmManager.ScheduledAlarm scheduled = shadow.getNextScheduledAlarm();
        assertNotNull(scheduled);
        assertEquals(android.app.AlarmManager.ELAPSED_REALTIME_WAKEUP, scheduled.type);
        assertEquals(start + 121000, scheduled.triggerAtTime);
        android.content.Intent intent = ((org.robolectric.shadows.ShadowPendingIntent) org.robolectric.shadow.api.Shadow.extract(scheduled.operation)).getSavedIntent();
        assertEquals(AlarmStateManager.HOLIDAY_RECHECK_ACTION, intent.getAction());
        assertEquals("deskclock://holiday-recheck/42", intent.getDataString());
    }
}
