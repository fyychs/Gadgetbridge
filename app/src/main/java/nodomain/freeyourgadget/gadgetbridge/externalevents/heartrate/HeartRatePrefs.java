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

/**
 * The preferences that decide whether other apps may ask for the heart rate, and the one that shows who did. The keys are
 * those of the settings screens. Both switches are off when they are not set, so no other app gets a heart rate until the
 * user allows it twice: in the Intent API settings and for the device.
 */
public final class HeartRatePrefs {
    private HeartRatePrefs() {
    }

    /// global preference of the Intent API: other apps may ask for the heart rate and for the devices that may be asked
    public static final String INTENT_API_ALLOW_HEART_RATE = "intent_api_allow_heart_rate";
    /// device preference: other apps may read the heart rate of this device
    public static final String THIRD_PARTY_APPS_HEART_RATE = "third_party_apps_heart_rate";
    /// the line below that switch, it shows the last request and stores nothing
    public static final String THIRD_PARTY_APPS_HEART_RATE_LAST = "third_party_apps_heart_rate_last";
    /// device preference: the package of the app that asked for the heart rate of this device last
    public static final String THIRD_PARTY_APPS_HEART_RATE_LAST_ASKER = "third_party_apps_heart_rate_last_asker";
    /// device preference: when that app asked, in milliseconds since the epoch
    public static final String THIRD_PARTY_APPS_HEART_RATE_LAST_ASKED = "third_party_apps_heart_rate_last_asked";
}
