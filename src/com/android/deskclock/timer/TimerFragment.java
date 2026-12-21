/*
 * Copyright (C) 2014 The Android Open Source Project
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

import static android.view.View.GONE;
import static android.view.View.INVISIBLE;
import static android.view.View.VISIBLE;
import static com.android.deskclock.uidata.UiDataModel.Tab.TIMERS;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ImageView;

import androidx.annotation.NonNull;
import androidx.fragment.app.FragmentManager;
import androidx.recyclerview.widget.GridLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.android.deskclock.DeskClock;
import com.android.deskclock.DeskClockFragment;
import com.android.deskclock.R;
import com.android.deskclock.data.DataModel;
import com.android.deskclock.data.Timer;
import com.android.deskclock.data.TimerListener;

/** The timers tab always shows the list. Creation is a separate, dismissible dialog. */
public final class TimerFragment extends DeskClockFragment implements TimerListener {
    private static final String EXTRA_TIMER_SETUP = "com.android.deskclock.action.TIMER_SETUP";
    private static final String SETUP_DIALOG = "timerSetup";

    private RecyclerView mList;
    private View mEmpty;
    private TimerAdapter mAdapter;
    private final Runnable mTick = this::refreshVisibleTimers;

    public TimerFragment() {
        super(TIMERS);
    }

    public static Intent createTimerSetupIntent(Context context) {
        return new Intent(context, DeskClock.class).putExtra(EXTRA_TIMER_SETUP, true);
    }

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle state) {
        View view = inflater.inflate(R.layout.timer_fragment, container, false);
        mList = view.findViewById(R.id.recycler_view);
        mEmpty = view.findViewById(R.id.empty_timers);
        mList.setLayoutManager(new GridLayoutManager(requireContext(),
                getResources().getInteger(R.integer.timers_column_count)));
        mAdapter = new TimerAdapter(new TimerClickHandler(this));
        mList.setAdapter(mAdapter);
        DataModel.getDataModel().addTimerListener(this);
        updateEmptyState();
        return view;
    }

    @Override
    public void onResume() {
        super.onResume();
        final Intent intent = requireActivity().getIntent();
        if (intent != null) {
            int id = intent.getIntExtra(TimerService.EXTRA_TIMER_ID, -1);
            intent.removeExtra(TimerService.EXTRA_TIMER_ID);
            if (id != -1) {
                showTimer(id);
            } else if (intent.getBooleanExtra(EXTRA_TIMER_SETUP, false)) {
                showSetup();
            }
            intent.removeExtra(EXTRA_TIMER_SETUP);
        }
        refreshVisibleTimers();
    }

    @Override
    public void onHiddenChanged(boolean hidden) {
        super.onHiddenChanged(hidden);
        if (mList != null) refreshVisibleTimers();
    }

    @Override
    public void onPause() {
        mList.removeCallbacks(mTick);
        super.onPause();
    }

    @Override
    public void onDestroyView() {
        DataModel.getDataModel().removeTimerListener(this);
        mList.setAdapter(null);
        mList = null;
        mEmpty = null;
        mAdapter = null;
        super.onDestroyView();
    }

    @Override
    public int getFabTargetVisibility() {
        return VISIBLE;
    }

    @Override
    public void onUpdateFab(@NonNull ImageView fab) {
        fab.setImageResource(R.drawable.ic_add_24dp);
        fab.setContentDescription(getString(R.string.timer_add_timer));
        fab.setVisibility(VISIBLE);
    }

    @Override
    public void onUpdateFabButtons(@NonNull ImageView left, @NonNull ImageView right) {
        left.setVisibility(INVISIBLE);
        right.setVisibility(INVISIBLE);
    }

    @Override
    public void onFabClick(@NonNull ImageView fab) {
        showSetup();
    }

    private void showSetup() {
        FragmentManager manager = getChildFragmentManager();
        if (!manager.isStateSaved() && manager.findFragmentByTag(SETUP_DIALOG) == null) {
            new TimerSetupDialog().show(manager, SETUP_DIALOG);
        }
    }

    private void showTimer(int id) {
        if (mList == null) return;
        int index = mAdapter.positionOf(id);
        if (index != RecyclerView.NO_POSITION) mList.scrollToPosition(index);
    }

    private void updateEmptyState() {
        mEmpty.setVisibility(mAdapter.getItemCount() == 0 ? VISIBLE : GONE);
    }

    private void refreshVisibleTimers() {
        mList.removeCallbacks(mTick);
        if (!isResumed() || isHidden()) return;
        for (int i = 0; i < mList.getChildCount(); i++) {
            TimerViewHolder holder = (TimerViewHolder) mList.getChildViewHolder(mList.getChildAt(i));
            holder.updateTime();
        }
        // Align updates to the next displayed second, even when timers started at different times.
        long delay = Long.MAX_VALUE;
        for (Timer timer : DataModel.getDataModel().getTimers()) {
            if (timer.isReset() || timer.isPaused()) continue;
            long left = timer.getRemainingTime();
            long next = left > 0 ? (left - 1) % 1000 + 1 : 1000 + left % 1000;
            delay = Math.min(delay, next);
        }
        if (delay != Long.MAX_VALUE) mList.postDelayed(mTick, Math.max(16, delay));
    }

    @Override
    public void timerAdded(Timer timer) {
        mAdapter.upsert(timer);
        // Creation and start are consecutive events. Scroll only after the final position is known.
        mList.post(() -> showTimer(timer.getId()));
        updateEmptyState();
        refreshVisibleTimers();
    }

    @Override
    public void timerUpdated(Timer before, Timer after) {
        mAdapter.upsert(after);
        refreshVisibleTimers();
    }

    @Override
    public void timerRemoved(Timer timer) {
        mAdapter.remove(timer);
        updateEmptyState();
        refreshVisibleTimers();
    }
}
