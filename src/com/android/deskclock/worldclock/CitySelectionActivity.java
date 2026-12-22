/*
 * Copyright (C) 2016 The Android Open Source Project
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.android.deskclock.worldclock;

import static android.view.Menu.NONE;

import android.content.Context;
import android.os.Bundle;
import android.text.TextUtils;
import android.text.format.DateFormat;
import android.util.ArraySet;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.CheckBox;
import android.widget.ListView;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.appcompat.app.ActionBar;
import androidx.appcompat.widget.SearchView;

import com.android.deskclock.BaseActivity;
import com.android.deskclock.DropShadowController;
import com.android.deskclock.R;
import com.android.deskclock.actionbarmenu.MenuItemController;
import com.android.deskclock.actionbarmenu.NavUpMenuItemController;
import com.android.deskclock.actionbarmenu.OptionsMenuManager;
import com.android.deskclock.actionbarmenu.SearchMenuItemController;
import com.android.deskclock.actionbarmenu.SettingsMenuItemController;
import com.android.deskclock.data.City;
import com.android.deskclock.data.DataModel;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Locale;
import java.util.Set;

/**
 * This activity allows the user to alter the cities selected for display.
 * <p/>
 * Note, it is possible for two instances of this Activity to exist simultaneously:
 * <p/>
 * <ul>
 * <li>Clock Tab-> Tap Floating Action Button</li>
 * <li>Digital Widget -> Tap any city clock</li>
 * </ul>
 * <p/>
 * As a result, {@link #onResume()} conservatively refreshes itself from the backing
 * {@link DataModel} which may have changed since this activity was last displayed.
 */
public final class CitySelectionActivity extends BaseActivity {

    /**
     * The list of all selected and unselected cities, indexed and possibly filtered.
     */
    private ListView mCitiesList;

    /**
     * The adapter that presents all of the selected and unselected cities.
     */
    private CityAdapter mCitiesAdapter;

    /**
     * Manages all action bar menu display and click handling.
     */
    private final OptionsMenuManager mOptionsMenuManager = new OptionsMenuManager();

    /**
     * Menu item controller for search view.
     */
    private SearchMenuItemController mSearchMenuItemController;

    /**
     * The controller that shows the drop shadow when content is not scrolled to the top.
     */
    private DropShadowController mDropShadowController;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        setContentView(R.layout.cities_activity);
        ActionBar actionBar = getSupportActionBar();
        if (actionBar == null) return;
        mSearchMenuItemController =
                new SearchMenuItemController(actionBar.getThemedContext(),
                        new SearchView.OnQueryTextListener() {
                            @Override
                            public boolean onQueryTextSubmit(String query) {
                                return false;
                            }

                            @Override
                            public boolean onQueryTextChange(String query) {
                                mCitiesAdapter.filter(query);
                                mCitiesList.setSelection(0);
                                return true;
                            }
                        }, savedInstanceState);
        mCitiesAdapter = new CityAdapter(this, mSearchMenuItemController, savedInstanceState);
        mOptionsMenuManager.addMenuItemController(new NavUpMenuItemController(this))
                .addMenuItemController(mSearchMenuItemController)
                .addMenuItemController(new SortOrderMenuItemController())
                .addMenuItemController(new SettingsMenuItemController(this, false));
        mCitiesList = findViewById(R.id.cities_list);
        mCitiesList.setAdapter(mCitiesAdapter);

        mCitiesList.setOnItemClickListener((parent, view, position, id) ->
                mCitiesAdapter.click(mCitiesList, view, position));
    }

    @Override
    public void onSaveInstanceState(@NonNull Bundle bundle) {
        super.onSaveInstanceState(bundle);
        mSearchMenuItemController.saveInstance(bundle);
        mCitiesAdapter.saveState(bundle);
    }

    @Override
    public void onResume() {
        super.onResume();

        // Recompute the contents of the adapter before displaying on screen.
        mCitiesAdapter.refresh();

        final View dropShadow = findViewById(R.id.drop_shadow);
        mDropShadowController = new DropShadowController(dropShadow, mCitiesList);
    }

    @Override
    public void onPause() {
        super.onPause();

        mDropShadowController.stop();

        // Save the selected cities.
        DataModel.getDataModel().setSelectedCities(mCitiesAdapter.selected);
    }

    @Override
    public boolean onCreateOptionsMenu(Menu menu) {
        mOptionsMenuManager.onCreateOptionsMenu(menu);
        return true;
    }

    @Override
    public boolean onPrepareOptionsMenu(Menu menu) {
        mOptionsMenuManager.onPrepareOptionsMenu(menu);
        return true;
    }

    @Override
    public boolean onOptionsItemSelected(MenuItem item) {
        return mOptionsMenuManager.onOptionsItemSelected(item)
                || super.onOptionsItemSelected(item);
    }

    private static final class CityAdapter extends BaseAdapter {
        private static final int SELECTED = 0, HEADER = 1, CITY = 2;
        private final Context context;
        private final SearchMenuItemController search;
        private final Calendar clock = Calendar.getInstance();
        private final Set<City> selected = new ArraySet<>();
        private final Set<Continent> expanded = EnumSet.noneOf(Continent.class);
        private final Map<Continent, Integer> hidden = new EnumMap<>(Continent.class);
        private final List<Object> rows = new ArrayList<>();
        private String pattern;

        CityAdapter(Context context, SearchMenuItemController search, Bundle state) {
            this.context = context;
            this.search = search;
            if (state != null) {
                expanded.clear();
                for (Continent group : Continent.values()) {
                    if (state.getBoolean(group.name())) expanded.add(group);
                }
            }
        }

        void saveState(Bundle out) {
            for (Continent group : expanded) out.putBoolean(group.name(), true);
        }

        void refresh() {
            pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(),
                    DateFormat.is24HourFormat(context) ? "Hm" : "hma");
            selected.clear();
            selected.addAll(DataModel.getDataModel().getSelectedCities());
            filter(search.getQueryText());
        }

        void filter(String text) {
            search.setQueryText(text);
            String query = City.removeSpecialCharacters(text.trim().toUpperCase());
            rows.clear();
            hidden.clear();
            List<City> all = DataModel.getDataModel().getAllCities();
            if (!query.isEmpty()) {
                for (City city : all) {
                    if (city.matches(query)) rows.add(city);
                }
            } else {
                Map<Continent, List<City>> groups = new EnumMap<>(Continent.class);
                for (Continent group : Continent.values()) groups.put(group, new ArrayList<>());
                for (City city : all) {
                    groups.get(Continent.of(city)).add(city);
                }
                for (Continent group : Continent.values()) {
                    List<City> cities = groups.get(group);
                    if (cities.isEmpty()) continue;
                    // Stable sort preserves the user's name/time order among the remaining cities.
                    cities.sort(Comparator.comparingInt(city -> {
                        int rank = group.featured.indexOf(city.getId());
                        return rank < 0 ? Integer.MAX_VALUE : rank;
                    }));
                    List<City> visible = new ArrayList<>();
                    for (int i = 0; i < cities.size(); i++) {
                        City city = cities.get(i);
                        if (i < 5 || selected.contains(city)) visible.add(city);
                    }
                    hidden.put(group, cities.size() - visible.size());
                    rows.add(group);
                    rows.addAll(expanded.contains(group) ? cities : visible);
                }
            }
            notifyDataSetChanged();
        }

        void click(ListView list, View view, int position) {
            Object row = getItem(position);
            if (row instanceof Continent) {
                Continent group = (Continent) row;
                if (!expanded.remove(group)) expanded.add(group);
                // Keep the tapped heading in place when changing the visible rows.
                int top = Math.max(0, view.getTop() - list.getPaddingTop());
                filter(search.getQueryText());
                int header = rows.indexOf(group);
                if (header >= 0) list.setSelectionFromTop(header, Math.min(top, list.getHeight() / 3));
            } else if (row instanceof City) {
                City city = (City) row;
                if (!selected.remove(city)) selected.add(city);
                boolean checked = selected.contains(city);
                ((CheckBox) view.findViewById(R.id.city_onoff)).setChecked(checked);
                view.announceForAccessibility(context.getString(checked
                        ? R.string.city_checked : R.string.city_unchecked, city.getName()));
            }
        }

        @Override public int getCount() { return rows.size(); }
        @Override public Object getItem(int position) { return rows.get(position); }
        @Override public long getItemId(int position) { return position; }
        @Override public int getViewTypeCount() { return 3; }
        @Override public boolean areAllItemsEnabled() { return false; }

        @Override
        public int getItemViewType(int position) {
            Object row = getItem(position);
            if (row instanceof City) return CITY;
            return row instanceof Continent ? HEADER : SELECTED;
        }

        @Override
        public boolean isEnabled(int position) {
            Object row = getItem(position);
            return row instanceof City || (row instanceof Continent && hidden.get(row) > 0);
        }

        @Override
        public View getView(int position, View view, ViewGroup parent) {
            Object row = getItem(position);
            LayoutInflater inflater = LayoutInflater.from(context);
            if (row instanceof Continent) {
                Continent group = (Continent) row;
                TextView title = view == null
                        ? (TextView) inflater.inflate(R.layout.city_continent_header, parent, false)
                        : (TextView) view;
                int count = hidden.get(group);
                boolean open = expanded.contains(group);
                String name = context.getString(group.title);
                title.setText(count == 0 ? name : context.getString(open
                        ? R.string.collapse_cities : R.string.expand_cities, name, count));
                title.setCompoundDrawablesRelativeWithIntrinsicBounds(0, 0, count == 0 ? 0 :
                        (open ? R.drawable.ic_caret_up : R.drawable.ic_caret_down), 0);
                return title;
            }
            if (!(row instanceof City)) {
                return view == null ? inflater.inflate(R.layout.city_list_header, parent, false) : view;
            }
            City city = (City) row;
            if (view == null) view = inflater.inflate(R.layout.city_list_item, parent, false);
            CheckBox checked = view.findViewById(R.id.city_onoff);
            checked.setChecked(selected.contains(city));
            checked.setContentDescription(city.getName());
            ((TextView) view.findViewById(R.id.city_name)).setText(city.getName()
                    + " · " + regionFor(city));
            clock.setTimeZone(city.getTimeZone());
            clock.setTimeInMillis(System.currentTimeMillis());
            ((TextView) view.findViewById(R.id.city_time)).setText(DateFormat.format(pattern, clock));
            view.jumpDrawablesToCurrentState();
            return view;
        }

        private String regionFor(City city) {
            String zone = city.getTimeZone().getID();
            if (zone.equals("Asia/Taipei") || zone.equals("Asia/Shanghai")
                    || zone.equals("Asia/Macau") || zone.equals("Asia/Hong_Kong")) return "中国";
            if (zone.startsWith("Asia/Tokyo")) return "日本";
            if (zone.startsWith("Asia/Seoul")) return "韩国";
            if (zone.startsWith("Asia/Kolkata")) return "印度";
            if (zone.startsWith("Asia/Singapore")) return "新加坡";
            if (zone.startsWith("Asia/Bangkok")) return "泰国";
            if (zone.startsWith("Asia/Jakarta")) return "印度尼西亚";
            if (zone.startsWith("Europe/")) return "欧洲";
            if (zone.startsWith("America/")) return "美洲";
            if (zone.startsWith("Australia/")) return "澳大利亚";
            if (zone.startsWith("Africa/")) return "非洲";
            return zone.substring(0, zone.indexOf('/') < 0 ? zone.length() : zone.indexOf('/'));
        }
    }

    private final class SortOrderMenuItemController implements MenuItemController {

        @Override
        public int getId() {
            return R.id.menu_item_sort;
        }

        @Override
        public void onCreateOptionsItem(Menu menu) {
            menu.add(NONE, R.id.menu_item_sort, NONE, R.string.menu_item_sort_by_gmt_offset)
                    .setShowAsAction(MenuItem.SHOW_AS_ACTION_NEVER);
        }

        @Override
        public void onPrepareOptionsItem(MenuItem item) {
            item.setTitle(DataModel.getDataModel().getCitySort() == DataModel.CitySort.NAME
                    ? R.string.menu_item_sort_by_gmt_offset : R.string.menu_item_sort_by_name);
        }

        @Override
        public boolean onOptionsItemSelected(MenuItem item) {
            // Save the new sort order.
            DataModel.getDataModel().toggleCitySort();

            // Honor the new sort order in the adapter.
            mCitiesAdapter.filter(mSearchMenuItemController.getQueryText());
            return true;
        }
    }
}
