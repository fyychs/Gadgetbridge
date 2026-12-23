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

import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.HEART_SCAN_MAX_STILL_MOTION_SECONDS;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.HEART_SCAN_STATE_ABORTED;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.HEART_SCAN_STATE_REJECTED;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.HEART_SCAN_STATE_SAVED;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.HEART_SCAN_TRIGGER_NIGHT;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.HEART_SCAN_TRIGGER_SLEEP;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.time.Instant;

/**
 * What happens to a night heart scan when its time has come and after it ended: whether it starts, is postponed or
 * skipped, and whether it is tried once more. All times are in milliseconds since the epoch.
 * Pure Java without any Android dependency.
 */
final class UltrahumanNightScanRules {
    /// the scans in a slot: the one that was planned and one retry
    static final int MAX_ATTEMPTS = 2;

    /// how long a scan waits if the ring is busy with something else, which happens once per scan
    static final long POSTPONE_MILLIS = 5 * 60_000L;
    /// how long after a failed scan the retry starts
    static final long RETRY_MILLIS = 10 * 60_000L;

    /// A scan with more seconds of movement than this is taken again. The pulse estimate takes the strongest periodic
    /// signal of the whole scan, and a moving hand disturbs it. A sleeper moves in short bursts, so 5 of the 60 seconds
    /// are not unusual but more than that suggests that the next try is quieter.
    static final int RETRY_MOTION_SECONDS = HEART_SCAN_MAX_STILL_MOTION_SECONDS;

    /// What happens when the alarm of a scan goes off
    enum Action {
        /// start the scan now
        START,
        /// try again in {@link #POSTPONE_MILLIS}
        POSTPONE,
        /// give this scan up, the next one is the one after it
        SKIP
    }

    /// A scan that is planned
    static final class Planned {
        /// what the scan is for: {@code HEART_SCAN_TRIGGER_SLEEP} for the series, {@code _NIGHT} for the time window
        @NonNull
        final String trigger;
        @NonNull
        final Instant at;
        /// the end of the slot of the scan, {@code null} if the planner doesn't know the time
        @Nullable
        final Instant slotEnd;

        Planned(@NonNull final String trigger, @NonNull final Instant at, @Nullable final Instant slotEnd) {
            this.trigger = trigger;
            this.at = at;
            this.slotEnd = slotEnd;
        }
    }

    private UltrahumanNightScanRules() {
    }

    /**
     * The scan to wait for next. The series that runs replaces the time window: its next scan is the one, and when it has
     * none left, the window goes on after the end of the series.
     *
     * @param sleep  the planner of the series that runs, {@code null} if none does
     * @param window the planner of the time window, {@code null} if the night scans are off
     * @return {@code null} if nothing is planned
     */
    @Nullable
    static Planned planNext(@Nullable final UltrahumanSleepScanPlanner sleep, @Nullable final UltrahumanNightScanPlanner window,
                            @NonNull final Instant now) {
        Instant after = now;
        if (sleep != null) {
            final Instant next = sleep.next(now);
            if (next != null) {
                return new Planned(HEART_SCAN_TRIGGER_SLEEP, next, sleep.slotEnd(next));
            }
            after = sleep.end();
        }
        final Instant next = window == null ? null : window.next(after);
        return next == null ? null : new Planned(HEART_SCAN_TRIGGER_NIGHT, next, window.slotEnd(next));
    }

    /**
     * What to do when the alarm of a scan went off. The ring has one mode at a time, so a scan does not start while it is busy
     * with a heart scan, the history fetch or a breathing or exercise mode: it waits once, and is skipped if the ring is still
     * busy then.
     *
     * @param now          the time of the alarm
     * @param slotEnd      the end of the slot of the scan: a scan that would start after it is skipped
     * @param alreadyPostponed {@code true} if the scan waited once already
     * @param busy         {@code true} if a heart scan, the history fetch or the breathing or exercise mode runs
     */
    static Action onAlarm(final long now, final long slotEnd, final boolean alreadyPostponed, final boolean busy) {
        if (now >= slotEnd) {
            return Action.SKIP;
        }
        if (!busy) {
            return Action.START;
        }
        return !alreadyPostponed && now + POSTPONE_MILLIS < slotEnd ? Action.POSTPONE : Action.SKIP;
    }

    /**
     * Whether a scan that ended is tried once more: if it was rejected for any reason, aborted or had too much
     * movement, and the retry still starts inside the slot. A scan that could not be written to a file is not repeated,
     * the next one would not be written either. The scan file of the first try is kept in any case.
     *
     * @param attempt       the number of the try that ended, 1 for the planned scan
     * @param state         how it ended, one of the {@code HEART_SCAN_STATE_} values
     * @param motionSeconds the seconds with movement of a saved scan
     * @param now           when the scan ended
     * @param slotEnd       the end of the slot of the scan
     * @return the time of the retry, -1 if there is none
     */
    static long retryAt(final int attempt, final int state, final int motionSeconds, final long now, final long slotEnd) {
        if (attempt >= MAX_ATTEMPTS) {
            return -1;
        }
        final boolean failed = state == HEART_SCAN_STATE_REJECTED || state == HEART_SCAN_STATE_ABORTED
                || (state == HEART_SCAN_STATE_SAVED && motionSeconds > RETRY_MOTION_SECONDS);
        final long at = now + RETRY_MILLIS;
        return failed && at < slotEnd ? at : -1;
    }
}
