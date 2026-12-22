// SPDX-License-Identifier: Apache-2.0
package com.android.deskclock.data;
import android.app.Application;
import android.app.Notification;
import android.content.Context;
import com.android.deskclock.R;
import java.util.Arrays;
import java.util.Collections;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34, application = Application.class)
public class NotificationTimeTest {
    private Context context;
    @Before public void setup() {
        context = RuntimeEnvironment.getApplication();
        context.setTheme(R.style.Theme_DeskClock);
        DataModel.getDataModel().init(context, context.getSharedPreferences("test", 0));
    }
    private Timer timer(Timer.State state, long remaining) {
        return new Timer(1, state, 300000, 300000, android.os.SystemClock.elapsedRealtime(),
                System.currentTimeMillis(), remaining, "Tea", false);
    }
    @Test public void pausedTimerHasFrozenTimeAndRunningTimerCountsDown() {
        Notification paused = new TimerNotificationBuilder().build(context, new NotificationModel(),
                Collections.singletonList(timer(Timer.State.PAUSED, 270000)));
        assertTrue(paused.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("4:30"));
        assertFalse(paused.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER));
        Notification running = new TimerNotificationBuilder().build(context, new NotificationModel(),
                Collections.singletonList(timer(Timer.State.RUNNING, 270000)));
        assertTrue(running.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER));
        assertTrue(running.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN));
    }
    @Test public void multipleAndExpiredTimersHaveVisibleFallbacks() {
        Notification multiple = new TimerNotificationBuilder().build(context, new NotificationModel(),
                Arrays.asList(timer(Timer.State.PAUSED, 270000), timer(Timer.State.PAUSED, 300000)));
        assertTrue(multiple.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("4:30"));
        Notification expired = new TimerNotificationBuilder().buildHeadsUp(context,
                Collections.singletonList(timer(Timer.State.EXPIRED, -12000)));
        assertTrue(expired.extras.getCharSequence(Notification.EXTRA_TEXT).toString().contains("0:12"));
        assertTrue(expired.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER));
    }
    @Test public void stopwatchPausedAndRunningBothShowTime() {
        StopwatchNotificationBuilder builder = new StopwatchNotificationBuilder();
        Notification paused = builder.build(context, new NotificationModel(),
                new Stopwatch(Stopwatch.State.PAUSED, Stopwatch.UNUSED, Stopwatch.UNUSED, 12000));
        assertEquals("00:12", paused.extras.getCharSequence(Notification.EXTRA_TEXT).toString());
        assertFalse(paused.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER));
        Notification running = builder.build(context, new NotificationModel(),
                new Stopwatch(Stopwatch.State.RUNNING, android.os.SystemClock.elapsedRealtime(),
                        System.currentTimeMillis(), 12000));
        assertTrue(running.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER));
        assertFalse(running.extras.getBoolean(Notification.EXTRA_CHRONOMETER_COUNT_DOWN));
    }
}
