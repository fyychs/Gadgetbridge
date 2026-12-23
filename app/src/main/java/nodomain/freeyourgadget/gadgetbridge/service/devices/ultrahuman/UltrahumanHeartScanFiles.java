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
import androidx.annotation.Nullable;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

import nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants;

/**
 * Where the heart scans of a device are stored and how they are listed.
 * The scans are CSV files in the folder {@value #DIRECTORY} of the export directory of the device,
 * which is deleted with the files of the device.
 * <p>
 * The scans are plain files and not rows of the database: the point of a scan is to hand the raw data to other tools, and the
 * file is what is shared. The list reads only the comment lines at the start of each file, see
 * {@link UltrahumanHeartScan#writeCsv}, so the file stays the one source of truth and needs no second copy of its values.
 */
public final class UltrahumanHeartScanFiles {
    private static final Logger LOG = LoggerFactory.getLogger(UltrahumanHeartScanFiles.class);

    public static final String DIRECTORY = "heart_scans";
    public static final String MIME_TYPE = "text/csv";

    private static final String FILE_PREFIX = "heart_scan_";
    private static final String FILE_SUFFIX = ".csv";
    /// the copy of a scan while its header is rewritten, it is not listed as a scan
    private static final String TEMPORARY_SUFFIX = ".tmp";
    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss", Locale.ROOT);

    /// the header of a scan has far fewer lines, about 20 with the labels: the limit only guards against a file of another kind
    private static final int MAX_HEADER_LINES = 50;

    /// What the header of a scan file says
    public static final class Summary {
        @NonNull
        public final File file;
        /// when the scan started, the modification time of the file if the header doesn't tell
        public final long startEpochMillis;
        /// the start time as the header has it, with the offset of the time zone, {@code null} if the header doesn't tell
        @Nullable
        public final String startText;
        /// -1 if unknown
        public final int samples;
        /// {@code NaN} if the scan has no pulse estimate
        public final double pulseBpm;
        /// the number of samples that are missing, -1 if unknown
        public final int missing;
        /// {@code NaN} if the scan has no pulse estimate
        public final double bandPowerShare;
        /// the number of seconds with movement, -1 if unknown, as in scans of older versions
        public final int motionSeconds;
        @NonNull
        public final UltrahumanHeartScanLabels labels;
        /// what started the scan, one of the {@code HEART_SCAN_TRIGGER_} values, empty if unknown, as in scans of older versions
        @NonNull
        public final String trigger;
        /// the number of the try of a night scan, -1 if unknown or the scan has no tries
        public final int attempt;

        Summary(@NonNull final File file, final long startEpochMillis, @Nullable final String startText, final int samples,
                final double pulseBpm, final int missing, final double bandPowerShare, final int motionSeconds,
                @NonNull final UltrahumanHeartScanLabels labels, @NonNull final String trigger, final int attempt) {
            this.file = file;
            this.startEpochMillis = startEpochMillis;
            this.startText = startText;
            this.samples = samples;
            this.pulseBpm = pulseBpm;
            this.missing = missing;
            this.bandPowerShare = bandPowerShare;
            this.motionSeconds = motionSeconds;
            this.labels = labels;
            this.trigger = trigger;
            this.attempt = attempt;
        }

        /// @return {@code true} for a scan that the night heart scans or the series after going to sleep took
        public boolean isNight() {
            return UltrahumanConstants.isNightTrigger(trigger);
        }
    }

    private UltrahumanHeartScanFiles() {
    }

    /// @param exportDirectory the export directory of the device
    @NonNull
    public static File getDirectory(@NonNull final File exportDirectory) {
        return new File(exportDirectory, DIRECTORY);
    }

    /// @return {@code heart_scan_<yyyyMMdd_HHmmss>.csv} in the time zone
    @NonNull
    public static String getFileName(final long startEpochMillis, @NonNull final ZoneId zone) {
        final OffsetDateTime time = OffsetDateTime.ofInstant(Instant.ofEpochMilli(startEpochMillis), zone);
        return FILE_PREFIX + FILE_TIME.format(time) + FILE_SUFFIX;
    }

    /**
     * @param directory the folder of the scans, which may not exist
     * @return the scans, the newest first
     */
    @NonNull
    public static List<Summary> list(@NonNull final File directory) {
        final File[] files = directory.listFiles((dir, name) -> name.startsWith(FILE_PREFIX) && name.endsWith(FILE_SUFFIX));
        if (files == null) {
            return Collections.emptyList();
        }

        // the names start with the time of the scan
        Arrays.sort(files, (a, b) -> b.getName().compareTo(a.getName()));
        final List<Summary> summaries = new ArrayList<>(files.length);
        for (final File file : files) {
            summaries.add(readSummary(file));
        }
        return summaries;
    }

    /// Reads the comment lines at the start of the file, the data rows are not read. Keys that are not known are skipped
    /// and a value that can't be read counts as unknown, so a file of another version or a damaged one is still listed.
    @NonNull
    public static Summary readSummary(@NonNull final File file) {
        long start = file.lastModified();
        String startText = null;
        int samples = -1;
        double pulse = Double.NaN;
        int missing = -1;
        double share = Double.NaN;
        int motion = -1;
        String trigger = "";
        int attempt = -1;
        String activity = null;
        String symptoms = null;
        String note = null;

        try (BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8))) {
            String line;
            int lines = 0;
            while (lines++ < MAX_HEADER_LINES && (line = reader.readLine()) != null && line.startsWith("#")) {
                final int equals = line.indexOf('=');
                if (equals < 0) {
                    continue;
                }
                final String key = line.substring(1, equals).trim();
                final String value = line.substring(equals + 1).trim();
                try {
                    switch (key) {
                        case "start":
                            start = OffsetDateTime.parse(value).toInstant().toEpochMilli();
                            startText = value;
                            break;
                        case "samples":
                            samples = Integer.parseInt(value);
                            break;
                        case "pulse_bpm_estimate":
                            pulse = Double.parseDouble(value);
                            break;
                        case "missing":
                            missing = Integer.parseInt(value);
                            break;
                        case "band_power_share":
                            share = Double.parseDouble(value);
                            break;
                        case "motion_seconds":
                            motion = Integer.parseInt(value);
                            break;
                        case "trigger":
                            trigger = value;
                            break;
                        case "attempt":
                            attempt = Integer.parseInt(value);
                            break;
                        case UltrahumanHeartScanLabels.KEY_ACTIVITY:
                            activity = value;
                            break;
                        case UltrahumanHeartScanLabels.KEY_SYMPTOMS:
                            symptoms = value;
                            break;
                        case UltrahumanHeartScanLabels.KEY_NOTE:
                            note = value;
                            break;
                        default:
                            break;
                    }
                } catch (final DateTimeParseException | NumberFormatException e) {
                    // "n/a" or a damaged line: the value is unknown
                }
            }
        } catch (final IOException e) {
            // the file is listed without details
        }
        return new Summary(file, start, startText, samples, pulse, missing, share, motion,
                UltrahumanHeartScanLabels.parse(activity, symptoms, note), trigger, attempt);
    }

    /**
     * Replaces the labels in the header of a scan file and keeps everything else: the file is copied to a temporary
     * file next to it, with the new header and the data rows byte for byte, which then replaces the original.
     *
     * @throws IOException if the file can't be read or replaced, the original is not changed then
     */
    public static void writeLabels(@NonNull final File file, @NonNull final UltrahumanHeartScanLabels labels) throws IOException {
        // next to the file, so that the rename replaces it in one step and a crash leaves the original as it was
        final File temporary = new File(file.getParentFile(), file.getName() + TEMPORARY_SUFFIX);
        try {
            try (InputStream in = new BufferedInputStream(new FileInputStream(file));
                 OutputStream out = new BufferedOutputStream(new FileOutputStream(temporary))) {
                rewriteHeader(in, out, labels);
            }
            if (!temporary.renameTo(file)) {
                throw new IOException("Cannot replace " + file);
            }
        } catch (final IOException e) {
            if (!temporary.delete() && temporary.exists()) {
                LOG.warn("UH>>GB could not delete {}", temporary.getName());
            }
            throw e;
        }
    }

    /**
     * Copies a scan file with another header: the comment lines at the start get the labels, and everything from the
     * first line that is no comment on is copied unchanged. The new labels follow the last comment line, which is
     * before the row with the column names.
     * <p>
     * The data rows are copied as bytes and not parsed, so changing a label can't change the recorded data.
     */
    static void rewriteHeader(@NonNull final InputStream in, @NonNull final OutputStream out,
                              @NonNull final UltrahumanHeartScanLabels labels) throws IOException {
        final List<String> header = new ArrayList<>();
        byte[] firstRow = null;
        while (true) {
            final byte[] line = readLine(in);
            if (line == null) {
                break;
            }
            if (line[0] != '#') {
                firstRow = line;
                break;
            }
            header.add(decodeLine(line));
        }

        for (final String line : UltrahumanHeartScanLabels.replaceInHeader(header, labels)) {
            out.write(line.getBytes(StandardCharsets.UTF_8));
            out.write('\n');
        }
        if (firstRow != null) {
            out.write(firstRow);
            final byte[] buffer = new byte[8192];
            int read;
            while ((read = in.read(buffer)) != -1) {
                out.write(buffer, 0, read);
            }
        }
    }

    /// @return the next line with its line break, {@code null} at the end of the stream
    @Nullable
    private static byte[] readLine(@NonNull final InputStream in) throws IOException {
        final ByteArrayOutputStream line = new ByteArrayOutputStream(80);
        int b;
        while ((b = in.read()) != -1) {
            line.write(b);
            if (b == '\n') {
                break;
            }
        }
        return line.size() == 0 ? null : line.toByteArray();
    }

    private static String decodeLine(@NonNull final byte[] line) {
        int length = line.length;
        while (length > 0 && (line[length - 1] == '\n' || line[length - 1] == '\r')) {
            length--;
        }
        return new String(line, 0, length, StandardCharsets.UTF_8);
    }
}
