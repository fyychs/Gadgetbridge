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

package nodomain.freeyourgadget.gadgetbridge.service.devices.ultrahuman;

import static nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst.PREF_ULTRAHUMAN_ALLOW_APP_CONTROL;
import static nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst.PREF_ULTRAHUMAN_BATTERY_MODE;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.DATA_HEART_SCAN_END;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.EXERCISE_DURATION_SECONDS;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.HEART_RATE_TEST_DURATION_SECONDS;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.MODE_IDLE;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.MODE_SWITCH_DELAY_MILLIS;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.OPERATION_ACTIVATE_AIRPLANE_MODE;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.OPERATION_BREATHING_START;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.OPERATION_BREATHING_STOP;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.OPERATION_CHECK_DATA;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.OPERATION_CHILL_MODE_OFF;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.OPERATION_CHILL_MODE_ON;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.OPERATION_CRITICAL_MODE_OFF;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.OPERATION_CRITICAL_MODE_ON;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.OPERATION_DISABLE_SPO2;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.OPERATION_ENABLE_SPO2;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.OPERATION_EXERCISE_START;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.OPERATION_EXERCISE_STOP;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.OPERATION_GET_FIRST_RECORDING_NR;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.OPERATION_GET_LAST_RECORDING_NR;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.OPERATION_GET_RECORDINGS;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.OPERATION_HEART_SCAN_START;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.OPERATION_RESET;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.OPERATION_SETTIME;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.PREF_LAST_FETCHED_INDEX;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.START_FAILED_BREATHING_ACTIVE;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.STATUS_HISTORY_BEYOND_NEWEST;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.STATUS_HISTORY_END;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.STATUS_NO_DATA;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.UUID_COMMAND;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.UUID_DATA;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.UUID_RESPONSE;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.UUID_STATE;
import static nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants.UUID_TODO;
import static nodomain.freeyourgadget.gadgetbridge.impl.GBDevice.State.INITIALIZED;
import static nodomain.freeyourgadget.gadgetbridge.impl.GBDevice.State.INITIALIZING;
import static nodomain.freeyourgadget.gadgetbridge.model.TemperatureSample.LOCATION_FINGER;
import static nodomain.freeyourgadget.gadgetbridge.model.TemperatureSample.TYPE_SKIN;
import static nodomain.freeyourgadget.gadgetbridge.service.devices.ultrahuman.UltrahumanCharacteristic.COMMAND;
import static nodomain.freeyourgadget.gadgetbridge.service.devices.ultrahuman.UltrahumanCharacteristic.DATA;
import static nodomain.freeyourgadget.gadgetbridge.service.devices.ultrahuman.UltrahumanCharacteristic.RESPONSE;
import static nodomain.freeyourgadget.gadgetbridge.service.devices.ultrahuman.UltrahumanCharacteristic.STATE;
import static nodomain.freeyourgadget.gadgetbridge.service.devices.ultrahuman.UltrahumanCharacteristic.TODO;

import android.app.PendingIntent;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothGatt;
import android.bluetooth.BluetoothGattCharacteristic;
import android.bluetooth.BluetoothProfile;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.StringRes;
import androidx.core.content.ContextCompat;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;

import org.jetbrains.annotations.NonNls;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import nodomain.freeyourgadget.gadgetbridge.BuildConfig;
import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.activities.devicesettings.DeviceSettingsPreferenceConst;
import nodomain.freeyourgadget.gadgetbridge.database.DBHandler;
import nodomain.freeyourgadget.gadgetbridge.database.DBHelper;
import nodomain.freeyourgadget.gadgetbridge.deviceevents.GBDeviceEventBatteryInfo;
import nodomain.freeyourgadget.gadgetbridge.deviceevents.GBDeviceEventVersionInfo;
import nodomain.freeyourgadget.gadgetbridge.devices.GenericHeartRateSampleProvider;
import nodomain.freeyourgadget.gadgetbridge.devices.GenericHrvValueSampleProvider;
import nodomain.freeyourgadget.gadgetbridge.devices.GenericSpo2SampleProvider;
import nodomain.freeyourgadget.gadgetbridge.devices.GenericTemperatureSampleProvider;
import nodomain.freeyourgadget.gadgetbridge.devices.UltrahumanDeviceStateSampleProvider;
import nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanChartTabs;
import nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants;
import nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanWear;
import nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanExercise;
import nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanExerciseData;
import nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.samples.UltrahumanActivitySampleProvider;
import nodomain.freeyourgadget.gadgetbridge.entities.DaoSession;
import nodomain.freeyourgadget.gadgetbridge.entities.GenericHeartRateSample;
import nodomain.freeyourgadget.gadgetbridge.entities.GenericHrvValueSample;
import nodomain.freeyourgadget.gadgetbridge.entities.GenericSpo2Sample;
import nodomain.freeyourgadget.gadgetbridge.entities.GenericTemperatureSample;
import nodomain.freeyourgadget.gadgetbridge.entities.UltrahumanActivitySample;
import nodomain.freeyourgadget.gadgetbridge.entities.UltrahumanDeviceStateSample;
import nodomain.freeyourgadget.gadgetbridge.externalevents.heartrate.HeartRateQueryNames;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.model.BatteryState;
import nodomain.freeyourgadget.gadgetbridge.model.DeviceService;
import nodomain.freeyourgadget.gadgetbridge.service.btle.AbstractBTLESingleDeviceSupport;
import nodomain.freeyourgadget.gadgetbridge.service.btle.BLETypeConversions;
import nodomain.freeyourgadget.gadgetbridge.service.btle.BleNamesResolver;
import nodomain.freeyourgadget.gadgetbridge.service.btle.GattService;
import nodomain.freeyourgadget.gadgetbridge.service.btle.TransactionBuilder;
import nodomain.freeyourgadget.gadgetbridge.service.btle.profiles.IntentListener;
import nodomain.freeyourgadget.gadgetbridge.service.btle.profiles.deviceinfo.DeviceInfo;
import nodomain.freeyourgadget.gadgetbridge.service.btle.profiles.deviceinfo.DeviceInfoProfile;
import nodomain.freeyourgadget.gadgetbridge.util.GB;
import nodomain.freeyourgadget.gadgetbridge.util.notifications.GBProgressNotification;

/**
 * Device support for the Ultrahuman Ring AIR.
 * <p>
 * Developed and checked against one ring on firmware 02.01.42.03 (hardware R1.62.00.00), the only firmware that was
 * available for testing. Where older firmware is known to differ (set time form, checksums, exercise start), the older
 * behaviour is kept and only firmware 02.01 and later gets the new one, see {@link UltrahumanCommands}.
 * <p>
 * The characteristics that matter:
 * <ul>
 * <li>{@code UUID_COMMAND}: commands, written without a checksum, mostly a single byte</li>
 * <li>{@code UUID_RESPONSE}: replies, {@code op status detail payload crc16}, see {@code decodeRESPONSE}</li>
 * <li>{@code UUID_DATA}: streams (heart rate, breathing, heart scan), {@code op u16-length payload crc16}</li>
 * <li>{@code UUID_STATE}: battery level, charging state and ring temperature, 7 bytes, see {@code decodeSTATE}</li>
 * </ul>
 * The ring is in one mode at a time (idle, exercise or breathing) and rejects the start of a mode while another one is
 * running. Other apps on the same phone, such as the official app, share the one connection of the ring, so the replies
 * to their commands arrive here as well and must not change anything, see {@code ignoreReplyToOtherApp}.
 */
public class UltrahumanDeviceSupport extends AbstractBTLESingleDeviceSupport {
    private static final String LOG_READ_FAILED = "UH>>GB failed read {} {}";
    private static final String LOG_UNDECODED = "UH>>GB undecoded {} {}";
    private static final String LOG_UNHANDLED = "UH>>GB unhandled {} {}";

    private static final Logger LOG = LoggerFactory.getLogger(UltrahumanDeviceSupport.class);

    private UltrahumanReceiver CommandReceiver;
    private GBProgressNotification ProgressNotification;

    // indexes of the history records of the current fetch, -1 if unknown:
    // the oldest and the newest of the ring, the first one that is requested and the newest one that was received
    private int FetchOldest;
    private int FetchFrom;
    private int FetchTo;
    private int FetchCurrent;
    // a batch of records could not be stored, so the last fetched index must not move on
    private boolean FetchFailed;
    // a fetch of Gadgetbridge is running, from its request until its last reply. Replies to the history commands outside
    // of it were asked for by another app. Volatile because the main thread reads it too (night scans).
    private volatile boolean FetchRunning;

    private int LatestBatteryLevel;
    private BatteryState LatestBatteryState;
    // the battery state follows the state byte of the ring, but a falling level overrules "charging", see UltrahumanCharging
    private final UltrahumanCharging Charging = new UltrahumanCharging();
    // the mode of the ring as it last reported it (a MODE_ value of UltrahumanConstants), -1 until it did.
    // Volatile because the main thread reads it too (night scans, heart rate queries).
    private volatile int LatestExercise;
    // (operation, status, detail) of the failure replies that were already shown to the user
    private final Set<Integer> ReportedFailures = new HashSet<>();

    // replies to battery mode commands that Gadgetbridge still waits for, any other reply belongs to another app
    private final AtomicInteger BatteryModeRepliesPending = new AtomicInteger();
    private UltrahumanHeartScanSession HeartScan;
    private UltrahumanNightScan NightScan;
    private UltrahumanHeartRateQueries HeartRateQueries;

    private String FirmwareVersion = "N/A";
    private String FirmwareVersion2 = "N/A";

    // firmware revision as read from the Device Information service during the current connection
    private volatile String FirmwareRevision;

    public UltrahumanDeviceSupport() {
        super(LOG);
    }

    @Override
    public void dispose() {
        synchronized (ConnectionMonitor) {
            if (CommandReceiver.Registered) {
                CommandReceiver.Registered = false;
                getContext().unregisterReceiver(CommandReceiver);
                LocalBroadcastManager.getInstance(getContext()).unregisterReceiver(CommandReceiver.Internal);
            }

            if (HeartRateQueries != null) {
                HeartRateQueries.dispose();
            }
            if (NightScan != null) {
                NightScan.dispose();
            }
            if (HeartScan != null) {
                HeartScan.dispose();
            }

            super.dispose();
        }
    }

    @Override
    public void onConnectionStateChange(final BluetoothGatt gatt, final int status, final int newState) {
        super.onConnectionStateChange(gatt, status, newState);

        if (newState == BluetoothProfile.STATE_DISCONNECTED) {
            if (HeartScan != null) {
                HeartScan.onDisconnect();
            }
            if (HeartRateQueries != null) {
                HeartRateQueries.onDisconnect();
            }
        }
    }

    @Override
    public boolean onCharacteristicChanged(BluetoothGatt gatt, BluetoothGattCharacteristic characteristic, byte[] value) {
        if (super.onCharacteristicChanged(gatt, characteristic, value)) {
            return true;
        }

        final UUID uuid = characteristic.getUuid();

        if (STATE.uuid.equals(uuid)) {
            return decodeSTATE(value);
        } else if (RESPONSE.uuid.equals(uuid)) {
            return decodeRESPONSE(value);
        } else if (DATA.uuid.equals(uuid)) {
            return decodeDATA(value);
        } else if (TODO.uuid.equals(uuid)) {
            return decodeTODO(value);
        }

        LOG.info("UH>>GB unhandled onCharacteristicChanged {} {}", uuid, GB.hexdump(value));
        return false;
    }

    @Override
    public boolean onCharacteristicRead(final BluetoothGatt gatt, final BluetoothGattCharacteristic characteristic, byte[] value, final int status) {
        if (super.onCharacteristicRead(gatt, characteristic, value, status)) {
            return true;
        }

        final UUID uuid = characteristic.getUuid();

        if (STATE.uuid.equals(uuid)) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                return decodeSTATE(value);
            }
            LOG.warn(LOG_READ_FAILED, STATE, status);
            return true;
        } else if (DATA.uuid.equals(characteristic.getUuid())) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                return decodeDATA(value);
            }
            LOG.warn(LOG_READ_FAILED, DATA, status);
            return true;
        } else if (TODO.uuid.equals(characteristic.getUuid())) {
            if (status == BluetoothGatt.GATT_SUCCESS) {
                return decodeTODO(value);
            }
            LOG.warn(LOG_READ_FAILED, TODO, status);
            return true;
        }

        LOG.warn("UH>>GB unhandled onCharacteristicRead {} {}",
                BleNamesResolver.resolveCharacteristicName(characteristic),
                GB.hexdump(value));
        return false;
    }

    /**
     * The realtime heart rate of Gadgetbridge is the exercise mode of the ring (the workout of the official app),
     * which streams one frame per second on {@code UUID_DATA}. A stop while the ring is in another mode is answered with
     * a failure reply that carries its current mode ({@code 64 ff 01 61} when idle), which is handled without a toast.
     */
    @Override
    public void onEnableRealtimeHeartRateMeasurement(boolean enable) {
        if (!enable) {
            sendCommand("onEnableRealtimeHeartRateMeasurement", OPERATION_EXERCISE_STOP);
        } else {
            // a heart rate that an app asked for is the user's now, so it isn't stopped after the first value
            HeartRateQueries.onUserStartedLive();
            if (needsExerciseStartForHeartRate()) {
                // the live view has no fixed length, so the long duration is only a safety net
                sendStartCommand("onEnableRealtimeHeartRateMeasurement", exerciseStartCommand(EXERCISE_DURATION_SECONDS));
            }
        }
    }

    /// The heart button of the device card
    @Override
    public void onHeartRateTest() {
        HeartRateQueries.onUserStartedLive();
        startLiveHeartRate();
    }

    /// A query of another app for the heart rate, answered by {@link UltrahumanHeartRateQueries}
    @Override
    public void onHeartRateQuery(@NonNull final PendingIntent reply, final boolean fresh, @NonNull final HeartRateQueryNames names) {
        HeartRateQueries.onQuery(reply, fresh, names);
    }

    /**
     * The dialog of the device card only listens to the realtime samples and has no way to stop
     * the measurement, so use the duration of the heart-rate check of the official app: the ring stops by itself after
     * those 90 s, so a lost connection cannot leave it measuring.
     */
    private void startLiveHeartRate() {
        if (needsExerciseStartForHeartRate()) {
            sendStartCommand("onHeartRateTest", exerciseStartCommand(HEART_RATE_TEST_DURATION_SECONDS));
        }
    }

    /**
     * The breathing stream carries the heart rate as well, so a running breathing exercise is not stopped
     * just to show the heart rate.
     */
    private boolean needsExerciseStartForHeartRate() {
        return LatestExercise != UltrahumanConstants.MODE_EXERCISE && LatestExercise != UltrahumanConstants.MODE_BREATHING;
    }

    /**
     * Starts a fetch of the history. The oldest and the newest index of the ring are asked first ({@code 07}, {@code 08}),
     * and when both replies are in, the records are requested from the stored index on, see
     * {@code fetchRecordedDataActually}. Both are asked each time, because the ring starts a new history after a reset
     * and the stored index may not exist in it.
     */
    @Override
    public void onFetchRecordedData(int dataTypes) {
        if (getDevice().isBusy()) {
            return;
        }

        TransactionBuilder builder = createTransactionBuilder("onFetchRecordedData");
        builder.setBusyTask(R.string.busy_task_fetch_activity_data);

        // the first record to request is chosen when both replies are known, see fetchRecordedDataActually
        FetchOldest = -1;
        FetchFrom = -1;
        FetchTo = -1;
        FetchCurrent = -1;
        FetchFailed = false;
        FetchRunning = true;

        builder.write(UUID_COMMAND, OPERATION_GET_FIRST_RECORDING_NR);
        builder.write(UUID_COMMAND, OPERATION_GET_LAST_RECORDING_NR);

        enqueue(builder);
    }

    protected BluetoothGattCharacteristic getCharacteristic(UltrahumanCharacteristic characteristic) {
        return getCharacteristic(characteristic.uuid);
    }

    /// Not tried on firmware 02.01
    @Override
    public void onFactoryReset() {
        TransactionBuilder builder = createTransactionBuilder("onReset");
        builder.write(UUID_COMMAND, OPERATION_RESET);
        // the ring starts a new history
        setLastFetchedIndex(-1);
        builder.run(this::disconnect);
        try {
            builder.queueConnected();
        } catch (IOException e) {
            LOG.error("onReset failed {}", e.getMessage(), e);
            }
    }

    @Override
    public void onSendConfiguration(@NonNls String config) {
        super.onSendConfiguration(config);
        TransactionBuilder builder = createTransactionBuilder("onSendConfiguration");
        if (DeviceSettingsPreferenceConst.PREF_TIME_SYNC.equals(config)) {
            onSetTime(builder);
        } else if (DeviceSettingsPreferenceConst.PREF_SPO2_ALL_DAY_MONITORING.equals(config)) {
            onSetSpo2(builder);
        } else if (PREF_ULTRAHUMAN_BATTERY_MODE.equals(config)) {
            if (!onSetBatteryMode(builder)) {
                return;
            }
        } else if (UltrahumanNightScanSettings.isSettingKey(config) || UltrahumanSleepScanSettings.isSettingKey(config)) {
            // nothing goes to the ring: the scans are started when their time has come
            NightScan.onSettingsChanged();
            return;
        } else {
            return;
        }
        enqueue(builder);
    }

    @Override
    public void onSetTime() {
        TransactionBuilder builder = createTransactionBuilder("onSetTime");
        onSetTime(builder);
        enqueue(builder);
    }

    private void onSetTime(TransactionBuilder builder) {
        boolean timeSync = getDevicePrefs().getBoolean(DeviceSettingsPreferenceConst.PREF_TIME_SYNC, true);
        if (timeSync) {
            builder.add(new UltrahumanWriteTime(getCharacteristic(COMMAND), this::getFirmwareRevision));
        }
    }

    /**
     * The official app sends a duration with {@code OPERATION_EXERCISE_START}, and the ring stops by itself after it
     * (observed). A bare command is accepted too, at least in idle mode, but the duration is a safety net in case the
     * stop command is never sent, for example after a disconnect. So firmware 02.01 and later gets the
     * duration and older firmware the bare command it is known to accept.
     */
    private byte[] exerciseStartCommand(final int durationSeconds) {
        if (UltrahumanCommands.isFirmware0201OrLater(getFirmwareRevision())) {
            return UltrahumanCommands.exerciseStart(durationSeconds);
        }
        return new byte[]{OPERATION_EXERCISE_START};
    }

    private void sendStartCommand(final String taskName, final byte[] startCommand) {
        final TransactionBuilder builder = createTransactionBuilder(taskName);
        writeStartCommand(builder, startCommand);
        enqueue(builder);
    }

    /**
     * Writes a start command for the exercise or breathing mode. The ring rejects it while it is in the other mode,
     * so the running mode is stopped first.
     */
    private void writeStartCommand(final TransactionBuilder builder, final byte[] startCommand) {
        final byte[] stopCommand = UltrahumanCommands.stopCommandBeforeStart(LatestExercise, startCommand[0]);
        if (stopCommand != null) {
            LOG.info("UH>>GB stopping mode 0x{} before starting 0x{}",
                    Integer.toHexString(LatestExercise), Integer.toHexString(startCommand[0] & 0xFF));
            builder.write(UUID_COMMAND, stopCommand);
            // the ring acknowledges the stop before it has left the mode: a start right after the reply is rejected
            // ("72 ff 01 0a" 9 ms after "64 00 01 62") and "59" still reported the old mode 0.4 s after the stop
            builder.sleep(MODE_SWITCH_DELAY_MILLIS);
        }
        builder.write(UUID_COMMAND, startCommand);
    }

    /**
     * The CRC layout is only confirmed for firmware 02.01, so frames with a wrong CRC are only dropped there
     * and merely logged for older firmware.
     */
    private boolean dropOnWrongCrc() {
        return UltrahumanCommands.isFirmware0201OrLater(getFirmwareRevision());
    }

    /**
     * The Device Information service is read while initializing the device, before any command is written,
     * and its listener is notified synchronously.
     *
     * @return the firmware revision or {@code null} if unknown
     */
    private String getFirmwareRevision() {
        final String revision = FirmwareRevision;
        if (revision != null) {
            return revision;
        }
        // reading the characteristic failed or didn't happen yet, so use what was stored for the device
        return getDevice().getFirmwareVersion();
    }

    /**
     * Only called when the user changes the setting, never on connect: the ring can't tell its current mode.
     * The commands are written one after the other. The official app waits for the reply to each of them,
     * which Gadgetbridge doesn't need to as the ring takes the commands in the order they are written.
     *
     * @return {@code false} if there is nothing to send
     */
    private boolean onSetBatteryMode(final TransactionBuilder builder) {
        final String mode = getDevicePrefs().getString(PREF_ULTRAHUMAN_BATTERY_MODE, null);
        final byte[] operations = UltrahumanCommands.batteryModeOperations(mode);
        if (operations == null) {
            LOG.warn("UH>>GB unknown battery mode {}", mode);
            return false;
        }

        LOG.info("UH>>GB setting battery mode {}", mode);
        for (final byte operation : operations) {
            builder.write(UUID_COMMAND, operation);
        }
        BatteryModeRepliesPending.addAndGet(operations.length);
        return true;
    }

    /**
     * {@code d1} and {@code d2} are not sent by the official app, which has no SpO2 setting. Their effect on
     * firmware 02.01 is not confirmed: no clean cut was seen, valid SpO2 values kept coming in records after {@code d2}.
     */
    private void onSetSpo2(TransactionBuilder builder) {
        boolean spo2 = getDevicePrefs().getBoolean(DeviceSettingsPreferenceConst.PREF_SPO2_ALL_DAY_MONITORING, false);
        builder.write(UUID_COMMAND, spo2 ? OPERATION_ENABLE_SPO2 : OPERATION_DISABLE_SPO2);
    }

    @Override
    public void setContext(final GBDevice gbDevice, final BluetoothAdapter btAdapter, final Context context) {
        // a completed "this" is required so do the initialization here and not in the constructor
        if (CommandReceiver == null) {
            addSupportedService(UltrahumanConstants.UUID_SERVICE_REQUEST);
            addSupportedService(UltrahumanConstants.UUID_SERVICE_STATE);
            addSupportedService(UltrahumanConstants.UUID_SERVICE_DATA);
            addSupportedService(UltrahumanConstants.UUID_SERVICE_TODO);
            addSupportedService(GattService.SERVICE_DEVICE_INFORMATION.uuid);

            CommandReceiver = new UltrahumanReceiver();

            DeviceInfoProfile<UltrahumanDeviceSupport> deviceProfile = new DeviceInfoProfile<>(this);
            deviceProfile.addListener(CommandReceiver);
            addSupportedProfile(deviceProfile);
        }

        super.setContext(gbDevice, btAdapter, context);
        ProgressNotification = new GBProgressNotification(getContext(), GB.NOTIFICATION_CHANNEL_ID_TRANSFER);

        if (NightScan != null) {
            NightScan.dispose();
        }
        if (HeartScan != null) {
            HeartScan.dispose();
        }
        if (HeartRateQueries != null) {
            HeartRateQueries.dispose();
        }
        NightScan = new UltrahumanNightScan(this);
        HeartScan = new UltrahumanHeartScanSession(getContext(), getDevice(), NightScan::onScanEnded);
        HeartRateQueries = new UltrahumanHeartRateQueries(this);
    }

    @Override
    public boolean useAutoConnect() {
        return false;
    }

    /**
     * The connect sequence: read the Device Information (the firmware decides the form of later commands), read the state,
     * enable the notifications, ask for the mode, set the time. SpO2 is only written if the user turned it on, as the
     * official app leaves it to the ring. The history is not fetched here, see {@code onFetchRecordedData}.
     */
    @Override
    protected TransactionBuilder initializeDevice(TransactionBuilder builder) {
        // reset here to avoid funny states for re-connect
        FetchOldest = -1;
        FetchTo = -1;
        FetchFrom = -1;
        FetchCurrent = -1;
        FetchFailed = false;
        LatestBatteryLevel = -1;
        LatestBatteryState = BatteryState.NO_BATTERY;
        LatestExercise = -1;
        FetchRunning = false;
        FirmwareRevision = null;
        ReportedFailures.clear();
        BatteryModeRepliesPending.set(0);
        HeartScan.reset();
        // plans the next night scan in the future, the ones that were due while the ring was away are missed
        NightScan.onInitialized();

        // the rings that were paired before the sleep chart existed saved their chart tabs without it
        UltrahumanChartTabs.addSleepOnce(getDevicePrefs().getPreferences());

        // the switch for the heart rate that other apps read is a setting of every device now
        UltrahumanHeartRateMigration.apply(getDevicePrefs().getPreferences());

        // required for DB
        GBDevice device = getDevice();
        if (device.getFirmwareVersion() == null) {
            device.setFirmwareVersion(FirmwareVersion);
            device.setFirmwareVersion2(FirmwareVersion2);
        }

        if (!CommandReceiver.Registered) {
            // other apps send these, which only gets through if the user allowed it, see UltrahumanAppAccess
            IntentFilter exported = new IntentFilter();
            for (final String action : UltrahumanAppAccess.EXPORTED_ACTIONS) {
                exported.addAction(action);
            }
            ContextCompat.registerReceiver(getContext(), CommandReceiver, exported, ContextCompat.RECEIVER_EXPORTED);

            // the screens of Gadgetbridge send them as local broadcasts, so they need no switch
            IntentFilter internal = new IntentFilter();
            for (final String action : UltrahumanAppAccess.INTERNAL_ACTIONS) {
                internal.addAction(action);
            }
            LocalBroadcastManager.getInstance(getContext()).registerReceiver(CommandReceiver.Internal, internal);

            CommandReceiver.Registered = true;
        }

        builder.setDeviceState(INITIALIZING);

        // trying to read non-existing characteristics sometimes causes odd BLE failures
        // so avoid DeviceInfoProfile.requestDeviceInfo
        builder.read(DeviceInfoProfile.UUID_CHARACTERISTIC_HARDWARE_REVISION_STRING);
        builder.read(DeviceInfoProfile.UUID_CHARACTERISTIC_FIRMWARE_REVISION_STRING);
        builder.read(DeviceInfoProfile.UUID_CHARACTERISTIC_SERIAL_NUMBER_STRING);

        builder.read(UUID_STATE);

        // the replies, the state and the streams come as notifications
        builder.notify(UUID_RESPONSE, true);
        builder.notify(UUID_STATE, true);
        builder.notify(UUID_DATA, true);
        builder.notify(UUID_TODO, true);

        // asks for the current mode: the ring can still be in the breathing or exercise mode that an earlier
        // connection started. The reply is "59 00 01 <mode>", see decodeRESPONSE.
        builder.write(UUID_COMMAND, OPERATION_CHECK_DATA);

        onSetTime(builder);
        if (getDevicePrefs().getBoolean(DeviceSettingsPreferenceConst.PREF_SPO2_ALL_DAY_MONITORING, false)) {
            // the official app has no SpO2 switch and leaves it to the ring, so don't switch it off on every connect:
            // the command to switch it off is only sent when the setting changes, see onSendConfiguration
            onSetSpo2(builder);
        }

        builder.setDeviceState(INITIALIZED);

        return builder;
    }

    /**
     * Frames on {@code UUID_DATA}: {@code op u16-length payload crc16}, the CRC covers the payload only.
     * <ul>
     * <li>{@code 66} and {@code 68}: the heart scan, handled by {@link UltrahumanHeartScanSession}</li>
     * <li>{@code 72}, 27 bytes: breathing, a frame about every 1.4 s</li>
     * <li>{@code 62}, 11 bytes: exercise (the live heart rate), a frame about every second</li>
     * </ul>
     * A frame with another length is not decoded, only these two layouts were seen.
     */
    private boolean decodeDATA(byte[] raw) {
        if (raw.length > 0 && (raw[0] == OPERATION_HEART_SCAN_START || raw[0] == DATA_HEART_SCAN_END)) {
            return HeartScan.onFrame(raw, dropOnWrongCrc());
        }

        final boolean breathing = raw.length == 27 && raw[0] == OPERATION_BREATHING_START;
        final boolean exercise = raw.length == 11 && raw[0] == OPERATION_EXERCISE_START;

        if (breathing || exercise) {
            if (!UltrahumanCrc.isStreamFrameValid(raw)) {
                LOG.warn("UH>>GB {} frame with wrong checksum: {}", DATA, GB.hexdump(raw));
                if (dropOnWrongCrc()) {
                    return false;
                }
            }

            if (breathing) {
                decodeDATA_Breathing(raw);
            } else {
                decodeDATA_Exercise(raw);
            }
            return true;
        }

        LOG.warn(LOG_UNHANDLED, DATA, GB.hexdump(raw));
        return false;
    }

    /**
     * Breathing frame, 27 bytes, little-endian: {@code 72 | u16 payload length (0x16) | u32 time | heart rate |
     * quality (6) | HRV | ? | f32 temperature | u32 ? | 4 bytes ? | u16 ? | crc16}. The HRV (RMSSD in ms) and the
     * temperature matched the display of the official app. The bytes marked with ? vary or stay 0 and their meaning is
     * not known. The u16 at raw[23] (always 0 in captures) is kept in the exercise data.
     */
    private void decodeDATA_Breathing(byte[] raw) {
        UltrahumanExerciseData data = new UltrahumanExerciseData(LatestBatteryLevel, LatestExercise, raw[0]);

        data.Timestamp = BLETypeConversions.toUint32(raw, 3);
        data.HR = BLETypeConversions.toUnsigned(raw, 7);
        // gives a query of another app the value it waits for
        HeartRateQueries.onReading(data.HR);
        data.HRV = BLETypeConversions.toUnsigned(raw, 9);
        data.Temperature = Float.intBitsToFloat(BLETypeConversions.toUint32(raw, 11));
        data.Mystery = Integer.toString(BLETypeConversions.toUint16(raw, 23));

        if (BuildConfig.DEBUG) {
            // log the frame with the decoded fields masked, so that what is still unknown stands out
            final char[] undecoded = GB.hexdump(raw).toCharArray();

            // keep type ([0], [1]) for log message

            // payload length
            undecoded[1 * 2] = undecoded[1 * 2 + 1] = '.';
            undecoded[2 * 2] = undecoded[2 * 2 + 2] = '.';

            // time stamp
            undecoded[3 * 2] = undecoded[3 * 2 + 1] = '.';
            undecoded[4 * 2] = undecoded[4 * 2 + 1] = '.';
            undecoded[5 * 2] = undecoded[5 * 2 + 1] = '.';
            undecoded[6 * 2] = undecoded[6 * 2 + 1] = '.';

            // HR
            undecoded[7 * 2] = undecoded[7 * 2 + 1] = '.';

            // HRV
            undecoded[9 * 2] = undecoded[9 * 2 + 1] = '.';

            // temperature
            undecoded[11 * 2] = undecoded[11 * 2 + 1] = '.';
            undecoded[12 * 2] = undecoded[12 * 2 + 1] = '.';
            undecoded[13 * 2] = undecoded[13 * 2 + 1] = '.';
            undecoded[14 * 2] = undecoded[14 * 2 + 1] = '.';

            // check sum
            undecoded[undecoded.length - 4] = '.';
            undecoded[undecoded.length - 3] = '.';
            undecoded[undecoded.length - 2] = '.';
            undecoded[undecoded.length - 1] = '.';

            LOG.debug(LOG_UNDECODED, DATA, new String(undecoded));
        }

        publishExerciseData(data);
    }

    /**
     * Exercise frame, 11 bytes: {@code 62 | u16 payload length (6) | u32 time | heart rate | quality | crc16}. The
     * quality byte was 5 in all captures, its meaning is not confirmed (hypothesis: the confidence of the heart rate).
     */
    private void decodeDATA_Exercise(byte[] raw) {
        UltrahumanExerciseData data = new UltrahumanExerciseData(LatestBatteryLevel, LatestExercise, raw[0]);

        data.Timestamp = BLETypeConversions.toUint32(raw, 3);
        data.HR = BLETypeConversions.toUnsigned(raw, 7);
        // gives a query of another app the value it waits for
        HeartRateQueries.onReading(data.HR);
        data.Mystery = Integer.toString(BLETypeConversions.toUnsigned(raw, 8));
        // no other payload fields

        if (BuildConfig.DEBUG) {
            // log the frame with the decoded fields masked, so that what is still unknown stands out
            final char[] undecoded = GB.hexdump(raw).toCharArray();

            // keep type ([0], [1]) for log message

            // payload length
            undecoded[2] = undecoded[3] = '.';
            undecoded[4] = undecoded[5] = '.';

            // time stamp
            undecoded[3 * 2] = undecoded[3 * 2 + 1] = '.';
            undecoded[4 * 2] = undecoded[4 * 2 + 1] = '.';
            undecoded[5 * 2] = undecoded[5 * 2 + 1] = '.';
            undecoded[6 * 2] = undecoded[6 * 2 + 1] = '.';

            // HR
            undecoded[7 * 2] = undecoded[7 * 2 + 1] = '.';

            // check sum
            undecoded[undecoded.length - 4] = '.';
            undecoded[undecoded.length - 3] = '.';
            undecoded[undecoded.length - 2] = '.';
            undecoded[undecoded.length - 1] = '.';

            LOG.debug(LOG_UNDECODED, DATA, new String(undecoded));
        }

        publishExerciseData(data);
    }

    /**
     * Replies on {@code UUID_RESPONSE}: {@code op status detail payload crc16}. The reply repeats the operation of its
     * command in raw[0]. The status is {@code 00} for success, {@code ff} for a failure (the detail is then a code, for
     * the mode commands the current mode or the reason a start was rejected), {@code ee} for no data, {@code 13} for the
     * end of the history and {@code 0f} for a requested history index that does not exist yet.
     * <p>
     * Anything that is not a reply to a command that Gadgetbridge sent itself is only logged, see
     * {@code ignoreReplyToOtherApp}. A reply that is not understood is shown to the user once as an error.
     *
     * @return {@code true} if the reply was understood
     */
    private boolean decodeRESPONSE(final byte[] raw) {
        if (raw.length < 3) {
            LOG.error("UH>>GB {} too short: {}", RESPONSE, GB.hexdump(raw));
            return false;
        }

        final byte op = raw[0];
        final byte success = raw[1];
        final byte result = raw[2];

        if (!UltrahumanCrc.isReplyValid(raw)) {
            LOG.warn("UH>>GB {} reply with wrong checksum: {}", RESPONSE, GB.hexdump(raw));
            if (dropOnWrongCrc()) {
                if (op == OPERATION_GET_RECORDINGS) {
                    // the dropped records must be fetched again, so the last fetched index must not move past them
                    FetchFailed = true;
                }
                return false;
            }
        }

        if (success == 0x00) {
            // the problem is gone, so report a new one again
            clearReportedFailures(op);
        } else if (isModeOperation(op)) {
            decodeRESPONSE_ModeFailure(raw);
        }

        switch (op) {
            case OPERATION_GET_RECORDINGS:
                // the end replies "04 13", "04 0f" and "04 ee" finish a fetch silently, see decodeRESPONSE_RecordedData
                if (!FetchRunning) {
                    // the trailing end of history reply after an own fetch, or records another app asked for:
                    // storing those would move the last fetched index past records that were never fetched
                    LOG.info("UH>>GB {} history reply outside of a fetch, status 0x{}", RESPONSE, Integer.toHexString(success & 0xFF));
                    return true;
                }
                return decodeRESPONSE_RecordedData(raw);

            // The replies of the mode commands share one shape, "op 00 01 <mode>": raw[3] is the mode of the ring (for a
            // stop the mode from before the stop). A failure is "op ff 01 <code>", see decodeRESPONSE_ModeFailure.
            case OPERATION_BREATHING_START:
                if (success == (byte) 0xEE && result == 0x01) {
                    // the reply that is expected to a start while breathing. Not seen on firmware 02.01, where the ring
                    // answers "72 ff 01 0b", see below.
                    LOG.info("UH>>GB {} breathing is already started", RESPONSE);
                    return true;
                }
                // fall through
            case OPERATION_BREATHING_STOP:
                if (op == OPERATION_BREATHING_STOP && success == (byte) 0xFF && result == 0x01) {
                    // e.g. "74 ff 01 61": the ring is not breathing (any more), raw[3] is the current mode
                    LOG.info("UH>>GB {} breathing is already stopped", RESPONSE);
                    return true;
                }
                // fall through
            case OPERATION_EXERCISE_START:
            case OPERATION_CHECK_DATA:
                if ((op == OPERATION_EXERCISE_START || op == OPERATION_BREATHING_START)
                        && success == (byte) 0xFF && result == 0x01 && raw.length == 6
                        && raw[3] == START_FAILED_BREATHING_ACTIVE) {
                    // e.g. "72 ff 01 0b" for a tap on start while breathing, the mode was updated from the failure code
                    LOG.info("UH>>GB {} breathing is already running", RESPONSE);
                    return true;
                }
                if (success == 0x00 && result == 0x01 && raw.length == 6) {
                    // the reply to a stop command repeats the mode from before the stop, e.g. "74 00 01 72". The mode
                    // is idle from here on, although the ring still reports the old one for up to about 2.4 s (see
                    // MODE_SWITCH_DELAY_MILLIS), so a start and the check of the mode after a stop wait first.
                    updateLatestExercise(op == OPERATION_BREATHING_STOP ? MODE_IDLE : raw[3]);
                    return true;
                }
                break;
            case OPERATION_EXERCISE_STOP:
                if (success == (byte) 0xFF && result == 0x01) {
                    LOG.info("UH>>GB {} exercise is already stopped", RESPONSE);
                    return true;
                }
                if (success == 0x00 && result == 0x01 && raw.length == 6) {
                    // "64 00 01 62": acknowledged before the mode is left, see above
                    updateLatestExercise(MODE_IDLE);
                    return true;
                }
                break;
            case OPERATION_ACTIVATE_AIRPLANE_MODE:
                // these replies were not seen on firmware 02.01: the command was not sent in tests
                switch (result) {
                    case 0x01:
                        uiInfo(R.string.ultrahuman_airplane_mode_activated);
                        return true;
                    case 0x02:
                        uiError(getContext().getString(R.string.ultrahuman_airplane_mode_on_charger));
                        return true;
                    case 0x03:
                        uiError(getContext().getString(R.string.ultrahuman_airplane_mode_too_full));
                        return true;
                }

                uiError(getContext().getString(R.string.ultrahuman_airplane_mode_unknown, result));
                return false;

            // "07" (oldest) and "08" (newest) answer "op 00 01 <u16 index>". The fetch starts when both are known.
            case OPERATION_GET_FIRST_RECORDING_NR:
                if (!FetchRunning) {
                    return ignoreReplyToOtherApp(raw);
                }
                if (success == 0x00 && result == 0x01) {
                    FetchOldest = BLETypeConversions.toUint16(raw, 3);
                    if (FetchTo != -1) {
                        fetchRecordedDataActually();
                    }
                    return true;
                }
                fetchRecordedDataFinished();
                break;

            case OPERATION_GET_LAST_RECORDING_NR:
                if (!FetchRunning) {
                    return ignoreReplyToOtherApp(raw);
                }
                if (success == 0x00 && result == 0x01) {
                    FetchTo = BLETypeConversions.toUint16(raw, 3);
                    if (FetchOldest != -1) {
                        fetchRecordedDataActually();
                    }
                    return true;
                }
                fetchRecordedDataFinished();
                break;

            case OPERATION_DISABLE_SPO2:
            case OPERATION_ENABLE_SPO2:
            case OPERATION_SETTIME:
                // "02 00 01" followed by an echo of the time that was set on firmware 02.01, which is not checked
                if (success == 0x00 && result == 0x01) {
                    return true;
                }
                break;

            case OPERATION_CRITICAL_MODE_ON:
            case OPERATION_CRITICAL_MODE_OFF:
            case OPERATION_CHILL_MODE_ON:
            case OPERATION_CHILL_MODE_OFF:
                if (BatteryModeRepliesPending.getAndUpdate(pending -> Math.max(0, pending - 1)) == 0) {
                    return ignoreReplyToOtherApp(raw);
                }
                if (success == 0x00 && result == 0x01) {
                    // the reply to the chill mode carries 5 more bytes than the others ("fb 00 01 00 28 20 64 01 05"),
                    // meaning unknown
                    LOG.info("UH>>GB {} battery mode operation 0x{} succeeded: {}", RESPONSE, Integer.toHexString(op & 0xFF), GB.hexdump(raw));
                    return true;
                }
                break;

            case OPERATION_HEART_SCAN_START:
                if (!HeartScan.isStarting()) {
                    return ignoreReplyToOtherApp(raw);
                }
                // "66 00 01 01" accepts the scan, a rejection is presumably "66 ff 01 <code>"
                HeartScan.onStartReply(success == 0x00 && result == 0x01, raw.length > 3 ? raw[3] & 0xFF : success & 0xFF);
                return true;

            default:
                // Gadgetbridge never sends this operation
                return ignoreReplyToOtherApp(raw);
        }

        LOG.warn(LOG_UNHANDLED, RESPONSE, GB.hexdump(raw));
        uiErrorOnce(op, success, result, getContext().getString(R.string.ultrahuman_unhandled_error_response, op, success, result));
        return false;
    }

    /**
     * Gadgetbridge shares the connection with any other app that connects the ring, e.g. the official app,
     * which brings Gadgetbridge in through "connect back". The replies to its commands reach Gadgetbridge too,
     * and they must neither change its state nor show an error.
     */
    private boolean ignoreReplyToOtherApp(final byte[] raw) {
        LOG.info("UH>>GB {} reply to another app: {}", RESPONSE, GB.hexdump(raw));
        return true;
    }

    private static boolean isModeOperation(final byte op) {
        switch (op) {
            case OPERATION_CHECK_DATA:
            case OPERATION_EXERCISE_START:
            case OPERATION_EXERCISE_STOP:
            case OPERATION_BREATHING_START:
            case OPERATION_BREATHING_STOP:
                return true;
            default:
                return false;
        }
    }

    /**
     * Failure replies of the mode commands, e.g. "64 ff 01 72" for an exercise stop while breathing
     * or "62 ff 01 0b" for an exercise start while breathing: raw[3] tells the current mode.
     * The failures that are not handled silently are logged and shown by the caller.
     */
    private void decodeRESPONSE_ModeFailure(final byte[] raw) {
        if (raw.length != 6) {
            return;
        }

        final int mode = UltrahumanCommands.modeFromFailureReply(raw[0], raw[3]);
        if (mode != -1 && LatestExercise != mode) {
            updateLatestExercise(mode);
        }
    }

    private void updateLatestExercise(final int mode) {
        LatestExercise = mode;
        publishExerciseData();
    }

    /**
     * Reply to the request of the history: {@code 04 00 <count> <count x 32 bytes of records> crc16}, up to 7 records,
     * oldest first. The status replies have no records: {@code 04 13 00 ff ff} is the end of the history and
     * {@code 04 0f 00 ff ff} says that the requested index is beyond the newest record. The fetch is over after the reply
     * that holds the newest record or has fewer than 7 records. The ring still sends the end reply after it, which is
     * ignored as the fetch is over by then.
     *
     * @return {@code false} if a record could not be stored or the reply is an unknown failure
     */
    private boolean decodeRESPONSE_RecordedData(final byte[] raw) {
        if (raw[1] != 0) {
            // not an error: nothing recorded, end of history or the requested index is beyond the newest record
            final boolean endOfHistory = raw[1] == STATUS_NO_DATA
                    || raw[1] == STATUS_HISTORY_END
                    || raw[1] == STATUS_HISTORY_BEYOND_NEWEST;
            if (endOfHistory) {
                LOG.info("UH>>GB no further historic data, status 0x{}", Integer.toHexString(raw[1] & 0xFF));
            } else {
                uiError(getContext().getString(R.string.ultrahuman_unhandled_error_response, raw[0], raw[1], raw[2]));
            }
            fetchRecordedDataFinished();
            return endOfHistory || raw.length == 5;
        }

        final int entries = raw[2];

        boolean success = true;
        boolean stored = false;
        try (DBHandler db = GBApplication.acquireDB()) {
            GBDevice device = getDevice();
            DaoSession session = db.getDaoSession();

            Long userId = DBHelper.getUser(session).getId();
            Long deviceId = DBHelper.getDevice(device, session).getId();

            for (int entry = 0; entry < entries; entry++) {
                //noinspection NonShortCircuitBooleanExpression
                success &= decodeRESPONSE_RecordedDataEntry(raw, 3 + entry * 32, device, session, deviceId, userId, entry == 0);
            }
            stored = success;
        } catch (Exception e) {
            LOG.error("UH>>GB error acquiring database for decodeRESPONSE_RecordedData {}", e.getMessage(), e);
        }

        if (!stored) {
            // moving on to a later batch would skip the records that could not be stored
            FetchFailed = true;
        } else if (!FetchFailed && FetchCurrent > -1) {
            // all records up to FetchCurrent are in the database now, as the ring sends them in order. The next fetch
            // resumes there, which is what keeps a reconnect at 1 to 14 records instead of the whole history of the ring.
            setLastFetchedIndex(FetchCurrent);
        }

        if (FetchCurrent >= FetchTo || entries < 7) {
            fetchRecordedDataFinished();
        }

        return success;
    }

    /**
     * One history record of 32 bytes, little-endian. The field names are the ones the official app logs for the same bytes.
     * <pre>
     *  0..3   timestamp of the heart rate (seconds since the epoch)
     *  4      heart rate, 0 if none
     *  5      HRV (RMSSD in ms), 0 if none
     *  6      SpO2 in percent, only valid from 70 to 100
     *  7      record type ("hrQuality"): 1 regular, 4 burst of heart rates (about a minute, started by the ring
     *         itself, cause unknown), 5 workout, 6 breathing, 0x0A no contact (all values 0), 0x64 charging.
     *         0x20 was only seen in records from before the ring was first worn, its meaning is not confirmed.
     *  8..11  timestamp of the temperature
     *  12..19 two f32 temperatures in degrees Celsius (skin and ambient, the order is not confirmed)
     *  20..23 timestamp of the movement
     *  24..25 activity: the intensity 0 to 150 in byte 24 (150 caps strong movement), byte 25 is not read
     *  26..27 steps
     *  28     HRV (SDNN in ms), not a stress value
     *  29     temperature quality: 1 valid, 0xF0 invalid
     *  30..31 index of the record in the ring, the key of the history requests
     * </pre>
     * A regular record is written about every 6 minutes, during a workout and during breathing about every 2 s.
     *
     * @return {@code false} if the record is incomplete
     */
    private boolean decodeRESPONSE_RecordedDataEntry(byte[] raw, int start, GBDevice device, DaoSession session, long deviceId, long userId, boolean updateProgress) {
        if (raw.length < start + 32) {
            LOG.error("UH>>GB length of history record is only from {} to {} instead of expected {}: {}", start, raw.length, start + 32, GB.hexdump(raw));
            return false;
        }

        int timestampPPG = BLETypeConversions.toUint32(raw, start);
        int heartRate = BLETypeConversions.toUnsigned(raw[start + 4]);
        int HRV = BLETypeConversions.toUnsigned(raw[start + 5]);
        int spo2 = BLETypeConversions.toUnsigned(raw[start + 6]);
        // hrQuality: 1 normal, 4 burst of heart rates, 5 workout, 6 breathing, 0x0A no finger contact, 0x64 charging
        int recordType = BLETypeConversions.toUnsigned(raw[start + 7]);

        int timestampTemp = BLETypeConversions.toUint32(raw, start + 8);
        // the order of the two floats is unconfirmed, so far they were always equal
        float objTemp = Float.intBitsToFloat(BLETypeConversions.toUint32(raw, start + 12));
        float ambTemp = Float.intBitsToFloat(BLETypeConversions.toUint32(raw, start + 16));

        int timestampActivity = BLETypeConversions.toUint32(raw, start + 20);
        int rawIntensity = BLETypeConversions.toUnsigned(raw[start + 24]);
        int steps = BLETypeConversions.toUint16(raw, start + 26);
        // HRV SDNN - not a stress value, only logged
        int sdnn = BLETypeConversions.toUnsigned(raw[start + 28]);
        // tempQuality: 1 with valid temperatures, 0xF0 with temperatures of 0.0 off-finger (and with temperatures that are
        // no reading in records from before the ring was first worn)
        int tempQuality = BLETypeConversions.toUnsigned(raw[start + 29]);

        int index = BLETypeConversions.toUint16(raw, start + 30);

        if (updateProgress) {
            ProgressNotification.setTotalProgress(index - FetchFrom);
        }

        FetchCurrent = Integer.max(FetchCurrent, index);

        LOG.debug("record[{}]: timeA={}, heartRate={}, HRV={}, spo2={}, recordType={}, timestampTemp={}, objTemp={}, ambTemp={}, tempQuality={}, " + "timeC={}, rawIntensity={}, steps={}, sdnn={}", index, timestampPPG, heartRate, HRV, spo2, recordType, timestampTemp, objTemp, ambTemp, tempQuality, timestampActivity, rawIntensity, steps, sdnn);

        // a quality of 0 is treated like 0xF0, as no reading. The two floats are averaged as they were always equal.
        final Float temperature = (tempQuality != 0 && tempQuality != 0xF0 && (objTemp != 0.0f || ambTemp != 0.0f))
                ? (objTemp + ambTemp) / 2.0f
                : null;
        // lying still on its dock without charging, the ring writes regular records with a heart rate read from the dock.
        // The ring does not mark them, so they are recognised by their temperature, see UltrahumanWear. Their heart rate,
        // HRV and SpO2 are not stored, as they would count as measured.
        final boolean offFinger = UltrahumanWear.isOffFinger(recordType, rawIntensity, steps, temperature);

        if (heartRate != 0 && !offFinger) {
            GenericHeartRateSampleProvider provider = new GenericHeartRateSampleProvider(device, session);
            GenericHeartRateSample sample = new GenericHeartRateSample(timestampPPG * 1000L, deviceId, userId, heartRate);
            provider.addSample(sample);
        }

        // during workouts (5) and breathing (6) the ring repeats a stale value. Values of 1 and 254 also occur at rest,
        // they are stored as they are: whether the official app filters them is not known.
        if (HRV != 0 && recordType == 1 && !offFinger) {
            GenericHrvValueSampleProvider provider = new GenericHrvValueSampleProvider(device, session);
            GenericHrvValueSample sample = new GenericHrvValueSample(timestampPPG * 1000L, deviceId, userId, HRV);
            provider.addSample(sample);
        }

        // other values (129 to 182, 0xFF) are not readings, and movement spoils the optical reading: about half of the
        // values below 90 % came from records with movement. The range 70 to 100 is a plausibility range.
        if (spo2 >= 70 && spo2 <= 100 && UltrahumanWear.isStill(rawIntensity, steps) && !offFinger) {
            GenericSpo2SampleProvider provider = new GenericSpo2SampleProvider(device, session);
            GenericSpo2Sample sample = new GenericSpo2Sample(timestampPPG * 1000L, deviceId, userId, spo2);
            provider.addSample(sample);
        }

        // also off the finger: the sleep estimate reads it to recognise such records later
        if (temperature != null) {
            GenericTemperatureSampleProvider provider = new GenericTemperatureSampleProvider(device, session);
            GenericTemperatureSample sample = new GenericTemperatureSample();
            sample.setTimestamp(timestampTemp * 1000L);
            sample.setDeviceId(deviceId);
            sample.setUserId(userId);
            sample.setTemperature(temperature);
            sample.setTemperatureLocation(LOCATION_FINGER);
            sample.setTemperatureType(TYPE_SKIN);
            provider.addSample(sample);
        }

        // a record without any value (no contact, charging) is not an activity sample. One off the finger is, with its type
        // and movement but without a heart rate, so that it shows what the ring did.
        if (rawIntensity != 0 || steps != 0 || heartRate != 0) {
            int hr = (heartRate == 0 || offFinger) ? -1 : heartRate;
            UltrahumanActivitySampleProvider provider = new UltrahumanActivitySampleProvider(device, session);
            UltrahumanActivitySample sample = new UltrahumanActivitySample(timestampActivity, deviceId, userId, recordType, hr, rawIntensity, steps);
            provider.addGBActivitySample(sample);
        }

        return true;
    }

    /**
     * The state characteristic, 7 bytes: raw[0] battery level in percent, raw[1..4] a u32 that rises in steps of about
     * 587 (hypothesis: a current, meaning not confirmed), raw[5] {@code 00} normal or {@code 03} charging, raw[6]
     * temperature of the ring in degrees Celsius (not the skin). It is read on connect and then notified every 5 to
     * 25 s. Every notification is stored with its raw bytes.
     * <p>
     * The byte in raw[5] is not enough to tell that the ring charges: it can keep saying {@code 03} after the ring left
     * its charger, and on its dock at 100 % one ring said {@code 00} and another {@code 03}. See {@link UltrahumanCharging}.
     */
    private boolean decodeSTATE(byte[] raw) {
        boolean success = false;

        BatteryState batteryState = BatteryState.UNKNOWN;
        Integer batteryLevel = null;
        Integer deviceState = null;
        Integer deviceTemperature = null;

        try (DBHandler db = GBApplication.acquireDB()) {
            if (raw.length != 7) {
                LOG.warn("UH>>GB received {} with unexpected length {}: {}", STATE, raw.length, GB.hexdump(raw));
            } else {
                batteryLevel = 0xFF & raw[0];
                deviceState = 0xFF & raw[5];
                deviceTemperature = 0xFF & raw[6];

                if (BuildConfig.DEBUG) {
                    // log the state with the decoded bytes masked, so that what is still unknown stands out
                    char[] undecoded = GB.hexdump(raw).toCharArray();

                    // battery
                    undecoded[0] = undecoded[1] = '.';

                    // device state
                    undecoded[5 * 2] = undecoded[5 * 2 + 1] = '.';

                    // device temperature
                    undecoded[6 * 2] = undecoded[6 * 2 + 1] = '.';

                    LOG.debug(LOG_UNDECODED, STATE, new String(undecoded));
                }

                batteryState = Charging.stateOf(deviceState, batteryLevel);
                if (batteryState == BatteryState.UNKNOWN) {
                    LOG.warn("UH>>GB {} contains unhandled device state {}: {}", STATE, raw[5], GB.hexdump(raw));
                } else if (deviceState == UltrahumanCharging.STATE_CHARGING && batteryState == BatteryState.BATTERY_NORMAL) {
                    LOG.debug("UH>>GB ring says it charges, but its level {} fell, shown as not charging", batteryLevel);
                }

                LOG.debug("device: state={} charge={} temperature={}", batteryState, batteryLevel, deviceTemperature);
            }

            GBDevice device = getDevice();
            DaoSession session = db.getDaoSession();

            long now = System.currentTimeMillis();
            Long userId = DBHelper.getUser(session).getId();
            Long deviceId = DBHelper.getDevice(device, session).getId();

            UltrahumanDeviceStateSample sample = new UltrahumanDeviceStateSample(now, deviceId, userId, raw, batteryLevel, deviceState, deviceTemperature);

            UltrahumanDeviceStateSampleProvider sampleProvider = new UltrahumanDeviceStateSampleProvider(device, session);
            sampleProvider.addSample(sample);
            success = true;
        } catch (Exception e) {
            LOG.error("Error acquiring database for recording device state sample {}", e.getMessage(), e);
            LOG.warn("device state sample: {}", GB.hexdump(raw));
        }

        GBDeviceEventBatteryInfo batteryEvent = new GBDeviceEventBatteryInfo();
        batteryEvent.level = (batteryLevel == null) ? -1 : batteryLevel;
        batteryEvent.state = batteryState;

        boolean batteryChanged = false;

        if (batteryEvent.level != LatestBatteryLevel) {
            LatestBatteryLevel = batteryEvent.level;
            batteryChanged = true;
        }

        if (batteryEvent.state != LatestBatteryState) {
            LatestBatteryState = batteryState;
            batteryChanged = true;
        }

        if (batteryChanged) {
            // avoid spamming if no relevant details were changed
            evaluateGBDeviceEvent(batteryEvent);
            publishExerciseData();
        }

        return success;
    }

    /// {@code UUID_TODO} is not decoded and its use is not known. A read returned 5 bytes (hypothesis: sensor addresses
    /// and a status).
    private boolean decodeTODO(byte[] raw) {
        LOG.warn(LOG_UNHANDLED, TODO, GB.hexdump(raw));
        return false;
    }

    /**
     * Requests the history from the record after which everything is stored in the database, or from the oldest one
     * if that record is unknown or doesn't exist in the ring (any more).
     */
    private void fetchRecordedDataActually() {
        // the stored index is requested again (inclusive): a request returns that record and all newer ones, so nothing
        // between two fetches can be missed
        FetchFrom = UltrahumanCommands.fetchStartIndex(getLastFetchedIndex(), FetchOldest, FetchTo);
        LOG.info("UH>>GB fetching history from {} (oldest {}, newest {})", FetchFrom, FetchOldest, FetchTo);

        // ID overflow
        if (FetchFrom > FetchTo) {
            FetchFrom = 0;
        }

        ProgressNotification.start(R.string.busy_task_fetch_activity_data, 0, FetchTo - FetchFrom);
        sendCommand("fetchRecordedDataActually", OPERATION_GET_RECORDINGS, (byte) (FetchFrom & 0xFF), (byte) ((FetchFrom >> 8) & 0xFF));
    }

    /**
     * @return the index of the last history record that was stored in the database or -1 if there is none
     * or the database has no data of the ring (any more) and everything has to be fetched again
     */
    private int getLastFetchedIndex() {
        final int index = getDevicePrefs().getInt(PREF_LAST_FETCHED_INDEX, -1);
        if (index < 0) {
            return -1;
        }

        try (DBHandler db = GBApplication.acquireDB()) {
            final UltrahumanActivitySampleProvider provider = new UltrahumanActivitySampleProvider(getDevice(), db.getDaoSession());
            if (provider.getLatestActivitySample() == null) {
                LOG.info("UH>>GB ignoring last fetched index {} as the database has no activity samples", index);
                return -1;
            }
        } catch (Exception e) {
            LOG.error("UH>>GB error acquiring database for getLastFetchedIndex {}", e.getMessage(), e);
            return -1;
        }
        return index;
    }

    /// The index is kept in the device preferences, so a restart of the app resumes at it as well
    private void setLastFetchedIndex(final int index) {
        getDevicePrefs().getPreferences().edit().putInt(PREF_LAST_FETCHED_INDEX, index).apply();
    }

    void enqueue(@NonNull final TransactionBuilder builder) {
        if (isConnected()) {
            builder.queue();
        } else {
            uiError(getContext().getString(R.string.devicestatus_disconnected));
        }
    }

    private void fetchRecordedDataFinished() {
        // the end can be signaled twice: after the last batch of records and by the trailing end of history reply
        if (!FetchRunning) {
            LOG.debug("UH>>GB fetch of recorded data already finished");
            return;
        }
        FetchRunning = false;

        ProgressNotification.finish();
        GBDevice device = getDevice();
        if (device.isBusy()) {
            device.unsetBusyTask();
            device.sendDeviceUpdateIntent(getContext());
        }
        GB.signalActivityDataFinish(device);
    }

    void handleDeviceInfo(@NonNull DeviceInfo deviceInfo) {
        // don't wait for the other values - the set time command depends on it
        if (deviceInfo.getFirmwareRevision() != null) {
            FirmwareRevision = deviceInfo.getFirmwareRevision();
        }

        GBDeviceEventVersionInfo info = new GBDeviceEventVersionInfo();
        info.fwVersion = deviceInfo.getFirmwareRevision();
        info.fwVersion2 = deviceInfo.getSerialNumber();
        info.hwVersion = deviceInfo.getHardwareRevision();
        if (info.fwVersion != null && info.fwVersion2 != null && info.hwVersion != null) {
            FirmwareVersion = info.fwVersion;
            FirmwareVersion2 = info.fwVersion2;
            handleGBDeviceEvent(info);
        }
    }

    private void publishExerciseData() {
        if (LatestExercise > -1 && LatestBatteryLevel > -1) {
            UltrahumanExerciseData data = new UltrahumanExerciseData(LatestBatteryLevel, LatestExercise);
            publishExerciseData(data);
        }
    }

    /**
     * Tells the screens about the mode of the ring and its battery. A frame with a heart rate and a time goes out as a
     * realtime sample, which is what the dialog of the device card listens to, anything else as an update of the mode.
     */
    private void publishExerciseData(@NonNull final UltrahumanExerciseData data) {
        String action;
        if (data.HR > -1 && data.Timestamp != -1) {
            action = DeviceService.ACTION_REALTIME_SAMPLES;
        } else {
            action = UltrahumanConstants.ACTION_EXERCISE_UPDATE;
        }

        LOG.debug("publishExerciseData BatteryLevel:{} Exercise:{} Timestamp:{} HR:{} HRV:{} Temperature:{}",
                data.BatteryLevel, data.Exercise,
                data.Timestamp, data.HR, data.HRV, data.Temperature);

        final Intent intent = new Intent(action);
        intent.setPackage(BuildConfig.APPLICATION_ID);

        intent.putExtra(GBDevice.EXTRA_DEVICE, getDevice());
        intent.putExtra(DeviceService.EXTRA_REALTIME_SAMPLE, data);

        LocalBroadcastManager.getInstance(getContext()).sendBroadcast(intent);
    }


    /**
     * Starts a heart scan, the raw PPG recording that ends by itself after 60 s. The frames and the saved file are
     * handled by {@link UltrahumanHeartScanSession}.
     *
     * @param trigger what starts the scan, one of the {@code HEART_SCAN_TRIGGER_} values
     * @param attempt the number of the try for a night scan, 0 for another scan
     * @return {@code false} if the scan was not started
     */
    private boolean startHeartScan(@NonNull final String trigger, final int attempt) {
        if (!isReadyForHeartScan()) {
            LOG.info("UH>>GB heart scan not started, the ring is not connected");
            HeartScan.publish();
            return false;
        }
        if (!HeartScan.begin(getFirmwareRevision(), trigger, attempt)) {
            LOG.info("UH>>GB heart scan is already running");
            return false;
        }

        if (UltrahumanConstants.isNightTrigger(trigger)) {
            // nobody asked for this scan just now, so nothing is shown if the connection was lost meanwhile
            if (isConnected()) {
                final TransactionBuilder builder = createTransactionBuilder("heartScanStartNight");
                builder.write(UUID_COMMAND, OPERATION_HEART_SCAN_START);
                builder.queue();
            } else {
                HeartScan.onDisconnect();
                return false;
            }
        } else {
            sendCommand("heartScanStart", OPERATION_HEART_SCAN_START);
        }
        return true;
    }

    /// @return {@code true} if the ring is connected and initialized, so a scan can be started
    boolean isReadyForHeartScan() {
        return isConnected() && getDevice().isInitialized();
    }

    /// Tells the heart scan screen to show the state again, which also shows what the night scans plan
    void publishHeartScan() {
        HeartScan.publish();
    }

    /// @return {@code true} while something else needs the ring: a heart scan, the fetch of the history or a breathing or exercise mode
    boolean isNightScanBusy() {
        return HeartScan.isRunning() || FetchRunning
                || LatestExercise == UltrahumanConstants.MODE_EXERCISE || LatestExercise == UltrahumanConstants.MODE_BREATHING;
    }

    /// @return {@code true} while a heart scan of Gadgetbridge runs
    boolean isHeartScanRunning() {
        return HeartScan.isRunning();
    }

    /// @return the mode of the ring, one of the {@code MODE_} values, -1 as long as it is not known
    int getRingMode() {
        return LatestExercise;
    }

    /// Starts the heart rate for an app that asked, the same way as the heart button of the device card
    void startLiveHeartRateForQuery() {
        if (isReadyForHeartScan()) {
            startLiveHeartRate();
        }
    }

    /// Stops the heart rate that an app asked for. Nothing is written to a ring that is gone, which ends it by itself
    /// after its duration, and the breathing mode, which the stop would end, is left as it is.
    void stopLiveHeartRateForQuery() {
        if (isConnected() && LatestExercise != UltrahumanConstants.MODE_BREATHING) {
            sendCommand("heartRateQueryStop", OPERATION_EXERCISE_STOP);
        }
    }

    /// Asks the ring for its mode, the reply updates it
    void refreshRingMode() {
        if (isReadyForHeartScan()) {
            sendCommand("heartRateQueryMode", OPERATION_CHECK_DATA);
        }
    }

    /// @param trigger {@code HEART_SCAN_TRIGGER_NIGHT} for a scan of the time window and {@code _SLEEP} for one of the series
    /// @param attempt 1 for the planned scan and 2 for its retry
    /// @return {@code false} if the scan was not started
    boolean startNightScan(@NonNull final String trigger, final int attempt) {
        return startHeartScan(trigger, attempt);
    }

    void sendCommand(String taskName, byte... contents) {
        TransactionBuilder builder = createTransactionBuilder(taskName);
        builder.write(UUID_COMMAND, contents);
        enqueue(builder);
    }

    private void uiError(String message) {
        GB.toast(message, Toast.LENGTH_LONG, GB.ERROR);
    }

    /**
     * Shows a failure of an operation only once, until the operation succeeds again,
     * to avoid a toast for every retry of a periodic command.
     */
    private void uiErrorOnce(final byte op, final byte status, final byte detail, final String message) {
        final int key = ((op & 0xFF) << 16) | ((status & 0xFF) << 8) | (detail & 0xFF);
        if (ReportedFailures.add(key)) {
            uiError(message);
        }
    }

    private void clearReportedFailures(final byte op) {
        ReportedFailures.removeIf(key -> (key >> 16) == (op & 0xFF));
    }

    private void uiInfo(@StringRes int stringRes) {
        GB.toast(getContext(), stringRes, Toast.LENGTH_LONG, GB.INFO);
    }

    /**
     * Receives the actions that control the ring: from the screens of Gadgetbridge as local broadcasts and from other apps
     * as exported broadcasts. The latter are only passed on if the user allowed it, see {@link UltrahumanAppAccess}. It
     * also receives the Device Information of the ring from the profile.
     */
    final class UltrahumanReceiver extends BroadcastReceiver implements IntentListener {
        boolean Registered;

        /// Receives the local broadcasts of the screens of Gadgetbridge, which no other app can send
        final BroadcastReceiver Internal = new BroadcastReceiver() {
            @Override
            public void onReceive(Context context, Intent intent) {
                UltrahumanReceiver.this.notify(intent);
            }
        };

        /// Receives the broadcasts of other apps, which only get through if the user allowed it
        @Override
        public void onReceive(Context context, Intent intent) {
            final @NonNls String action = intent.getAction();
            if (!UltrahumanAppAccess.isAllowed(action, getDevicePrefs().getBoolean(PREF_ULTRAHUMAN_ALLOW_APP_CONTROL, false))) {
                // before anything of the extras is read: they come from another app
                LOG.info("UH>>GB {} ignored, other apps may not control the ring", action);
                return;
            }
            notify(intent);
        }

        @Override
        public void notify(Intent intent) {
            final @NonNls String address;
            try {
                address = intent.getStringExtra(UltrahumanConstants.EXTRA_ADDRESS);
            } catch (final RuntimeException e) {
                // the extras of a broadcast of another app can't be read
                LOG.warn("UH>>GB broadcast ignored, its extras can't be read: {}", e.toString());
                return;
            }

            // an intent without an address is for every ring
            if (address != null && !address.isEmpty() && !address.equalsIgnoreCase(getDevice().getAddress())) {
                // this intent is for another device
                return;
            }

            final @NonNls String action = intent.getAction();
            if (action == null) {
                // invalid intent
                return;
            }

            switch (action) {
                case UltrahumanConstants.ACTION_AIRPLANE_MODE:
                    sendCommand("activateAirplaneMode", OPERATION_ACTIVATE_AIRPLANE_MODE);
                    return;
                case UltrahumanConstants.ACTION_CHANGE_EXERCISE:
                    final byte exercise = intent.getByteExtra(UltrahumanConstants.EXTRA_EXERCISE, UltrahumanExercise.CHECK.Code);
                    changeExercise(exercise);
                    return;
                case UltrahumanConstants.ACTION_HEART_SCAN_START:
                    startHeartScan(UltrahumanConstants.HEART_SCAN_TRIGGER_MANUAL, 0);
                    return;
                case UltrahumanConstants.ACTION_HEART_SCAN_QUERY:
                    HeartScan.publish();
                    return;
                case UltrahumanConstants.ACTION_SLEEP_SCANS_START:
                    NightScan.onSleepStart();
                    return;
                case UltrahumanConstants.ACTION_SLEEP_SCANS_STOP:
                    NightScan.onSleepStop();
                    return;
                default:
                    if (DeviceInfoProfile.ACTION_DEVICE_INFO.equals(action)) {
                        DeviceInfo info = intent.getParcelableExtra(DeviceInfoProfile.EXTRA_DEVICE_INFO);
                        if (info != null) {
                            handleDeviceInfo(info);
                        }
                    }
            }
        }

        /**
         * Starts or stops the exercise or breathing mode. A start is not written if the ring is known to be in that mode
         * already. A second tap before the reply to the first one is in still reaches the ring, and its rejection is
         * handled without a toast. The mode is asked for afterwards, so the screens learn what the ring is in.
         */
        private void changeExercise(byte exercise) {
            TransactionBuilder builder = createTransactionBuilder("changeExercise");
            if (exercise == UltrahumanExercise.EXERCISE_START.Code) {
                if (LatestExercise != UltrahumanConstants.MODE_EXERCISE) {
                    writeStartCommand(builder, exerciseStartCommand(EXERCISE_DURATION_SECONDS));
                } else {
                    LOG.info("UH>>GB exercise is already running");
                }
            } else if (exercise == UltrahumanExercise.BREATHING_START.Code) {
                if (LatestExercise != UltrahumanConstants.MODE_BREATHING) {
                    writeStartCommand(builder, new byte[]{exercise});
                } else {
                    LOG.info("UH>>GB breathing is already running");
                }
            } else if (exercise != UltrahumanExercise.CHECK.Code) {
                builder.write(UUID_COMMAND, exercise);
                // right after a stop the ring still reports the old mode ("74 00 01 72" then "59 00 01 72")
                builder.sleep(MODE_SWITCH_DELAY_MILLIS);
            }
            builder.write(UUID_COMMAND, OPERATION_CHECK_DATA);

            enqueue(builder);
        }
    }
}
