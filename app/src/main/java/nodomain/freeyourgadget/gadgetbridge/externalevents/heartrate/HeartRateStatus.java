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
package nodomain.freeyourgadget.gadgetbridge.externalevents.heartrate;

/**
 * The status of the answer to a heart rate query. The name of the constant is the value of the status extra, so the names
 * are part of the contract with the other apps and must not change.
 */
public enum HeartRateStatus {
    /// a new reading of the device
    OK,
    /// no new reading, this is the latest stored value
    RECORDED,
    /// the device is not connected, the latest stored value is attached if there is one
    NOT_CONNECTED,
    /// the device does something else, the latest stored value is attached if there is one (the device support decides
    /// when it is busy, for the ring a heart scan or a breathing session)
    BUSY,
    /// no new reading and nothing stored
    NO_DATA,
    /// the user did not allow it, the answer holds no health data
    DISABLED
}
