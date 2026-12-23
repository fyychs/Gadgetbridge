/*  Copyright (C) 2025  Thomas Kuehne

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
package nodomain.freeyourgadget.gadgetbridge.service.devices.ultrahuman

import android.bluetooth.BluetoothGattCharacteristic
import nodomain.freeyourgadget.gadgetbridge.service.btle.actions.ConditionalWriteAction
import nodomain.freeyourgadget.gadgetbridge.util.DateTimeUtils
import java.util.TimeZone

/**
 * Calculate date/time on the fly to avoid setting an outdated value.
 * The firmware revision is also looked up on the fly because it is only read from the
 * Device Information service while the connection is being initialized.
 *
 * The form of the command depends on that firmware: from 02.01 on it carries the UTC offset, before that only the
 * time, see [UltrahumanCommands.setTime]. The ring answers by echoing what it was set to.
 */
class UltrahumanWriteTime(
    characteristic: BluetoothGattCharacteristic,
    private val firmwareRevision: () -> String?
) : ConditionalWriteAction(characteristic) {
    override fun checkCondition(): ByteArray {
        val epoc: Long = DateTimeUtils.getEpochSeconds()
        // total offset including DST, in seconds. Whether the ring wants DST signaled otherwise is not known, see
        // UltrahumanCommands.setTimeExtended.
        val utcOffset: Int = TimeZone.getDefault().getOffset(epoc * 1000L) / 1000

        return UltrahumanCommands.setTime(epoc, utcOffset, firmwareRevision())
    }
}
