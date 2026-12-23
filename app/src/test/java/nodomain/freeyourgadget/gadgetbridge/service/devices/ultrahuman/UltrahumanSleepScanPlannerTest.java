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

import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.HEART_SCAN_STATE_ABORTED;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.time.Instant;
import java.time.temporal.ChronoUnit;

/**
 * All times are synthetic: minutes from the start of a series.
 */
public class UltrahumanSleepScanPlannerTest {
    private static final Instant START = Instant.ofEpochSecond(1_700_000_000L);

    private static Instant minute(final long minutes) {
        return START.plus(minutes, ChronoUnit.MINUTES);
    }

    /// 60 minutes delay, 45 minutes interval: the scans are at the minutes 60, 105, 150 and 195, the end is at 240
    private static UltrahumanSleepScanPlanner series() {
        final UltrahumanSleepScanPlanner planner = UltrahumanSleepScanPlanner.create(START, 60, 45, 4);
        assertNotNull(planner);
        return planner;
    }

    @Test
    public void theScansAreOneIntervalApartAfterTheDelay() {
        final UltrahumanSleepScanPlanner planner = series();
        assertEquals(4, planner.getCount());

        Instant planned = planner.next(START);
        assertEquals(minute(60), planned);
        assertEquals(minute(105), planner.next(planned));
        assertEquals(minute(150), planner.next(minute(105)));
        assertEquals(minute(195), planner.next(minute(150)));
        assertNull(planner.next(minute(195)));
    }

    @Test
    public void theNextScanIsStrictlyAfterTheInstant() {
        final UltrahumanSleepScanPlanner planner = series();

        assertEquals(minute(60), planner.next(minute(59)));
        assertEquals(minute(105), planner.next(minute(60)));
        assertEquals(minute(105), planner.next(minute(60).plusMillis(1)));
        assertEquals(minute(105), planner.next(minute(104)));
        assertEquals(minute(150), planner.next(minute(105)));
        assertEquals(minute(195), planner.next(minute(194).plusSeconds(59)));
        assertNull(planner.next(minute(195)));
        assertNull(planner.next(minute(195).plusMillis(1)));
    }

    @Test
    public void beforeTheStartTheFirstScanIsNext() {
        final UltrahumanSleepScanPlanner planner = series();
        assertEquals(minute(60), planner.next(minute(-1000)));
        assertEquals(minute(60), planner.next(Instant.EPOCH));
        assertEquals(minute(60), planner.next(START));
    }

    @Test
    public void afterTheLastScanNothingIsNext() {
        final UltrahumanSleepScanPlanner planner = series();
        assertNull(planner.next(minute(240)));
        assertNull(planner.next(minute(100_000)));
        assertNull(planner.next(START.plus(3650, ChronoUnit.DAYS)));
    }

    @Test
    public void everyScanHasASlotOfOneInterval() {
        final UltrahumanSleepScanPlanner planner = series();
        assertEquals(minute(105), planner.slotEnd(minute(60)));
        assertEquals(minute(150), planner.slotEnd(minute(105)));
        assertEquals(minute(195), planner.slotEnd(minute(150)));
        assertEquals(minute(240), planner.slotEnd(minute(195)));
    }

    @Test
    public void aTimeThatIsNotPlannedHasNoSlot() {
        final UltrahumanSleepScanPlanner planner = series();
        assertNull(planner.slotEnd(START));
        assertNull(planner.slotEnd(minute(59)));
        assertNull(planner.slotEnd(minute(61)));
        assertNull(planner.slotEnd(minute(60).plusMillis(1)));
        assertNull(planner.slotEnd(minute(106)));
        assertNull(planner.slotEnd(minute(240)));
        assertNull(planner.slotEnd(minute(100_000)));
    }

    @Test
    public void theSeriesIsOverAtTheEndOfTheLastSlot() {
        assertEquals(minute(240), series().end());
        assertEquals(minute(30 + 7 * 30 + 30), UltrahumanSleepScanPlanner.create(START, 30, 30, 8).end());
        assertEquals(minute(0 + 0 + 45), UltrahumanSleepScanPlanner.create(START, 0, 45, 1).end());
    }

    @Test
    public void countsTheScansThatAreStillToCome() {
        final UltrahumanSleepScanPlanner planner = series();
        assertEquals(4, planner.remaining(START));
        assertEquals(4, planner.remaining(minute(59)));
        // a scan that is due now is not to come
        assertEquals(3, planner.remaining(minute(60)));
        assertEquals(3, planner.remaining(minute(104)));
        assertEquals(2, planner.remaining(minute(105)));
        assertEquals(1, planner.remaining(minute(150)));
        assertEquals(0, planner.remaining(minute(195)));
        assertEquals(0, planner.remaining(minute(1000)));
    }

    @Test
    public void aScanFollowsTheStartWithoutDelay() {
        final UltrahumanSleepScanPlanner planner = UltrahumanSleepScanPlanner.create(START, 0, 30, 3);
        assertNotNull(planner);
        assertEquals(START, planner.next(START.minusMillis(1)));
        assertEquals(minute(30), planner.next(START));
        assertEquals(minute(60), planner.next(minute(30)));
        assertNull(planner.next(minute(60)));
        assertEquals(minute(30), planner.slotEnd(START));
    }

    @Test
    public void walkingThroughTheSeriesGivesEveryScanOnceWhateverTheCount() {
        for (int count = UltrahumanNightScanPlanner.MIN_COUNT; count <= UltrahumanNightScanPlanner.MAX_COUNT; count++) {
            final UltrahumanSleepScanPlanner planner = UltrahumanSleepScanPlanner.create(START, 90, 30, count);
            assertNotNull(planner);

            int taken = 0;
            Instant last = START;
            for (Instant next = planner.next(START); next != null; next = planner.next(next)) {
                assertEquals(last.equals(START) ? 90 : 30, ChronoUnit.MINUTES.between(last, next));
                assertEquals(next.plus(30, ChronoUnit.MINUTES), planner.slotEnd(next));
                assertEquals(count - taken, planner.remaining(next.minusMillis(1)));
                last = next;
                taken++;
            }
            assertEquals(count, taken);
            assertEquals(last.plus(30, ChronoUnit.MINUTES), planner.end());
        }
    }

    @Test
    public void theNumbersMustBeInRange() {
        assertNull(UltrahumanSleepScanPlanner.create(START, -1, 45, 4));
        assertNull(UltrahumanSleepScanPlanner.create(START, 60, 0, 4));
        assertNull(UltrahumanSleepScanPlanner.create(START, 60, -45, 4));
        assertNull(UltrahumanSleepScanPlanner.create(START, 60, 45, 0));
        assertNull(UltrahumanSleepScanPlanner.create(START, 60, 45, 9));
        assertNotNull(UltrahumanSleepScanPlanner.create(START, 0, 1, 1));
        assertNotNull(UltrahumanSleepScanPlanner.create(START, 120, 90, 8));
    }

    @Test
    public void theSlotDecidesWhetherARetryStartsInTime() {
        final UltrahumanSleepScanPlanner planner = UltrahumanSleepScanPlanner.create(START, 30, 30, 4);
        assertNotNull(planner);
        final Instant planned = planner.next(START);
        final long slotEnd = planner.slotEnd(planned).toEpochMilli();

        // a scan that was disturbed ends a minute after its time: the retry is 10 minutes later, inside the slot of 30 minutes
        final long endedEarly = planned.plus(1, ChronoUnit.MINUTES).toEpochMilli();
        assertEquals(endedEarly + UltrahumanNightScanRules.RETRY_MILLIS,
                UltrahumanNightScanRules.retryAt(1, HEART_SCAN_STATE_ABORTED, 0, endedEarly, slotEnd));

        // one that ends 20 minutes after its time is too late for a retry that starts 10 minutes after that
        final long endedLate = planned.plus(20, ChronoUnit.MINUTES).toEpochMilli();
        assertEquals(-1, UltrahumanNightScanRules.retryAt(1, HEART_SCAN_STATE_ABORTED, 0, endedLate, slotEnd));
    }
}
