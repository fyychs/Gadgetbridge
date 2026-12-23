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

import nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanSyntheticRecords.record
import nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.samples.UltrahumanActivitySampleProvider
import nodomain.freeyourgadget.gadgetbridge.model.ActivityKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The raw kinds of the samples of the ring. */
class UltrahumanActivitySampleProviderTest {
    private val provider = UltrahumanActivitySampleProvider(null, null)

    private val sleepKinds = listOf(
        ActivityKind.LIGHT_SLEEP,
        ActivityKind.DEEP_SLEEP,
        ActivityKind.REM_SLEEP,
        ActivityKind.AWAKE_SLEEP,
        ActivityKind.SLEEP_ANY,
    )

    @Test
    fun theEstimatedSleepKindsSurviveARoundTrip() {
        for (kind in sleepKinds) {
            assertEquals(kind, provider.normalizeType(provider.toRawActivityKind(kind)))
            assertEquals(kind, UltrahumanActivitySampleProvider.normalizeTypeStatic(provider.toRawActivityKind(kind)))
        }
    }

    @Test
    fun theEstimatedSleepKindsAreDistinct() {
        assertEquals(sleepKinds.size, sleepKinds.map { provider.toRawActivityKind(it) }.toSet().size)
    }

    @Test
    fun theEstimatedSleepKindsCannotBeATypeOfTheRing() {
        // the ring writes the type as one byte
        for (kind in sleepKinds) {
            assertTrue(kind.name, provider.toRawActivityKind(kind) > 255)
        }
    }

    @Test
    fun noTypeOfTheRingIsASleepKind() {
        for (type in 0..255) {
            assertTrue("type $type", provider.normalizeType(type) !in sleepKinds)
        }
    }

    @Test
    fun aSampleWithAnEstimatedKindReportsIt() {
        val sample = record(1, rawKind = provider.toRawActivityKind(ActivityKind.DEEP_SLEEP))

        assertEquals(ActivityKind.DEEP_SLEEP, sample.kind)
    }

    @Test
    fun theTypesOfTheRingKeepTheirKinds() {
        assertEquals(ActivityKind.UNKNOWN, provider.normalizeType(UltrahumanActivitySampleProvider.TYPE_REGULAR))
        assertEquals(ActivityKind.UNKNOWN, provider.normalizeType(UltrahumanActivitySampleProvider.TYPE_HEART_RATE_BURST))
        assertEquals(ActivityKind.EXERCISE, provider.normalizeType(5))
        assertEquals(ActivityKind.BREATHWORK, provider.normalizeType(6))
        assertEquals(ActivityKind.UNKNOWN, provider.normalizeType(UltrahumanActivitySampleProvider.TYPE_NOT_WORN))
        assertEquals(ActivityKind.NOT_WORN, provider.normalizeType(100))
        assertEquals(ActivityKind.NOT_WORN, provider.normalizeType(255))

        assertEquals(1, provider.toRawActivityKind(ActivityKind.UNKNOWN))
        assertEquals(6, provider.toRawActivityKind(ActivityKind.BREATHWORK))
        assertEquals(5, provider.toRawActivityKind(ActivityKind.EXERCISE))
        assertEquals(100, provider.toRawActivityKind(ActivityKind.NOT_WORN))
        assertNotEquals(provider.toRawActivityKind(ActivityKind.LIGHT_SLEEP), provider.toRawActivityKind(ActivityKind.NOT_WORN))
    }
}
