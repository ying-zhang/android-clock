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

package com.android.deskclock.alarms.dataadapter;

import android.animation.Animator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import com.android.deskclock.ItemAdapter;
import com.android.deskclock.R;
import com.android.deskclock.ThemeUtils;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.android.deskclock.provider.Alarm;
import com.android.deskclock.provider.AlarmInstance;

import java.util.Calendar;

/** A compact alarm card; detailed settings are edited in a dialog. */
public final class CollapsedAlarmViewHolder extends AlarmItemViewHolder {

    public static final int VIEW_TYPE = R.layout.alarm_time_collapsed;

    private int backgroundResource;
    private int urgencyLevel = -1;
    private final ImageView dayNight;
    private final TextView delete;
    private final TextView label;

    private CollapsedAlarmViewHolder(View itemView) {
        super(itemView);
        dayNight = itemView.findViewById(R.id.alarm_day_night);
        delete = itemView.findViewById(R.id.delete_alarm);
        label = itemView.findViewById(R.id.alarm_card_label);

        itemView.setOnClickListener(v ->
                getItemHolder().getAlarmTimeClickHandler().onEditAlarmClicked(getItemHolder()));
        delete.setOnClickListener(v -> {
            getItemHolder().getAlarmTimeClickHandler().onDeleteClicked(getItemHolder());
            v.announceForAccessibility(v.getContext().getString(R.string.alarm_deleted));
        });
    }

    @Override
    protected void onBindItemView(AlarmItemHolder itemHolder) {
        super.onBindItemView(itemHolder);
        final Alarm alarm = itemHolder.item;
        final Context context = itemView.getContext();
        final String alarmLabel = alarm.label == null ? "" : alarm.label.trim();
        label.setText(alarmLabel);
        label.setVisibility(alarmLabel.isEmpty() ? View.GONE : View.VISIBLE);
        bindRepeatText(context, alarm);

        final boolean daytime = alarm.hour >= 6 && alarm.hour < 18;
        dayNight.setImageResource(daytime ? R.drawable.zone_day : R.drawable.zone_night);
        dayNight.setContentDescription(context.getString(daytime
                ? R.string.alarm_daytime : R.string.alarm_nighttime));
        refreshTimeDependentViews();
    }

    /** Refresh decoration without rebinding switches or changing alarm scheduling. */
    public void refreshTimeDependentViews() {
        final Alarm alarm = getItemHolder().item;
        if (!alarm.enabled) {
            setBackground(R.drawable.alarm_background, 0);
            return;
        }
        final AlarmInstance instance = getItemHolder().getAlarmInstance();
        final Calendar nextAlarm = instance != null ? instance.getAlarmTime()
                : alarm.getNextAlarmTime(Calendar.getInstance());
        final long remaining = nextAlarm == null ? -1
                : nextAlarm.getTimeInMillis() - System.currentTimeMillis();
        final int urgency = remaining > 0 && remaining <= 60 * 1000L ? 2
                : remaining > 0 && remaining <= 60 * 60 * 1000L ? 1 : 0;
        final int background = alarm.hour >= 6 && alarm.hour < 18 ? R.drawable.alarm_background_day
                        : R.drawable.alarm_background_night;
        setBackground(background, urgency);
    }

    private void setBackground(int resource, int urgency) {
        if (backgroundResource == resource && urgencyLevel == urgency) return;
        backgroundResource = resource;
        urgencyLevel = urgency;
        Context context = itemView.getContext();
        GradientDrawable card = (GradientDrawable) context.getDrawable(resource).mutate();
        // Keep daytime/nighttime fills stable; proximity changes only the outline.
        if (urgency != 0) {
            int width = Math.round((urgency == 2 ? 3 : 2)
                    * context.getResources().getDisplayMetrics().density);
            card.setStroke(width, context.getColor(urgency == 2
                    ? R.color.alarm_card_urgent_outline : R.color.alarm_card_soon_outline));
        }
        itemView.setBackground(card);
        int foreground;
        int background;
        if (resource == R.drawable.alarm_background_day) {
            foreground = context.getColor(R.color.alarm_on_day_card);
            background = context.getColor(R.color.alarm_day_card);
        } else if (resource == R.drawable.alarm_background_night) {
            foreground = context.getColor(R.color.alarm_on_night_card);
            background = context.getColor(R.color.alarm_night_card);
        } else {
            foreground = ThemeUtils.resolveColor(context, R.attr.colorOnSurfaceVariant);
            background = ThemeUtils.resolveColor(context, R.attr.colorSurfaceVariant);
        }
        clock.setTextColor(foreground);
        label.setTextColor(foreground);
        daysOfWeek.setTextColor(foreground);
        dayNight.setImageTintList(ColorStateList.valueOf(foreground));
        ((MaterialButton) delete).setIconTint(ColorStateList.valueOf(foreground));
        // Pair switch colors with the actual card fill.
        MaterialSwitch toggle = (MaterialSwitch) onOff;
        int[][] states = {{android.R.attr.state_checked}, {}};
        toggle.setTrackTintList(new ColorStateList(states, new int[] {foreground, background}));
        toggle.setTrackDecorationTintList(ColorStateList.valueOf(foreground));
        toggle.setThumbTintList(new ColorStateList(states, new int[] {background, foreground}));
        toggle.setThumbIconTintList(new ColorStateList(states, new int[] {foreground, background}));
    }

    @Override
    public Animator onAnimateChange(RecyclerView.ViewHolder oldHolder,
                                    RecyclerView.ViewHolder newHolder, long duration) {
        return null;
    }

    public static class Factory implements ItemAdapter.ItemViewHolder.Factory {
        private final LayoutInflater mLayoutInflater;

        public Factory(LayoutInflater layoutInflater) {
            mLayoutInflater = layoutInflater;
        }

        @Override
        public ItemAdapter.ItemViewHolder<?> createViewHolder(ViewGroup parent, int viewType) {
            return new CollapsedAlarmViewHolder(mLayoutInflater.inflate(
                    viewType, parent, false));
        }
    }
}
