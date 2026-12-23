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
import static nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst.PREF_ULTRAHUMAN_SLEEP_SCAN_DELAY;
import static nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst.PREF_ULTRAHUMAN_SLEEP_SCAN_INTERVAL;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.PREF_SLEEP_SCAN_START;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.time.Instant;

import nodomain.freeyourgadget.gadgetbridge.util.Prefs;

/**
 * The series of heart scans that starts when the user goes to sleep: the delay and the interval of the settings, the
 * number of scans of the night heart scans, and when the series was started, which is kept in the device preferences
 * so that the series goes on after a reconnect, a restart of Gadgetbridge or of the phone.
 */
public final class UltrahumanSleepScanSettings {
    public static final int DEFAULT_DELAY_MINUTES = 60;
    public static final int DEFAULT_INTERVAL_MINUTES = 45;

    /// a series that was started longer ago is over, whatever its settings say: even the longest series is shorter. With the
    /// longest delay (120 min), 8 scans and the longest interval (90 min) it is over after 14 h, so 16 h leaves a margin. A
    /// damaged delay or interval that is far larger than the settings offer can't keep a series going for days.
    static final long MAX_AGE_MILLIS = 16 * 60 * 60_000L;
    /// the clock may have been set back a little since the start, but not much
    static final long CLOCK_TOLERANCE_MILLIS = 60_000L;

    private final long startMillis;
    private final int delayMinutes;
    private final int intervalMinutes;
    private final int count;

    private UltrahumanSleepScanSettings(final long startMillis, final int delayMinutes, final int intervalMinutes, final int count) {
        this.startMillis = startMillis;
        this.delayMinutes = delayMinutes;
        this.intervalMinutes = intervalMinutes;
        this.count = count;
    }

    @NonNull
    public static UltrahumanSleepScanSettings read(@NonNull final Prefs prefs) {
        return of(prefs.getLong(PREF_SLEEP_SCAN_START, 0),
                prefs.getInt(PREF_ULTRAHUMAN_SLEEP_SCAN_DELAY, DEFAULT_DELAY_MINUTES),
                prefs.getInt(PREF_ULTRAHUMAN_SLEEP_SCAN_INTERVAL, DEFAULT_INTERVAL_MINUTES),
                prefs.getInt(PREF_ULTRAHUMAN_NIGHT_SCAN_COUNT, UltrahumanNightScanSettings.DEFAULT_COUNT));
    }

    /// @param startMillis when the series was started, 0 or less if none was; a damaged delay or interval is the default
    @NonNull
    static UltrahumanSleepScanSettings of(final long startMillis, final int delayMinutes, final int intervalMinutes, final int count) {
        return new UltrahumanSleepScanSettings(startMillis,
                delayMinutes >= 0 ? delayMinutes : DEFAULT_DELAY_MINUTES,
                intervalMinutes > 0 ? intervalMinutes : DEFAULT_INTERVAL_MINUTES,
                count);
    }

    /// @return {@code true} for the preferences that make up the settings of the series, besides the number of scans
    public static boolean isSettingKey(@Nullable final String key) {
        return PREF_ULTRAHUMAN_SLEEP_SCAN_DELAY.equals(key) || PREF_ULTRAHUMAN_SLEEP_SCAN_INTERVAL.equals(key);
    }

    /// Remembers that a series starts now.
    public static void saveStart(@NonNull final Prefs prefs, final long startMillis) {
        prefs.getPreferences().edit().putLong(PREF_SLEEP_SCAN_START, startMillis).apply();
    }

    /// Forgets the series, it is over or was stopped.
    public static void clearStart(@NonNull final Prefs prefs) {
        prefs.getPreferences().edit().remove(PREF_SLEEP_SCAN_START).apply();
    }

    /// @return {@code true} if a start is kept, whether the series is over or not
    public boolean hasStart() {
        return startMillis > 0;
    }

    /**
     * @param nowMillis the current time
     * @return the planner of the series that runs, {@code null} if none does: it was not started, it is over, or its start
     * can't be right, as it is much older than any series or in the future
     */
    @Nullable
    public UltrahumanSleepScanPlanner planner(final long nowMillis) {
        final long age = nowMillis - startMillis;
        if (!hasStart() || age > MAX_AGE_MILLIS || age < -CLOCK_TOLERANCE_MILLIS) {
            return null;
        }
        final UltrahumanSleepScanPlanner planner = UltrahumanSleepScanPlanner.create(Instant.ofEpochMilli(startMillis), delayMinutes,
                intervalMinutes, count);
        return planner == null || !Instant.ofEpochMilli(nowMillis).isBefore(planner.end()) ? null : planner;
    }
}
