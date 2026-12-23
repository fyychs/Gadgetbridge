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

import android.app.Activity;
import android.text.InputFilter;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;

import com.google.android.material.chip.Chip;
import com.google.android.material.chip.ChipGroup;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.R;
import nodomain.freeyourgadget.gadgetbridge.service.devices.ultrahuman.UltrahumanHeartScanFiles;
import nodomain.freeyourgadget.gadgetbridge.service.devices.ultrahuman.UltrahumanHeartScanLabels;
import nodomain.freeyourgadget.gadgetbridge.util.GB;

/**
 * The dialog for the labels of a heart scan: the activity right before it, the symptoms during it and a note.
 * It is filled in from the file, and Save writes the labels into the header of the file.
 * <p>
 * The two questions are those of the official app after a measurement: one activity, several symptoms.
 * The dialog only shows the keys this version knows, and what a file has beyond them is kept when it is saved, see
 * {@link UltrahumanHeartScanLabels#edited}.
 */
final class UltrahumanHeartScanLabelsDialog {
    private static final Logger LOG = LoggerFactory.getLogger(UltrahumanHeartScanLabelsDialog.class);

    private final Activity activity;
    private final UltrahumanHeartScanFiles.Summary scan;
    private final Runnable onSaved;

    private ChipGroup activityGroup;
    private ChipGroup symptomsGroup;
    private TextInputEditText noteField;
    /// {@code true} while the chips are set from the code, so that this doesn't trigger the rules again
    private boolean updating;

    private UltrahumanHeartScanLabelsDialog(@NonNull final Activity activity, @NonNull final UltrahumanHeartScanFiles.Summary scan,
                                            @NonNull final Runnable onSaved) {
        this.activity = activity;
        this.scan = scan;
        this.onSaved = onSaved;
    }

    /**
     * @param onSaved called after the labels were written to the file, not if nothing changed or the dialog was cancelled
     */
    static void show(@NonNull final Activity activity, @NonNull final UltrahumanHeartScanFiles.Summary scan, @NonNull final Runnable onSaved) {
        new UltrahumanHeartScanLabelsDialog(activity, scan, onSaved).show();
    }

    private void show() {
        final View view = LayoutInflater.from(activity).inflate(R.layout.dialog_ultrahuman_heart_scan_labels, null);
        activityGroup = view.findViewById(R.id.ultrahuman_heart_scan_labels_activity);
        symptomsGroup = view.findViewById(R.id.ultrahuman_heart_scan_labels_symptoms);
        noteField = view.findViewById(R.id.ultrahuman_heart_scan_labels_note);

        noteField.setFilters(new InputFilter[]{new InputFilter.LengthFilter(UltrahumanHeartScanLabels.MAX_NOTE_LENGTH)});
        noteField.setText(scan.labels.getNote());

        final String shownActivity = scan.labels.getKnownActivity();
        for (final String key : UltrahumanHeartScanLabels.ACTIVITIES) {
            addChip(activityGroup, key, UltrahumanHeartScanTexts.activityName(key)).setChecked(key.equals(shownActivity));
        }

        final List<String> shownSymptoms = scan.labels.getKnownSymptoms();
        for (final String key : UltrahumanHeartScanLabels.SYMPTOMS) {
            final Chip chip = addChip(symptomsGroup, key, UltrahumanHeartScanTexts.symptomName(key));
            chip.setChecked(shownSymptoms.contains(key));
            chip.setOnCheckedChangeListener((button, checked) -> onSymptomToggled((String) button.getTag(), checked));
        }

        new MaterialAlertDialogBuilder(activity)
                .setTitle(R.string.ultrahuman_heart_scan_labels)
                .setView(view)
                .setPositiveButton(R.string.save, (dialog, which) -> save())
                .setNegativeButton(R.string.cancel, null)
                .show();
    }

    private Chip addChip(@NonNull final ChipGroup group, @NonNull final String key, @StringRes final int name) {
        final Chip chip = (Chip) LayoutInflater.from(activity).inflate(R.layout.item_ultrahuman_heart_scan_label_chip, group, false);
        chip.setId(View.generateViewId());
        chip.setTag(key);
        // a key without a text shows as the key itself
        chip.setText(name == 0 ? key : activity.getString(name));
        group.addView(chip);
        return chip;
    }

    /// "No symptoms" and the other symptoms exclude each other
    private void onSymptomToggled(@NonNull final String key, final boolean checked) {
        if (updating) {
            return;
        }

        final List<String> selected = UltrahumanHeartScanLabels.toggleSymptom(selectedSymptoms(), key, checked);
        updating = true;
        try {
            for (int i = 0; i < symptomsGroup.getChildCount(); i++) {
                final Chip chip = (Chip) symptomsGroup.getChildAt(i);
                chip.setChecked(selected.contains((String) chip.getTag()));
            }
        } finally {
            updating = false;
        }
    }

    private List<String> selectedSymptoms() {
        final List<String> selected = new ArrayList<>();
        for (int i = 0; i < symptomsGroup.getChildCount(); i++) {
            final Chip chip = (Chip) symptomsGroup.getChildAt(i);
            if (chip.isChecked()) {
                selected.add((String) chip.getTag());
            }
        }
        return selected;
    }

    @Nullable
    private String selectedActivity() {
        final View chip = activityGroup.findViewById(activityGroup.getCheckedChipId());
        return chip == null ? null : (String) chip.getTag();
    }

    private void save() {
        final UltrahumanHeartScanLabels edited = scan.labels.edited(selectedActivity(), selectedSymptoms(),
                noteField.getText() == null ? "" : noteField.getText().toString());
        // nothing to write: the file is left alone
        if (edited.equals(scan.labels)) {
            return;
        }

        try {
            UltrahumanHeartScanFiles.writeLabels(scan.file, edited);
        } catch (final IOException e) {
            LOG.error("UH>>GB could not write the labels to {}", scan.file.getName(), e);
            GB.toast(activity, activity.getString(R.string.ultrahuman_heart_scan_labels_save_failed), Toast.LENGTH_LONG, GB.ERROR, e);
            return;
        }
        onSaved.run();
    }
}
