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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.Instant;

import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst;
import nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants;

/**
 * All data is synthetic: times are milliseconds from an arbitrary start of the series.
 */
public class UltrahumanSleepScanSettingsTest {
    private static final long MINUTE = 60_000L;
    private static final long HOUR = 60 * MINUTE;
    private static final long START = 1_700_000_000_000L;

    @Test
    public void theDefaultsAreAnHourAndThreeQuartersOfAnHour() {
        assertEquals(60, UltrahumanSleepScanSettings.DEFAULT_DELAY_MINUTES);
        assertEquals(45, UltrahumanSleepScanSettings.DEFAULT_INTERVAL_MINUTES);
    }

    @Test
    public void withoutAStartNoSeriesRuns() {
        for (final long none : new long[]{0, -1}) {
            final UltrahumanSleepScanSettings settings = UltrahumanSleepScanSettings.of(none, 60, 45, 6);
            assertFalse(settings.hasStart());
            assertNull(settings.planner(START));
        }
    }

    @Test
    public void aSeriesRunsFromItsStartUntilItsEnd() {
        final UltrahumanSleepScanSettings settings = UltrahumanSleepScanSettings.of(START, 60, 45, 6);
        assertTrue(settings.hasStart());

        // 60 + 5 * 45 + 45 minutes
        final long end = START + 330 * MINUTE;
        for (final long now : new long[]{START, START + 1, START + 59 * MINUTE, START + 60 * MINUTE, START + 200 * MINUTE, end - 1}) {
            final UltrahumanSleepScanPlanner planner = settings.planner(now);
            assertNotNull("at " + (now - START), planner);
            assertEquals(6, planner.getCount());
            assertEquals(Instant.ofEpochMilli(end), planner.end());
            assertEquals(Instant.ofEpochMilli(START + 60 * MINUTE), planner.next(Instant.ofEpochMilli(START)));
        }
        assertNull(settings.planner(end));
        assertNull(settings.planner(end + HOUR));
        // it is over, but the start is still kept until it is cleared
        assertTrue(settings.hasStart());
    }

    @Test
    public void aSeriesThatIsMuchOlderThanAnySeriesIsOver() {
        // a delay of 20 hours is more than the settings allow, so the series would still run without the limit
        final UltrahumanSleepScanSettings settings = UltrahumanSleepScanSettings.of(START, 20 * 60, 45, 4);
        assertNotNull(settings.planner(START + 16 * HOUR));
        assertNull(settings.planner(START + 16 * HOUR + 1));
        assertNull(settings.planner(START + 17 * HOUR));
    }

    @Test
    public void theLongestSeriesIsOverBeforeTheLimit() {
        // 120 + 7 * 90 + 90 minutes
        final long longest = (120 + 7 * 90 + 90) * MINUTE;
        assertTrue(longest < UltrahumanSleepScanSettings.MAX_AGE_MILLIS);
        final UltrahumanSleepScanSettings settings = UltrahumanSleepScanSettings.of(START, 120, 90, 8);
        assertNotNull(settings.planner(START + longest - 1));
        assertNull(settings.planner(START + longest));
    }

    @Test
    public void aStartInTheFutureIsNotASeries() {
        final UltrahumanSleepScanSettings settings = UltrahumanSleepScanSettings.of(START, 60, 45, 6);
        // the clock was set back a little
        assertNotNull(settings.planner(START - 30_000L));
        assertNull(settings.planner(START - 2 * MINUTE));
        assertNull(settings.planner(START - 5 * HOUR));
    }

    @Test
    public void aDamagedDelayOrIntervalIsTheDefault() {
        final UltrahumanSleepScanSettings settings = UltrahumanSleepScanSettings.of(START, -5, 0, 3);
        final UltrahumanSleepScanPlanner planner = settings.planner(START);
        assertNotNull(planner);

        final Instant first = planner.next(Instant.ofEpochMilli(START));
        assertEquals(Instant.ofEpochMilli(START + 60 * MINUTE), first);
        assertEquals(Instant.ofEpochMilli(START + 105 * MINUTE), planner.slotEnd(first));
        assertEquals(Instant.ofEpochMilli(START + 60 * MINUTE + 2 * 45 * MINUTE + 45 * MINUTE), planner.end());

        // no delay at all is a choice, not damage
        assertEquals(Instant.ofEpochMilli(START + 45 * MINUTE),
                UltrahumanSleepScanSettings.of(START, 0, 45, 3).planner(START).next(Instant.ofEpochMilli(START)));
    }

    @Test
    public void aNumberOfScansOutOfRangeIsNoSeries() {
        assertNull(UltrahumanSleepScanSettings.of(START, 60, 45, 0).planner(START));
        assertNull(UltrahumanSleepScanSettings.of(START, 60, 45, 9).planner(START));
        assertNotNull(UltrahumanSleepScanSettings.of(START, 60, 45, 1).planner(START));
        assertNotNull(UltrahumanSleepScanSettings.of(START, 60, 45, 8).planner(START));
    }

    @Test
    public void onlyTheDelayAndTheIntervalAreSettingsOfTheSeries() {
        assertTrue(UltrahumanSleepScanSettings.isSettingKey(DeviceSettingsPreferenceConst.PREF_ULTRAHUMAN_SLEEP_SCAN_DELAY));
        assertTrue(UltrahumanSleepScanSettings.isSettingKey(DeviceSettingsPreferenceConst.PREF_ULTRAHUMAN_SLEEP_SCAN_INTERVAL));
        // the number of scans belongs to the night heart scans, whose settings tell about it
        assertFalse(UltrahumanSleepScanSettings.isSettingKey(DeviceSettingsPreferenceConst.PREF_ULTRAHUMAN_NIGHT_SCAN_COUNT));
        assertTrue(UltrahumanNightScanSettings.isSettingKey(DeviceSettingsPreferenceConst.PREF_ULTRAHUMAN_NIGHT_SCAN_COUNT));
        // the start is kept by Gadgetbridge itself, a change of it is no setting
        assertFalse(UltrahumanSleepScanSettings.isSettingKey(UltrahumanConstants.PREF_SLEEP_SCAN_START));
        assertFalse(UltrahumanSleepScanSettings.isSettingKey(null));
    }
}
