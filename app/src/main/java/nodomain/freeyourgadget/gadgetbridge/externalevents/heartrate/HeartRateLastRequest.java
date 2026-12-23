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
package nodomain.freeyourgadget.gadgetbridge.externalevents.heartrate;

import android.content.Context;
import android.text.format.DateUtils;

import androidx.annotation.NonNull;
import androidx.preference.Preference;

import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSpecificSettingsHandler;
import nodomain.freeyourgadget.gadgetbridge.util.Prefs;

/**
 * Shows which app asked for the heart rate of a device last, on the line below the switch that lets other apps read it.
 * The query handler records the asker for every query that a device is chosen for, also when the user did not allow that
 * device yet, so they can see that an app tried before they allow it. Only the last asker and its time are kept, no history.
 */
public final class HeartRateLastRequest {
    private HeartRateLastRequest() {
    }

    /// Sets the summary of the line, if the screen has it
    public static void show(@NonNull final DeviceSpecificSettingsHandler handler, @NonNull final Prefs prefs) {
        final Preference line = handler.findPreference(HeartRatePrefs.THIRD_PARTY_APPS_HEART_RATE_LAST);
        if (line != null) {
            line.setSummary(describe(handler.getContext(), prefs));
        }
    }

    @NonNull
    static String describe(@NonNull final Context context, @NonNull final Prefs prefs) {
        final String asker = prefs.getString(HeartRatePrefs.THIRD_PARTY_APPS_HEART_RATE_LAST_ASKER, null);
        final long asked = prefs.getLong(HeartRatePrefs.THIRD_PARTY_APPS_HEART_RATE_LAST_ASKED, 0);
        if (asker == null || asker.isEmpty() || asked <= 0) {
            return context.getString(R.string.third_party_apps_heart_rate_last_none);
        }
        final String time = DateUtils.formatDateTime(context, asked,
                DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_ABBREV_ALL);
        return context.getString(R.string.third_party_apps_heart_rate_last_format, asker, time);
    }
}
