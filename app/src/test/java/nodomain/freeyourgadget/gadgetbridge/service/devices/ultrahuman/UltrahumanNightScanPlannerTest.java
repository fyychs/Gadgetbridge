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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * All data is synthetic. The times are local times, written like "2023-06-01T23:40" in the zone of the test.
 */
public class UltrahumanNightScanPlannerTest {
    private static final ZoneId UTC = ZoneOffset.UTC;
    private static final ZoneId BERLIN = ZoneId.of("Europe/Berlin");

    private static UltrahumanNightScanPlanner night(final int count, final ZoneId zone) {
        final UltrahumanNightScanPlanner planner = UltrahumanNightScanPlanner.create(LocalTime.of(23, 0), LocalTime.of(7, 0), count, zone);
        assertNotNull(planner);
        return planner;
    }

    private static Instant at(final String localDateTime, final ZoneId zone) {
        return LocalDateTime.parse(localDateTime).atZone(zone).toInstant();
    }

    private static List<String> planned(final UltrahumanNightScanPlanner planner, final LocalDate nightStart) {
        final List<String> times = new ArrayList<>();
        for (final UltrahumanNightScanPlanner.Slot slot : planner.slots(nightStart)) {
            times.add(slot.planned.atZone(planner.getZone()).toLocalDateTime().toString());
        }
        return times;
    }

    private static List<String> slotEnds(final UltrahumanNightScanPlanner planner, final LocalDate nightStart) {
        final List<String> times = new ArrayList<>();
        for (final UltrahumanNightScanPlanner.Slot slot : planner.slots(nightStart)) {
            times.add(slot.end.atZone(planner.getZone()).toLocalDateTime().toString());
        }
        return times;
    }

    @Test
    public void sixScansAreInTheMiddleOfEightyMinuteSlots() {
        assertEquals(Arrays.asList("2023-06-01T23:40", "2023-06-02T01:00", "2023-06-02T02:20", "2023-06-02T03:40", "2023-06-02T05:00", "2023-06-02T06:20"),
                planned(night(6, UTC), LocalDate.of(2023, 6, 1)));
        assertEquals(Arrays.asList("2023-06-02T00:20", "2023-06-02T01:40", "2023-06-02T03:00", "2023-06-02T04:20", "2023-06-02T05:40", "2023-06-02T07:00"),
                slotEnds(night(6, UTC), LocalDate.of(2023, 6, 1)));
    }

    @Test
    public void oneScanIsInTheMiddleOfTheNight() {
        assertEquals(Arrays.asList("2023-06-02T03:00"), planned(night(1, UTC), LocalDate.of(2023, 6, 1)));
        assertEquals(Arrays.asList("2023-06-02T07:00"), slotEnds(night(1, UTC), LocalDate.of(2023, 6, 1)));
    }

    @Test
    public void eightScansAreSixtyMinutesApart() {
        assertEquals(Arrays.asList("2023-06-01T23:30", "2023-06-02T00:30", "2023-06-02T01:30", "2023-06-02T02:30",
                        "2023-06-02T03:30", "2023-06-02T04:30", "2023-06-02T05:30", "2023-06-02T06:30"),
                planned(night(8, UTC), LocalDate.of(2023, 6, 1)));
    }

    @Test
    public void slotsThatDontDivideEvenlyAreCutToWholeMinutes() {
        // 480 minutes in 7 slots of 68.57 minutes: the middle of the first one is minute 34.28
        final UltrahumanNightScanPlanner planner = night(7, UTC);
        assertEquals("2023-06-01T23:34", planned(planner, LocalDate.of(2023, 6, 1)).get(0));
        assertEquals("2023-06-02T07:00", slotEnds(planner, LocalDate.of(2023, 6, 1)).get(6));
    }

    @Test
    public void aWindowWithinOneDayDoesNotCrossMidnight() {
        final UltrahumanNightScanPlanner planner = UltrahumanNightScanPlanner.create(LocalTime.of(13, 0), LocalTime.of(17, 0), 2, UTC);
        assertNotNull(planner);
        assertEquals(Arrays.asList("2023-06-01T14:00", "2023-06-01T16:00"), planned(planner, LocalDate.of(2023, 6, 1)));
        assertEquals(Arrays.asList("2023-06-01T15:00", "2023-06-01T17:00"), slotEnds(planner, LocalDate.of(2023, 6, 1)));
    }

    @Test
    public void aWindowThatStartsAtMidnightIsOnOneDay() {
        final UltrahumanNightScanPlanner planner = UltrahumanNightScanPlanner.create(LocalTime.of(0, 0), LocalTime.of(6, 0), 3, UTC);
        assertNotNull(planner);
        assertEquals(Arrays.asList("2023-06-01T01:00", "2023-06-01T03:00", "2023-06-01T05:00"), planned(planner, LocalDate.of(2023, 6, 1)));
    }

    @Test
    public void aWindowThatEndsAtMidnightIsOnOneDay() {
        final UltrahumanNightScanPlanner planner = UltrahumanNightScanPlanner.create(LocalTime.of(20, 0), LocalTime.of(0, 0), 2, UTC);
        assertNotNull(planner);
        assertEquals(Arrays.asList("2023-06-01T21:00", "2023-06-01T23:00"), planned(planner, LocalDate.of(2023, 6, 1)));
        assertEquals(Arrays.asList("2023-06-01T22:00", "2023-06-02T00:00"), slotEnds(planner, LocalDate.of(2023, 6, 1)));
    }

    @Test
    public void anEmptyWindowOrAWrongNumberOfScansHasNoPlan() {
        assertNull(UltrahumanNightScanPlanner.create(LocalTime.of(23, 0), LocalTime.of(23, 0), 6, UTC));
        assertNull(UltrahumanNightScanPlanner.create(LocalTime.of(23, 0), LocalTime.of(7, 0), 0, UTC));
        assertNull(UltrahumanNightScanPlanner.create(LocalTime.of(23, 0), LocalTime.of(7, 0), 9, UTC));
        assertNull(UltrahumanNightScanPlanner.create(LocalTime.of(23, 0), LocalTime.of(7, 0), -1, UTC));
        assertNotNull(UltrahumanNightScanPlanner.create(LocalTime.of(23, 0), LocalTime.of(7, 0), 1, UTC));
        assertNotNull(UltrahumanNightScanPlanner.create(LocalTime.of(23, 0), LocalTime.of(7, 0), 8, UTC));
    }

    @Test
    public void secondsOfTheWindowAreIgnored() {
        final UltrahumanNightScanPlanner planner = UltrahumanNightScanPlanner.create(LocalTime.of(23, 0, 30), LocalTime.of(7, 0, 59), 6, UTC);
        assertNotNull(planner);
        assertEquals(LocalTime.of(23, 0), planner.getStart());
        assertEquals(LocalTime.of(7, 0), planner.getEnd());
        // the same minute is no window
        assertNull(UltrahumanNightScanPlanner.create(LocalTime.of(23, 0, 0), LocalTime.of(23, 0, 59), 6, UTC));
    }

    @Test
    public void theNextScanBeforeTheNightIsTheFirstOne() {
        final UltrahumanNightScanPlanner planner = night(6, UTC);
        assertEquals(at("2023-06-01T23:40", UTC), planner.next(at("2023-06-01T12:00", UTC)));
        assertEquals(at("2023-06-01T23:40", UTC), planner.next(at("2023-06-01T23:39:59", UTC)));
    }

    @Test
    public void theNextScanIsAlwaysAfterTheGivenTime() {
        final UltrahumanNightScanPlanner planner = night(6, UTC);
        // exactly at a planned time it is the one after it
        assertEquals(at("2023-06-02T01:00", UTC), planner.next(at("2023-06-01T23:40", UTC)));
        assertEquals(at("2023-06-02T01:00", UTC), planner.next(at("2023-06-01T23:40:00.001", UTC)));
        assertEquals(at("2023-06-02T06:20", UTC), planner.next(at("2023-06-02T05:00", UTC)));
    }

    @Test
    public void afterTheLastScanTheNextNightComes() {
        final UltrahumanNightScanPlanner planner = night(6, UTC);
        assertEquals(at("2023-06-02T23:40", UTC), planner.next(at("2023-06-02T06:20", UTC)));
        assertEquals(at("2023-06-02T23:40", UTC), planner.next(at("2023-06-02T07:30", UTC)));
        assertEquals(at("2023-06-03T01:00", UTC), planner.next(at("2023-06-02T23:40", UTC)));
    }

    @Test
    public void afterMidnightTheNightThatStartedYesterdayGoesOn() {
        final UltrahumanNightScanPlanner planner = night(6, UTC);
        assertEquals(at("2023-06-02T01:00", UTC), planner.next(at("2023-06-02T00:00", UTC)));
        assertEquals(at("2023-06-02T01:00", UTC), planner.next(at("2023-06-02T00:59", UTC)));
        assertEquals(at("2023-06-02T03:40", UTC), planner.next(at("2023-06-02T02:20", UTC)));
    }

    @Test
    public void anotherTimeZoneMovesTheScansToItsLocalTime() {
        final Instant now = at("2023-06-01T12:00", UTC);
        final Instant inUtc = night(6, UTC).next(now);
        final Instant inBerlin = night(6, BERLIN).next(now);
        assertEquals(at("2023-06-01T23:40", UTC), inUtc);
        assertEquals(at("2023-06-01T23:40", BERLIN), inBerlin);
        // Berlin is two hours ahead of UTC in the summer
        assertEquals(2 * 3600, inUtc.getEpochSecond() - inBerlin.getEpochSecond());
    }

    @Test
    public void theSlotEndIsTheEndOfTheSlotOfAPlannedTime() {
        final UltrahumanNightScanPlanner planner = night(6, UTC);
        assertEquals(at("2023-06-02T00:20", UTC), planner.slotEnd(at("2023-06-01T23:40", UTC)));
        assertEquals(at("2023-06-02T01:40", UTC), planner.slotEnd(at("2023-06-02T01:00", UTC)));
        assertEquals(at("2023-06-02T07:00", UTC), planner.slotEnd(at("2023-06-02T06:20", UTC)));
        // the same times in another night
        assertEquals(at("2023-06-03T00:20", UTC), planner.slotEnd(at("2023-06-02T23:40", UTC)));
    }

    @Test
    public void aTimeThatIsNotPlannedHasNoSlotEnd() {
        final UltrahumanNightScanPlanner planner = night(6, UTC);
        assertNull(planner.slotEnd(at("2023-06-01T23:41", UTC)));
        assertNull(planner.slotEnd(at("2023-06-01T12:00", UTC)));
        // planned for six scans, not for five
        assertNull(night(5, UTC).slotEnd(at("2023-06-02T01:00", UTC)));
    }

    @Test
    public void everyTimeThatIsGivenOutHasASlotEndAfterIt() {
        final UltrahumanNightScanPlanner planner = night(7, BERLIN);
        Instant time = at("2023-06-01T00:00", BERLIN);
        for (int i = 0; i < 20; i++) {
            time = planner.next(time);
            final Instant end = planner.slotEnd(time);
            assertNotNull(time.toString(), end);
            assertTrue(time.toString(), end.isAfter(time));
        }
    }

    @Test
    public void theClocksGoingForwardShortenTheNight() {
        // Europe/Berlin changes from 02:00 to 03:00 in the night to 2023-03-26, so the night is 7 hours long
        // and the slots are 70 minutes
        final UltrahumanNightScanPlanner planner = night(6, BERLIN);
        final LocalDate night = LocalDate.of(2023, 3, 25);

        assertEquals(Arrays.asList("2023-03-25T23:35", "2023-03-26T00:45", "2023-03-26T01:55", "2023-03-26T04:05", "2023-03-26T05:15", "2023-03-26T06:25"),
                planned(planner, night));
        assertEquals("2023-03-26T07:00", slotEnds(planner, night).get(5));
        // 70 minutes of real time between the scans, also over the change of the clock
        final List<UltrahumanNightScanPlanner.Slot> slots = planner.slots(night);
        for (int i = 1; i < slots.size(); i++) {
            assertEquals(70 * 60, slots.get(i).planned.getEpochSecond() - slots.get(i - 1).planned.getEpochSecond());
        }
        assertEquals(ZonedDateTime.of(2023, 3, 25, 23, 0, 0, 0, BERLIN).plusMinutes(35).toInstant(), slots.get(0).planned);
    }

    @Test
    public void theClocksGoingBackLengthenTheNight() {
        // Europe/Berlin changes from 03:00 back to 02:00 in the night to 2023-10-29, so the night is 9 hours long
        // and the slots are 90 minutes
        final UltrahumanNightScanPlanner planner = night(6, BERLIN);
        final LocalDate night = LocalDate.of(2023, 10, 28);

        assertEquals(Arrays.asList("2023-10-28T23:45", "2023-10-29T01:15", "2023-10-29T02:45", "2023-10-29T03:15", "2023-10-29T04:45", "2023-10-29T06:15"),
                planned(planner, night));
        final List<UltrahumanNightScanPlanner.Slot> slots = planner.slots(night);
        for (int i = 1; i < slots.size(); i++) {
            assertEquals(90 * 60, slots.get(i).planned.getEpochSecond() - slots.get(i - 1).planned.getEpochSecond());
        }
        // 02:45 is passed twice that night, the scan is at the first one
        assertEquals("+02:00", slots.get(2).planned.atZone(BERLIN).getOffset().toString());
    }

    @Test
    public void theNextScanOnADayWithAChangeOfTheClockIsFoundFromAnyTime() {
        final UltrahumanNightScanPlanner planner = night(6, BERLIN);

        // the night to the day with 23 hours
        assertEquals(at("2023-03-26T04:05", BERLIN), planner.next(at("2023-03-26T01:55", BERLIN)));
        assertEquals(at("2023-03-26T01:55", BERLIN), planner.next(at("2023-03-26T00:45", BERLIN)));
        // the evening of that day is a normal night again
        assertEquals(at("2023-03-26T23:40", BERLIN), planner.next(at("2023-03-26T12:00", BERLIN)));
        assertEquals(at("2023-03-26T23:40", BERLIN), planner.next(at("2023-03-26T06:25", BERLIN)));

        // the night to the day with 25 hours: the scan after 01:15 CEST is the one at 02:45 CEST, and the one after
        // that is the one at 03:15 CET, which is only 30 minutes later on the clock and 90 minutes in real time
        final Instant first = planner.next(at("2023-10-29T01:15", BERLIN));
        assertEquals(at("2023-10-29T02:45", BERLIN), first);
        assertEquals(first.plusSeconds(90 * 60), planner.next(first));
        assertEquals(at("2023-10-29T03:15", BERLIN), planner.next(first));
        assertEquals(at("2023-10-29T23:40", BERLIN), planner.next(at("2023-10-29T12:00", BERLIN)));
    }

    @Test
    public void theNextScanOnTheLastNightBeforeAChangeOfTheClock() {
        final UltrahumanNightScanPlanner planner = night(6, BERLIN);
        // the evening before the short night
        assertEquals(at("2023-03-25T23:35", BERLIN), planner.next(at("2023-03-25T18:00", BERLIN)));
        // after the last scan of the short night comes the evening of the same day
        assertEquals(at("2023-03-26T23:40", BERLIN), planner.next(at("2023-03-26T06:25", BERLIN)));
    }

    @Test
    public void aStartThatTheClockSkipsIsMovedForward() {
        // 02:30 doesn't exist on 2023-03-26 in Berlin, it is 03:30
        final UltrahumanNightScanPlanner planner = UltrahumanNightScanPlanner.create(LocalTime.of(2, 30), LocalTime.of(5, 30), 2, BERLIN);
        assertNotNull(planner);
        assertEquals(Arrays.asList("2023-03-26T04:00", "2023-03-26T05:00"), planned(planner, LocalDate.of(2023, 3, 26)));
        assertEquals(Arrays.asList("2023-03-26T04:30", "2023-03-26T05:30"), slotEnds(planner, LocalDate.of(2023, 3, 26)));
        // and a normal day is unaffected
        assertEquals(Arrays.asList("2023-03-27T03:15", "2023-03-27T04:45"), planned(planner, LocalDate.of(2023, 3, 27)));
    }

    @Test
    public void aWindowThatTheClockSkipsHasNoScansThatNight() {
        // on 2023-03-26 in Berlin 02:45 is 03:45, which is after the end of the window at 03:15
        final UltrahumanNightScanPlanner planner = UltrahumanNightScanPlanner.create(LocalTime.of(2, 45), LocalTime.of(3, 15), 2, BERLIN);
        assertNotNull(planner);

        assertEquals(Arrays.asList("2023-03-25T02:52", "2023-03-25T03:07"), planned(planner, LocalDate.of(2023, 3, 25)));
        assertEquals(0, planner.slots(LocalDate.of(2023, 3, 26)).size());
        // so the next scan after that night is the one of the night after it
        assertEquals(at("2023-03-27T02:52", BERLIN), planner.next(at("2023-03-26T00:00", BERLIN)));
    }
}
