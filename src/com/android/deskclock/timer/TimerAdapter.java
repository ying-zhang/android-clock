/*
 * Copyright (C) 2023 The LineageOS Project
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

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.android.deskclock.R;
import com.android.deskclock.data.DataModel;
import com.android.deskclock.data.Timer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

final class TimerAdapter extends RecyclerView.Adapter<TimerViewHolder> {
    private static final Comparator<Timer> ORDER =
            Timer.EXPIRY_COMPARATOR.thenComparingInt(Timer::getId);

    private final TimerClickHandler mClickHandler;
    // Keep UI ordering independent of the model's creation order.
    private final List<Timer> mTimers = new ArrayList<>(DataModel.getDataModel().getTimers());

    TimerAdapter(TimerClickHandler clickHandler) {
        mClickHandler = clickHandler;
        mTimers.sort(ORDER);
        setHasStableIds(true);
    }

    @Override
    public int getItemCount() {
        return mTimers.size();
    }

    @Override
    public long getItemId(int position) {
        return mTimers.get(position).getId();
    }

    int positionOf(int timerId) {
        for (int i = 0; i < mTimers.size(); i++) {
            if (getItemId(i) == timerId) return i;
        }
        return RecyclerView.NO_POSITION;
    }

    void upsert(Timer timer) {
        // Timer equality is by ID. Only the changed row can move.
        int oldIndex = mTimers.indexOf(timer);
        if (oldIndex >= 0) mTimers.remove(oldIndex);
        int index = ~Collections.binarySearch(mTimers, timer, ORDER);
        mTimers.add(index, timer);
        if (oldIndex < 0) notifyItemInserted(index);
        else if (index != oldIndex) notifyItemMoved(oldIndex, index);
    }

    void remove(Timer timer) {
        int index = mTimers.indexOf(timer);
        if (index < 0) return;
        mTimers.remove(index);
        notifyItemRemoved(index);
    }

    @NonNull
    @Override
    public TimerViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.timer_list_item, parent, false);
        return new TimerViewHolder(view, mClickHandler);
    }

    @Override
    public void onBindViewHolder(@NonNull TimerViewHolder holder, int position) {
        holder.onBind((int) getItemId(position));
        holder.updateTime();
    }

    @Override
    public void onViewAttachedToWindow(@NonNull TimerViewHolder holder) {
        holder.updateTime();
    }
}
