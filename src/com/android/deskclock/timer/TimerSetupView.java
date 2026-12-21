/*
 * Copyright (C) 2008 The Android Open Source Project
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

import android.content.Context;
import android.content.SharedPreferences;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.TextView;

import com.android.deskclock.R;
import com.android.deskclock.Utils;
import com.android.deskclock.uidata.UiDataModel;

import java.util.ArrayList;
import java.util.List;

/** Timer setup with three independently scrollable wheels. */
public class TimerSetupView extends LinearLayout {
    private static final int MAX_RECENT = 3;
    private static final int MAX_SECONDS = 100 * 3600 - 1;
    private final List<Integer> mRecent = new ArrayList<>(MAX_RECENT);
    private final SharedPreferences mHistory;
    private final TextView mTimeView;
    private final NumberPicker mHours;
    private final NumberPicker mMinutes;
    private final NumberPicker mSeconds;
    private final LinearLayout mRecentRows;
    private View mStartButton;

    public TimerSetupView(Context context) {
        this(context, null);
    }

    public TimerSetupView(Context context, AttributeSet attrs) {
        super(context, attrs);
        LayoutInflater.from(context).inflate(R.layout.timer_setup_view, this);
        mTimeView = findViewById(R.id.timer_setup_time);
        mHours = wheel(R.id.timer_setup_hours, 99);
        mMinutes = wheel(R.id.timer_setup_minutes, 59);
        mSeconds = wheel(R.id.timer_setup_seconds, 59);
        mRecentRows = findViewById(R.id.recent_durations);
        mHistory = context.getSharedPreferences("recent_timers", Context.MODE_PRIVATE);
        for (int i = 0; i < MAX_RECENT; i++) {
            int seconds = mHistory.getInt("seconds_" + i, 0);
            if (seconds > 0 && seconds <= MAX_SECONDS && !mRecent.contains(seconds)) {
                mRecent.add(seconds);
            }
        }
        showRecent();
        updateTime();
    }

    private NumberPicker wheel(int id, int max) {
        NumberPicker picker = findViewById(id);
        picker.setMaxValue(max);
        picker.setWrapSelectorWheel(true);
        picker.setFormatter(n -> UiDataModel.getUiDataModel().getFormattedNumber(n, 2));
        picker.setOnValueChangedListener((view, before, after) -> updateTime());
        return picker;
    }

    void setStartButton(View button) {
        mStartButton = button;
        updateTime();
    }

    private void updateTime() {
        mTimeView.setText(Utils.formatDuration(mHours.getValue(), mMinutes.getValue(),
                mSeconds.getValue(), true));
        if (mStartButton != null) mStartButton.setEnabled(hasValidInput());
    }

    private void setDuration(int seconds) {
        mHours.setValue(seconds / 3600);
        mMinutes.setValue(seconds / 60 % 60);
        mSeconds.setValue(seconds % 60);
        updateTime();
    }

    void rememberDuration(long millis) {
        int seconds = (int) (millis / 1000);
        if (seconds <= 0 || seconds > MAX_SECONDS) return;
        mRecent.remove(Integer.valueOf(seconds));
        mRecent.add(0, seconds);
        if (mRecent.size() > MAX_RECENT) mRecent.remove(MAX_RECENT);
        saveRecent();
    }

    private void saveRecent() {
        SharedPreferences.Editor editor = mHistory.edit();
        for (int i = 0; i < MAX_RECENT; i++) {
            if (i < mRecent.size()) editor.putInt("seconds_" + i, mRecent.get(i));
            else editor.remove("seconds_" + i);
        }
        editor.apply();
        showRecent();
    }

    private void showRecent() {
        // Keep the section title above the duration rows.
        mRecentRows.removeViews(1, mRecentRows.getChildCount() - 1);
        mRecentRows.setVisibility(mRecent.isEmpty() ? GONE : VISIBLE);
        for (int seconds : mRecent) {
            View row = LayoutInflater.from(getContext()).inflate(R.layout.recent_timer,
                    mRecentRows, false);
            String time = Utils.formatDuration(seconds / 3600, seconds / 60 % 60, seconds % 60, true);
            TextView duration = row.findViewById(R.id.duration);
            duration.setText(time);
            duration.setOnClickListener(v -> setDuration(seconds));
            View remove = row.findViewById(R.id.remove_duration);
            remove.setContentDescription(getContext().getString(R.string.remove_duration, time));
            remove.setOnClickListener(v -> {
                mRecent.remove(Integer.valueOf(seconds));
                saveRecent();
            });
            mRecentRows.addView(row);
        }
    }

    public void reset() {
        setDuration(0);
    }

    public boolean hasValidInput() {
        return getTimeInMillis() > 0;
    }

    public long getTimeInMillis() {
        return (mHours.getValue() * 3600 + mMinutes.getValue() * 60 + mSeconds.getValue()) * 1000L;
    }

    int getSeconds() {
        return mSeconds.getValue();
    }

    public int[] getState() {
        return new int[] {mHours.getValue(), mMinutes.getValue(), mSeconds.getValue()};
    }

    public void setState(int[] input) {
        if (input == null || input.length != 3) return;
        int seconds = input[0] * 3600 + input[1] * 60 + input[2];
        if (seconds >= 0 && seconds <= MAX_SECONDS) setDuration(seconds);
    }
}
