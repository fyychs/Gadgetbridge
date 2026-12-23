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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.IOException;
import java.io.StringWriter;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants;
import nodomain.freeyourgadget.gadgetbridge.service.btle.BLETypeConversions;
import nodomain.freeyourgadget.gadgetbridge.util.CheckSums;

/**
 * All data is synthetic: a made-up PPG signal with a pulse of 72 bpm and a made-up time.
 */
public class UltrahumanHeartScanTest {
    /// 2023-11-14 22:13:20 UTC
    static final long START = 1700000000000L;
    private static final double PULSE_72_BPM = 1.2;

    /// the value of a PPG channel at a sequence number
    interface Signal {
        long ppg(int sequence, int channel);
    }

    /// the value of an accelerometer axis (0 to 2 for x to z) at a sequence number
    interface Accel {
        int value(int sequence, int axis);
    }

    /// 1 g on the z axis with a little noise, what a ring at rest measures
    private static final Accel AT_REST = (sequence, axis) -> axis == 2 ? 4096 + (sequence % 3) : (sequence % 5) - 2;

    @Test
    public void collectsAFullScan() {
        final UltrahumanHeartScan scan = new UltrahumanHeartScan();
        for (final byte[] frame : syntheticFrames(1500)) {
            assertEquals(UltrahumanHeartScan.FrameResult.SAMPLES, scan.addFrame(frame, true));
        }
        assertEquals(UltrahumanHeartScan.FrameResult.END, scan.addFrame(endFrame(1500), true));

        assertEquals(1500, scan.getSampleCount());
        assertEquals(1500, scan.getHighestSequence());
        assertEquals(1500, scan.getEndFrameCount());
        assertTrue(scan.hasEndFrame());
        assertTrue(scan.isComplete());
        assertEquals(0, scan.getMissingSamples());
        assertEquals(0, scan.getCrcErrors());
        assertEquals(0, scan.getMalformedFrames());
        assertEquals(0, scan.getIgnoredSamples());
    }

    @Test
    public void framesOfTheSizesTheRingSends() {
        // 120 frames of 11 samples (220 bytes) and 30 frames of 6 samples (120 bytes)
        final UltrahumanHeartScan scan = new UltrahumanHeartScan();
        int sequence = 1;
        for (int frame = 0; frame < 150; frame++) {
            final int samples = frame < 120 ? 11 : 6;
            final byte[] raw = frameOfSamples(sequence, samples, (seq, channel) -> 1000 + seq);
            assertEquals(3 + samples * 20 + 2, raw.length);
            assertEquals(UltrahumanHeartScan.FrameResult.SAMPLES, scan.addFrame(raw, true));
            sequence += samples;
        }
        assertEquals(1500, scan.getSampleCount());
        assertTrue(scan.isComplete());
    }

    @Test
    public void parsesTheFieldsOfASample() {
        final byte[] payload = new byte[UltrahumanHeartScan.SAMPLE_SIZE];
        BLETypeConversions.writeUint32(payload, 0, 54321);
        BLETypeConversions.writeUint32(payload, 4, 0xFFFFFFF0);
        BLETypeConversions.writeUint32(payload, 8, 7);
        BLETypeConversions.writeUint16(payload, 12, 4096);
        BLETypeConversions.writeUint16(payload, 14, 0xFFFE);
        BLETypeConversions.writeUint16(payload, 16, 0x8000);
        BLETypeConversions.writeUint16(payload, 18, 1);

        final UltrahumanHeartScan scan = new UltrahumanHeartScan();
        assertEquals(UltrahumanHeartScan.FrameResult.SAMPLES, scan.addFrame(frame(UltrahumanConstants.OPERATION_HEART_SCAN_START, payload), true));
        assertEquals(1, scan.getSampleCount());

        final String[] lines = csv(scan, ZoneOffset.UTC, null).split("\n");
        // ppg1 is unsigned, the accelerometer values are signed
        assertEquals("1,0,54321,4294967280,7,4096,-2,-32768", lines[lines.length - 1]);
    }

    @Test
    public void countsTheSamplesOfALostFrame() {
        final UltrahumanHeartScan scan = new UltrahumanHeartScan();
        final List<byte[]> frames = syntheticFrames(1500);
        for (int i = 0; i < frames.size(); i++) {
            if (i != 40) {
                scan.addFrame(frames.get(i), true);
            }
        }
        scan.addFrame(endFrame(1500), true);

        assertEquals(1489, scan.getSampleCount());
        assertEquals(11, scan.getMissingSamples());
        assertTrue(scan.isComplete());
        assertTrue(scan.isUsable(1500));

        // the gap doesn't hide the pulse
        final UltrahumanHeartScan.PulseEstimate estimate = scan.estimatePulse();
        assertNotNull(estimate);
        assertEquals(72.0, estimate.bpm, 1.0);
    }

    @Test
    public void theEndFrameCountsTheMissingTail() {
        final UltrahumanHeartScan scan = new UltrahumanHeartScan();
        for (final byte[] frame : syntheticFrames(1000)) {
            scan.addFrame(frame, true);
        }
        scan.addFrame(endFrame(1500), true);

        assertEquals(1000, scan.getSampleCount());
        assertEquals(500, scan.getMissingSamples());
        assertFalse(scan.isComplete());
        assertFalse(scan.isUsable(1500));
        assertTrue(scan.isUsable(1000));
    }

    @Test
    public void usableMeansAtLeastNinetyPercent() {
        assertFalse(new UltrahumanHeartScan().isUsable(1500));

        final UltrahumanHeartScan almost = new UltrahumanHeartScan();
        for (final byte[] frame : syntheticFrames(1349)) {
            almost.addFrame(frame, true);
        }
        assertFalse(almost.isUsable(1500));

        final UltrahumanHeartScan enough = new UltrahumanHeartScan();
        for (final byte[] frame : syntheticFrames(1350)) {
            enough.addFrame(frame, true);
        }
        assertTrue(enough.isUsable(1500));
    }

    @Test
    public void dropsFramesWithAWrongCrc() {
        final UltrahumanHeartScan scan = new UltrahumanHeartScan();
        final byte[] broken = syntheticFrames(11).get(0);
        broken[10] ^= 0x01;

        assertEquals(UltrahumanHeartScan.FrameResult.DROPPED, scan.addFrame(broken, true));
        assertEquals(0, scan.getSampleCount());
        assertEquals(1, scan.getCrcErrors());
        assertEquals(0, scan.getMalformedFrames());
    }

    @Test
    public void usesFramesWithAWrongCrcIfTheCrcLayoutIsNotConfirmed() {
        final UltrahumanHeartScan scan = new UltrahumanHeartScan();
        final byte[] broken = syntheticFrames(11).get(0);
        broken[broken.length - 1] ^= 0x01;

        assertEquals(UltrahumanHeartScan.FrameResult.SAMPLES, scan.addFrame(broken, false));
        assertEquals(11, scan.getSampleCount());
        // but it is still counted
        assertEquals(1, scan.getCrcErrors());
    }

    @Test
    public void wrongCrcOfTheEndFrameIsDropped() {
        final UltrahumanHeartScan scan = new UltrahumanHeartScan();
        final byte[] end = endFrame(1500);
        end[5] ^= 0x01;

        assertEquals(UltrahumanHeartScan.FrameResult.DROPPED, scan.addFrame(end, true));
        assertFalse(scan.hasEndFrame());
        assertEquals(1, scan.getCrcErrors());
    }

    @Test
    public void dropsFramesThatAreNoFrames() {
        final UltrahumanHeartScan scan = new UltrahumanHeartScan();
        final byte[] valid = syntheticFrames(11).get(0);

        // too short
        assertEquals(UltrahumanHeartScan.FrameResult.DROPPED, scan.addFrame(new byte[0], true));
        assertEquals(UltrahumanHeartScan.FrameResult.DROPPED, scan.addFrame(new byte[]{0x66, 0x00, 0x00, 0x00}, true));

        // another operation
        final byte[] otherOperation = valid.clone();
        otherOperation[0] = 0x62;
        assertEquals(UltrahumanHeartScan.FrameResult.DROPPED, scan.addFrame(otherOperation, true));

        // the length doesn't match the frame
        final byte[] truncated = new byte[valid.length - 1];
        System.arraycopy(valid, 0, truncated, 0, truncated.length);
        assertEquals(UltrahumanHeartScan.FrameResult.DROPPED, scan.addFrame(truncated, true));

        // no whole samples
        assertEquals(UltrahumanHeartScan.FrameResult.DROPPED,
                scan.addFrame(frame(UltrahumanConstants.OPERATION_HEART_SCAN_START, new byte[UltrahumanHeartScan.SAMPLE_SIZE + 1]), true));
        assertEquals(UltrahumanHeartScan.FrameResult.DROPPED,
                scan.addFrame(frame(UltrahumanConstants.OPERATION_HEART_SCAN_START, new byte[0]), true));

        // an end frame with a payload of another size
        assertEquals(UltrahumanHeartScan.FrameResult.DROPPED,
                scan.addFrame(frame(UltrahumanConstants.DATA_HEART_SCAN_END, new byte[6]), true));

        assertEquals(0, scan.getSampleCount());
        assertEquals(7, scan.getMalformedFrames());
        assertEquals(0, scan.getCrcErrors());
    }

    @Test
    public void ignoresRepeatedSamples() {
        final UltrahumanHeartScan scan = new UltrahumanHeartScan();
        final List<byte[]> frames = syntheticFrames(33);
        for (final byte[] frame : frames) {
            scan.addFrame(frame, true);
        }
        // the last frame again, and the first one
        scan.addFrame(frames.get(2), true);
        scan.addFrame(frames.get(0), true);

        assertEquals(33, scan.getSampleCount());
        assertEquals(22, scan.getIgnoredSamples());
        assertEquals(0, scan.getMissingSamples());
    }

    @Test
    public void estimatesThePulse() {
        final UltrahumanHeartScan scan = new UltrahumanHeartScan();
        for (final byte[] frame : syntheticFrames(1500)) {
            scan.addFrame(frame, true);
        }

        final UltrahumanHeartScan.PulseEstimate estimate = scan.estimatePulse();
        assertNotNull(estimate);
        assertEquals(72.0, estimate.bpm, 1.0);
        // ppg1 has the strongest pulse
        assertEquals(1, estimate.channel);
        assertTrue("share " + estimate.share, estimate.share > 0.5 && estimate.share <= 1.0);
    }

    @Test
    public void estimatesAnotherPulseInAnotherChannel() {
        final UltrahumanHeartScan scan = new UltrahumanHeartScan();
        // 50 bpm, strong in ppg2 and weak in ppg1
        for (final byte[] frame : frames(1500, pulseSignal(50.0 / 60.0, 2))) {
            scan.addFrame(frame, true);
        }

        final UltrahumanHeartScan.PulseEstimate estimate = scan.estimatePulse();
        assertNotNull(estimate);
        assertEquals(50.0, estimate.bpm, 1.0);
        assertEquals(2, estimate.channel);
    }

    @Test
    public void aScanOfOnlyNoiseHasALowShare() {
        final Random random = new Random(7);
        final UltrahumanHeartScan scan = new UltrahumanHeartScan();
        for (final byte[] frame : frames(1500, (sequence, channel) -> 100000 + random.nextInt(2000))) {
            scan.addFrame(frame, true);
        }

        assertEquals(1500, scan.getSampleCount());
        final UltrahumanHeartScan.PulseEstimate estimate = scan.estimatePulse();
        assertNotNull(estimate);
        assertTrue("share " + estimate.share, estimate.share < 0.3);
    }

    @Test
    public void aSignalWithoutVariationHasNoPulse() {
        final UltrahumanHeartScan scan = new UltrahumanHeartScan();
        for (final byte[] frame : frames(1000, (sequence, channel) -> 5000)) {
            scan.addFrame(frame, true);
        }

        assertNull(scan.estimatePulse());
    }

    @Test
    public void tooShortAScanHasNoPulse() {
        // 4 s of settling and half a second of the baseline window at the end leave 188 of 300 samples
        final UltrahumanHeartScan tooShort = new UltrahumanHeartScan();
        for (final byte[] frame : syntheticFrames(300)) {
            tooShort.addFrame(frame, true);
        }
        assertNull(tooShort.estimatePulse());

        final UltrahumanHeartScan longEnough = new UltrahumanHeartScan();
        for (final byte[] frame : syntheticFrames(400)) {
            longEnough.addFrame(frame, true);
        }
        assertNotNull(longEnough.estimatePulse());
    }

    @Test
    public void aScanAtRestHasNoMotion() {
        final UltrahumanHeartScan scan = scanWithAccel(1500, AT_REST);
        assertEquals(0, scan.getMotionSeconds());
        // the accelerometer values of the other synthetic scans vary a little too
        final UltrahumanHeartScan other = new UltrahumanHeartScan();
        for (final byte[] frame : syntheticFrames(1500)) {
            other.addFrame(frame, true);
        }
        assertEquals(0, other.getMotionSeconds());
        assertEquals(0, new UltrahumanHeartScan().getMotionSeconds());
    }

    @Test
    public void countsTheSecondsOfMovement() {
        // the samples 251 to 375 are the seconds 10 to 14: the acceleration swings between 1 g and 3 g
        final UltrahumanHeartScan scan = scanWithAccel(1500, (sequence, axis) ->
                axis == 2 ? (sequence >= 251 && sequence <= 375 ? (sequence % 2 == 0 ? 4096 : 8192) : 4096) : 0);

        assertEquals(5, scan.getMotionSeconds());
        assertTrue(csv(scan, ZoneOffset.UTC, null).contains("# motion_seconds=5\n"));
    }

    @Test
    public void movementOfAnyAxisCounts() {
        for (int movingAxis = 0; movingAxis < 3; movingAxis++) {
            final int axisWithMovement = movingAxis;
            // second 3 (the samples 76 to 100): 3000 counts more on every other sample
            final UltrahumanHeartScan scan = scanWithAccel(500, (sequence, axis) -> {
                final int rest = axis == 2 ? 4096 : 0;
                final boolean swing = sequence >= 76 && sequence <= 100 && sequence % 2 == 0;
                return rest + (swing && axis == axisWithMovement ? 3000 : 0);
            });
            assertEquals("axis " + movingAxis, 1, scan.getMotionSeconds());
        }
    }

    @Test
    public void aHandHeldStillAtAnAngleIsNoMovement() {
        // the same 1 g, but on two axes: only the magnitude counts, not the orientation
        final UltrahumanHeartScan scan = scanWithAccel(500, (sequence, axis) -> axis == 1 ? 0 : 2896);
        assertEquals(0, scan.getMotionSeconds());
    }

    @Test
    public void theThresholdIsFiveHundredthsOfAG() {
        // one second in which the z axis alternates by a number of counts: the standard deviation is half of it
        assertEquals(0, scanWithAccel(25, (sequence, axis) -> axis == 2 ? 4096 + (sequence % 2) * 300 : 0).getMotionSeconds());
        assertEquals(1, scanWithAccel(25, (sequence, axis) -> axis == 2 ? 4096 + (sequence % 2) * 500 : 0).getMotionSeconds());
    }

    @Test
    public void aWindowWithOneSampleIsNotJudged() {
        // the sample 26 is alone in its second
        final UltrahumanHeartScan scan = scanWithAccel(26, (sequence, axis) -> axis == 2 ? (sequence == 26 ? 30000 : 4096) : 0);
        assertEquals(0, scan.getMotionSeconds());
    }

    @Test
    public void aLostFrameDoesNotHideTheMovement() {
        final Accel moving = (sequence, axis) ->
                axis == 2 ? (sequence >= 251 && sequence <= 375 ? (sequence % 2 == 0 ? 4096 : 8192) : 4096) : 0;
        final UltrahumanHeartScan scan = new UltrahumanHeartScan();
        final List<byte[]> frames = frames(1500, pulseSignal(PULSE_72_BPM, 1), moving);
        for (int i = 0; i < frames.size(); i++) {
            // the frame 25 has the samples 276 to 286
            if (i != 25) {
                scan.addFrame(frames.get(i), true);
            }
        }

        assertEquals(1489, scan.getSampleCount());
        assertEquals(5, scan.getMotionSeconds());
    }

    private static UltrahumanHeartScan scanWithAccel(final int samples, final Accel accel) {
        final UltrahumanHeartScan scan = new UltrahumanHeartScan();
        for (final byte[] frame : frames(samples, pulseSignal(PULSE_72_BPM, 1), accel)) {
            scan.addFrame(frame, true);
        }
        return scan;
    }

    @Test
    public void writesTheCsv() {
        final UltrahumanHeartScan scan = new UltrahumanHeartScan();
        for (final byte[] frame : syntheticFrames(1500)) {
            scan.addFrame(frame, true);
        }
        scan.addFrame(endFrame(1500), true);

        final String[] lines = csv(scan, ZoneOffset.UTC, "01.02.03.04").split("\n");

        assertTrue(lines[0], lines[0].startsWith("# "));
        assertEquals("# start=2023-11-14T22:13:20Z", lines[1]);
        assertEquals("# rate_hz=25", lines[2]);
        assertEquals("# firmware=01.02.03.04", lines[3]);
        assertEquals("# samples=1500", lines[4]);
        assertEquals("# missing=0", lines[5]);
        assertEquals("# crc_errors=0", lines[6]);
        assertEquals("# malformed_frames=0", lines[7]);
        assertEquals("# motion_seconds=0", lines[8]);
        assertEquals("# trigger=manual", lines[9]);
        assertTrue(lines[10], lines[10].startsWith("# pulse_bpm_estimate="));
        assertEquals(72.0, Double.parseDouble(lines[10].substring("# pulse_bpm_estimate=".length())), 1.0);
        assertEquals("# pulse_channel=ppg1", lines[11]);
        assertTrue(lines[12], lines[12].matches("# band_power_share=[01]\\.\\d\\d"));
        assertTrue(lines[13], lines[13].startsWith("# note="));
        assertTrue(lines[14], lines[14].contains("ppg0, ppg1 and ppg2 is unknown"));
        assertTrue(lines[14], lines[14].contains("4096 counts per g"));
        assertFalse(lines[14], lines[14].contains("unconfirmed"));
        assertTrue(lines[15], lines[15].startsWith("# note=motion_seconds"));
        assertEquals("sample,time_ms,ppg0,ppg1,ppg2,accel_x,accel_y,accel_z", lines[16]);

        assertEquals(17 + 1500, lines.length);
        assertTrue(lines[17], lines[17].startsWith("1,0,"));
        assertTrue(lines[18], lines[18].startsWith("2,40,"));
        assertTrue(lines[lines.length - 1], lines[lines.length - 1].startsWith("1500,59960,"));
        for (int i = 17; i < lines.length; i++) {
            assertEquals(lines[i], 8, lines[i].split(",").length);
        }
    }

    @Test
    public void aNightScanIsMarkedWithItsTry() {
        final UltrahumanHeartScan scan = new UltrahumanHeartScan();
        for (final byte[] frame : syntheticFrames(100)) {
            scan.addFrame(frame, true);
        }

        final String[] lines = csv(scan, ZoneOffset.UTC, null, UltrahumanConstants.HEART_SCAN_TRIGGER_NIGHT, 2).split("\n");
        assertEquals("# motion_seconds=0", lines[8]);
        assertEquals("# trigger=night", lines[9]);
        assertEquals("# attempt=2", lines[10]);
        assertEquals("# pulse_bpm_estimate=n/a", lines[11]);

        // the manual scan has no try
        assertFalse(csv(scan, ZoneOffset.UTC, null).contains("# attempt="));
    }

    @Test
    public void aScanOfTheSleepSeriesIsMarkedWithItsTry() {
        final UltrahumanHeartScan scan = new UltrahumanHeartScan();
        for (final byte[] frame : syntheticFrames(100)) {
            scan.addFrame(frame, true);
        }

        final String[] lines = csv(scan, ZoneOffset.UTC, null, UltrahumanConstants.HEART_SCAN_TRIGGER_SLEEP, 1).split("\n");
        assertEquals("# trigger=sleep", lines[9]);
        assertEquals("# attempt=1", lines[10]);
    }

    @Test
    public void theStartTimeHasTheOffsetOfTheZone() {
        final UltrahumanHeartScan scan = new UltrahumanHeartScan();
        assertTrue(csv(scan, ZoneId.of("Europe/Berlin"), null).contains("# start=2023-11-14T23:13:20+01:00\n"));
        assertTrue(csv(scan, ZoneId.of("America/New_York"), null).contains("# start=2023-11-14T17:13:20-05:00\n"));
    }

    @Test
    public void theCsvHasNoPulseForATooShortScan() {
        final UltrahumanHeartScan scan = new UltrahumanHeartScan();
        for (final byte[] frame : syntheticFrames(100)) {
            scan.addFrame(frame, true);
        }

        final String csv = csv(scan, ZoneOffset.UTC, null);
        assertTrue(csv, csv.contains("# pulse_bpm_estimate=n/a\n"));
        assertTrue(csv, csv.contains("# firmware=unknown\n"));
        assertTrue(csv, csv.contains("# samples=100\n"));
        assertFalse(csv, csv.contains("band_power_share"));
    }

    @Test
    public void theCsvIsPlainAscii() {
        final UltrahumanHeartScan scan = new UltrahumanHeartScan();
        for (final byte[] frame : syntheticFrames(500)) {
            scan.addFrame(frame, true);
        }

        final String csv = csv(scan, ZoneId.of("Europe/Berlin"), "01.02ä.03");
        for (final char c : csv.toCharArray()) {
            assertTrue("character " + (int) c, c == '\n' || (c >= 0x20 && c < 0x7F));
        }
        assertTrue(csv.contains("# firmware=01.02?.03\n"));
    }

    static String csv(final UltrahumanHeartScan scan, final ZoneId zone, final String firmware) {
        return csv(scan, zone, firmware, UltrahumanConstants.HEART_SCAN_TRIGGER_MANUAL, 0);
    }

    static String csv(final UltrahumanHeartScan scan, final ZoneId zone, final String firmware, final String trigger, final int attempt) {
        final StringWriter writer = new StringWriter();
        try {
            scan.writeCsv(writer, START, zone, firmware, trigger, attempt);
        } catch (final IOException e) {
            throw new AssertionError(e);
        }
        return writer.toString();
    }

    /// 72 bpm in ppg1, a weak pulse in ppg2 and noise in ppg0, in frames of 11 samples
    static List<byte[]> syntheticFrames(final int samples) {
        return frames(samples, pulseSignal(PULSE_72_BPM, 1));
    }

    /// A baseline of 200000 that drifts like breathing at 15 bpm, a pulse and noise. ppg0 has noise only,
    /// and the other channel a weak pulse with more noise.
    static Signal pulseSignal(final double pulseHz, final int strongChannel) {
        final Random random = new Random(42);
        return (sequence, channel) -> {
            if (channel == 0) {
                return 50000 + random.nextInt(200);
            }
            final double t = (sequence - 1) / 25.0;
            final boolean strong = channel == strongChannel;
            final double drift = 3000 * Math.sin(2 * Math.PI * 0.25 * t);
            final double pulse = (strong ? 5000 : 200) * Math.sin(2 * Math.PI * pulseHz * t);
            return Math.round(200000 + drift + pulse + random.nextInt(strong ? 300 : 1500));
        };
    }

    /// the frames of a scan, as many samples as fit into a frame of 220 bytes
    static List<byte[]> frames(final int samples, final Signal signal) {
        return frames(samples, signal, null);
    }

    static List<byte[]> frames(final int samples, final Signal signal, final Accel accel) {
        final List<byte[]> frames = new ArrayList<>();
        for (int sequence = 1; sequence <= samples; sequence += 11) {
            frames.add(frameOfSamples(sequence, Math.min(11, samples + 1 - sequence), signal, accel));
        }
        return frames;
    }

    static byte[] frameOfSamples(final int firstSequence, final int samples, final Signal signal) {
        return frameOfSamples(firstSequence, samples, signal, null);
    }

    /// @param accel the accelerometer values, {@code null} for values that vary a little around 1 g
    static byte[] frameOfSamples(final int firstSequence, final int samples, final Signal signal, final Accel accel) {
        final byte[] payload = new byte[samples * UltrahumanHeartScan.SAMPLE_SIZE];
        for (int i = 0; i < samples; i++) {
            final int offset = i * UltrahumanHeartScan.SAMPLE_SIZE;
            final int sequence = firstSequence + i;
            for (int channel = 0; channel < 3; channel++) {
                BLETypeConversions.writeUint32(payload, offset + channel * 4, (int) signal.ppg(sequence, channel));
            }
            for (int axis = 0; axis < 3; axis++) {
                BLETypeConversions.writeUint16(payload, offset + 12 + axis * 2, accel == null ? defaultAccel(sequence, axis) : accel.value(sequence, axis));
            }
            BLETypeConversions.writeUint16(payload, offset + 18, sequence);
        }
        return frame(UltrahumanConstants.OPERATION_HEART_SCAN_START, payload);
    }

    private static int defaultAccel(final int sequence, final int axis) {
        switch (axis) {
            case 0:
                return 4096 + (sequence % 5);
            case 1:
                return (sequence % 7) - 3;
            default:
                return 100;
        }
    }

    static byte[] endFrame(final int samples) {
        final byte[] payload = new byte[4];
        BLETypeConversions.writeUint16(payload, 2, samples);
        return frame(UltrahumanConstants.DATA_HEART_SCAN_END, payload);
    }

    /// {@code op <uint16 length> payload <crc16>}
    static byte[] frame(final byte operation, final byte[] payload) {
        final byte[] raw = new byte[3 + payload.length + 2];
        raw[0] = operation;
        BLETypeConversions.writeUint16(raw, 1, payload.length);
        System.arraycopy(payload, 0, raw, 3, payload.length);
        final int crc = CheckSums.crc16_ccitt(raw, 3, 3 + payload.length, 0xFFFF);
        BLETypeConversions.writeUint16(raw, 3 + payload.length, crc);
        return raw;
    }
}
