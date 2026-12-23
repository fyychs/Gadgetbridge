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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.io.StringWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import nodomain.freeyourgadget.gadgetbridge.devices.ultrahuman.UltrahumanConstants;

/**
 * All data is synthetic.
 */
public class UltrahumanHeartScanIndexTest {
    private static final String HEADER = "file,start,samples,missing,pulse_bpm_estimate,band_power_share,motion_seconds,activity,symptoms,note,trigger";

    @Rule
    public TemporaryFolder temporaryFolder = new TemporaryFolder();

    @Test
    public void theHeaderNamesTheColumns() {
        assertEquals(HEADER, UltrahumanHeartScanIndex.HEADER);
        assertEquals("heart_scans_index.csv", UltrahumanHeartScanIndex.FILE_NAME);
    }

    @Test
    public void aRowHasTheValuesOfTheScan() {
        final UltrahumanHeartScanFiles.Summary scan = new UltrahumanHeartScanFiles.Summary(new File("heart_scan_20231114_221320.csv"),
                UltrahumanHeartScanTest.START, "2023-11-14T22:13:20Z", 1500, 71.96, 3, 0.8349, 12,
                UltrahumanHeartScanLabels.of("sitting", Arrays.asList("headache", "dizziness"), "after coffee"), "manual", -1);

        assertEquals("heart_scan_20231114_221320.csv,2023-11-14T22:13:20Z,1500,3,72.0,0.83,12,sitting,dizziness;headache,after coffee,manual",
                UltrahumanHeartScanIndex.row(scan));
    }

    @Test
    public void aNightScanIsTold() {
        final UltrahumanHeartScanFiles.Summary scan = new UltrahumanHeartScanFiles.Summary(new File("heart_scan_20231114_221320.csv"),
                UltrahumanHeartScanTest.START, "2023-11-14T22:13:20Z", 1500, 71.96, 3, 0.8349, 12,
                UltrahumanHeartScanLabels.EMPTY, "night", 2);

        assertEquals("heart_scan_20231114_221320.csv,2023-11-14T22:13:20Z,1500,3,72.0,0.83,12,,,,night", UltrahumanHeartScanIndex.row(scan));
    }

    @Test
    public void unknownValuesAreEmpty() {
        final UltrahumanHeartScanFiles.Summary scan = new UltrahumanHeartScanFiles.Summary(new File("heart_scan_20231114_221320.csv"),
                UltrahumanHeartScanTest.START, null, -1, Double.NaN, -1, Double.NaN, -1, UltrahumanHeartScanLabels.EMPTY, "", -1);

        assertEquals("heart_scan_20231114_221320.csv,,,,,,,,,,", UltrahumanHeartScanIndex.row(scan));
        assertEquals(11, UltrahumanHeartScanIndex.row(scan).split(",", -1).length);
    }

    @Test
    public void zeroIsNotUnknown() {
        final UltrahumanHeartScanFiles.Summary scan = new UltrahumanHeartScanFiles.Summary(new File("a.csv"),
                0, null, 0, 0.0, 0, 0.0, 0, UltrahumanHeartScanLabels.EMPTY, "", 0);
        assertEquals("a.csv,,0,0,0.0,0.00,0,,,,", UltrahumanHeartScanIndex.row(scan));
    }

    @Test
    public void fieldsAreQuotedLikeInRfc4180() {
        assertEquals("plain", UltrahumanHeartScanIndex.quote("plain"));
        assertEquals("", UltrahumanHeartScanIndex.quote(""));
        assertEquals("with space and ; and =", UltrahumanHeartScanIndex.quote("with space and ; and ="));
        assertEquals("\"a,b\"", UltrahumanHeartScanIndex.quote("a,b"));
        assertEquals("\"say \"\"hi\"\"\"", UltrahumanHeartScanIndex.quote("say \"hi\""));
        assertEquals("\"two\nlines\"", UltrahumanHeartScanIndex.quote("two\nlines"));
        assertEquals("\"two\r\nlines\"", UltrahumanHeartScanIndex.quote("two\r\nlines"));
        assertEquals("\"\"\"\"", UltrahumanHeartScanIndex.quote("\""));
        assertEquals("café", UltrahumanHeartScanIndex.quote("café"));
    }

    @Test
    public void aNoteWithACommaAndQuotesStaysOneField() {
        final UltrahumanHeartScanFiles.Summary scan = new UltrahumanHeartScanFiles.Summary(new File("a.csv"),
                0, null, 1, Double.NaN, 0, Double.NaN, 0,
                UltrahumanHeartScanLabels.of("other", null, "dizzy, \"really\" dizzy"), "night", 1);

        final List<String> fields = parseRow(UltrahumanHeartScanIndex.row(scan));
        assertEquals(11, fields.size());
        assertEquals("other", fields.get(7));
        assertEquals("dizzy, \"really\" dizzy", fields.get(9));
        assertEquals("night", fields.get(10));
    }

    @Test
    public void writesAHeaderAndARowPerScanInTheOrderGiven() throws IOException {
        final List<UltrahumanHeartScanFiles.Summary> scans = Arrays.asList(
                summary("heart_scan_20231115_080000.csv", 1400, "a, b"),
                summary("heart_scan_20231114_221320.csv", 1500, ""));

        final StringWriter out = new StringWriter();
        UltrahumanHeartScanIndex.write(out, scans);

        final String[] lines = out.toString().split("\n", -1);
        assertEquals(4, lines.length);
        assertEquals(HEADER, lines[0]);
        assertTrue(lines[1], lines[1].startsWith("heart_scan_20231115_080000.csv,"));
        assertTrue(lines[1], lines[1].endsWith(",\"a, b\","));
        assertTrue(lines[2], lines[2].startsWith("heart_scan_20231114_221320.csv,"));
        assertEquals("", lines[3]);
    }

    @Test
    public void noScansHaveOnlyTheHeader() throws IOException {
        final StringWriter out = new StringWriter();
        UltrahumanHeartScanIndex.write(out, Collections.emptyList());
        assertEquals(HEADER + "\n", out.toString());
    }

    @Test
    public void indexesTheFilesOfADirectory() throws IOException {
        final File directory = temporaryFolder.newFolder("heart_scans");
        saveScan(directory, UltrahumanHeartScanTest.START, 1500, UltrahumanConstants.HEART_SCAN_TRIGGER_MANUAL);
        final File newer = saveScan(directory, UltrahumanHeartScanTest.START + 3600_000L, 1450, UltrahumanConstants.HEART_SCAN_TRIGGER_NIGHT);
        UltrahumanHeartScanFiles.writeLabels(newer, UltrahumanHeartScanLabels.of("walking", Arrays.asList("fatigue", "dizziness"), "a \"quoted\", note"));

        final File cache = new File(temporaryFolder.getRoot(), "cache/csv");
        final File index = UltrahumanHeartScanIndex.write(cache, UltrahumanHeartScanFiles.list(directory));

        assertEquals(new File(cache, "heart_scans_index.csv"), index);
        final List<String> lines = Files.readAllLines(index.toPath(), StandardCharsets.UTF_8);
        assertEquals(3, lines.size());
        assertEquals(HEADER, lines.get(0));

        // the newest first
        final List<String> first = parseRow(lines.get(1));
        assertEquals("heart_scan_20231114_231320.csv", first.get(0));
        assertEquals("2023-11-14T23:13:20Z", first.get(1));
        assertEquals("1450", first.get(2));
        assertEquals("0", first.get(3));
        assertTrue(first.get(4), first.get(4).matches("\\d+\\.\\d"));
        assertTrue(first.get(5), first.get(5).matches("[01]\\.\\d\\d"));
        assertEquals("0", first.get(6));
        assertEquals("walking", first.get(7));
        assertEquals("dizziness;fatigue", first.get(8));
        assertEquals("a \"quoted\", note", first.get(9));
        assertEquals("night", first.get(10));

        final List<String> second = parseRow(lines.get(2));
        assertEquals("heart_scan_20231114_221320.csv", second.get(0));
        assertEquals("1500", second.get(2));
        assertEquals("", second.get(7));
        assertEquals("", second.get(8));
        assertEquals("", second.get(9));
        assertEquals("manual", second.get(10));

        // written again, it is replaced
        UltrahumanHeartScanIndex.write(cache, Collections.emptyList());
        assertEquals(1, Files.readAllLines(index.toPath(), StandardCharsets.UTF_8).size());
    }

    @Test
    public void theIndexShowsTheTriggerOfTheSleepSeries() throws IOException {
        final File directory = temporaryFolder.newFolder("heart_scans");
        saveScan(directory, UltrahumanHeartScanTest.START, 1500, UltrahumanConstants.HEART_SCAN_TRIGGER_SLEEP);

        final StringWriter out = new StringWriter();
        UltrahumanHeartScanIndex.write(out, UltrahumanHeartScanFiles.list(directory));

        final String[] lines = out.toString().split("\n");
        assertEquals(2, lines.length);
        assertEquals(HEADER, lines[0]);
        assertEquals("sleep", parseRow(lines[1]).get(10));
    }

    private static UltrahumanHeartScanFiles.Summary summary(final String name, final int samples, final String note) {
        return new UltrahumanHeartScanFiles.Summary(new File(name), UltrahumanHeartScanTest.START, "2023-11-14T22:13:20Z", samples, 72.0, 0, 0.9, 0,
                UltrahumanHeartScanLabels.of(null, null, note), "", -1);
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

    /// A row of a CSV file as RFC 4180 has it, without the line break
    private static List<String> parseRow(final String row) {
        final List<String> fields = new ArrayList<>();
        final StringBuilder field = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < row.length(); i++) {
            final char c = row.charAt(i);
            if (quoted) {
                if (c == '"' && i + 1 < row.length() && row.charAt(i + 1) == '"') {
                    field.append('"');
                    i++;
                } else if (c == '"') {
                    quoted = false;
                } else {
                    field.append(c);
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == ',') {
                fields.add(field.toString());
                field.setLength(0);
            } else {
                field.append(c);
            }
        }
        fields.add(field.toString());
        return fields;
    }
}
