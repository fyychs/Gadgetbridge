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

import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.ACTION_AIRPLANE_MODE;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.ACTION_CHANGE_EXERCISE;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.ACTION_HEART_SCAN_QUERY;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.ACTION_HEART_SCAN_START;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.ACTION_SLEEP_SCANS_START;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.ACTION_SLEEP_SCANS_STOP;

import androidx.annotation.Nullable;

/**
 * What other apps may do with the ring. The broadcasts that start a scan, change the mode or switch on the airplane mode
 * only get through from outside if the user allowed it, see {@code PREF_ULTRAHUMAN_ALLOW_APP_CONTROL}. The query for the
 * heart rate is not one of them: the Intent API of Gadgetbridge answers it, with switches of its own.
 * <p>
 * The receiver has to be exported for other apps to reach it, and an exported receiver without a permission accepts
 * these actions from any app. So the gate is a setting, off by default: switching the modes of the ring from another app
 * is something the user turns on knowingly.
 * <p>
 * Gadgetbridge's own screens don't pass this gate: they send the same actions as local broadcasts, which no other app can
 * send, and the device support receives those with a second receiver, see {@link #INTERNAL_ACTIONS}.
 * Pure Java without any Android dependency.
 */
final class UltrahumanAppAccess {
    /// the actions that start something on the ring, change its mode or ask for its state
    static final String[] CONTROL_ACTIONS = {
            ACTION_AIRPLANE_MODE,
            ACTION_CHANGE_EXERCISE,
            ACTION_HEART_SCAN_START,
            ACTION_HEART_SCAN_QUERY,
            ACTION_SLEEP_SCANS_START,
            ACTION_SLEEP_SCANS_STOP,
    };

    /// what the exported receiver listens to: every action that another app may send
    static final String[] EXPORTED_ACTIONS = CONTROL_ACTIONS;

    /// what the local receiver listens to: the actions that the screens of Gadgetbridge send, which need no switch
    static final String[] INTERNAL_ACTIONS = CONTROL_ACTIONS;

    private UltrahumanAppAccess() {
    }

    static boolean isControlAction(@Nullable final String action) {
        for (final String control : CONTROL_ACTIONS) {
            if (control.equals(action)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Decides about a broadcast that came from outside.
     *
     * @param action         the action of the broadcast
     * @param controlAllowed the switch "other apps may control the ring"
     * @return {@code true} if the device support handles the broadcast
     */
    static boolean isAllowed(@Nullable final String action, final boolean controlAllowed) {
        return controlAllowed && isControlAction(action);
    }
}
