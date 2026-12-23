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
 * Whether a query for the heart rate or for the devices is looked at, and who asked. It is the first check of a query,
 * before any switch or device is looked at, and a query that is not accepted gets no answer at all. Pure Java without any
 * Android dependency.
 */
public final class HeartRateRequestRules {
    private HeartRateRequestRules() {
    }

    public enum Request {
        /// the query is answered
        ACCEPT,
        /// there is no PendingIntent to answer to
        NO_REPLY,
        /// the PendingIntent doesn't tell who made it (no uid), so it can't be told if it is Gadgetbridge's own
        UNKNOWN_CREATOR,
        /// the PendingIntent was made by Gadgetbridge itself, which never asks for the heart rate this way
        OWN_UID
    }

    /**
     * The creator is told apart by its uid: since Android 11 the package of a PendingIntent is often {@code null} for an
     * app that Gadgetbridge may not see, but the uid is always there.
     *
     * @param hasReply   the query has a PendingIntent
     * @param creatorUid the uid of the app that created that PendingIntent, negative if it is not known
     * @param ownUid     the uid of Gadgetbridge
     */
    @NonNull
    public static Request check(final boolean hasReply, final int creatorUid, final int ownUid) {
        if (!hasReply) {
            return Request.NO_REPLY;
        }
        if (creatorUid < 0) {
            return Request.UNKNOWN_CREATOR;
        }
        if (creatorUid == ownUid) {
            return Request.OWN_UID;
        }
        return Request.ACCEPT;
    }

    /// @return the package of the app that asked for the log and the settings, {@code "uid <n>"} if the package is not visible
    @NonNull
    public static String describeAsker(@Nullable final String creatorPackage, final int creatorUid) {
        if (creatorPackage == null || creatorPackage.isEmpty()) {
            return "uid " + creatorUid;
        }
        return creatorPackage;
    }
}
