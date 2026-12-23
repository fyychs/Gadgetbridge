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

package nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman;

import java.util.UUID;

/**
 * Operations, values and names of the Ultrahuman Ring AIR. The operations are the first byte of a command and of its
 * reply. Everything was seen in captures of a ring on firmware 02.01.42.03, except what a comment marks as not tried.
 * "Hypothesis" and "not confirmed" mean that only the effect is known and not the meaning.
 */
public final class UltrahumanConstants {
    private UltrahumanConstants() {
    }

    /// asks the device support to switch the airplane mode of the ring on. Not tried on firmware 02.01.
    public static final String ACTION_AIRPLANE_MODE = "nodomain.freeyourgadget.gadgetbridge.ultrahuman.action.AIRPLANE_MODE";
    /// starts or stops the exercise or the breathing mode, see EXTRA_EXERCISE
    public static final String ACTION_CHANGE_EXERCISE = "nodomain.freeyourgadget.gadgetbridge.ultrahuman.action.CHANGE_EXERCISE";
    /// a local broadcast that tells the screens the mode of the ring and its battery level
    public static final String ACTION_EXERCISE_UPDATE = "nodomain.freeyourgadget.gadgetbridge.ultrahuman.action.EXERCISE_UPDATE";
    /// starts a heart scan, the raw PPG recording of 60 s
    public static final String ACTION_HEART_SCAN_START = "nodomain.freeyourgadget.gadgetbridge.ultrahuman.action.HEART_SCAN_START";
    /// asks the device support to publish the state of the heart scan again, without sending anything to the ring
    public static final String ACTION_HEART_SCAN_QUERY = "nodomain.freeyourgadget.gadgetbridge.ultrahuman.action.HEART_SCAN_QUERY";
    /// a local broadcast with the state of the heart scan, see the EXTRA_HEART_SCAN_ values
    public static final String ACTION_HEART_SCAN_UPDATE = "nodomain.freeyourgadget.gadgetbridge.ultrahuman.action.HEART_SCAN_UPDATE";
    /// the alarm of the night heart scans, only the device support that scheduled it handles it
    public static final String ACTION_NIGHT_SCAN = "nodomain.freeyourgadget.gadgetbridge.ultrahuman.action.NIGHT_SCAN";
    /// the user goes to sleep: starts a series of heart scans, the first one after a delay. Needs no extras, other apps may send it
    /// if the user allowed it in the settings of the ring.
    public static final String ACTION_SLEEP_SCANS_START = "nodomain.freeyourgadget.gadgetbridge.ultrahuman.action.SLEEP_SCANS_START";
    /// the user is awake: ends the series of heart scans. Needs no extras, other apps may send it if the user allowed it in the
    /// settings of the ring.
    public static final String ACTION_SLEEP_SCANS_STOP = "nodomain.freeyourgadget.gadgetbridge.ultrahuman.action.SLEEP_SCANS_STOP";

    public static final String EXTRA_ADDRESS = "address";
    public static final String EXTRA_EXERCISE = "exercise";
    /// one of the HEART_SCAN_STATE_ values
    public static final String EXTRA_HEART_SCAN_STATE = "heart_scan_state";
    /// position in the scan: the highest sample number received so far
    public static final String EXTRA_HEART_SCAN_SAMPLES = "heart_scan_samples";
    /// pulse estimate of a saved scan in bpm, {@code NaN} if there is none
    public static final String EXTRA_HEART_SCAN_PULSE = "heart_scan_pulse";
    /// reply code of a rejected start command
    public static final String EXTRA_HEART_SCAN_CODE = "heart_scan_code";
    /// the number of seconds with movement in a saved scan
    public static final String EXTRA_HEART_SCAN_MOTION = "heart_scan_motion";
    /// the file name of the scan that was saved just now, only in the update that tells it, not when the state is queried
    public static final String EXTRA_HEART_SCAN_FILE = "heart_scan_file";
    /// what started the scan, one of the HEART_SCAN_TRIGGER_ values
    public static final String EXTRA_HEART_SCAN_TRIGGER = "heart_scan_trigger";

    /// the lowest and the highest value of the ring that is a heart rate, 0 and 255 are not readings
    public static final int HEART_RATE_MIN = 1;
    public static final int HEART_RATE_MAX = 254;

    /// activates the airplane mode of the ring. Not tried on firmware 02.01.
    public static final byte OPERATION_ACTIVATE_AIRPLANE_MODE = 0x70;
    /// starts the breathing mode, without argument. The reply is "72 00 01 72" and the stream on UUID_DATA is "72".
    public static final byte OPERATION_BREATHING_START = 0x72;
    public static final byte OPERATION_BREATHING_STOP = 0x74;
    /// d1 and d2 are Gadgetbridge's SpO2 switch. The official app never sends them, and what they change on firmware
    /// 02.01 is not confirmed.
    public static final byte OPERATION_ENABLE_SPO2 = (byte) 0xD1;
    public static final byte OPERATION_DISABLE_SPO2 = (byte) 0xD2;
    /// starts the exercise mode, which streams the heart rate once a second (the live heart rate and the workout of the
    /// official app), optionally with a duration, see EXERCISE_DURATION_SECONDS
    public static final byte OPERATION_EXERCISE_START = 0x62;
    public static final byte OPERATION_EXERCISE_STOP = 0x64;
    /// the index of the oldest history record: {@code 07 00 01 <u16>}
    public static final byte OPERATION_GET_FIRST_RECORDING_NR = 0x07;
    /// the index of the newest history record: {@code 08 00 01 <u16>}
    public static final byte OPERATION_GET_LAST_RECORDING_NR = 0x08;
    /// the history from an index on: {@code 04 <u16 index>}, answered with up to 7 records of 32 bytes per reply
    public static final byte OPERATION_GET_RECORDINGS = 0x04;
    /// asks for the current mode of the ring: {@code 59 00 01 <mode>}
    public static final byte OPERATION_CHECK_DATA = 0x59;
    /// factory reset. Not tried on firmware 02.01.
    public static final byte OPERATION_RESET = (byte) 0x98;
    /// sets the time of the ring, the layout depends on the firmware, see UltrahumanCommands
    public static final byte OPERATION_SETTIME = 0x02;
    /// the raw PPG recording of the "Heart Scan" of the official app, it ends by itself after 60 s
    public static final byte OPERATION_HEART_SCAN_START = 0x66;
    /// operation of the frame on UUID_DATA that ends a heart scan
    public static final byte DATA_HEART_SCAN_END = 0x68;

    // battery modes, hypothesis: critical on/off (D3/D4) and chill on/off (FB/FC) are two independent switches
    public static final byte OPERATION_CRITICAL_MODE_ON = (byte) 0xD3;
    public static final byte OPERATION_CRITICAL_MODE_OFF = (byte) 0xD4;
    public static final byte OPERATION_CHILL_MODE_ON = (byte) 0xFB;
    public static final byte OPERATION_CHILL_MODE_OFF = (byte) 0xFC;

    /// The official app sends a duration in seconds as little-endian uint32 after OPERATION_EXERCISE_START, and the ring
    /// stops by itself after it (observed). A bare OPERATION_EXERCISE_START is accepted too.
    /// GB sends this value on firmware 02.01 and later as a safety net in case the stop command is never sent,
    /// for example after a disconnect. It is 2 hours, near the 7208 s that the official app sends for a workout.
    public static final int EXERCISE_DURATION_SECONDS = 7200;

    /// duration the official app sends for its heart-rate check ("62 5a 00 00 00")
    public static final int HEART_RATE_TEST_DURATION_SECONDS = 90;

    /// Time between stopping one mode and starting the other one. The ring acknowledges a stop before it has left the
    /// mode, and a start in that time is rejected. It was idle 1.5 to 2.4 s after the stop, so this is just above the
    /// longest wait that was seen. The shortest wait that works was not determined.
    public static final int MODE_SWITCH_DELAY_MILLIS = 2500;

    // current mode of the ring, raw[3] of the replies to OPERATION_CHECK_DATA and the start commands
    public static final byte MODE_IDLE = 0x61;
    public static final byte MODE_EXERCISE = 0x62;
    public static final byte MODE_BREATHING = 0x72;

    // raw[3] of the failure replies "62 ff 01 xx" and "72 ff 01 xx" to a start command. Hypothesis from captures, firmware 02.01.42.03:
    /// the breathing mode is active: "62 ff 01 0b" (exercise start) and "72 ff 01 0b" (breathing start)
    public static final byte START_FAILED_BREATHING_ACTIVE = 0x0B;
    /// the exercise mode is still active: "72 ff 01 0a" 9 ms after the acknowledged "64 00 01 62"
    public static final byte START_FAILED_EXERCISE_ACTIVE = 0x0A;

    // values of the device preference PREF_ULTRAHUMAN_BATTERY_MODE, the battery mode the user chose last.
    // It is unset until the user chooses one, as the ring can't tell its current mode.
    /// all sensors, highest battery use
    public static final String BATTERY_MODE_TURBO = "turbo";
    /// the default of the official app, tracks mainly during sleep and rest
    public static final String BATTERY_MODE_CHILL = "chill";
    /// motion only, longest battery life
    public static final String BATTERY_MODE_CRITICAL = "critical";

    /// device preference: index of the last history record that was stored in the database (-1 or unset: none)
    public static final String PREF_LAST_FETCHED_INDEX = "ultrahuman_last_fetched_index";
    /// device preference: when the user went to sleep, in milliseconds since the epoch, the start of the running series of
    /// heart scans (unset or 0: no series runs)
    public static final String PREF_SLEEP_SCAN_START = "ultrahuman_sleep_scan_start";
    /// device preference: the sleep chart was added to the saved chart tabs of this ring (once, see {@link UltrahumanChartTabs})
    public static final String PREF_SLEEP_CHART_ADDED = "ultrahuman_sleep_chart_added";

    /// the heart scan streams 25 samples per second for 60 seconds
    public static final int HEART_SCAN_SAMPLE_RATE_HZ = 25;
    /// 1500: the count in the end frame of every scan that was seen, also of scans with movement of the hand
    public static final int HEART_SCAN_EXPECTED_SAMPLES = 25 * 60;
    /// A heart scan with more seconds of movement than this counts as disturbed: a night scan is tried again, and the
    /// screen shows no pulse estimate for it. The estimate takes the strongest periodic signal of the whole scan, and a
    /// moving hand can be stronger than the pulse.
    public static final int HEART_SCAN_MAX_STILL_MOTION_SECONDS = 5;
    /// raw[3] of the reply that rejects a heart scan when the ring doesn't detect that it is worn (yet). Seen on a ring
    /// that had just been put on and accepted the scan a little later; 0x0A also marks history records without skin contact.
    public static final int HEART_SCAN_REJECTED_NOT_WORN = 0x0A;

    // what started a heart scan, as it is written into the header of the scan file ("# trigger=")
    /// the user started the scan on the heart scan screen
    public static final String HEART_SCAN_TRIGGER_MANUAL = "manual";
    /// the scan was planned by the night heart scans setting
    public static final String HEART_SCAN_TRIGGER_NIGHT = "night";
    /// the scan belongs to the series that the user started by going to sleep
    public static final String HEART_SCAN_TRIGGER_SLEEP = "sleep";

    /// @return {@code true} for the scans that nobody is watching: the scans of the night heart scans and of the series of sleep
    public static boolean isNightTrigger(final String trigger) {
        return HEART_SCAN_TRIGGER_NIGHT.equals(trigger) || HEART_SCAN_TRIGGER_SLEEP.equals(trigger);
    }

    // EXTRA_HEART_SCAN_STATE of ACTION_HEART_SCAN_UPDATE
    /// no scan is running and none ended since the connection
    public static final int HEART_SCAN_STATE_IDLE = 0;
    /// the start command was written, the ring didn't reply yet
    public static final int HEART_SCAN_STATE_STARTING = 1;
    public static final int HEART_SCAN_STATE_RECORDING = 2;
    public static final int HEART_SCAN_STATE_SAVED = 3;
    /// the ring replied with a failure, see EXTRA_HEART_SCAN_CODE
    public static final int HEART_SCAN_STATE_REJECTED = 4;
    /// disconnected, timed out or too incomplete to keep
    public static final int HEART_SCAN_STATE_ABORTED = 5;
    /// the scan is complete but the file could not be written
    public static final int HEART_SCAN_STATE_SAVE_FAILED = 6;

    // status byte (raw[1]) of replies to OPERATION_GET_RECORDINGS
    public static final byte STATUS_NO_DATA = (byte) 0xEE;
    /// requested index is beyond the newest record, nothing new
    public static final byte STATUS_HISTORY_BEYOND_NEWEST = 0x0F;
    /// end of history
    public static final byte STATUS_HISTORY_END = 0x13;

    // The UUIDs of the ring share the base 86f6xxxx-f706-58a0-95b2-1fb9261e4dc7.
    public static final UUID UUID_SERVICE_DATA = UUID.fromString("86f66000-f706-58a0-95b2-1fb9261e4dc7");
    /// notifications of the streams: live heart rate, breathing and heart scan
    public static final UUID UUID_DATA = UUID.fromString("86f66001-f706-58a0-95b2-1fb9261e4dc7");

    public static final UUID UUID_SERVICE_REQUEST = UUID.fromString("86f65000-f706-58a0-95b2-1fb9261e4dc7");
    /// the commands, written without a CRC
    public static final UUID UUID_COMMAND = UUID.fromString("86f65001-f706-58a0-95b2-1fb9261e4dc7");
    /// the replies, as notifications
    public static final UUID UUID_RESPONSE = UUID.fromString("86f65002-f706-58a0-95b2-1fb9261e4dc7");

    public static final UUID UUID_SERVICE_STATE = UUID.fromString("86f61000-f706-58a0-95b2-1fb9261e4dc7");
    /// battery level, charging state and ring temperature, 7 bytes, read and notified
    public static final UUID UUID_STATE = UUID.fromString("86f61001-f706-58a0-95b2-1fb9261e4dc7");

    public static final UUID UUID_SERVICE_TODO = UUID.fromString("86f63000-f706-58a0-95b2-1fb9261e4dc7");
    /// its use is not known, a read returned 5 bytes (hypothesis: sensor addresses and a status)
    public static final UUID UUID_TODO = UUID.fromString("86f63001-f706-58a0-95b2-1fb9261e4dc7");
}
