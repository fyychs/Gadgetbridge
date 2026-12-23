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

import nodomain.freeyourgadget.gadgetbridge.devices.GenericTemperatureSampleProvider
import nodomain.freeyourgadget.gadgetbridge.devices.SleepSessionProvider
import nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.samples.UltrahumanActivitySampleProvider
import nodomain.freeyourgadget.gadgetbridge.entities.DaoSession
import nodomain.freeyourgadget.gadgetbridge.entities.UltrahumanActivitySample
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice
import nodomain.freeyourgadget.gadgetbridge.model.ActivityKind
import nodomain.freeyourgadget.gadgetbridge.model.SleepSession
import nodomain.freeyourgadget.gadgetbridge.model.SleepStage
import nodomain.freeyourgadget.gadgetbridge.util.sleep.EstimatedSleepSession
import nodomain.freeyourgadget.gadgetbridge.util.sleep.EstimatedStage
import nodomain.freeyourgadget.gadgetbridge.util.sleep.SleepMinute
import nodomain.freeyourgadget.gadgetbridge.util.sleep.SleepMinuteKind
import java.time.Instant

/**
 * The sleep of the ring, estimated from its stored records. The ring does not classify sleep itself.
 *
 * The estimate runs Gadgetbridge's `SleepStageEstimator` (made for watches that give one sample per minute) on the
 * activity records of the ring and is computed on demand: nothing of it is stored, so the same records always give the
 * same nights and a change of the rules also applies to the nights already synced. [toMinutes] turns the records, one
 * about every 6 minutes, into minutes for the estimator, and [UltrahumanSleepNights] decides which of its blocks are
 * one night.
 *
 * The estimator keeps its default settings (the limits of a night are applied afterwards by [UltrahumanSleepNights], with
 * the same values). The one number chosen for the ring is [INTENSITY_TO_MOVEMENT]: it was set on a single night compared
 * with the sleep chart of the official app and then frozen. Later nights were only used to check the result, nothing was
 * tuned to make them agree. The rules that treat a record as awake or not worn come from what the ring was observed to
 * write, not from fitting.
 */
class UltrahumanEstimatedSleepSessionProvider(
    private val device: GBDevice,
    private val session: DaoSession,
) : SleepSessionProvider {
    /**
     * The nights that start in `[tsFrom, tsTo)`, in full even when they end after [tsTo] (the contract of
     * [SleepSessionProvider]). The estimator needs more records than the range: a night that starts before it must be
     * recognised as such and left out, not cut at the range start, and a night that starts at the end of the range must
     * be seen to its end. So the records of a window around the range are estimated and the nights are then filtered by
     * their onset.
     */
    override fun getSleepSessions(tsFrom: Int, tsTo: Int): List<SleepSession> {
        val from = tsFrom - LOOK_BACK_SECONDS
        val to = tsTo + LOOK_AHEAD_SECONDS
        val samples = UltrahumanActivitySampleProvider(device, session).getDeviceSamples(from, to)
        // the ring gives the temperature of a record the timestamp of its activity
        val temperatures = GenericTemperatureSampleProvider(device, session)
            .getAllSamples(from * 1000L, to * 1000L)
            .associate { (it.timestamp / 1000L).toInt() to it.temperature }

        return estimate(samples, temperatures)
            .filter { it.onset.epochSecond in tsFrom..<tsTo }
            .map { estimate ->
                SleepSession(estimate.stages.map {
                    SleepStage(toActivityKind(it.stage), it.start.toEpochMilli(), it.end.toEpochMilli())
                })
            }
    }

    companion object {
        /** Records read before the range, as context for a night that began before it. */
        private const val LOOK_BACK_SECONDS: Int = 12 * 60 * 60

        /** Records read after the range, so that a night starting in it is complete (a session is at most a day long). */
        private const val LOOK_AHEAD_SECONDS: Int = 24 * 60 * 60

        /**
         * Divisor to convert the intensity of a record (0 to 150, where 150 is a cap reached while awake and moving) to
         * the movement of a minute, which the estimator weighs over neighbouring minutes against its `sleepThreshold`.
         * Seen on one night: 0 to 30 asleep, 90 to 150 awake. Matched against the official app's result for that night of
         * one wearer: the sleep/wake agreement per minute was 85 % at 8, 92 % at 12 and 96 % at 16, and 20 found no wake
         * at all. So 16 is the largest of the divisors tried that still finds wake minutes. It was chosen on that night
         * once and is not adjusted to other nights.
         */
        private const val INTENSITY_TO_MOVEMENT = 16f

        /**
         * A regular record with at least this many steps means the wearer is awake, whatever its intensity: nobody walks
         * asleep. Observed: records written while awake carry 20 or more steps, records written asleep none, so 10 sits
         * between the two. With [INTENSITY_TO_MOVEMENT] at 16 a short walk adds little movement, so the steps are what
         * catches getting up at night.
         */
        private const val MIN_STEPS_AWAKE = 10

        /**
         * The ring writes a record about every 6 minutes (observed 150 to 560 seconds apart). It is the span a record
         * covers when no record came shortly before it. Whether a record describes the minutes before or after its
         * timestamp is not confirmed: it is taken to cover the minutes up to its timestamp (hypothesis).
         */
        private const val RECORD_SPAN_SECONDS = 6 * 60

        /**
         * A record covers the minutes since the record before it when they are at most this far apart. Spans of 6 minutes
         * ending at records 6 minutes 48 seconds apart would leave a single empty minute between them, which the
         * estimator counts as not worn and which would cut the stages.
         */
        private const val MAX_BRIDGED_GAP_SECONDS = 10 * 60

        private const val SECONDS_PER_MINUTE = 60L

        /** The heart rates of the ring that are readings; the other values the ring writes (0, 255) mean no reading. */
        private val VALID_HEART_RATES = 1..254

        /**
         * The nights in the stored [samples]. [temperatures] are the ring's temperatures in °C by the timestamp of their
         * record, in seconds; a record without one is taken as worn.
         */
        @JvmStatic
        fun estimate(
            samples: List<UltrahumanActivitySample>,
            temperatures: Map<Int, Float> = emptyMap(),
        ): List<EstimatedSleepSession> = UltrahumanSleepNights.estimate(toMinutes(samples, temperatures))

        /**
         * The estimator's minutes for the stored [samples], in time order.
         *
         * The ring writes one record about every 6 minutes and the estimator works on minutes. A record covers
         * the minutes since the record before it when those are at most 10 minutes apart, so the minutes follow each
         * other without a hole. After a longer gap, or as the first record, it covers the 6 minutes that end at its
         * timestamp, and the minutes in between stay empty, which the estimator counts as not worn.
         *
         * The minutes of a regular record are not measurable when the ring lay still off the finger (see
         * [UltrahumanWear.isOffFinger]), awake when it carries steps, otherwise raw movement and heart rate. The
         * records of a heart rate burst (type 4, every 2 seconds with only a heart rate) are skipped altogether: they
         * add no minutes, and they are not the record before the next one. Otherwise their still minutes would
         * pass as deep sleep, and the next regular record would cover only the minutes since the burst.
         */
        @JvmStatic
        fun toMinutes(
            samples: List<UltrahumanActivitySample>,
            temperatures: Map<Int, Float> = emptyMap(),
        ): List<SleepMinute> {
            // by minute, so that a second record in the same minute replaces the first
            val minutes = LinkedHashMap<Long, SleepMinute>()
            var previousTimestamp: Int? = null
            for (sample in samples.sortedBy { it.timestamp }) {
                if (sample.rawKind == UltrahumanActivitySampleProvider.TYPE_HEART_RATE_BURST) continue

                // the minutes after the record before it up to this one, else the span that ends here
                val last = sample.timestamp / SECONDS_PER_MINUTE
                val since = previousTimestamp?.takeIf { sample.timestamp - it <= MAX_BRIDGED_GAP_SECONDS }
                    ?: (sample.timestamp - RECORD_SPAN_SECONDS)
                // never empty: a record in the same minute as the one before it still gives its own minute
                val first = minOf(since / SECONDS_PER_MINUTE + 1, last)
                for (minute in first..last) {
                    minutes[minute] = toMinute(Instant.ofEpochSecond(minute * SECONDS_PER_MINUTE), sample, temperatures[sample.timestamp])
                }
                previousTimestamp = sample.timestamp
            }
            return minutes.values.toList()
        }

        private fun toMinute(time: Instant, sample: UltrahumanActivitySample, temperature: Float?): SleepMinute = when (sample.rawKind) {
            UltrahumanActivitySampleProvider.TYPE_REGULAR -> when {
                // A ring lying still on a dock that does not charge keeps writing regular records with a heart rate and no
                // movement. That looks like deep sleep, but there is nothing to estimate from.
                UltrahumanWear.isOffFinger(sample.rawKind, sample.rawIntensity, sample.steps, temperature) ->
                    SleepMinute(time, SleepMinuteKind.UNMEASURABLE)
                sample.steps >= MIN_STEPS_AWAKE -> SleepMinute(time, SleepMinuteKind.AWAKE)
                else -> SleepMinute(
                    time,
                    SleepMinuteKind.RAW,
                    sample.rawIntensity / INTENSITY_TO_MOVEMENT,
                    sample.heartRate.takeIf { it in VALID_HEART_RATES }?.toFloat()
                )
            }
            // The wearer started a workout or breathing session on the ring, so is awake.
            UltrahumanActivitySampleProvider.TYPE_BREATHWORK,
            UltrahumanActivitySampleProvider.TYPE_EXERCISE -> SleepMinute(time, SleepMinuteKind.AWAKE)
            // UltrahumanActivitySampleProvider.TYPE_NOT_WORN, everything from TYPE_NOT_WORN_FROM, and every type that
            // is not known yet: without a finger or an understood record there is nothing to estimate from.
            else -> SleepMinute(time, SleepMinuteKind.UNMEASURABLE)
        }

        // UNKNOWN is a stretch inside a night without a measurement (ring off or no record), shown as sleep without a stage
        private fun toActivityKind(stage: EstimatedStage): ActivityKind = when (stage) {
            EstimatedStage.AWAKE -> ActivityKind.AWAKE_SLEEP
            EstimatedStage.LIGHT -> ActivityKind.LIGHT_SLEEP
            EstimatedStage.DEEP -> ActivityKind.DEEP_SLEEP
            EstimatedStage.REM -> ActivityKind.REM_SLEEP
            EstimatedStage.UNKNOWN -> ActivityKind.SLEEP_ANY
        }
    }
}
