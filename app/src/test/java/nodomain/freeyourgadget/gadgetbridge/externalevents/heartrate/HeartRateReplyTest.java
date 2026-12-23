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
import static org.junit.Assert.assertSame;

import android.content.Intent;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

import nodomain.freeyourgadget.gadgetbridge.test.TestBase;

/// The fill-in intent of an answer: the extras and nothing else. All values are synthetic.
public class HeartRateReplyTest extends TestBase {
    private static final String ADDRESS = "00:11:22:33:44:55";
    private static final String LEGACY = "nodomain.freeyourgadget.gadgetbridge.ultrahuman.extra.";

    private static Intent written(final HeartRateReply reply, final HeartRateQueryNames names) {
        final Intent fillIn = new Intent();
        reply.writeTo(fillIn, names);
        return fillIn;
    }

    private static Set<String> keys(final Intent intent) {
        return intent.getExtras() == null ? Collections.emptySet() : intent.getExtras().keySet();
    }

    private static Set<String> set(final String... values) {
        return new HashSet<>(Arrays.asList(values));
    }

    private static void assertNothingButExtras(final Intent fillIn) {
        // the PendingIntent keeps its own target: the fill-in must not try to change where it goes
        assertNull(fillIn.getAction());
        assertNull(fillIn.getPackage());
        assertNull(fillIn.getComponent());
        assertNull(fillIn.getData());
        assertNull(fillIn.getType());
        assertNull(fillIn.getCategories());
        assertEquals(0, fillIn.getFlags());
    }

    // the names of the core

    @Test
    public void aLiveValueCarriesTheStatusTheValueTheTimeTheSourceAndTheDevice() {
        final Intent fillIn = written(new HeartRateReply(HeartRateStatus.OK,
                new HeartRateReply.Value(72, 1_700_000_000_000L, true), ADDRESS), HeartRateQueryNames.CORE);

        assertEquals(set("status", "heartRate", "timestamp", "source", "device"), keys(fillIn));
        assertEquals("OK", fillIn.getStringExtra("status"));
        assertEquals(72, fillIn.getIntExtra("heartRate", -1));
        assertEquals(1_700_000_000_000L, fillIn.getLongExtra("timestamp", -1));
        assertEquals("live", fillIn.getStringExtra("source"));
        assertEquals(ADDRESS, fillIn.getStringExtra("device"));
        assertNothingButExtras(fillIn);
    }

    @Test
    public void aStoredValueHasTheSourceRecord() {
        final Intent fillIn = written(new HeartRateReply(HeartRateStatus.RECORDED,
                new HeartRateReply.Value(55, 1_600_000_000_000L, false), ADDRESS), HeartRateQueryNames.CORE);

        assertEquals(set("status", "heartRate", "timestamp", "source", "device"), keys(fillIn));
        assertEquals("RECORDED", fillIn.getStringExtra("status"));
        assertEquals(55, fillIn.getIntExtra("heartRate", -1));
        assertEquals(1_600_000_000_000L, fillIn.getLongExtra("timestamp", -1));
        assertEquals("record", fillIn.getStringExtra("source"));
        assertNothingButExtras(fillIn);
    }

    @Test
    public void aStatusWithoutAValueCarriesNothingButTheStatusAndTheDevice() {
        for (final HeartRateStatus status : new HeartRateStatus[]{HeartRateStatus.DISABLED, HeartRateStatus.NO_DATA,
                HeartRateStatus.NOT_CONNECTED, HeartRateStatus.BUSY}) {
            final Intent fillIn = written(new HeartRateReply(status, null, ADDRESS), HeartRateQueryNames.CORE);

            assertEquals(status.name(), set("status", "device"), keys(fillIn));
            assertEquals(status.name(), fillIn.getStringExtra("status"));
            assertNothingButExtras(fillIn);
        }
    }

    @Test
    public void withoutADeviceTheAnswerHasNoDeviceExtra() {
        final Intent fillIn = written(new HeartRateReply(HeartRateStatus.DISABLED, null, null), HeartRateQueryNames.CORE);

        assertEquals(set("status"), keys(fillIn));
        assertEquals("DISABLED", fillIn.getStringExtra("status"));
        assertNothingButExtras(fillIn);
    }

    // the legacy names of the Ultrahuman support

    @Test
    public void theLegacyAnswerHasTheOldNamesAndNeverTheDevice() {
        final Intent fillIn = written(new HeartRateReply(HeartRateStatus.OK,
                new HeartRateReply.Value(72, 1_700_000_000_000L, true), ADDRESS), HeartRateQueryNames.LEGACY_ULTRAHUMAN);

        assertEquals(set(LEGACY + "STATUS", LEGACY + "HEART_RATE", LEGACY + "TIMESTAMP", LEGACY + "SOURCE"), keys(fillIn));
        assertEquals("OK", fillIn.getStringExtra(LEGACY + "STATUS"));
        assertEquals(72, fillIn.getIntExtra(LEGACY + "HEART_RATE", -1));
        assertEquals(1_700_000_000_000L, fillIn.getLongExtra(LEGACY + "TIMESTAMP", -1));
        assertEquals("live", fillIn.getStringExtra(LEGACY + "SOURCE"));
        assertNothingButExtras(fillIn);
    }

    @Test
    public void aLegacyAnswerWithoutAValueCarriesOnlyTheStatus() {
        final Intent fillIn = written(new HeartRateReply(HeartRateStatus.NO_DATA, null, ADDRESS),
                HeartRateQueryNames.LEGACY_ULTRAHUMAN);

        assertEquals(set(LEGACY + "STATUS"), keys(fillIn));
        assertEquals("NO_DATA", fillIn.getStringExtra(LEGACY + "STATUS"));
        assertNothingButExtras(fillIn);
    }

    // the answer with the stored value

    @Test
    public void theStoredValueIsTheAnswerOfARecordedStatus() {
        final HeartRateReply.Value stored = new HeartRateReply.Value(61, 1_000L, false);
        final HeartRateReply reply = HeartRateReply.withStored(HeartRateStatus.RECORDED, stored, ADDRESS);
        assertEquals(HeartRateStatus.RECORDED, reply.status);
        assertSame(stored, reply.value);
        assertEquals(ADDRESS, reply.device);
    }

    @Test
    public void withoutAStoredValueRecordedBecomesNoData() {
        final HeartRateReply reply = HeartRateReply.withStored(HeartRateStatus.RECORDED, null, ADDRESS);
        assertEquals(HeartRateStatus.NO_DATA, reply.status);
        assertNull(reply.value);
    }

    @Test
    public void aDeviceThatIsNotConnectedOrBusyStillGivesTheStoredValueIfThereIsOne() {
        final HeartRateReply.Value stored = new HeartRateReply.Value(61, 1_000L, false);
        for (final HeartRateStatus status : new HeartRateStatus[]{HeartRateStatus.NOT_CONNECTED, HeartRateStatus.BUSY}) {
            final HeartRateReply with = HeartRateReply.withStored(status, stored, ADDRESS);
            assertEquals(status, with.status);
            assertSame(stored, with.value);

            final HeartRateReply without = HeartRateReply.withStored(status, null, ADDRESS);
            assertEquals(status, without.status);
            assertNull(without.value);
        }
    }

    @Test
    public void theAnswerOfADisabledSwitchHoldsNoHealthData() {
        final HeartRateReply reply = HeartRateReply.withStored(HeartRateStatus.DISABLED,
                new HeartRateReply.Value(61, 1_000L, false), ADDRESS);
        assertEquals(HeartRateStatus.DISABLED, reply.status);
        assertNull(reply.value);
        assertEquals(ADDRESS, reply.device);
    }

    // the contract of the other apps

    @Test
    public void theNamesOfTheExtrasAndTheValuesAreTheContractOfTheOtherApps() {
        final HeartRateQueryNames core = HeartRateQueryNames.CORE;
        assertEquals("reply", core.reply);
        assertEquals("fresh", core.fresh);
        assertEquals("device", core.address);
        assertEquals("status", core.status);
        assertEquals("heartRate", core.heartRate);
        assertEquals("timestamp", core.timestamp);
        assertEquals("source", core.source);
        assertEquals("device", core.device);

        // the query of the Ultrahuman support before the core had one: these are never renamed
        final HeartRateQueryNames legacy = HeartRateQueryNames.LEGACY_ULTRAHUMAN;
        assertEquals(LEGACY + "REPLY", legacy.reply);
        assertEquals(LEGACY + "FRESH", legacy.fresh);
        assertEquals("address", legacy.address);
        assertEquals(LEGACY + "STATUS", legacy.status);
        assertEquals(LEGACY + "HEART_RATE", legacy.heartRate);
        assertEquals(LEGACY + "TIMESTAMP", legacy.timestamp);
        assertEquals(LEGACY + "SOURCE", legacy.source);
        assertNull(legacy.device);

        final Set<String> statuses = new HashSet<>();
        for (final HeartRateStatus status : HeartRateStatus.values()) {
            statuses.add(status.name());
        }
        assertEquals(set("OK", "RECORDED", "NOT_CONNECTED", "BUSY", "NO_DATA", "DISABLED"), statuses);
        assertEquals("live", HeartRateReply.SOURCE_LIVE);
        assertEquals("record", HeartRateReply.SOURCE_RECORD);
    }

    @Test
    public void theNamesCanBeLookedUpByNameForTheServiceIntent() {
        for (final HeartRateQueryNames names : HeartRateQueryNames.values()) {
            assertSame(names, HeartRateQueryNames.fromName(names.name()));
        }
        assertSame(HeartRateQueryNames.CORE, HeartRateQueryNames.fromName(null));
        assertSame(HeartRateQueryNames.CORE, HeartRateQueryNames.fromName("unknown"));
    }
}
