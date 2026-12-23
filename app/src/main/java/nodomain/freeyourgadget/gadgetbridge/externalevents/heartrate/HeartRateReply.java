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

import android.content.Intent;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The answer to a heart rate query: a status, the value if there is one and the device that answered. {@link #writeTo}
 * puts it into the fill-in intent that goes out with the PendingIntent of the asking app, so the intent holds the extras
 * and nothing else: no action, package or component of ours that the PendingIntent could be redirected to.
 */
public final class HeartRateReply {
    /// {@link Value#live} is {@code true}: a reading of the device just now
    public static final String SOURCE_LIVE = "live";
    /// {@link Value#live} is {@code false}: a value from the database
    public static final String SOURCE_RECORD = "record";

    /// A heart rate with the time it is from
    public static final class Value {
        public final int heartRate;
        /// milliseconds since the epoch
        public final long timeMillis;
        /// {@code true} for a reading of the device just now, {@code false} for a stored value
        public final boolean live;

        public Value(final int heartRate, final long timeMillis, final boolean live) {
            this.heartRate = heartRate;
            this.timeMillis = timeMillis;
            this.live = live;
        }
    }

    @NonNull
    public final HeartRateStatus status;
    @Nullable
    public final Value value;
    /// the address of the device that answered, {@code null} if no device was chosen
    @Nullable
    public final String device;

    public HeartRateReply(@NonNull final HeartRateStatus status, @Nullable final Value value, @Nullable final String device) {
        this.status = status;
        this.value = value;
        this.device = device;
    }

    /**
     * The answer for a status that comes with the latest stored value, if there is one.
     *
     * @param status one of the statuses but OK
     * @param stored the latest stored value of the device, {@code null} if there is none
     * @param device the address of the device that answers
     */
    @NonNull
    public static HeartRateReply withStored(@NonNull final HeartRateStatus status, @Nullable final Value stored,
                                            @Nullable final String device) {
        if (status == HeartRateStatus.DISABLED) {
            // no health data if the user did not allow it
            return new HeartRateReply(status, null, device);
        }
        // RECORDED promises a stored value: with none attached the app is told that there is no data
        if (status == HeartRateStatus.RECORDED && stored == null) {
            return new HeartRateReply(HeartRateStatus.NO_DATA, null, device);
        }
        return new HeartRateReply(status, stored, device);
    }

    /// Puts the answer into an intent that holds nothing else yet, only the extras are set
    public void writeTo(@NonNull final Intent fillIn, @NonNull final HeartRateQueryNames names) {
        fillIn.putExtra(names.status, status.name());
        if (value != null) {
            fillIn.putExtra(names.heartRate, value.heartRate);
            fillIn.putExtra(names.timestamp, value.timeMillis);
            fillIn.putExtra(names.source, value.live ? SOURCE_LIVE : SOURCE_RECORD);
        }
        if (device != null && names.device != null) {
            fillIn.putExtra(names.device, device);
        }
    }
}
