/*  Copyright (C) 2026  Sean Chezzi

    This file is part of Gadgetbridge.

    Gadgetbridge is free software: you can redistribute it and/or modify
    it under the terms of the GNU Affero General Public License as published
    by the Free Software Foundation, either version 3 of the License, or
    (at your option) any later version.

    Gadgetbridge is distributed in the hope that it will be useful,
    but WITHOUT ANY WARRANTY; without even the implied warranty of
    MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
    GNU Affero General Public License for more details.

    You should have received a copy of the GNU Affero General Public License
    along with this program.  If not, see <https://www.gnu.org/licenses/>. */

package nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman;

import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.PREF_SLEEP_CHART_ADDED;

import android.content.SharedPreferences;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst;

/**
 * The ring has a sleep chart since it estimates sleep from its records. A chart that a device does not support is dropped
 * from the saved chart tabs (the device preference {@code charts_tabs}) as soon as the user edits them, and a saved value
 * only shows the charts it lists, so the rings that were paired before would never show the sleep chart. It is added to
 * their saved tabs once. A ring without saved tabs shows all charts it supports, sleep included.
 */
public final class UltrahumanChartTabs {
    // the names of the charts in the saved tabs, as DefaultChartsProvider uses them
    static final String OVERVIEW = "overview";
    static final String ACTIVITY = "activity";
    static final String ACTIVITY_LIST = "activitylist";
    static final String SLEEP = "sleep";

    /// where the sleep chart goes: after the first of these that is in the tabs, the front if none is
    private static final String[] SLEEP_AFTER = {ACTIVITY_LIST, ACTIVITY, OVERVIEW};

    private UltrahumanChartTabs() {
    }

    /**
     * Adds the sleep chart to the saved chart tabs of the ring, if that was not done before. The ring remembers that it was
     * done, so a user who removes the chart again keeps it removed.
     */
    public static void addSleepOnce(@NonNull final SharedPreferences prefs) {
        if (prefs.getBoolean(PREF_SLEEP_CHART_ADDED, false)) {
            return;
        }
        final String saved = prefs.getString(DeviceSettingsPreferenceConst.PREFS_DEVICE_CHARTS_TABS, null);
        final String tabs = withSleep(saved);

        // The flag is set in every case, also when there was nothing to add (no saved tabs, or the sleep chart is in them),
        // so that this runs once and a user who removes the chart later keeps it removed.
        final SharedPreferences.Editor editor = prefs.edit();
        if (tabs != null && !tabs.equals(saved)) {
            editor.putString(DeviceSettingsPreferenceConst.PREFS_DEVICE_CHARTS_TABS, tabs);
        }
        editor.putBoolean(PREF_SLEEP_CHART_ADDED, true).apply();
    }

    /**
     * @param tabs the saved chart tabs, the names of the charts separated by commas
     * @return the tabs with the sleep chart after the activity list, else the activity chart, else the overview, else in
     * front. Tabs that are unset or blank show all supported charts and are returned as they are, as are tabs that have the
     * sleep chart.
     */
    @Nullable
    static String withSleep(@Nullable final String tabs) {
        if (StringUtils.isBlank(tabs)) {
            return tabs;
        }
        final List<String> names = new ArrayList<>(Arrays.asList(tabs.split(",")));
        if (names.contains(SLEEP)) {
            return tabs;
        }

        int position = 0;
        for (final String after : SLEEP_AFTER) {
            final int index = names.indexOf(after);
            if (index >= 0) {
                position = index + 1;
                break;
            }
        }
        names.add(position, SLEEP);
        return String.join(",", names);
    }
}
