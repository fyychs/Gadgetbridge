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

import nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanSyntheticRecords.TOLERANCE
import nodomain.freeyourgadget.gadgetbridge.util.sleep.EstimatedSleepSession
import nodomain.freeyourgadget.gadgetbridge.util.sleep.EstimatedStage
import nodomain.freeyourgadget.gadgetbridge.util.sleep.EstimatedStageSpan
import nodomain.freeyourgadget.gadgetbridge.util.sleep.SleepMinute
import nodomain.freeyourgadget.gadgetbridge.util.sleep.SleepMinuteKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import kotlin.math.abs

class UltrahumanSleepNightsTest {
    /** An invented start on a whole minute; the blocks below are placed in minutes from it. */
    private val start = 1_900_000_020L

    private fun at(minute: Int): Instant = Instant.ofEpochSecond(start + minute * 60L)

    /** A block from minute [from] to [to] that slept [sleep] of those minutes, all light. */
    private fun block(from: Int, to: Int, sleep: Int = to - from) = EstimatedSleepSession(
        onset = at(from),
        end = at(to),
        inProgress = false,
        stages = listOf(EstimatedStageSpan(at(from), at(to), EstimatedStage.LIGHT)),
        sleepMinutes = sleep,
        awakeMinutes = to - from - sleep,
        unknownMinutes = 0,
        deepThreshold = 0.6f,
        remThreshold = 0.6f,
    )

    /** Measured minutes from minute [from] to [to]. */
    private fun measured(from: Int, to: Int) = (from until to).map { SleepMinute(at(it), SleepMinuteKind.RAW) }

    @Test
    fun aBlockThatIsANightAloneStaysAsItIs() {
        val night = block(0, 400)

        val result = UltrahumanSleepNights.join(listOf(night), measured(0, 400))

        assertEquals(1, result.size)
        assertSame(night, result[0])
    }

    @Test
    fun sleepAfterAPauseShorterThanTheSleepOnBothSidesBelongsToTheNight() {
        // 4 hours of sleep, 74 minutes awake, 2 hours of sleep: the second block alone is no night
        val blocks = listOf(block(0, 240, sleep = 238), block(314, 438, sleep = 115))

        val result = UltrahumanSleepNights.join(blocks, measured(0, 438))

        assertEquals(1, result.size)
        val night = result[0]
        assertEquals(at(0), night.onset)
        assertEquals(at(438), night.end)
        assertEquals(238 + 115, night.sleepMinutes)
        assertEquals(2 + 74 + 9, night.awakeMinutes)
        assertEquals(EstimatedStageSpan(at(240), at(314), EstimatedStage.AWAKE), night.stages[1])
    }

    @Test
    fun theMinutesOfAPauseWithoutAMeasurementAreUnknownAndLeftOut() {
        val blocks = listOf(block(0, 240), block(300, 420))
        // the ring was off the finger from minute 250 to 270
        val minutes = measured(0, 250) + measured(270, 420)

        val night = UltrahumanSleepNights.join(blocks, minutes).single()

        assertEquals(40, night.awakeMinutes)
        assertEquals(20, night.unknownMinutes)
        val pause = night.stages.filter { it.stage == EstimatedStage.AWAKE }
        assertEquals(listOf(EstimatedStageSpan(at(240), at(250), EstimatedStage.AWAKE), EstimatedStageSpan(at(270), at(300), EstimatedStage.AWAKE)), pause)
    }

    @Test
    fun aShortCalmSpellLongBeforeTheNightStaysOutside() {
        // 20 calm minutes, 2 hours up, then the night
        val night = block(140, 560)
        val blocks = listOf(block(0, 20), night)

        val result = UltrahumanSleepNights.join(blocks, measured(0, 560))

        assertEquals(listOf(night), result)
    }

    @Test
    fun twoShortBlocksWithAShortPauseMakeANightTogether() {
        val blocks = listOf(block(0, 100), block(130, 230))

        val night = UltrahumanSleepNights.join(blocks, measured(0, 230)).single()

        assertEquals(200, night.sleepMinutes)
        assertEquals(30, night.awakeMinutes)
    }

    @Test
    fun twoShortBlocksWithAPauseLongerThanTheirSleepAreNoNight() {
        val blocks = listOf(block(0, 100), block(220, 320))

        assertTrue(UltrahumanSleepNights.join(blocks, measured(0, 320)).isEmpty())
    }

    @Test
    fun twoNightsFarApartStayTwoNights() {
        val first = block(0, 420)
        val second = block(1440, 1860)

        assertEquals(listOf(first, second), UltrahumanSleepNights.join(listOf(first, second), measured(0, 1860)))
    }

    @Test
    fun theRingKeepsTheSleepAfterAnHourUpInTheMorning() {
        // 4 hours asleep, about an hour up and walking, 2 more hours asleep
        val day = UltrahumanSyntheticRecords.Day()
        val samples = day.withWalk(first = 40, count = 9)

        val night = UltrahumanEstimatedSleepSessionProvider.estimate(samples).single()

        assertTrue(abs(night.onset.epochSecond - day.asleepFrom) <= TOLERANCE)
        assertTrue(abs(night.end.epochSecond - day.asleepUntil) <= TOLERANCE)
        val walkFrom = day.nightRecordTime(40) - UltrahumanSyntheticRecords.STEP
        val walkTo = day.nightRecordTime(48)
        assertTrue(night.stages.any { it.stage == EstimatedStage.AWAKE && it.start.epochSecond < walkTo && it.end.epochSecond > walkFrom })
        assertTrue(night.sleepMinutes > 300)
    }
}
