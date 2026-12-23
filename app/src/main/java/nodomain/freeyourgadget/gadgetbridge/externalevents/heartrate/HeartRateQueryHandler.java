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

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Process;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.IntentCompat;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.ArrayList;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.devices.DeviceCoordinator;
import nodomain.freeyourgadget.gadgetbridge.devices.DeviceManager;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;

/**
 * Answers the queries of other apps for the heart rate and for the devices that may be asked. The decisions are in
 * {@link HeartRateRequestRules}, {@link HeartRateDeviceChoice} and {@link HeartRatePlan}, and the answers are sent by
 * {@link HeartRateResponder}. Everything here runs on the main thread, like the receiver that calls it.
 * <p>
 * Both switches are looked at here, as an app that is not allowed still gets an answer that says so: the global switch of
 * the Intent API and the one of the device. Everything is off until the user turns it on.
 * <p>
 * The order of a heart rate query: who asked ({@link HeartRateRequestRules}), which device answers
 * ({@link HeartRateDeviceChoice}), what is done for it ({@link HeartRatePlan}). A query without a PendingIntent of another
 * app, or that names a device that cannot be asked, is dropped without an answer. Every other query is answered exactly once.
 */
public final class HeartRateQueryHandler {
    private static final Logger LOG = LoggerFactory.getLogger(HeartRateQueryHandler.class);

    private final HeartRateResponder responder;

    public HeartRateQueryHandler(@NonNull final HeartRateResponder responder) {
        this.responder = responder;
    }

    /// A query for the heart rate of a device
    public void onHeartRateQuery(@NonNull final Context context, @NonNull final Intent intent,
                                 @NonNull final HeartRateQueryNames names) {
        final PendingIntent reply;
        final boolean fresh;
        final String address;
        try {
            // the extras come from another app: a damaged one or one of a class that is not known here fails when they are read
            reply = IntentCompat.getParcelableExtra(intent, names.reply, PendingIntent.class);
            // an app that does not say wants a new reading
            fresh = intent.getBooleanExtra(names.fresh, true);
            address = intent.getStringExtra(names.address);
        } catch (final RuntimeException e) {
            LOG.warn("Heart rate query ignored, its extras can't be read: {}", e.toString());
            return;
        }

        final String asker = acceptedAsker(reply, "heart rate query");
        if (asker == null || reply == null) {
            return;
        }

        final DeviceManager deviceManager = GBApplication.app().getDeviceManager();
        final HeartRateDeviceChoice.Choice choice = HeartRateDeviceChoice.choose(isGloballyAllowed(), address,
                candidates(deviceManager.getDevices()));
        if (choice.kind == HeartRateDeviceChoice.Kind.IGNORE) {
            LOG.info("Heart rate query from {} ignored, no device with a heart rate for {}", asker, address);
            return;
        }

        // a device that is gone by now is answered like one that is not allowed, with no health data
        final GBDevice device = choice.device == null ? null : deviceManager.getDeviceByAddress(choice.device.address);
        if (choice.kind == HeartRateDeviceChoice.Kind.DISABLED || device == null) {
            LOG.info("Heart rate query from {}: not allowed", asker);
            responder.send(context, reply, new HeartRateReply(HeartRateStatus.DISABLED, null, null), names);
            return;
        }

        // for the setting that shows who asked, whether it is allowed or not
        GBApplication.getDeviceSpecificSharedPrefs(device.getAddress()).edit()
                .putString(HeartRatePrefs.THIRD_PARTY_APPS_HEART_RATE_LAST_ASKER, asker)
                .putLong(HeartRatePrefs.THIRD_PARTY_APPS_HEART_RATE_LAST_ASKED, System.currentTimeMillis())
                .apply();

        final HeartRatePlan plan = HeartRatePlan.of(choice.device.allowed, choice.device.connected, fresh,
                device.getDeviceCoordinator().supportsHeartRateQuery(device));
        LOG.info("Heart rate query from {} for {}, fresh {}: {}", asker, device.getAliasOrName(), fresh, plan);

        if (plan.status == null) {
            // the device support takes the reading and answers itself
            GBApplication.deviceService(device).onHeartRateQuery(reply, fresh, names);
            return;
        }
        responder.sendWithStored(context, device, reply, plan.status, names);
    }

    /// A query for the devices that may be asked for the heart rate
    public void onDevicesQuery(@NonNull final Context context, @NonNull final Intent intent) {
        final PendingIntent reply;
        try {
            reply = IntentCompat.getParcelableExtra(intent, HeartRateQueryNames.CORE.reply, PendingIntent.class);
        } catch (final RuntimeException e) {
            LOG.warn("Devices query ignored, its extras can't be read: {}", e.toString());
            return;
        }

        final String asker = acceptedAsker(reply, "devices query");
        if (asker == null || reply == null) {
            return;
        }

        // all devices go in; the answer keeps those with a heart rate that the user allowed
        final List<HeartRateDevicesAnswer.Entry> known = new ArrayList<>();
        for (final GBDevice device : GBApplication.app().getDeviceManager().getDevices()) {
            known.add(new HeartRateDevicesAnswer.Entry(device.getAliasOrName(), device.getAddress(), device.getType().name(),
                    device.isInitialized(), device.getDeviceCoordinator().supportsHeartRateMeasurement(device),
                    isAllowed(device)));
        }
        final HeartRateDevicesAnswer answer = HeartRateDevicesAnswer.of(isGloballyAllowed(), known);
        LOG.info("Devices query from {}: {}, {} devices", asker, answer.status, answer.addresses.length);
        responder.sendDevices(context, reply, answer);
    }

    /**
     * @return the app that asked, {@code null} if the query is not looked at
     */
    @Nullable
    private static String acceptedAsker(@Nullable final PendingIntent reply, @NonNull final String query) {
        // the package is null for an app that Gadgetbridge may not see (package visibility), the uid is always known
        final int creatorUid = reply == null ? -1 : reply.getCreatorUid();
        final String asker = HeartRateRequestRules.describeAsker(reply == null ? null : reply.getCreatorPackage(), creatorUid);
        final HeartRateRequestRules.Request request = HeartRateRequestRules.check(reply != null, creatorUid, Process.myUid());
        if (request != HeartRateRequestRules.Request.ACCEPT) {
            LOG.info("{} from {} ignored: {}", query, asker, request);
            return null;
        }
        return asker;
    }

    private static boolean isGloballyAllowed() {
        return GBApplication.getPrefs().getBoolean(HeartRatePrefs.INTENT_API_ALLOW_HEART_RATE, false);
    }

    private static boolean isAllowed(@NonNull final GBDevice device) {
        return GBApplication.getDeviceSpecificSharedPrefs(device.getAddress())
                .getBoolean(HeartRatePrefs.THIRD_PARTY_APPS_HEART_RATE, false);
    }

    @NonNull
    private static List<HeartRateDeviceChoice.Candidate> candidates(@NonNull final List<GBDevice> devices) {
        final List<HeartRateDeviceChoice.Candidate> candidates = new ArrayList<>(devices.size());
        for (final GBDevice device : devices) {
            final DeviceCoordinator coordinator = device.getDeviceCoordinator();
            candidates.add(new HeartRateDeviceChoice.Candidate(device.getAddress(), coordinator.supportsHeartRateMeasurement(device),
                    isAllowed(device), device.isInitialized()));
        }
        return candidates;
    }
}
