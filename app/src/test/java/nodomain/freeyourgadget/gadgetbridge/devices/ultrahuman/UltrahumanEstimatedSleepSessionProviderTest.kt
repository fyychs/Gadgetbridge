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
package nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman

import nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanSyntheticRecords.FIRST_RECORD
import nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanSyntheticRecords.STEP
import nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanSyntheticRecords.TOLERANCE
import nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanSyntheticRecords.record
import nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.samples.UltrahumanActivitySampleProvider
import nodomain.freeyourgadget.gadgetbridge.entities.UltrahumanActivitySample
import nodomain.freeyourgadget.gadgetbridge.util.sleep.EstimatedStage
import nodomain.freeyourgadget.gadgetbridge.util.sleep.SleepMinute
import nodomain.freeyourgadget.gadgetbridge.util.sleep.SleepMinuteKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

/** The minutes and the sessions that [UltrahumanEstimatedSleepSessionProvider] makes of stored records. All data is synthetic. */
class UltrahumanEstimatedSleepSessionProviderTest {
    private fun minutes(vararg samples: UltrahumanActivitySample) = UltrahumanEstimatedSleepSessionProvider.toMinutes(samples.toList())

    private fun slotsOf(minutes: List<SleepMinute>) = minutes.map { it.time.epochSecond / 60 }

    private fun estimate(samples: List<UltrahumanActivitySample>) = UltrahumanEstimatedSleepSessionProvider.estimate(samples)

    // The minutes

    @Test
    fun aFirstRecordCoversTheSixMinutesThatEndAtItsTimestamp() {
        val result = minutes(record(FIRST_RECORD))

        val last = FIRST_RECORD / 60L
        assertEquals((last - 5..last).toList(), slotsOf(result))
        assertTrue(result.all { it.time.epochSecond % 60 == 0L })
    }

    @Test
    fun aRecordCoversTheMinutesSinceTheRecordBeforeWhenTheyAreAtMostTenMinutesApart() {
        // 6 minutes 48 seconds and exactly 10 minutes
        val samples = arrayOf(record(FIRST_RECORD), record(FIRST_RECORD + 408), record(FIRST_RECORD + 408 + 600))

        val result = minutes(*samples)

        val first = FIRST_RECORD / 60L - 5
        assertEquals((first..(FIRST_RECORD + 1008) / 60L).toList(), slotsOf(result))
        assertTrue(result.none { it.kind == SleepMinuteKind.UNMEASURABLE })
    }

    @Test
    fun aRecordMoreThanTenMinutesAfterTheOneBeforeCoversSixMinutesAndLeavesAHole() {
        val result = minutes(record(FIRST_RECORD), record(FIRST_RECORD + 601))

        val second = (FIRST_RECORD + 601) / 60L
        val expected = ((FIRST_RECORD / 60L - 5)..FIRST_RECORD / 60L) + (second - 5..second)
        assertEquals(expected, slotsOf(result))
    }

    @Test
    fun aRegularRecordGivesTheMovementAndHeartRateOfItsMinutes() {
        val result = minutes(record(FIRST_RECORD, heartRate = 57, intensity = 40))

        assertEquals(6, result.size)
        for (minute in result) {
            assertEquals(SleepMinuteKind.RAW, minute.kind)
            assertEquals(2.5f, minute.movement, 0f)
            assertEquals(57f, minute.heartRate)
        }
    }

    @Test
    fun aRecordWithStepsIsAwake() {
        // whatever its intensity, also with the minutes it covers since the record before it
        val result = minutes(record(FIRST_RECORD), record(FIRST_RECORD + 408, intensity = 0, steps = 25), record(FIRST_RECORD + 2 * 408, steps = 10))

        val third = (FIRST_RECORD + 2 * 408) / 60L
        val awake = result.filter { it.kind == SleepMinuteKind.AWAKE }.map { it.time.epochSecond / 60 }
        assertEquals(((FIRST_RECORD / 60L + 1)..third).toList(), awake)
        assertEquals(SleepMinuteKind.RAW, result.first().kind)
    }

    @Test
    fun aFewStepsDoNotWakeTheWearer() {
        val result = minutes(record(FIRST_RECORD, heartRate = 57, intensity = 4, steps = 9))

        assertEquals(6, result.size)
        assertTrue(result.all { it.kind == SleepMinuteKind.RAW && it.heartRate == 57f })
    }

    @Test
    fun stepsOnARecordThatIsNotWornDoNotCount() {
        val result = minutes(record(FIRST_RECORD, rawKind = UltrahumanActivitySampleProvider.TYPE_NOT_WORN, steps = 25))

        assertTrue(result.all { it.kind == SleepMinuteKind.UNMEASURABLE })
    }

    @Test
    fun aStillRegularRecordAtRoomTemperatureIsUnmeasurable() {
        // lying on its dock without charging: a heart rate, but no movement and the temperature of the room
        val sample = record(FIRST_RECORD, heartRate = 84)

        val result = UltrahumanEstimatedSleepSessionProvider.toMinutes(listOf(sample), mapOf(FIRST_RECORD to 21.5f))

        assertEquals(6, result.size)
        assertTrue(result.all { it.kind == SleepMinuteKind.UNMEASURABLE })
    }

    @Test
    fun aColdRecordWithMovementOrAWarmStillOneIsMeasured() {
        val moving = record(FIRST_RECORD, intensity = 40)
        val warm = record(FIRST_RECORD + STEP)

        val result = UltrahumanEstimatedSleepSessionProvider.toMinutes(
            listOf(moving, warm),
            mapOf(moving.timestamp to 15f, warm.timestamp to 34f)
        )

        assertTrue(result.all { it.kind == SleepMinuteKind.RAW })
    }

    @Test
    fun aHeartRateThatIsNoReadingIsLeftOut() {
        // 0 is stored as -1, 255 is not a reading
        for (heartRate in listOf(-1, 0, 255)) {
            assertTrue(minutes(record(FIRST_RECORD, heartRate = heartRate)).all { it.heartRate == null })
        }
    }

    @Test
    fun aSecondRecordInTheSameMinuteReplacesTheFirst() {
        val result = minutes(record(FIRST_RECORD, heartRate = 50), record(FIRST_RECORD + 5, heartRate = 90))

        assertEquals(6, result.size)
        assertEquals(90f, result.last().heartRate)
        assertEquals(50f, result.first().heartRate)
    }

    @Test
    fun recordsInAnyOrderGiveTheSameMinutes() {
        val ordered = arrayOf(record(FIRST_RECORD), record(FIRST_RECORD + STEP, intensity = 20), record(FIRST_RECORD + 2 * STEP, heartRate = 90))

        assertEquals(minutes(*ordered), minutes(ordered[2], ordered[0], ordered[1]))
    }

    @Test
    fun notWornRecordsAreUnmeasurable() {
        val types = listOf(UltrahumanActivitySampleProvider.TYPE_NOT_WORN, UltrahumanActivitySampleProvider.TYPE_NOT_WORN_FROM, 101, 255)
        for (type in types) {
            val result = minutes(record(FIRST_RECORD, rawKind = type, heartRate = 70, intensity = 60))

            assertEquals("type $type", 6, result.size)
            assertTrue("type $type", result.all { it.kind == SleepMinuteKind.UNMEASURABLE })
        }
    }

    @Test
    fun aTypeThatIsNotKnownIsTreatedLikeNotWorn() {
        for (type in listOf(0, 2, 3, 7, 8, 9, 11, 50, 99)) {
            val result = minutes(record(FIRST_RECORD, rawKind = type, heartRate = 70, intensity = 60))

            assertEquals("type $type", 6, result.size)
            assertTrue("type $type", result.all { it.kind == SleepMinuteKind.UNMEASURABLE })
        }
    }

    @Test
    fun aWorkoutAndABreathingSessionAreAwake() {
        for (type in listOf(UltrahumanActivitySampleProvider.TYPE_BREATHWORK, UltrahumanActivitySampleProvider.TYPE_EXERCISE)) {
            val result = minutes(record(FIRST_RECORD, rawKind = type, heartRate = 70))

            assertEquals("type $type", 6, result.size)
            assertTrue("type $type", result.all { it.kind == SleepMinuteKind.AWAKE })
        }
    }

    @Test
    fun aHeartRateBurstAloneGivesNoMinutes() {
        assertEquals(emptyList<SleepMinute>(), UltrahumanEstimatedSleepSessionProvider.toMinutes(UltrahumanSyntheticRecords.heartRateBurst(FIRST_RECORD)))
    }

    @Test
    fun heartRateBurstsChangeNoMinutes() {
        // between records that are bridged, and between records that are not: the burst is neither a record before nor a gap
        val records = listOf(
            record(FIRST_RECORD, heartRate = 56),
            record(FIRST_RECORD + 400, heartRate = 57),
            record(FIRST_RECORD + 400 + 700, heartRate = 58),
        )
        val withBursts = (records + UltrahumanSyntheticRecords.heartRateBurst(FIRST_RECORD + 250) +
            UltrahumanSyntheticRecords.heartRateBurst(FIRST_RECORD + 400 + 300, 60) +
            UltrahumanSyntheticRecords.heartRateBurst(FIRST_RECORD + 400 + 700 + 2)).shuffled(java.util.Random(3))

        assertEquals(minutes(*records.toTypedArray()), UltrahumanEstimatedSleepSessionProvider.toMinutes(withBursts))
    }

    // The sessions

    @Test
    fun aClearNightGivesOneSessionWithSensibleOnsetAndEnd() {
        val day = UltrahumanSyntheticRecords.Day()

        val sessions = estimate(day.records)

        assertEquals(1, sessions.size)
        val session = sessions.single()
        val onsetOffset = session.onset.epochSecond - day.asleepFrom
        val endOffset = session.end.epochSecond - day.asleepUntil
        assertTrue("onset $onsetOffset s after the first record of the night", onsetOffset in -TOLERANCE..TOLERANCE)
        assertTrue("end $endOffset s after the last record of the night", endOffset in -TOLERANCE..TOLERANCE)
        assertTrue("asleep for most of the night: ${session.sleepMinutes}", session.sleepMinutes > 6 * 60)
        assertEquals(0, session.unknownMinutes)
        // the stages follow each other without a hole
        assertEquals(session.onset, session.stages.first().start)
        assertEquals(session.end, session.stages.last().end)
        session.stages.zipWithNext().forEach { (before, after) -> assertEquals(before.end, after.start) }
        assertTrue(session.stages.any { it.stage == EstimatedStage.LIGHT })
    }

    @Test
    fun recordsAtIrregularDistancesOfAtMostTenMinutesLeaveNoUnknownMinutes() {
        // 150 to 600 seconds, as the ring writes them: the same night, only with the records at other times
        val distances = listOf(150, 560, 360, 408, 600, 360, 240, 480)
        val night = UltrahumanSyntheticRecords.Day().records
        var timestamp = FIRST_RECORD
        val irregular = night.mapIndexed { index, sample ->
            timestamp += distances[index % distances.size]
            record(timestamp, sample.rawKind, sample.heartRate, sample.rawIntensity)
        }

        val sessions = estimate(irregular)

        assertEquals(1, sessions.size)
        assertEquals(0, sessions.single().unknownMinutes)
        assertTrue(sessions.single().sleepMinutes > 5 * 60)
    }

    @Test
    fun aLongGapInTheNightIsUnknownTime() {
        val day = UltrahumanSyntheticRecords.Day()
        val gapFrom = day.asleepFrom + 20 * STEP
        // four records missing: the next one is 30 minutes after the last, and covers 6 of them
        val withGap = day.withoutNightRecords(gapFrom + STEP, gapFrom + 4 * STEP)

        val session = estimate(withGap).single()

        assertEquals(24, session.unknownMinutes)
        assertTrue(session.stages.any { it.stage == EstimatedStage.UNKNOWN })
    }

    @Test
    fun notWornRecordsInTheNightAreUnknownTime() {
        val day = UltrahumanSyntheticRecords.Day()
        val firstNotWorn = day.asleepFrom + 20 * STEP
        val withNotWorn = day.records.map {
            if (it.timestamp in firstNotWorn..firstNotWorn + 3 * STEP) record(it.timestamp, UltrahumanActivitySampleProvider.TYPE_NOT_WORN, 0, 0) else it
        }

        val session = estimate(withNotWorn).single()

        assertEquals(24, session.unknownMinutes)
    }

    @Test
    fun aShortWalkInTheNightIsAwakeTimeInsideTheSession() {
        // two records with steps and the intensity of sleep, about 12 minutes
        val day = UltrahumanSyntheticRecords.Day()
        val walkFrom = day.nightRecordTime(29)

        val session = estimate(day.withWalk(first = 30, count = 2)).single()

        val awake = session.stages.filter { it.stage == EstimatedStage.AWAKE }
        assertEquals(1, awake.size)
        val gap = awake.single()
        assertTrue("starts at the walk", gap.start.epochSecond in walkFrom - 120..walkFrom + 120)
        // the walk is 12 minutes, the estimator keeps the minutes after it awake for a while
        val awakeMinutes = (gap.end.epochSecond - gap.start.epochSecond) / 60
        assertTrue("awake for $awakeMinutes minutes", awakeMinutes in 12..35)
        assertEquals(awakeMinutes.toInt(), session.awakeMinutes)
        assertEquals(0, session.unknownMinutes)
        assertTrue("slept before and after: ${session.sleepMinutes}", session.sleepMinutes > 6 * 60 - 35)
        assertTrue(session.stages.first().stage != EstimatedStage.AWAKE && session.stages.last().stage != EstimatedStage.AWAKE)
    }

    @Test
    fun aWalkOfAnHourIsAwakeTimeOfTheNight() {
        // 10 records are an hour, in a night of 10 hours: the sleep on both sides is longer than the hour up
        val day = UltrahumanSyntheticRecords.Day(nightRecords = 100)

        val night = estimate(day.withWalk(first = 45, count = 10)).single()

        assertTrue(abs(night.onset.epochSecond - day.asleepFrom) <= TOLERANCE)
        assertTrue(abs(night.end.epochSecond - day.asleepUntil) <= TOLERANCE)
        assertTrue(night.awakeMinutes >= 60)
        assertTrue(night.sleepMinutes > 7 * 60)
    }

    @Test
    fun beingUpLongerThanTheSleepOnEitherSideSplitsTheNightInTwoSessions() {
        // 4 hours asleep, 5 hours up, 4 hours asleep
        val day = UltrahumanSyntheticRecords.Day(nightRecords = 130)

        val sessions = estimate(day.withWalk(first = 40, count = 50))

        assertEquals(2, sessions.size)
        assertTrue(sessions[0].end <= sessions[1].onset)
        assertTrue(sessions.all { it.sleepMinutes > 3 * 60 })
    }

    @Test
    fun heartRateBurstsInTheNightChangeNothing() {
        val day = UltrahumanSyntheticRecords.Day()
        val bursts = (1..6).flatMap { UltrahumanSyntheticRecords.heartRateBurst(day.asleepFrom + it * 55 * 60 + 100) }

        val plain = estimate(day.records)
        val scanned = estimate(day.records + bursts)

        assertEquals(plain, scanned)
    }

    @Test
    fun aRingLyingStillAndColdBeforeTheNightIsNoSleep() {
        // 3.7 hours on the dock without charging, then 2.5 hours awake, then the night
        val day = UltrahumanSyntheticRecords.Day()
        val evening = day.records.drop(15)
        val dock = List(37) { index ->
            record(evening.first().timestamp - (37 - index) * STEP, heartRate = 70 + (index * 11) % 37)
        }
        val samples = dock + evening

        val withoutTemperatures = estimate(samples)
        val sessions = UltrahumanEstimatedSleepSessionProvider.estimate(samples, dock.associate { it.timestamp to 21.5f })

        // without its temperature the dock looks like sleep
        assertTrue(withoutTemperatures.any { it.onset.epochSecond < dock.last().timestamp })
        assertEquals(1, sessions.size)
        val onsetOffset = sessions.single().onset.epochSecond - day.asleepFrom
        assertTrue("onset $onsetOffset s after the first record of the night", onsetOffset in -TOLERANCE..TOLERANCE)
    }

    @Test
    fun aNightOnAWarmFingerIsTheSameWithItsTemperatures() {
        val day = UltrahumanSyntheticRecords.Day()

        val sessions = UltrahumanEstimatedSleepSessionProvider.estimate(day.records, day.records.associate { it.timestamp to 34f })

        assertEquals(estimate(day.records), sessions)
    }

    @Test
    fun aDayWithoutSleepGivesNoSession() {
        assertEquals(0, estimate(UltrahumanSyntheticRecords.busyDay()).size)
        assertEquals(0, estimate(emptyList()).size)
    }

    @Test
    fun aDayWithoutSleepAlsoGivesNoSessionWhenTheRingIsOffTheFinger() {
        val offFinger = List(100) { record(FIRST_RECORD + it * STEP, UltrahumanActivitySampleProvider.TYPE_NOT_WORN, 0, 0) }

        assertNull(estimate(offFinger).firstOrNull())
    }
}
