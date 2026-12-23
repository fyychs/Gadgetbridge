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

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Arrays;
import java.util.List;
import java.util.PriorityQueue;

/**
 * Answers "which sleep stage kind is at this timestamp" in O(log n) per query, for a list of sleep
 * sessions that is built once.
 * <p>
 * It returns exactly what scanning all sessions and all their stages for every query returns: a
 * stage contains a timestamp if {@code start <= timestamp < end}, and if several stages contain it
 * (overlapping sessions or stages), the first one wins, in the order of the sessions in the list and
 * of the stages in each session. Stages without a duration never match.
 * <p>
 * Instead of searching the stages per query, the constructor sweeps over all stage boundaries once
 * and stores, for every stretch of time between two boundaries, the kind of the first stage that
 * contains it. A query is then one binary search over the boundaries. This holds for any overlap
 * pattern, and building costs O(n log n) for n stages.
 * <p>
 * The lookup is a snapshot: it does not see later changes to the sessions it was built from.
 * <p>
 * Why it exists: overlaying sleep on samples called {@code AbstractSampleProvider.sleepKindAt} for every sample, and that
 * scans every stage of every session. With years of data one overlay took seconds: the HRV widget of the dashboard spent
 * over 18 s in it while it held the database read lock. The database lock is fair, so a device support that waited for the
 * write lock made every later reader wait too, the main thread among them, which ended in an ANR while a device was being
 * paired. With the lookup built once the same overlay takes well under a second.
 */
public final class SleepStageLookup {
    /**
     * Distinct stage boundaries (starts and ends), ascending, in epoch milliseconds.
     */
    private final long[] boundaries;

    /**
     * For each boundary {@code i}, the kind that applies from {@code boundaries[i]} (inclusive) up
     * to {@code boundaries[i + 1]} (exclusive), or null if no stage contains that stretch. The last
     * entry is always null, as every stage has ended by then.
     */
    private final ActivityKind[] kinds;

    private SleepStageLookup(@NonNull final long[] boundaries, @NonNull final ActivityKind[] kinds) {
        this.boundaries = boundaries;
        this.kinds = kinds;
    }

    /**
     * Builds the lookup for the stages of all given sessions.
     */
    @NonNull
    public static SleepStageLookup of(@NonNull final List<SleepSession> sessions) {
        // Flatten the stages in iteration order (sessions in list order, stages in session order),
        // so that the index of a stage is its priority: a lower index wins over a higher one.
        int stageCount = 0;
        for (final SleepSession session : sessions) {
            stageCount += session.getStages().size();
        }

        final long[] starts = new long[stageCount];
        final long[] ends = new long[stageCount];
        final ActivityKind[] stageKinds = new ActivityKind[stageCount];
        int count = 0;
        for (final SleepSession session : sessions) {
            for (final SleepStage stage : session.getStages()) {
                if (stage.getEndTime() <= stage.getStartTime()) {
                    continue; // contains no timestamp
                }
                starts[count] = stage.getStartTime();
                ends[count] = stage.getEndTime();
                stageKinds[count] = stage.getKind();
                count++;
            }
        }

        if (count == 0) {
            return new SleepStageLookup(new long[0], new ActivityKind[0]);
        }

        // Distinct boundaries, ascending
        final long[] all = new long[2 * count];
        System.arraycopy(starts, 0, all, 0, count);
        System.arraycopy(ends, 0, all, count, count);
        Arrays.sort(all);
        int distinct = 0;
        for (int i = 0; i < all.length; i++) {
            if (i == 0 || all[i] != all[i - 1]) {
                all[distinct++] = all[i];
            }
        }
        final long[] boundaries = Arrays.copyOf(all, distinct);

        // Stage indices ordered by start, to feed the sweep
        final int[] byStart = sortedByStart(starts, count);

        // Sweep: at each boundary, the active stages are the ones with start <= boundary < end. The
        // queue holds the stages started so far, lowest index first. Stages that already ended are
        // dropped only when they reach the top, which is enough: the top is then the lowest index
        // among the stages that are still active.
        final ActivityKind[] kinds = new ActivityKind[distinct];
        final PriorityQueue<Integer> started = new PriorityQueue<>();
        int next = 0;
        for (int b = 0; b < distinct; b++) {
            final long boundary = boundaries[b];
            while (next < count && starts[byStart[next]] <= boundary) {
                started.add(byStart[next]);
                next++;
            }
            while (!started.isEmpty() && ends[started.peek()] <= boundary) {
                started.poll();
            }
            final Integer first = started.peek();
            kinds[b] = first != null ? stageKinds[first] : null;
        }

        return new SleepStageLookup(boundaries, kinds);
    }

    /**
     * The kind of the first stage that contains the timestamp, or null if there is none.
     *
     * @param timestampMillis epoch milliseconds
     */
    @Nullable
    public ActivityKind kindAt(final long timestampMillis) {
        int index = Arrays.binarySearch(boundaries, timestampMillis);
        if (index < 0) {
            // not a boundary: the stretch that starts at the closest boundary before it
            index = -index - 2;
            if (index < 0) {
                return null; // before everything
            }
        }
        return kinds[index];
    }

    /**
     * The indices 0 until count, ordered by the start of the stage at that index.
     */
    private static int[] sortedByStart(final long[] starts, final int count) {
        final Integer[] boxed = new Integer[count];
        for (int i = 0; i < count; i++) {
            boxed[i] = i;
        }
        Arrays.sort(boxed, (a, b) -> Long.compare(starts[a], starts[b]));
        final int[] sorted = new int[count];
        for (int i = 0; i < count; i++) {
            sorted[i] = boxed[i];
        }
        return sorted;
    }
}
