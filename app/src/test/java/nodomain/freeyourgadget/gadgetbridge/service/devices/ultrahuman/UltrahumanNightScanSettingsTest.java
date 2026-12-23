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

import java.time.LocalTime;
import java.time.ZoneOffset;

/**
 * All data is synthetic.
 */
public class UltrahumanNightScanSettingsTest {
    @Test
    public void theNightScansAreOffByDefaultWithTheWindowOfTheNight() {
        final UltrahumanNightScanSettings off = UltrahumanNightScanSettings.of(false, UltrahumanNightScanSettings.DEFAULT_START,
                UltrahumanNightScanSettings.DEFAULT_END, UltrahumanNightScanSettings.DEFAULT_COUNT);
        assertFalse(off.isEnabled());
        assertNull(off.planner(ZoneOffset.UTC));

        assertEquals("23:00", UltrahumanNightScanSettings.DEFAULT_START);
        assertEquals("07:00", UltrahumanNightScanSettings.DEFAULT_END);
        assertEquals(6, UltrahumanNightScanSettings.DEFAULT_COUNT);
    }

    @Test
    public void theSettingsMakeThePlanner() {
        final UltrahumanNightScanSettings settings = UltrahumanNightScanSettings.of(true, "22:30", "06:15", 4);
        assertTrue(settings.isEnabled());

        final UltrahumanNightScanPlanner planner = settings.planner(ZoneOffset.UTC);
        assertNotNull(planner);
        assertEquals(LocalTime.of(22, 30), planner.getStart());
        assertEquals(LocalTime.of(6, 15), planner.getEnd());
        assertEquals(4, planner.getCount());
        assertEquals(ZoneOffset.UTC, planner.getZone());
    }

    @Test
    public void aDamagedTimeIsTheDefault() {
        for (final String damaged : new String[]{null, "", "late", "25:00", "7:00", "12-30"}) {
            final UltrahumanNightScanPlanner planner = UltrahumanNightScanSettings.of(true, damaged, damaged, 6).planner(ZoneOffset.UTC);
            assertNotNull(damaged, planner);
            assertEquals(damaged, LocalTime.of(23, 0), planner.getStart());
            assertEquals(damaged, LocalTime.of(7, 0), planner.getEnd());
        }
    }

    @Test
    public void theSameStartAndEndHaveNoPlanner() {
        assertNull(UltrahumanNightScanSettings.of(true, "23:00", "23:00", 6).planner(ZoneOffset.UTC));
    }

    @Test
    public void aNumberOfScansOutOfRangeHasNoPlanner() {
        assertNull(UltrahumanNightScanSettings.of(true, "23:00", "07:00", 0).planner(ZoneOffset.UTC));
        assertNull(UltrahumanNightScanSettings.of(true, "23:00", "07:00", 9).planner(ZoneOffset.UTC));
        assertNotNull(UltrahumanNightScanSettings.of(true, "23:00", "07:00", 1).planner(ZoneOffset.UTC));
        assertNotNull(UltrahumanNightScanSettings.of(true, "23:00", "07:00", 8).planner(ZoneOffset.UTC));
    }

    @Test
    public void onlyTheNightScanPreferencesAreSettingKeys() {
        assertTrue(UltrahumanNightScanSettings.isSettingKey("ultrahuman_night_scan_enabled"));
        assertTrue(UltrahumanNightScanSettings.isSettingKey("ultrahuman_night_scan_start"));
        assertTrue(UltrahumanNightScanSettings.isSettingKey("ultrahuman_night_scan_end"));
        assertTrue(UltrahumanNightScanSettings.isSettingKey("ultrahuman_night_scan_count"));
        assertFalse(UltrahumanNightScanSettings.isSettingKey("ultrahuman_battery_mode"));
        assertFalse(UltrahumanNightScanSettings.isSettingKey("time_sync"));
        assertFalse(UltrahumanNightScanSettings.isSettingKey(null));
    }
}
