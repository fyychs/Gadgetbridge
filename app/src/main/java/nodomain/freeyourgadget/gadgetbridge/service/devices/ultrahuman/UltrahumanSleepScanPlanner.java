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

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.time.Duration;
import java.time.Instant;

/**
 * When the heart scans of a series are taken that the user starts by going to sleep: the first one after a delay and
 * then one every interval, up to the number of scans. With the start at 0, a delay of 60 minutes, an interval of 45 minutes
 * and 4 scans, they are planned for the minutes 60, 105, 150 and 195, and the series is over at the minute 240.
 * <p>
 * The delay lets the user fall asleep before the first scan. A series is relative to the moment the user went to sleep and
 * not to the clock like the time window of the night scans, so only instants are used, no time zone: a change of the clock
 * or the time zone moves nothing.
 * Pure Java without any Android dependency, and immutable.
 */
public final class UltrahumanSleepScanPlanner {
    private final Instant first;
    private final Duration interval;
    private final int count;

    private UltrahumanSleepScanPlanner(@NonNull final Instant first, @NonNull final Duration interval, final int count) {
        this.first = first;
        this.interval = interval;
        this.count = count;
    }

    /**
     * @param start           when the user went to sleep
     * @param delayMinutes    the time from the start to the first scan, not negative
     * @param intervalMinutes the time from a scan to the next one, which is also the time a scan has until its retry must start, positive
     * @param count           the number of scans, {@value UltrahumanNightScanPlanner#MIN_COUNT} to {@value UltrahumanNightScanPlanner#MAX_COUNT}
     * @return {@code null} if one of the numbers is out of range
     */
    @Nullable
    public static UltrahumanSleepScanPlanner create(@NonNull final Instant start, final long delayMinutes, final long intervalMinutes,
                                                    final int count) {
        if (delayMinutes < 0 || intervalMinutes <= 0
                || count < UltrahumanNightScanPlanner.MIN_COUNT || count > UltrahumanNightScanPlanner.MAX_COUNT) {
            return null;
        }
        final Duration step = Duration.ofMinutes(intervalMinutes);
        return new UltrahumanSleepScanPlanner(start.plus(Duration.ofMinutes(delayMinutes)), step, count);
    }

    public int getCount() {
        return count;
    }

    /// @return the time of the scan with the number {@code k}, counted from 0
    @NonNull
    private Instant planned(final int k) {
        return first.plus(interval.multipliedBy(k));
    }

    /// @return the number of the first scan after the instant, {@code count} if there is none
    private int indexAfter(@NonNull final Instant after) {
        if (after.isBefore(first)) {
            return 0;
        }
        if (!after.isBefore(planned(count - 1))) {
            return count;
        }
        // from the first scan on, a scan is due every interval, so the next one after the instant is the one after the whole intervals gone by
        return (int) (Duration.between(first, after).toMillis() / interval.toMillis()) + 1;
    }

    /// @return the first planned time strictly after the instant, {@code null} if the last scan is not after it
    @Nullable
    public Instant next(@NonNull final Instant after) {
        final int index = indexAfter(after);
        return index < count ? planned(index) : null;
    }

    /// @return the number of scans that are planned strictly after the instant
    public int remaining(@NonNull final Instant after) {
        return count - indexAfter(after);
    }

    /**
     * @param planned a time that {@link #next} returned
     * @return the end of its slot, the time before which its retry must start, {@code null} if the time is not planned
     */
    @Nullable
    public Instant slotEnd(@NonNull final Instant planned) {
        if (planned.isBefore(first) || planned.isAfter(planned(count - 1))) {
            return null;
        }
        final long sinceFirst = Duration.between(first, planned).toMillis();
        return sinceFirst % interval.toMillis() == 0 ? planned.plus(interval) : null;
    }

    /// @return the time when the series is over: the end of the slot of the last scan
    @NonNull
    public Instant end() {
        return planned(count - 1).plus(interval);
    }
}
