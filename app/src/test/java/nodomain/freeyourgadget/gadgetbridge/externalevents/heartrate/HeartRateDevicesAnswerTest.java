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

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import android.content.Intent;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;

import nodomain.freeyourgadget.gadgetbridge.test.TestBase;

/// All devices are invented.
public class HeartRateDevicesAnswerTest extends TestBase {
    private static HeartRateDevicesAnswer.Entry entry(final String name, final String address, final boolean connected,
                                                      final boolean heartRate, final boolean allowed) {
        return new HeartRateDevicesAnswer.Entry(name, address, "TYPE_" + name, connected, heartRate, allowed);
    }

    private static final HeartRateDevicesAnswer.Entry RING = entry("Ring", "00:11:22:33:44:55", true, true, true);
    private static final HeartRateDevicesAnswer.Entry BAND = entry("Band", "00:11:22:33:44:66", false, true, true);
    private static final HeartRateDevicesAnswer.Entry NOT_ALLOWED = entry("Watch", "00:11:22:33:44:77", true, true, false);
    private static final HeartRateDevicesAnswer.Entry NO_HEART_RATE = entry("Lamp", "00:11:22:33:44:88", true, false, true);

    @Test
    public void onlyTheDevicesWithAHeartRateThatTheUserAllowedAreListed() {
        final HeartRateDevicesAnswer answer = HeartRateDevicesAnswer.of(true,
                Arrays.asList(NOT_ALLOWED, RING, NO_HEART_RATE, BAND));

        assertEquals(HeartRateStatus.OK, answer.status);
        assertArrayEquals(new String[]{"Ring", "Band"}, answer.names);
        assertArrayEquals(new String[]{"00:11:22:33:44:55", "00:11:22:33:44:66"}, answer.addresses);
        assertArrayEquals(new String[]{"TYPE_Ring", "TYPE_Band"}, answer.types);
        assertArrayEquals(new boolean[]{true, false}, answer.connected);
    }

    @Test
    public void withoutTheGlobalSwitchTheAnswerIsDisabledAndEmpty() {
        final HeartRateDevicesAnswer answer = HeartRateDevicesAnswer.of(false, Arrays.asList(RING, BAND));

        assertEquals(HeartRateStatus.DISABLED, answer.status);
        assertEquals(0, answer.names.length);
        assertEquals(0, answer.addresses.length);
        assertEquals(0, answer.types.length);
        assertEquals(0, answer.connected.length);
    }

    @Test
    public void withoutAllowedDevicesTheAnswerIsOkAndEmpty() {
        final HeartRateDevicesAnswer answer = HeartRateDevicesAnswer.of(true, Arrays.asList(NOT_ALLOWED, NO_HEART_RATE));

        assertEquals(HeartRateStatus.OK, answer.status);
        assertEquals(0, answer.addresses.length);
    }

    @Test
    public void theFillInHoldsTheParallelArraysAndNothingElse() {
        final Intent fillIn = new Intent();
        HeartRateDevicesAnswer.of(true, Arrays.asList(RING, BAND)).writeTo(fillIn);

        assertEquals(new HashSet<>(Arrays.asList("status", "deviceNames", "deviceAddresses", "deviceTypes", "deviceConnected")),
                fillIn.getExtras().keySet());
        assertEquals("OK", fillIn.getStringExtra("status"));
        assertArrayEquals(new String[]{"Ring", "Band"}, fillIn.getStringArrayExtra("deviceNames"));
        assertArrayEquals(new String[]{"00:11:22:33:44:55", "00:11:22:33:44:66"}, fillIn.getStringArrayExtra("deviceAddresses"));
        assertArrayEquals(new String[]{"TYPE_Ring", "TYPE_Band"}, fillIn.getStringArrayExtra("deviceTypes"));
        assertArrayEquals(new boolean[]{true, false}, fillIn.getBooleanArrayExtra("deviceConnected"));
        assertNull(fillIn.getAction());
        assertNull(fillIn.getPackage());
        assertNull(fillIn.getComponent());
    }

    @Test
    public void aDisabledAnswerHasEmptyArraysAndNoHealthData() {
        final Intent fillIn = new Intent();
        HeartRateDevicesAnswer.of(false, Arrays.asList(RING)).writeTo(fillIn);

        assertEquals("DISABLED", fillIn.getStringExtra("status"));
        assertEquals(0, fillIn.getStringArrayExtra("deviceAddresses").length);
        assertEquals(0, fillIn.getBooleanArrayExtra("deviceConnected").length);
        assertEquals(5, fillIn.getExtras().size());
    }
}
