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
package nodomain.freeyourgadget.gadgetbridge.devices;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import nodomain.freeyourgadget.gadgetbridge.entities.GenericActivitySample;
import nodomain.freeyourgadget.gadgetbridge.model.ActivityKind;
import nodomain.freeyourgadget.gadgetbridge.model.ActivitySample;
import nodomain.freeyourgadget.gadgetbridge.model.SleepSession;
import nodomain.freeyourgadget.gadgetbridge.model.SleepStage;

/**
 * Tests that {@link AbstractSampleProvider#overlaySleep} puts on each sample the kind that
 * {@link AbstractSampleProvider#sleepKindAt(List, long)} gives for its timestamp, with sessions that
 * overlap and are out of order. All data is synthetic.
 */
public class AbstractSampleProviderOverlaySleepTest {
    // not on a whole minute, to cover the rounding of the first generated minute
    private static final int FROM = 1_700_000_030;
    private static final int TO = FROM + 8 * 3600;

    private static final int WALKING = ActivityKind.ACTIVITY.getCode();
    private static final int INTENSITY = 7;

    private static final ActivityKind[] KINDS = {
            ActivityKind.LIGHT_SLEEP,
            ActivityKind.DEEP_SLEEP,
            ActivityKind.REM_SLEEP,
            ActivityKind.AWAKE_SLEEP,
            ActivityKind.SLEEP_ANY,
    };

    @Test
    public void overlaysTheKindOfTheFirstMatchingStageOnExistingSamples() {
        final List<SleepSession> sessions = overlappingSessions();
        final TestProvider provider = new TestProvider();

        final List<GenericActivitySample> samples = new ArrayList<>();
        for (int ts = FROM - 600; ts <= TO + 600; ts += 17) {
            samples.add(sample(ts));
        }
        provider.overlaySleep((from, to) -> sessions, samples, FROM, TO);

        int overlaid = 0;
        for (final GenericActivitySample sample : samples) {
            final ActivityKind expected = AbstractSampleProvider.sleepKindAt(sessions, sample.getTimestamp() * 1000L);
            if (expected != null) {
                overlaid++;
                assertEquals(expected.getCode(), sample.getRawKind());
                assertEquals(ActivitySample.NOT_MEASURED, sample.getRawIntensity());
            } else {
                assertEquals(WALKING, sample.getRawKind());
                assertEquals(INTENSITY, sample.getRawIntensity());
            }
        }
        assertTrue("Test data should overlay some samples", overlaid > 100);
    }

    @Test
    public void keepsTheIntensityWhenAsked() {
        final List<SleepSession> sessions = overlappingSessions();
        final TestProvider provider = new TestProvider();

        final List<GenericActivitySample> samples = new ArrayList<>();
        for (int ts = FROM; ts <= TO; ts += 60) {
            samples.add(sample(ts));
        }
        provider.overlaySleep((from, to) -> sessions, samples, FROM, TO, true);

        for (final GenericActivitySample sample : samples) {
            final ActivityKind expected = AbstractSampleProvider.sleepKindAt(sessions, sample.getTimestamp() * 1000L);
            assertEquals(expected != null ? expected.getCode() : WALKING, sample.getRawKind());
            assertEquals(INTENSITY, sample.getRawIntensity());
        }
    }

    @Test
    public void createsASamplePerWholeMinuteWhenThereAreNoSamples() {
        final List<SleepSession> sessions = overlappingSessions();
        final TestProvider provider = new TestProvider();

        final List<GenericActivitySample> samples = new ArrayList<>();
        provider.overlaySleep((from, to) -> sessions, samples, FROM, TO);

        final List<Integer> expectedTimestamps = new ArrayList<>();
        for (int ts = (FROM + 59) / 60 * 60; ts <= TO; ts += 60) {
            expectedTimestamps.add(ts);
        }
        assertEquals(expectedTimestamps.size(), samples.size());
        for (int i = 0; i < samples.size(); i++) {
            final GenericActivitySample sample = samples.get(i);
            assertEquals((int) expectedTimestamps.get(i), sample.getTimestamp());
            final ActivityKind expected = AbstractSampleProvider.sleepKindAt(sessions, sample.getTimestamp() * 1000L);
            assertEquals(expected != null ? expected.getCode() : ActivityKind.UNKNOWN.getCode(), sample.getRawKind());
            assertEquals(ActivitySample.NOT_MEASURED, sample.getRawIntensity());
        }
    }

    @Test
    public void leavesSamplesAloneWhenThereAreNoSessions() {
        final TestProvider provider = new TestProvider();
        final List<GenericActivitySample> samples = new ArrayList<>();
        samples.add(sample(FROM + 30));

        provider.overlaySleep((from, to) -> Collections.emptyList(), samples, FROM, TO);

        assertEquals(1, samples.size());
        assertEquals(WALKING, samples.get(0).getRawKind());
        assertEquals(INTENSITY, samples.get(0).getRawIntensity());

        final List<GenericActivitySample> none = new ArrayList<>();
        provider.overlaySleep((from, to) -> Collections.emptyList(), none, FROM, TO);
        assertEquals(0, none.size());
    }

    @Test
    public void overlaysSleepOnTheSamplesOfAMapAndAddsMissingMinutes() {
        final List<SleepSession> sessions = overlappingSessions();
        final TestProvider provider = new TestProvider();

        // Samples on some of the minutes only
        final Map<Integer, GenericActivitySample> sampleByTs = new HashMap<>();
        final Random random = new Random(11);
        for (int ts = (FROM + 59) / 60 * 60; ts <= TO; ts += 60) {
            if (random.nextInt(3) == 0) {
                sampleByTs.put(ts, sample(ts));
            }
        }
        final Map<Integer, GenericActivitySample> before = new HashMap<>(sampleByTs);

        provider.overlaySleep((from, to) -> sessions, sampleByTs, FROM, TO);

        for (int ts = (FROM + 59) / 60 * 60; ts <= TO; ts += 60) {
            final ActivityKind expected = AbstractSampleProvider.sleepKindAt(sessions, ts * 1000L);
            final GenericActivitySample sample = sampleByTs.get(ts);
            if (expected != null) {
                assertNotNull(sample);
                assertEquals(ts, sample.getTimestamp());
                assertEquals(expected.getCode(), sample.getRawKind());
                assertEquals(ActivitySample.NOT_MEASURED, sample.getRawIntensity());
            } else if (before.containsKey(ts)) {
                assertEquals(WALKING, sample.getRawKind());
                assertEquals(INTENSITY, sample.getRawIntensity());
            } else {
                assertNull(sample);
            }
        }
    }

    /**
     * Two nights, listed latest first, and a short session that overlaps the first night and is
     * listed before it.
     */
    private static List<SleepSession> overlappingSessions() {
        final Random random = new Random(10);
        final List<SleepSession> sessions = new ArrayList<>();
        sessions.add(nightFrom(random, TO - 3 * 3600L, 40));
        sessions.add(nightFrom(random, FROM + 600L, 60));
        final long middle = FROM + 2 * 3600L;
        sessions.add(0, new SleepSession(List.of(
                new SleepStage(ActivityKind.AWAKE_SLEEP, middle * 1000L, (middle + 900) * 1000L),
                new SleepStage(ActivityKind.REM_SLEEP, (middle + 900) * 1000L, (middle + 1800) * 1000L)
        )));
        return sessions;
    }

    private static SleepSession nightFrom(final Random random, final long startSeconds, final int stageCount) {
        final List<SleepStage> stages = new ArrayList<>();
        long cursor = startSeconds * 1000L;
        for (int i = 0; i < stageCount; i++) {
            final long length = (30 + random.nextInt(600)) * 1000L;
            stages.add(new SleepStage(KINDS[random.nextInt(KINDS.length)], cursor, cursor + length));
            cursor += length;
        }
        return new SleepSession(stages);
    }

    private static GenericActivitySample sample(final int timestamp) {
        final GenericActivitySample sample = new GenericActivitySample();
        sample.setTimestamp(timestamp);
        sample.setRawKind(WALKING);
        sample.setRawIntensity(INTENSITY);
        return sample;
    }

    private static final class TestProvider extends AbstractInMemorySampleProvider<GenericActivitySample> {
        TestProvider() {
            super(null, null);
        }

        @Override
        public GenericActivitySample createActivitySample() {
            return new GenericActivitySample();
        }

        @Override
        protected List<GenericActivitySample> getGBActivitySamples(final int timestampFrom, final int timestampTo) {
            return new ArrayList<>();
        }
    }
}
