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

import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.MODE_BREATHING;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.MODE_EXERCISE;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.MODE_IDLE;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import nodomain.freeyourgadget.gadgetbridge.externalevents.heartrate.HeartRateStatus;

/// All values are synthetic.
public class UltrahumanHeartRateRulesTest {
    private static UltrahumanHeartRateRules.Plan plan(final boolean ready, final boolean scan, final int mode, final boolean fresh) {
        return UltrahumanHeartRateRules.plan(ready, scan, mode, fresh);
    }

    // the plan

    @Test
    public void aRingThatIsNotConnectedHasNothingToMeasureWith() {
        assertEquals(UltrahumanHeartRateRules.Plan.NOT_CONNECTED, plan(false, false, MODE_IDLE, true));
        // a heart scan and a mode don't matter: they are of a connection that is gone
        assertEquals(UltrahumanHeartRateRules.Plan.NOT_CONNECTED, plan(false, true, MODE_BREATHING, true));
        assertEquals(UltrahumanHeartRateRules.Plan.NOT_CONNECTED, plan(false, false, MODE_IDLE, false));
    }

    @Test
    public void aHeartScanOrTheBreathingModeKeepsTheRingBusy() {
        assertEquals(UltrahumanHeartRateRules.Plan.BUSY, plan(true, true, MODE_IDLE, true));
        assertEquals(UltrahumanHeartRateRules.Plan.BUSY, plan(true, true, -1, false));
        assertEquals(UltrahumanHeartRateRules.Plan.BUSY, plan(true, false, MODE_BREATHING, true));
        assertEquals(UltrahumanHeartRateRules.Plan.BUSY, plan(true, false, MODE_BREATHING, false));
    }

    @Test
    public void aQueryThatWantsNoNewReadingIsAnsweredWithTheStoredValue() {
        assertEquals(UltrahumanHeartRateRules.Plan.STORED, plan(true, false, MODE_IDLE, false));
        assertEquals(UltrahumanHeartRateRules.Plan.STORED, plan(true, false, MODE_EXERCISE, false));
        assertEquals(UltrahumanHeartRateRules.Plan.STORED, plan(true, false, -1, false));
    }

    @Test
    public void anIdleRingStartsTheHeartRate() {
        assertEquals(UltrahumanHeartRateRules.Plan.START, plan(true, false, MODE_IDLE, true));
        // the mode is not known until the ring replied to the check after the connect
        assertEquals(UltrahumanHeartRateRules.Plan.START, plan(true, false, -1, true));
    }

    @Test
    public void aRingThatStreamsItsHeartRateIsJoinedAndLeftAsItIs() {
        assertEquals(UltrahumanHeartRateRules.Plan.JOIN, plan(true, false, MODE_EXERCISE, true));
    }

    @Test
    public void theStatusOfThePlansThatAreAnsweredAtOnce() {
        assertEquals(HeartRateStatus.NOT_CONNECTED, UltrahumanHeartRateRules.statusOf(UltrahumanHeartRateRules.Plan.NOT_CONNECTED));
        assertEquals(HeartRateStatus.BUSY, UltrahumanHeartRateRules.statusOf(UltrahumanHeartRateRules.Plan.BUSY));
        assertEquals(HeartRateStatus.RECORDED, UltrahumanHeartRateRules.statusOf(UltrahumanHeartRateRules.Plan.STORED));
        // these wait for a reading
        assertNull(UltrahumanHeartRateRules.statusOf(UltrahumanHeartRateRules.Plan.START));
        assertNull(UltrahumanHeartRateRules.statusOf(UltrahumanHeartRateRules.Plan.JOIN));
    }

    // no reading in time

    @Test
    public void aHeartRateThatTheQueryStartedAndThatGaveNoValueFallsBackToTheStoredOne() {
        assertEquals(HeartRateStatus.RECORDED, UltrahumanHeartRateRules.statusOnTimeout(true, MODE_EXERCISE));
        assertEquals(HeartRateStatus.RECORDED, UltrahumanHeartRateRules.statusOnTimeout(true, MODE_IDLE));
        assertEquals(HeartRateStatus.RECORDED, UltrahumanHeartRateRules.statusOnTimeout(true, -1));
    }

    @Test
    public void aModeThatSomethingElseStartedAndThatGaveNoValueIsBusy() {
        assertEquals(HeartRateStatus.BUSY, UltrahumanHeartRateRules.statusOnTimeout(false, MODE_EXERCISE));
        // the mode that was joined ended meanwhile
        assertEquals(HeartRateStatus.RECORDED, UltrahumanHeartRateRules.statusOnTimeout(false, MODE_IDLE));
    }

    @Test
    public void aStartThatTheRingRejectedBecauseOfTheBreathingModeIsBusy() {
        assertEquals(HeartRateStatus.BUSY, UltrahumanHeartRateRules.statusOnTimeout(true, MODE_BREATHING));
        assertEquals(HeartRateStatus.BUSY, UltrahumanHeartRateRules.statusOnTimeout(false, MODE_BREATHING));
    }

    // the values

    @Test
    public void aHeartRateIsAValueFrom1To254() {
        assertFalse(UltrahumanHeartRateRules.isHeartRate(-1));
        assertFalse(UltrahumanHeartRateRules.isHeartRate(0));
        assertTrue(UltrahumanHeartRateRules.isHeartRate(1));
        assertTrue(UltrahumanHeartRateRules.isHeartRate(72));
        assertTrue(UltrahumanHeartRateRules.isHeartRate(254));
        assertFalse(UltrahumanHeartRateRules.isHeartRate(255));
        assertFalse(UltrahumanHeartRateRules.isHeartRate(1000));
    }
}
