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

import android.content.Intent;

import androidx.annotation.NonNull;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The answer to the query for the devices that may be asked for the heart rate: parallel arrays with the name, address, type
 * and connection of every device that the user allowed. It holds no health data, and no device that the user did not allow,
 * so an app learns nothing about the others. The arrays hold only strings and booleans, which any app can read from the
 * extras without a class of ours. Like the answer to a heart rate query it goes into a fill-in intent that holds only the
 * extras.
 */
public final class HeartRateDevicesAnswer {
    public static final String EXTRA_STATUS = "status";
    public static final String EXTRA_DEVICE_NAMES = "deviceNames";
    public static final String EXTRA_DEVICE_ADDRESSES = "deviceAddresses";
    public static final String EXTRA_DEVICE_TYPES = "deviceTypes";
    public static final String EXTRA_DEVICE_CONNECTED = "deviceConnected";

    /// A device that is known to Gadgetbridge, with what the list needs to know about it
    public static final class Entry {
        @NonNull
        public final String name;
        @NonNull
        public final String address;
        /// the name of the device type
        @NonNull
        public final String type;
        public final boolean connected;
        public final boolean supportsHeartRate;
        /// the switch of the device that lets other apps read its heart rate
        public final boolean allowed;

        public Entry(@NonNull final String name, @NonNull final String address, @NonNull final String type,
                     final boolean connected, final boolean supportsHeartRate, final boolean allowed) {
            this.name = name;
            this.address = address;
            this.type = type;
            this.connected = connected;
            this.supportsHeartRate = supportsHeartRate;
            this.allowed = allowed;
        }
    }

    /// OK or DISABLED
    @NonNull
    public final HeartRateStatus status;
    @NonNull
    public final String[] names;
    @NonNull
    public final String[] addresses;
    @NonNull
    public final String[] types;
    @NonNull
    public final boolean[] connected;

    private HeartRateDevicesAnswer(@NonNull final HeartRateStatus status, @NonNull final List<Entry> entries) {
        this.status = status;
        final int size = entries.size();
        names = new String[size];
        addresses = new String[size];
        types = new String[size];
        connected = new boolean[size];
        for (int i = 0; i < size; i++) {
            final Entry entry = entries.get(i);
            names[i] = entry.name;
            addresses[i] = entry.address;
            types[i] = entry.type;
            connected[i] = entry.connected;
        }
    }

    /**
     * @param globalAllowed the switch of the Intent API that lets other apps ask for the heart rate at all
     * @param known         all devices that Gadgetbridge knows, in the order of the device list
     * @return the devices that measure a heart rate and that the user allowed, none at all if the global switch is off
     */
    @NonNull
    public static HeartRateDevicesAnswer of(final boolean globalAllowed, @NonNull final List<Entry> known) {
        if (!globalAllowed) {
            return new HeartRateDevicesAnswer(HeartRateStatus.DISABLED, Collections.emptyList());
        }
        final List<Entry> listed = new ArrayList<>();
        for (final Entry entry : known) {
            if (entry.supportsHeartRate && entry.allowed) {
                listed.add(entry);
            }
        }
        return new HeartRateDevicesAnswer(HeartRateStatus.OK, listed);
    }

    /// Puts the answer into an intent that holds nothing else yet, only the extras are set
    public void writeTo(@NonNull final Intent fillIn) {
        fillIn.putExtra(EXTRA_STATUS, status.name());
        fillIn.putExtra(EXTRA_DEVICE_NAMES, names);
        fillIn.putExtra(EXTRA_DEVICE_ADDRESSES, addresses);
        fillIn.putExtra(EXTRA_DEVICE_TYPES, types);
        fillIn.putExtra(EXTRA_DEVICE_CONNECTED, connected);
    }
}
