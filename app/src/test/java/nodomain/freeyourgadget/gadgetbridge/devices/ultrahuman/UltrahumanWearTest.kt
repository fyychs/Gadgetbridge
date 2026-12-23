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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UltrahumanWearTest {
    private val regular = UltrahumanActivitySampleProvider.TYPE_REGULAR

    @Test
    fun aStillRegularRecordAtRoomTemperatureIsOffTheFinger() {
        assertTrue(UltrahumanWear.isOffFinger(regular, 0, 0, 21.5f))
    }

    @Test
    fun theLimitItselfCountsAsWorn() {
        assertTrue(UltrahumanWear.isOffFinger(regular, 0, 0, 27.9f))
        assertFalse(UltrahumanWear.isOffFinger(regular, 0, 0, UltrahumanWear.NOT_WORN_BELOW_CELSIUS))
    }

    @Test
    fun aStillRecordOnAWarmFingerIsWorn() {
        assertFalse(UltrahumanWear.isOffFinger(regular, 0, 0, 34f))
    }

    @Test
    fun aColdRecordWithMovementIsWorn() {
        // cold hands outside
        assertFalse(UltrahumanWear.isOffFinger(regular, 40, 0, 15f))
        assertFalse(UltrahumanWear.isOffFinger(regular, 0, 12, 15f))
    }

    @Test
    fun withoutATemperatureNothingIsDecided() {
        assertFalse(UltrahumanWear.isOffFinger(regular, 0, 0, null))
    }

    @Test
    fun otherTypesKeepTheirMeaning() {
        listOf(
            UltrahumanActivitySampleProvider.TYPE_HEART_RATE_BURST,
            UltrahumanActivitySampleProvider.TYPE_BREATHWORK,
            UltrahumanActivitySampleProvider.TYPE_EXERCISE,
            UltrahumanActivitySampleProvider.TYPE_NOT_WORN,
        ).forEach { assertFalse("type $it", UltrahumanWear.isOffFinger(it, 0, 0, 21.5f)) }
    }

    @Test
    fun stillMeansNoIntensityAndNoSteps() {
        assertTrue(UltrahumanWear.isStill(0, 0))
        assertFalse(UltrahumanWear.isStill(1, 0))
        assertFalse(UltrahumanWear.isStill(0, 1))
    }
}
