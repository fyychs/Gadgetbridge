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

import java.io.BufferedOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * All heart scans in one zip file for sharing: the index of {@link UltrahumanHeartScanIndex} and every scan file under
 * its own name. One file is easier to keep or send than many, and some apps take only one.
 * <p>
 * The scan files go in unchanged, so the labels and the header stay as they are, and the time of each entry is the start of
 * its scan.
 */
public final class UltrahumanHeartScanArchive {
    public static final String MIME_TYPE = "application/zip";

    private static final String FILE_PREFIX = "heart_scans_";
    private static final String FILE_SUFFIX = ".zip";
    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("yyyyMMdd", Locale.ROOT);

    private UltrahumanHeartScanArchive() {
    }

    /**
     * Writes the archive to a folder, which is created if needed. The archives written there before are removed, so the
     * folder holds only the newest one: the screen uses a folder of the cache, which would otherwise fill up with every share.
     *
     * @param scans the scans, the newest first as {@link UltrahumanHeartScanFiles#list} has them, not empty
     * @param zone  the time zone of the days in the file name
     * @return the file
     */
    @NonNull
    public static File write(@NonNull final File directory, @NonNull final List<UltrahumanHeartScanFiles.Summary> scans,
                             @NonNull final ZoneId zone) throws IOException {
        if (!directory.isDirectory() && !directory.mkdirs()) {
            throw new IOException("Cannot create " + directory);
        }
        final File[] previous = directory.listFiles((dir, name) -> name.startsWith(FILE_PREFIX) && name.endsWith(FILE_SUFFIX));
        if (previous != null) {
            for (final File file : previous) {
                if (!file.delete()) {
                    throw new IOException("Cannot delete " + file);
                }
            }
        }

        final File file = new File(directory, getFileName(scans, zone));
        try (ZipOutputStream zip = new ZipOutputStream(new BufferedOutputStream(new FileOutputStream(file)))) {
            write(zip, scans);
        }
        return file;
    }

    /// Writes the index and then the scan files in the order given. A scan whose file is gone by now is left out of the
    /// files but stays in the index.
    static void write(@NonNull final ZipOutputStream zip, @NonNull final List<UltrahumanHeartScanFiles.Summary> scans) throws IOException {
        zip.putNextEntry(new ZipEntry(UltrahumanHeartScanIndex.FILE_NAME));
        // not closed: that would close the zip
        final Writer index = new OutputStreamWriter(zip, StandardCharsets.UTF_8);
        UltrahumanHeartScanIndex.write(index, scans);
        index.flush();
        zip.closeEntry();

        for (final UltrahumanHeartScanFiles.Summary scan : scans) {
            if (!scan.file.isFile()) {
                continue;
            }
            final ZipEntry entry = new ZipEntry(scan.file.getName());
            entry.setTime(scan.startEpochMillis);
            zip.putNextEntry(entry);
            try (InputStream in = new FileInputStream(scan.file)) {
                copy(in, zip);
            }
            zip.closeEntry();
        }
    }

    /// @return {@code heart_scans_<first day>_<last day>.zip} over the days the scans started, or
    /// {@code heart_scans_<day>.zip} when they all started on the same day
    @NonNull
    static String getFileName(@NonNull final List<UltrahumanHeartScanFiles.Summary> scans, @NonNull final ZoneId zone) {
        long first = Long.MAX_VALUE;
        long last = Long.MIN_VALUE;
        for (final UltrahumanHeartScanFiles.Summary scan : scans) {
            first = Math.min(first, scan.startEpochMillis);
            last = Math.max(last, scan.startEpochMillis);
        }
        final String firstDay = DAY.format(LocalDate.ofInstant(Instant.ofEpochMilli(first), zone));
        final String lastDay = DAY.format(LocalDate.ofInstant(Instant.ofEpochMilli(last), zone));
        return FILE_PREFIX + (firstDay.equals(lastDay) ? firstDay : firstDay + '_' + lastDay) + FILE_SUFFIX;
    }

    private static void copy(@NonNull final InputStream in, @NonNull final OutputStream out) throws IOException {
        final byte[] buffer = new byte[8192];
        int read;
        while ((read = in.read(buffer)) != -1) {
            out.write(buffer, 0, read);
        }
    }
}
