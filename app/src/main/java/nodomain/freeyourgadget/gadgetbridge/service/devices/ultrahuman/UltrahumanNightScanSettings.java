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
package nodomain.freeyourgadget.gadgetbridge.service.devices.ultrahuman;

import static nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst.PREF_ULTRAHUMAN_NIGHT_SCAN_COUNT;
import static nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst.PREF_ULTRAHUMAN_NIGHT_SCAN_ENABLED;
import static nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst.PREF_ULTRAHUMAN_NIGHT_SCAN_END;
import static nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst.PREF_ULTRAHUMAN_NIGHT_SCAN_START;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;

import nodomain.freeyourgadget.gadgetbridge.util.Prefs;

/// The night heart scan settings of a device: the switch, the window of the night and the number of scans.
/// The scans are off until the user switches them on. The window is 23:00 to 07:00 and the number of scans six by default,
/// the same count as the official app's nightly readings.
public final class UltrahumanNightScanSettings {
    public static final String DEFAULT_START = "23:00";
    public static final String DEFAULT_END = "07:00";
    public static final int DEFAULT_COUNT = 6;

    private final boolean enabled;
    private final LocalTime start;
    private final LocalTime end;
    private final int count;

    private UltrahumanNightScanSettings(final boolean enabled, @NonNull final LocalTime start, @NonNull final LocalTime end,
                                        final int count) {
        this.enabled = enabled;
        this.start = start;
        this.end = end;
        this.count = count;
    }

    @NonNull
    public static UltrahumanNightScanSettings read(@NonNull final Prefs prefs) {
        return of(prefs.getBoolean(PREF_ULTRAHUMAN_NIGHT_SCAN_ENABLED, false),
                prefs.getString(PREF_ULTRAHUMAN_NIGHT_SCAN_START, DEFAULT_START),
                prefs.getString(PREF_ULTRAHUMAN_NIGHT_SCAN_END, DEFAULT_END),
                prefs.getInt(PREF_ULTRAHUMAN_NIGHT_SCAN_COUNT, DEFAULT_COUNT));
    }

    /// @param start the time as the time preference stores it, "HH:mm", the default if it is damaged
    @NonNull
    static UltrahumanNightScanSettings of(final boolean enabled, @Nullable final String start, @Nullable final String end,
                                          final int count) {
        return new UltrahumanNightScanSettings(enabled, parseTime(start, DEFAULT_START), parseTime(end, DEFAULT_END), count);
    }

    /// @return {@code true} for the preferences that make up the night heart scan settings
    public static boolean isSettingKey(@Nullable final String key) {
        return PREF_ULTRAHUMAN_NIGHT_SCAN_ENABLED.equals(key) || PREF_ULTRAHUMAN_NIGHT_SCAN_START.equals(key)
                || PREF_ULTRAHUMAN_NIGHT_SCAN_END.equals(key) || PREF_ULTRAHUMAN_NIGHT_SCAN_COUNT.equals(key);
    }

    public boolean isEnabled() {
        return enabled;
    }

    /// @return the planner, {@code null} if the night scans are off or the window or the number of scans is not valid
    @Nullable
    public UltrahumanNightScanPlanner planner(@NonNull final ZoneId zone) {
        return enabled ? UltrahumanNightScanPlanner.create(start, end, count, zone) : null;
    }

    @NonNull
    private static LocalTime parseTime(@Nullable final String text, @NonNull final String fallback) {
        try {
            return LocalTime.parse(text == null ? fallback : text.trim());
        } catch (final DateTimeParseException e) {
            return LocalTime.parse(fallback);
        }
    }
}
