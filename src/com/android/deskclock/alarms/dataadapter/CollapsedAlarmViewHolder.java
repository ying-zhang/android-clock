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
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.recyclerview.widget.RecyclerView;

import com.android.deskclock.ItemAdapter;
import com.android.deskclock.R;
import com.android.deskclock.provider.Alarm;
import com.android.deskclock.provider.AlarmInstance;

import java.util.Calendar;

/** A compact alarm card; detailed settings are edited in a dialog. */
public final class CollapsedAlarmViewHolder extends AlarmItemViewHolder {

    public static final int VIEW_TYPE = R.layout.alarm_time_collapsed;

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
        bindPreemptiveDismissButton(context, alarm, itemHolder.getAlarmInstance());

        final boolean daytime = alarm.hour >= 6 && alarm.hour < 18;
        dayNight.setImageResource(daytime ? R.drawable.zone_day : R.drawable.zone_night);
        dayNight.setContentDescription(context.getString(daytime
                ? R.string.alarm_daytime : R.string.alarm_nighttime));
        bindSoonBackground(alarm);
    }

    private void bindSoonBackground(Alarm alarm) {
        if (!alarm.enabled) {
            itemView.setBackgroundResource(R.drawable.alarm_background);
            return;
        }
        final Calendar nextAlarm = alarm.getNextAlarmTime(Calendar.getInstance());
        final long remaining = nextAlarm.getTimeInMillis() - System.currentTimeMillis();
        final int background = remaining > 0 && remaining <= 60 * 1000L
                ? R.drawable.alarm_background_urgent
                : remaining > 0 && remaining <= 60 * 60 * 1000L
                        ? R.drawable.alarm_background_soon : R.drawable.alarm_background;
        itemView.setBackgroundResource(background);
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
