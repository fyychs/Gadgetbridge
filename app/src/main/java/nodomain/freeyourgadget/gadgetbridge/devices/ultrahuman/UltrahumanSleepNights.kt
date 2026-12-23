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

import nodomain.freeyourgadget.gadgetbridge.util.sleep.EstimatedSleepSession
import nodomain.freeyourgadget.gadgetbridge.util.sleep.EstimatedStage
import nodomain.freeyourgadget.gadgetbridge.util.sleep.EstimatedStageSpan
import nodomain.freeyourgadget.gadgetbridge.util.sleep.SleepEstimatorConfig
import nodomain.freeyourgadget.gadgetbridge.util.sleep.SleepMinute
import nodomain.freeyourgadget.gadgetbridge.util.sleep.SleepMinuteKind
import nodomain.freeyourgadget.gadgetbridge.util.sleep.SleepStageEstimator
import java.time.Duration
import java.time.Instant

/**
 * The nights in the estimator's sleep blocks.
 *
 * The estimator ends a night after 45 minutes without sleep and drops every block that is shorter than a night (3 hours
 * with 2.5 hours of sleep). Whoever is awake for an hour in the early morning and then sleeps two more hours loses those
 * two hours. Here two neighbouring blocks belong to the same night when the pause between them is shorter than the sleep
 * in each of them: who sleeps longer than they were awake has not ended the night, while a short calm spell long before
 * or after a night stays outside. The joined night must still meet the estimator's limits of a night. No limit of its
 * own is added: the rule compares the pause with the sleep around it.
 */
internal object UltrahumanSleepNights {
    /** The estimator's own limits of a night (defaults: a window of 180 minutes with 150 minutes of sleep). */
    private val NIGHT = SleepEstimatorConfig()

    /**
     * Every block between long breaks, before the limits of a night are applied. The estimator drops the short blocks
     * itself, so it is asked for all of them and [isNight] applies the same limits after the blocks are joined.
     */
    private val ALL_BLOCKS = NIGHT.copy(minWindowMinutes = 0, minSleepMinutes = 0)

    /** The nights in [minutes] (the estimator's input, in time order), with the blocks of one night joined. */
    fun estimate(minutes: List<SleepMinute>): List<EstimatedSleepSession> =
        join(SleepStageEstimator.estimateAll(minutes, ALL_BLOCKS), minutes)

    /**
     * The nights among [blocks] (in time order). [minutes] are the estimator's input: the minutes of a pause without a
     * measurement are unknown, the others awake. A block that is a night alone is returned unchanged.
     */
    fun join(blocks: List<EstimatedSleepSession>, minutes: List<SleepMinute>): List<EstimatedSleepSession> {
        val groups = mutableListOf<MutableList<EstimatedSleepSession>>()
        for (block in blocks) {
            val previous = groups.lastOrNull()?.last()
            // the pause is compared with the sleep of the two blocks around it, so it needs no limit of its own
            if (previous != null && minutesBetween(previous.end, block.onset) < minOf(previous.sleepMinutes, block.sleepMinutes)) {
                groups.last().add(block)
            } else {
                groups.add(mutableListOf(block))
            }
        }
        // the minute slots with a measurement; a slot missing from the input counts as not measured
        val measured = minutes.filter { it.kind != SleepMinuteKind.UNMEASURABLE }.mapTo(HashSet()) { it.time.epochSecond / 60 }
        return groups.filter(::isNight).map { if (it.size == 1) it.first() else joined(it, measured) }
    }

    /** The joined blocks meet the estimator's limits of a night: the whole window, and the sleep without the pauses. */
    private fun isNight(group: List<EstimatedSleepSession>): Boolean =
        minutesBetween(group.first().onset, group.last().end) >= NIGHT.minWindowMinutes &&
                group.sumOf { it.sleepMinutes } >= NIGHT.minSleepMinutes

    /**
     * One night from the [group] of blocks. The measured minutes of each pause are awake time, the others unknown
     * time; the stages of the night are those of the blocks with the awake spans of the pauses between them.
     */
    private fun joined(group: List<EstimatedSleepSession>, measured: Set<Long>): EstimatedSleepSession {
        val stages = mutableListOf<EstimatedStageSpan>()
        var pauseAwake = 0
        var pauseUnknown = 0
        group.forEachIndexed { index, block ->
            if (index > 0) {
                val pause = awakeSpans(group[index - 1].end, block.onset, measured)
                val awake = pause.sumOf { minutesBetween(it.start, it.end) }
                pauseAwake += awake
                pauseUnknown += minutesBetween(group[index - 1].end, block.onset) - awake
                // the unmeasured minutes of the pause get no span, so the stages have a hole there
                stages += pause
            }
            stages += block.stages
        }
        // The score thresholds belong to the staging of one block and cannot be merged. The night reports those of its
        // longest block; they are not used to draw it.
        val main = group.maxBy { it.sleepMinutes }
        return EstimatedSleepSession(
            onset = group.first().onset,
            end = group.last().end,
            inProgress = group.last().inProgress,
            stages = stages,
            sleepMinutes = group.sumOf { it.sleepMinutes },
            awakeMinutes = group.sumOf { it.awakeMinutes } + pauseAwake,
            unknownMinutes = group.sumOf { it.unknownMinutes } + pauseUnknown,
            deepThreshold = main.deepThreshold,
            remThreshold = main.remThreshold,
        )
    }

    /** The measured minutes of `[from, to)` as awake spans; the minutes without a measurement are left out. */
    private fun awakeSpans(from: Instant, to: Instant, measured: Set<Long>): List<EstimatedStageSpan> {
        val spans = mutableListOf<EstimatedStageSpan>()
        var minute = from.epochSecond / 60
        val last = to.epochSecond / 60
        while (minute < last) {
            if (minute !in measured) {
                minute++
                continue
            }
            val start = minute
            while (minute < last && minute in measured) minute++
            spans += EstimatedStageSpan(Instant.ofEpochSecond(start * 60), Instant.ofEpochSecond(minute * 60), EstimatedStage.AWAKE)
        }
        return spans
    }

    private fun minutesBetween(from: Instant, to: Instant): Int = Duration.between(from, to).toMinutes().toInt()
}
