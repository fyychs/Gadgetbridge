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

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.time.Instant;
import java.time.ZoneId;

import nodomain.freeyourgadget.gadgetbridge.BuildConfig;
import nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants;
import nodomain.freeyourgadget.gadgetbridge.util.AndroidUtils;

/**
 * Takes the night heart scans: it sets an alarm for the next planned scan, starts the scan when the alarm goes off and
 * decides what happens next, see {@link UltrahumanNightScanPlanner} for the times and {@link UltrahumanNightScanRules}
 * for the decisions. It is silent: nothing is shown to the user.
 * <p>
 * The ring measures a scan only when told to, so Gadgetbridge starts each one itself and the ring must be connected at that
 * time. The official app offers several readings a night too, and how it triggers them is not known. The night scans
 * follow the idea, not a protocol: they are ordinary heart scans that are started at planned times, six by default
 * and spread over the night. They are off until the user switches them on.
 * <p>
 * The scans are planned by one of two sources. The time window of the night heart scans is the one that is always there
 * if it is switched on. A series that the user starts by going to sleep, see {@link UltrahumanSleepScanPlanner}, replaces
 * it until the series is over or the user is awake. The start of a series is kept in the device preferences, so it
 * goes on after a restart, but only with the scans that are still to come.
 * <p>
 * There is one alarm at a time, which is either the next planned scan or the postponed or repeated try of the
 * current one. While a scan runs the alarm of the next planned scan is set already, so a scan that never reports
 * its end can't stop the night. Scans that were missed because the ring was not connected, or the alarm came too
 * late, are not made up for.
 * <p>
 * The state is only used on the main thread, to which everything that comes from other threads is posted.
 * The alarm is a broadcast to this class, which receives it with a receiver that is not exported, so other apps can't
 * start a scan. The same receiver notices changes of the time and the time zone: the alarm is set for a point in time
 * that is worked out from the local time of the night, which changes with them.
 */
final class UltrahumanNightScan {
    private static final Logger LOG = LoggerFactory.getLogger(UltrahumanNightScan.class);

    /// the ring replies to the start within 20 s and a scan ends within 75 s after that at the latest, see the session:
    /// the two add up to 95 s, so 100 s cover a whole scan
    private static final long WAKE_LOCK_MILLIS = 100_000;
    /// An alarm that goes off more than this before the time that is waited for is not the one that is waited for: it is ignored
    /// and the plan is made again.
    private static final long EARLY_TOLERANCE_MILLIS = 60_000;

    /// The scan the alarm is set for
    private static final class Pending {
        /// what the scan is for, {@code HEART_SCAN_TRIGGER_NIGHT} for the time window and {@code _SLEEP} for the series
        final String trigger;
        /// the end of the slot of the planned scan: a retry has to start before it
        final long slotEndMillis;
        /// the time of the planned scan this try belongs to
        final long plannedMillis;
        /// 1 for the planned scan, 2 for its retry
        final int attempt;
        /// the scan waited once already because the ring was busy
        final boolean postponed;
        /// when the alarm goes off
        final long atMillis;

        Pending(@NonNull final String trigger, final long plannedMillis, final long slotEndMillis, final int attempt,
                final boolean postponed, final long atMillis) {
            this.trigger = trigger;
            this.plannedMillis = plannedMillis;
            this.slotEndMillis = slotEndMillis;
            this.attempt = attempt;
            this.postponed = postponed;
            this.atMillis = atMillis;
        }

        Pending postponedTo(final long at) {
            return new Pending(trigger, plannedMillis, slotEndMillis, attempt, true, at);
        }

        Pending retry(final long at) {
            return new Pending(trigger, plannedMillis, slotEndMillis, attempt + 1, false, at);
        }
    }

    private final UltrahumanDeviceSupport support;
    private final Context context;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final BroadcastReceiver receiver = new BroadcastReceiver() {
        @Override
        public void onReceive(final Context context, final Intent intent) {
            UltrahumanNightScan.this.onReceive(intent);
        }
    };

    private boolean registered;
    private volatile boolean disposed;

    // main thread only
    /// the alarm that is set, {@code null} if none is
    @Nullable
    private Pending pending;
    /// the scan on the ring, {@code null} if none of the night scans runs
    @Nullable
    private Pending running;

    UltrahumanNightScan(@NonNull final UltrahumanDeviceSupport support) {
        this.support = support;
        this.context = support.getContext();
    }

    /// The device was initialized: the next scan in the future is planned, scans that were due meanwhile are missed.
    void onInitialized() {
        handler.post(() -> {
            if (disposed) {
                return;
            }
            schedule(true);
        });
    }

    /// The settings were changed: what was planned and what runs is forgotten and the next scan is planned again.
    void onSettingsChanged() {
        handler.post(() -> {
            if (disposed) {
                return;
            }
            pending = null;
            running = null;
            schedule(false);
        });
    }

    /// The user goes to sleep: a series of scans starts, which replaces the scans of the time window until it is over.
    /// Other apps can send this too, if the user allowed it (see {@link UltrahumanAppAccess}), so the names of the actions are
    /// an interface for them and stay as they are. A start while a series runs is ignored, so an app that sends it twice
    /// doesn't move the series back.
    void onSleepStart() {
        handler.post(() -> {
            if (disposed) {
                return;
            }
            final long now = System.currentTimeMillis();
            if (readSleepPlanner(now) != null) {
                LOG.info("UH>>GB sleep scans are running already, the start is ignored");
            } else {
                LOG.info("UH>>GB sleep scans start");
                UltrahumanSleepScanSettings.saveStart(support.getDevicePrefs(), now);
                // a scan of the time window that is running ends without a retry
                pending = null;
                running = null;
                schedule(false);
            }
            // the heart scan screen shows what the series does
            support.publishHeartScan();
        });
    }

    /// The user is awake: the series ends, the time window goes on. A scan of the series that is running ends without a retry.
    /// A stop without a series is ignored.
    void onSleepStop() {
        handler.post(() -> {
            if (disposed) {
                return;
            }
            if (readSleepPlanner(System.currentTimeMillis()) == null) {
                LOG.info("UH>>GB no sleep scans are running, the stop is ignored");
            } else {
                LOG.info("UH>>GB sleep scans stop");
                UltrahumanSleepScanSettings.clearStart(support.getDevicePrefs());
                pending = null;
                running = null;
                schedule(false);
            }
            support.publishHeartScan();
        });
    }

    /// Stops everything: the alarm is cancelled and nothing is received any more.
    void dispose() {
        disposed = true;
        handler.removeCallbacksAndMessages(null);
        unregister();
        cancel();
    }

    /// A scan of Gadgetbridge has ended, on the main thread. Only the scans of this class are of interest.
    void onScanEnded(@NonNull final String trigger, final int attempt, final int state, final int motionSeconds) {
        final Pending scan = running;
        if (disposed || scan == null || !scan.trigger.equals(trigger) || attempt != scan.attempt) {
            return;
        }
        running = null;

        LOG.info("UH>>GB {} scan {} ended with state {}, {} s with movement", scan.trigger, attempt, state, motionSeconds);
        if (!isWanted(scan, System.currentTimeMillis())) {
            return;
        }
        final long retryAt = UltrahumanNightScanRules.retryAt(attempt, state, motionSeconds, System.currentTimeMillis(), scan.slotEndMillis);
        if (retryAt >= 0) {
            // the retry goes before the next planned scan, which is in the next slot
            pending = scan.retry(retryAt);
            arm(pending);
        }
    }

    private void onReceive(@NonNull final Intent intent) {
        final String action = intent.getAction();
        if (disposed || action == null) {
            return;
        }

        if (UltrahumanConstants.ACTION_NIGHT_SCAN.equals(action)) {
            final String address = intent.getStringExtra(UltrahumanConstants.EXTRA_ADDRESS);
            if (address != null && address.equalsIgnoreCase(support.getDevice().getAddress())) {
                onAlarm();
            }
        } else {
            // the time or the time zone changed: the planned times are other points in time now
            LOG.info("UH>>GB night scans are planned again, {}", action);
            pending = null;
            schedule(false);
        }
    }

    private void onAlarm() {
        final Pending current = pending;
        final long now = System.currentTimeMillis();
        if (current == null || now + EARLY_TOLERANCE_MILLIS < current.atMillis) {
            // not the alarm that was waited for: the plan is made again, and a retry that is still to come is kept
            schedule(true);
            return;
        }
        pending = null;

        if (!isWanted(current, now)) {
            schedule(false);
            return;
        }
        if (!support.isReadyForHeartScan()) {
            LOG.info("UH>>GB night scan missed, the ring is not connected");
            schedule(false);
            return;
        }

        switch (UltrahumanNightScanRules.onAlarm(now, current.slotEndMillis, current.postponed, support.isNightScanBusy())) {
            case START:
                start(current);
                break;
            case POSTPONE:
                LOG.info("UH>>GB night scan postponed, the ring is busy");
                pending = current.postponedTo(now + UltrahumanNightScanRules.POSTPONE_MILLIS);
                arm(pending);
                break;
            default:
                LOG.info("UH>>GB night scan skipped, the ring is busy or the time for it is over");
                schedule(false);
                break;
        }
    }

    private void start(@NonNull final Pending scan) {
        // the CPU must not go to sleep before the scan is done
        AndroidUtils.acquirePartialWakeLock(context, "UltrahumanNightScan", WAKE_LOCK_MILLIS);

        running = scan;
        // the alarm of the next planned scan is set before the scan, so nothing depends on its end
        schedule(false);
        LOG.info("UH>>GB starting {} scan, try {}", scan.trigger, scan.attempt);
        if (!support.startNightScan(scan.trigger, scan.attempt)) {
            running = null;
            LOG.info("UH>>GB night scan could not be started");
        }
    }

    /**
     * Sets the alarm for what is waited for next.
     *
     * @param keepPending {@code true} to keep a postponed or repeated try that is still to come
     */
    private void schedule(final boolean keepPending) {
        final long now = System.currentTimeMillis();
        final UltrahumanSleepScanPlanner sleep = readSleepPlanner(now);
        final UltrahumanNightScanPlanner window = readPlanner();
        if (sleep == null && window == null) {
            // with the night scans off there is no alarm and no receiver, so this class costs nothing
            LOG.info("UH>>GB night scans are off");
            pending = null;
            running = null;
            cancel();
            unregister();
            return;
        }
        register();

        if (!keepPending || pending == null || pending.atMillis <= now) {
            pending = pendingOf(UltrahumanNightScanRules.planNext(sleep, window, Instant.ofEpochMilli(now)));
        }
        if (pending == null) {
            if (sleep == null) {
                LOG.warn("UH>>GB no night scan can be planned");
            } else {
                LOG.info("UH>>GB all sleep scans are taken, no scan is planned");
            }
            cancel();
            return;
        }
        arm(pending);
    }

    @Nullable
    private static Pending pendingOf(@Nullable final UltrahumanNightScanRules.Planned planned) {
        if (planned == null) {
            return null;
        }
        final long at = planned.at.toEpochMilli();
        // the end of a slot that the planner can't tell is taken as the planned time itself: such a scan has no room for a
        // retry, and it is skipped when its alarm goes off
        return new Pending(planned.trigger, at, planned.slotEnd == null ? at : planned.slotEnd.toEpochMilli(), 1, false, at);
    }

    /// @return {@code true} if what the scan belongs to is still on: the series that runs or the time window that is switched on
    private boolean isWanted(@NonNull final Pending scan, final long now) {
        return UltrahumanConstants.HEART_SCAN_TRIGGER_SLEEP.equals(scan.trigger) ? readSleepPlanner(now) != null : readPlanner() != null;
    }

    @Nullable
    private UltrahumanNightScanPlanner readPlanner() {
        return UltrahumanNightScanSettings.read(support.getDevicePrefs()).planner(ZoneId.systemDefault());
    }

    /// @return the planner of the series that runs, {@code null} if none does. A series that is over is forgotten.
    @Nullable
    private UltrahumanSleepScanPlanner readSleepPlanner(final long now) {
        final UltrahumanSleepScanSettings settings = UltrahumanSleepScanSettings.read(support.getDevicePrefs());
        final UltrahumanSleepScanPlanner planner = settings.planner(now);
        if (planner == null && settings.hasStart()) {
            LOG.info("UH>>GB the sleep scans are over");
            UltrahumanSleepScanSettings.clearStart(support.getDevicePrefs());
        }
        return planner;
    }

    private void arm(@NonNull final Pending scan) {
        final AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        final PendingIntent alarm = alarmIntent();

        // At night the phone is in Doze. An exact alarm that is allowed while idle goes off on time, but needs a permission that
        // the user may not have granted (Android 12 and later). Without it the alarm is inexact and limited in Doze, so the
        // scan may be late and its slot over by then. RTC, the wall clock, because the plan is made in local time and is made
        // again when the clock or the time zone changes.
        boolean exact = false;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()) {
            try {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, scan.atMillis, alarm);
                exact = true;
            } catch (final SecurityException e) {
                LOG.warn("UH>>GB no exact alarm for the night scan", e);
            }
        }
        if (!exact) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, scan.atMillis, alarm);
        }
        LOG.info("UH>>GB {} scan try {} of the one planned for {} is set for {} (exact: {})",
                scan.trigger, scan.attempt, Instant.ofEpochMilli(scan.plannedMillis), Instant.ofEpochMilli(scan.atMillis), exact);
    }

    private void cancel() {
        final AlarmManager alarmManager = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        alarmManager.cancel(alarmIntent());
    }

    /// The same for every call, so it replaces and cancels the alarm of the last call. The request code tells the rings apart.
    @NonNull
    private PendingIntent alarmIntent() {
        final String address = support.getDevice().getAddress();
        final Intent intent = new Intent(UltrahumanConstants.ACTION_NIGHT_SCAN);
        intent.setPackage(BuildConfig.APPLICATION_ID);
        intent.putExtra(UltrahumanConstants.EXTRA_ADDRESS, address);
        return PendingIntent.getBroadcast(context, ("ultrahuman_night_scan:" + address).hashCode(), intent, PendingIntent.FLAG_IMMUTABLE);
    }

    private synchronized void register() {
        if (registered) {
            return;
        }
        final IntentFilter filter = new IntentFilter();
        filter.addAction(UltrahumanConstants.ACTION_NIGHT_SCAN);
        filter.addAction(Intent.ACTION_TIME_CHANGED);
        filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED);
        registered = true;
    }

    private synchronized void unregister() {
        if (registered) {
            registered = false;
            context.unregisterReceiver(receiver);
        }
    }
}
