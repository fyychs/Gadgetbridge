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

import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.HEART_SCAN_EXPECTED_SAMPLES;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.HEART_SCAN_STATE_ABORTED;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.HEART_SCAN_STATE_IDLE;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.HEART_SCAN_STATE_RECORDING;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.HEART_SCAN_STATE_REJECTED;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.HEART_SCAN_STATE_SAVED;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.HEART_SCAN_STATE_SAVE_FAILED;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.HEART_SCAN_STATE_STARTING;

import android.content.Context;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.time.ZoneId;

import nodomain.freeyourgadget.gadgetbridge.BuildConfig;
import nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.util.GB;

/**
 * The heart scan Gadgetbridge started on the ring: it collects the frames, saves the scan and tells the screen
 * what happens. It belongs to the device support and not to the screen, so leaving the screen doesn't lose the scan.
 * <p>
 * The start command is the single byte {@code 66}. The ring replies {@code 66 00 01 01} a few seconds later and then streams
 * the scan, see {@link UltrahumanHeartScan}. A reply with another status or result byte rejects the scan. A rejection was
 * seen once, on a ring that had just been put on, and not in a capture: that it looks like {@code 66 ff 01 <code>} and that
 * the code 0x0A means "not worn (yet)" are hypotheses.
 * <p>
 * Gadgetbridge shares the connection with other apps, so the frames of a scan are only used between the start
 * command of Gadgetbridge and the end of that scan. All other frames and replies belong to another app.
 * <p>
 * A scan is saved when the end frame or the last sample arrived. If that doesn't happen in time, what arrived
 * is saved if it is at least 90 % of the scan and discarded otherwise, as is a scan that was interrupted by a
 * disconnect. The ring has no stop command, so a scan always runs to its end.
 * <p>
 * Who started the scan is kept with it: the user on the heart scan screen or the night heart scans, either in their
 * time window or in the series after going to sleep, see {@link UltrahumanNightScan}, which are told how each scan ended.
 */
final class UltrahumanHeartScanSession {
    private static final Logger LOG = LoggerFactory.getLogger(UltrahumanHeartScanSession.class);

    /// Told when a scan of Gadgetbridge has ended, on the main thread
    interface Listener {
        /**
         * @param trigger       what started the scan, one of the {@code HEART_SCAN_TRIGGER_} values
         * @param attempt       the number of the try for a night scan, 0 for another scan
         * @param state         how the scan ended: {@code HEART_SCAN_STATE_SAVED}, {@code _REJECTED}, {@code _ABORTED}
         *                      or {@code _SAVE_FAILED}
         * @param motionSeconds the seconds with movement of a saved scan
         */
        void onScanEnded(@NonNull String trigger, int attempt, int state, int motionSeconds);
    }

    /// The ring replies to the start a few seconds later: 1.7 to 6.3 s were seen, with the official app as well as with
    /// Gadgetbridge. 20 s is about three times the slowest reply.
    private static final long START_REPLY_TIMEOUT_MILLIS = 20_000;
    /// from the reply to the start: 60 s of samples plus 15 s. The ring ends the scan by itself, with its end frame about 2 s
    /// after the last sample, so this only matters if frames were lost.
    private static final long SCAN_TIMEOUT_MILLIS = 75_000;

    private final Context context;
    private final GBDevice device;
    private final Listener listener;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable timeout = this::onTimeout;

    private int state = HEART_SCAN_STATE_IDLE;
    /// the scan that is collected, {@code null} if none is running
    @Nullable
    private UltrahumanHeartScan scan;
    @Nullable
    private String firmware;
    private long startMillis;
    // what started the scan that runs or ran last
    private String trigger = UltrahumanConstants.HEART_SCAN_TRIGGER_MANUAL;
    private int attempt;

    // what the last scan ended with
    private double lastPulse = Double.NaN;
    private int lastMotion;
    private int lastCode;

    UltrahumanHeartScanSession(@NonNull final Context context, @NonNull final GBDevice device, @NonNull final Listener listener) {
        this.context = context;
        this.device = device;
        this.listener = listener;
    }

    /**
     * Prepares a scan, to be called right before the start command is written.
     *
     * @param startTrigger what starts the scan, one of the {@code HEART_SCAN_TRIGGER_} values
     * @param tryNumber    the number of the try for a night scan, 0 for another scan
     * @return {@code false} if a scan is running already
     */
    synchronized boolean begin(@Nullable final String firmwareRevision, @NonNull final String startTrigger, final int tryNumber) {
        if (scan != null) {
            return false;
        }
        scan = new UltrahumanHeartScan();
        firmware = firmwareRevision;
        trigger = startTrigger;
        attempt = tryNumber;
        startMillis = System.currentTimeMillis();
        lastPulse = Double.NaN;
        lastMotion = 0;
        lastCode = 0;
        state = HEART_SCAN_STATE_STARTING;
        handler.removeCallbacks(timeout);
        handler.postDelayed(timeout, START_REPLY_TIMEOUT_MILLIS);
        publish();
        return true;
    }

    /// @return {@code true} while Gadgetbridge waits for the reply to its start command
    synchronized boolean isStarting() {
        return scan != null && state == HEART_SCAN_STATE_STARTING;
    }

    /// @return {@code true} while a scan of Gadgetbridge is running
    synchronized boolean isRunning() {
        return scan != null;
    }

    /**
     * The reply to the start command.
     *
     * @param accepted {@code true} for "66 00 01 01"
     * @param code     the reply code that is shown if the ring rejected the scan
     */
    synchronized void onStartReply(final boolean accepted, final int code) {
        if (!isStarting()) {
            return;
        }

        handler.removeCallbacks(timeout);
        if (!accepted) {
            LOG.warn("UH>>GB heart scan rejected, code 0x{}", Integer.toHexString(code));
            scan = null;
            lastCode = code;
            state = HEART_SCAN_STATE_REJECTED;
            publish();
            notifyEnded();
            return;
        }

        LOG.info("UH>>GB heart scan started");
        // the time of the file is the one of the reply, when the samples begin to arrive: the frames carry no time of their own
        startMillis = System.currentTimeMillis();
        state = HEART_SCAN_STATE_RECORDING;
        handler.postDelayed(timeout, SCAN_TIMEOUT_MILLIS);
        publish();
    }

    /**
     * A frame of the stream on UUID_DATA, with the operation 0x66 or 0x68.
     *
     * @return {@code false} if the frame was dropped
     */
    synchronized boolean onFrame(@NonNull final byte[] raw, final boolean dropOnWrongCrc) {
        final UltrahumanHeartScan current = scan;
        if (current == null) {
            // the scan of another app on the shared connection, or the tail of an own scan that was finished
            LOG.debug("UH>>GB heart scan frame without a scan of Gadgetbridge: {}", GB.lazyHexdump(raw, 0, Math.min(raw.length, 8)));
            return true;
        }

        final int before = current.getHighestSequence();
        final UltrahumanHeartScan.FrameResult result = current.addFrame(raw, dropOnWrongCrc);
        switch (result) {
            case DROPPED:
                LOG.warn("UH>>GB dropped heart scan frame ({} bytes, {} CRC errors so far)", raw.length, current.getCrcErrors());
                return false;
            case END:
                LOG.info("UH>>GB heart scan ended, the ring sent {} samples", current.getEndFrameCount());
                finish(current.getEndFrameCount());
                return true;
            default:
                if (current.isComplete()) {
                    // saved with the last sample, so the end frame that follows about 2 s later finds no scan and is ignored
                    finish(HEART_SCAN_EXPECTED_SAMPLES);
                } else if (current.getHighestSequence() / UltrahumanConstants.HEART_SCAN_SAMPLE_RATE_HZ
                        != before / UltrahumanConstants.HEART_SCAN_SAMPLE_RATE_HZ) {
                    // once a second is enough for the screen
                    publish();
                }
                return true;
        }
    }

    /// The connection is gone, so the scan can't be completed.
    synchronized void onDisconnect() {
        if (scan != null) {
            LOG.info("UH>>GB heart scan interrupted by a disconnect");
            abort();
        }
    }

    /// A new connection starts without the result of the last scan.
    synchronized void reset() {
        if (scan != null) {
            abort();
        }
        state = HEART_SCAN_STATE_IDLE;
        lastPulse = Double.NaN;
        lastMotion = 0;
        lastCode = 0;
        publish();
    }

    /// The device support is gone or replaced: the timeouts are removed and a scan that runs is dropped without a result.
    synchronized void dispose() {
        handler.removeCallbacks(timeout);
        scan = null;
    }

    /// Publishes the state for a screen that was just opened
    synchronized void publish() {
        publish(null);
    }

    /// @param savedFile the name of the scan file that was saved just now, {@code null} if the state is only repeated
    private void publish(@Nullable final String savedFile) {
        final Intent intent = new Intent(UltrahumanConstants.ACTION_HEART_SCAN_UPDATE);
        intent.setPackage(BuildConfig.APPLICATION_ID);
        intent.putExtra(UltrahumanConstants.EXTRA_ADDRESS, device.getAddress());
        intent.putExtra(UltrahumanConstants.EXTRA_HEART_SCAN_STATE, state);
        intent.putExtra(UltrahumanConstants.EXTRA_HEART_SCAN_SAMPLES, scan == null ? 0 : scan.getHighestSequence());
        intent.putExtra(UltrahumanConstants.EXTRA_HEART_SCAN_PULSE, lastPulse);
        intent.putExtra(UltrahumanConstants.EXTRA_HEART_SCAN_MOTION, lastMotion);
        intent.putExtra(UltrahumanConstants.EXTRA_HEART_SCAN_CODE, lastCode);
        intent.putExtra(UltrahumanConstants.EXTRA_HEART_SCAN_TRIGGER, trigger);
        if (savedFile != null) {
            intent.putExtra(UltrahumanConstants.EXTRA_HEART_SCAN_FILE, savedFile);
        }
        LocalBroadcastManager.getInstance(context).sendBroadcast(intent);
    }

    private synchronized void onTimeout() {
        final UltrahumanHeartScan current = scan;
        if (current == null) {
            return;
        }
        if (state == HEART_SCAN_STATE_STARTING) {
            LOG.warn("UH>>GB no reply to the start of the heart scan");
            abort();
        } else {
            LOG.warn("UH>>GB heart scan without an end, {} samples received", current.getSampleCount());
            finish(HEART_SCAN_EXPECTED_SAMPLES);
        }
    }

    private void abort() {
        handler.removeCallbacks(timeout);
        scan = null;
        state = HEART_SCAN_STATE_ABORTED;
        publish();
        notifyEnded();
    }

    /// Tells the listener how the scan ended, outside of the lock of the session. The listener is the night scan, which
    /// only touches its state on the main thread.
    private void notifyEnded() {
        final String endedTrigger = trigger;
        final int endedAttempt = attempt;
        final int endedState = state;
        final int endedMotion = lastMotion;
        handler.post(() -> listener.onScanEnded(endedTrigger, endedAttempt, endedState, endedMotion));
    }

    /**
     * Ends the scan: it is saved if enough of it arrived.
     *
     * @param expected the number of samples the scan should have, to tell if enough of it arrived
     */
    private void finish(final int expected) {
        handler.removeCallbacks(timeout);
        final UltrahumanHeartScan finished = scan;
        scan = null;
        if (finished == null) {
            return;
        }

        final int motionSeconds = finished.getMotionSeconds();
        LOG.info("UH>>GB heart scan: {} of {} samples, {} missing, {} CRC errors, {} malformed frames, {} samples ignored, {} s with movement",
                finished.getSampleCount(), expected, finished.getMissingSamples(), finished.getCrcErrors(),
                finished.getMalformedFrames(), finished.getIgnoredSamples(), motionSeconds);

        // a few missing samples are recorded in the file header and the pulse estimate fills the gaps, but a scan with
        // less than 90 % of its samples is not worth keeping
        if (!finished.isUsable(expected)) {
            state = HEART_SCAN_STATE_ABORTED;
            publish();
            notifyEnded();
            return;
        }

        final UltrahumanHeartScan.PulseEstimate pulse = finished.estimatePulse();
        lastPulse = pulse == null ? Double.NaN : pulse.bpm;
        lastMotion = motionSeconds;
        String savedFile = null;
        try {
            final File file = save(finished);
            LOG.info("UH>>GB heart scan saved as {}", file.getName());
            savedFile = file.getName();
            state = HEART_SCAN_STATE_SAVED;
        } catch (final IOException e) {
            LOG.error("UH>>GB heart scan could not be saved", e);
            state = HEART_SCAN_STATE_SAVE_FAILED;
        }
        publish(savedFile);
        notifyEnded();
    }

    private File save(@NonNull final UltrahumanHeartScan finished) throws IOException {
        final File exportDirectory = device.getDeviceCoordinator().getWritableExportDirectory(device, true);
        final File directory = UltrahumanHeartScanFiles.getDirectory(exportDirectory);
        if (!directory.isDirectory() && !directory.mkdirs()) {
            throw new IOException("Cannot create " + directory);
        }

        final ZoneId zone = ZoneId.systemDefault();
        // named after the start time: only one scan runs at a time and one lasts a minute, so the names don't collide
        final File file = new File(directory, UltrahumanHeartScanFiles.getFileName(startMillis, zone));
        try (Writer writer = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8))) {
            finished.writeCsv(writer, startMillis, zone, firmware, trigger, attempt);
        } catch (final IOException e) {
            // a half written file would be listed as a scan
            if (!file.delete()) {
                LOG.warn("UH>>GB could not delete the incomplete {}", file.getName());
            }
            throw e;
        }
        return file;
    }
}
