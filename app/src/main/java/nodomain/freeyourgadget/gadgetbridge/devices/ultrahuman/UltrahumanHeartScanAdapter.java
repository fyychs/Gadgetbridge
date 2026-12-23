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

import android.content.Context;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.service.devices.ultrahuman.UltrahumanHeartScanFiles;
import nodomain.freeyourgadget.gadgetbridge.util.DateTimeUtils;

/**
 * The saved heart scans, the newest first, each with its labels and a button to edit them, one to share and one to delete it.
 * A row shows what the header of the scan file says (samples, the pulse estimate if the hand was still, seconds with
 * movement) and marks the scans of the night. The list is read from the files again whenever a scan is saved, labelled
 * or deleted, so it is replaced as a whole.
 */
class UltrahumanHeartScanAdapter extends RecyclerView.Adapter<UltrahumanHeartScanAdapter.ScanViewHolder> {
    interface Listener {
        void onLabels(@NonNull UltrahumanHeartScanFiles.Summary scan);

        void onShare(@NonNull UltrahumanHeartScanFiles.Summary scan);

        void onDelete(@NonNull UltrahumanHeartScanFiles.Summary scan, @NonNull String name);
    }

    private final Context context;
    private final Listener listener;
    private final List<UltrahumanHeartScanFiles.Summary> scans = new ArrayList<>();

    UltrahumanHeartScanAdapter(@NonNull final Context context, @NonNull final Listener listener) {
        this.context = context;
        this.listener = listener;
    }

    void setScans(@NonNull final List<UltrahumanHeartScanFiles.Summary> newScans) {
        scans.clear();
        scans.addAll(newScans);
        notifyDataSetChanged();
    }

    @NonNull
    @Override
    public ScanViewHolder onCreateViewHolder(@NonNull final ViewGroup parent, final int viewType) {
        return new ScanViewHolder(LayoutInflater.from(context).inflate(R.layout.item_ultrahuman_heart_scan, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull final ScanViewHolder holder, final int position) {
        final UltrahumanHeartScanFiles.Summary scan = scans.get(position);
        final String name = DateTimeUtils.formatDateTime(new Date(scan.startEpochMillis));

        holder.date.setText(name);
        final String details;
        if (scan.samples < 0) {
            details = "";
        } else if (UltrahumanHeartScanTexts.showsPulse(scan.pulseBpm, scan.motionSeconds)) {
            details = context.getString(R.string.ultrahuman_heart_scan_item_samples_pulse, scan.samples, scan.pulseBpm);
        } else {
            details = context.getString(R.string.ultrahuman_heart_scan_item_samples_no_pulse, scan.samples);
        }
        holder.details.setText(UltrahumanHeartScanTexts.withNight(context,
                UltrahumanHeartScanTexts.withMotion(context, details, scan.motionSeconds), scan.isNight()));

        final String labels = UltrahumanHeartScanTexts.describe(context, scan.labels);
        holder.labels.setText(labels);
        holder.labels.setVisibility(labels.isEmpty() ? View.GONE : View.VISIBLE);

        holder.editLabels.setOnClickListener(v -> listener.onLabels(scan));
        holder.share.setOnClickListener(v -> listener.onShare(scan));
        holder.delete.setOnClickListener(v -> listener.onDelete(scan, name));
    }

    @Override
    public int getItemCount() {
        return scans.size();
    }

    static class ScanViewHolder extends RecyclerView.ViewHolder {
        final TextView date;
        final TextView details;
        final TextView labels;
        final View editLabels;
        final View share;
        final View delete;

        ScanViewHolder(@NonNull final View itemView) {
            super(itemView);
            date = itemView.findViewById(R.id.ultrahuman_heart_scan_item_date);
            details = itemView.findViewById(R.id.ultrahuman_heart_scan_item_details);
            labels = itemView.findViewById(R.id.ultrahuman_heart_scan_item_labels);
            editLabels = itemView.findViewById(R.id.ultrahuman_heart_scan_item_labels_button);
            share = itemView.findViewById(R.id.ultrahuman_heart_scan_item_share);
            delete = itemView.findViewById(R.id.ultrahuman_heart_scan_item_delete);
        }
    }
}
