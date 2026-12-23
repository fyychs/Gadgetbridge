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

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import androidx.annotation.NonNull;
import androidx.annotation.VisibleForTesting;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.concurrent.Executor;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;

/**
 * Sends the answers to the queries of other apps. The database is read and the answer is sent on a thread of its own, never
 * on the main thread, and only with {@link PendingIntent#send} of the app that asked and a plain fill-in intent that holds
 * the extras of the answer.
 */
public final class HeartRateResponder {
    private static final Logger LOG = LoggerFactory.getLogger(HeartRateResponder.class);

    // one worker for the whole app, so that the answers of all devices go out in the order of the queries
    private static final HeartRateResponder SHARED = new HeartRateResponder(newWorker());

    private final Executor executor;

    // a test hands in an executor that runs on the calling thread
    @VisibleForTesting
    public HeartRateResponder(@NonNull final Executor executor) {
        this.executor = executor;
    }

    @NonNull
    public static HeartRateResponder shared() {
        return SHARED;
    }

    private static Executor newWorker() {
        // one thread that ends when there is nothing to do, so the answers go out in the order of the queries
        final ThreadPoolExecutor worker = new ThreadPoolExecutor(1, 1, 30, TimeUnit.SECONDS, new LinkedBlockingQueue<>(),
                runnable -> {
                    final Thread thread = new Thread(runnable, "HeartRateResponder");
                    thread.setDaemon(true);
                    return thread;
                });
        worker.allowCoreThreadTimeOut(true);
        return worker;
    }

    /// Sends the answer, from any thread
    public void send(@NonNull final Context context, @NonNull final PendingIntent reply, @NonNull final HeartRateReply answer,
                     @NonNull final HeartRateQueryNames names) {
        run(() -> deliver(context, reply, answer, names));
    }

    /**
     * Sends the answer with the latest stored value of the device, from any thread. The database is read for every status but
     * DISABLED: the user did not allow it, so it isn't even read.
     *
     * @param status one of the statuses but OK
     */
    public void sendWithStored(@NonNull final Context context, @NonNull final GBDevice device,
                               @NonNull final PendingIntent reply, @NonNull final HeartRateStatus status,
                               @NonNull final HeartRateQueryNames names) {
        run(() -> {
            final HeartRateReply.Value stored = status == HeartRateStatus.DISABLED ? null : HeartRateStore.latest(device);
            deliver(context, reply, HeartRateReply.withStored(status, stored, device.getAddress()), names);
        });
    }

    /// Sends the answer to the query for the devices, from any thread
    public void sendDevices(@NonNull final Context context, @NonNull final PendingIntent reply,
                            @NonNull final HeartRateDevicesAnswer answer) {
        run(() -> {
            final Intent fillIn = new Intent();
            answer.writeTo(fillIn);
            deliver(context, reply, fillIn, answer.status.name());
        });
    }

    private static void deliver(final Context context, final PendingIntent reply, final HeartRateReply answer,
                                final HeartRateQueryNames names) {
        final Intent fillIn = new Intent();
        answer.writeTo(fillIn, names);
        deliver(context, reply, fillIn, answer.status.name());
    }

    private static void deliver(final Context context, final PendingIntent reply, final Intent fillIn, final String status) {
        try {
            // the fill-in intent only adds its extras to the intent inside the PendingIntent, which stays the app's own
            reply.send(context, 0, fillIn);
        } catch (final PendingIntent.CanceledException e) {
            LOG.info("Answer {} not delivered, the PendingIntent was canceled", status);
        } catch (final RuntimeException e) {
            LOG.warn("Answer {} not delivered: {}", status, e.toString());
        }
    }

    /// Runs the task on the worker. Nothing it throws may reach the thread, which would end the app.
    private void run(@NonNull final Runnable task) {
        try {
            executor.execute(() -> {
                try {
                    task.run();
                } catch (final RuntimeException e) {
                    LOG.error("Answer failed {}", e.getMessage(), e);
                }
            });
        } catch (final RejectedExecutionException e) {
            LOG.info("Answer dropped, the worker is gone");
        }
    }
}
