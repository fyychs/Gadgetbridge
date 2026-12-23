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

import androidx.annotation.NonNull;

import nodomain.freeyourgadget.gadgetbridge.model.BatteryState;

/**
 * Whether the ring charges, from the state it reports. Its state byte says {@code 0x03} (charging) and
 * {@code 0x00} (normal). The byte can stay at charging after the ring left its charger: in one observed case the level
 * fell from 52 % to 49 % within two minutes and stayed there for 20 minutes while the ring still said it was charging. A
 * battery whose level falls does not charge, so the state shown follows the level within a charge: once the level
 * is {@link #FALL} points below the highest level of that charge, the ring counts as not charging until its level
 * goes above that highest level again. Readings jitter by one point (observed while charging, for example 52 to 51), so
 * one point is not taken as a fall. The raw state byte stays unchanged in the database.
 */
final class UltrahumanCharging {
    /// raw[5] of the state characteristic: not charging
    static final int STATE_NORMAL = 0x00;
    /// raw[5] of the state characteristic: charging (the ring can keep saying this after it left its charger)
    static final int STATE_CHARGING = 0x03;

    /// points below the highest level of the charge that mean the battery is not charging. One point is the jitter that
    /// was seen while charging, a fall of two points was not.
    static final int FALL = 2;

    /// the highest level since the ring said it charges, -1 outside a charge
    private int highest = -1;
    /// the level fell within the charge and has not gone above {@link #highest} since
    private boolean fell;

    /**
     * @param deviceState the state byte of the ring
     * @param level       the battery level in percent
     * @return the battery state to show, {@link BatteryState#UNKNOWN} for a state byte that is not known
     */
    @NonNull
    BatteryState stateOf(final int deviceState, final int level) {
        if (deviceState != STATE_CHARGING) {
            highest = -1;
            fell = false;
            return deviceState == STATE_NORMAL ? BatteryState.BATTERY_NORMAL : BatteryState.UNKNOWN;
        }

        if (level > highest) {
            highest = level;
            fell = false;
        } else if (level <= highest - FALL) {
            fell = true;
        }
        if (fell) {
            return BatteryState.BATTERY_NORMAL;
        }
        return level > 99 ? BatteryState.BATTERY_CHARGING_FULL : BatteryState.BATTERY_CHARGING;
    }
}
