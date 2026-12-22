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

import android.content.Context;

import com.android.deskclock.R;
import com.android.deskclock.data.City;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

public enum Continent {
    // Resource IDs identify individual cities even when they share a time zone.
    ASIA(R.string.asia, "C256", "C115", "C139", "C135", "C133"),
    EUROPE(R.string.europe, "C178", "C186", "C164", "C184", "C189"),
    NORTH(R.string.north_america, "C78", "C67", "C40", "C94", "C95"),
    SOUTH(R.string.south_america, "C88", "C272", "C36", "C66", "C282"),
    AFRICA(R.string.africa, "C7", "C16", "C24", "C270", "C8"),
    OCEANIA(R.string.oceania, "C154", "C150", "C206", "C152", "C207"),
    ANTARCTICA(R.string.antarctica);

    final int title;
    final List<String> featured;

    Continent(int title, String... cities) {
        this.title = title;
        featured = Arrays.asList(cities);
    }

    static Continent of(City city) {
        if ("C267".equals(city.getId()) || "C327".equals(city.getId())) return ASIA;
        return forZone(city.getTimeZone().getID());
    }

    private static Continent forZone(String zone) {
        if (zone.startsWith("Asia/") || zone.equals("Indian/Maldives")) return ASIA;
        if (zone.startsWith("Europe/") || zone.startsWith("Arctic/")
                || zone.equals("Atlantic/Reykjavik")) return EUROPE;
        if (zone.startsWith("Antarctica/")) return ANTARCTICA;
        if (zone.equals("Pacific/Honolulu") || zone.equals("US/Hawaii")) return NORTH;
        if (zone.startsWith("Pacific/") || zone.startsWith("Australia/")
                || zone.equals("Chile/EasterIsland")) return OCEANIA;
        if (zone.startsWith("America/")) {
            switch (zone.substring("America/".length())) {
                case "Asuncion": case "Bogota": case "Buenos_Aires": case "Caracas":
                case "Fortaleza": case "Guayaquil": case "Guyana": case "La_Paz":
                case "Manaus": case "Recife": case "Argentina/Buenos_Aires":
                case "Argentina/Mendoza": case "Bahia": case "Belem":
                case "Lima": case "Mendoza": case "Montevideo": case "Paramaribo":
                case "Santiago": case "Sao_Paulo": return SOUTH;
                default: return NORTH;
            }
        }
        if (zone.equals("Atlantic/Stanley")) return SOUTH;
        if (zone.startsWith("Canada/") || zone.equals("Atlantic/Bermuda")) return NORTH;
        if (zone.startsWith("Africa/") || zone.startsWith("Indian/")
                || zone.startsWith("Atlantic/")) return AFRICA;
        return null;
    }

    public static String location(Context context, City city) {
        return location(context, city.getId(), city.getTimeZone(), of(city));
    }

    public static String localZoneLocation(Context context, TimeZone zone) {
        return location(context, null, zone, forZone(zone.getID()));
    }

    private static String location(Context context, String id, TimeZone zone, Continent continent) {
        String region = countryCode(id, zone);
        String country = new Locale("", region).getDisplayCountry();
        if (continent == null) return country;
        String name = context.getString(continent.title);
        return country.isEmpty() || country.equals(name) ? name
                : context.getString(R.string.city_location, country, name);
    }

    private static String countryCode(String id, TimeZone zone) {
        if ("C136".equals(id)) return "CN"; // Use China for Taipei in every locale.
        if ("C97".equals(id)) return ""; // South Pole
        if ("C98".equals(id)) return "NO"; // Longyearbyen
        if ("C337".equals(id)) return "XK"; // Pristina
        try {
            String region = android.icu.util.TimeZone.getRegion(zone.getID());
            return "001".equals(region) ? "" : region;
        } catch (IllegalArgumentException unknownZone) {
            return "";
        }
    }
}
