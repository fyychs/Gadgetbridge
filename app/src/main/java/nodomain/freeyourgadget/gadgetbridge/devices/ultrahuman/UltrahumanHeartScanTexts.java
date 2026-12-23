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

package nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman;

import android.content.Context;
import android.text.format.DateFormat;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.TextStyle;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.service.devices.ultrahuman.UltrahumanHeartScanLabels;
import nodomain.freeyourgadget.gadgetbridge.service.devices.ultrahuman.UltrahumanNightScanPlanner;
import nodomain.freeyourgadget.gadgetbridge.service.devices.ultrahuman.UltrahumanSleepScanPlanner;

/**
 * The texts of the heart scan screen that are put together from several parts: the names of the label keys of
 * {@link UltrahumanHeartScanLabels}, the labels of a scan in one line, the movement and the night scans.
 */
final class UltrahumanHeartScanTexts {
    private static final String SEPARATOR = " · ";

    private static final Map<String, Integer> ACTIVITY_NAMES = new HashMap<>();
    private static final Map<String, Integer> SYMPTOM_NAMES = new HashMap<>();

    // strings that Gadgetbridge has already (sitting, walking, other) are reused, so they come translated
    static {
        ACTIVITY_NAMES.put("resting", R.string.ultrahuman_heart_scan_activity_resting);
        ACTIVITY_NAMES.put("sitting", R.string.workout_posture_type_sitting);
        ACTIVITY_NAMES.put("standing", R.string.ultrahuman_heart_scan_activity_standing);
        ACTIVITY_NAMES.put("walking", R.string.activity_type_walking);
        ACTIVITY_NAMES.put("working", R.string.ultrahuman_heart_scan_activity_working);
        ACTIVITY_NAMES.put("exercising", R.string.ultrahuman_heart_scan_activity_exercising);
        ACTIVITY_NAMES.put("sleeping", R.string.ultrahuman_heart_scan_activity_sleeping);
        ACTIVITY_NAMES.put("other", R.string.other);

        SYMPTOM_NAMES.put("none", R.string.ultrahuman_heart_scan_symptom_none);
        SYMPTOM_NAMES.put("palpitations", R.string.ultrahuman_heart_scan_symptom_palpitations);
        SYMPTOM_NAMES.put("racing_heart", R.string.ultrahuman_heart_scan_symptom_racing_heart);
        SYMPTOM_NAMES.put("shortness_of_breath", R.string.ultrahuman_heart_scan_symptom_shortness_of_breath);
        SYMPTOM_NAMES.put("chest_pain", R.string.ultrahuman_heart_scan_symptom_chest_pain);
        SYMPTOM_NAMES.put("dizziness", R.string.ultrahuman_heart_scan_symptom_dizziness);
        SYMPTOM_NAMES.put("lightheadedness", R.string.ultrahuman_heart_scan_symptom_lightheadedness);
        SYMPTOM_NAMES.put("faintness", R.string.ultrahuman_heart_scan_symptom_faintness);
        SYMPTOM_NAMES.put("confusion", R.string.ultrahuman_heart_scan_symptom_confusion);
        SYMPTOM_NAMES.put("fatigue", R.string.ultrahuman_heart_scan_symptom_fatigue);
        SYMPTOM_NAMES.put("headache", R.string.ultrahuman_heart_scan_symptom_headache);
        SYMPTOM_NAMES.put("other", R.string.other);
    }

    private UltrahumanHeartScanTexts() {
    }

    /// @return the string of the activity key, 0 if the key is unknown
    @StringRes
    static int activityName(@NonNull final String key) {
        final Integer name = ACTIVITY_NAMES.get(key);
        return name == null ? 0 : name;
    }

    /// @return the explanation of a code the ring rejected a heart scan with, 0 if the code is not known. Only 0x0A is known: it
    /// was seen on a ring that had just been put on, so that it means "not worn (yet)" is a hypothesis.
    @StringRes
    static int rejectionReason(final int code) {
        return code == UltrahumanConstants.HEART_SCAN_REJECTED_NOT_WORN ? R.string.ultrahuman_heart_scan_status_not_worn : 0;
    }

    /// @return the string of the symptom key, 0 if the key is unknown
    @StringRes
    static int symptomName(@NonNull final String key) {
        final Integer name = SYMPTOM_NAMES.get(key);
        return name == null ? 0 : name;
    }

    /// @return the labels of a scan in one line, like "Sitting · Dizziness, Headache · a note", empty if there are none
    @NonNull
    static String describe(@NonNull final Context context, @NonNull final UltrahumanHeartScanLabels labels) {
        final List<String> parts = new ArrayList<>(3);
        final String activity = labels.getKnownActivity();
        if (activity != null) {
            parts.add(context.getString(activityName(activity)));
        }

        final List<String> symptoms = new ArrayList<>();
        for (final String symptom : labels.getKnownSymptoms()) {
            symptoms.add(context.getString(symptomName(symptom)));
        }
        if (!symptoms.isEmpty()) {
            parts.add(String.join(", ", symptoms));
        }

        if (!labels.getNote().isEmpty()) {
            parts.add(labels.getNote());
        }
        return String.join(SEPARATOR, parts);
    }

    /// @return the text, preceded by the marker of a scan of the night if it is one
    @NonNull
    static String withNight(@NonNull final Context context, @NonNull final String text, final boolean night) {
        if (!night) {
            return text;
        }
        final String marker = context.getString(R.string.ultrahuman_heart_scan_item_night);
        return text.isEmpty() ? marker : marker + SEPARATOR + text;
    }

    /**
     * @param planner the night scans that are on, {@code null} if they are off
     * @return a line like "Night scans: 6 between 23:00 and 07:00, next at 01:00" in the time format of the phone,
     * "next tomorrow at 01:00" or "next Tue at 01:00" if the time is on another day, empty if the night scans are off
     */
    @NonNull
    static String nightScans(@NonNull final Context context, @Nullable final UltrahumanNightScanPlanner planner, @NonNull final Instant now) {
        final Instant next = planner == null ? null : planner.next(now);
        if (planner == null || next == null) {
            return "";
        }
        final java.text.DateFormat format = DateFormat.getTimeFormat(context);
        final LocalDate today = now.atZone(planner.getZone()).toLocalDate();
        return context.getString(R.string.ultrahuman_heart_scan_night_scans, planner.getCount(),
                format.format(timeOf(today, planner.getStart(), planner)),
                format.format(timeOf(today, planner.getEnd(), planner)),
                nextAt(context, now, next, planner.getZone()));
    }

    /**
     * @param planner the series of scans that runs
     * @return a line like "Sleep scans: next at 03:15, 4 of 6 left" in the time format of the phone, with the day if the
     * next scan is not today
     */
    @NonNull
    static String sleepScans(@NonNull final Context context, @NonNull final UltrahumanSleepScanPlanner planner, @NonNull final Instant now,
                             @NonNull final ZoneId zone) {
        final Instant next = planner.next(now);
        if (next == null) {
            return context.getString(R.string.ultrahuman_heart_scan_sleep_scans_done, planner.getCount());
        }
        return context.getString(R.string.ultrahuman_heart_scan_sleep_scans, nextAt(context, now, next, zone),
                planner.remaining(now), planner.getCount());
    }

    /// @return "at 02:03" for a time today, "tomorrow at 02:03" or "Tue at 02:03" for another day, so that a time of the next
    /// night can't be read as one of today
    @NonNull
    private static String nextAt(@NonNull final Context context, @NonNull final Instant now, @NonNull final Instant next,
                                 @NonNull final ZoneId zone) {
        final String time = DateFormat.getTimeFormat(context).format(new Date(next.toEpochMilli()));
        final long days = daysAhead(now, next, zone);
        if (days <= 0) {
            return context.getString(R.string.ultrahuman_heart_scan_next_at, time);
        }
        if (days == 1) {
            return context.getString(R.string.ultrahuman_heart_scan_next_tomorrow_at, time);
        }
        final String weekday = next.atZone(zone).getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.getDefault());
        return context.getString(R.string.ultrahuman_heart_scan_next_weekday_at, weekday, time);
    }

    /// @return the number of calendar days from now to the instant in the zone: 0 for the same day, 1 for the next day
    static long daysAhead(@NonNull final Instant now, @NonNull final Instant at, @NonNull final ZoneId zone) {
        return ChronoUnit.DAYS.between(now.atZone(zone).toLocalDate(), at.atZone(zone).toLocalDate());
    }

    /// The time on the day, as the Date that the time format of the phone takes
    private static Date timeOf(@NonNull final LocalDate day, @NonNull final LocalTime time, @NonNull final UltrahumanNightScanPlanner planner) {
        return new Date(day.atTime(time).atZone(planner.getZone()).toInstant().toEpochMilli());
    }

    /// @return whether the pulse estimate of a scan is shown: there is one, and the hand was still enough. With more
    /// movement the strongest periodic signal can be the movement: while typing, two of five scans gave a pulse far
    /// below the one the ring measured itself. The scan file keeps the estimate either way.
    static boolean showsPulse(final double pulseBpm, final int motionSeconds) {
        return !Double.isNaN(pulseBpm) && motionSeconds <= UltrahumanConstants.HEART_SCAN_MAX_STILL_MOTION_SECONDS;
    }

    /// @return the text, followed by the seconds of movement if there were any
    @NonNull
    static String withMotion(@NonNull final Context context, @NonNull final String text, final int motionSeconds) {
        if (motionSeconds <= 0) {
            return text;
        }
        final String motion = context.getString(R.string.ultrahuman_heart_scan_item_motion, motionSeconds);
        return text.isEmpty() ? motion : text + ", " + motion;
    }
}
