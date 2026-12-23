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

/**
 * Whether the ring was on a finger when it wrote a record.
 *
 * The ring marks records without finger contact or while charging by their type. Lying still on its dock without
 * charging it does not: it keeps writing regular records, with a heart rate that it reads from the dock. Those records
 * have no movement and the temperature of the room.
 */
object UltrahumanWear {
    /**
     * A regular record without movement that is colder than this, in °C, was not written on a finger.
     *
     * Seen on one ring over a week: lying still off the finger at 20 to 27.6 °C (a dock in a room, a warm room before
     * first use), still on a sleeping finger from 30.9 °C up, and below 30 °C on a finger only while moving (cold hands
     * outside). The value keeps about 3 °C to the sleeping finger, so a cool bedroom does not cut a night; a ring lying
     * in a room warmer than this is not recognised. It is fixed, not matched to any night.
     */
    const val NOT_WORN_BELOW_CELSIUS = 28f

    /**
     * The record carries no movement: no intensity and no steps. SpO2 is only taken from such records, as movement spoils
     * the optical reading.
     */
    @JvmStatic
    fun isStill(intensity: Int, steps: Int): Boolean = intensity == 0 && steps == 0

    /**
     * The record was written off the finger although its type is regular: it is still and colder than
     * [NOT_WORN_BELOW_CELSIUS]. Without a temperature nothing is decided, and the other types keep their own meaning.
     */
    @JvmStatic
    fun isOffFinger(recordType: Int, intensity: Int, steps: Int, temperature: Float?): Boolean =
        recordType == UltrahumanActivitySampleProvider.TYPE_REGULAR &&
            isStill(intensity, steps) &&
            temperature != null &&
            temperature < NOT_WORN_BELOW_CELSIUS
}
