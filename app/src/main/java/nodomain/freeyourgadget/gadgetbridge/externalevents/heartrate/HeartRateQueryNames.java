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

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * The names of the extras of a heart rate query and of its answer. Everything that decides and answers is the same for
 * every set of names, which is why a device support is only told which one to use.
 * <p>
 * {@link #CORE} is the contract of {@code command.HEART_RATE_QUERY}. {@link #LEGACY_ULTRAHUMAN} is the contract of the
 * heart rate query of the Ultrahuman support, which other apps already use.
 */
public enum HeartRateQueryNames {
    // query: reply, fresh, device; answer: status, heartRate, timestamp, source, device
    CORE(
            "reply", "fresh", "device",
            "status", "heartRate", "timestamp", "source", "device"),

    // The names of the alias action, see IntentApiReceiver#COMMAND_LEGACY_ULTRAHUMAN_HEART_RATE_QUERY. Other apps use them
    // as they are, so they never change. The query names the device in "address", and the answer has no extra for the
    // device (the last argument is null). It can be dropped with the alias.
    LEGACY_ULTRAHUMAN(
            "nodomain.freeyourgadget.gadgetbridge.ultrahuman.extra.REPLY",
            "nodomain.freeyourgadget.gadgetbridge.ultrahuman.extra.FRESH",
            "address",
            "nodomain.freeyourgadget.gadgetbridge.ultrahuman.extra.STATUS",
            "nodomain.freeyourgadget.gadgetbridge.ultrahuman.extra.HEART_RATE",
            "nodomain.freeyourgadget.gadgetbridge.ultrahuman.extra.TIMESTAMP",
            "nodomain.freeyourgadget.gadgetbridge.ultrahuman.extra.SOURCE",
            null);

    // of the query
    /// the PendingIntent that the asking app created, the answer goes only through it
    @NonNull
    public final String reply;
    /// boolean, {@code true} (the default) asks for a new reading, {@code false} only for the latest stored value
    @NonNull
    public final String fresh;
    /// String, the address of the device that is asked, any device that may be read if it is missing
    @NonNull
    public final String address;

    // of the answer
    /// String, the name of a {@link HeartRateStatus}
    @NonNull
    public final String status;
    /// int, beats per minute, missing if there is no value
    @NonNull
    public final String heartRate;
    /// long, milliseconds since the epoch of the value in {@link #heartRate}
    @NonNull
    public final String timestamp;
    /// String, {@link HeartRateReply#SOURCE_LIVE} or {@link HeartRateReply#SOURCE_RECORD}
    @NonNull
    public final String source;
    /// String, the address of the device that answered, {@code null} if this set of names has no such extra
    @Nullable
    public final String device;

    HeartRateQueryNames(@NonNull final String reply, @NonNull final String fresh, @NonNull final String address,
                        @NonNull final String status, @NonNull final String heartRate, @NonNull final String timestamp,
                        @NonNull final String source, @Nullable final String device) {
        this.reply = reply;
        this.fresh = fresh;
        this.address = address;
        this.status = status;
        this.heartRate = heartRate;
        this.timestamp = timestamp;
        this.source = source;
        this.device = device;
    }

    /// @return the names of the given {@code name()}, {@link #CORE} for anything else
    @NonNull
    public static HeartRateQueryNames fromName(@Nullable final String name) {
        for (final HeartRateQueryNames names : values()) {
            if (names.name().equals(name)) {
                return names;
            }
        }
        return CORE;
    }
}
