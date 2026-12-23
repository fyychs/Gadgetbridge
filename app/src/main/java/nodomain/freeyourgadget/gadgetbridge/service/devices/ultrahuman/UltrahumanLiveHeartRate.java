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

import java.util.ArrayList;
import java.util.List;

/**
 * One live heart rate measurement that any number of queries share. The first query starts the heart rate of the ring
 * (or joins one that runs), the first valid value answers all queries that wait, and the heart rate is stopped again, but
 * only if the measurement started it: what the user or another app started is left running.
 * <p>
 * Every call comes from the main thread, and nothing here knows about the ring, the clock or Android: the commands and the
 * timer are the {@link Environment}, which makes the flow testable. A measurement ends with a value, with the timeout or
 * with a disconnect, and after that all state is gone.
 */
final class UltrahumanLiveHeartRate {
    /// How long a query waits for a reading. The first value came about 5 to 6 s after the start on the ring, so this
    /// leaves room for a slow start. Without a value the asking app gets the stored one, see UltrahumanHeartRateRules.
    static final long TIMEOUT_MILLIS = 20_000;

    enum Outcome {
        /// a reading came in
        FRESH,
        /// no reading came in within {@link #TIMEOUT_MILLIS}
        TIMEOUT,
        /// the connection was lost before a reading came in
        DISCONNECTED
    }

    /// How a measurement ended, for every query that waited for it
    static final class Result {
        @NonNull
        final Outcome outcome;
        /// the reading, only for {@link Outcome#FRESH}
        final int heartRate;
        /// when the reading came in, only for {@link Outcome#FRESH}
        final long timeMillis;
        /// the measurement started the heart rate itself
        final boolean startedByUs;

        Result(@NonNull final Outcome outcome, final int heartRate, final long timeMillis, final boolean startedByUs) {
            this.outcome = outcome;
            this.heartRate = heartRate;
            this.timeMillis = timeMillis;
            this.startedByUs = startedByUs;
        }
    }

    interface Waiter {
        void onResult(@NonNull Result result);
    }

    interface Environment {
        /// starts the heart rate of the ring
        void start();

        /// stops the heart rate of the ring, only called for a heart rate that the measurement started and only while connected
        void stop();

        /// sets the timer that calls {@link #onTimeout()}, a timer that was set before is replaced
        void armTimeout(long millis);

        void cancelTimeout();
    }

    private final Environment environment;
    private final List<Waiter> waiters = new ArrayList<>();
    private boolean startedByUs;

    UltrahumanLiveHeartRate(@NonNull final Environment environment) {
        this.environment = environment;
    }

    boolean isMeasuring() {
        return !waiters.isEmpty();
    }

    /**
     * A query that wants a new reading. A query that comes while a measurement runs shares it, with the time that is left.
     *
     * @param alreadyLive the ring streams its heart rate already, so there is nothing to start and nothing to stop
     */
    void request(@NonNull final Waiter waiter, final boolean alreadyLive) {
        final boolean first = waiters.isEmpty();
        waiters.add(waiter);
        if (!first) {
            return;
        }
        startedByUs = !alreadyLive;
        if (startedByUs) {
            environment.start();
        }
        environment.armTimeout(TIMEOUT_MILLIS);
    }

    /// A reading of the ring, a value that is not a heart rate is no reading
    void onValue(final int heartRate, final long nowMillis) {
        if (waiters.isEmpty() || !UltrahumanHeartRateRules.isHeartRate(heartRate)) {
            return;
        }
        finish(Outcome.FRESH, heartRate, nowMillis);
    }

    /// The timer ran out. A timer that went off while the value came in is no problem, there is nothing that waits then.
    void onTimeout() {
        if (!waiters.isEmpty()) {
            finish(Outcome.TIMEOUT, -1, -1);
        }
    }

    /// The connection is gone: nothing can be stopped, and the ring ends the heart rate by itself after its duration
    void onDisconnect() {
        if (!waiters.isEmpty()) {
            finish(Outcome.DISCONNECTED, -1, -1);
        }
    }

    /// The user starts the heart rate on the device card while a measurement runs: it is theirs now, so it isn't stopped
    void onUserStartedLive() {
        startedByUs = false;
    }

    private void finish(@NonNull final Outcome outcome, final int heartRate, final long timeMillis) {
        final List<Waiter> done = new ArrayList<>(waiters);
        final Result result = new Result(outcome, heartRate, timeMillis, startedByUs);
        // the state is gone before anything is called, so a waiter that asks again begins a new measurement
        waiters.clear();
        startedByUs = false;

        environment.cancelTimeout();
        // a connection that is gone can't be written to, and the ring ends the heart rate by itself after its duration
        if (result.startedByUs && outcome != Outcome.DISCONNECTED) {
            environment.stop();
        }
        for (final Waiter waiter : done) {
            waiter.onResult(result);
        }
    }
}
