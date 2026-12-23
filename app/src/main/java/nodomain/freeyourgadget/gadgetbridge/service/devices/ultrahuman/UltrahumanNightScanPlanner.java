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
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * When the night heart scans are taken: the time window of a night is split into equal slots and a scan is planned
 * in the middle of each slot. For 23:00 to 07:00 and 6 scans the slots are 80 minutes long and the scans are
 * planned for 23:40, 01:00, 02:20, 03:40, 05:00 and 06:20.
 * <p>
 * Equal slots spread the scans over the night, so that they fall into different phases of sleep. The middle of a slot leaves
 * the second half for the retry of a scan that was disturbed, which must start before the slot ends, see
 * {@link UltrahumanNightScanRules#retryAt}.
 * <p>
 * The window is given in local time and may cross midnight. Its start and end are worked out from the local date and
 * time, so a night with a change of the clock is 7 or 9 hours long and the scans are spread over the real time.
 * A time that doesn't exist because the clocks went forward is moved forward, as {@link ZonedDateTime} does.
 * The times are whole minutes.
 * <p>
 * Pure Java without any Android dependency, and immutable.
 */
public final class UltrahumanNightScanPlanner {
    public static final int MIN_COUNT = 1;
    public static final int MAX_COUNT = 8;

    /// One scan of a night: the planned time and the end of the slot it belongs to, the end of the time for a retry
    static final class Slot {
        final Instant planned;
        final Instant end;

        Slot(@NonNull final Instant planned, @NonNull final Instant end) {
            this.planned = planned;
            this.end = end;
        }
    }

    private final LocalTime start;
    private final LocalTime end;
    private final int count;
    private final ZoneId zone;

    private UltrahumanNightScanPlanner(@NonNull final LocalTime start, @NonNull final LocalTime end, final int count,
                                       @NonNull final ZoneId zone) {
        this.start = start;
        this.end = end;
        this.count = count;
        this.zone = zone;
    }

    /**
     * @param start the start of the window, the end may be before it if the window crosses midnight
     * @param count the number of scans in a night, {@value #MIN_COUNT} to {@value #MAX_COUNT}
     * @return {@code null} if the window is empty (start and end are the same time) or the number of scans is out of range
     */
    @Nullable
    public static UltrahumanNightScanPlanner create(@NonNull final LocalTime start, @NonNull final LocalTime end, final int count,
                                                    @NonNull final ZoneId zone) {
        final LocalTime from = start.truncatedTo(ChronoUnit.MINUTES);
        final LocalTime to = end.truncatedTo(ChronoUnit.MINUTES);
        if (from.equals(to) || count < MIN_COUNT || count > MAX_COUNT) {
            return null;
        }
        return new UltrahumanNightScanPlanner(from, to, count, zone);
    }

    @NonNull
    public LocalTime getStart() {
        return start;
    }

    @NonNull
    public LocalTime getEnd() {
        return end;
    }

    public int getCount() {
        return count;
    }

    @NonNull
    public ZoneId getZone() {
        return zone;
    }

    /**
     * @return the first planned time after the instant, which is never the instant itself, {@code null} only if
     * the next nights have no slot at all, which a window that lies inside the hour the clocks skip would cause
     */
    @Nullable
    public Instant next(@NonNull final Instant after) {
        final LocalDate date = after.atZone(zone).toLocalDate();
        Instant best = null;
        // the window is shorter than a day: the night that started yesterday may still go on,
        // and the night that starts tomorrow comes after everything of today
        for (int days = -1; days <= 2; days++) {
            for (final Slot slot : slots(date.plusDays(days))) {
                if (slot.planned.isAfter(after) && (best == null || slot.planned.isBefore(best))) {
                    best = slot.planned;
                }
            }
        }
        return best;
    }

    /**
     * @param planned a time that {@link #next} returned
     * @return the end of its slot, {@code null} if the time is not planned (any more)
     */
    @Nullable
    public Instant slotEnd(@NonNull final Instant planned) {
        final LocalDate date = planned.atZone(zone).toLocalDate();
        for (int days = -1; days <= 0; days++) {
            for (final Slot slot : slots(date.plusDays(days))) {
                if (slot.planned.equals(planned)) {
                    return slot.end;
                }
            }
        }
        return null;
    }

    /// @param night the date on which the window starts
    @NonNull
    List<Slot> slots(@NonNull final LocalDate night) {
        final Instant from = at(night, start);
        // the window ends the next day if it crosses midnight
        final Instant to = at(end.isAfter(start) ? night : night.plusDays(1), end);
        final long minutes = Duration.between(from, to).toMinutes();
        if (minutes <= 0) {
            // a window inside the hour that the clocks skip
            return Collections.emptyList();
        }

        // slot i of count equal slots ends at (i + 1) / count of the window, and its middle is at (2i + 1) / (2 count)
        final List<Slot> slots = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            final long planned = (2L * i + 1) * minutes / (2L * count);
            final long slotEnd = (i + 1L) * minutes / count;
            slots.add(new Slot(from.plus(planned, ChronoUnit.MINUTES), from.plus(slotEnd, ChronoUnit.MINUTES)));
        }
        return slots;
    }

    @NonNull
    private Instant at(@NonNull final LocalDate date, @NonNull final LocalTime time) {
        return ZonedDateTime.of(date, time, zone).toInstant();
    }
}
