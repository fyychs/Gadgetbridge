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

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.io.IOException;
import java.io.Writer;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.Arrays;
import java.util.Locale;

import nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants;
import nodomain.freeyourgadget.gadgetbridge.service.btle.BLETypeConversions;

/**
 * Collects the frames of a heart scan, the 60 second raw PPG recording of the ring, and turns them into a CSV file.
 * Pure Java without any Android or BLE dependency.
 * <p>
 * What the ring does (observed on firmware 02.01): the one byte command {@code 66} starts the recording, and the ring
 * streams 1500 samples (60 s at 25 Hz) in about 150 frames of 6 to 11 samples. It ends the scan by itself, with an end frame
 * that comes about 2 s after the last sample. There is no stop command, and the official app sends no duration either
 * (whether the ring would accept one was not tested).
 * The ring doesn't abort a scan when the hand moves: all 1500 samples arrive anyway, so a disturbed scan can only be
 * recognised in the accelerometer, see {@link #getMotionSeconds}.
 * <p>
 * Only the raw data is kept, with a rough pulse estimate and the seconds with movement. The official app sends the same
 * frames to a cloud service for its rhythm analysis, which is not reproduced here. The CSV file is meant to be shared and
 * analysed elsewhere.
 * <p>
 * The frames arrive on UUID_DATA:
 * <ul>
 * <li>samples: {@code 66 <uint16 length> <length bytes> <crc16>}, the payload is a number of 20-byte samples</li>
 * <li>end: {@code 68 04 00 <uint16 0> <uint16 sample count> <crc16>}</li>
 * </ul>
 * A sample is {@code uint32 ppg0, uint32 ppg1, uint32 ppg2, int16 accelX, int16 accelY, int16 accelZ,
 * uint16 sequence}, all little-endian. The sequence starts with 1 and continues across the frames.
 * The accelerometer values are in counts of 1/4096 g.
 * The CRC is the one of the other streams, see {@link UltrahumanCrc#isStreamFrameValid}.
 * <p>
 * Which LED a PPG channel belongs to is unknown. Not thread safe.
 */
public final class UltrahumanHeartScan {
    /// What became of a frame that was added
    public enum FrameResult {
        /// the frame carried samples
        SAMPLES,
        /// the frame is the end of the scan
        END,
        /// the frame was dropped: wrong checksum or not a valid frame
        DROPPED
    }

    /// the pulse estimate of the channel with the strongest peak
    public static final class PulseEstimate {
        public final double bpm;
        /// the share of the power of the whole band that lies within a few bpm around the peak, 0 to 1
        public final double share;
        /// 0 to 2 for ppg0 to ppg2
        public final int channel;

        PulseEstimate(final double bpm, final double share, final int channel) {
            this.bpm = bpm;
            this.share = share;
            this.channel = channel;
        }
    }

    // 3 * 4 bytes of PPG, 3 * 2 bytes of acceleration and 2 bytes of sequence number
    static final int SAMPLE_SIZE = 20;
    private static final int CHANNELS = 3;

    // operation (1 byte) and length (uint16)
    private static final int FRAME_HEADER_SIZE = 3;
    private static final int CRC_SIZE = 2;
    // the end frame carries two uint16: a first one that was always 0 in the captures (meaning not known) and the sample count
    private static final int END_PAYLOAD_SIZE = 4;
    // the sample count follows the header and the first uint16
    private static final int END_COUNT_OFFSET = 5;

    /// far more than a scan has, so that a misbehaving ring can't fill the memory
    private static final int MAX_SAMPLES = 4 * UltrahumanConstants.HEART_SCAN_EXPECTED_SAMPLES;
    private static final int INITIAL_CAPACITY = UltrahumanConstants.HEART_SCAN_EXPECTED_SAMPLES + 100;
    private static final int SAMPLE_INTERVAL_MILLIS = 1000 / UltrahumanConstants.HEART_SCAN_SAMPLE_RATE_HZ;

    // pulse estimate
    /// 4 s for the PPG signal to settle after the LEDs were switched on. In the captures all three channels show the same
    /// spectral peak once this time has passed.
    private static final int SETTLING_SAMPLES = 4 * UltrahumanConstants.HEART_SCAN_SAMPLE_RATE_HZ;
    /// 1 s (an odd number of samples), centered: the baseline that is removed from the signal
    private static final int BASELINE_WINDOW = UltrahumanConstants.HEART_SCAN_SAMPLE_RATE_HZ;
    /// 10 s are the least that gives a usable spectrum
    private static final int MIN_ESTIMATE_SAMPLES = 10 * UltrahumanConstants.HEART_SCAN_SAMPLE_RATE_HZ;
    // the range in which a pulse is looked for: a scan is taken at rest or asleep, so this is wide enough
    private static final double MIN_BPM = 40.0;
    private static final double MAX_BPM = 180.0;
    // finer than the resolution of the spectrum (about 1 bpm for a whole scan), so a peak between two bins is not missed
    private static final double BPM_STEP = 0.5;
    /// the power this far from the peak counts as the peak's own
    private static final double PEAK_HALF_WIDTH_BPM = 3.0;

    // movement
    /// the accelerometer counts per g, confirmed with a ring at rest, where the magnitude is 4096 counts
    private static final double ACCEL_COUNTS_PER_G = 4096.0;
    /// 1 s of samples: the window in which the movement is measured
    private static final int MOTION_WINDOW_SAMPLES = UltrahumanConstants.HEART_SCAN_SAMPLE_RATE_HZ;
    /// A second counts as movement if the standard deviation of the acceleration magnitude within it is above this, in g.
    /// At rest it is about 0.003 g, and 0.6 to 2 g while the hand moves. The magnitude doesn't change with the
    /// orientation, so a hand that is held still at an angle is no movement. The threshold is far above the noise at rest and
    /// well below even a light movement of the hand (about 0.2 g was seen in night scans).
    private static final double MOTION_STD_DEV_G = 0.05;

    private final long[][] ppg = new long[CHANNELS][INITIAL_CAPACITY];
    private final short[][] accel = new short[3][INITIAL_CAPACITY];
    private int[] sequence = new int[INITIAL_CAPACITY];
    private int count;
    private int highestSequence;
    private int endFrameCount = -1;

    private int crcErrors;
    private int malformedFrames;
    private int ignoredSamples;

    private PulseEstimate pulse;
    private boolean pulseKnown;

    /**
     * Adds a frame of the scan.
     *
     * @param dropOnWrongCrc {@code false} to use frames with a wrong CRC anyway: the CRC layout is only confirmed
     *                       for firmware 02.01. The wrong CRC is counted in both cases.
     */
    @NonNull
    public FrameResult addFrame(@NonNull final byte[] raw, final boolean dropOnWrongCrc) {
        if (raw.length < FRAME_HEADER_SIZE + CRC_SIZE
                || (raw[0] != UltrahumanConstants.OPERATION_HEART_SCAN_START && raw[0] != UltrahumanConstants.DATA_HEART_SCAN_END)) {
            malformedFrames++;
            return FrameResult.DROPPED;
        }

        final int length = BLETypeConversions.toUint16(raw, 1);
        if (raw.length != FRAME_HEADER_SIZE + length + CRC_SIZE) {
            malformedFrames++;
            return FrameResult.DROPPED;
        }

        if (!UltrahumanCrc.isStreamFrameValid(raw)) {
            crcErrors++;
            if (dropOnWrongCrc) {
                return FrameResult.DROPPED;
            }
        }

        if (raw[0] == UltrahumanConstants.DATA_HEART_SCAN_END) {
            if (length != END_PAYLOAD_SIZE) {
                malformedFrames++;
                return FrameResult.DROPPED;
            }
            endFrameCount = BLETypeConversions.toUint16(raw, END_COUNT_OFFSET);
            return FrameResult.END;
        }

        if (length == 0 || length % SAMPLE_SIZE != 0) {
            malformedFrames++;
            return FrameResult.DROPPED;
        }
        for (int offset = FRAME_HEADER_SIZE; offset < FRAME_HEADER_SIZE + length; offset += SAMPLE_SIZE) {
            addSample(raw, offset);
        }
        return FrameResult.SAMPLES;
    }

    private void addSample(final byte[] raw, final int offset) {
        final int seq = BLETypeConversions.toUint16(raw, offset + 18);
        // a repeated or reordered sample would break the time line
        if (seq <= highestSequence || count >= MAX_SAMPLES) {
            ignoredSamples++;
            return;
        }
        if (count == sequence.length) {
            grow();
        }

        for (int channel = 0; channel < CHANNELS; channel++) {
            ppg[channel][count] = BLETypeConversions.toUnsigned(BLETypeConversions.toUint32(raw, offset + channel * 4));
        }
        for (int axis = 0; axis < 3; axis++) {
            accel[axis][count] = (short) BLETypeConversions.toInt16(raw[offset + 12 + axis * 2], raw[offset + 13 + axis * 2]);
        }
        sequence[count] = seq;
        count++;
        highestSequence = seq;
        pulseKnown = false;
    }

    private void grow() {
        final int capacity = sequence.length * 2;
        sequence = Arrays.copyOf(sequence, capacity);
        for (int channel = 0; channel < CHANNELS; channel++) {
            ppg[channel] = Arrays.copyOf(ppg[channel], capacity);
        }
        for (int axis = 0; axis < 3; axis++) {
            accel[axis] = Arrays.copyOf(accel[axis], capacity);
        }
    }

    /// @return the number of samples that were received
    public int getSampleCount() {
        return count;
    }

    /// @return the highest sequence number that was received, so the position in the scan
    public int getHighestSequence() {
        return highestSequence;
    }

    public boolean hasEndFrame() {
        return endFrameCount >= 0;
    }

    /// @return the number of samples the ring says it sent, -1 as long as the end frame is missing
    public int getEndFrameCount() {
        return endFrameCount;
    }

    /// @return the number of samples that are missing in the sequence, or that the end frame counted more
    public int getMissingSamples() {
        return Math.max(0, Math.max(highestSequence, endFrameCount) - count);
    }

    public int getCrcErrors() {
        return crcErrors;
    }

    /// @return the number of frames that didn't have the layout of a frame
    public int getMalformedFrames() {
        return malformedFrames;
    }

    /// @return the number of samples that were not used because their sequence did not go on
    public int getIgnoredSamples() {
        return ignoredSamples;
    }

    /**
     * The number of seconds in which the hand moved. The ring doesn't stop a scan then, the movement is only
     * visible in the accelerometer: the scan is split into windows of 1 s (25 samples, by sequence number), and
     * a window counts if the standard deviation of the acceleration magnitude in it is above 0.05 g.
     * A window with fewer than 2 samples can't be judged and doesn't count.
     * <p>
     * A moving hand disturbs the pulse estimate and the PPG signal. The scan is saved anyway, and this number lets the user
     * see which scans to distrust and lets the night scans decide on a retry.
     */
    public int getMotionSeconds() {
        int moving = 0;
        int from = 0;
        while (from < count) {
            // the sequence numbers only go up, so the samples of a window follow each other
            final int window = (sequence[from] - 1) / MOTION_WINDOW_SAMPLES;
            int to = from + 1;
            while (to < count && (sequence[to] - 1) / MOTION_WINDOW_SAMPLES == window) {
                to++;
            }
            if (isMoving(from, to)) {
                moving++;
            }
            from = to;
        }
        return moving;
    }

    /// @return {@code true} if the acceleration magnitude of the samples {@code from} to {@code to} (exclusive) varies
    private boolean isMoving(final int from, final int to) {
        final int n = to - from;
        if (n < 2) {
            return false;
        }

        final double[] magnitude = new double[n];
        double sum = 0;
        for (int i = 0; i < n; i++) {
            final double x = accel[0][from + i];
            final double y = accel[1][from + i];
            final double z = accel[2][from + i];
            magnitude[i] = Math.sqrt(x * x + y * y + z * z) / ACCEL_COUNTS_PER_G;
            sum += magnitude[i];
        }

        final double mean = sum / n;
        double squares = 0;
        for (final double value : magnitude) {
            squares += (value - mean) * (value - mean);
        }
        return Math.sqrt(squares / n) > MOTION_STD_DEV_G;
    }

    /// @return {@code true} if all samples of a scan arrived, the end frame is not needed then: the scan can be saved
    /// without waiting the 2 s or so until the end frame comes
    public boolean isComplete() {
        return highestSequence >= UltrahumanConstants.HEART_SCAN_EXPECTED_SAMPLES;
    }

    /**
     * @param expected the number of samples the scan should have
     * @return {@code true} if at least 90 % of them were received, which is enough for the pulse estimate
     */
    public boolean isUsable(final int expected) {
        return count > 0 && count * 10L >= expected * 9L;
    }

    /**
     * The pulse of the scan, estimated from the spectrum of the PPG channels. An estimate for a quick look only:
     * it assumes the pulse is the strongest periodic signal of a channel between 40 and 180 bpm.
     * <ol>
     * <li>the first 4 s are skipped</li>
     * <li>the baseline is removed with a centered moving average of 1 s</li>
     * <li>the DFT is evaluated for 40 to 180 bpm in steps of 0.5 bpm, and the strongest bin gives the pulse</li>
     * <li>the channel with the highest share of the band power around the peak is used</li>
     * </ol>
     * Missing samples are filled in by interpolation.
     *
     * @return {@code null} if the scan is too short
     */
    @Nullable
    public PulseEstimate estimatePulse() {
        if (!pulseKnown) {
            pulse = computePulse();
            pulseKnown = true;
        }
        return pulse;
    }

    @Nullable
    private PulseEstimate computePulse() {
        PulseEstimate best = null;
        for (int channel = 0; channel < CHANNELS; channel++) {
            final double[] residual = removeBaseline(denseChannel(channel));
            if (residual == null) {
                return null;
            }
            final PulseEstimate estimate = strongestPeak(residual, channel);
            if (estimate != null && (best == null || estimate.share > best.share)) {
                best = estimate;
            }
        }
        return best;
    }

    /// The channel as a series with one value per sequence number, the gaps are filled in linearly
    private double[] denseChannel(final int channel) {
        final double[] dense = new double[highestSequence];
        int previous = -1;
        for (int i = 0; i < count; i++) {
            final int index = sequence[i] - 1;
            final double value = ppg[channel][i];
            if (previous == -1) {
                // the samples before the first one are missing
                Arrays.fill(dense, 0, index, value);
            } else if (index - previous > 1) {
                final double from = dense[previous];
                final int gap = index - previous;
                for (int j = 1; j < gap; j++) {
                    dense[previous + j] = from + (value - from) * j / gap;
                }
            }
            dense[index] = value;
            previous = index;
        }
        return dense;
    }

    /// @return the signal without its baseline, without the settling time and the edges, or {@code null} if too short
    @Nullable
    private static double[] removeBaseline(final double[] signal) {
        final int half = BASELINE_WINDOW / 2;
        final int start = Math.max(SETTLING_SAMPLES, half);
        final int end = signal.length - half;
        if (end - start < MIN_ESTIMATE_SAMPLES) {
            return null;
        }

        final double[] prefix = new double[signal.length + 1];
        for (int i = 0; i < signal.length; i++) {
            prefix[i + 1] = prefix[i] + signal[i];
        }

        final double[] residual = new double[end - start];
        for (int i = start; i < end; i++) {
            final double baseline = (prefix[i + half + 1] - prefix[i - half]) / BASELINE_WINDOW;
            residual[i - start] = signal[i] - baseline;
        }
        return residual;
    }

    @Nullable
    private static PulseEstimate strongestPeak(final double[] signal, final int channel) {
        final int bins = (int) Math.round((MAX_BPM - MIN_BPM) / BPM_STEP) + 1;
        final double[] power = new double[bins];
        double total = 0;
        int peak = 0;

        for (int bin = 0; bin < bins; bin++) {
            final double hertz = (MIN_BPM + bin * BPM_STEP) / 60.0;
            final double omega = 2.0 * Math.PI * hertz / UltrahumanConstants.HEART_SCAN_SAMPLE_RATE_HZ;
            final double stepCos = Math.cos(omega);
            final double stepSin = Math.sin(omega);

            // the phasor exp(-i * omega * n), advanced by one step per sample
            double cos = 1.0;
            double sin = 0.0;
            double real = 0.0;
            double imaginary = 0.0;
            for (final double value : signal) {
                real += value * cos;
                imaginary -= value * sin;
                final double nextCos = cos * stepCos - sin * stepSin;
                sin = sin * stepCos + cos * stepSin;
                cos = nextCos;
            }

            power[bin] = real * real + imaginary * imaginary;
            total += power[bin];
            if (power[bin] > power[peak]) {
                peak = bin;
            }
        }

        if (!(total > 0.0)) {
            return null;
        }

        final int reach = (int) Math.round(PEAK_HALF_WIDTH_BPM / BPM_STEP);
        double near = 0;
        for (int bin = Math.max(0, peak - reach); bin <= Math.min(bins - 1, peak + reach); bin++) {
            near += power[bin];
        }
        return new PulseEstimate(MIN_BPM + peak * BPM_STEP, near / total, channel);
    }

    /**
     * Writes the scan as CSV: comment lines that start with {@code #}, a header row and a row per sample.
     * The numbers are plain ASCII.
     * <p>
     * The comment lines are {@code # key=value} pairs, which {@link UltrahumanHeartScanFiles#readSummary} reads for the list
     * of scans, and the labels that the user adds later go into the same block. The notes in it explain the file to
     * someone who gets it without Gadgetbridge. The time of a row is worked out from its sequence number (40 ms per
     * sample) and not from when the frame arrived, as the frames carry no time, so gaps stay visible in the time column.
     *
     * @param startEpochMillis when the scan started
     * @param zone             the time zone for the start time in the header
     * @param firmware         the firmware revision of the ring, {@code null} if unknown
     * @param trigger          what started the scan, one of the {@code HEART_SCAN_TRIGGER_} values
     * @param attempt          the number of the try of a night scan, 0 for a scan that has no tries
     */
    public void writeCsv(@NonNull final Writer out, final long startEpochMillis, @NonNull final ZoneId zone,
                         @Nullable final String firmware, @NonNull final String trigger, final int attempt) throws IOException {
        final PulseEstimate estimate = estimatePulse();
        final OffsetDateTime start = OffsetDateTime.ofInstant(Instant.ofEpochMilli(startEpochMillis), zone).truncatedTo(ChronoUnit.SECONDS);

        out.write("# Raw PPG of a heart scan of an Ultrahuman Ring AIR, written by Gadgetbridge\n");
        out.write("# start=" + start.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME) + "\n");
        out.write("# rate_hz=" + UltrahumanConstants.HEART_SCAN_SAMPLE_RATE_HZ + "\n");
        // the revision comes from the ring: keep it on one line and plain ASCII, whatever it contains
        out.write("# firmware=" + (firmware == null ? "unknown" : firmware.replaceAll("[^\\x20-\\x7E]", "?")) + "\n");
        out.write("# samples=" + count + "\n");
        out.write("# missing=" + getMissingSamples() + "\n");
        out.write("# crc_errors=" + crcErrors + "\n");
        out.write("# malformed_frames=" + malformedFrames + "\n");
        out.write("# motion_seconds=" + getMotionSeconds() + "\n");
        out.write("# trigger=" + trigger + "\n");
        if (attempt > 0) {
            out.write("# attempt=" + attempt + "\n");
        }
        if (estimate != null) {
            out.write(String.format(Locale.ROOT, "# pulse_bpm_estimate=%.1f\n", estimate.bpm));
            out.write(String.format(Locale.ROOT, "# pulse_channel=ppg%d\n", estimate.channel));
            out.write(String.format(Locale.ROOT, "# band_power_share=%.2f\n", estimate.share));
        } else {
            out.write("# pulse_bpm_estimate=n/a\n");
        }
        out.write("# note=the pulse is an estimate from the strongest periodic signal between 40 and 180 bpm\n");
        out.write("# note=which LED belongs to ppg0, ppg1 and ppg2 is unknown; accel_x, accel_y and accel_z are 4096 counts per g\n");
        out.write("# note=motion_seconds counts the seconds in which the standard deviation of the acceleration magnitude was above 0.05 g\n");
        out.write("sample,time_ms,ppg0,ppg1,ppg2,accel_x,accel_y,accel_z\n");

        final StringBuilder row = new StringBuilder(80);
        for (int i = 0; i < count; i++) {
            row.setLength(0);
            row.append(sequence[i]).append(',')
                    .append((long) (sequence[i] - 1) * SAMPLE_INTERVAL_MILLIS).append(',')
                    .append(ppg[0][i]).append(',')
                    .append(ppg[1][i]).append(',')
                    .append(ppg[2][i]).append(',')
                    .append(accel[0][i]).append(',')
                    .append(accel[1][i]).append(',')
                    .append(accel[2][i]).append('\n');
            out.append(row);
        }
    }
}
