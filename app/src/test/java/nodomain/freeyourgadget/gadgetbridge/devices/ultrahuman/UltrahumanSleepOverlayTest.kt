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

import nodomain.freeyourgadget.gadgetbridge.database.DBHelper
import nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanSyntheticRecords.TOLERANCE
import nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanSyntheticRecords.record
import nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.samples.UltrahumanActivitySampleProvider
import nodomain.freeyourgadget.gadgetbridge.entities.UltrahumanActivitySample
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice
import nodomain.freeyourgadget.gadgetbridge.model.ActivityKind
import nodomain.freeyourgadget.gadgetbridge.model.ActivitySample
import nodomain.freeyourgadget.gadgetbridge.model.DeviceType
import nodomain.freeyourgadget.gadgetbridge.test.TestBase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The stored records of a ring through the sleep session provider and the activity samples, in a database. All data is synthetic. */
class UltrahumanSleepOverlayTest : TestBase() {
    private lateinit var device: GBDevice
    private val sleepKinds = setOf(ActivityKind.LIGHT_SLEEP, ActivityKind.DEEP_SLEEP, ActivityKind.REM_SLEEP, ActivityKind.AWAKE_SLEEP)
    private val day = UltrahumanSyntheticRecords.Day()

    @Before
    fun createDevice() {
        device = GBDevice("00:00:00:00:00:02", "Test", null, null, DeviceType.TEST)
        DBHelper.getDevice(device, daoSession)
    }

    private fun store(samples: List<UltrahumanActivitySample>) {
        val deviceId = DBHelper.getDevice(device, daoSession).id!!
        val userId = DBHelper.getUser(daoSession).id!!
        samples.forEach {
            it.deviceId = deviceId
            it.userId = userId
        }
        daoSession.ultrahumanActivitySampleDao.insertOrReplaceInTx(samples)
    }

    private fun sessions(from: Int, to: Int) = UltrahumanEstimatedSleepSessionProvider(device, daoSession).getSleepSessions(from, to)

    private fun samples(from: Int, to: Int) = UltrahumanActivitySampleProvider(device, daoSession).getAllActivitySamples(from, to)

    @Test
    fun theNightIsOneSessionThatStartsInTheRange() {
        store(day.records)

        val found = sessions(day.firstRecord, day.lastRecord)

        assertEquals(1, found.size)
        val onsetOffset = found.single().startTime / 1000 - day.asleepFrom
        val endOffset = found.single().endTime / 1000 - day.asleepUntil
        assertTrue("onset $onsetOffset s after the first record of the night", onsetOffset in -TOLERANCE..TOLERANCE)
        assertTrue("end $endOffset s after the last record of the night", endOffset in -TOLERANCE..TOLERANCE)
        assertTrue(found.single().totalSleepDuration > 6 * 3600)
    }

    @Test
    fun theSessionIsFoundWhenTheRangeEndsBeforeTheNightIsOver() {
        store(day.records)

        // the range ends two hours into the night: the whole night is returned, as it starts inside the range
        val found = sessions(day.firstRecord, day.asleepFrom + 2 * 3600)

        assertEquals(1, found.size)
        assertTrue(found.single().endTime > (day.asleepFrom + 6 * 3600) * 1000L)
    }

    @Test
    fun aRangeThatEndsBeforeOrStartsAfterTheOnsetHasNoSession() {
        store(day.records)

        assertEquals(0, sessions(day.firstRecord, day.asleepFrom - 3600).size)
        assertEquals(0, sessions(day.asleepUntil, day.lastRecord).size)
    }

    @Test
    fun aDayWithoutSleepHasNoSessionAndKeepsItsSamples() {
        val busy = UltrahumanSyntheticRecords.busyDay()
        store(busy)

        assertEquals(0, sessions(busy.first().timestamp, busy.last().timestamp).size)
        val result = samples(busy.first().timestamp, busy.last().timestamp)
        assertEquals(busy.size, result.size)
        assertTrue(result.all { it.kind == ActivityKind.UNKNOWN && it.rawIntensity >= 90 })
    }

    @Test
    fun theNightShowsAsEstimatedSleepOnTheSamples() {
        store(day.records + UltrahumanSyntheticRecords.heartRateBurst(day.asleepFrom + 3 * 3600 + 100))

        val result = samples(day.firstRecord, day.lastRecord)

        assertEquals(day.records.size + 30, result.size)
        val asleep = result.filter { it.timestamp in day.asleepFrom + 20 * 60..day.asleepUntil - 20 * 60 }
        assertTrue(asleep.isNotEmpty())
        assertTrue(asleep.all { it.kind in sleepKinds })
        assertTrue(asleep.all { it.rawIntensity == ActivitySample.NOT_MEASURED })
        // the heart rate stays, and the evening and the morning are untouched
        assertTrue(asleep.all { it.heartRate in 40..70 || it.heartRate == ActivitySample.NOT_MEASURED })
        val awake = result.filter { it.timestamp <= day.asleepFrom - 20 * 60 || it.timestamp >= day.asleepUntil + 20 * 60 }
        assertTrue(awake.all { it.kind == ActivityKind.UNKNOWN && it.rawIntensity >= 90 })
    }

    @Test
    fun aRangeInTheMiddleOfTheNightStillShowsSleepThatStartedBeforeIt() {
        store(day.records)

        val result = samples(day.asleepFrom + 3 * 3600, day.asleepFrom + 4 * 3600)

        assertEquals(11, result.size)
        assertTrue(result.all { it.kind in sleepKinds })
    }

    @Test
    fun theEstimatedKindsAreNeverStored() {
        store(day.records)
        samples(day.firstRecord, day.lastRecord)

        val stored = UltrahumanActivitySampleProvider(device, daoSession).getDeviceSamples(day.firstRecord, day.lastRecord)

        assertEquals(day.records.size, stored.size)
        assertTrue(stored.all { it.rawKind == UltrahumanActivitySampleProvider.TYPE_REGULAR })
        assertTrue(stored.all { it.rawIntensity >= 0 })
    }

    @Test
    fun aSampleOfAnotherKindOutsideTheNightIsLeftAlone() {
        store(day.records + record(day.lastRecord + 600, UltrahumanActivitySampleProvider.TYPE_EXERCISE, 120, 150))

        val result = samples(day.lastRecord, day.lastRecord + 600)

        assertEquals(ActivityKind.EXERCISE, result.last().kind)
        assertEquals(150, result.last().rawIntensity)
    }
}
