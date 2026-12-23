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
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.HEART_SCAN_STATE_IDLE;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.HEART_SCAN_STATE_RECORDING;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.HEART_SCAN_STATE_REJECTED;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.HEART_SCAN_STATE_SAVED;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.HEART_SCAN_STATE_SAVE_FAILED;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.HEART_SCAN_STATE_STARTING;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.HEART_SCAN_TRIGGER_NIGHT;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.HEART_SCAN_TRIGGER_SLEEP;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneOffset;

/**
 * All times are synthetic: milliseconds from the start of a slot that is 80 minutes long.
 */
public class UltrahumanNightScanRulesTest {
    private static final long MINUTE = 60_000L;
    private static final long SLOT_END = 80 * MINUTE;

    private static UltrahumanNightScanRules.Action alarm(final long minute, final boolean postponed, final boolean busy) {
        return UltrahumanNightScanRules.onAlarm(minute * MINUTE, SLOT_END, postponed, busy);
    }

    @Test
    public void aScanStartsWhenTheRingIsFree() {
        assertEquals(UltrahumanNightScanRules.Action.START, alarm(40, false, false));
        // a try that waited before starts as well
        assertEquals(UltrahumanNightScanRules.Action.START, alarm(45, true, false));
    }

    @Test
    public void aBusyRingPostponesTheScanOnce() {
        assertEquals(UltrahumanNightScanRules.Action.POSTPONE, alarm(40, false, true));
        assertEquals(UltrahumanNightScanRules.Action.SKIP, alarm(45, true, true));
    }

    @Test
    public void aScanIsOnlyPostponedIfTheNewTimeIsInsideTheSlot() {
        assertEquals(UltrahumanNightScanRules.Action.POSTPONE, alarm(74, false, true));
        // 75 + 5 minutes is the end of the slot, which is not inside it
        assertEquals(UltrahumanNightScanRules.Action.SKIP, alarm(75, false, true));
        assertEquals(UltrahumanNightScanRules.Action.SKIP, alarm(79, false, true));
    }

    @Test
    public void aScanThatIsLateIsSkippedEvenIfTheRingIsFree() {
        assertEquals(UltrahumanNightScanRules.Action.START, alarm(79, false, false));
        assertEquals(UltrahumanNightScanRules.Action.SKIP, alarm(80, false, false));
        assertEquals(UltrahumanNightScanRules.Action.SKIP, alarm(120, false, false));
        assertEquals(UltrahumanNightScanRules.Action.SKIP, alarm(120, false, true));
    }

    @Test
    public void aRejectedScanIsRepeatedForAnyCode() {
        // the state tells that the ring rejected the scan, whatever its code was
        assertEquals(50 * MINUTE + 10 * MINUTE, retry(1, HEART_SCAN_STATE_REJECTED, 0, 50));
        assertEquals(10 * MINUTE + 10 * MINUTE, retry(1, HEART_SCAN_STATE_REJECTED, 0, 10));
    }

    @Test
    public void anAbortedScanIsRepeated() {
        assertEquals(30 * MINUTE + 10 * MINUTE, retry(1, HEART_SCAN_STATE_ABORTED, 0, 30));
    }

    @Test
    public void aScanWithMuchMovementIsRepeated() {
        assertEquals(20 * MINUTE + 10 * MINUTE, retry(1, HEART_SCAN_STATE_SAVED, UltrahumanNightScanRules.RETRY_MOTION_SECONDS + 1, 20));
        assertEquals(20 * MINUTE + 10 * MINUTE, retry(1, HEART_SCAN_STATE_SAVED, 60, 20));
    }

    @Test
    public void aQuietScanIsNotRepeated() {
        assertEquals(-1, retry(1, HEART_SCAN_STATE_SAVED, 0, 20));
        assertEquals(-1, retry(1, HEART_SCAN_STATE_SAVED, UltrahumanNightScanRules.RETRY_MOTION_SECONDS, 20));
        assertEquals(5, UltrahumanNightScanRules.RETRY_MOTION_SECONDS);
    }

    @Test
    public void aScanThatCouldNotBeWrittenIsNotRepeated() {
        assertEquals(-1, retry(1, HEART_SCAN_STATE_SAVE_FAILED, 0, 20));
    }

    @Test
    public void onlyAnEndedScanIsRepeated() {
        assertEquals(-1, retry(1, HEART_SCAN_STATE_IDLE, 0, 20));
        assertEquals(-1, retry(1, HEART_SCAN_STATE_STARTING, 0, 20));
        assertEquals(-1, retry(1, HEART_SCAN_STATE_RECORDING, 60, 20));
    }

    @Test
    public void theRetryIsNotRepeatedAgain() {
        assertEquals(-1, retry(2, HEART_SCAN_STATE_REJECTED, 0, 20));
        assertEquals(-1, retry(2, HEART_SCAN_STATE_ABORTED, 0, 20));
        assertEquals(-1, retry(2, HEART_SCAN_STATE_SAVED, 60, 20));
    }

    @Test
    public void theRetryMustStartInsideTheSlot() {
        // the retry is 10 minutes after the end of the scan
        assertEquals(79 * MINUTE, retry(1, HEART_SCAN_STATE_REJECTED, 0, 69));
        assertEquals(-1, retry(1, HEART_SCAN_STATE_REJECTED, 0, 70));
        assertEquals(-1, retry(1, HEART_SCAN_STATE_REJECTED, 0, 79));
        assertEquals(-1, retry(1, HEART_SCAN_STATE_REJECTED, 0, 100));
    }

    @Test
    public void theTimesAreFiveAndTenMinutes() {
        assertEquals(5 * MINUTE, UltrahumanNightScanRules.POSTPONE_MILLIS);
        assertEquals(10 * MINUTE, UltrahumanNightScanRules.RETRY_MILLIS);
        assertEquals(2, UltrahumanNightScanRules.MAX_ATTEMPTS);
    }

    private static long retry(final int attempt, final int state, final int motionSeconds, final long endMinute) {
        return UltrahumanNightScanRules.retryAt(attempt, state, motionSeconds, endMinute * MINUTE, SLOT_END);
    }

    private static Instant utc(final String localDateTime) {
        return LocalDateTime.parse(localDateTime).toInstant(ZoneOffset.UTC);
    }

    /// 6 scans between 23:00 and 07:00: at 23:40, 01:00, 02:20, 03:40, 05:00 and 06:20
    private static UltrahumanNightScanPlanner window() {
        final UltrahumanNightScanPlanner planner = UltrahumanNightScanPlanner.create(LocalTime.of(23, 0), LocalTime.of(7, 0), 6, ZoneOffset.UTC);
        assertNotNull(planner);
        return planner;
    }

    private static UltrahumanSleepScanPlanner series(final String start, final int delayMinutes, final int intervalMinutes, final int count) {
        final UltrahumanSleepScanPlanner planner = UltrahumanSleepScanPlanner.create(utc(start), delayMinutes, intervalMinutes, count);
        assertNotNull(planner);
        return planner;
    }

    @Test
    public void withoutASeriesTheWindowIsPlanned() {
        final UltrahumanNightScanRules.Planned planned = UltrahumanNightScanRules.planNext(null, window(), utc("2023-11-14T22:00:00"));
        assertNotNull(planned);
        assertEquals(HEART_SCAN_TRIGGER_NIGHT, planned.trigger);
        assertEquals(utc("2023-11-14T23:40:00"), planned.at);
        assertEquals(utc("2023-11-15T00:20:00"), planned.slotEnd);
    }

    @Test
    public void nothingIsPlannedWithoutASeriesAndWindow() {
        assertNull(UltrahumanNightScanRules.planNext(null, null, utc("2023-11-14T22:00:00")));
    }

    @Test
    public void aSeriesWorksWithoutTheWindow() {
        final UltrahumanSleepScanPlanner series = series("2023-11-14T22:00:00", 60, 45, 6);

        final UltrahumanNightScanRules.Planned first = UltrahumanNightScanRules.planNext(series, null, utc("2023-11-14T22:00:00"));
        assertNotNull(first);
        assertEquals(HEART_SCAN_TRIGGER_SLEEP, first.trigger);
        assertEquals(utc("2023-11-14T23:00:00"), first.at);
        assertEquals(utc("2023-11-14T23:45:00"), first.slotEnd);

        // a scan that is due now is not the next one
        final UltrahumanNightScanRules.Planned second = UltrahumanNightScanRules.planNext(series, null, utc("2023-11-14T23:00:00"));
        assertNotNull(second);
        assertEquals(utc("2023-11-14T23:45:00"), second.at);
        assertEquals(utc("2023-11-15T00:30:00"), second.slotEnd);
    }

    @Test
    public void theSeriesReplacesTheWindowWhileItRuns() {
        // the first scan of the series is at 00:00 and the window has one at 23:40 before it
        final UltrahumanSleepScanPlanner series = series("2023-11-14T22:00:00", 120, 90, 3);

        final UltrahumanNightScanRules.Planned planned = UltrahumanNightScanRules.planNext(series, window(), utc("2023-11-14T22:10:00"));
        assertNotNull(planned);
        assertEquals(HEART_SCAN_TRIGGER_SLEEP, planned.trigger);
        assertEquals(utc("2023-11-15T00:00:00"), planned.at);

        // and so on up to its last scan, at 03:00, although the window has others in between
        final UltrahumanNightScanRules.Planned last = UltrahumanNightScanRules.planNext(series, window(), utc("2023-11-15T01:30:00"));
        assertNotNull(last);
        assertEquals(HEART_SCAN_TRIGGER_SLEEP, last.trigger);
        assertEquals(utc("2023-11-15T03:00:00"), last.at);
        assertEquals(utc("2023-11-15T04:30:00"), last.slotEnd);
    }

    @Test
    public void theWindowGoesOnAfterTheEndOfTheSeries() {
        // planned at 23:30 and 00:30, over at 01:30: the window has scans at 01:00 and 02:20 after the last of the series
        final UltrahumanSleepScanPlanner series = series("2023-11-14T22:00:00", 90, 60, 2);

        final UltrahumanNightScanRules.Planned planned = UltrahumanNightScanRules.planNext(series, window(), utc("2023-11-15T00:40:00"));
        assertNotNull(planned);
        assertEquals(HEART_SCAN_TRIGGER_NIGHT, planned.trigger);
        // the scan of the window at 01:00 belongs to the time of the series, which is paused
        assertEquals(utc("2023-11-15T02:20:00"), planned.at);
        assertEquals(utc("2023-11-15T03:00:00"), planned.slotEnd);
    }

    @Test
    public void theWindowIsNotPlannedOnTheEndOfTheSeries() {
        // over at 01:00, the same time as a scan of the window, which comes strictly after the end
        final UltrahumanSleepScanPlanner series = series("2023-11-14T22:00:00", 60, 60, 2);

        final UltrahumanNightScanRules.Planned planned = UltrahumanNightScanRules.planNext(series, window(), utc("2023-11-15T00:10:00"));
        assertNotNull(planned);
        assertEquals(HEART_SCAN_TRIGGER_NIGHT, planned.trigger);
        assertEquals(utc("2023-11-15T02:20:00"), planned.at);
    }

    @Test
    public void nothingIsPlannedAfterTheLastScanOfASeriesWithoutWindow() {
        final UltrahumanSleepScanPlanner series = series("2023-11-14T22:00:00", 60, 45, 2);
        assertNull(UltrahumanNightScanRules.planNext(series, null, utc("2023-11-15T00:00:00")));
    }
}
