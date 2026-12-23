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
package nodomain.freeyourgadget.gadgetbridge.devices;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;

import androidx.annotation.NonNull;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.stream.Collectors;

import nodomain.freeyourgadget.gadgetbridge.entities.DaoSession;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.ActivityKind;
import nodomain.freeyourgadget.gadgetbridge.model.DeviceType;
import nodomain.freeyourgadget.gadgetbridge.model.HrvSummarySample;
import nodomain.freeyourgadget.gadgetbridge.model.HrvValueSample;
import nodomain.freeyourgadget.gadgetbridge.model.SleepSession;
import nodomain.freeyourgadget.gadgetbridge.model.SleepStage;

/**
 * All values are made up. Every night lasts from 0:00 to 6:00, the values of the day are at 9:00 to 20:00.
 */
public class ComputedHrvSummarySampleProviderTest {
    private static final int NIGHTS = 28;

    @Rule
    public final MockCoordinatorDependencies coordinatorDependencies = new MockCoordinatorDependencies();

    private final List<HrvValueSample> values = new ArrayList<>();
    private final List<SleepSession> nights = new ArrayList<>();

    @Before
    public void clearCache() {
        ComputedHrvSummarySampleProvider.clearAllCache();
    }

    @Test
    public void highValuesDuringTheDayDoNotMoveTheStatus() {
        for (int daysAgo = 0; daysAgo < NIGHTS; daysAgo++) {
            addNight(daysAgo, daysAgo % 2 == 0 ? 50 : 60);
            addDay(daysAgo, 120);
        }

        final HrvSummarySample summary = summary();

        // the nights of the last 7 days: 4 x 50 and 3 x 60
        assertEquals(54, (int) summary.getWeeklyAverage());
        assertEquals(50, (int) summary.getBaselineBalancedLower());
        assertEquals(60, (int) summary.getBaselineBalancedUpper());
        assertEquals(HrvSummarySample.Status.BALANCED, summary.getStatus());
    }

    @Test
    public void lowNightsAreNotHiddenByHighValuesDuringTheDay() {
        for (int daysAgo = 0; daysAgo < NIGHTS; daysAgo++) {
            addNight(daysAgo, daysAgo < 7 ? 30 : 60);
            addDay(daysAgo, 120);
        }

        final HrvSummarySample summary = summary();

        assertEquals(30, (int) summary.getWeeklyAverage());
        assertEquals(HrvSummarySample.Status.POOR, summary.getStatus());
    }

    @Test
    public void aNightWithoutValuesIsLeftOut() {
        for (int daysAgo = 0; daysAgo < NIGHTS; daysAgo++) {
            if (daysAgo != 2) {
                addNight(daysAgo, daysAgo < 7 ? 55 : 60);
            }
            addDay(daysAgo, 120);
        }

        assertEquals(55, (int) summary().getWeeklyAverage());
    }

    @Test
    public void withoutSleepThereIsNoWeeklyAverageAndNoStatus() {
        for (int daysAgo = 0; daysAgo < NIGHTS; daysAgo++) {
            addDay(daysAgo, 120);
        }

        final HrvSummarySample summary = summary();

        assertNull(summary.getWeeklyAverage());
        assertEquals(HrvSummarySample.Status.NONE, summary.getStatus());
    }

    private void addNight(final int daysAgo, final int hrv) {
        nights.add(0, new SleepSession(List.of(new SleepStage(ActivityKind.LIGHT_SLEEP, at(daysAgo, 0), at(daysAgo, 6)))));
        for (int hour = 1; hour < 6; hour++) {
            values.add(new Value(at(daysAgo, hour), hrv));
        }
    }

    private void addDay(final int daysAgo, final int hrv) {
        for (int hour = 9; hour <= 20; hour++) {
            values.add(new Value(at(daysAgo, hour), hrv));
        }
    }

    private static long at(final int daysAgo, final int hour) {
        final Calendar cal = Calendar.getInstance();
        cal.clear();
        cal.set(2026, Calendar.JUNE, 30, hour, 0, 0);
        cal.add(Calendar.DATE, -daysAgo);
        return cal.getTimeInMillis();
    }

    private HrvSummarySample summary() {
        final DeviceCoordinator coordinator = new FixedSampleDeviceCoordinator(null) {
            @NonNull
            @Override
            public SleepSessionProvider getSleepSessionProvider(@NonNull final GBDevice device, @NonNull final DaoSession session) {
                return (from, to) -> nights.stream()
                        .filter(night -> night.getStartTime() >= from * 1000L && night.getStartTime() < to * 1000L)
                        .collect(Collectors.toList());
            }
        };
        final GBDevice device = new GBDevice("00:00:00:00:00:00", "Test", "Test", null, DeviceType.UNKNOWN) {
            @NonNull
            @Override
            public DeviceCoordinator getDeviceCoordinator() {
                return coordinator;
            }
        };
        final HrvSummarySample summary =
                new ComputedHrvSummarySampleProvider(new Values(values), device, null).getLatestSample();
        assertNotNull(summary);
        return summary;
    }

    private static final class Value implements HrvValueSample {
        private final long timestamp;
        private final int value;

        Value(final long timestamp, final int value) {
            this.timestamp = timestamp;
            this.value = value;
        }

        @Override
        public long getTimestamp() {
            return timestamp;
        }

        @Override
        public int getValue() {
            return value;
        }
    }

    private static final class Values implements TimeSampleProvider<HrvValueSample> {
        private final List<HrvValueSample> values;

        Values(final List<HrvValueSample> values) {
            this.values = values;
        }

        @NonNull
        @Override
        public List<HrvValueSample> getAllSamples(final long from, final long to) {
            return values.stream()
                    .filter(value -> value.getTimestamp() >= from && value.getTimestamp() <= to)
                    .collect(Collectors.toList());
        }

        @Override
        public HrvValueSample getLatestSample() {
            return getLatestSample(Long.MAX_VALUE);
        }

        @Override
        public HrvValueSample getLatestSample(final long until) {
            return values.stream()
                    .filter(value -> value.getTimestamp() <= until)
                    .max((a, b) -> Long.compare(a.getTimestamp(), b.getTimestamp()))
                    .orElse(null);
        }

        @Override
        public HrvValueSample getFirstSample() {
            throw new UnsupportedOperationException();
        }

        @Override
        public HrvValueSample createSample() {
            throw new UnsupportedOperationException();
        }

        @Override
        public void addSample(final HrvValueSample sample) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void addSamples(final List<HrvValueSample> samples) {
            throw new UnsupportedOperationException();
        }
    }
}
