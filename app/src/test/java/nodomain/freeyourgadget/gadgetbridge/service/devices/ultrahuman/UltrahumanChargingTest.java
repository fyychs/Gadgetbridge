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

import org.junit.Test;

import nodomain.freeyourgadget.gadgetbridge.model.BatteryState;

public class UltrahumanChargingTest {
    private static final int NORMAL = UltrahumanCharging.STATE_NORMAL;
    private static final int CHARGING = UltrahumanCharging.STATE_CHARGING;

    @Test
    public void theStateByteIsShownAsItIs() {
        final UltrahumanCharging charging = new UltrahumanCharging();

        assertEquals(BatteryState.BATTERY_NORMAL, charging.stateOf(NORMAL, 40));
        assertEquals(BatteryState.BATTERY_CHARGING, charging.stateOf(CHARGING, 41));
        assertEquals(BatteryState.BATTERY_CHARGING, charging.stateOf(CHARGING, 42));
        assertEquals(BatteryState.BATTERY_CHARGING_FULL, charging.stateOf(CHARGING, 100));
        assertEquals(BatteryState.UNKNOWN, charging.stateOf(0x07, 100));
    }

    @Test
    public void aLevelOnePointLowerIsJitter() {
        final UltrahumanCharging charging = new UltrahumanCharging();
        charging.stateOf(CHARGING, 30);
        charging.stateOf(CHARGING, 31);

        assertEquals(BatteryState.BATTERY_CHARGING, charging.stateOf(CHARGING, 30));
        assertEquals(BatteryState.BATTERY_CHARGING, charging.stateOf(CHARGING, 31));
    }

    @Test
    public void aFallingLevelIsNotChargingUntilItPassesTheHighestLevel() {
        final UltrahumanCharging charging = new UltrahumanCharging();
        for (int level = 20; level <= 31; level++) {
            assertEquals(BatteryState.BATTERY_CHARGING, charging.stateOf(CHARGING, level));
        }

        // off the charger, the ring still says it charges
        assertEquals(BatteryState.BATTERY_NORMAL, charging.stateOf(CHARGING, 29));
        assertEquals(BatteryState.BATTERY_NORMAL, charging.stateOf(CHARGING, 28));
        // jitter back up to the highest level is no charge yet
        assertEquals(BatteryState.BATTERY_NORMAL, charging.stateOf(CHARGING, 31));
        assertEquals(BatteryState.BATTERY_NORMAL, charging.stateOf(CHARGING, 30));

        // back on the charger: above the highest level
        assertEquals(BatteryState.BATTERY_CHARGING, charging.stateOf(CHARGING, 32));
        assertEquals(BatteryState.BATTERY_CHARGING, charging.stateOf(CHARGING, 31));
    }

    @Test
    public void aFullRingThatLeftTheChargerIsNotCharging() {
        final UltrahumanCharging charging = new UltrahumanCharging();

        assertEquals(BatteryState.BATTERY_CHARGING_FULL, charging.stateOf(CHARGING, 100));
        assertEquals(BatteryState.BATTERY_CHARGING_FULL, charging.stateOf(CHARGING, 99 + 1));
        assertEquals(BatteryState.BATTERY_NORMAL, charging.stateOf(CHARGING, 98));
    }

    @Test
    public void aNewChargeStartsAfresh() {
        final UltrahumanCharging charging = new UltrahumanCharging();
        charging.stateOf(CHARGING, 60);
        assertEquals(BatteryState.BATTERY_NORMAL, charging.stateOf(CHARGING, 57));

        assertEquals(BatteryState.BATTERY_NORMAL, charging.stateOf(NORMAL, 50));
        assertEquals(BatteryState.BATTERY_CHARGING, charging.stateOf(CHARGING, 45));
        assertEquals(BatteryState.BATTERY_CHARGING, charging.stateOf(CHARGING, 46));
    }
}
