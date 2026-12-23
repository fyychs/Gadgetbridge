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
package nodomain.freeyourgadget.gadgetbridge.widgets.impl

import org.junit.Assert.assertEquals
import org.junit.Test

class TodayWidgetSampleEndsTest {
    /** An invented time. */
    private val start = 1_900_000_000

    @Test
    fun aSampleEveryMinuteCoversItsMinuteAsBefore() {
        val timestamps = List(3) { start + it * 60 }

        assertEquals(listOf(start + 60L, start + 120L, start + 180L), TodayWidget.sampleEnds(timestamps))
    }

    @Test
    fun aSampleEverySixMinutesCoversTheTimeUpToTheNext() {
        val timestamps = listOf(start, start + 360, start + 700)

        assertEquals(listOf(start + 360L, start + 700L, start + 760L), TodayWidget.sampleEnds(timestamps))
    }

    @Test
    fun aGapOfMoreThanTenMinutesStaysAGap() {
        val timestamps = listOf(start, start + 601)

        assertEquals(listOf(start + 60L, start + 661L), TodayWidget.sampleEnds(timestamps))
    }

    @Test
    fun samplesSecondsApartCoverAMinuteEach() {
        val timestamps = listOf(start, start + 2, start + 4)

        assertEquals(listOf(start + 60L, start + 62L, start + 64L), TodayWidget.sampleEnds(timestamps))
    }
}
