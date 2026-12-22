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

package com.android.deskclock;

import static com.android.deskclock.uidata.UiDataModel.Tab.ALARMS;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.format.DateFormat;
import android.view.LayoutInflater;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.CheckBox;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.loader.app.LoaderManager;
import androidx.loader.content.CursorLoader;
import androidx.loader.content.Loader;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;
import androidx.appcompat.app.AlertDialog;

import com.android.deskclock.alarms.AlarmTimeClickHandler;
import com.android.deskclock.alarms.AlarmUpdateHandler;
import com.android.deskclock.alarms.ScrollHandler;
import com.android.deskclock.alarms.TimePickerDialogFragment;
import com.android.deskclock.alarms.dataadapter.AlarmItemHolder;
import com.android.deskclock.alarms.dataadapter.CollapsedAlarmViewHolder;
import com.android.deskclock.alarms.dataadapter.ExpandedAlarmViewHolder;
import com.android.deskclock.provider.Alarm;
import com.android.deskclock.provider.AlarmInstance;
import com.android.deskclock.data.Weekdays;
import com.android.deskclock.uidata.UiDataModel;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.materialswitch.MaterialSwitch;
import com.android.deskclock.widget.EmptyViewController;
import com.android.deskclock.widget.toast.SnackbarManager;
import com.android.deskclock.widget.toast.ToastManager;
import com.google.android.material.snackbar.Snackbar;

import java.util.ArrayList;
import java.util.List;
import java.util.Calendar;

/**
 * A fragment that displays a list of alarm time and allows interaction with them.
 */
public final class AlarmClockFragment extends DeskClockFragment implements
        LoaderManager.LoaderCallbacks<Cursor>,
        ScrollHandler,
        TimePickerDialogFragment.OnTimeSetListener {

    // This extra is used when receiving an intent to create an alarm, but no alarm details
    // have been passed in, so the alarm page should start the process of creating a new alarm.
    public static final String ALARM_CREATE_NEW_INTENT_EXTRA = "deskclock.create.new";

    // This extra is used when receiving an intent to scroll to specific alarm. If alarm
    // can not be found, and toast message will pop up that the alarm has be deleted.
    public static final String SCROLL_TO_ALARM_INTENT_EXTRA = "deskclock.scroll.to.alarm";


    // Updates "Today/Tomorrow" in the UI when midnight passes.
    private final Runnable mMidnightUpdater = new MidnightRunnable();
    private final Runnable mAlarmCardUpdater = new Runnable() {
        @Override
        public void run() {
            if (mRecyclerView == null) return;
            if (isTabSelected()) {
                for (int i = 0; i < mRecyclerView.getChildCount(); i++) {
                    RecyclerView.ViewHolder holder = mRecyclerView.getChildViewHolder(
                            mRecyclerView.getChildAt(i));
                    if (holder instanceof CollapsedAlarmViewHolder) {
                        ((CollapsedAlarmViewHolder) holder).refreshTimeDependentViews();
                    }
                }
            }
            mRecyclerView.postDelayed(this, 1000L);
        }
    };

    // Views
    private ViewGroup mMainLayout;
    private RecyclerView mRecyclerView;

    // Data
    private CursorLoader mCursorLoader;
    private long mScrollToAlarmId = Alarm.INVALID_ID;
    private long mCurrentUpdateToken;

    // Controllers
    private ItemAdapter<AlarmItemHolder> mItemAdapter;
    private AlarmUpdateHandler mAlarmUpdateHandler;
    private EmptyViewController mEmptyViewController;
    private AlarmTimeClickHandler mAlarmTimeClickHandler;
    private LinearLayoutManager mLayoutManager;
    private Alarm mEditorDraft;
    private Alarm mEditorOriginal;
    private boolean mEditorIsNew;
    private AlertDialog mEditorDialog;
    private AlertDialog mRepeatDialog;
    private boolean mEditorShowCustomDays;
    private NumberPicker mEditorHour;
    private NumberPicker mEditorMinute;
    private EditText mEditorLabel;
    private TextView mEditorRepeatSummary;
    private TextView mEditorRingtoneSummary;
    private TextView mEditorDateSummary;
    private LinearLayout mEditorCustomDays;
    private MaterialSwitch mEditorEnabled;

    private final Runnable mHolidayDataUpdater = () -> {
        updateAlarmDateSummary();
        if (mRecyclerView != null) {
            mRecyclerView.invalidate();
            mItemAdapter.notifyDataSetChanged();
        }
    };
    private static final int REQUEST_ALARM_RINGTONE = 42;

    /**
     * The public no-arg constructor required by all fragments.
     */
    public AlarmClockFragment() {
        super(ALARMS);
    }

    @Override
    public void onCreate(Bundle savedState) {
        super.onCreate(savedState);
        if (savedState != null) {
            mEditorDraft = savedState.getParcelable("editor.draft");
            mEditorOriginal = savedState.getParcelable("editor.original");
            mEditorIsNew = savedState.getBoolean("editor.new");
            mEditorShowCustomDays = savedState.getBoolean("editor.customDays");
        }
        mCursorLoader = (CursorLoader) LoaderManager.getInstance(this).initLoader(0, null, this);
    }

    @Override
    public View onCreateView(LayoutInflater inflater, ViewGroup container, Bundle savedState) {
        // Inflate the layout for this fragment
        final View v = inflater.inflate(R.layout.alarm_clock, container, false);
        final Context context = getActivity();

        mRecyclerView = v.findViewById(R.id.alarms_recycler_view);
        mLayoutManager = new LinearLayoutManager(context);
        mRecyclerView.setLayoutManager(mLayoutManager);
        mMainLayout = v.findViewById(R.id.main);
        mAlarmUpdateHandler = new AlarmUpdateHandler(context, this, mMainLayout);
        final TextView emptyView = v.findViewById(R.id.alarms_empty_view);
        final Drawable noAlarms = Utils.getVectorDrawable(context, R.drawable.ic_noalarms);
        emptyView.setCompoundDrawablesWithIntrinsicBounds(null, noAlarms, null, null);
        mEmptyViewController = new EmptyViewController(mMainLayout, mRecyclerView, emptyView);
        mAlarmTimeClickHandler = new AlarmTimeClickHandler(this, savedState, mAlarmUpdateHandler,
                this);

        mItemAdapter = new ItemAdapter<>();
        mItemAdapter.setHasStableIds();
        mItemAdapter.withViewTypes(new CollapsedAlarmViewHolder.Factory(inflater),
                null, CollapsedAlarmViewHolder.VIEW_TYPE);
        final ScrollPositionWatcher scrollPositionWatcher = new ScrollPositionWatcher();
        mRecyclerView.addOnLayoutChangeListener(scrollPositionWatcher);
        mRecyclerView.addOnScrollListener(scrollPositionWatcher);
        mRecyclerView.setAdapter(mItemAdapter);
        final ItemAnimator itemAnimator = new ItemAnimator();
        itemAnimator.setChangeDuration(150L);
        itemAnimator.setMoveDuration(150L);
        mRecyclerView.setItemAnimator(itemAnimator);
        return v;
    }

    @Override
    public void onStart() {
        super.onStart();

        if (!isTabSelected()) {
            TimePickerDialogFragment.removeTimeEditDialog(getParentFragmentManager());
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        org.lineageos.china.ChinaHolidaySync.start(requireContext());
        org.lineageos.china.ChinaHolidaySync.addListener(mHolidayDataUpdater);

        // Schedule a runnable to update the "Today/Tomorrow" values displayed for non-repeating
        // alarms when midnight passes.
        UiDataModel.getUiDataModel().addMidnightCallback(mMidnightUpdater);
        mRecyclerView.removeCallbacks(mAlarmCardUpdater);
        mRecyclerView.post(mAlarmCardUpdater);
        if (mEditorDraft != null && mEditorDialog == null) buildAlarmEditor();

        // Check if another app asked us to create a blank new alarm.
        final Activity activity = getActivity();
        if (activity == null) {
            return;
        }
        final Intent intent = activity.getIntent();
        if (intent == null) {
            return;
        }

        if (intent.hasExtra(ALARM_CREATE_NEW_INTENT_EXTRA)) {
            UiDataModel.getUiDataModel().setSelectedTab(ALARMS);
            if (intent.getBooleanExtra(ALARM_CREATE_NEW_INTENT_EXTRA, false)) {
                // An external app asked us to create a blank alarm.
                startCreatingAlarm();
            }

            // Remove the CREATE_NEW extra now that we've processed it.
            intent.removeExtra(ALARM_CREATE_NEW_INTENT_EXTRA);
        } else if (intent.hasExtra(SCROLL_TO_ALARM_INTENT_EXTRA)) {
            UiDataModel.getUiDataModel().setSelectedTab(ALARMS);

            long alarmId = intent.getLongExtra(SCROLL_TO_ALARM_INTENT_EXTRA, Alarm.INVALID_ID);
            if (alarmId != Alarm.INVALID_ID) {
                setSmoothScrollStableId(alarmId);
                if (mCursorLoader != null && mCursorLoader.isStarted()) {
                    // We need to force a reload here to make sure we have the latest view
                    // of the data to scroll to.
                    mCursorLoader.forceLoad();
                }
            }

            // Remove the SCROLL_TO_ALARM extra now that we've processed it.
            intent.removeExtra(SCROLL_TO_ALARM_INTENT_EXTRA);
        }
    }

    @Override
    public void onPause() {
        super.onPause();
        UiDataModel.getUiDataModel().removePeriodicCallback(mMidnightUpdater);
        org.lineageos.china.ChinaHolidaySync.removeListener(mHolidayDataUpdater);
        if (mRecyclerView != null) mRecyclerView.removeCallbacks(mAlarmCardUpdater);

        // When the user places the app in the background by pressing "home",
        // dismiss the toast bar. However, since there is no way to determine if
        // home was pressed, just dismiss any existing toast bar when restarting
        // the app.
        mAlarmUpdateHandler.hideUndoBar();

        // Don't show the picker after resuming, so we don't need to remember what time we edited
        // last (and the user maybe also doesn't remember then, editing the wrong alarm)
        TimePickerDialogFragment.removeTimeEditDialog(getChildFragmentManager());
    }

    @Override
    public void smoothScrollTo(int position) {
        mLayoutManager.scrollToPositionWithOffset(position, 0);
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        mAlarmTimeClickHandler.saveInstance(outState);
        captureAlarmEditor();
        outState.putParcelable("editor.draft", mEditorDraft);
        outState.putParcelable("editor.original", mEditorOriginal);
        outState.putBoolean("editor.new", mEditorIsNew);
        outState.putBoolean("editor.customDays", mEditorShowCustomDays);
    }

    @Override
    public void onDestroyView() {
        if (mRecyclerView != null) mRecyclerView.removeCallbacks(mAlarmCardUpdater);
        captureAlarmEditor();
        if (mRepeatDialog != null) mRepeatDialog.dismiss();
        mRepeatDialog = null;
        if (mEditorDialog != null) {
            mEditorDialog.setOnDismissListener(null);
            mEditorDialog.dismiss();
        }
        clearEditorViews();
        super.onDestroyView();
        mRecyclerView = null;
    }

    @Override
    public void onDestroy() {
        super.onDestroy();
        ToastManager.cancelToast();
    }

    public void setLabel(Alarm alarm, String label) {
        alarm.label = label;
        mAlarmUpdateHandler.asyncUpdateAlarm(alarm, false, true);
    }

    @NonNull
    @Override
    public Loader<Cursor> onCreateLoader(int id, Bundle args) {
        return Alarm.getAlarmsCursorLoader(getActivity());
    }

    @Override
    public void onLoadFinished(@NonNull Loader<Cursor> cursorLoader, Cursor data) {
        final List<AlarmItemHolder> itemHolders = new ArrayList<>(data.getCount());
        for (data.moveToFirst(); !data.isAfterLast(); data.moveToNext()) {
            final Alarm alarm = new Alarm(data);
            final AlarmInstance alarmInstance = alarm.canPreemptivelyDismiss()
                    ? new AlarmInstance(data, true /* joinedTable */) : null;
            final AlarmItemHolder itemHolder =
                    new AlarmItemHolder(alarm, alarmInstance, mAlarmTimeClickHandler);
            itemHolders.add(itemHolder);
        }
        setAdapterItems(itemHolders, SystemClock.elapsedRealtime());
    }

    /**
     * Updates the adapters items, deferring the update until the current animation is finished or
     * if no animation is running then the listener will be automatically be invoked immediately.
     *
     * @param items       the new list of {@link AlarmItemHolder} to use
     * @param updateToken a monotonically increasing value used to preserve ordering of deferred
     *                    updates
     */
    private void setAdapterItems(final List<AlarmItemHolder> items, final long updateToken) {
        if (mRecyclerView == null || updateToken < mCurrentUpdateToken) {
            LogUtils.v("Ignoring adapter update: %d < %d", updateToken, mCurrentUpdateToken);
            return;
        }

        if (mRecyclerView.getItemAnimator() != null &&
                mRecyclerView.getItemAnimator().isRunning()) {
            // RecyclerView is currently animating -> defer update.
            mRecyclerView.getItemAnimator().isRunning(() -> setAdapterItems(items, updateToken));
        } else if (mRecyclerView.isComputingLayout()) {
            // RecyclerView is currently computing a layout -> defer update.
            mRecyclerView.post(() -> setAdapterItems(items, updateToken));
        } else {
            mCurrentUpdateToken = updateToken;
            mItemAdapter.setItems(items);

            // Show or hide the empty view as appropriate.
            final boolean noAlarms = items.isEmpty();
            mEmptyViewController.setEmpty(noAlarms);
            if (noAlarms) {
                // Ensure the drop shadow is hidden when no alarms exist.
                setTabScrolledToTop(true);
            }

            // Scroll to the selected alarm.
            if (mScrollToAlarmId != Alarm.INVALID_ID) {
                scrollToAlarm(mScrollToAlarmId);
                setSmoothScrollStableId(Alarm.INVALID_ID);
            }
        }
    }

    /**
     * @param alarmId identifies the alarm to be displayed
     */
    private void scrollToAlarm(long alarmId) {
        final int alarmCount = mItemAdapter.getItemCount();
        int alarmPosition = -1;
        for (int i = 0; i < alarmCount; i++) {
            long id = mItemAdapter.getItemId(i);
            if (id == alarmId) {
                alarmPosition = i;
                break;
            }
        }

        if (alarmPosition >= 0) {
            smoothScrollTo(alarmPosition);
        } else {
            // Trying to display a deleted alarm should only happen from a missed notification for
            // an alarm that has been marked deleted after use.
            SnackbarManager.show(Snackbar.make(mMainLayout, R.string
                    .missed_alarm_has_been_deleted, Snackbar.LENGTH_LONG));
        }
    }

    @Override
    public void onLoaderReset(@NonNull Loader<Cursor> cursorLoader) {
    }

    @Override
    public void setSmoothScrollStableId(long stableId) {
        mScrollToAlarmId = stableId;
    }

    @Override
    public void onFabClick(@NonNull ImageView fab) {
        mAlarmUpdateHandler.hideUndoBar();
        startCreatingAlarm();
    }

    @Override
    public void onUpdateFab(@NonNull ImageView fab) {
        fab.setVisibility(View.VISIBLE);
        fab.setImageResource(R.drawable.ic_add_24dp);
        fab.setContentDescription(fab.getResources().getString(R.string.button_alarms));
    }

    @Override
    public void onUpdateFabButtons(@NonNull ImageView left, @NonNull ImageView right) {
        left.setVisibility(View.INVISIBLE);
        right.setVisibility(View.INVISIBLE);
    }

    @Override
    public int getFabTargetVisibility() {
        return View.VISIBLE;
    }

    private void startCreatingAlarm() {
        final Calendar firstRing = Calendar.getInstance();
        firstRing.add(Calendar.MINUTE, 1);
        final Alarm alarm = new Alarm(firstRing.get(Calendar.HOUR_OF_DAY),
                firstRing.get(Calendar.MINUTE));
        alarm.enabled = true;
        showAlarmEditor(alarm, true);
    }

    @Override
    public void onTimeSet(int hourOfDay, int minute) {
        mAlarmTimeClickHandler.onTimeSet(hourOfDay, minute);
    }

    public void removeItem(AlarmItemHolder itemHolder) {
        mItemAdapter.removeItem(itemHolder);
    }

    public void showAlarmEditor(AlarmItemHolder itemHolder) {
        showAlarmEditor(itemHolder.item, false);
    }

    public void showAlarmEditor(Alarm alarm) {
        showAlarmEditor(alarm, false);
    }

    private void showAlarmEditor(Alarm source, boolean isNew) {
        if (!isAdded()) return;
        if (mEditorDialog != null) {
            mEditorDialog.setOnDismissListener(null);
            mEditorDialog.dismiss();
            clearAlarmEditor();
        }
        mEditorOriginal = copyAlarm(source);
        mEditorDraft = copyAlarm(source);
        mEditorIsNew = isNew;
        mEditorShowCustomDays = isCustomRepeat();
        buildAlarmEditor();
    }

    private void buildAlarmEditor() {
        final Context context = requireContext();
        final boolean isNew = mEditorIsNew;
        final LinearLayout page = new LinearLayout(context);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(dp(20), dp(12), dp(20), dp(20));
        page.setBackgroundColor(ThemeUtils.resolveColor(context, android.R.attr.colorBackground));

        final LinearLayout header = new LinearLayout(context);
        header.setGravity(Gravity.CENTER_VERTICAL);
        final TextView close = editorTextButton(context, R.string.alarm_cancel);
        final TextView title = new TextView(context);
        title.setText(isNew ? R.string.add_alarm_title : R.string.alarm_settings);
        title.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_HeadlineSmall);
        title.setGravity(Gravity.CENTER);
        final TextView save = editorTextButton(context,
                isNew ? R.string.alarm_add : R.string.save_alarm);
        header.addView(new View(context), new LinearLayout.LayoutParams(dp(88), dp(52)));
        header.addView(title, new LinearLayout.LayoutParams(0, dp(52), 1));
        page.addView(header);

        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(page, (v, insets) -> {
            androidx.core.graphics.Insets bars = insets.getInsets(
                    androidx.core.view.WindowInsetsCompat.Type.systemBars()
                            | androidx.core.view.WindowInsetsCompat.Type.displayCutout());
            v.setPadding(dp(20) + bars.left, dp(12) + bars.top,
                    dp(20) + bars.right, dp(20) + bars.bottom);
            return insets;
        });

        final android.widget.ScrollView scroll = new android.widget.ScrollView(context);
        scroll.setFillViewport(true);
        final LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);

        final LinearLayout timeHeading = new LinearLayout(context);
        timeHeading.setGravity(Gravity.CENTER_VERTICAL);
        final TextView timeTitle = new TextView(context);
        timeTitle.setText(R.string.alarm_time_label);
        timeTitle.setTextSize(16);
        timeHeading.addView(timeTitle, new LinearLayout.LayoutParams(0, dp(56), 1));
        mEditorEnabled = new MaterialSwitch(context);
        mEditorEnabled.setText(R.string.alarm_enabled);
        mEditorEnabled.setChecked(mEditorDraft.enabled);
        mEditorEnabled.setOnCheckedChangeListener((button, checked) ->
                mEditorDraft.enabled = checked);
        timeHeading.addView(mEditorEnabled);
        content.addView(timeHeading);

        final LinearLayout wheels = new LinearLayout(context);
        wheels.setGravity(Gravity.CENTER);
        mEditorHour = createAlarmPicker(context, 0, 23, mEditorDraft.hour);
        mEditorMinute = createAlarmPicker(context, 0, 59, mEditorDraft.minutes);
        mEditorHour.setOnValueChangedListener((picker, oldValue, newValue) ->
                updateAlarmDateSummary());
        mEditorMinute.setOnValueChangedListener((picker, oldValue, newValue) ->
                updateAlarmDateSummary());
        wheels.addView(pickerColumn(context, mEditorHour, R.string.hour));
        final TextView colon = new TextView(context);
        colon.setText(":");
        colon.setTextSize(28);
        colon.setGravity(Gravity.CENTER);
        wheels.addView(colon, new LinearLayout.LayoutParams(dp(28), dp(180)));
        wheels.addView(pickerColumn(context, mEditorMinute, R.string.minute));
        content.addView(wheels, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(205)));
        mEditorDateSummary = new TextView(context);
        mEditorDateSummary.setGravity(Gravity.CENTER);
        mEditorDateSummary.setTextAppearance(
                com.google.android.material.R.style.TextAppearance_Material3_BodyLarge);
        mEditorDateSummary.setTextColor(ThemeUtils.resolveColor(context,
                com.google.android.material.R.attr.colorOnSurfaceVariant));
        content.addView(mEditorDateSummary, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(42)));
        updateAlarmDateSummary();

        mEditorLabel = new EditText(context);
        mEditorLabel.setSingleLine(true);
        mEditorLabel.setText(mEditorDraft.label);
        mEditorLabel.setHint(R.string.add_label);
        mEditorLabel.setTextSize(17);
        mEditorLabel.setPadding(dp(16), 0, dp(16), 0);
        mEditorLabel.setBackgroundResource(R.drawable.alarm_background);
        content.addView(mEditorLabel, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(58)));

        final LinearLayout settings = new LinearLayout(context);
        settings.setOrientation(LinearLayout.VERTICAL);
        settings.setPadding(dp(14), dp(4), dp(14), dp(4));
        settings.setBackgroundResource(R.drawable.alarm_background);
        LinearLayout.LayoutParams settingsParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        settingsParams.topMargin = dp(14);
        content.addView(settings, settingsParams);

        mEditorRepeatSummary = new TextView(context);
        addEditorRow(context, settings, R.string.repeat, mEditorRepeatSummary,
                R.drawable.ic_caret_down, this::showRepeatOptions);
        updateRepeatSummary();

        mEditorCustomDays = new LinearLayout(context);
        mEditorCustomDays.setOrientation(LinearLayout.VERTICAL);
        mEditorCustomDays.setGravity(Gravity.CENTER);
        mEditorCustomDays.setPadding(dp(4), dp(4), dp(4), dp(4));
        mEditorCustomDays.setVisibility(mEditorShowCustomDays ? View.VISIBLE : View.GONE);
        buildCustomDayButtons(context);
        settings.addView(mEditorCustomDays, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        mEditorRingtoneSummary = new TextView(context);
        updateRingtoneSummary();
        addEditorRow(context, settings, R.string.alarm_sound, mEditorRingtoneSummary,
                R.drawable.ic_caret_down, this::selectAlarmRingtone);

        final MaterialSwitch vibrate = new MaterialSwitch(context);
        vibrate.setText(R.string.alarm_vibrate);
        vibrate.setChecked(mEditorDraft.vibrate);
        vibrate.setOnCheckedChangeListener((button, checked) -> mEditorDraft.vibrate = checked);
        settings.addView(vibrate, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(56)));

        scroll.addView(content);
        page.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));

        final LinearLayout actions = new LinearLayout(context);
        actions.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        actions.setPadding(0, dp(4), 0, 0);
        close.setOnClickListener(v -> mEditorDialog.dismiss());
        save.setOnClickListener(v -> saveAlarmEditor());
        actions.addView(close, new LinearLayout.LayoutParams(dp(88), dp(56)));
        actions.addView(save, new LinearLayout.LayoutParams(dp(88), dp(56)));
        page.addView(actions, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(64)));

        mEditorDialog = new AlertDialog.Builder(context).setView(page).create();
        mEditorDialog.setCanceledOnTouchOutside(false);
        mEditorDialog.setOnDismissListener(dialog -> {
            if (dialog == mEditorDialog) clearAlarmEditor();
        });
        mEditorDialog.show();
        final Window window = mEditorDialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawableResource(android.R.color.transparent);
            window.setLayout(WindowManager.LayoutParams.MATCH_PARENT,
                    WindowManager.LayoutParams.MATCH_PARENT);
        }
        androidx.core.view.ViewCompat.requestApplyInsets(page);
    }

    private Alarm copyAlarm(Alarm source) {
        final Alarm copy = new Alarm(source.hour, source.minutes);
        copy.id = source.id;
        copy.enabled = source.enabled;
        copy.daysOfWeek = source.daysOfWeek;
        copy.vibrate = source.vibrate;
        copy.label = source.label == null ? "" : source.label;
        copy.alert = source.alert;
        copy.deleteAfterUse = source.deleteAfterUse;
        copy.increasingVolume = source.increasingVolume;
        return copy;
    }

    private MaterialButton editorIconButton(Context context, int icon, int description) {
        MaterialButton button = new MaterialButton(context, null,
                com.google.android.material.R.attr.materialIconButtonStyle);
        button.setIconResource(icon);
        button.setContentDescription(context.getString(description));
        return button;
    }

    private TextView editorTextButton(Context context, int textId) {
        final TextView button = new TextView(context);
        button.setText(textId);
        button.setTextSize(16);
        button.setTextColor(ThemeUtils.resolveColor(context,
                R.attr.colorPrimary));
        button.setGravity(Gravity.CENTER);
        button.setClickable(true);
        button.setFocusable(true);
        button.setBackgroundResource(android.R.color.transparent);
        return button;
    }

    private NumberPicker createAlarmPicker(Context context, int min, int max, int value) {
        final NumberPicker picker = new NumberPicker(context);
        picker.setMinValue(min);
        picker.setMaxValue(max);
        picker.setValue(value);
        picker.setWrapSelectorWheel(true);
        picker.setFormatter(number -> String.format(java.util.Locale.getDefault(), "%02d", number));
        picker.post(() -> {
            for (int i = 0; i < picker.getChildCount(); i++) {
                if (picker.getChildAt(i) instanceof TextView) {
                    ((TextView) picker.getChildAt(i)).setTextSize(30);
                }
            }
        });
        return picker;
    }

    private View pickerColumn(Context context, NumberPicker picker, int labelId) {
        final LinearLayout column = new LinearLayout(context);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setGravity(Gravity.CENTER);
        column.addView(picker, new LinearLayout.LayoutParams(dp(112), dp(160)));
        final TextView label = new TextView(context);
        label.setText(labelId);
        label.setGravity(Gravity.CENTER);
        label.setTextAppearance(com.google.android.material.R.style.TextAppearance_Material3_BodyMedium);
        column.addView(label, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(32)));
        return column;
    }

    private void addEditorRow(Context context, LinearLayout parent, int labelId,
                              TextView value, int icon, Runnable action) {
        final LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(4), 0, dp(4), 0);
        row.setMinimumHeight(dp(64));
        row.setClickable(true);
        row.setFocusable(true);
        row.setBackgroundResource(android.R.drawable.list_selector_background);
        final TextView label = new TextView(context);
        label.setText(labelId);
        label.setTextSize(16);
        row.addView(label, new LinearLayout.LayoutParams(dp(92),
                ViewGroup.LayoutParams.WRAP_CONTENT));
        value.setTextSize(14);
        value.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
        value.setMaxLines(1);
        value.setEllipsize(android.text.TextUtils.TruncateAt.END);
        row.addView(value, new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, 1));
        final ImageView arrow = new ImageView(context);
        arrow.setImageResource(icon);
        row.addView(arrow, new LinearLayout.LayoutParams(dp(32), dp(32)));
        row.setOnClickListener(v -> action.run());
        parent.addView(row);
    }

    private void updateRepeatSummary() {
        if (mEditorRepeatSummary == null || mEditorDraft == null) return;
        if (mEditorDraft.daysOfWeek.isChinaWorkdays()) {
            mEditorRepeatSummary.setText(R.string.china_workdays);
        } else if (mEditorDraft.daysOfWeek.isChinaHolidays()) {
            mEditorRepeatSummary.setText(R.string.china_holidays);
        } else if (!mEditorDraft.daysOfWeek.isRepeating()) {
            mEditorRepeatSummary.setText(R.string.repeat_once);
        } else {
            mEditorRepeatSummary.setText(mEditorDraft.daysOfWeek.toString(requireContext(),
                    com.android.deskclock.data.DataModel.getDataModel().getWeekdayOrder()));
        }
        updateAlarmDateSummary();
    }

    private void showRepeatOptions() {
        final String[] options = {
                getString(R.string.repeat_once),
                getString(R.string.every_day),
                getString(R.string.china_workdays_detail),
                getString(R.string.china_holidays_detail),
                getString(R.string.custom_days)
        };
        final int selected = mEditorDraft.daysOfWeek.isChinaWorkdays() ? 2
                : mEditorDraft.daysOfWeek.isChinaHolidays() ? 3
                : mEditorDraft.daysOfWeek.getBits() == 0 ? 0
                : mEditorDraft.daysOfWeek.getBits() == 0x7f ? 1
                : 4;
        mRepeatDialog = new AlertDialog.Builder(requireContext())
                .setTitle(R.string.repeat)
                .setSingleChoiceItems(options, selected, (dialog, which) -> {
                    mEditorShowCustomDays = which == 4;
                    switch (which) {
                        case 0:
                            mEditorDraft.daysOfWeek = Weekdays.NONE;
                            mEditorCustomDays.setVisibility(View.GONE);
                            updateRepeatSummary();
                            dialog.dismiss();
                            break;
                        case 1:
                            mEditorDraft.daysOfWeek = Weekdays.fromCalendarDays(
                                    Calendar.SUNDAY, Calendar.MONDAY, Calendar.TUESDAY,
                                    Calendar.WEDNESDAY, Calendar.THURSDAY, Calendar.FRIDAY,
                                    Calendar.SATURDAY);
                            mEditorCustomDays.setVisibility(View.GONE);
                            updateRepeatSummary();
                            dialog.dismiss();
                            break;
                        case 2:
                            mEditorDraft.daysOfWeek = Weekdays.CHINA_WORKDAYS;
                            mEditorCustomDays.setVisibility(View.GONE);
                            updateRepeatSummary();
                            dialog.dismiss();
                            break;
                        case 3:
                            mEditorDraft.daysOfWeek = Weekdays.CHINA_HOLIDAYS;
                            mEditorCustomDays.setVisibility(View.GONE);
                            updateRepeatSummary();
                            dialog.dismiss();
                            break;
                        case 4:
                            if (mEditorDraft.daysOfWeek.isChinaWorkdays()) {
                                mEditorDraft.daysOfWeek = Weekdays.fromCalendarDays(
                                        Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY,
                                        Calendar.THURSDAY, Calendar.FRIDAY);
                            } else if (mEditorDraft.daysOfWeek.isChinaHolidays()) {
                                mEditorDraft.daysOfWeek = Weekdays.NONE;
                            }
                            buildCustomDayButtons(requireContext());
                            dialog.dismiss();
                            mEditorCustomDays.setVisibility(View.VISIBLE);
                            updateRepeatSummary();
                            break;
                    }
                }).setNegativeButton(android.R.string.cancel, null).show();
    }

    private boolean isCustomRepeat() {
        return mEditorDraft != null && mEditorDraft.daysOfWeek.isRepeating()
                && !mEditorDraft.daysOfWeek.isChinaWorkdays()
                && !mEditorDraft.daysOfWeek.isChinaHolidays()
                && mEditorDraft.daysOfWeek.getBits() != 0x7f;
    }

    private void buildCustomDayButtons(Context context) {
        if (mEditorCustomDays == null) return;
        mEditorCustomDays.removeAllViews();
        final int[] days = {Calendar.MONDAY, Calendar.TUESDAY, Calendar.WEDNESDAY,
                Calendar.THURSDAY, Calendar.FRIDAY, Calendar.SATURDAY, Calendar.SUNDAY};
        LinearLayout row = null;
        for (int i = 0; i < days.length; i++) {
            final int day = days[i];
            if (i % 4 == 0) {
                row = new LinearLayout(context);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER);
                mEditorCustomDays.addView(row, new LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            final CheckBox button = new CheckBox(context);
            button.setText(UiDataModel.getUiDataModel().getShortWeekday(day));
            button.setTextSize(12);
            button.setGravity(Gravity.CENTER);
            button.setButtonDrawable(null);
            button.setBackgroundResource(R.drawable.toggle_circle);
            button.setPadding(0, 0, 0, 0);
            button.setMinWidth(dp(48));
            button.setMinHeight(dp(48));
            button.setChecked(mEditorDraft.daysOfWeek.isBitOn(day));
            updateCustomDayButtonAppearance(button, context);
            button.setOnClickListener(v -> {
                int bits = mEditorDraft.daysOfWeek.getBits();
                mEditorDraft.daysOfWeek = Weekdays.fromBits(bits).setBit(day, button.isChecked());
                updateCustomDayButtonAppearance(button, context);
                updateRepeatSummary();
            });
            // Four buttons per row keep every target at least 48dp wide on narrow phones.
            row.addView(button, new LinearLayout.LayoutParams(0, dp(48), 1));
        }
    }

    private void updateCustomDayButtonAppearance(CheckBox button, Context context) {
        button.setTextColor(ThemeUtils.resolveColor(context, button.isChecked()
                ? com.google.android.material.R.attr.colorOnPrimary : R.attr.colorOnSurface));
    }

    private void selectAlarmRingtone() {
        startActivityForResult(com.android.deskclock.ringtone.RingtonePickerActivity
                .createAlarmRingtonePickerIntent(requireContext(), mEditorDraft, true),
                REQUEST_ALARM_RINGTONE);
    }

    private void updateRingtoneSummary() {
        if (mEditorRingtoneSummary != null && mEditorDraft != null) {
            mEditorRingtoneSummary.setText(com.android.deskclock.data.DataModel.getDataModel()
                    .getRingtoneTitle(mEditorDraft.alert));
        }
    }

    private void saveAlarmEditor() {
        if (mEditorDraft == null) return;
        captureAlarmEditor();
        if (mEditorIsNew) {
            mAlarmUpdateHandler.asyncAddAlarm(mEditorDraft);
        } else {
            // Preserve pending snoozes when only label, sound or vibration changed.
            final boolean scheduleChanged = mEditorDraft.hour != mEditorOriginal.hour
                    || mEditorDraft.minutes != mEditorOriginal.minutes
                    || mEditorDraft.enabled != mEditorOriginal.enabled
                    || !mEditorDraft.daysOfWeek.equals(mEditorOriginal.daysOfWeek);
            final boolean detailsChanged = !java.util.Objects.equals(mEditorDraft.label,
                    mEditorOriginal.label)
                    || !java.util.Objects.equals(mEditorDraft.alert, mEditorOriginal.alert)
                    || mEditorDraft.vibrate != mEditorOriginal.vibrate
                    || mEditorDraft.increasingVolume != mEditorOriginal.increasingVolume;
            if (scheduleChanged || detailsChanged) {
                mAlarmUpdateHandler.asyncUpdateAlarm(mEditorDraft, scheduleChanged, !scheduleChanged);
            }
        }
        mEditorDialog.dismiss();
    }

    private void captureAlarmEditor() {
        if (mEditorDraft == null || mEditorHour == null) return;
        mEditorHour.clearFocus();
        mEditorMinute.clearFocus();
        mEditorDraft.hour = mEditorHour.getValue();
        mEditorDraft.minutes = mEditorMinute.getValue();
        mEditorDraft.enabled = mEditorEnabled.isChecked();
        mEditorDraft.label = mEditorLabel.getText().toString();
    }

    private void clearAlarmEditor() {
        mEditorOriginal = null;
        mEditorDraft = null;
        if (mRepeatDialog != null) mRepeatDialog.dismiss();
        mRepeatDialog = null;
        clearEditorViews();
    }

    private void clearEditorViews() {
        mEditorCustomDays = null;
        mEditorDialog = null;
        mEditorHour = null;
        mEditorMinute = null;
        mEditorLabel = null;
        mEditorRepeatSummary = null;
        mEditorRingtoneSummary = null;
        mEditorDateSummary = null;
        mEditorEnabled = null;
    }

    private void updateAlarmDateSummary() {
        if (mEditorDraft == null || mEditorDateSummary == null
                || mEditorHour == null || mEditorMinute == null) return;
        mEditorDraft.hour = mEditorHour.getValue();
        mEditorDraft.minutes = mEditorMinute.getValue();
        final Calendar now = Calendar.getInstance();
        final Calendar next = mEditorDraft.getNextAlarmTime(now);
        if (next == null) {
            mEditorDateSummary.setText(R.string.holiday_schedule_pending);
            return;
        }
        String dayText;
        if (sameDate(now, next)) {
            dayText = getString(R.string.alarm_next_ring_today);
        } else {
            Calendar tomorrow = (Calendar) now.clone();
            tomorrow.add(Calendar.DAY_OF_YEAR, 1);
            if (sameDate(tomorrow, next)) {
                dayText = getString(R.string.alarm_next_ring_tomorrow);
            } else {
                dayText = getString(R.string.alarm_next_ring_date,
                        DateFormat.getDateFormat(requireContext()).format(next.getTime()));
            }
        }
        long minutes = Math.max(0, (next.getTimeInMillis() - now.getTimeInMillis() + 59999) / 60000);
        long days = minutes / (24 * 60);
        long hours = (minutes / 60) % 24;
        long mins = minutes % 60;
        mEditorDateSummary.setText(getString(R.string.alarm_next_ring_after,
                dayText, days, hours, mins));
    }

    private boolean sameDate(Calendar first, Calendar second) {
        return first.get(Calendar.YEAR) == second.get(Calendar.YEAR)
                && first.get(Calendar.DAY_OF_YEAR) == second.get(Calendar.DAY_OF_YEAR);
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQUEST_ALARM_RINGTONE && resultCode == Activity.RESULT_OK
                && data != null && data.getData() != null && mEditorDraft != null) {
            mEditorDraft.alert = data.getData();
            updateRingtoneSummary();
        }
    }

    /**
     * Updates the vertical scroll state of this tab in the {@link UiDataModel} as the user scrolls
     * the recyclerview or when the size/position of elements within the recyclerview changes.
     */
    private final class ScrollPositionWatcher extends RecyclerView.OnScrollListener
            implements View.OnLayoutChangeListener {
        @Override
        public void onScrolled(@NonNull RecyclerView recyclerView, int dx, int dy) {
            setTabScrolledToTop(Utils.isScrolledToTop(mRecyclerView));
        }

        @Override
        public void onLayoutChange(View v, int left, int top, int right, int bottom,
                int oldLeft, int oldTop, int oldRight, int oldBottom) {
            setTabScrolledToTop(Utils.isScrolledToTop(mRecyclerView));
        }
    }

    /**
     * This runnable executes at midnight and refreshes the display of all alarms. Collapsed alarms
     * that do no repeat will have their "Tomorrow" strings updated to say "Today".
     */
    private final class MidnightRunnable implements Runnable {
        @Override
        public void run() {
            mItemAdapter.notifyDataSetChanged();
        }
    }
}
