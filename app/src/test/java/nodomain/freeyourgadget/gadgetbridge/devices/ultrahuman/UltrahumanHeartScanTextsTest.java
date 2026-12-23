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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.HashSet;
import java.util.Set;

import nodomain.freeyourgadget.gadgetbridge.service.devices.ultrahuman.UltrahumanHeartScanLabels;

public class UltrahumanHeartScanTextsTest {
    @Test
    public void everyActivityHasAName() {
        final Set<Integer> names = new HashSet<>();
        for (final String key : UltrahumanHeartScanLabels.ACTIVITIES) {
            assertNotEquals(key, 0, UltrahumanHeartScanTexts.activityName(key));
            names.add(UltrahumanHeartScanTexts.activityName(key));
        }
        assertEquals(UltrahumanHeartScanLabels.ACTIVITIES.size(), names.size());
    }

    @Test
    public void everySymptomHasAName() {
        final Set<Integer> names = new HashSet<>();
        for (final String key : UltrahumanHeartScanLabels.SYMPTOMS) {
            assertNotEquals(key, 0, UltrahumanHeartScanTexts.symptomName(key));
            names.add(UltrahumanHeartScanTexts.symptomName(key));
        }
        assertEquals(UltrahumanHeartScanLabels.SYMPTOMS.size(), names.size());
    }

    @Test
    public void anUnknownKeyHasNoName() {
        assertEquals(0, UltrahumanHeartScanTexts.activityName("gardening"));
        assertEquals(0, UltrahumanHeartScanTexts.symptomName("itching"));
    }

    private static Instant at(final String localDateTime, final ZoneId zone) {
        return LocalDateTime.parse(localDateTime).atZone(zone).toInstant();
    }

    @Test
    public void aTimeOnTheSameDayIsNotAheadByADay() {
        final Instant now = at("2023-11-14T22:00", ZoneOffset.UTC);
        assertEquals(0, UltrahumanHeartScanTexts.daysAhead(now, at("2023-11-14T22:00", ZoneOffset.UTC), ZoneOffset.UTC));
        assertEquals(0, UltrahumanHeartScanTexts.daysAhead(now, at("2023-11-14T23:59", ZoneOffset.UTC), ZoneOffset.UTC));
    }

    @Test
    public void aTimeAfterMidnightIsTomorrow() {
        final Instant now = at("2023-11-14T23:50", ZoneOffset.UTC);
        assertEquals(1, UltrahumanHeartScanTexts.daysAhead(now, at("2023-11-15T00:00", ZoneOffset.UTC), ZoneOffset.UTC));
        assertEquals(1, UltrahumanHeartScanTexts.daysAhead(now, at("2023-11-15T23:59", ZoneOffset.UTC), ZoneOffset.UTC));
        assertEquals(2, UltrahumanHeartScanTexts.daysAhead(now, at("2023-11-16T00:00", ZoneOffset.UTC), ZoneOffset.UTC));
    }

    @Test
    public void theDayIsTheOneOfTheZone() {
        // the same two instants are on one day in UTC and on two days where it is already past midnight
        final ZoneId berlin = ZoneId.of("Europe/Berlin");
        final Instant now = at("2023-11-14T22:30", ZoneOffset.UTC);
        final Instant next = at("2023-11-14T23:30", ZoneOffset.UTC);
        assertEquals(0, UltrahumanHeartScanTexts.daysAhead(now, next, ZoneOffset.UTC));
        assertEquals(1, UltrahumanHeartScanTexts.daysAhead(now, next, berlin));
    }

    @Test
    public void aDayWithAChangeOfTheClockIsOneDay() {
        // the clocks went back on 2023-10-29, so the day has 25 hours
        final ZoneId berlin = ZoneId.of("Europe/Berlin");
        assertEquals(1, UltrahumanHeartScanTexts.daysAhead(at("2023-10-28T23:30", berlin), at("2023-10-29T02:30", berlin), berlin));
        assertEquals(1, UltrahumanHeartScanTexts.daysAhead(at("2023-10-29T00:30", berlin), at("2023-10-30T00:10", berlin), berlin));
        assertEquals(0, UltrahumanHeartScanTexts.daysAhead(at("2023-10-29T00:30", berlin), at("2023-10-29T23:10", berlin), berlin));
    }

    @Test
    public void thePulseIsShownOnlyForAStillHand() {
        assertTrue(UltrahumanHeartScanTexts.showsPulse(78.5, 0));
        assertTrue(UltrahumanHeartScanTexts.showsPulse(78.5, UltrahumanConstants.HEART_SCAN_MAX_STILL_MOTION_SECONDS));
        assertFalse(UltrahumanHeartScanTexts.showsPulse(49.5, UltrahumanConstants.HEART_SCAN_MAX_STILL_MOTION_SECONDS + 1));
        assertFalse(UltrahumanHeartScanTexts.showsPulse(Double.NaN, 0));
    }

    @Test
    public void onlyTheNotWornRejectionIsExplained() {
        assertNotEquals(0, UltrahumanHeartScanTexts.rejectionReason(UltrahumanConstants.HEART_SCAN_REJECTED_NOT_WORN));
        assertEquals(0, UltrahumanHeartScanTexts.rejectionReason(0x05));
        assertEquals(0, UltrahumanHeartScanTexts.rejectionReason(0xFF));
    }
}
