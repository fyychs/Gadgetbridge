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
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;

import nodomain.freeyourgadget.gadgetbridge.externalevents.heartrate.HeartRatePrefs;

/// All values are synthetic.
public class UltrahumanHeartRateMigrationTest {
    private static final String OLD_ALLOW = "ultrahuman_allow_app_heart_rate";
    private static final String OLD_ASKER = "ultrahuman_last_heart_rate_asker";
    private static final String OLD_ASKED = "ultrahuman_last_heart_rate_asked";
    private static final String NEW_ALLOW = "third_party_apps_heart_rate";
    private static final String NEW_ASKER = "third_party_apps_heart_rate_last_asker";
    private static final String NEW_ASKED = "third_party_apps_heart_rate_last_asked";

    private static Map<String, Object> prefs(final Object... keysAndValues) {
        final Map<String, Object> map = new HashMap<>();
        for (int i = 0; i < keysAndValues.length; i += 2) {
            map.put((String) keysAndValues[i], keysAndValues[i + 1]);
        }
        return map;
    }

    @Test
    public void theNamesOfTheKeysAreTheOnesThatWereStored() {
        // a user's settings on disk: the old keys never change, and the new ones are those of every device
        assertEquals(OLD_ALLOW, UltrahumanHeartRateMigration.OLD_ALLOW);
        assertEquals(OLD_ASKER, UltrahumanHeartRateMigration.OLD_LAST_ASKER);
        assertEquals(OLD_ASKED, UltrahumanHeartRateMigration.OLD_LAST_ASKED);
        assertEquals(NEW_ALLOW, HeartRatePrefs.THIRD_PARTY_APPS_HEART_RATE);
        assertEquals(NEW_ASKER, HeartRatePrefs.THIRD_PARTY_APPS_HEART_RATE_LAST_ASKER);
        assertEquals(NEW_ASKED, HeartRatePrefs.THIRD_PARTY_APPS_HEART_RATE_LAST_ASKED);
    }

    @Test
    public void nothingChangesWithoutTheOldKeys() {
        assertTrue(UltrahumanHeartRateMigration.decide(prefs()).isEmpty());
        assertTrue(UltrahumanHeartRateMigration.decide(prefs(NEW_ALLOW, true, NEW_ASKER, "org.example.asker", NEW_ASKED, 5L,
                "time_sync", true)).isEmpty());
    }

    @Test
    public void anAllowedSwitchMovesToTheNewKey() {
        final UltrahumanHeartRateMigration.Edits edits = UltrahumanHeartRateMigration.decide(prefs(OLD_ALLOW, true));

        assertEquals(prefs(NEW_ALLOW, true), edits.put);
        assertEquals(new HashSet<>(Arrays.asList(OLD_ALLOW)), edits.remove);
    }

    @Test
    public void aSwitchThatIsOffMovesAsWell() {
        final UltrahumanHeartRateMigration.Edits edits = UltrahumanHeartRateMigration.decide(prefs(OLD_ALLOW, false));

        assertEquals(prefs(NEW_ALLOW, false), edits.put);
        assertEquals(new HashSet<>(Arrays.asList(OLD_ALLOW)), edits.remove);
    }

    @Test
    public void aNewSwitchThatIsSetIsNotOverruled() {
        final UltrahumanHeartRateMigration.Edits edits = UltrahumanHeartRateMigration.decide(
                prefs(OLD_ALLOW, true, NEW_ALLOW, false));

        assertTrue(edits.put.isEmpty());
        // the old key is gone in any case, or it would be looked at again at the next connect
        assertEquals(new HashSet<>(Arrays.asList(OLD_ALLOW)), edits.remove);
    }

    @Test
    public void theLastAskerMovesWithItsTime() {
        final UltrahumanHeartRateMigration.Edits edits = UltrahumanHeartRateMigration.decide(
                prefs(OLD_ASKER, "org.example.asker", OLD_ASKED, 1_700_000_000_000L));

        assertEquals(prefs(NEW_ASKER, "org.example.asker", NEW_ASKED, 1_700_000_000_000L), edits.put);
        assertEquals(new HashSet<>(Arrays.asList(OLD_ASKER, OLD_ASKED)), edits.remove);
    }

    @Test
    public void aNewerRequestIsNotOverruledByTheOldOne() {
        final UltrahumanHeartRateMigration.Edits edits = UltrahumanHeartRateMigration.decide(
                prefs(OLD_ASKER, "org.example.old", OLD_ASKED, 1L, NEW_ASKER, "org.example.new", NEW_ASKED, 2L));

        assertTrue(edits.put.isEmpty());
        assertEquals(new HashSet<>(Arrays.asList(OLD_ASKER, OLD_ASKED)), edits.remove);
    }

    @Test
    public void allOldKeysMoveTogether() {
        final UltrahumanHeartRateMigration.Edits edits = UltrahumanHeartRateMigration.decide(
                prefs(OLD_ALLOW, true, OLD_ASKER, "org.example.asker", OLD_ASKED, 3L, "time_sync", true));

        assertEquals(prefs(NEW_ALLOW, true, NEW_ASKER, "org.example.asker", NEW_ASKED, 3L), edits.put);
        assertEquals(new HashSet<>(Arrays.asList(OLD_ALLOW, OLD_ASKER, OLD_ASKED)), edits.remove);
    }

    @Test
    public void aValueOfAnotherTypeIsDroppedAndNeverCopied() {
        final UltrahumanHeartRateMigration.Edits edits = UltrahumanHeartRateMigration.decide(
                prefs(OLD_ALLOW, "yes", OLD_ASKER, 4, OLD_ASKED, "now"));

        assertTrue(edits.put.isEmpty());
        assertEquals(new HashSet<>(Arrays.asList(OLD_ALLOW, OLD_ASKER, OLD_ASKED)), edits.remove);
    }

    @Test
    public void aMigratedPreferenceSetNeedsNothingMore() {
        // the second connect: the first pass left only the new keys
        final Map<String, Object> afterwards = prefs(NEW_ALLOW, true, NEW_ASKER, "org.example.asker", NEW_ASKED, 3L);
        assertTrue(UltrahumanHeartRateMigration.decide(afterwards).isEmpty());
    }
}
