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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.content.SharedPreferences;

import org.junit.Test;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;
import nodomain.freeyourgadget.gadgetbridge.util.Prefs;

/// All values are synthetic.
public class HeartRateLastRequestTest extends TestBase {
    private static final String ADDRESS = "00:11:22:33:44:55";

    private SharedPreferences devicePrefs() {
        return GBApplication.getDeviceSpecificSharedPrefs(ADDRESS);
    }

    @Override
    public void setUp() throws Exception {
        super.setUp();
        devicePrefs().edit().clear().commit();
    }

    @Test
    public void withoutARequestTheLineSaysSo() {
        assertEquals("No request yet", HeartRateLastRequest.describe(getContext(), new Prefs(devicePrefs())));
    }

    @Test
    public void theLineNamesTheAskerAndTheTime() {
        devicePrefs().edit()
                .putString(HeartRatePrefs.THIRD_PARTY_APPS_HEART_RATE_LAST_ASKER, "org.example.asker")
                .putLong(HeartRatePrefs.THIRD_PARTY_APPS_HEART_RATE_LAST_ASKED, 1_700_000_000_000L)
                .commit();

        final String line = HeartRateLastRequest.describe(getContext(), new Prefs(devicePrefs()));

        assertTrue(line, line.startsWith("Last request: org.example.asker, "));
        assertTrue(line, line.length() > "Last request: org.example.asker, ".length());
    }

    @Test
    public void anAskerWithoutATimeIsNoRequest() {
        devicePrefs().edit().putString(HeartRatePrefs.THIRD_PARTY_APPS_HEART_RATE_LAST_ASKER, "org.example.asker").commit();

        assertEquals("No request yet", HeartRateLastRequest.describe(getContext(), new Prefs(devicePrefs())));
    }

    @Test
    public void thePreferenceKeysAreThoseOfTheScreen() {
        assertEquals("intent_api_allow_heart_rate", HeartRatePrefs.INTENT_API_ALLOW_HEART_RATE);
        assertEquals("third_party_apps_heart_rate", HeartRatePrefs.THIRD_PARTY_APPS_HEART_RATE);
        assertEquals("third_party_apps_heart_rate_last", HeartRatePrefs.THIRD_PARTY_APPS_HEART_RATE_LAST);
        assertEquals("third_party_apps_heart_rate_last_asker", HeartRatePrefs.THIRD_PARTY_APPS_HEART_RATE_LAST_ASKER);
        assertEquals("third_party_apps_heart_rate_last_asked", HeartRatePrefs.THIRD_PARTY_APPS_HEART_RATE_LAST_ASKED);
    }
}
