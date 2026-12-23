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

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

import nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants;
import nodomain.freeyourgadget.gadgetbridge.service.btle.BLETypeConversions;

/**
 * Builders for the commands whose layout depends on the firmware and helpers to compare firmware revisions.
 * Pure functions without any Android or BLE dependency, so the byte layouts are covered by unit tests.
 * <p>
 * Firmware 02.01 is the only one that was available for testing (the official app updated the ring during setup), so
 * the forms for older firmware could not be checked.
 */
public final class UltrahumanCommands {
    /// the first two numeric components of a firmware revision such as "02.01.42.03"
    private static final Pattern FIRMWARE_REVISION = Pattern.compile("^\\s*(\\d+)\\.(\\d+)");

    /// the 10-byte set time command is used by firmware 02.01 and later
    private static final int EXTENDED_SET_TIME_MAJOR = 2;
    private static final int EXTENDED_SET_TIME_MINOR = 1;

    private UltrahumanCommands() {
    }

    /**
     * Observed: the ring stops by itself after the duration (the stream ended 90 s after a start with 90 s), even if
     * the stop command is never sent.
     *
     * @return {@code OPERATION_EXERCISE_START <uint32 duration in seconds, little-endian>}
     */
    @NonNull
    public static byte[] exerciseStart(final int durationSeconds) {
        final byte[] command = new byte[5];
        command[0] = UltrahumanConstants.OPERATION_EXERCISE_START;
        BLETypeConversions.writeUint32(command, 1, durationSeconds);
        return command;
    }

    /**
     * The ring can only be in one mode: starting the exercise while it is breathing (or the other way round)
     * is rejected with a failure reply, so the running mode has to be stopped first. The ring acknowledges that stop
     * before it has left the mode, so the caller has to wait before it writes the start.
     *
     * @param currentMode    the last known mode (raw[3] of a reply), -1 if unknown
     * @param startOperation {@code OPERATION_EXERCISE_START} or {@code OPERATION_BREATHING_START}
     * @return the stop command to write before the start command or {@code null} if none is needed
     */
    @Nullable
    public static byte[] stopCommandBeforeStart(final int currentMode, final byte startOperation) {
        if (startOperation == UltrahumanConstants.OPERATION_EXERCISE_START && currentMode == UltrahumanConstants.MODE_BREATHING) {
            return new byte[]{UltrahumanConstants.OPERATION_BREATHING_STOP};
        }
        if (startOperation == UltrahumanConstants.OPERATION_BREATHING_START && currentMode == UltrahumanConstants.MODE_EXERCISE) {
            return new byte[]{UltrahumanConstants.OPERATION_EXERCISE_STOP};
        }
        return null;
    }

    /**
     * The operations that switch the ring to a battery mode, to be written in this order as single-byte commands.
     * <p>
     * Observed from the official app on firmware 02.01, interpreted as two independent switches (hypothesis):
     * D3/D4 switch the critical mode on/off and FB/FC the chill mode on/off. So turbo is "critical off, chill off",
     * chill is "critical off, chill on" and critical is only "critical on". The ring can't tell its current mode,
     * so the commands are not reduced to what changed.
     *
     * @param mode one of the {@code UltrahumanConstants.BATTERY_MODE_} values, {@code null} if unset
     * @return the operations or {@code null} if the mode is unknown
     */
    @Nullable
    public static byte[] batteryModeOperations(@Nullable final String mode) {
        if (mode == null) {
            return null;
        }
        switch (mode) {
            case UltrahumanConstants.BATTERY_MODE_TURBO:
                return new byte[]{UltrahumanConstants.OPERATION_CRITICAL_MODE_OFF, UltrahumanConstants.OPERATION_CHILL_MODE_OFF};
            case UltrahumanConstants.BATTERY_MODE_CHILL:
                return new byte[]{UltrahumanConstants.OPERATION_CRITICAL_MODE_OFF, UltrahumanConstants.OPERATION_CHILL_MODE_ON};
            case UltrahumanConstants.BATTERY_MODE_CRITICAL:
                return new byte[]{UltrahumanConstants.OPERATION_CRITICAL_MODE_ON};
            default:
                return null;
        }
    }

    /**
     * The modes are the values the ring reports in raw[3] of the reply to {@code OPERATION_CHECK_DATA}.
     *
     * @return {@code true} if the value is one of the modes the ring reports in raw[3] of a reply.
     * Other values are no modes, for example the 0x0B of the failure reply to an exercise start while breathing.
     */
    public static boolean isMode(final int value) {
        return value == UltrahumanConstants.MODE_IDLE
                || value == UltrahumanConstants.MODE_EXERCISE
                || value == UltrahumanConstants.MODE_BREATHING;
    }

    /**
     * Mode of the ring according to a failure reply of a mode command.
     * <ul>
     * <li>raw[3] is the current mode itself, e.g. "64 ff 01 72" for an exercise stop while breathing</li>
     * <li>start commands report why they were rejected: the breathing mode is active ("62 ff 01 0b",
     * "72 ff 01 0b") or the exercise mode is still active ("72 ff 01 0a"). That is a hypothesis from captures.</li>
     * </ul>
     *
     * @param operation the operation of the failed reply (raw[0])
     * @param code      raw[3] of the failure reply
     * @return the mode or -1 if the code doesn't tell
     */
    public static int modeFromFailureReply(final byte operation, final byte code) {
        if (isMode(code)) {
            return code;
        }
        if (operation == UltrahumanConstants.OPERATION_EXERCISE_START || operation == UltrahumanConstants.OPERATION_BREATHING_START) {
            if (code == UltrahumanConstants.START_FAILED_BREATHING_ACTIVE) {
                return UltrahumanConstants.MODE_BREATHING;
            }
            if (code == UltrahumanConstants.START_FAILED_EXERCISE_ACTIVE) {
                return UltrahumanConstants.MODE_EXERCISE;
            }
        }
        return -1;
    }

    /**
     * The index of the first history record to request. The request returns that record and all newer ones,
     * so the record that was stored last is fetched again to not miss anything.
     * <p>
     * The last fetched record is only used if the ring still has it. If the ring doesn't know the index (it was
     * reset or replaced, or the index overflowed) or the record was discarded, everything is fetched. A ring worn for
     * some days holds about 2000 records, so this is what keeps a reconnect from fetching all of them again.
     *
     * @param lastFetched index of the last record that was stored, -1 if none
     * @param oldest      index of the oldest record of the ring
     * @param newest      index of the newest record of the ring
     */
    public static int fetchStartIndex(final int lastFetched, final int oldest, final int newest) {
        if (lastFetched < 0 || lastFetched < oldest || lastFetched > newest) {
            return oldest;
        }
        return lastFetched;
    }

    /**
     * Legacy form for older firmware: {@code OPERATION_SETTIME <uint32 epoch seconds, little-endian>}
     */
    @NonNull
    public static byte[] setTimeLegacy(final long epochSeconds) {
        final byte[] command = new byte[5];
        command[0] = UltrahumanConstants.OPERATION_SETTIME;
        BLETypeConversions.writeUint32(command, 1, (int) epochSeconds);
        return command;
    }

    /**
     * Form for firmware 02.01 and later:
     * {@code OPERATION_SETTIME <uint32 epoch seconds> 00 <int32 UTC offset in seconds>}, all little-endian.
     * <p>
     * Unverified: the meaning of byte 5 (always 0 in captures; hypothesis: DST flag, which was only
     * observed in winter) and how DST has to be signaled. Byte 5 is sent as 0 and the offset is the total
     * UTC offset of the time zone including DST.
     */
    @NonNull
    public static byte[] setTimeExtended(final long epochSeconds, final int utcOffsetSeconds) {
        final byte[] command = new byte[10];
        command[0] = UltrahumanConstants.OPERATION_SETTIME;
        BLETypeConversions.writeUint32(command, 1, (int) epochSeconds);
        command[5] = 0;
        BLETypeConversions.writeUint32(command, 6, utcOffsetSeconds);
        return command;
    }

    /**
     * Picks the form of the set time command that matches the firmware.
     *
     * @param firmwareRevision the firmware revision, e.g. "02.01.42.03", or {@code null} if unknown
     */
    @NonNull
    public static byte[] setTime(final long epochSeconds, final int utcOffsetSeconds, @Nullable final String firmwareRevision) {
        if (usesExtendedSetTime(firmwareRevision)) {
            return setTimeExtended(epochSeconds, utcOffsetSeconds);
        }
        return setTimeLegacy(epochSeconds);
    }

    /**
     * @return {@code true} only if the firmware revision is known and is 02.01 or later
     */
    public static boolean usesExtendedSetTime(@Nullable final String firmwareRevision) {
        return isFirmware0201OrLater(firmwareRevision);
    }

    /**
     * Firmware 02.01 changed the set time command and is the only firmware the CRC layout was confirmed for.
     * GB also appends the exercise duration to the exercise start command only from there on.
     *
     * @return {@code true} only if the firmware revision is known and is 02.01 or later
     */
    public static boolean isFirmware0201OrLater(@Nullable final String firmwareRevision) {
        return isFirmwareAtLeast(firmwareRevision, EXTENDED_SET_TIME_MAJOR, EXTENDED_SET_TIME_MINOR);
    }

    /**
     * Compares the first two numeric components of the firmware revision.
     *
     * @return {@code false} if the revision is {@code null} or doesn't start with two numeric components
     */
    public static boolean isFirmwareAtLeast(@Nullable final String firmwareRevision, final int major, final int minor) {
        if (firmwareRevision == null) {
            return false;
        }

        final Matcher matcher = FIRMWARE_REVISION.matcher(firmwareRevision);
        if (!matcher.find()) {
            return false;
        }

        try {
            final int actualMajor = Integer.parseInt(matcher.group(1));
            final int actualMinor = Integer.parseInt(matcher.group(2));
            return actualMajor > major || (actualMajor == major && actualMinor >= minor);
        } catch (final NumberFormatException e) {
            // numbers too large for an int
            return false;
        }
    }
}
