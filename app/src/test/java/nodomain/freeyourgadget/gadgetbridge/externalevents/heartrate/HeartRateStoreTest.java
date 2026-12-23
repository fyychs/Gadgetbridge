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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;

import org.junit.Test;

import java.util.Collections;
import java.util.Objects;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.database.DBHelper;
import nodomain.freeyourgadget.gadgetbridge.devices.test.TestDeviceConst;
import nodomain.freeyourgadget.gadgetbridge.entities.Device;
import nodomain.freeyourgadget.gadgetbridge.entities.GenericHeartRateSample;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;

/// All values are synthetic.
public class HeartRateStoreTest extends TestBase {
    private static final String ADDRESS = "00:11:22:33:44:55";

    private static HeartRateReply.Value value(final int heartRate, final long timeMillis) {
        return new HeartRateReply.Value(heartRate, timeMillis, false);
    }

    @Test
    public void theNewerOfTwoValuesIsChosen() {
        final HeartRateReply.Value older = value(60, 1_000L);
        final HeartRateReply.Value newer = value(80, 2_000L);

        assertSame(newer, HeartRateStore.newer(older, newer));
        assertSame(newer, HeartRateStore.newer(newer, older));
    }

    @Test
    public void aValueFromTheSameTimeKeepsTheFirstOne() {
        final HeartRateReply.Value first = value(60, 1_000L);
        final HeartRateReply.Value second = value(80, 1_000L);

        assertSame(first, HeartRateStore.newer(first, second));
    }

    @Test
    public void aMissingValueLeavesTheOtherOne() {
        final HeartRateReply.Value one = value(60, 1_000L);

        assertSame(one, HeartRateStore.newer(one, null));
        assertSame(one, HeartRateStore.newer(null, one));
        assertNull(HeartRateStore.newer(null, null));
    }

    @Test
    public void theLatestHeartRateSampleOfTheDeviceIsRead() {
        final GBDevice device = deviceWithOnlyAHeartRate(ADDRESS);
        final Device dbDevice = DBHelper.getDevice(device, daoSession);
        final long now = System.currentTimeMillis();
        insert(dbDevice, now - 7_200_000L, 70);
        insert(dbDevice, now - 3_600_000L, 64);
        insert(dbDevice, now - 10_800_000L, 90);
        // another device
        insert(DBHelper.getDevice(deviceWithOnlyAHeartRate("00:11:22:33:44:66"), daoSession), now - 60_000L, 111);

        final HeartRateReply.Value latest = HeartRateStore.latest(device);

        assertEquals(64, latest.heartRate);
        assertEquals(now - 3_600_000L, latest.timeMillis);
        assertFalse(latest.live);
    }

    @Test
    public void aValueThatIsNoHeartRateIsNeverTheLatest() {
        final GBDevice device = deviceWithOnlyAHeartRate(ADDRESS);
        final Device dbDevice = DBHelper.getDevice(device, daoSession);
        final long now = System.currentTimeMillis();
        insert(dbDevice, now - 7_200_000L, 70);
        // the sensor had no reading, and a value that is higher than any heart rate
        insert(dbDevice, now - 3_600_000L, 0);
        insert(dbDevice, now - 1_800_000L, 255);

        assertEquals(70, HeartRateStore.latest(device).heartRate);
    }

    @Test
    public void aDeviceWithoutSamplesHasNoLatestValue() {
        final GBDevice device = deviceWithOnlyAHeartRate(ADDRESS);
        DBHelper.getDevice(device, daoSession);

        assertNull(HeartRateStore.latest(device));
    }

    @Test
    public void aDeviceThatIsNotInTheDatabaseHasNoLatestValue() {
        assertNull(HeartRateStore.latest(deviceWithOnlyAHeartRate("00:11:22:33:44:99")));
    }

    /// The test device would generate activity samples with random heart rates, which is not what is looked at here
    private GBDevice deviceWithOnlyAHeartRate(final String address) {
        GBApplication.getDeviceSpecificSharedPrefs(address).edit()
                .putStringSet(TestDeviceConst.PREF_TEST_FEATURES, Collections.singleton("HEART_RATE_MEASUREMENT"))
                .commit();
        return createDummyGDevice(address);
    }

    private void insert(final Device device, final long timeMillis, final int heartRate) {
        final GenericHeartRateSample sample = new GenericHeartRateSample();
        sample.setTimestamp(timeMillis);
        sample.setDeviceId(Objects.requireNonNull(device.getId()));
        sample.setUserId(Objects.requireNonNull(DBHelper.getUser(daoSession).getId()));
        sample.setHeartRate(heartRate);
        daoSession.getGenericHeartRateSampleDao().insert(sample);
    }
}
