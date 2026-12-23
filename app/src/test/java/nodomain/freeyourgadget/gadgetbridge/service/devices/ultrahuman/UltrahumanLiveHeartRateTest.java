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
import static org.junit.Assert.assertTrue;

import org.junit.Before;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The flow of the live measurement with a fake ring and a fake timer. All values are synthetic.
 */
public class UltrahumanLiveHeartRateTest {
    private static final long NOW = 5_000L;

    /// Records what the measurement does to the ring and the timer
    private static final class FakeEnvironment implements UltrahumanLiveHeartRate.Environment {
        final List<String> calls = new ArrayList<>();
        /// the timer that is set, -1 if none is
        long timer = -1;

        @Override
        public void start() {
            calls.add("start");
        }

        @Override
        public void stop() {
            calls.add("stop");
        }

        @Override
        public void armTimeout(final long millis) {
            calls.add("arm");
            timer = millis;
        }

        @Override
        public void cancelTimeout() {
            calls.add("cancel");
            timer = -1;
        }
    }

    private static final class Collector implements UltrahumanLiveHeartRate.Waiter {
        final List<UltrahumanLiveHeartRate.Result> results = new ArrayList<>();

        @Override
        public void onResult(final UltrahumanLiveHeartRate.Result result) {
            results.add(result);
        }
    }

    private FakeEnvironment environment;
    private UltrahumanLiveHeartRate live;

    @Before
    public void setUp() {
        environment = new FakeEnvironment();
        live = new UltrahumanLiveHeartRate(environment);
    }

    private void assertCalls(final String... expected) {
        assertEquals(Arrays.asList(expected), environment.calls);
    }

    private static void assertFresh(final UltrahumanLiveHeartRate.Result result, final int heartRate, final boolean startedByUs) {
        assertEquals(UltrahumanLiveHeartRate.Outcome.FRESH, result.outcome);
        assertEquals(heartRate, result.heartRate);
        assertEquals(NOW, result.timeMillis);
        assertEquals(startedByUs, result.startedByUs);
    }

    @Test
    public void theHeartRateIsStartedOnlyWhenItDoesNotRun() {
        final Collector query = new Collector();
        live.request(query, false);

        assertCalls("start", "arm");
        assertEquals(UltrahumanLiveHeartRate.TIMEOUT_MILLIS, environment.timer);
        assertEquals(20_000L, UltrahumanLiveHeartRate.TIMEOUT_MILLIS);
        assertTrue(live.isMeasuring());
    }

    @Test
    public void aHeartRateThatRunsAlreadyIsNotStarted() {
        live.request(new Collector(), true);

        assertCalls("arm");
    }

    @Test
    public void theFirstValidValueAnswersAndStopsTheHeartRateThatTheQueryStarted() {
        final Collector query = new Collector();
        live.request(query, false);
        environment.calls.clear();

        live.onValue(72, NOW);

        assertCalls("cancel", "stop");
        assertEquals(1, query.results.size());
        assertFresh(query.results.get(0), 72, true);
        assertFalse(live.isMeasuring());
    }

    @Test
    public void aHeartRateThatRunsForTheUserIsNeverStopped() {
        final Collector query = new Collector();
        live.request(query, true);
        environment.calls.clear();

        live.onValue(80, NOW);

        assertCalls("cancel");
        assertEquals(1, query.results.size());
        assertFresh(query.results.get(0), 80, false);
    }

    @Test
    public void valuesThatAreNoHeartRateAreSkippedUntilAValidOneComes() {
        final Collector query = new Collector();
        live.request(query, false);
        environment.calls.clear();

        live.onValue(0, NOW);
        live.onValue(255, NOW);
        live.onValue(-1, NOW);
        live.onValue(300, NOW);
        assertCalls();
        assertTrue(query.results.isEmpty());
        assertTrue(live.isMeasuring());

        live.onValue(1, NOW);
        assertFresh(query.results.get(0), 1, true);
    }

    @Test
    public void theHighestValidValueIsAccepted() {
        final Collector query = new Collector();
        live.request(query, true);

        live.onValue(254, NOW);

        assertFresh(query.results.get(0), 254, false);
    }

    @Test
    public void onlyTheFirstValueCounts() {
        final Collector query = new Collector();
        live.request(query, false);

        live.onValue(70, NOW);
        live.onValue(90, NOW + 1_000);

        assertEquals(1, query.results.size());
        assertEquals(70, query.results.get(0).heartRate);
        // one stop, the second value found nothing that waits
        assertCalls("start", "arm", "cancel", "stop");
    }

    @Test
    public void queriesDuringOneMeasurementShareItAndGetTheSameValue() {
        final Collector first = new Collector();
        final Collector second = new Collector();
        final Collector third = new Collector();
        live.request(first, false);
        live.request(second, true);
        live.request(third, false);

        // one start, one timer
        assertCalls("start", "arm");

        live.onValue(65, NOW);

        assertCalls("start", "arm", "cancel", "stop");
        for (final Collector query : Arrays.asList(first, second, third)) {
            assertEquals(1, query.results.size());
            assertFresh(query.results.get(0), 65, true);
        }
    }

    @Test
    public void aLaterQueryOfAMeasurementThatRunsDoesNotTakeOverTheHeartRateOfTheUser() {
        // the first query joined the heart rate of the user: a later one that is told to start doesn't change that
        live.request(new Collector(), true);
        live.request(new Collector(), false);
        environment.calls.clear();

        live.onValue(66, NOW);

        assertCalls("cancel");
    }

    @Test
    public void theTimeoutAnswersAndStopsTheHeartRateThatTheQueryStarted() {
        final Collector query = new Collector();
        live.request(query, false);
        environment.calls.clear();

        live.onTimeout();

        assertCalls("cancel", "stop");
        assertEquals(UltrahumanLiveHeartRate.Outcome.TIMEOUT, query.results.get(0).outcome);
        assertTrue(query.results.get(0).startedByUs);
        assertFalse(live.isMeasuring());
    }

    @Test
    public void theTimeoutLeavesAHeartRateAloneThatTheQueryJoined() {
        final Collector query = new Collector();
        live.request(query, true);
        environment.calls.clear();

        live.onTimeout();

        assertCalls("cancel");
        assertEquals(UltrahumanLiveHeartRate.Outcome.TIMEOUT, query.results.get(0).outcome);
        assertFalse(query.results.get(0).startedByUs);
    }

    @Test
    public void aTimerThatGoesOffAfterTheValueDoesNothing() {
        final Collector query = new Collector();
        live.request(query, false);
        live.onValue(72, NOW);
        environment.calls.clear();

        live.onTimeout();

        assertCalls();
        assertEquals(1, query.results.size());
    }

    @Test
    public void aDisconnectAnswersAllQueriesCancelsTheTimerAndWritesNothing() {
        final Collector first = new Collector();
        final Collector second = new Collector();
        live.request(first, false);
        live.request(second, false);
        environment.calls.clear();

        live.onDisconnect();

        // no stop: the ring is gone, and it ends the heart rate by itself after its duration
        assertCalls("cancel");
        assertEquals(-1, environment.timer);
        assertEquals(UltrahumanLiveHeartRate.Outcome.DISCONNECTED, first.results.get(0).outcome);
        assertEquals(UltrahumanLiveHeartRate.Outcome.DISCONNECTED, second.results.get(0).outcome);
        assertFalse(live.isMeasuring());
    }

    @Test
    public void nothingHappensWhenNothingWaits() {
        live.onValue(72, NOW);
        live.onTimeout();
        live.onDisconnect();

        assertCalls();
        assertFalse(live.isMeasuring());
    }

    @Test
    public void aQueryAfterADisconnectStartsANewMeasurement() {
        live.request(new Collector(), false);
        live.onDisconnect();
        environment.calls.clear();

        final Collector query = new Collector();
        live.request(query, false);
        assertCalls("start", "arm");

        live.onValue(58, NOW);
        assertFresh(query.results.get(0), 58, true);
    }

    @Test
    public void aQueryAfterAnAnswerStartsANewMeasurement() {
        live.request(new Collector(), false);
        live.onValue(70, NOW);
        environment.calls.clear();

        live.request(new Collector(), false);

        assertCalls("start", "arm");
    }

    @Test
    public void aQueryThatAsksAgainInItsAnswerBeginsANewMeasurement() {
        final List<UltrahumanLiveHeartRate.Result> results = new ArrayList<>();
        final UltrahumanLiveHeartRate.Waiter again = new UltrahumanLiveHeartRate.Waiter() {
            @Override
            public void onResult(final UltrahumanLiveHeartRate.Result result) {
                results.add(result);
                if (results.size() == 1) {
                    live.request(this, false);
                }
            }
        };
        live.request(again, false);

        live.onValue(70, NOW);

        // the stop of the first measurement comes before the start of the second one
        assertCalls("start", "arm", "cancel", "stop", "start", "arm");
        assertTrue(live.isMeasuring());
        assertEquals(1, results.size());
    }

    @Test
    public void aHeartRateThatTheUserStartsMeanwhileIsNotStopped() {
        final Collector query = new Collector();
        live.request(query, false);
        live.onUserStartedLive();
        environment.calls.clear();

        live.onValue(77, NOW);

        assertCalls("cancel");
        assertFresh(query.results.get(0), 77, false);
    }

    @Test
    public void theUserStartingTheHeartRateWithoutAMeasurementChangesNothingForTheNextOne() {
        live.onUserStartedLive();

        final Collector query = new Collector();
        live.request(query, false);
        environment.calls.clear();
        live.onValue(77, NOW);

        assertCalls("cancel", "stop");
    }
}
