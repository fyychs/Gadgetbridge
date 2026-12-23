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

import org.junit.Test;

/// All values are synthetic.
public class HeartRateRequestRulesTest {
    // synthetic uids
    private static final int OWN_UID = 10_100;
    private static final int OTHER_UID = 10_200;

    @Test
    public void aQueryWithAPendingIntentOfAnotherAppIsAnswered() {
        assertEquals(HeartRateRequestRules.Request.ACCEPT, HeartRateRequestRules.check(true, OTHER_UID, OWN_UID));
    }

    @Test
    public void aQueryWithoutAPendingIntentIsIgnored() {
        assertEquals(HeartRateRequestRules.Request.NO_REPLY, HeartRateRequestRules.check(false, -1, OWN_UID));
        // the creator doesn't matter without a PendingIntent
        assertEquals(HeartRateRequestRules.Request.NO_REPLY, HeartRateRequestRules.check(false, OTHER_UID, OWN_UID));
    }

    @Test
    public void aPendingIntentOfGadgetbridgeItselfIsIgnored() {
        assertEquals(HeartRateRequestRules.Request.OWN_UID, HeartRateRequestRules.check(true, OWN_UID, OWN_UID));
    }

    @Test
    public void aPendingIntentWithoutAUidIsIgnored() {
        assertEquals(HeartRateRequestRules.Request.UNKNOWN_CREATOR, HeartRateRequestRules.check(true, -1, OWN_UID));
    }

    @Test
    public void theAskerIsThePackageOrElseTheUid() {
        // since Android 11 the package of the PendingIntent of an app that is not visible is null: the reply is sent anyway
        assertEquals("org.example.assistant", HeartRateRequestRules.describeAsker("org.example.assistant", OTHER_UID));
        assertEquals("uid 10200", HeartRateRequestRules.describeAsker(null, OTHER_UID));
        assertEquals("uid 10200", HeartRateRequestRules.describeAsker("", OTHER_UID));
    }

    @Test
    public void aForeignUidWithoutAPackageIsStillAnswered() {
        // what the check sees for an app that is not visible: the uid decides, the package is not asked
        assertEquals(HeartRateRequestRules.Request.ACCEPT, HeartRateRequestRules.check(true, OTHER_UID, OWN_UID));
        assertEquals(HeartRateRequestRules.Request.OWN_UID, HeartRateRequestRules.check(true, OWN_UID, OWN_UID));
    }
}
