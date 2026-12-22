// SPDX-License-Identifier: Apache-2.0
package com.android.deskclock.timer;

import android.app.Dialog;
import android.content.Context;
import android.os.Bundle;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AlertDialog;
import androidx.fragment.app.DialogFragment;

import com.android.deskclock.R;
import com.android.deskclock.data.DataModel;
import com.android.deskclock.data.Timer;
import com.android.deskclock.events.Events;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

/** The list remains visible behind the picker, including when adding the first timer. */
public final class TimerSetupDialog extends DialogFragment {
    private static final String INPUT = "timer_duration";
    private TimerSetupView mSetup;

    @NonNull
    @Override
    public Dialog onCreateDialog(Bundle savedInstanceState) {
        mSetup = new TimerSetupView(requireContext());
        if (savedInstanceState != null) mSetup.setState(savedInstanceState.getIntArray(INPUT));
        return new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.timer_add_timer)
                .setView(mSetup)
                .setNegativeButton(R.string.timer_cancel, null)
                .setPositiveButton(R.string.timer_start, null)
                .create();
    }

    @Override
    public void onStart() {
        super.onStart();
        AlertDialog dialog = (AlertDialog) requireDialog();
        android.widget.Button start = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        mSetup.setStartButton(start);
        start.setOnClickListener(v -> {
            if (!mSetup.hasValidInput()) return;
            v.setEnabled(false);
            final long requestedLength = mSetup.getTimeInMillis();
            long length = requestedLength;
            if (mSetup.getSeconds() == 0 && timerRoundingEnabled()) {
                long endTime = System.currentTimeMillis() + length;
                long roundedEndTime = Math.round(endTime / 60000.0) * 60000L;
                length = Math.max(1000L, roundedEndTime - endTime + length);
            }
            DataModel model = DataModel.getDataModel();
            Timer timer = model.addTimer(length, "", false);
            Events.sendTimerEvent(R.string.action_create, R.string.label_deskclock);
            model.startTimer(timer);
            mSetup.rememberDuration(requestedLength);
            Events.sendTimerEvent(R.string.action_start, R.string.label_deskclock);
            dismiss();
        });
    }

    private boolean timerRoundingEnabled() {
        android.content.Context storageContext = requireContext()
                .createDeviceProtectedStorageContext();
        SharedPreferences prefs = storageContext.getSharedPreferences(
                PreferenceManager.getDefaultSharedPreferencesName(storageContext),
                Context.MODE_PRIVATE);
        // The old key may contain true persisted by the former default-on preference.
        // Require a fresh opt-in rather than carrying that implicit choice across upgrades.
        return prefs.getBoolean("timer_round_to_minute_opt_in", false);
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        if (mSetup != null) outState.putIntArray(INPUT, mSetup.getState());
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        mSetup = null;
    }
}
