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
package nodomain.freeyourgadget.gadgetbridge.model;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.function.Function;

import nodomain.freeyourgadget.gadgetbridge.devices.AbstractSampleProvider;

/**
 * Tests for {@link SleepStageLookup}.
 * <p>
 * It must return exactly what {@link AbstractSampleProvider#sleepKindAt(List, long)} returns for
 * the same input, for any shape of sessions: sorted, overlapping, nested, adjacent, with stages
 * without a duration, with sessions without stages, and in any order. All data is synthetic.
 */
public class SleepStageLookupTest {
    private static final long BASE = 1_700_000_000_000L;
    private static final long SECOND = 1000L;
    private static final long MINUTE = 60 * SECOND;

    private static final ActivityKind[] KINDS = {
            ActivityKind.LIGHT_SLEEP,
            ActivityKind.DEEP_SLEEP,
            ActivityKind.REM_SLEEP,
            ActivityKind.AWAKE_SLEEP,
            ActivityKind.SLEEP_ANY,
    };

    // ---- Fixed cases ----

    @Test
    public void noSessionsHaveNoKind() {
        final List<SleepSession> sessions = Collections.emptyList();
        final SleepStageLookup lookup = SleepStageLookup.of(sessions);
        assertNull(lookup.kindAt(BASE));
        assertNull(lookup.kindAt(Long.MIN_VALUE));
        assertNull(lookup.kindAt(Long.MAX_VALUE));
        assertSameAsScan(sessions, lookup, BASE);
    }

    @Test
    public void sessionsWithoutStagesAreIgnored() {
        final List<SleepSession> onlyEmpty = List.of(sessionWithoutStages());
        assertNull(SleepStageLookup.of(onlyEmpty).kindAt(BASE));

        final List<SleepSession> mixed = List.of(
                sessionWithoutStages(),
                session(stage(ActivityKind.DEEP_SLEEP, 10, 20)),
                sessionWithoutStages()
        );
        final SleepStageLookup lookup = SleepStageLookup.of(mixed);
        assertEquals(ActivityKind.DEEP_SLEEP, lookup.kindAt(at(10)));
        assertNull(lookup.kindAt(at(20)));
        assertAllBoundariesSameAsScan(mixed, lookup);
    }

    @Test
    public void startIsInclusiveAndEndIsExclusive() {
        final List<SleepSession> sessions = List.of(session(stage(ActivityKind.REM_SLEEP, 10, 20)));
        final SleepStageLookup lookup = SleepStageLookup.of(sessions);
        assertNull(lookup.kindAt(at(10) - 1));
        assertEquals(ActivityKind.REM_SLEEP, lookup.kindAt(at(10)));
        assertEquals(ActivityKind.REM_SLEEP, lookup.kindAt(at(20) - 1));
        assertNull(lookup.kindAt(at(20)));
        assertAllBoundariesSameAsScan(sessions, lookup);
    }

    @Test
    public void adjacentStagesSwitchExactlyAtTheSharedBoundary() {
        final List<SleepSession> sessions = List.of(session(
                stage(ActivityKind.LIGHT_SLEEP, 0, 10),
                stage(ActivityKind.DEEP_SLEEP, 10, 20),
                stage(ActivityKind.AWAKE_SLEEP, 20, 30)
        ));
        final SleepStageLookup lookup = SleepStageLookup.of(sessions);
        assertEquals(ActivityKind.LIGHT_SLEEP, lookup.kindAt(at(10) - 1));
        assertEquals(ActivityKind.DEEP_SLEEP, lookup.kindAt(at(10)));
        assertEquals(ActivityKind.DEEP_SLEEP, lookup.kindAt(at(20) - 1));
        assertEquals(ActivityKind.AWAKE_SLEEP, lookup.kindAt(at(20)));
        assertNull(lookup.kindAt(at(30)));
        assertAllBoundariesSameAsScan(sessions, lookup);
    }

    @Test
    public void firstStageOfASessionWinsOverALaterOverlappingOne() {
        final List<SleepSession> sessions = List.of(session(
                stage(ActivityKind.LIGHT_SLEEP, 0, 100),
                stage(ActivityKind.DEEP_SLEEP, 50, 150)
        ));
        final SleepStageLookup lookup = SleepStageLookup.of(sessions);
        assertEquals(ActivityKind.LIGHT_SLEEP, lookup.kindAt(at(75)));
        assertEquals(ActivityKind.DEEP_SLEEP, lookup.kindAt(at(100)));
        assertEquals(ActivityKind.DEEP_SLEEP, lookup.kindAt(at(120)));
        assertAllBoundariesSameAsScan(sessions, lookup);

        // Same stages, other order: the one that is listed first still wins, not the one that
        // starts first
        final List<SleepSession> reversed = List.of(session(
                stage(ActivityKind.DEEP_SLEEP, 50, 150),
                stage(ActivityKind.LIGHT_SLEEP, 0, 100)
        ));
        final SleepStageLookup reversedLookup = SleepStageLookup.of(reversed);
        assertEquals(ActivityKind.LIGHT_SLEEP, reversedLookup.kindAt(at(25)));
        assertEquals(ActivityKind.DEEP_SLEEP, reversedLookup.kindAt(at(75)));
        assertEquals(ActivityKind.DEEP_SLEEP, reversedLookup.kindAt(at(120)));
        assertAllBoundariesSameAsScan(reversed, reversedLookup);
    }

    @Test
    public void firstSessionInTheListWinsEvenWhenItIsLater() {
        final List<SleepSession> sessions = List.of(
                session(stage(ActivityKind.REM_SLEEP, 100, 200)),
                session(stage(ActivityKind.LIGHT_SLEEP, 0, 150))
        );
        final SleepStageLookup lookup = SleepStageLookup.of(sessions);
        assertEquals(ActivityKind.LIGHT_SLEEP, lookup.kindAt(at(50)));
        assertEquals(ActivityKind.REM_SLEEP, lookup.kindAt(at(120)));
        assertEquals(ActivityKind.REM_SLEEP, lookup.kindAt(at(180)));
        assertAllBoundariesSameAsScan(sessions, lookup);
    }

    @Test
    public void nestedStagesFollowListOrderNotSize() {
        final SleepStage outer = stage(ActivityKind.LIGHT_SLEEP, 0, 1000);
        final SleepStage inner = stage(ActivityKind.DEEP_SLEEP, 100, 200);

        final List<SleepSession> innerFirst = List.of(session(inner), session(outer));
        final SleepStageLookup innerFirstLookup = SleepStageLookup.of(innerFirst);
        assertEquals(ActivityKind.DEEP_SLEEP, innerFirstLookup.kindAt(at(150)));
        assertEquals(ActivityKind.LIGHT_SLEEP, innerFirstLookup.kindAt(at(300)));
        assertAllBoundariesSameAsScan(innerFirst, innerFirstLookup);

        final List<SleepSession> outerFirst = List.of(session(outer), session(inner));
        final SleepStageLookup outerFirstLookup = SleepStageLookup.of(outerFirst);
        assertEquals(ActivityKind.LIGHT_SLEEP, outerFirstLookup.kindAt(at(150)));
        assertEquals(ActivityKind.LIGHT_SLEEP, outerFirstLookup.kindAt(at(300)));
        assertAllBoundariesSameAsScan(outerFirst, outerFirstLookup);
    }

    @Test
    public void identicalStagesAreResolvedByListOrder() {
        final List<SleepSession> sessions = List.of(
                session(stage(ActivityKind.AWAKE_SLEEP, 10, 20)),
                session(stage(ActivityKind.DEEP_SLEEP, 10, 20))
        );
        final SleepStageLookup lookup = SleepStageLookup.of(sessions);
        assertEquals(ActivityKind.AWAKE_SLEEP, lookup.kindAt(at(10)));
        assertEquals(ActivityKind.AWAKE_SLEEP, lookup.kindAt(at(19)));
        assertNull(lookup.kindAt(at(20)));
        assertAllBoundariesSameAsScan(sessions, lookup);
    }

    @Test
    public void stagesWithoutADurationNeverMatchAndNeverHideAnotherStage() {
        final List<SleepSession> sessions = List.of(session(
                stage(ActivityKind.REM_SLEEP, 100, 100), // zero length, listed first
                stage(ActivityKind.AWAKE_SLEEP, 150, 120), // ends before it starts
                stage(ActivityKind.DEEP_SLEEP, 100, 200)
        ));
        final SleepStageLookup lookup = SleepStageLookup.of(sessions);
        assertEquals(ActivityKind.DEEP_SLEEP, lookup.kindAt(at(100)));
        assertEquals(ActivityKind.DEEP_SLEEP, lookup.kindAt(at(130)));
        assertEquals(ActivityKind.DEEP_SLEEP, lookup.kindAt(at(150)));
        assertNull(lookup.kindAt(at(200)));
        assertAllBoundariesSameAsScan(sessions, lookup);

        final List<SleepSession> onlyZeroLength = List.of(session(stage(ActivityKind.REM_SLEEP, 100, 100)));
        final SleepStageLookup zeroLookup = SleepStageLookup.of(onlyZeroLength);
        assertNull(zeroLookup.kindAt(at(100)));
        assertNull(zeroLookup.kindAt(at(100) - 1));
        assertAllBoundariesSameAsScan(onlyZeroLength, zeroLookup);
    }

    @Test
    public void timestampsOutsideTheDataHaveNoKind() {
        final List<SleepSession> sessions = List.of(session(stage(ActivityKind.LIGHT_SLEEP, 0, 10)));
        final SleepStageLookup lookup = SleepStageLookup.of(sessions);
        assertNull(lookup.kindAt(Long.MIN_VALUE));
        assertNull(lookup.kindAt(0));
        assertNull(lookup.kindAt(Long.MAX_VALUE));
    }

    // ---- Same result as scanning every stage, on random data ----

    @Test
    public void sortedNonOverlappingSessionsMatchTheScan() {
        assertMatchesScanOnRandomData(1, SleepStageLookupTest::sortedSessions);
    }

    @Test
    public void overlappingStagesMatchTheScan() {
        assertMatchesScanOnRandomData(2, SleepStageLookupTest::overlappingSessions);
    }

    @Test
    public void nestedStagesMatchTheScan() {
        assertMatchesScanOnRandomData(3, SleepStageLookupTest::nestedSessions);
    }

    @Test
    public void adjacentStagesMatchTheScan() {
        assertMatchesScanOnRandomData(4, SleepStageLookupTest::adjacentSessions);
    }

    @Test
    public void stagesWithoutADurationMatchTheScan() {
        assertMatchesScanOnRandomData(5, SleepStageLookupTest::degenerateSessions);
    }

    @Test
    public void sessionsWithoutStagesMatchTheScan() {
        assertMatchesScanOnRandomData(6, random -> {
            final List<SleepSession> sessions = new ArrayList<>(sortedSessions(random));
            final int empties = 1 + random.nextInt(3);
            for (int i = 0; i < empties; i++) {
                sessions.add(random.nextInt(sessions.size() + 1), sessionWithoutStages());
            }
            return sessions;
        });
    }

    @Test
    public void sessionsOutOfOrderMatchTheScan() {
        assertMatchesScanOnRandomData(7, random -> {
            final List<SleepSession> sessions = new ArrayList<>(sortedSessions(random));
            Collections.shuffle(sessions, random);
            return sessions;
        });
    }

    @Test
    public void mixedShapesMatchTheScan() {
        assertMatchesScanOnRandomData(8, random -> {
            final List<SleepSession> sessions = new ArrayList<>();
            final int parts = 1 + random.nextInt(5);
            for (int i = 0; i < parts; i++) {
                switch (random.nextInt(6)) {
                    case 0:
                        sessions.addAll(sortedSessions(random));
                        break;
                    case 1:
                        sessions.addAll(overlappingSessions(random));
                        break;
                    case 2:
                        sessions.addAll(nestedSessions(random));
                        break;
                    case 3:
                        sessions.addAll(adjacentSessions(random));
                        break;
                    case 4:
                        sessions.addAll(degenerateSessions(random));
                        break;
                    default:
                        sessions.add(sessionWithoutStages());
                        break;
                }
            }
            Collections.shuffle(sessions, random);
            return sessions;
        });
    }

    // ---- Speed ----

    private static final int PERF_NIGHTS = 400;
    private static final int PERF_STAGES_PER_NIGHT = 50;
    private static final int PERF_QUERIES = 1_000_000;

    @Test
    public void manyQueriesOnManyStagesAreFast() {
        // 400 nights of 50 stages: 20000 stages, back to back within a night
        final List<SleepSession> sessions = new ArrayList<>();
        final Random random = new Random(100);
        long cursor = BASE;
        for (int night = 0; night < PERF_NIGHTS; night++) {
            final List<SleepStage> stages = new ArrayList<>();
            for (int i = 0; i < PERF_STAGES_PER_NIGHT; i++) {
                final long length = (1 + random.nextInt(20)) * MINUTE;
                stages.add(new SleepStage(randomKind(random), cursor, cursor + length));
                cursor += length;
            }
            sessions.add(new SleepSession(stages));
            cursor += 10 * 3600 * SECOND; // awake for the rest of the day
        }

        assertFastAndSameAsScan(sessions, BASE, cursor);
    }

    @Test
    public void manyQueriesOnManyOverlappingStagesAreFast() {
        // One stage that covers everything, then many short ones: the worst case for a search that
        // walks back over earlier stages
        final int count = PERF_NIGHTS * PERF_STAGES_PER_NIGHT;
        final List<SleepSession> sessions = new ArrayList<>();
        sessions.add(session(stage(ActivityKind.LIGHT_SLEEP, 0, count)));
        final Random random = new Random(101);
        final List<SleepStage> stages = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            final long start = BASE + (long) i * MINUTE;
            stages.add(new SleepStage(randomKind(random), start, start + (1 + random.nextInt(30)) * MINUTE));
        }
        sessions.add(new SleepSession(stages));

        assertFastAndSameAsScan(sessions, BASE, BASE + count * MINUTE);
    }

    private static void assertFastAndSameAsScan(final List<SleepSession> sessions, final long from, final long to) {
        final long step = Math.max(1, (to - from) / PERF_QUERIES);

        final long startNanos = System.nanoTime();
        final SleepStageLookup lookup = SleepStageLookup.of(sessions);
        int matches = 0;
        for (int i = 0; i < PERF_QUERIES; i++) {
            if (lookup.kindAt(from + i * step - 5 * MINUTE) != null) {
                matches++;
            }
        }
        final long millis = (System.nanoTime() - startNanos) / 1_000_000L;

        // Generous: building and querying take well below a second, while scanning all 20000 stages
        // for each of the queries takes tens of seconds
        assertTrue("Building and " + PERF_QUERIES + " queries took " + millis + " ms", millis < 5000);
        assertTrue("Test data should match some of the queries", matches > 0);

        // The result is still the same as the scan, on a sample of the queries
        for (int i = 0; i < PERF_QUERIES; i += 9973) {
            assertSameAsScan(sessions, lookup, from + i * step - 5 * MINUTE);
        }
    }

    // ---- Generators of random sessions. Time is in whole seconds from BASE, so that many stages
    // start or end at the same instant ----

    private static List<SleepSession> sortedSessions(final Random random) {
        final List<SleepSession> sessions = new ArrayList<>();
        long cursor = random.nextInt(50);
        final int count = random.nextInt(6);
        for (int i = 0; i < count; i++) {
            final List<SleepStage> stages = new ArrayList<>();
            final int stageCount = 1 + random.nextInt(8);
            for (int j = 0; j < stageCount; j++) {
                final long length = 1 + random.nextInt(30);
                stages.add(stageAtSeconds(randomKind(random), cursor, cursor + length));
                cursor += length;
            }
            sessions.add(new SleepSession(stages));
            cursor += 1 + random.nextInt(60); // gap to the next session
        }
        return sessions;
    }

    private static List<SleepSession> overlappingSessions(final Random random) {
        final List<SleepSession> sessions = new ArrayList<>();
        final int count = 1 + random.nextInt(5);
        for (int i = 0; i < count; i++) {
            final List<SleepStage> stages = new ArrayList<>();
            final int stageCount = 1 + random.nextInt(8);
            for (int j = 0; j < stageCount; j++) {
                final long start = random.nextInt(100);
                stages.add(stageAtSeconds(randomKind(random), start, start + 1 + random.nextInt(60)));
            }
            sessions.add(new SleepSession(stages));
        }
        return sessions;
    }

    private static List<SleepSession> nestedSessions(final Random random) {
        final List<SleepStage> stages = new ArrayList<>();
        long start = random.nextInt(10);
        long end = start + 20 + random.nextInt(200);
        final int depth = 1 + random.nextInt(10);
        for (int i = 0; i < depth && end - start > 2; i++) {
            stages.add(stageAtSeconds(randomKind(random), start, end));
            start += random.nextInt(((int) (end - start)) / 2 + 1);
            end -= random.nextInt(((int) (end - start)) / 2 + 1);
        }
        if (stages.isEmpty()) {
            stages.add(stageAtSeconds(randomKind(random), start, end));
        }
        // Listed from the outermost to the innermost, from the innermost to the outermost, or mixed
        switch (random.nextInt(3)) {
            case 0:
                Collections.reverse(stages);
                break;
            case 1:
                Collections.shuffle(stages, random);
                break;
            default:
                break;
        }
        final List<SleepSession> sessions = new ArrayList<>();
        if (random.nextBoolean()) {
            sessions.add(new SleepSession(stages));
        } else {
            for (final SleepStage stage : stages) {
                sessions.add(new SleepSession(List.of(stage)));
            }
        }
        return sessions;
    }

    private static List<SleepSession> adjacentSessions(final Random random) {
        final List<SleepSession> sessions = new ArrayList<>();
        long cursor = random.nextInt(10);
        final int count = 1 + random.nextInt(4);
        for (int i = 0; i < count; i++) {
            final List<SleepStage> stages = new ArrayList<>();
            final int stageCount = 1 + random.nextInt(10);
            for (int j = 0; j < stageCount; j++) {
                final long length = 1 + random.nextInt(5);
                stages.add(stageAtSeconds(randomKind(random), cursor, cursor + length));
                cursor += length; // the next stage starts exactly where this one ends
            }
            sessions.add(new SleepSession(stages)); // and so does the next session
        }
        return sessions;
    }

    private static List<SleepSession> degenerateSessions(final Random random) {
        final List<SleepSession> sessions = new ArrayList<>();
        final int count = 1 + random.nextInt(4);
        for (int i = 0; i < count; i++) {
            final List<SleepStage> stages = new ArrayList<>();
            final int stageCount = 1 + random.nextInt(8);
            for (int j = 0; j < stageCount; j++) {
                final long start = random.nextInt(40);
                final long end;
                switch (random.nextInt(4)) {
                    case 0:
                        end = start; // zero length
                        break;
                    case 1:
                        end = start - 1 - random.nextInt(10); // ends before it starts
                        break;
                    default:
                        end = start + 1 + random.nextInt(30);
                        break;
                }
                stages.add(stageAtSeconds(randomKind(random), start, end));
            }
            sessions.add(new SleepSession(stages));
        }
        return sessions;
    }

    // ---- Helpers ----

    private static void assertMatchesScanOnRandomData(final long seed,
                                                      final Function<Random, List<SleepSession>> generator) {
        final Random random = new Random(seed);
        for (int trial = 0; trial < 400; trial++) {
            final List<SleepSession> sessions = generator.apply(random);
            final SleepStageLookup lookup = SleepStageLookup.of(sessions);

            assertAllBoundariesSameAsScan(sessions, lookup);

            // Random timestamps in and around the range of the data, at the full resolution of
            // milliseconds and on whole seconds
            for (int i = 0; i < 100; i++) {
                final long seconds = random.nextInt(400) - 100;
                assertSameAsScan(sessions, lookup, BASE + seconds * SECOND);
                assertSameAsScan(sessions, lookup, BASE + seconds * SECOND + random.nextInt(1000));
            }
        }
    }

    private static void assertAllBoundariesSameAsScan(final List<SleepSession> sessions, final SleepStageLookup lookup) {
        for (final SleepSession session : sessions) {
            for (final SleepStage stage : session.getStages()) {
                assertSameAsScan(sessions, lookup, stage.getStartTime() - 1);
                assertSameAsScan(sessions, lookup, stage.getStartTime());
                assertSameAsScan(sessions, lookup, stage.getStartTime() + 1);
                assertSameAsScan(sessions, lookup, stage.getEndTime() - 1);
                assertSameAsScan(sessions, lookup, stage.getEndTime());
                assertSameAsScan(sessions, lookup, stage.getEndTime() + 1);
            }
        }
        assertSameAsScan(sessions, lookup, Long.MIN_VALUE);
        assertSameAsScan(sessions, lookup, Long.MAX_VALUE);
    }

    private static void assertSameAsScan(final List<SleepSession> sessions, final SleepStageLookup lookup, final long timestampMillis) {
        final ActivityKind expected = AbstractSampleProvider.sleepKindAt(sessions, timestampMillis);
        final ActivityKind actual = lookup.kindAt(timestampMillis);
        if (expected != actual) {
            fail("kind at " + timestampMillis + ": expected " + expected + " but was " + actual + " for " + describe(sessions));
        }
    }

    private static String describe(final List<SleepSession> sessions) {
        final StringBuilder sb = new StringBuilder();
        for (final SleepSession session : sessions) {
            sb.append(session.getStages()).append(' ');
        }
        return sb.toString();
    }

    private static ActivityKind randomKind(final Random random) {
        return KINDS[random.nextInt(KINDS.length)];
    }

    private static long at(final long minutes) {
        return BASE + minutes * MINUTE;
    }

    /**
     * A stage from minute to minute after the base time.
     */
    private static SleepStage stage(final ActivityKind kind, final long fromMinute, final long toMinute) {
        return new SleepStage(kind, at(fromMinute), at(toMinute));
    }

    private static SleepStage stageAtSeconds(final ActivityKind kind, final long fromSecond, final long toSecond) {
        return new SleepStage(kind, BASE + fromSecond * SECOND, BASE + toSecond * SECOND);
    }

    private static SleepSession session(final SleepStage... stages) {
        return new SleepSession(List.of(stages));
    }

    /**
     * A session whose list of stages is empty. The constructor of {@link SleepSession} refuses
     * that, but a subclass can still report it, and the scan has to cope with it.
     */
    private static SleepSession sessionWithoutStages() {
        return new SleepSession(List.of(stage(ActivityKind.LIGHT_SLEEP, 0, 1))) {
            @Override
            public List<SleepStage> getStages() {
                return Collections.emptyList();
            }
        };
    }
}
