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
package nodomain.freeyourgadget.gadgetbridge.externalevents;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.robolectric.Shadows.shadowOf;

import android.app.Application;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Parcelable;
import android.os.Process;

import org.junit.Test;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.devices.DeviceManager;
import nodomain.freeyourgadget.gadgetbridge.devices.test.TestDeviceConst;
import nodomain.freeyourgadget.gadgetbridge.database.DBHelper;
import nodomain.freeyourgadget.gadgetbridge.entities.Device;
import nodomain.freeyourgadget.gadgetbridge.entities.GenericHeartRateSample;
import nodomain.freeyourgadget.gadgetbridge.externalevents.heartrate.HeartRatePrefs;
import nodomain.freeyourgadget.gadgetbridge.externalevents.heartrate.HeartRateQueryHandler;
import nodomain.freeyourgadget.gadgetbridge.externalevents.heartrate.HeartRateResponder;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.DeviceService;
import nodomain.freeyourgadget.gadgetbridge.model.DeviceType;
import nodomain.freeyourgadget.gadgetbridge.test.TestBase;
import nodomain.freeyourgadget.gadgetbridge.util.Prefs;

/// The heart rate query and the devices query of the Intent API, from the intent to the answer. All values are synthetic.
public class IntentApiReceiverHeartRateTest extends TestBase {
    private static final String RING = "00:11:22:33:44:55";
    private static final String BAND = "00:11:22:33:44:66";
    private static final String LEGACY = "nodomain.freeyourgadget.gadgetbridge.ultrahuman.extra.";
    private static final String ASKER = "org.example.asker";

    /// the fill-in intents of the answers, in the order they were sent
    private final List<Intent> answers = new ArrayList<>();
    private final int ownUid = Process.myUid();
    private IntentApiReceiver receiver;

    @Override
    public void setUp() throws Exception {
        super.setUp();
        // the answers are sent on the thread of the test
        receiver = new IntentApiReceiver(new HeartRateQueryHandler(new HeartRateResponder(Runnable::run)));
        GBApplication.getPrefs().getPreferences().edit().remove(HeartRatePrefs.INTENT_API_ALLOW_HEART_RATE).commit();
        for (final String address : new String[]{RING, BAND}) {
            GBApplication.getDeviceSpecificSharedPrefs(address).edit().clear().commit();
        }
        while (nextStartedService() != null) {
            // Drain app startup noise so each test can assert only its own service invocation.
        }
    }

    // the global switch

    @Test
    public void withoutTheGlobalSwitchTheAnswerIsDisabledAndTellsNoDevice() throws Exception {
        registerDevices(testDevice(RING, true));
        allowDevice(RING);

        receiver.onReceive(getContext(), heartRateQuery(reply(ownUid + 1, ASKER), true, null));

        assertEquals(1, answers.size());
        assertEquals(keys("status"), keysOf(answers.get(0)));
        assertEquals("DISABLED", answers.get(0).getStringExtra("status"));
    }

    @Test
    public void withoutTheGlobalSwitchNoDeviceIsListed() throws Exception {
        registerDevices(testDevice(RING, true));
        allowDevice(RING);

        receiver.onReceive(getContext(), devicesQuery(reply(ownUid + 1, ASKER)));

        assertEquals(1, answers.size());
        assertEquals("DISABLED", answers.get(0).getStringExtra("status"));
        assertEquals(0, answers.get(0).getStringArrayExtra("deviceAddresses").length);
        assertEquals(0, answers.get(0).getBooleanArrayExtra("deviceConnected").length);
    }

    // the switch of the device

    @Test
    public void aDeviceThatIsNotAllowedAnswersDisabledWithTheDeviceAndNoHealthData() throws Exception {
        registerDevices(testDevice(RING, true));
        allowGlobally();
        insertHeartRate(RING, 64);

        receiver.onReceive(getContext(), heartRateQuery(reply(ownUid + 1, ASKER), true, RING));

        assertEquals(1, answers.size());
        assertEquals(keys("status", "device"), keysOf(answers.get(0)));
        assertEquals("DISABLED", answers.get(0).getStringExtra("status"));
        assertEquals(RING, answers.get(0).getStringExtra("device"));
        // who asked is remembered whether it is allowed or not
        assertEquals(ASKER, devicePrefs(RING).getString(HeartRatePrefs.THIRD_PARTY_APPS_HEART_RATE_LAST_ASKER, null));
        assertTrue(devicePrefs(RING).getLong(HeartRatePrefs.THIRD_PARTY_APPS_HEART_RATE_LAST_ASKED, 0) > 0);
    }

    @Test
    public void withoutAnAddressAndWithoutAnAllowedDeviceTheAnswerIsDisabledAndTellsNoDevice() throws Exception {
        registerDevices(testDevice(RING, true));
        allowGlobally();

        receiver.onReceive(getContext(), heartRateQuery(reply(ownUid + 1, ASKER), true, null));

        assertEquals(1, answers.size());
        assertEquals(keys("status"), keysOf(answers.get(0)));
        assertEquals("DISABLED", answers.get(0).getStringExtra("status"));
    }

    // the answers

    @Test
    public void aDeviceThatIsNotConnectedAnswersWithTheStoredValue() throws Exception {
        registerDevices(testDevice(RING, false));
        allowGlobally();
        allowDevice(RING);
        insertHeartRate(RING, 64);

        receiver.onReceive(getContext(), heartRateQuery(reply(ownUid + 1, ASKER), true, RING));

        assertEquals(1, answers.size());
        final Intent answer = answers.get(0);
        assertEquals(keys("status", "heartRate", "timestamp", "source", "device"), keysOf(answer));
        assertEquals("NOT_CONNECTED", answer.getStringExtra("status"));
        assertEquals(64, answer.getIntExtra("heartRate", -1));
        assertEquals("record", answer.getStringExtra("source"));
        assertEquals(RING, answer.getStringExtra("device"));
    }

    @Test
    public void aDeviceThatIsNotConnectedAndHasNoValueAnswersWithTheStatusOnly() throws Exception {
        registerDevices(testDevice(RING, false));
        allowGlobally();
        allowDevice(RING);

        receiver.onReceive(getContext(), heartRateQuery(reply(ownUid + 1, ASKER), true, RING));

        assertEquals(keys("status", "device"), keysOf(answers.get(0)));
        assertEquals("NOT_CONNECTED", answers.get(0).getStringExtra("status"));
    }

    @Test
    public void aQueryForTheStoredValueIsRecorded() throws Exception {
        registerDevices(testDevice(RING, true));
        allowGlobally();
        allowDevice(RING);
        insertHeartRate(RING, 64);

        receiver.onReceive(getContext(), heartRateQuery(reply(ownUid + 1, ASKER), false, RING));

        assertEquals(1, answers.size());
        assertEquals("RECORDED", answers.get(0).getStringExtra("status"));
        assertEquals(64, answers.get(0).getIntExtra("heartRate", -1));
        assertEquals("record", answers.get(0).getStringExtra("source"));
        assertNull(nextStartedService());
    }

    @Test
    public void aQueryForTheStoredValueWithoutOneHasNoData() throws Exception {
        registerDevices(testDevice(RING, true));
        allowGlobally();
        allowDevice(RING);

        receiver.onReceive(getContext(), heartRateQuery(reply(ownUid + 1, ASKER), false, RING));

        assertEquals(keys("status", "device"), keysOf(answers.get(0)));
        assertEquals("NO_DATA", answers.get(0).getStringExtra("status"));
    }

    @Test
    public void aDeviceThatCannotTakeAReadingAnswersWithTheStoredValueAlsoForAFreshQuery() throws Exception {
        registerDevices(testDevice(RING, true));
        allowGlobally();
        allowDevice(RING);
        insertHeartRate(RING, 64);

        receiver.onReceive(getContext(), heartRateQuery(reply(ownUid + 1, ASKER), true, RING));

        assertEquals(1, answers.size());
        assertEquals("RECORDED", answers.get(0).getStringExtra("status"));
        assertNull(nextStartedService());
    }

    @Test
    public void aDeviceThatCanTakeAReadingGetsTheQueryAndAnswersItself() throws Exception {
        final GBDevice ring = new GBDevice(RING, "UH_001122334455", null, null, DeviceType.ULTRAHUMAN_RING_AIR);
        ring.setState(GBDevice.State.INITIALIZED);
        registerDevices(ring);
        allowGlobally();
        allowDevice(RING);
        final PendingIntent reply = reply(ownUid + 1, ASKER);

        receiver.onReceive(getContext(), heartRateQuery(reply, true, null));

        // no answer here, the device support answers
        assertTrue(answers.isEmpty());
        final Intent forwarded = nextStartedService();
        assertNotNull(forwarded);
        assertEquals(DeviceService.ACTION_HEART_RATE_QUERY, forwarded.getAction());
        assertSame(reply, forwarded.getParcelableExtra(DeviceService.EXTRA_HEART_RATE_REPLY));
        assertTrue(forwarded.getBooleanExtra(DeviceService.EXTRA_HEART_RATE_FRESH, false));
        assertEquals("CORE", forwarded.getStringExtra(DeviceService.EXTRA_HEART_RATE_NAMES));
        assertEquals(ASKER, devicePrefs(RING).getString(HeartRatePrefs.THIRD_PARTY_APPS_HEART_RATE_LAST_ASKER, null));
    }

    @Test
    public void aDeviceThatCanTakeAReadingIsNotAskedForAStoredValue() throws Exception {
        final GBDevice ring = new GBDevice(RING, "UH_001122334455", null, null, DeviceType.ULTRAHUMAN_RING_AIR);
        ring.setState(GBDevice.State.INITIALIZED);
        registerDevices(ring);
        allowGlobally();
        allowDevice(RING);

        receiver.onReceive(getContext(), heartRateQuery(reply(ownUid + 1, ASKER), false, RING));

        assertEquals(1, answers.size());
        assertEquals("NO_DATA", answers.get(0).getStringExtra("status"));
        assertNull(nextStartedService());
    }

    // the choice of the device, exactly one answer

    @Test
    public void withoutAnAddressTheConnectedDeviceThatMayBeReadAnswersOnce() throws Exception {
        registerDevices(testDevice(RING, false), testDevice(BAND, true));
        allowGlobally();
        allowDevice(RING);
        allowDevice(BAND);

        receiver.onReceive(getContext(), heartRateQuery(reply(ownUid + 1, ASKER), false, null));

        assertEquals(1, answers.size());
        assertEquals(BAND, answers.get(0).getStringExtra("device"));
    }

    @Test
    public void aQueryForADeviceThatIsNotKnownGetsNoAnswer() throws Exception {
        registerDevices(testDevice(RING, true));
        allowGlobally();
        allowDevice(RING);

        receiver.onReceive(getContext(), heartRateQuery(reply(ownUid + 1, ASKER), true, BAND));

        assertTrue(answers.isEmpty());
        assertNull(nextStartedService());
    }

    // who may ask

    @Test
    public void aQueryWithoutAPendingIntentGetsNoAnswer() {
        registerDevices(testDevice(RING, true));
        allowGlobally();
        allowDevice(RING);

        receiver.onReceive(getContext(), new Intent(IntentApiReceiver.COMMAND_HEART_RATE_QUERY));

        assertTrue(answers.isEmpty());
        assertNull(devicePrefs(RING).getString(HeartRatePrefs.THIRD_PARTY_APPS_HEART_RATE_LAST_ASKER, null));
    }

    @Test
    public void aPendingIntentOfGadgetbridgeItselfGetsNoAnswer() throws Exception {
        registerDevices(testDevice(RING, true));
        allowGlobally();
        allowDevice(RING);

        receiver.onReceive(getContext(), heartRateQuery(reply(ownUid, "nodomain.freeyourgadget.gadgetbridge"), true, null));
        receiver.onReceive(getContext(), devicesQuery(reply(ownUid, "nodomain.freeyourgadget.gadgetbridge")));

        assertTrue(answers.isEmpty());
    }

    @Test
    public void anAskerWithoutAPackageIsRememberedByItsUid() throws Exception {
        registerDevices(testDevice(RING, true));
        allowGlobally();
        allowDevice(RING);

        receiver.onReceive(getContext(), heartRateQuery(reply(ownUid + 7, null), false, RING));

        assertEquals(1, answers.size());
        assertEquals("uid " + (ownUid + 7),
                devicePrefs(RING).getString(HeartRatePrefs.THIRD_PARTY_APPS_HEART_RATE_LAST_ASKER, null));
    }

    // the query of the Ultrahuman support before the core had one

    @Test
    public void theLegacyQueryIsAnsweredWithTheOldNamesAndNoDevice() throws Exception {
        registerDevices(testDevice(RING, true));
        allowGlobally();
        allowDevice(RING);
        insertHeartRate(RING, 64);

        final Intent query = new Intent(IntentApiReceiver.COMMAND_LEGACY_ULTRAHUMAN_HEART_RATE_QUERY)
                .putExtra(LEGACY + "REPLY", (Parcelable) reply(ownUid + 1, ASKER))
                .putExtra(LEGACY + "FRESH", false)
                .putExtra("address", RING);
        receiver.onReceive(getContext(), query);

        assertEquals(1, answers.size());
        final Intent answer = answers.get(0);
        assertEquals(keys(LEGACY + "STATUS", LEGACY + "HEART_RATE", LEGACY + "TIMESTAMP", LEGACY + "SOURCE"), keysOf(answer));
        assertEquals("RECORDED", answer.getStringExtra(LEGACY + "STATUS"));
        assertEquals(64, answer.getIntExtra(LEGACY + "HEART_RATE", -1));
        assertEquals("record", answer.getStringExtra(LEGACY + "SOURCE"));
    }

    @Test
    public void theLegacyQueryNeedsBothSwitches() throws Exception {
        registerDevices(testDevice(RING, true));
        allowDevice(RING);
        final Intent query = new Intent(IntentApiReceiver.COMMAND_LEGACY_ULTRAHUMAN_HEART_RATE_QUERY)
                .putExtra(LEGACY + "REPLY", (Parcelable) reply(ownUid + 1, ASKER));

        // the global switch is off
        receiver.onReceive(getContext(), query);
        assertEquals(1, answers.size());
        assertEquals(keys(LEGACY + "STATUS"), keysOf(answers.get(0)));
        assertEquals("DISABLED", answers.get(0).getStringExtra(LEGACY + "STATUS"));

        // the switch of the device is off
        answers.clear();
        allowGlobally();
        devicePrefs(RING).getPreferences().edit().putBoolean(HeartRatePrefs.THIRD_PARTY_APPS_HEART_RATE, false).commit();
        receiver.onReceive(getContext(), query);
        assertEquals(1, answers.size());
        assertEquals("DISABLED", answers.get(0).getStringExtra(LEGACY + "STATUS"));
    }

    @Test
    public void theLegacyActionIsInTheFilterOfTheReceiver() {
        final List<String> actions = new ArrayList<>();
        for (int i = 0; i < receiver.buildFilter().countActions(); i++) {
            actions.add(receiver.buildFilter().getAction(i));
        }
        assertTrue(actions.contains("nodomain.freeyourgadget.gadgetbridge.command.HEART_RATE_QUERY"));
        assertTrue(actions.contains("nodomain.freeyourgadget.gadgetbridge.command.DEVICES_QUERY"));
        assertTrue(actions.contains("nodomain.freeyourgadget.gadgetbridge.ultrahuman.action.HEART_RATE_QUERY"));
    }

    // the devices query

    @Test
    public void theDevicesQueryListsTheDevicesThatMayBeRead() throws Exception {
        registerDevices(testDevice(RING, true), testDevice(BAND, false));
        allowGlobally();
        allowDevice(RING);

        receiver.onReceive(getContext(), devicesQuery(reply(ownUid + 1, ASKER)));

        assertEquals(1, answers.size());
        final Intent answer = answers.get(0);
        assertEquals(keys("status", "deviceNames", "deviceAddresses", "deviceTypes", "deviceConnected"), keysOf(answer));
        assertEquals("OK", answer.getStringExtra("status"));
        assertEquals(Collections.singletonList(RING), Arrays.asList(answer.getStringArrayExtra("deviceAddresses")));
        assertEquals(Collections.singletonList("TEST"), Arrays.asList(answer.getStringArrayExtra("deviceTypes")));
        assertEquals(Collections.singletonList("Test Alias"), Arrays.asList(answer.getStringArrayExtra("deviceNames")));
        assertTrue(answer.getBooleanArrayExtra("deviceConnected")[0]);
    }

    @Test
    public void theDevicesQueryWithoutAPendingIntentGetsNoAnswer() {
        registerDevices(testDevice(RING, true));
        allowGlobally();
        allowDevice(RING);

        receiver.onReceive(getContext(), new Intent(IntentApiReceiver.COMMAND_DEVICES_QUERY));

        assertTrue(answers.isEmpty());
    }

    // helpers

    private GBDevice testDevice(final String address, final boolean connected) {
        // the test device measures nothing but a heart rate, as it would generate activity samples with random heart rates
        devicePrefs(address).getPreferences().edit()
                .putStringSet(TestDeviceConst.PREF_TEST_FEATURES, Collections.singleton("HEART_RATE_MEASUREMENT"))
                .commit();
        final GBDevice device = new GBDevice(address, "Testie", "Test Alias", "Test Folder", DeviceType.TEST);
        if (connected) {
            device.setState(GBDevice.State.INITIALIZED);
        }
        return device;
    }

    private void registerDevices(final GBDevice... devices) {
        try {
            final Field field = DeviceManager.class.getDeclaredField("deviceList");
            field.setAccessible(true);
            @SuppressWarnings("unchecked") final List<GBDevice> deviceList =
                    (List<GBDevice>) field.get(GBApplication.app().getDeviceManager());
            deviceList.clear();
            deviceList.addAll(Arrays.asList(devices));
        } catch (final Exception e) {
            fail("Failed to register the test devices: " + e);
        }
    }

    private static void allowGlobally() {
        GBApplication.getPrefs().getPreferences().edit().putBoolean(HeartRatePrefs.INTENT_API_ALLOW_HEART_RATE, true).commit();
    }

    private static void allowDevice(final String address) {
        GBApplication.getDeviceSpecificSharedPrefs(address).edit().putBoolean(HeartRatePrefs.THIRD_PARTY_APPS_HEART_RATE, true).commit();
    }

    private static Prefs devicePrefs(final String address) {
        return new Prefs(GBApplication.getDeviceSpecificSharedPrefs(address));
    }

    private void insertHeartRate(final String address, final int heartRate) {
        final Device device = DBHelper.getDevice(createDummyGDevice(address), daoSession);
        final GenericHeartRateSample sample = new GenericHeartRateSample();
        sample.setTimestamp(System.currentTimeMillis() - 3_600_000L);
        sample.setDeviceId(device.getId());
        sample.setUserId(DBHelper.getUser(daoSession).getId());
        sample.setHeartRate(heartRate);
        daoSession.getGenericHeartRateSampleDao().insert(sample);
    }

    /// A PendingIntent of another app that records the fill-in intent of every answer
    private PendingIntent reply(final int creatorUid, final String creatorPackage) throws Exception {
        final PendingIntent reply = mock(PendingIntent.class);
        when(reply.getCreatorUid()).thenReturn(creatorUid);
        when(reply.getCreatorPackage()).thenReturn(creatorPackage);
        doAnswer(invocation -> {
            final Intent fillIn = invocation.getArgument(2);
            assertNotNull(fillIn);
            answers.add(fillIn);
            return null;
        }).when(reply).send(any(Context.class), eq(0), any(Intent.class));
        return reply;
    }

    private static Intent heartRateQuery(final PendingIntent reply, final boolean fresh, final String address) {
        final Intent intent = new Intent(IntentApiReceiver.COMMAND_HEART_RATE_QUERY)
                .putExtra("reply", (Parcelable) reply)
                .putExtra("fresh", fresh);
        if (address != null) {
            intent.putExtra("device", address);
        }
        return intent;
    }

    private static Intent devicesQuery(final PendingIntent reply) {
        return new Intent(IntentApiReceiver.COMMAND_DEVICES_QUERY).putExtra("reply", (Parcelable) reply);
    }

    private static Set<String> keys(final String... keys) {
        return new HashSet<>(Arrays.asList(keys));
    }

    private static Set<String> keysOf(final Intent intent) {
        return intent.getExtras() == null ? Collections.emptySet() : intent.getExtras().keySet();
    }

    private Intent nextStartedService() {
        return shadowOf((Application) app).getNextStartedService();
    }
}
