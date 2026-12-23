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

import androidx.annotation.Nullable;

/// What is done for a heart rate query once the device is chosen. Pure Java without any Android dependency.
public enum HeartRatePlan {
    /// the user did not allow it: the answer is the status and nothing else
    DISABLED(HeartRateStatus.DISABLED),
    /// the answer is the status and the latest stored value, if there is one
    NOT_CONNECTED(HeartRateStatus.NOT_CONNECTED),
    /// no reading is possible or wanted: the answer is the latest stored value
    STORED(HeartRateStatus.RECORDED),
    /// the device support takes a new reading and answers itself
    LIVE(null);

    /// the status of the answer for a plan that is answered at once, {@code null} for the one that waits for a reading
    @Nullable
    public final HeartRateStatus status;

    HeartRatePlan(@Nullable final HeartRateStatus status) {
        this.status = status;
    }

    /**
     * The checks are in this order on purpose: the switch comes first, so a device that the user did not allow gives out
     * no health data, not even its stored value. A new reading is taken only if the query wants one, the device support can
     * take one and the device is connected; in every other case the stored value is the answer.
     *
     * @param allowed           the switch of the device that lets other apps read its heart rate
     * @param connected         the device is connected and initialized
     * @param fresh             the query wants a new reading
     * @param supportsLiveQuery the coordinator says that the device support can take a new reading
     */
    public static HeartRatePlan of(final boolean allowed, final boolean connected, final boolean fresh,
                                   final boolean supportsLiveQuery) {
        if (!allowed) {
            return DISABLED;
        }
        if (!connected) {
            return NOT_CONNECTED;
        }
        return fresh && supportsLiveQuery ? LIVE : STORED;
    }
}
