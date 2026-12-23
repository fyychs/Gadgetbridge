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

import androidx.annotation.NonNull;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;

/**
 * The index of the heart scans that is shared together with them: one CSV row per scan with what the header of the
 * scan file says, so the scans can be looked at side by side without opening each file. Values that are unknown are
 * left empty.
 * <p>
 * It is plain CSV that a spreadsheet opens: fields are quoted as in RFC 4180, the time is the ISO 8601 time with offset of the
 * scan file's {@code # start=} line, and the numbers are written with the same decimals as in the scan files. The raw samples
 * are not repeated here, they stay in the scan files.
 */
public final class UltrahumanHeartScanIndex {
    public static final String FILE_NAME = "heart_scans_index.csv";

    static final String HEADER = "file,start,samples,missing,pulse_bpm_estimate,band_power_share,motion_seconds,activity,symptoms,note,trigger";

    private UltrahumanHeartScanIndex() {
    }

    /**
     * Writes the index to a file of its name in a folder, which is created if needed.
     *
     * @param scans the scans in the order of the rows, the newest first as {@link UltrahumanHeartScanFiles#list} has them
     * @return the file
     */
    @NonNull
    public static File write(@NonNull final File directory, @NonNull final List<UltrahumanHeartScanFiles.Summary> scans) throws IOException {
        if (!directory.isDirectory() && !directory.mkdirs()) {
            throw new IOException("Cannot create " + directory);
        }

        final File file = new File(directory, FILE_NAME);
        try (Writer writer = new BufferedWriter(new OutputStreamWriter(new FileOutputStream(file), StandardCharsets.UTF_8))) {
            write(writer, scans);
        }
        return file;
    }

    /// Writes the header row and a row per scan, in the order given. The lines end with a line feed like in the scans.
    public static void write(@NonNull final Writer out, @NonNull final List<UltrahumanHeartScanFiles.Summary> scans) throws IOException {
        out.write(HEADER);
        out.write('\n');
        for (final UltrahumanHeartScanFiles.Summary scan : scans) {
            out.write(row(scan));
            out.write('\n');
        }
    }

    /// @return the row of a scan without its line break, with the columns of {@link #HEADER}
    @NonNull
    static String row(@NonNull final UltrahumanHeartScanFiles.Summary scan) {
        final UltrahumanHeartScanLabels labels = scan.labels;
        return quote(scan.file.getName())
                + ',' + quote(scan.startText == null ? "" : scan.startText)
                + ',' + (scan.samples < 0 ? "" : String.valueOf(scan.samples))
                + ',' + (scan.missing < 0 ? "" : String.valueOf(scan.missing))
                + ',' + (Double.isNaN(scan.pulseBpm) ? "" : String.format(Locale.ROOT, "%.1f", scan.pulseBpm))
                + ',' + (Double.isNaN(scan.bandPowerShare) ? "" : String.format(Locale.ROOT, "%.2f", scan.bandPowerShare))
                + ',' + (scan.motionSeconds < 0 ? "" : String.valueOf(scan.motionSeconds))
                + ',' + quote(labels.getActivity() == null ? "" : labels.getActivity())
                + ',' + quote(labels.formatSymptoms())
                + ',' + quote(labels.getNote())
                + ',' + quote(scan.trigger);
    }

    /// A field as RFC 4180 has it: in quotes if it contains a comma, a quote or a line break, with the quotes doubled.
    @NonNull
    static String quote(@NonNull final String field) {
        if (field.indexOf(',') < 0 && field.indexOf('"') < 0 && field.indexOf('\n') < 0 && field.indexOf('\r') < 0) {
            return field;
        }
        return '"' + field.replace("\"", "\"\"") + '"';
    }
}
