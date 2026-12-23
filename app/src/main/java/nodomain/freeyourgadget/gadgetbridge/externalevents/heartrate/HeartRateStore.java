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

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.concurrent.TimeUnit;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.activities.HeartRateUtils;
import nodomain.freeyourgadget.gadgetbridge.database.DBHandler;
import nodomain.freeyourgadget.gadgetbridge.database.DBHelper;
import nodomain.freeyourgadget.gadgetbridge.devices.GenericHeartRateSampleProvider;
import nodomain.freeyourgadget.gadgetbridge.devices.SampleProvider;
import nodomain.freeyourgadget.gadgetbridge.entities.DaoSession;
import nodomain.freeyourgadget.gadgetbridge.entities.Device;
import nodomain.freeyourgadget.gadgetbridge.entities.GenericHeartRateSample;
import nodomain.freeyourgadget.gadgetbridge.entities.GenericHeartRateSampleDao;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.ActivitySample;

/**
 * The newest heart rate that a device left in the database. Devices keep it in different tables: in the heart rate
 * samples, inside their activity samples, or in both. Both are looked at and the newer value wins, so a query for the
 * stored value works for every device with a heart rate, whichever way it keeps it.
 */
public final class HeartRateStore {
    private static final Logger LOG = LoggerFactory.getLogger(HeartRateStore.class);

    /// how far back the activity samples are looked at, a heart rate older than this is no answer to "what is it now".
    /// The activity samples are read for the window and scanned, so it also bounds the work. The answer carries the time of
    /// the value, so the asking app can tell how old it is.
    static final long ACTIVITY_WINDOW_MILLIS = TimeUnit.HOURS.toMillis(24);

    private HeartRateStore() {
    }

    /**
     * Reads the database, so it must not run on the main thread.
     *
     * @return the newer of the newest heart rate sample and the newest activity sample with a heart rate of the last 24
     * hours, {@code null} if there is none
     */
    @Nullable
    public static HeartRateReply.Value latest(@NonNull final GBDevice device) {
        try (DBHandler db = GBApplication.acquireDB()) {
            final DaoSession session = db.getDaoSession();
            final Device dbDevice = DBHelper.findDevice(device, session);
            if (dbDevice == null) {
                return null;
            }
            return newer(latestHeartRateSample(device, session, dbDevice), latestActivitySample(device, session));
        } catch (final Exception e) {
            LOG.error("Error reading the latest stored heart rate {}", e.getMessage(), e);
            return null;
        }
    }

    /// @return the one that is from later, the first one if both are from the same time
    @Nullable
    static HeartRateReply.Value newer(@Nullable final HeartRateReply.Value first, @Nullable final HeartRateReply.Value second) {
        if (first == null) {
            return second;
        }
        if (second == null) {
            return first;
        }
        return second.timeMillis > first.timeMillis ? second : first;
    }

    @Nullable
    private static HeartRateReply.Value latestHeartRateSample(final GBDevice device, final DaoSession session,
                                                              final Device dbDevice) {
        final HeartRateUtils utils = HeartRateUtils.getInstance();
        final GenericHeartRateSampleProvider provider = new GenericHeartRateSampleProvider(device, session);
        final List<GenericHeartRateSample> samples = provider.getSampleDao().queryBuilder()
                .where(GenericHeartRateSampleDao.Properties.DeviceId.eq(dbDevice.getId()),
                        GenericHeartRateSampleDao.Properties.HeartRate.between(utils.getMinHeartRate(), utils.getMaxHeartRate()))
                .orderDesc(GenericHeartRateSampleDao.Properties.Timestamp)
                .limit(1)
                .list();
        if (samples.isEmpty()) {
            return null;
        }
        final GenericHeartRateSample sample = samples.get(0);
        return new HeartRateReply.Value(sample.getHeartRate(), sample.getTimestamp(), false);
    }

    @Nullable
    private static HeartRateReply.Value latestActivitySample(final GBDevice device, final DaoSession session) {
        final SampleProvider<? extends ActivitySample> provider = device.getDeviceCoordinator().getSampleProvider(device, session);
        if (provider == null) {
            return null;
        }

        final HeartRateUtils utils = HeartRateUtils.getInstance();
        final int to = (int) (System.currentTimeMillis() / 1000);
        final int from = to - (int) (ACTIVITY_WINDOW_MILLIS / 1000);
        HeartRateReply.Value latest = null;
        for (final ActivitySample sample : provider.getAllActivitySamples(from, to)) {
            if (utils.isValidHeartRateValue(sample.getHeartRate())
                    && (latest == null || sample.getTimestamp() * 1000L > latest.timeMillis)) {
                latest = new HeartRateReply.Value(sample.getHeartRate(), sample.getTimestamp() * 1000L, false);
            }
        }
        return latest;
    }
}
