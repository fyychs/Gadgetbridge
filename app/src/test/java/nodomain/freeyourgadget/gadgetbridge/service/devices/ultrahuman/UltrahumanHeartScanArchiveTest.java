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

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants;

public class UltrahumanHeartScanArchiveTest {
    private static final long HOUR = 3600_000L;
    private static final long DAY = 24 * HOUR;

    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void holdsTheIndexAndEveryScanUnchanged() throws IOException {
        final File directory = temporaryFolder.newFolder("heart_scans");
        final File older = saveScan(directory, UltrahumanHeartScanTest.START, 1500, UltrahumanConstants.HEART_SCAN_TRIGGER_MANUAL);
        final File newer = saveScan(directory, UltrahumanHeartScanTest.START + 2 * DAY, 1450, UltrahumanConstants.HEART_SCAN_TRIGGER_NIGHT);
        UltrahumanHeartScanFiles.writeLabels(newer, UltrahumanHeartScanLabels.of("sitting", Collections.singletonList("fatigue"), "a note"));
        final List<UltrahumanHeartScanFiles.Summary> scans = UltrahumanHeartScanFiles.list(directory);

        final File archive = UltrahumanHeartScanArchive.write(new File(temporaryFolder.getRoot(), "cache/raw/heart_scans"), scans, ZoneOffset.UTC);

        assertEquals("heart_scans_20231114_20231116.zip", archive.getName());
        final Map<String, byte[]> entries = read(archive);
        // the index first, then the scans the newest first
        assertEquals(List.of(UltrahumanHeartScanIndex.FILE_NAME, newer.getName(), older.getName()), new ArrayList<>(entries.keySet()));
        final StringWriter index = new StringWriter();
        UltrahumanHeartScanIndex.write(index, scans);
        assertEquals(index.toString(), new String(entries.get(UltrahumanHeartScanIndex.FILE_NAME), StandardCharsets.UTF_8));
        assertArrayEquals(Files.readAllBytes(newer.toPath()), entries.get(newer.getName()));
        assertArrayEquals(Files.readAllBytes(older.toPath()), entries.get(older.getName()));
    }

    @Test
    public void aScanCarriesTheTimeItStarted() throws IOException {
        final File directory = temporaryFolder.newFolder("heart_scans");
        final File scan = saveScan(directory, UltrahumanHeartScanTest.START, 1500, UltrahumanConstants.HEART_SCAN_TRIGGER_MANUAL);

        final File archive = UltrahumanHeartScanArchive.write(temporaryFolder.newFolder("cache"), UltrahumanHeartScanFiles.list(directory), ZoneOffset.UTC);

        try (ZipFile zip = new ZipFile(archive)) {
            final ZipEntry entry = zip.getEntry(scan.getName());
            // zip times are kept to two seconds
            assertTrue(String.valueOf(entry.getTime()), Math.abs(entry.getTime() - UltrahumanHeartScanTest.START) <= 2000);
        }
    }

    @Test
    public void theNameHasTheDaysOfTheScansInTheTimeZone() {
        final List<UltrahumanHeartScanFiles.Summary> scans = List.of(
                summary(UltrahumanHeartScanTest.START + HOUR),
                summary(UltrahumanHeartScanTest.START));

        // 22:13 and 23:13 in UTC, but 23:13 and 00:13 the day after in Berlin
        assertEquals("heart_scans_20231114.zip", UltrahumanHeartScanArchive.getFileName(scans, ZoneOffset.UTC));
        assertEquals("heart_scans_20231114_20231115.zip", UltrahumanHeartScanArchive.getFileName(scans, ZoneId.of("Europe/Berlin")));
        assertEquals("heart_scans_20231114.zip", UltrahumanHeartScanArchive.getFileName(List.of(summary(UltrahumanHeartScanTest.START)), ZoneOffset.UTC));
    }

    @Test
    public void writtenAgainOnlyTheNewestArchiveIsLeft() throws IOException {
        final File directory = temporaryFolder.newFolder("heart_scans");
        saveScan(directory, UltrahumanHeartScanTest.START, 1500, UltrahumanConstants.HEART_SCAN_TRIGGER_MANUAL);
        final File cache = temporaryFolder.newFolder("cache");
        final File other = new File(cache, "other.txt");
        Files.write(other.toPath(), new byte[]{1});

        final File first = UltrahumanHeartScanArchive.write(cache, UltrahumanHeartScanFiles.list(directory), ZoneOffset.UTC);
        saveScan(directory, UltrahumanHeartScanTest.START + 3 * DAY, 1500, UltrahumanConstants.HEART_SCAN_TRIGGER_MANUAL);
        final File second = UltrahumanHeartScanArchive.write(cache, UltrahumanHeartScanFiles.list(directory), ZoneOffset.UTC);

        assertFalse(first.exists());
        assertTrue(second.exists());
        assertTrue(other.exists());
        assertEquals(3, read(second).size());
    }

    @Test
    public void aScanDeletedMeanwhileIsOnlyInTheIndex() throws IOException {
        final File directory = temporaryFolder.newFolder("heart_scans");
        final File kept = saveScan(directory, UltrahumanHeartScanTest.START, 1500, UltrahumanConstants.HEART_SCAN_TRIGGER_MANUAL);
        final File deleted = saveScan(directory, UltrahumanHeartScanTest.START + HOUR, 1500, UltrahumanConstants.HEART_SCAN_TRIGGER_MANUAL);
        final List<UltrahumanHeartScanFiles.Summary> scans = UltrahumanHeartScanFiles.list(directory);
        assertTrue(deleted.delete());

        final Map<String, byte[]> entries = read(UltrahumanHeartScanArchive.write(temporaryFolder.newFolder("cache"), scans, ZoneOffset.UTC));

        assertEquals(List.of(UltrahumanHeartScanIndex.FILE_NAME, kept.getName()), new ArrayList<>(entries.keySet()));
        assertTrue(new String(entries.get(UltrahumanHeartScanIndex.FILE_NAME), StandardCharsets.UTF_8).contains(deleted.getName()));
    }

    private static UltrahumanHeartScanFiles.Summary summary(final long start) {
        return new UltrahumanHeartScanFiles.Summary(new File(UltrahumanHeartScanFiles.getFileName(start, ZoneOffset.UTC)), start, null, 1500,
                Double.NaN, 0, Double.NaN, 0, UltrahumanHeartScanLabels.EMPTY, "", -1);
    }

    private static File saveScan(final File directory, final long start, final int samples, final String trigger) throws IOException {
        final UltrahumanHeartScan scan = new UltrahumanHeartScan();
        for (final byte[] frame : UltrahumanHeartScanTest.syntheticFrames(samples)) {
            scan.addFrame(frame, true);
        }

        final File file = new File(directory, UltrahumanHeartScanFiles.getFileName(start, ZoneOffset.UTC));
        try (Writer writer = Files.newBufferedWriter(file.toPath(), StandardCharsets.UTF_8)) {
            scan.writeCsv(writer, start, ZoneOffset.UTC, "01.02.03.04", trigger, UltrahumanConstants.isNightTrigger(trigger) ? 1 : 0);
        }
        return file;
    }

    /// @return the entries of a zip file in their order, by name
    private static Map<String, byte[]> read(final File archive) throws IOException {
        final Map<String, byte[]> entries = new LinkedHashMap<>();
        try (ZipFile zip = new ZipFile(archive)) {
            for (final ZipEntry entry : Collections.list(zip.entries())) {
                try (InputStream in = zip.getInputStream(entry)) {
                    final ByteArrayOutputStream out = new ByteArrayOutputStream();
                    in.transferTo(out);
                    entries.put(entry.getName(), out.toByteArray());
                }
            }
        }
        return entries;
    }
}
