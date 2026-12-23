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
package nodomain.freeyourgadget.gadgetbridge.service.devices.ultrahuman;

import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.HEART_RATE_MAX;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.HEART_RATE_MIN;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.MODE_BREATHING;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.MODE_EXERCISE;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import nodomain.freeyourgadget.gadgetbridge.externalevents.heartrate.HeartRateStatus;

/**
 * What the ring does for a heart rate query that the Intent API handed over: the live part of the decisions. Which device
 * answers, whether the user allowed it and the answer with the stored value are decided by the core, see
 * {@code nodomain.freeyourgadget.gadgetbridge.externalevents.heartrate}. Pure Java without any Android dependency, the glue is
 * {@link UltrahumanHeartRateQueries}.
 */
final class UltrahumanHeartRateRules {
    private UltrahumanHeartRateRules() {
    }

    enum Plan {
        /// the connection is gone since the core looked
        NOT_CONNECTED,
        /// a heart scan or the breathing mode needs the ring
        BUSY,
        /// no reading is wanted: the answer is the latest stored value
        STORED,
        /// the ring already streams its heart rate (the exercise mode): wait for its next value and leave the mode as it is
        JOIN,
        /// start the heart rate of the exercise mode, take its first value and stop it again
        START
    }

    /**
     * @param ready            the ring is connected and initialized
     * @param heartScanRunning a heart scan of Gadgetbridge runs
     * @param mode             the mode of the ring, one of the {@code MODE_} values or -1 if it is not known (yet)
     * @param fresh            the query wants a new reading
     */
    @NonNull
    static Plan plan(final boolean ready, final boolean heartScanRunning, final int mode, final boolean fresh) {
        if (!ready) {
            return Plan.NOT_CONNECTED;
        }
        if (heartScanRunning || mode == MODE_BREATHING) {
            return Plan.BUSY;
        }
        if (!fresh) {
            return Plan.STORED;
        }
        // the exercise mode is what the heart button of the device card starts, and the ring can't tell it from a workout
        return mode == MODE_EXERCISE ? Plan.JOIN : Plan.START;
    }

    /// @return the status of the answer for a plan that is answered at once, {@code null} for the ones that wait for a reading
    @Nullable
    static HeartRateStatus statusOf(@NonNull final Plan plan) {
        switch (plan) {
            case NOT_CONNECTED:
                return HeartRateStatus.NOT_CONNECTED;
            case BUSY:
                return HeartRateStatus.BUSY;
            case STORED:
                return HeartRateStatus.RECORDED;
            default:
                return null;
        }
    }

    /**
     * The status of the answer if no new reading came in time.
     *
     * @param startedByUs the query started the heart rate itself
     * @param mode        the mode of the ring now
     */
    @NonNull
    static HeartRateStatus statusOnTimeout(final boolean startedByUs, final int mode) {
        // the breathing mode is something else than the heart rate, and so is an exercise mode that the query only joined
        // and that gave no value: the ring is used by something else
        if (mode == MODE_BREATHING || (!startedByUs && mode == MODE_EXERCISE)) {
            return HeartRateStatus.BUSY;
        }
        return HeartRateStatus.RECORDED;
    }

    /// @return {@code true} if the value is a reading: the ring sends 0 or 255 if it has none
    static boolean isHeartRate(final int value) {
        return value >= HEART_RATE_MIN && value <= HEART_RATE_MAX;
    }
}
