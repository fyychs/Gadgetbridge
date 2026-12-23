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

import nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.samples.UltrahumanActivitySampleProvider
import nodomain.freeyourgadget.gadgetbridge.entities.UltrahumanActivitySample
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Records of a ring, made up: invented times and values that only have the shape of a day. Nothing here was measured.
 */
internal object UltrahumanSyntheticRecords {
    /** An invented start, on purpose not on a whole minute. */
    const val FIRST_RECORD = 1_900_000_000

    /** The distance of two records in seconds, 6 minutes. */
    const val STEP = 360

    /**
     * How far the estimated onset and end of the synthetic night may be from where the records change, in seconds. The
     * estimator keeps the first minutes after a long awake stretch awake (Webster's rescoring, 3 passes), so the onset
     * comes about a quarter of an hour late.
     */
    const val TOLERANCE = 20 * 60

    private const val EVENING_RECORDS = 40
    private const val NIGHT_RECORDS = 70
    private const val MORNING_RECORDS = 20

    fun record(
        timestamp: Int,
        rawKind: Int = UltrahumanActivitySampleProvider.TYPE_REGULAR,
        heartRate: Int = 60,
        intensity: Int = 0,
        steps: Int = 0,
    ) = UltrahumanActivitySample(timestamp, 1L, 1L, rawKind, heartRate, intensity, steps)

    /**
     * An evening of 4 hours with a high intensity and a heart rate around 80, a night of 7 hours with an intensity of 0 to
     * 20 and a heart rate around 55 that slowly rises and falls, and 2 hours of morning like the evening.
     */
    class Day(val firstRecord: Int = FIRST_RECORD, private val nightRecords: Int = NIGHT_RECORDS) {
        val records: List<UltrahumanActivitySample> = buildList {
            repeat(EVENING_RECORDS) { index -> add(at(index, intensity = 100 + (index * 17) % 51, heartRate = 78 + (index * 3) % 7)) }
            repeat(nightRecords) { index ->
                val intensity = if (index % 23 == 11) 20 else (index * 7) % 9
                val heartRate = (55 + 3 * sin(index / 12.0) + (index * 5) % 3 - 1).roundToInt()
                add(at(EVENING_RECORDS + index, intensity = intensity, heartRate = heartRate))
            }
            repeat(MORNING_RECORDS) { index ->
                add(at(EVENING_RECORDS + nightRecords + index, intensity = 90 + (index * 13) % 61, heartRate = 72 + (index * 5) % 9))
            }
        }

        /** The last record of the evening: the minutes that follow belong to the night. */
        val asleepFrom: Int = firstRecord + (EVENING_RECORDS - 1) * STEP

        /** The last record of the night: the minutes that follow belong to the morning. */
        val asleepUntil: Int = firstRecord + (EVENING_RECORDS + nightRecords - 1) * STEP

        val lastRecord: Int = firstRecord + (EVENING_RECORDS + nightRecords + MORNING_RECORDS - 1) * STEP

        fun withoutNightRecords(from: Int, to: Int): List<UltrahumanActivitySample> =
            records.filterNot { it.timestamp in from..to }

        /** The time of the night record with this index, from 0. */
        fun nightRecordTime(index: Int): Int = asleepFrom + (index + 1) * STEP

        /** The records of the night from [first] on, [count] of them, with [steps] each and the intensity and heart rate of sleep. */
        fun withWalk(first: Int, count: Int, steps: Int = 25): List<UltrahumanActivitySample> {
            val from = nightRecordTime(first)
            val to = nightRecordTime(first + count - 1)
            return records.map {
                if (it.timestamp in from..to) record(it.timestamp, it.rawKind, it.heartRate, it.rawIntensity, steps) else it
            }
        }

        private fun at(index: Int, intensity: Int, heartRate: Int) = record(firstRecord + index * STEP, heartRate = heartRate, intensity = intensity)
    }

    /** Daytime records for [hours] hours: always moving, never a night. */
    fun busyDay(firstRecord: Int = FIRST_RECORD, hours: Int = 24): List<UltrahumanActivitySample> =
        List(hours * 10) { index -> record(firstRecord + index * STEP, heartRate = 70 + (index * 7) % 25, intensity = 90 + (index * 11) % 61) }

    /** A heart rate burst (type 4): [count] records 2 seconds apart from [start] on, with a heart rate only. */
    fun heartRateBurst(start: Int, count: Int = 30): List<UltrahumanActivitySample> =
        List(count) { index -> record(start + 2 * index, UltrahumanActivitySampleProvider.TYPE_HEART_RATE_BURST, heartRate = 58 + index % 4) }
}
