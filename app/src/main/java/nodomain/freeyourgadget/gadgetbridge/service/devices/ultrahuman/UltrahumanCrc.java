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

import nodomain.freeyourgadget.gadgetbridge.util.CheckSums;

/**
 * Validates the trailing CRC of replies (UUID_RESPONSE) and stream frames (UUID_DATA).
 * <p>
 * The CRC is CRC-16/CCITT-FALSE (polynomial 0x1021, initial value 0xFFFF, no reflection, no final xor),
 * stored little-endian in the last two bytes of the frame.
 * <ul>
 * <li>replies: {@code op status detail payload... crc}, the CRC covers {@code raw[3 .. length-2)}</li>
 * <li>replies to operations 0x79, 0x0F, 0x10, 0x14 and 0xF0 repeat a 2-byte sub-command
 * at {@code raw[3..4]}, the CRC covers {@code raw[5 .. length-2)}</li>
 * <li>stream frames: {@code op u16length payload crc}, the CRC covers {@code raw[3 .. length-2)}</li>
 * </ul>
 * Every frame checked in the captures with firmware 02.01 (history, replies and streams) fits this layout, and no frame
 * with a wrong CRC was seen. So a wrong CRC means a corrupted frame, which the caller drops on firmware 02.01 and later.
 */
final class UltrahumanCrc {
    private static final int CRC_INITIAL_VALUE = 0xFFFF;
    private static final int CRC_SIZE = 2;

    /// the shortest frame that carries a CRC: op, status and detail plus the two CRC bytes. With no payload the CRC is
    /// the initial value 0xFFFF, as in the end of history reply "04 13 00 ff ff". Shorter frames are not checked.
    private static final int MIN_FRAME_WITH_CRC = 5;

    private static final int PAYLOAD_START = 3;
    private static final int PAYLOAD_START_AFTER_SUB_COMMAND = 5;

    private UltrahumanCrc() {
    }

    /**
     * @return {@code false} if the CRC of the reply doesn't match, {@code true} if it matches
     * or if the reply is too short to carry a CRC
     */
    static boolean isReplyValid(@NonNull final byte[] raw) {
        if (raw.length < MIN_FRAME_WITH_CRC) {
            return true;
        }
        final int payloadStart = repeatsSubCommand(raw[0]) ? PAYLOAD_START_AFTER_SUB_COMMAND : PAYLOAD_START;
        return isCrcValid(raw, payloadStart);
    }

    /**
     * @return {@code false} if the CRC of the stream frame doesn't match, {@code true} if it matches
     * or if the frame is too short to carry a CRC
     */
    static boolean isStreamFrameValid(@NonNull final byte[] raw) {
        if (raw.length < MIN_FRAME_WITH_CRC) {
            return true;
        }
        return isCrcValid(raw, PAYLOAD_START);
    }

    /**
     * The diagnostic commands 0x79 (page), 0x0F (event log), 0x10, 0x14 (record interval) and 0xF0 (bootloader) take a
     * 2-byte sub-command, which their replies repeat in front of the payload. Gadgetbridge sends none of them, but the
     * replies to the official app's commands reach it on the shared connection and are checked like any other reply.
     */
    private static boolean repeatsSubCommand(final byte operation) {
        switch (operation) {
            case 0x79:
            case 0x0F:
            case 0x10:
            case 0x14:
            case (byte) 0xF0:
                return true;
            default:
                return false;
        }
    }

    private static boolean isCrcValid(final byte[] raw, final int payloadStart) {
        final int payloadEnd = raw.length - CRC_SIZE;
        if (payloadStart > payloadEnd) {
            // no room for the bytes that precede the payload plus the CRC
            return false;
        }

        final int expected = (raw[payloadEnd] & 0xFF) | ((raw[payloadEnd + 1] & 0xFF) << 8);
        // CheckSums.crc16_ccitt takes an exclusive end offset as its third argument
        final int actual = CheckSums.crc16_ccitt(raw, payloadStart, payloadEnd, CRC_INITIAL_VALUE);
        return expected == actual;
    }
}
