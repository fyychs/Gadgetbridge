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

package nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Bundle;
import android.view.Menu;
import android.view.MenuInflater;
import android.view.MenuItem;
import android.view.View;
import android.widget.Button;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.core.view.MenuProvider;
import androidx.localbroadcastmanager.content.LocalBroadcastManager;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.io.IOException;
import java.time.Instant;
import java.time.ZoneId;
import java.util.Collections;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.GBApplication;
import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.activities.AbstractGBActivity;
import nodomain.freeyourgadget.gadgetbridge.impl.GBDevice;
import nodomain.freeyourgadget.gadgetbridge.service.devices.ultrahuman.UltrahumanHeartScanFiles;
import nodomain.freeyourgadget.gadgetbridge.service.devices.ultrahuman.UltrahumanHeartScanArchive;
import nodomain.freeyourgadget.gadgetbridge.service.devices.ultrahuman.UltrahumanNightScanSettings;
import nodomain.freeyourgadget.gadgetbridge.service.devices.ultrahuman.UltrahumanSleepScanPlanner;
import nodomain.freeyourgadget.gadgetbridge.service.devices.ultrahuman.UltrahumanSleepScanSettings;
import nodomain.freeyourgadget.gadgetbridge.util.AndroidUtils;
import nodomain.freeyourgadget.gadgetbridge.util.GB;

/**
 * Starts a heart scan, shows how it goes and lists the saved scans. The scan itself belongs to the device support,
 * so it goes on when the screen is left.
 * <p>
 * There is no stop button: the ring has no stop command and always ends a scan by itself after 60 s. The progress is the
 * number of samples, 25 for every second of the scan. The screen also starts and ends the series of scans after going to
 * sleep, with the same actions that other apps can send, and shows what the night scans plan.
 */
public class UltrahumanHeartScanActivity extends AbstractGBActivity implements MenuProvider, UltrahumanHeartScanAdapter.Listener {
    private static final Logger LOG = LoggerFactory.getLogger(UltrahumanHeartScanActivity.class);

    /// the folder in the cache for the zip of all scans, under the one for raw files that the file provider shares
    private static final String ARCHIVE_DIRECTORY = "raw/heart_scans";

    private final ScanUpdateReceiver UpdateReceiver = new ScanUpdateReceiver();

    private GBDevice Device;
    private Button UiStart;
    private Button UiSleep;
    private ProgressBar UiProgress;
    private TextView UiStatus;
    private TextView UiNight;
    private TextView UiEmpty;
    private UltrahumanHeartScanAdapter Adapter;

    private List<UltrahumanHeartScanFiles.Summary> Scans = Collections.emptyList();
    /// while the zip of all scans is written; a second tap would write the same file at the same time
    private boolean Packing;

    // what the device support published last
    private int ScanState = UltrahumanConstants.HEART_SCAN_STATE_IDLE;
    private int ScanSamples;
    private double ScanPulse = Double.NaN;
    private int ScanMotion;
    private int ScanCode;

    @Override
    protected void onCreate(final Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        Device = getIntent().getParcelableExtra(GBDevice.EXTRA_DEVICE);
        if (Device == null) {
            LOG.error("UH>>GB heart scan screen started without a device");
            finish();
            return;
        }

        setContentView(R.layout.activity_ultrahuman_heart_scan);
        addMenuProvider(this);

        UiStart = findViewById(R.id.ultrahuman_heart_scan_start);
        UiSleep = findViewById(R.id.ultrahuman_heart_scan_sleep);
        UiProgress = findViewById(R.id.ultrahuman_heart_scan_progress);
        UiStatus = findViewById(R.id.ultrahuman_heart_scan_status);
        UiNight = findViewById(R.id.ultrahuman_heart_scan_night);
        UiEmpty = findViewById(R.id.ultrahuman_heart_scan_empty);

        UiProgress.setMax(UltrahumanConstants.HEART_SCAN_EXPECTED_SAMPLES);
        UiStart.setOnClickListener(v -> sendToDevice(UltrahumanConstants.ACTION_HEART_SCAN_START));
        // the device support tells the new state when it has handled the broadcast, which updates the screen
        UiSleep.setOnClickListener(v -> sendToDevice(sleepScans() == null
                ? UltrahumanConstants.ACTION_SLEEP_SCANS_START : UltrahumanConstants.ACTION_SLEEP_SCANS_STOP));

        Adapter = new UltrahumanHeartScanAdapter(this, this);
        final RecyclerView list = findViewById(R.id.ultrahuman_heart_scan_list);
        list.setLayoutManager(new LinearLayoutManager(this));
        list.setAdapter(Adapter);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (Device == null) {
            return;
        }

        final IntentFilter filter = new IntentFilter();
        filter.addAction(UltrahumanConstants.ACTION_HEART_SCAN_UPDATE);
        filter.addAction(GBDevice.ACTION_DEVICE_CHANGED);
        LocalBroadcastManager.getInstance(getApplicationContext()).registerReceiver(UpdateReceiver, filter);

        loadScans();
        updateUi();
        // a scan goes on when the screen is left: ask the device support what it is doing, nothing goes to the ring
        sendToDevice(UltrahumanConstants.ACTION_HEART_SCAN_QUERY);
    }

    @Override
    protected void onStop() {
        LocalBroadcastManager.getInstance(getApplicationContext()).unregisterReceiver(UpdateReceiver);
        super.onStop();
    }

    /// A local broadcast: it reaches the device support of this app only, and the one that another app sends needs a switch
    private void sendToDevice(final String action) {
        final Intent intent = new Intent(action);
        intent.putExtra(UltrahumanConstants.EXTRA_ADDRESS, Device.getAddress());
        LocalBroadcastManager.getInstance(getApplicationContext()).sendBroadcast(intent);
    }

    private void loadScans() {
        try {
            final File exportDirectory = Device.getDeviceCoordinator().getWritableExportDirectory(Device, false);
            Scans = UltrahumanHeartScanFiles.list(UltrahumanHeartScanFiles.getDirectory(exportDirectory));
        } catch (final IOException e) {
            LOG.warn("UH>>GB cannot list the heart scans", e);
            Scans = Collections.emptyList();
        }
        Adapter.setScans(Scans);
        UiEmpty.setVisibility(Scans.isEmpty() ? View.VISIBLE : View.GONE);
        invalidateMenu();
    }

    /// @return the series of scans that runs after the user went to sleep, {@code null} if none does
    private UltrahumanSleepScanPlanner sleepScans() {
        return UltrahumanSleepScanSettings.read(GBApplication.getDevicePrefs(Device)).planner(System.currentTimeMillis());
    }

    private void updateUi() {
        final boolean connected = Device.getState().equalsOrHigherThan(GBDevice.State.INITIALIZED);
        final boolean running = ScanState == UltrahumanConstants.HEART_SCAN_STATE_STARTING
                || ScanState == UltrahumanConstants.HEART_SCAN_STATE_RECORDING;

        // no stop: a scan runs its 60 s, so the button waits for its end
        UiStart.setEnabled(connected && !running);

        final int progress;
        switch (ScanState) {
            case UltrahumanConstants.HEART_SCAN_STATE_RECORDING:
                progress = ScanSamples;
                break;
            case UltrahumanConstants.HEART_SCAN_STATE_SAVED:
                progress = UltrahumanConstants.HEART_SCAN_EXPECTED_SAMPLES;
                break;
            default:
                progress = 0;
                break;
        }
        UiProgress.setProgress(progress);

        UiStatus.setText(statusText(connected));

        final Instant now = Instant.now();
        final ZoneId zone = ZoneId.systemDefault();
        final UltrahumanSleepScanPlanner sleep = sleepScans();
        UiSleep.setText(sleep == null ? R.string.ultrahuman_heart_scan_going_to_sleep : R.string.ultrahuman_heart_scan_awake);
        // the action is handled by the device support of the connected ring
        UiSleep.setEnabled(connected);

        // the series replaces the scans of the time window while it runs
        final String night;
        if (sleep != null) {
            night = UltrahumanHeartScanTexts.sleepScans(this, sleep, now, zone);
        } else {
            night = UltrahumanHeartScanTexts.nightScans(this, UltrahumanNightScanSettings.read(GBApplication.getDevicePrefs(Device)).planner(zone), now);
        }
        UiNight.setText(night);
        UiNight.setVisibility(night.isEmpty() ? View.GONE : View.VISIBLE);
    }

    private String statusText(final boolean connected) {
        switch (ScanState) {
            case UltrahumanConstants.HEART_SCAN_STATE_STARTING:
                return getString(R.string.ultrahuman_heart_scan_status_starting);
            case UltrahumanConstants.HEART_SCAN_STATE_RECORDING:
                return getString(R.string.ultrahuman_heart_scan_status_recording, ScanSamples / UltrahumanConstants.HEART_SCAN_SAMPLE_RATE_HZ);
            case UltrahumanConstants.HEART_SCAN_STATE_SAVED:
                final String saved = UltrahumanHeartScanTexts.showsPulse(ScanPulse, ScanMotion)
                        ? getString(R.string.ultrahuman_heart_scan_status_saved, ScanPulse)
                        : getString(R.string.ultrahuman_heart_scan_status_saved_no_pulse);
                return UltrahumanHeartScanTexts.withMotion(this, saved, ScanMotion);
            case UltrahumanConstants.HEART_SCAN_STATE_REJECTED:
                final int reason = UltrahumanHeartScanTexts.rejectionReason(ScanCode);
                return reason != 0 ? getString(reason) : getString(R.string.ultrahuman_heart_scan_status_rejected, ScanCode);
            case UltrahumanConstants.HEART_SCAN_STATE_ABORTED:
                return getString(R.string.ultrahuman_heart_scan_status_aborted);
            case UltrahumanConstants.HEART_SCAN_STATE_SAVE_FAILED:
                return getString(R.string.ultrahuman_heart_scan_status_save_failed);
            default:
                return getString(connected ? R.string.ultrahuman_heart_scan_status_ready : R.string.device_not_connected);
        }
    }

    @Override
    public void onLabels(@NonNull final UltrahumanHeartScanFiles.Summary scan) {
        UltrahumanHeartScanLabelsDialog.show(this, scan, this::loadScans);
    }

    /// The official app asks right after a measurement, so the labels of a scan that was just saved are asked for too,
    /// except for the scans of the night, which nobody is watching.
    private void askForLabels(@NonNull final String fileName) {
        if (isFinishing() || isDestroyed()) {
            return;
        }
        for (final UltrahumanHeartScanFiles.Summary scan : Scans) {
            if (scan.file.getName().equals(fileName)) {
                onLabels(scan);
                return;
            }
        }
    }

    @Override
    public void onShare(@NonNull final UltrahumanHeartScanFiles.Summary scan) {
        share(Collections.singletonList(scan.file), UltrahumanHeartScanFiles.MIME_TYPE);
    }

    @Override
    public void onDelete(@NonNull final UltrahumanHeartScanFiles.Summary scan, @NonNull final String name) {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.delete)
                // an existing confirmation text of Gadgetbridge, which takes the name of the thing that is deleted
                .setMessage(getString(R.string.music_delete_confirm_description, name))
                .setIcon(R.drawable.ic_warning)
                .setPositiveButton(android.R.string.yes, (dialog, whichButton) -> {
                    if (!scan.file.delete()) {
                        LOG.warn("UH>>GB could not delete {}", scan.file.getName());
                    }
                    loadScans();
                })
                .setNegativeButton(android.R.string.no, null)
                .show();
    }

    private void share(final List<File> files, final String mimeType) {
        try {
            AndroidUtils.shareFiles(this, files, mimeType);
        } catch (final IOException | IllegalArgumentException e) {
            GB.toast(this, getString(R.string.activity_error_share_failed), Toast.LENGTH_LONG, GB.ERROR, e);
        }
    }

    @Override
    public void onCreateMenu(@NonNull final Menu menu, @NonNull final MenuInflater menuInflater) {
        menuInflater.inflate(R.menu.menu_ultrahuman_heart_scan, menu);
    }

    @Override
    public void onPrepareMenu(@NonNull final Menu menu) {
        final MenuItem shareAll = menu.findItem(R.id.ultrahuman_heart_scan_share_all);
        if (shareAll != null) {
            shareAll.setVisible(!Scans.isEmpty());
        }
    }

    @Override
    public boolean onMenuItemSelected(@NonNull final MenuItem menuItem) {
        if (menuItem.getItemId() == R.id.ultrahuman_heart_scan_share_all) {
            shareAll();
            return true;
        }
        return false;
    }

    /// All scans and the index file with a row per scan in one zip file. It lies in the cache folder for raw files, which
    /// the file provider shares, and is written in the background: many scans take a moment to pack.
    private void shareAll() {
        final List<UltrahumanHeartScanFiles.Summary> scans = Scans;
        if (scans.isEmpty() || Packing) {
            return;
        }
        Packing = true;
        final File directory = new File(getCacheDir(), ARCHIVE_DIRECTORY);
        new Thread(() -> {
            try {
                final File archive = UltrahumanHeartScanArchive.write(directory, scans, ZoneId.systemDefault());
                runOnUiThread(() -> {
                    Packing = false;
                    if (!isFinishing() && !isDestroyed()) {
                        share(Collections.singletonList(archive), UltrahumanHeartScanArchive.MIME_TYPE);
                    }
                });
            } catch (final IOException e) {
                LOG.warn("UH>>GB cannot pack the heart scans", e);
                runOnUiThread(() -> {
                    Packing = false;
                    GB.toast(this, getString(R.string.activity_error_share_failed), Toast.LENGTH_LONG, GB.ERROR, e);
                });
            }
        }, "UltrahumanHeartScanArchive").start();
    }

    /// Takes the state of the heart scan from the device support and the state of the device from the device list, both as
    /// local broadcasts, and ignores those of other rings
    private class ScanUpdateReceiver extends BroadcastReceiver {
        @Override
        public void onReceive(final Context context, final Intent intent) {
            final String action = intent.getAction();
            if (action == null) {
                return;
            }

            if (GBDevice.ACTION_DEVICE_CHANGED.equals(action)) {
                final GBDevice changed = intent.getParcelableExtra(GBDevice.EXTRA_DEVICE);
                if (changed != null && changed.getAddress().equalsIgnoreCase(Device.getAddress())) {
                    Device = changed;
                    updateUi();
                }
                return;
            }

            final String address = intent.getStringExtra(UltrahumanConstants.EXTRA_ADDRESS);
            if (address == null || !address.equalsIgnoreCase(Device.getAddress())) {
                // the scan of another ring
                return;
            }

            final int previous = ScanState;
            ScanState = intent.getIntExtra(UltrahumanConstants.EXTRA_HEART_SCAN_STATE, UltrahumanConstants.HEART_SCAN_STATE_IDLE);
            ScanSamples = intent.getIntExtra(UltrahumanConstants.EXTRA_HEART_SCAN_SAMPLES, 0);
            ScanPulse = intent.getDoubleExtra(UltrahumanConstants.EXTRA_HEART_SCAN_PULSE, Double.NaN);
            ScanMotion = intent.getIntExtra(UltrahumanConstants.EXTRA_HEART_SCAN_MOTION, 0);
            ScanCode = intent.getIntExtra(UltrahumanConstants.EXTRA_HEART_SCAN_CODE, 0);
            // only the update that tells that a scan was saved just now has the file, not the ones that repeat the state
            final String savedFile = intent.getStringExtra(UltrahumanConstants.EXTRA_HEART_SCAN_FILE);
            final boolean night = UltrahumanConstants.isNightTrigger(intent.getStringExtra(UltrahumanConstants.EXTRA_HEART_SCAN_TRIGGER));

            // the list is out of date when a scan was saved just now, or when the screen was opened after one was saved; a
            // repeated "saved" state of a query changes nothing
            if (ScanState == UltrahumanConstants.HEART_SCAN_STATE_SAVED && (previous != ScanState || savedFile != null)) {
                loadScans();
            }
            updateUi();
            if (ScanState == UltrahumanConstants.HEART_SCAN_STATE_SAVED && savedFile != null && !night) {
                askForLabels(savedFile);
            }
        }
    }
}
