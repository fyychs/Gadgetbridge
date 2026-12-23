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
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.ACTION_EXERCISE_UPDATE;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.ACTION_HEART_SCAN_QUERY;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.ACTION_HEART_SCAN_START;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.ACTION_HEART_SCAN_UPDATE;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.ACTION_NIGHT_SCAN;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.ACTION_SLEEP_SCANS_START;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.ACTION_SLEEP_SCANS_STOP;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;

public class UltrahumanAppAccessTest {
    private static final String[] CONTROL = {
            ACTION_AIRPLANE_MODE,
            ACTION_CHANGE_EXERCISE,
            ACTION_HEART_SCAN_START,
            ACTION_HEART_SCAN_QUERY,
            ACTION_SLEEP_SCANS_START,
            ACTION_SLEEP_SCANS_STOP,
    };

    @Test
    public void everyActionThatControlsTheRingNeedsTheSwitch() {
        for (final String action : CONTROL) {
            assertTrue(action, UltrahumanAppAccess.isControlAction(action));
            assertTrue(action, UltrahumanAppAccess.isAllowed(action, true));
            assertFalse(action, UltrahumanAppAccess.isAllowed(action, false));
        }
    }

    @Test
    public void theHeartRateQueryIsNotAnActionOfTheRingAnymore() {
        // the Intent API of Gadgetbridge answers it, with switches of its own
        final String query = "nodomain.freeyourgadget.gadgetbridge.ultrahuman.action.HEART_RATE_QUERY";
        assertFalse(UltrahumanAppAccess.isControlAction(query));
        assertFalse(UltrahumanAppAccess.isAllowed(query, true));
        assertFalse(UltrahumanAppAccess.isAllowed(query, false));
        assertFalse(Arrays.asList(UltrahumanAppAccess.EXPORTED_ACTIONS).contains(query));
    }

    @Test
    public void anythingElseIsIgnoredWhateverTheSwitchSays() {
        final String[] others = {null, "", "android.intent.action.BOOT_COMPLETED", ACTION_HEART_SCAN_UPDATE,
                ACTION_EXERCISE_UPDATE, ACTION_NIGHT_SCAN};
        for (final String action : others) {
            assertFalse(String.valueOf(action), UltrahumanAppAccess.isControlAction(action));
            assertFalse(String.valueOf(action), UltrahumanAppAccess.isAllowed(action, true));
            assertFalse(String.valueOf(action), UltrahumanAppAccess.isAllowed(action, false));
        }
    }

    @Test
    public void theExportedActionsAreTheControlActions() {
        assertEquals(new HashSet<>(Arrays.asList(CONTROL)), new HashSet<>(Arrays.asList(UltrahumanAppAccess.EXPORTED_ACTIONS)));
        assertEquals(CONTROL.length, UltrahumanAppAccess.EXPORTED_ACTIONS.length);
    }

    @Test
    public void theScreensOfGadgetbridgeKeepTheirActions() {
        assertEquals(new HashSet<>(Arrays.asList(CONTROL)), new HashSet<>(Arrays.asList(UltrahumanAppAccess.INTERNAL_ACTIONS)));
        assertEquals(CONTROL.length, UltrahumanAppAccess.INTERNAL_ACTIONS.length);
    }

    @Test
    public void theActionNamesAreTheContractOfTheOtherApps() {
        // other apps send these as strings: they are never renamed
        final String prefix = "nodomain.freeyourgadget.gadgetbridge.ultrahuman.action.";
        assertEquals(prefix + "AIRPLANE_MODE", ACTION_AIRPLANE_MODE);
        assertEquals(prefix + "CHANGE_EXERCISE", ACTION_CHANGE_EXERCISE);
        assertEquals(prefix + "HEART_SCAN_START", ACTION_HEART_SCAN_START);
        assertEquals(prefix + "HEART_SCAN_QUERY", ACTION_HEART_SCAN_QUERY);
        assertEquals(prefix + "SLEEP_SCANS_START", ACTION_SLEEP_SCANS_START);
        assertEquals(prefix + "SLEEP_SCANS_STOP", ACTION_SLEEP_SCANS_STOP);
    }
}
