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

import java.util.List;

/**
 * Which device answers a heart rate query. There is exactly one answer per query, or none: the asking app may have created
 * its PendingIntent with FLAG_ONE_SHOT, and a refusal of one device would then use it up before another device answers with
 * a value. So the choice is made once, here, and not by every device. Pure Java without any Android dependency.
 */
public final class HeartRateDeviceChoice {
    private HeartRateDeviceChoice() {
    }

    /// A device that is known to Gadgetbridge, with what the choice needs to know about it
    public static final class Candidate {
        @NonNull
        public final String address;
        /// the coordinator says that the device measures a heart rate
        public final boolean supportsHeartRate;
        /// the switch of the device that lets other apps read its heart rate
        public final boolean allowed;
        /// the device is connected and initialized
        public final boolean connected;

        public Candidate(@NonNull final String address, final boolean supportsHeartRate, final boolean allowed,
                         final boolean connected) {
            this.address = address;
            this.supportsHeartRate = supportsHeartRate;
            this.allowed = allowed;
            this.connected = connected;
        }
    }

    public enum Kind {
        /// the user did not allow it: the answer is DISABLED and tells no device
        DISABLED,
        /// the query names a device that is not known or has no heart rate: no answer, as it is no query for this app
        IGNORE,
        /// the device answers
        DEVICE
    }

    public static final class Choice {
        @NonNull
        public final Kind kind;
        /// the device that answers, only for {@link Kind#DEVICE}
        @Nullable
        public final Candidate device;

        private Choice(@NonNull final Kind kind, @Nullable final Candidate device) {
            this.kind = kind;
            this.device = device;
        }
    }

    /**
     * With an address, the named device answers, also if the user did not allow it: the plan then refuses it and tells the
     * device in the answer, and the attempt shows in its settings. An address that no device with a heart rate has gets no
     * answer. Without an address the query goes to a device that the user allowed, a connected one first and else the first
     * allowed one in the device list, and to none if no device is allowed.
     *
     * @param globalAllowed the switch of the Intent API that lets other apps ask for the heart rate at all
     * @param address       the device that the query names, {@code null} or empty if it names none
     * @param known         all devices that Gadgetbridge knows, in the order of the device list
     */
    @NonNull
    public static Choice choose(final boolean globalAllowed, @Nullable final String address,
                                @NonNull final List<Candidate> known) {
        if (!globalAllowed) {
            return new Choice(Kind.DISABLED, null);
        }

        if (address != null && !address.isEmpty()) {
            for (final Candidate candidate : known) {
                // the sender decides the case of the address, and a Bluetooth address means the same in either
                if (candidate.address.equalsIgnoreCase(address)) {
                    return candidate.supportsHeartRate ? new Choice(Kind.DEVICE, candidate) : new Choice(Kind.IGNORE, null);
                }
            }
            return new Choice(Kind.IGNORE, null);
        }

        // a query for any device goes to the device that the user allowed, and of those to a connected one
        Candidate firstAllowed = null;
        for (final Candidate candidate : known) {
            if (!candidate.supportsHeartRate || !candidate.allowed) {
                continue;
            }
            if (candidate.connected) {
                return new Choice(Kind.DEVICE, candidate);
            }
            if (firstAllowed == null) {
                firstAllowed = candidate;
            }
        }
        return firstAllowed == null ? new Choice(Kind.DISABLED, null) : new Choice(Kind.DEVICE, firstAllowed);
    }
}
