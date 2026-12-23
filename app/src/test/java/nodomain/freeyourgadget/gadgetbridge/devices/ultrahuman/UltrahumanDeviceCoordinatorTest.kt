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

import io.mockk.mockk
import nodomain.freeyourgadget.gadgetbridge.devices.MockCoordinatorDependencies
import nodomain.freeyourgadget.gadgetbridge.entities.DaoSession
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice
import nodomain.freeyourgadget.gadgetbridge.model.DeviceType
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class UltrahumanDeviceCoordinatorTest {
    @get:Rule
    val coordinatorDependencies = MockCoordinatorDependencies()

    private val device = GBDevice("00:00:00:00:00:03", "Test", null, null, DeviceType.ULTRAHUMAN_RING_AIR)

    @Test
    fun theRingHasSleepThatIsEstimatedFromItsRecords() {
        val coordinator = UltrahumanDeviceCoordinator()

        assertTrue(coordinator.supportsSleepMeasurement(device))
        assertTrue(coordinator.getSleepSessionProvider(device, mockk<DaoSession>()) is UltrahumanEstimatedSleepSessionProvider)
    }
}
