/*  Copyright (C) 2026 Gadgetbridge contributors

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

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;

import nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants;

public class UltrahumanCommandsTest {
    // from a capture of the official app: 2026-12-08 18:40:34 UTC, the phone was in CET (UTC+1, winter)
    private static final long EPOCH = 1700000000L;
    private static final int OFFSET_CET = 3600;

    @Test
    public void setTimeExtendedForCapturedValues() {
        assertArrayEquals(hex("02 00 f1 53 65 00 10 0e 00 00"), UltrahumanCommands.setTimeExtended(EPOCH, OFFSET_CET));
    }

    @Test
    public void setTimeExtendedWithNegativeAndZeroOffset() {
        // -5 h = 0xFFFFB9B0
        assertArrayEquals(hex("02 00 f1 53 65 00 b0 b9 ff ff"), UltrahumanCommands.setTimeExtended(EPOCH, -5 * 3600));
        assertArrayEquals(hex("02 00 f1 53 65 00 00 00 00 00"), UltrahumanCommands.setTimeExtended(EPOCH, 0));
        // +5:30 h
        assertArrayEquals(hex("02 00 f1 53 65 00 58 4d 00 00"), UltrahumanCommands.setTimeExtended(EPOCH, 19800));
    }

    @Test
    public void setTimeExtendedMatchesTheEchoOfTheRing() {
        final byte[] command = UltrahumanCommands.setTimeExtended(EPOCH, OFFSET_CET);
        final byte[] echo = hex("02 00 01 00 f1 53 65 00 10 0e 00 00 86 3c");

        // the ring repeats the 9 bytes after the operation
        assertArrayEquals(Arrays.copyOfRange(command, 1, 10), Arrays.copyOfRange(echo, 3, 12));
    }

    @Test
    public void setTimeLegacyForCapturedValues() {
        assertArrayEquals(hex("02 00 f1 53 65"), UltrahumanCommands.setTimeLegacy(EPOCH));
    }

    @Test
    public void setTimeUsesTheExtendedFormOnlyForKnownNewFirmware() {
        final byte[] extended = hex("02 00 f1 53 65 00 10 0e 00 00");
        final byte[] legacy = hex("02 00 f1 53 65");

        assertArrayEquals(extended, UltrahumanCommands.setTime(EPOCH, OFFSET_CET, "02.01.42.03"));
        assertArrayEquals(legacy, UltrahumanCommands.setTime(EPOCH, OFFSET_CET, "02.00.07.46"));
        assertArrayEquals(legacy, UltrahumanCommands.setTime(EPOCH, OFFSET_CET, null));
        assertArrayEquals(legacy, UltrahumanCommands.setTime(EPOCH, OFFSET_CET, "N/A"));
    }

    @Test
    public void exerciseStartAppendsTheDurationLittleEndian() {
        // heart-rate check of the official app: 90 s
        assertArrayEquals(hex("62 5a 00 00 00"), UltrahumanCommands.exerciseStart(90));
        // workout of the official app: 7208 s
        assertArrayEquals(hex("62 28 1c 00 00"), UltrahumanCommands.exerciseStart(7208));
        assertArrayEquals(hex("62 20 1c 00 00"), UltrahumanCommands.exerciseStart(UltrahumanConstants.EXERCISE_DURATION_SECONDS));
    }

    @Test
    public void firmwareAtLeastComparesTheFirstTwoComponentsNumerically() {
        assertTrue(UltrahumanCommands.isFirmwareAtLeast("02.01.42.03", 2, 1));
        assertTrue(UltrahumanCommands.isFirmwareAtLeast("02.01.00.00", 2, 1));
        assertTrue(UltrahumanCommands.isFirmwareAtLeast("2.1", 2, 1));
        assertTrue(UltrahumanCommands.isFirmwareAtLeast("02.02.00.00", 2, 1));
        assertTrue(UltrahumanCommands.isFirmwareAtLeast("02.10.00.00", 2, 2));
        assertTrue(UltrahumanCommands.isFirmwareAtLeast("03.00.00.00", 2, 1));
        assertTrue(UltrahumanCommands.isFirmwareAtLeast("10.00.00.00", 2, 1));
        assertTrue(UltrahumanCommands.isFirmwareAtLeast(" 02.01.42.03 ", 2, 1));

        assertFalse(UltrahumanCommands.isFirmwareAtLeast("02.00.07.46", 2, 1));
        assertFalse(UltrahumanCommands.isFirmwareAtLeast("02.00.99.99", 2, 1));
        assertFalse(UltrahumanCommands.isFirmwareAtLeast("01.99.00.00", 2, 1));
        assertFalse(UltrahumanCommands.isFirmwareAtLeast("02.9.00.00", 2, 10));
    }

    @Test
    public void firmwareAtLeastIsFalseForUnknownOrMalformedRevisions() {
        assertFalse(UltrahumanCommands.isFirmwareAtLeast(null, 2, 1));
        assertFalse(UltrahumanCommands.isFirmwareAtLeast("", 2, 1));
        assertFalse(UltrahumanCommands.isFirmwareAtLeast("N/A", 2, 1));
        assertFalse(UltrahumanCommands.isFirmwareAtLeast("02", 2, 1));
        assertFalse(UltrahumanCommands.isFirmwareAtLeast("02.", 2, 1));
        assertFalse(UltrahumanCommands.isFirmwareAtLeast("v02.01", 2, 1));
        // hardware revision, not a firmware revision
        assertFalse(UltrahumanCommands.isFirmwareAtLeast("R1.62.00.00", 2, 1));
        assertFalse(UltrahumanCommands.isFirmwareAtLeast("99999999999.0", 2, 1));
    }

    @Test
    public void usesExtendedSetTimeFromFirmware0201() {
        assertTrue(UltrahumanCommands.usesExtendedSetTime("02.01.42.03"));
        assertFalse(UltrahumanCommands.usesExtendedSetTime("02.00.07.46"));
        assertFalse(UltrahumanCommands.usesExtendedSetTime(null));
    }

    @Test
    public void exerciseStartStopsBreathingFirst() {
        assertArrayEquals(hex("74"), UltrahumanCommands.stopCommandBeforeStart(0x72, UltrahumanConstants.OPERATION_EXERCISE_START));
    }

    @Test
    public void breathingStartStopsExerciseFirst() {
        assertArrayEquals(hex("64"), UltrahumanCommands.stopCommandBeforeStart(0x62, UltrahumanConstants.OPERATION_BREATHING_START));
    }

    @Test
    public void noStopBeforeStartWithoutModeConflict() {
        // idle and unknown
        assertNull(UltrahumanCommands.stopCommandBeforeStart(0x61, UltrahumanConstants.OPERATION_EXERCISE_START));
        assertNull(UltrahumanCommands.stopCommandBeforeStart(0x61, UltrahumanConstants.OPERATION_BREATHING_START));
        assertNull(UltrahumanCommands.stopCommandBeforeStart(-1, UltrahumanConstants.OPERATION_EXERCISE_START));
        assertNull(UltrahumanCommands.stopCommandBeforeStart(-1, UltrahumanConstants.OPERATION_BREATHING_START));
        // already in the requested mode
        assertNull(UltrahumanCommands.stopCommandBeforeStart(0x62, UltrahumanConstants.OPERATION_EXERCISE_START));
        assertNull(UltrahumanCommands.stopCommandBeforeStart(0x72, UltrahumanConstants.OPERATION_BREATHING_START));
        // 0x0b of "62 ff 01 0b" is an error code
        assertNull(UltrahumanCommands.stopCommandBeforeStart(0x0b, UltrahumanConstants.OPERATION_EXERCISE_START));
    }

    @Test
    public void noStopBeforeCommandsThatAreNoStart() {
        assertNull(UltrahumanCommands.stopCommandBeforeStart(0x72, UltrahumanConstants.OPERATION_EXERCISE_STOP));
        assertNull(UltrahumanCommands.stopCommandBeforeStart(0x62, UltrahumanConstants.OPERATION_BREATHING_STOP));
        assertNull(UltrahumanCommands.stopCommandBeforeStart(0x72, UltrahumanConstants.OPERATION_CHECK_DATA));
    }

    @Test
    public void onlyIdleExerciseAndBreathingAreModes() {
        assertTrue(UltrahumanCommands.isMode(0x61));
        assertTrue(UltrahumanCommands.isMode(0x62));
        assertTrue(UltrahumanCommands.isMode(0x72));

        // error code of the failure reply "62 ff 01 0b"
        assertFalse(UltrahumanCommands.isMode(0x0b));
        assertFalse(UltrahumanCommands.isMode(0x00));
        assertFalse(UltrahumanCommands.isMode(0xff));
        assertFalse(UltrahumanCommands.isMode(-1));
        assertFalse(UltrahumanCommands.isMode(0x64));
    }

    @Test
    public void modeCommandRepliesFromCaptures() {
        // the mode in raw[3] of failure replies: "64 ff 01 72" while breathing is the current mode
        final byte[] stopWhileBreathing = hex("64 ff 01 72");
        assertTrue(UltrahumanCommands.isMode(stopWhileBreathing[3]));
        assertArrayEquals(hex("74"), UltrahumanCommands.stopCommandBeforeStart(stopWhileBreathing[3], UltrahumanConstants.OPERATION_EXERCISE_START));

        // "62 ff 01 0b" while breathing: 0x0b is not a mode
        final byte[] startWhileBreathing = hex("62 ff 01 0b");
        assertFalse(UltrahumanCommands.isMode(startWhileBreathing[3]));
    }

    @Test
    public void startFailureWhileBreathingMeansBreathing() {
        // "72 ff 01 0b" for a tap on start while breathing, "62 ff 01 0b" for an exercise start while breathing
        assertEquals(0x72, UltrahumanCommands.modeFromFailureReply(UltrahumanConstants.OPERATION_BREATHING_START, hex("0b")[0]));
        assertEquals(0x72, UltrahumanCommands.modeFromFailureReply(UltrahumanConstants.OPERATION_EXERCISE_START, hex("0b")[0]));
    }

    @Test
    public void startFailureWhileExerciseIsStillActiveMeansExercise() {
        // "72 ff 01 0a" 9 ms after the exercise stop was acknowledged
        assertEquals(0x62, UltrahumanCommands.modeFromFailureReply(UltrahumanConstants.OPERATION_BREATHING_START, hex("0a")[0]));
        assertEquals(0x62, UltrahumanCommands.modeFromFailureReply(UltrahumanConstants.OPERATION_EXERCISE_START, hex("0a")[0]));
    }

    @Test
    public void failureReplyWithModeReportsThatMode() {
        // "64 ff 01 72" for an exercise stop while breathing, "74 ff 01 61" for a breathing stop while idle
        assertEquals(0x72, UltrahumanCommands.modeFromFailureReply(UltrahumanConstants.OPERATION_EXERCISE_STOP, hex("72")[0]));
        assertEquals(0x61, UltrahumanCommands.modeFromFailureReply(UltrahumanConstants.OPERATION_BREATHING_STOP, hex("61")[0]));
        assertEquals(0x62, UltrahumanCommands.modeFromFailureReply(UltrahumanConstants.OPERATION_EXERCISE_START, hex("62")[0]));
    }

    @Test
    public void failureCodesOfStartCommandsAreNoModesForOtherOperations() {
        assertEquals(-1, UltrahumanCommands.modeFromFailureReply(UltrahumanConstants.OPERATION_EXERCISE_STOP, hex("0b")[0]));
        assertEquals(-1, UltrahumanCommands.modeFromFailureReply(UltrahumanConstants.OPERATION_BREATHING_STOP, hex("0a")[0]));
        assertEquals(-1, UltrahumanCommands.modeFromFailureReply(UltrahumanConstants.OPERATION_CHECK_DATA, hex("0b")[0]));
    }

    @Test
    public void unknownFailureCodesTellNoMode() {
        assertEquals(-1, UltrahumanCommands.modeFromFailureReply(UltrahumanConstants.OPERATION_EXERCISE_START, hex("55")[0]));
        assertEquals(-1, UltrahumanCommands.modeFromFailureReply(UltrahumanConstants.OPERATION_BREATHING_START, hex("00")[0]));
        assertEquals(-1, UltrahumanCommands.modeFromFailureReply(UltrahumanConstants.OPERATION_BREATHING_START, hex("ff")[0]));
    }

    @Test
    public void fetchStartsWithTheLastFetchedRecord() {
        // inclusive: the ring returns this record and all newer ones
        assertEquals(1500, UltrahumanCommands.fetchStartIndex(1500, 1, 2000));
        assertEquals(2000, UltrahumanCommands.fetchStartIndex(2000, 1, 2000));
        assertEquals(1, UltrahumanCommands.fetchStartIndex(1, 1, 2000));
        assertEquals(2000, UltrahumanCommands.fetchStartIndex(2000, 2000, 2000));
    }

    @Test
    public void fetchStartsWithTheOldestRecordWithoutLastFetchedRecord() {
        assertEquals(1, UltrahumanCommands.fetchStartIndex(-1, 1, 2000));
        assertEquals(37, UltrahumanCommands.fetchStartIndex(-1, 37, 2000));
    }

    @Test
    public void fetchStartsWithTheOldestRecordIfTheRingDoesNotKnowTheLastFetchedRecord() {
        // the ring was reset or replaced
        assertEquals(1, UltrahumanCommands.fetchStartIndex(2001, 1, 2000));
        assertEquals(1, UltrahumanCommands.fetchStartIndex(60000, 1, 2000));
        // the ring discarded the old records
        assertEquals(500, UltrahumanCommands.fetchStartIndex(499, 500, 2000));
        assertEquals(500, UltrahumanCommands.fetchStartIndex(1, 500, 2000));
    }

    @Test
    public void fetchStartsWithTheOldestRecordIfTheIndexOverflowed() {
        // oldest is behind newest: the caller starts at 0 then
        assertEquals(65000, UltrahumanCommands.fetchStartIndex(100, 65000, 300));
        assertEquals(65000, UltrahumanCommands.fetchStartIndex(65100, 65000, 300));
    }

    @Test
    public void turboSwitchesCriticalAndChillOff() {
        // the official app: "d4", then "fc"
        assertArrayEquals(hex("d4 fc"), UltrahumanCommands.batteryModeOperations(UltrahumanConstants.BATTERY_MODE_TURBO));
    }

    @Test
    public void chillSwitchesCriticalOffAndChillOn() {
        // the official app: "d4", then "fb"
        assertArrayEquals(hex("d4 fb"), UltrahumanCommands.batteryModeOperations(UltrahumanConstants.BATTERY_MODE_CHILL));
    }

    @Test
    public void criticalSwitchesCriticalOn() {
        // the official app: only "d3"
        assertArrayEquals(hex("d3"), UltrahumanCommands.batteryModeOperations(UltrahumanConstants.BATTERY_MODE_CRITICAL));
    }

    @Test
    public void unsetOrUnknownBatteryModeSendsNothing() {
        assertNull(UltrahumanCommands.batteryModeOperations(null));
        assertNull(UltrahumanCommands.batteryModeOperations(""));
        assertNull(UltrahumanCommands.batteryModeOperations("TURBO"));
        assertNull(UltrahumanCommands.batteryModeOperations("normal"));
    }

    private static byte[] hex(final String hex) {
        final String clean = hex.replace(" ", "");
        final byte[] data = new byte[clean.length() / 2];
        for (int i = 0; i < data.length; i++) {
            data[i] = (byte) Integer.parseInt(clean.substring(i * 2, i * 2 + 2), 16);
        }
        return data;
    }
}
