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
import static org.junit.Assert.fail;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants;

/**
 * All data is synthetic.
 */
public class UltrahumanHeartScanFilesTest {
    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void theDirectoryIsInTheExportDirectory() {
        assertEquals(new File("export", "heart_scans"), UltrahumanHeartScanFiles.getDirectory(new File("export")));
    }

    @Test
    public void theFileNameIsTheLocalTime() {
        // 1700000000 is 2023-11-14 22:13:20 UTC
        assertEquals("heart_scan_20231114_221320.csv", UltrahumanHeartScanFiles.getFileName(UltrahumanHeartScanTest.START, ZoneOffset.UTC));
        assertEquals("heart_scan_20231114_231320.csv", UltrahumanHeartScanFiles.getFileName(UltrahumanHeartScanTest.START, ZoneId.of("Europe/Berlin")));
        assertEquals("heart_scan_20231114_171320.csv", UltrahumanHeartScanFiles.getFileName(UltrahumanHeartScanTest.START, ZoneId.of("America/New_York")));
    }

    @Test
    public void readsTheHeaderOfASavedScan() throws IOException {
        final File file = saveScan(UltrahumanHeartScanTest.START, 1500);

        final UltrahumanHeartScanFiles.Summary summary = UltrahumanHeartScanFiles.readSummary(file);
        assertEquals(file, summary.file);
        assertEquals(UltrahumanHeartScanTest.START, summary.startEpochMillis);
        assertEquals(1500, summary.samples);
        assertEquals(72.0, summary.pulseBpm, 1.0);
    }

    @Test
    public void aScanWithoutPulseEstimateHasNoPulse() throws IOException {
        final File file = saveScan(UltrahumanHeartScanTest.START, 100);

        final UltrahumanHeartScanFiles.Summary summary = UltrahumanHeartScanFiles.readSummary(file);
        assertEquals(100, summary.samples);
        assertTrue(Double.isNaN(summary.pulseBpm));
    }

    @Test
    public void aFileWithoutHeaderIsListedWithoutDetails() throws IOException {
        final File file = temporaryFolder.newFile("heart_scan_20231114_221320.csv");
        Files.write(file.toPath(), "sample,time_ms\n1,0\n".getBytes(StandardCharsets.UTF_8));
        assertTrue(file.setLastModified(1234000L));

        final UltrahumanHeartScanFiles.Summary summary = UltrahumanHeartScanFiles.readSummary(file);
        assertEquals(-1, summary.samples);
        assertTrue(Double.isNaN(summary.pulseBpm));
        assertEquals(1234000L, summary.startEpochMillis);
    }

    @Test
    public void damagedHeaderLinesAreSkipped() throws IOException {
        final File file = temporaryFolder.newFile("heart_scan_20231114_221320.csv");
        Files.write(file.toPath(), ("# start=yesterday\n# samples=many\n# pulse_bpm_estimate=fast\n# samples=1499\n# note=a=b\nsample\n")
                .getBytes(StandardCharsets.UTF_8));
        assertTrue(file.setLastModified(1234000L));

        final UltrahumanHeartScanFiles.Summary summary = UltrahumanHeartScanFiles.readSummary(file);
        assertEquals(1499, summary.samples);
        assertTrue(Double.isNaN(summary.pulseBpm));
        assertEquals(1234000L, summary.startEpochMillis);
    }

    @Test
    public void listsTheNewestScanFirst() throws IOException {
        final File directory = temporaryFolder.newFolder("heart_scans");
        saveScan(directory, UltrahumanHeartScanTest.START, 1500);
        saveScan(directory, UltrahumanHeartScanTest.START + 3600_000L, 1400);
        saveScan(directory, UltrahumanHeartScanTest.START - 86400_000L, 1300);
        // other files are not scans
        assertTrue(new File(directory, "notes.txt").createNewFile());
        assertTrue(new File(directory, "heart_scan_20231114_221320.csv.tmp").createNewFile());

        final List<UltrahumanHeartScanFiles.Summary> scans = UltrahumanHeartScanFiles.list(directory);
        assertEquals(3, scans.size());
        assertEquals(1400, scans.get(0).samples);
        assertEquals(1500, scans.get(1).samples);
        assertEquals(1300, scans.get(2).samples);
    }

    @Test
    public void aMissingDirectoryHasNoScans() {
        assertTrue(UltrahumanHeartScanFiles.list(new File(temporaryFolder.getRoot(), "missing")).isEmpty());
    }

    @Test
    public void readsTheStatisticsOfASavedScan() throws IOException {
        final File file = saveScan(UltrahumanHeartScanTest.START, 1400);

        final UltrahumanHeartScanFiles.Summary summary = UltrahumanHeartScanFiles.readSummary(file);
        assertEquals("2023-11-14T22:13:20Z", summary.startText);
        assertEquals(1400, summary.samples);
        assertEquals(0, summary.missing);
        assertEquals(0, summary.motionSeconds);
        assertTrue("share " + summary.bandPowerShare, summary.bandPowerShare > 0.5 && summary.bandPowerShare <= 1.0);
        assertTrue(summary.labels.isEmpty());
    }

    @Test
    public void aScanOfAnOlderVersionHasNoMotionAndNoLabels() throws IOException {
        final File file = write("heart_scan_20231114_221320.csv",
                "# start=2023-11-14T22:13:20+01:00\n# samples=1500\n# missing=7\n# pulse_bpm_estimate=n/a\nsample,time_ms\n1,0\n");

        final UltrahumanHeartScanFiles.Summary summary = UltrahumanHeartScanFiles.readSummary(file);
        assertEquals("2023-11-14T22:13:20+01:00", summary.startText);
        assertEquals(7, summary.missing);
        assertEquals(-1, summary.motionSeconds);
        assertTrue(Double.isNaN(summary.bandPowerShare));
        assertTrue(Double.isNaN(summary.pulseBpm));
        assertTrue(summary.labels.isEmpty());
    }

    @Test
    public void readsWhatStartedAScan() throws IOException {
        final File manual = saveScan(UltrahumanHeartScanTest.START, 1400);
        final UltrahumanHeartScanFiles.Summary manualSummary = UltrahumanHeartScanFiles.readSummary(manual);
        assertEquals("manual", manualSummary.trigger);
        assertEquals(-1, manualSummary.attempt);
        assertFalse(manualSummary.isNight());

        final File night = write("heart_scan_20231115_031500.csv",
                "# start=2023-11-15T03:15:00Z\n# samples=1500\n# trigger=night\n# attempt=2\nsample,time_ms\n1,0\n");
        final UltrahumanHeartScanFiles.Summary nightSummary = UltrahumanHeartScanFiles.readSummary(night);
        assertEquals("night", nightSummary.trigger);
        assertEquals(2, nightSummary.attempt);
        assertTrue(nightSummary.isNight());
    }

    @Test
    public void aScanOfTheSleepSeriesIsANightScan() throws IOException {
        final File sleep = write("heart_scan_20231115_031500.csv",
                "# start=2023-11-15T03:15:00Z\n# samples=1500\n# trigger=sleep\n# attempt=1\nsample,time_ms\n1,0\n");
        final UltrahumanHeartScanFiles.Summary summary = UltrahumanHeartScanFiles.readSummary(sleep);
        assertEquals("sleep", summary.trigger);
        assertEquals(1, summary.attempt);
        assertTrue(summary.isNight());
    }

    @Test
    public void onlyTheScansOfTheNightAreNightScans() {
        assertTrue(UltrahumanConstants.isNightTrigger(UltrahumanConstants.HEART_SCAN_TRIGGER_NIGHT));
        assertTrue(UltrahumanConstants.isNightTrigger(UltrahumanConstants.HEART_SCAN_TRIGGER_SLEEP));
        assertFalse(UltrahumanConstants.isNightTrigger(UltrahumanConstants.HEART_SCAN_TRIGGER_MANUAL));
        assertFalse(UltrahumanConstants.isNightTrigger(""));
        assertFalse(UltrahumanConstants.isNightTrigger(null));
        assertFalse(UltrahumanConstants.isNightTrigger("Sleep"));
    }

    @Test
    public void aScanOfAnOlderVersionHasNoTrigger() throws IOException {
        final File file = write("heart_scan_20231114_221320.csv", "# samples=1500\n# motion_seconds=3\nsample,time_ms\n1,0\n");

        final UltrahumanHeartScanFiles.Summary summary = UltrahumanHeartScanFiles.readSummary(file);
        assertEquals("", summary.trigger);
        assertEquals(-1, summary.attempt);
        assertFalse(summary.isNight());
    }

    @Test
    public void aDamagedAttemptIsUnknown() throws IOException {
        final File file = write("heart_scan_20231114_221320.csv", "# trigger=night\n# attempt=second\nsample,time_ms\n1,0\n");

        final UltrahumanHeartScanFiles.Summary summary = UltrahumanHeartScanFiles.readSummary(file);
        assertTrue(summary.isNight());
        assertEquals(-1, summary.attempt);
    }

    @Test
    public void writingLabelsKeepsWhatStartedTheScan() throws IOException {
        final File file = write("heart_scan_20231115_031500.csv",
                "# samples=1500\n# trigger=night\n# attempt=2\nsample,time_ms\n1,0\n");

        UltrahumanHeartScanFiles.writeLabels(file, UltrahumanHeartScanLabels.of("sleeping", null, "woke up"));

        final UltrahumanHeartScanFiles.Summary summary = UltrahumanHeartScanFiles.readSummary(file);
        assertEquals("night", summary.trigger);
        assertEquals(2, summary.attempt);
        assertEquals("sleeping", summary.labels.getActivity());
    }

    @Test
    public void aFileWithoutHeaderHasNoStartText() throws IOException {
        final File file = write("heart_scan_20231114_221320.csv", "sample,time_ms\n1,0\n");
        final UltrahumanHeartScanFiles.Summary summary = UltrahumanHeartScanFiles.readSummary(file);
        assertEquals(null, summary.startText);
        assertEquals(-1, summary.missing);
        assertEquals(-1, summary.motionSeconds);
    }

    @Test
    public void readsTheLabelsOfAFile() throws IOException {
        final File file = write("heart_scan_20231114_221320.csv", "# samples=1500\n# label_activity=standing\n"
                + "# label_symptoms=dizziness;headache;itching\n# label_note=after the stairs\nsample,time_ms\n1,0\n");

        final UltrahumanHeartScanLabels labels = UltrahumanHeartScanFiles.readSummary(file).labels;
        assertEquals("standing", labels.getActivity());
        assertEquals(Arrays.asList("dizziness", "headache", "itching"), labels.getSymptoms());
        assertEquals("after the stairs", labels.getNote());
    }

    @Test
    public void writesTheLabelsIntoTheHeader() throws IOException {
        final File file = saveScan(UltrahumanHeartScanTest.START, 1500);
        final String before = read(file);
        final UltrahumanHeartScanLabels labels = UltrahumanHeartScanLabels.of("sitting", Arrays.asList("headache", "dizziness"), "after coffee");

        UltrahumanHeartScanFiles.writeLabels(file, labels);

        final String after = read(file);
        final String columns = "sample,time_ms,ppg0,ppg1,ppg2,accel_x,accel_y,accel_z\n";
        final int rows = before.indexOf(columns);
        assertTrue(rows > 0);
        // the labels follow the last comment line, right before the row with the column names
        final String header = before.substring(0, rows);
        assertEquals(header + "# label_activity=sitting\n# label_symptoms=dizziness;headache\n# label_note=after coffee\n" + columns
                + before.substring(rows + columns.length()), after);
        // the data rows are byte for byte the same
        assertEquals(before.substring(rows), after.substring(after.indexOf(columns)));

        final UltrahumanHeartScanFiles.Summary summary = UltrahumanHeartScanFiles.readSummary(file);
        assertEquals(labels, summary.labels);
        assertEquals(1500, summary.samples);
        assertEquals(UltrahumanHeartScanTest.START, summary.startEpochMillis);
        assertEquals(72.0, summary.pulseBpm, 1.0);
    }

    @Test
    public void writingLabelsAgainReplacesThem() throws IOException {
        final File file = saveScan(UltrahumanHeartScanTest.START, 1500);
        final String original = read(file);

        UltrahumanHeartScanFiles.writeLabels(file, UltrahumanHeartScanLabels.of("sitting", Collections.singletonList("none"), "one"));
        UltrahumanHeartScanFiles.writeLabels(file, UltrahumanHeartScanLabels.of("walking", null, ""));

        final String second = read(file);
        assertEquals(1, count(second, "# label_"));
        assertTrue(second.contains("# label_activity=walking\n"));
        assertEquals("walking", UltrahumanHeartScanFiles.readSummary(file).labels.getActivity());

        // without labels the file is as it was
        UltrahumanHeartScanFiles.writeLabels(file, UltrahumanHeartScanLabels.EMPTY);
        assertEquals(original, read(file));
    }

    @Test
    public void writingLabelsLeavesNoTemporaryFile() throws IOException {
        final File directory = temporaryFolder.newFolder("heart_scans");
        final File file = saveScan(directory, UltrahumanHeartScanTest.START, 100);

        UltrahumanHeartScanFiles.writeLabels(file, UltrahumanHeartScanLabels.of("other", null, null));

        assertEquals(Collections.singletonList(file.getName()), Arrays.asList(directory.list()));
        assertEquals(1, UltrahumanHeartScanFiles.list(directory).size());
    }

    @Test
    public void writingLabelsOfAMissingFileFails() throws IOException {
        final File directory = temporaryFolder.newFolder("heart_scans");
        final File file = new File(directory, "heart_scan_20231114_221320.csv");

        try {
            UltrahumanHeartScanFiles.writeLabels(file, UltrahumanHeartScanLabels.of("other", null, null));
            fail("expected an IOException");
        } catch (final IOException expected) {
            // nothing is left behind
            assertEquals(0, directory.list().length);
        }
    }

    @Test
    public void theNoteKeepsItsCharacters() throws IOException {
        final File file = saveScan(UltrahumanHeartScanTest.START, 100);

        UltrahumanHeartScanFiles.writeLabels(file, UltrahumanHeartScanLabels.of(null, null, "caf\u00e9, na\u00efve = \"fine\" \u2764"));

        assertEquals("caf\u00e9, na\u00efve = \"fine\" \u2764", UltrahumanHeartScanFiles.readSummary(file).labels.getNote());
    }

    @Test
    public void rewritingTheHeaderKeepsTheRowsByteForByte() throws IOException {
        // rows with bytes that are no text, and a line break of Windows
        final byte[] rows = {'s', 'a', 'm', 'p', 'l', 'e', '\r', '\n', (byte) 0xFF, (byte) 0xFE, 0, '\n', '#', 'x', '\n', '\n'};
        final byte[] file = concat("# start=x\r\n# label_note=old\n".getBytes(StandardCharsets.UTF_8), rows);

        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        UltrahumanHeartScanFiles.rewriteHeader(new ByteArrayInputStream(file), out, UltrahumanHeartScanLabels.of("other", null, null));

        assertArrayEquals(concat("# start=x\n# label_activity=other\n".getBytes(StandardCharsets.UTF_8), rows), out.toByteArray());
    }

    @Test
    public void rewritingAFileWithoutHeaderPutsTheLabelsFirst() throws IOException {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        UltrahumanHeartScanFiles.rewriteHeader(new ByteArrayInputStream("sample,time_ms\n1,0\n".getBytes(StandardCharsets.UTF_8)), out,
                UltrahumanHeartScanLabels.of(null, null, "n"));
        assertEquals("# label_note=n\nsample,time_ms\n1,0\n", out.toString(StandardCharsets.UTF_8.name()));
    }

    @Test
    public void rewritingAHeaderWithoutRowsAndWithoutLineBreak() throws IOException {
        final ByteArrayOutputStream out = new ByteArrayOutputStream();
        UltrahumanHeartScanFiles.rewriteHeader(new ByteArrayInputStream("# samples=0".getBytes(StandardCharsets.UTF_8)), out,
                UltrahumanHeartScanLabels.of("other", null, null));
        assertEquals("# samples=0\n# label_activity=other\n", out.toString(StandardCharsets.UTF_8.name()));

        final ByteArrayOutputStream empty = new ByteArrayOutputStream();
        UltrahumanHeartScanFiles.rewriteHeader(new ByteArrayInputStream(new byte[0]), empty, UltrahumanHeartScanLabels.EMPTY);
        assertEquals(0, empty.size());
    }

    private File write(final String name, final String content) throws IOException {
        final File file = temporaryFolder.newFile(name);
        Files.write(file.toPath(), content.getBytes(StandardCharsets.UTF_8));
        return file;
    }

    private static String read(final File file) throws IOException {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    private static int count(final String text, final String part) {
        int count = 0;
        for (int at = text.indexOf(part); at >= 0; at = text.indexOf(part, at + 1)) {
            count++;
        }
        return count;
    }

    private static byte[] concat(final byte[] first, final byte[] second) {
        final byte[] all = Arrays.copyOf(first, first.length + second.length);
        System.arraycopy(second, 0, all, first.length, second.length);
        return all;
    }

    private File saveScan(final long start, final int samples) throws IOException {
        return saveScan(temporaryFolder.getRoot(), start, samples);
    }

    private static File saveScan(final File directory, final long start, final int samples) throws IOException {
        final UltrahumanHeartScan scan = new UltrahumanHeartScan();
        for (final byte[] frame : UltrahumanHeartScanTest.syntheticFrames(samples)) {
            scan.addFrame(frame, true);
        }

        final ZoneId zone = ZoneOffset.UTC;
        final File file = new File(directory, UltrahumanHeartScanFiles.getFileName(start, zone));
        try (Writer writer = Files.newBufferedWriter(file.toPath(), StandardCharsets.UTF_8)) {
            scan.writeCsv(writer, start, zone, "01.02.03.04", UltrahumanConstants.HEART_SCAN_TRIGGER_MANUAL, 0);
        }
        return file;
    }
}
