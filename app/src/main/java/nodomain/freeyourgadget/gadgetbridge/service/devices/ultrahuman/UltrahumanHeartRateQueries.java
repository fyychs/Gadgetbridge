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

import android.app.PendingIntent;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import nodomain.freeyourgadget.gadgetbridge.externalevents.heartrate.HeartRateQueryNames;
import nodomain.freeyourgadget.gadgetbridge.externalevents.heartrate.HeartRateReply;
import nodomain.freeyourgadget.gadgetbridge.externalevents.heartrate.HeartRateResponder;
import nodomain.freeyourgadget.gadgetbridge.externalevents.heartrate.HeartRateStatus;

/**
 * Takes the heart rate of the ring for the queries of other apps, see {@code EventHandler#onHeartRateQuery}. The core of
 * Gadgetbridge decided already that the ring answers and that the user allowed it. The decisions about the ring are in
 * {@link UltrahumanHeartRateRules} and the shared live measurement in {@link UltrahumanLiveHeartRate}.
 * <p>
 * The query and the timer run on the main thread, like the readings and the disconnect that are posted to it. The database
 * is read and the answer is sent by the {@link HeartRateResponder} on a thread of its own.
 */
final class UltrahumanHeartRateQueries {
    private static final Logger LOG = LoggerFactory.getLogger(UltrahumanHeartRateQueries.class);

    private final UltrahumanDeviceSupport support;
    private final Context context;
    private final HeartRateResponder responder = HeartRateResponder.shared();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final UltrahumanLiveHeartRate live = new UltrahumanLiveHeartRate(new UltrahumanLiveHeartRate.Environment() {
        @Override
        public void start() {
            support.startLiveHeartRateForQuery();
        }

        @Override
        public void stop() {
            support.stopLiveHeartRateForQuery();
        }

        @Override
        public void armTimeout(final long millis) {
            handler.removeCallbacks(onTimeout);
            handler.postDelayed(onTimeout, millis);
        }

        @Override
        public void cancelTimeout() {
            handler.removeCallbacks(onTimeout);
        }
    });
    private final Runnable onTimeout = new Runnable() {
        @Override
        public void run() {
            live.onTimeout();
        }
    };
    private volatile boolean disposed;

    UltrahumanHeartRateQueries(@NonNull final UltrahumanDeviceSupport support) {
        this.support = support;
        this.context = support.getContext();
    }

    /// A query that the core handed over, on the main thread. It is always answered, once.
    void onQuery(@NonNull final PendingIntent reply, final boolean fresh, @NonNull final HeartRateQueryNames names) {
        if (disposed) {
            answerWithStored(reply, HeartRateStatus.NOT_CONNECTED, names);
            return;
        }

        final UltrahumanHeartRateRules.Plan plan = UltrahumanHeartRateRules.plan(support.isReadyForHeartScan(),
                support.isHeartScanRunning(), support.getRingMode(), fresh);
        LOG.info("UH>>GB heart rate query, fresh {}: {}", fresh, plan);

        final HeartRateStatus status = UltrahumanHeartRateRules.statusOf(plan);
        if (status != null) {
            answerWithStored(reply, status, names);
            return;
        }
        live.request(result -> onResult(reply, names, result), plan == UltrahumanHeartRateRules.Plan.JOIN);
    }

    /// A reading of the ring, from any thread
    void onReading(final int heartRate) {
        if (!UltrahumanHeartRateRules.isHeartRate(heartRate)) {
            return;
        }
        final long now = System.currentTimeMillis();
        handler.post(() -> live.onValue(heartRate, now));
    }

    /// The user starts the live heart rate on the device card, from any thread
    void onUserStartedLive() {
        handler.post(live::onUserStartedLive);
    }

    /// The connection is gone, from any thread: the queries that wait are answered and the timer ends
    void onDisconnect() {
        handler.post(live::onDisconnect);
    }

    /// Answers what still waits and takes no more queries
    void dispose() {
        disposed = true;
        handler.post(live::onDisconnect);
    }

    /// The measurement ended, on the main thread
    private void onResult(@NonNull final PendingIntent reply, @NonNull final HeartRateQueryNames names,
                          @NonNull final UltrahumanLiveHeartRate.Result result) {
        switch (result.outcome) {
            case FRESH:
                responder.send(context, reply, new HeartRateReply(HeartRateStatus.OK,
                        new HeartRateReply.Value(result.heartRate, result.timeMillis, true), support.getDevice().getAddress()), names);
                break;
            case DISCONNECTED:
                answerWithStored(reply, HeartRateStatus.NOT_CONNECTED, names);
                break;
            default:
                final int mode = support.getRingMode();
                if (!result.startedByUs) {
                    // the mode that was joined gave no heart rate: it may be one that ended without telling, so ask the ring
                    support.refreshRingMode();
                }
                answerWithStored(reply, UltrahumanHeartRateRules.statusOnTimeout(result.startedByUs, mode), names);
                break;
        }
    }

    private void answerWithStored(@NonNull final PendingIntent reply, @NonNull final HeartRateStatus status,
                                  @NonNull final HeartRateQueryNames names) {
        responder.sendWithStored(context, support.getDevice(), reply, status, names);
    }
}
