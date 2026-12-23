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

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class UltrahumanCrcTest {
    // replies captured from the official app talking to firmware 02.01.42.03
    private static final String[] REPLIES = {
            "62 00 01 62 14 ad",
            "59 00 01 61 77 9d",
            "0a 00 01 00 f0 e1",
            "d4 00 01 00 f0 e1",
            "fb 00 01 00 28 20 64 01 05 f8 17",
            // set time echo, with a made-up time and the CRC computed for it
            "02 00 01 00 f1 53 65 00 10 0e 00 00 86 3c",
            // end of history, the CRC of an empty payload is 0xFFFF
            "04 13 00 ff ff",
    };

    // the CRC covers raw[5 .. length-2) because the reply repeats a 2-byte sub-command at raw[3..4]
    private static final String SUB_COMMAND_REPLY = "79 05 01 1e 00 05 55 b1";

    // stream frames on UUID_DATA, the CRCs were computed with a separate bitwise CRC-16/CCITT-FALSE implementation
    private static final String EXERCISE_STREAM = "62 06 00 00 f1 53 65 48 05 ab d1";
    private static final String BREATHING_STREAM = "72 16 00 00 f1 53 65 48 01 3c 00 00 00 e0 41 01 02 03 04 05 06 07 08 09 0a 46 fd";

    @Test
    public void acceptsCapturedReplies() {
        for (final String hex : REPLIES) {
            assertTrue(hex, UltrahumanCrc.isReplyValid(hex(hex)));
        }
    }

    @Test
    public void rejectsReplyWithAnyFlippedPayloadOrCrcByte() {
        for (final String hex : REPLIES) {
            final byte[] valid = hex(hex);
            // raw[0..2] (op, status, detail) are not covered by the CRC
            for (int i = 3; i < valid.length; i++) {
                final byte[] broken = valid.clone();
                broken[i] ^= 0x01;
                assertFalse(hex + " byte " + i, UltrahumanCrc.isReplyValid(broken));
            }
        }
    }

    @Test
    public void subCommandRepliesAreCoveredFromByteFive() {
        final byte[] valid = hex(SUB_COMMAND_REPLY);
        assertTrue(UltrahumanCrc.isReplyValid(valid));

        // the sub-command raw[3..4] is not covered
        final byte[] otherSubCommand = valid.clone();
        otherSubCommand[3] ^= 0x01;
        otherSubCommand[4] ^= 0x01;
        assertTrue(UltrahumanCrc.isReplyValid(otherSubCommand));

        final byte[] brokenPayload = valid.clone();
        brokenPayload[5] ^= 0x01;
        assertFalse(UltrahumanCrc.isReplyValid(brokenPayload));

        final byte[] brokenCrc = valid.clone();
        brokenCrc[valid.length - 1] ^= 0x01;
        assertFalse(UltrahumanCrc.isReplyValid(brokenCrc));

        // the same bytes under an operation without sub-command are covered from byte three
        final byte[] otherOperation = valid.clone();
        otherOperation[0] = 0x7a;
        assertFalse(UltrahumanCrc.isReplyValid(otherOperation));
    }

    @Test
    public void allOperationsWithSubCommandShareTheCoverage() {
        final int[] operations = {0x79, 0x0F, 0x10, 0x14, 0xF0};
        for (final int operation : operations) {
            final byte[] frame = hex(SUB_COMMAND_REPLY);
            frame[0] = (byte) operation;
            assertTrue(Integer.toHexString(operation), UltrahumanCrc.isReplyValid(frame));
        }
    }

    @Test
    public void subCommandReplyNeedsRoomForSubCommandAndCrc() {
        // empty payload after the sub-command: the CRC is 0xFFFF
        assertTrue(UltrahumanCrc.isReplyValid(hex("79 00 01 1e 00 ff ff")));
        assertFalse(UltrahumanCrc.isReplyValid(hex("79 ee 01 ff ff")));
        assertFalse(UltrahumanCrc.isReplyValid(hex("79 ee 01 ff ff ff")));
    }

    @Test
    public void framesShorterThanFiveBytesAreNotChecked() {
        assertTrue(UltrahumanCrc.isReplyValid(hex("")));
        assertTrue(UltrahumanCrc.isReplyValid(hex("62")));
        assertTrue(UltrahumanCrc.isReplyValid(hex("62 00")));
        assertTrue(UltrahumanCrc.isReplyValid(hex("62 00 01")));
        assertTrue(UltrahumanCrc.isReplyValid(hex("62 00 01 62")));
        assertTrue(UltrahumanCrc.isStreamFrameValid(hex("62 06 00 00")));
    }

    @Test
    public void acceptsStreamFrames() {
        assertTrue(UltrahumanCrc.isStreamFrameValid(hex(EXERCISE_STREAM)));
        assertTrue(UltrahumanCrc.isStreamFrameValid(hex(BREATHING_STREAM)));
    }

    @Test
    public void rejectsStreamFrameWithAnyFlippedPayloadOrCrcByte() {
        for (final String hex : new String[]{EXERCISE_STREAM, BREATHING_STREAM}) {
            final byte[] valid = hex(hex);
            // raw[0..2] (op, payload length) are not covered by the CRC
            for (int i = 3; i < valid.length; i++) {
                final byte[] broken = valid.clone();
                broken[i] ^= 0x80;
                assertFalse(hex + " byte " + i, UltrahumanCrc.isStreamFrameValid(broken));
            }
        }
    }

    @Test
    public void streamFramesAreAlwaysCoveredFromByteThree() {
        // operations that repeat a sub-command in replies don't matter for stream frames
        final byte[] frame = hex(EXERCISE_STREAM);
        frame[0] = 0x79;
        assertTrue(UltrahumanCrc.isStreamFrameValid(frame));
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
