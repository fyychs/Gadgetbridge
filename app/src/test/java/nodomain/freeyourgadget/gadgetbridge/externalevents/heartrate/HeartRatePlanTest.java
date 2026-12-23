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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class HeartRatePlanTest {
    private static HeartRatePlan plan(final boolean allowed, final boolean connected, final boolean fresh, final boolean live) {
        return HeartRatePlan.of(allowed, connected, fresh, live);
    }

    @Test
    public void withoutTheSwitchNothingIsReadWhateverTheDeviceDoes() {
        final boolean[] both = {true, false};
        for (final boolean connected : both) {
            for (final boolean fresh : both) {
                for (final boolean live : both) {
                    assertEquals(HeartRatePlan.DISABLED, plan(false, connected, fresh, live));
                }
            }
        }
    }

    @Test
    public void aDeviceThatIsNotConnectedHasNothingToMeasureWith() {
        assertEquals(HeartRatePlan.NOT_CONNECTED, plan(true, false, true, true));
        assertEquals(HeartRatePlan.NOT_CONNECTED, plan(true, false, true, false));
        assertEquals(HeartRatePlan.NOT_CONNECTED, plan(true, false, false, true));
        assertEquals(HeartRatePlan.NOT_CONNECTED, plan(true, false, false, false));
    }

    @Test
    public void aQueryThatWantsNoNewReadingIsAnsweredWithTheStoredValue() {
        assertEquals(HeartRatePlan.STORED, plan(true, true, false, true));
        assertEquals(HeartRatePlan.STORED, plan(true, true, false, false));
    }

    @Test
    public void aDeviceThatCannotTakeAReadingIsAnsweredWithTheStoredValue() {
        assertEquals(HeartRatePlan.STORED, plan(true, true, true, false));
    }

    @Test
    public void aConnectedDeviceThatCanTakeAReadingIsAskedToDoSo() {
        assertEquals(HeartRatePlan.LIVE, plan(true, true, true, true));
    }

    @Test
    public void theStatusOfThePlansThatAreAnsweredAtOnce() {
        assertEquals(HeartRateStatus.DISABLED, HeartRatePlan.DISABLED.status);
        assertEquals(HeartRateStatus.NOT_CONNECTED, HeartRatePlan.NOT_CONNECTED.status);
        assertEquals(HeartRateStatus.RECORDED, HeartRatePlan.STORED.status);
        // this waits for a reading, the device support answers
        assertNull(HeartRatePlan.LIVE.status);
    }
}
