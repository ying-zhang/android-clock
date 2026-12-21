/*
 * Copyright (C) 2015 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.deskclock.timer;

import static android.R.attr.state_activated;
import static android.R.attr.state_pressed;

import android.content.Context;
import android.content.res.ColorStateList;
import android.os.SystemClock;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.text.format.DateUtils;
import android.widget.ProgressBar;
import android.util.AttributeSet;
import android.view.View;
import android.widget.Button;
import android.widget.TextView;

import androidx.constraintlayout.widget.ConstraintLayout;

import com.android.deskclock.R;
import com.android.deskclock.ThemeUtils;
import com.android.deskclock.TimerTextController;
import com.android.deskclock.Utils;
import com.android.deskclock.data.Timer;

import com.google.android.material.button.MaterialButton;

import java.util.Locale;

/**
 * This view is a visual representation of a {@link Timer}.
 */
public class TimerItem extends ConstraintLayout {

    /** Displays the remaining time or time since expiration. */
    private TextView mTimerText;

    /** Formats and displays the text in the timer. */
    private TimerTextController mTimerTextController;

    /** Displays timer progress as a color circle that changes from white to red. */
    private TimerCircleView mCircleView;
    private TextView mDeadline;
    private ProgressBar mProgress;
    private boolean mLastMinute;
    private boolean mFinished;
    private long mOriginalMillis = -1;
    private String mOriginalDuration;

    /** A button that resets the timer. */
    private MaterialButton mResetButton;

    /** A button that adds a minute to the timer. */
    private Button mAddButton;

    /** Displays the label associated with the timer. Tapping it presents an edit dialog. */
    private TextView mLabelView;

    /** A button to start / stop the timer */
    private MaterialButton mPlayPauseButton;

    /** The last state of the timer that was rendered; used to avoid expensive operations. */
    private Timer.State mLastState;

    public TimerItem(Context context) {
        this(context, null);
    }

    public TimerItem(Context context, AttributeSet attrs) {
        super(context, attrs);
    }

    @Override
    protected void onFinishInflate() {
        super.onFinishInflate();
        mLabelView = findViewById(R.id.timer_label);
        mResetButton = findViewById(R.id.reset);
        mAddButton = findViewById(R.id.add_one_min);
        mCircleView = findViewById(R.id.timer_time);
        mDeadline = findViewById(R.id.timer_deadline);
        mProgress = findViewById(R.id.timer_progress);
        mTimerText = findViewById(R.id.timer_time_text);
        mPlayPauseButton = findViewById(R.id.play_pause);
        mTimerTextController = new TimerTextController(mTimerText);

        final Context c = mTimerText.getContext();
        final int colorAccent = ThemeUtils.resolveColor(c, R.attr.colorAccent);
        final int textColorPrimary = ThemeUtils.resolveColor(c, android.R.attr.textColorPrimary);
        mTimerText.setTextColor(new ColorStateList(
                new int[][] { { -state_activated, -state_pressed }, {} },
                new int[] { textColorPrimary, colorAccent }));
    }

    /**
     * Updates this view to display the latest state of the {@code timer}.
     */
    void update(Timer timer) {
        // Update the time.
        long remaining = timer.getRemainingTime();
        mTimerTextController.setTimeString(remaining);
        // The full-screen alert keeps its original circular layout.
        if (mDeadline != null) {
            long total = timer.getTotalLength();
            mProgress.setProgress(total <= 0 ? 0 : (int) (Math.max(0, remaining) * 1000 / total));
            boolean lastMinute = timer.isRunning() && remaining > 0
                    && remaining <= DateUtils.MINUTE_IN_MILLIS;
            boolean finished = timer.isExpired() || timer.isMissed();
            if (lastMinute != mLastMinute || finished != mFinished) {
                mLastMinute = lastMinute;
                mFinished = finished;
                setBackgroundTintList(finished ? ColorStateList.valueOf(
                        getContext().getColor(R.color.timer_expired))
                        : lastMinute ? ColorStateList.valueOf(
                                getContext().getColor(R.color.timer_last_minute)) : null);
            }
            // The configured length does not change when the user adds a minute.
            if (mOriginalMillis != timer.getLength()) {
                mOriginalMillis = timer.getLength();
                int seconds = (int) ((mOriginalMillis + 999) / 1000);
                mOriginalDuration = Utils.formatDuration(seconds / 3600, seconds / 60 % 60,
                        seconds % 60, true);
            }
            String deadline = getContext().getString(R.string.timer_original_and_end,
                    mOriginalDuration, formatDeadline(timer));
            if (!TextUtils.equals(deadline, mDeadline.getText())) mDeadline.setText(deadline);
        }

        // Update the label if it changed.
        final String label = timer.getLabel();
        if (!TextUtils.equals(label, mLabelView.getText())) {
            mLabelView.setText(label);
        }

        // Update visibility of things that may blink.
        final boolean blinkOff = SystemClock.elapsedRealtime() % 1000 < 500;
        if (mCircleView != null) {
            final boolean hideCircle = (timer.isExpired() || timer.isMissed()) && blinkOff;
            mCircleView.setVisibility(hideCircle ? INVISIBLE : VISIBLE);

            if (!hideCircle) {
                // Update the progress of the circle.
                mCircleView.update(timer);
            }
        }

        // Update some potentially expensive areas of the user interface only on state changes.
        if (timer.getState() != mLastState) {
            final Context context = getContext();
            final String resetDesc = context.getString(R.string.timer_reset);
            mResetButton.setVisibility(View.VISIBLE);
            mResetButton.setContentDescription(resetDesc);
            mAddButton.setVisibility(View.VISIBLE);
            mLastState = timer.getState();
            int action = timer.isRunning() ? R.string.timer_pause
                    : timer.isPaused() ? R.string.timer_resume
                    : timer.isReset() ? R.string.timer_start : R.string.timer_stop;
            mPlayPauseButton.setContentDescription(context.getString(action));
            switch (mLastState) {
                case RESET:
                    mResetButton.setVisibility(View.GONE);
                    mResetButton.setContentDescription(null);
                    mAddButton.setVisibility(View.GONE);
                    mPlayPauseButton.setIconResource(R.drawable.ic_pause_play);
                    break;
                case PAUSED: {
                    mPlayPauseButton.setIconResource(R.drawable.ic_pause_play);
                    break;
                }
                case RUNNING: {
                    mPlayPauseButton.setIconResource(R.drawable.ic_play_pause);
                    break;
                }
                case EXPIRED:
                case MISSED: {
                    mResetButton.setVisibility(View.GONE);
                    mPlayPauseButton.setIconResource(R.drawable.ic_stop_play);
                    break;
                }
            }
        }
    }

    private String formatDeadline(Timer timer) {
        Context context = getContext();
        if (timer.isPaused()) return context.getString(R.string.timer_paused);
        if (timer.isReset()) return context.getString(R.string.timer_ready);
        long finish = timer.getWallClockExpiration();
        String pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(),
                DateFormat.is24HourFormat(context) ? "Hms" : "hms");
        String time = DateFormat.format(pattern, finish).toString();
        if (!DateUtils.isToday(finish)) {
            java.time.LocalDate date = java.time.Instant.ofEpochMilli(finish)
                    .atZone(java.time.ZoneId.systemDefault()).toLocalDate();
            String day = date.equals(java.time.LocalDate.now().plusDays(1))
                    ? context.getString(R.string.alarm_tomorrow)
                    : DateUtils.formatDateTime(context, finish, DateUtils.FORMAT_SHOW_DATE
                            | DateUtils.FORMAT_NO_YEAR | DateUtils.FORMAT_ABBREV_MONTH);
            time = day + " " + time;
        }
        return context.getString(timer.isRunning() ? R.string.timer_ends : R.string.timer_ended, time);
    }
}
