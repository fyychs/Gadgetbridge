/*  Copyright (C) 2025  Thomas Kuehne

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

package nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.samples;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.List;

import de.greenrobot.dao.AbstractDao;
import de.greenrobot.dao.Property;
import nodomain.freeyourgadget.gadgetbridge.devices.AbstractSampleProvider;
import nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanEstimatedSleepSessionProvider;
import nodomain.freeyourgadget.gadgetbridge.entities.DaoSession;
import nodomain.freeyourgadget.gadgetbridge.entities.UltrahumanActivitySample;
import nodomain.freeyourgadget.gadgetbridge.entities.UltrahumanActivitySampleDao;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.ActivityKind;

/**
 * The activity samples of the ring, one per history record with a heart rate, movement or steps, about every 6 minutes.
 * The raw kind is the record type that the ring writes into byte 7 of the record. The estimated sleep stages are added
 * to the samples in memory only, see {@link #getGBActivitySamples}.
 */
public class UltrahumanActivitySampleProvider extends AbstractSampleProvider<UltrahumanActivitySample> {
    // The record types the ring stores in the raw kind. The ring writes them as one byte, so 0 to 255.
    /// a regular record of the worn ring
    public static final int TYPE_REGULAR = 1;
    /// A burst of records every 2 s for about a minute, with only a heart rate. The ring starts it by itself: on
    /// firmware 02.01.42.03 nearly every day around 12:00 local time, and once at night. What starts it is unknown.
    /// The heart scans of Gadgetbridge write no records at all.
    public static final int TYPE_HEART_RATE_BURST = 4;
    /// Written about every 2 s while the ring is in its exercise mode: a workout, or the live heart rate. Observed on
    /// firmware 02.01.42.03, where a ring left in breathing mode for hours wrote only type 6, and a workout type 5.
    public static final int TYPE_EXERCISE = 5;
    /// written about every 2 s while the ring is in its breathing mode
    public static final int TYPE_BREATHWORK = 6;
    /// no data, the ring is not on a finger
    public static final int TYPE_NOT_WORN = 10;
    /// from here on the ring is not worn, for example on the charger
    public static final int TYPE_NOT_WORN_FROM = 100;

    // The estimated sleep stages that overlaySleep puts on the samples. They exist only in memory: the ring never reports
    // them and they are never stored. A type of the ring is one byte, so any value from 0x100 on cannot collide with one,
    // today or with a later firmware.
    public static final int TYPE_ESTIMATED_LIGHT_SLEEP = 0x1000;
    public static final int TYPE_ESTIMATED_DEEP_SLEEP = 0x1001;
    public static final int TYPE_ESTIMATED_REM_SLEEP = 0x1002;
    public static final int TYPE_ESTIMATED_AWAKE_SLEEP = 0x1003;
    /// a not worn gap inside the night
    public static final int TYPE_ESTIMATED_SLEEP_ANY = 0x1004;

    public UltrahumanActivitySampleProvider(GBDevice device, DaoSession session) {
        super(device, session);
    }

    public static ActivityKind normalizeTypeStatic(int rawType) {
        return switch (rawType) {
            case TYPE_BREATHWORK -> ActivityKind.BREATHWORK;
            case TYPE_EXERCISE -> ActivityKind.EXERCISE;
            case TYPE_ESTIMATED_LIGHT_SLEEP -> ActivityKind.LIGHT_SLEEP;
            case TYPE_ESTIMATED_DEEP_SLEEP -> ActivityKind.DEEP_SLEEP;
            case TYPE_ESTIMATED_REM_SLEEP -> ActivityKind.REM_SLEEP;
            case TYPE_ESTIMATED_AWAKE_SLEEP -> ActivityKind.AWAKE_SLEEP;
            case TYPE_ESTIMATED_SLEEP_ANY -> ActivityKind.SLEEP_ANY;
            default -> (rawType >= TYPE_NOT_WORN_FROM) ? ActivityKind.NOT_WORN : ActivityKind.UNKNOWN;
        };
    }

    /// The intensity byte of the record is 0 to 150, where 150 caps strong movement.
    public static float normalizeIntensityStatic(int rawIntensity) {
        return rawIntensity / 150.0f;
    }

    @NonNull
    @Override
    public AbstractDao<UltrahumanActivitySample, ?> getSampleDao() {
        return getSession().getUltrahumanActivitySampleDao();
    }

    @Nullable
    @Override
    protected Property getRawKindSampleProperty() {
        return UltrahumanActivitySampleDao.Properties.RawKind;
    }

    @NonNull
    @Override
    protected Property getTimestampSampleProperty() {
        return UltrahumanActivitySampleDao.Properties.Timestamp;
    }

    @NonNull
    @Override
    protected Property getDeviceIdentifierSampleProperty() {
        return UltrahumanActivitySampleDao.Properties.DeviceId;
    }

    @Override
    public ActivityKind normalizeType(int rawType) {
        return normalizeTypeStatic(rawType);
    }

    @Override
    public int toRawActivityKind(ActivityKind activityKind) {
        return switch (activityKind) {
            case UNKNOWN -> TYPE_REGULAR;
            case BREATHWORK -> TYPE_BREATHWORK;
            case EXERCISE -> TYPE_EXERCISE;
            case NOT_WORN -> TYPE_NOT_WORN_FROM;
            case LIGHT_SLEEP -> TYPE_ESTIMATED_LIGHT_SLEEP;
            case DEEP_SLEEP -> TYPE_ESTIMATED_DEEP_SLEEP;
            case REM_SLEEP -> TYPE_ESTIMATED_REM_SLEEP;
            case AWAKE_SLEEP -> TYPE_ESTIMATED_AWAKE_SLEEP;
            case SLEEP_ANY -> TYPE_ESTIMATED_SLEEP_ANY;
            default -> 0;
        };
    }

    @Override
    public float normalizeIntensity(int rawIntensity) {
        return normalizeIntensityStatic(rawIntensity);
    }

    @Override
    public UltrahumanActivitySample createActivitySample() {
        return new UltrahumanActivitySample();
    }

    /**
     * The samples with the kinds the ring reports, as stored, in ascending time and without the estimated sleep.
     */
    public List<UltrahumanActivitySample> getDeviceSamples(final int timestamp_from, final int timestamp_to) {
        return super.getGBActivitySamples(timestamp_from, timestamp_to);
    }

    /**
     * The stored samples with the estimated sleep overlaid. The ring stores a sample about every 6 minutes and the overlay
     * adds none, so each sample gets the stage at its time and a stage shows from the first sample inside it: as exact
     * as the distance of the samples. The sleep charts use the minute exact stages of the sleep sessions instead.
     */
    @Override
    protected List<UltrahumanActivitySample> getGBActivitySamples(final int timestamp_from, final int timestamp_to) {
        final List<UltrahumanActivitySample> samples = getDeviceSamples(timestamp_from, timestamp_to);
        overlaySleep(new UltrahumanEstimatedSleepSessionProvider(getDevice(), getSession()), samples, timestamp_from, timestamp_to);
        return samples;
    }
}
