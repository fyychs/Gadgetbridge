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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/**
 * All data is synthetic.
 */
public class UltrahumanHeartScanLabelsTest {
    @Test
    public void noLabelsAreEmpty() {
        final UltrahumanHeartScanLabels labels = UltrahumanHeartScanLabels.parse(null, null, null);
        assertTrue(labels.isEmpty());
        assertEquals(UltrahumanHeartScanLabels.EMPTY, labels);
        assertNull(labels.getActivity());
        assertTrue(labels.getSymptoms().isEmpty());
        assertEquals("", labels.getNote());
        assertTrue(labels.toHeaderLines().isEmpty());
        assertEquals(labels, UltrahumanHeartScanLabels.parse(" ", " ; ", " \t"));
    }

    @Test
    public void formatsTheHeaderLines() {
        final UltrahumanHeartScanLabels labels = UltrahumanHeartScanLabels.of("sitting", Arrays.asList("headache", "dizziness"), "after coffee");

        assertEquals(Arrays.asList(
                "# label_activity=sitting",
                "# label_symptoms=dizziness;headache",
                "# label_note=after coffee"), labels.toHeaderLines());
        assertEquals("dizziness;headache", labels.formatSymptoms());
        assertFalse(labels.isEmpty());
    }

    @Test
    public void unsetLabelsHaveNoLine() {
        assertEquals(Collections.singletonList("# label_activity=walking"),
                UltrahumanHeartScanLabels.of("walking", null, null).toHeaderLines());
        assertEquals(Collections.singletonList("# label_symptoms=none"),
                UltrahumanHeartScanLabels.of(null, Collections.singletonList("none"), "").toHeaderLines());
        assertEquals(Collections.singletonList("# label_note=hello"),
                UltrahumanHeartScanLabels.of(null, Collections.emptyList(), "hello").toHeaderLines());
    }

    @Test
    public void parsesWhatItFormats() {
        final UltrahumanHeartScanLabels labels = UltrahumanHeartScanLabels.of("exercising",
                Arrays.asList("fatigue", "racing_heart", "chest_pain"), "a note, with = and ; in it");

        final UltrahumanHeartScanLabels parsed = UltrahumanHeartScanLabels.parse(labels.getActivity(), labels.formatSymptoms(), labels.getNote());
        assertEquals(labels, parsed);
        assertEquals(Arrays.asList("racing_heart", "chest_pain", "fatigue"), parsed.getSymptoms());
    }

    @Test
    public void everyKeyIsKnown() {
        for (final String activity : UltrahumanHeartScanLabels.ACTIVITIES) {
            assertEquals(activity, UltrahumanHeartScanLabels.of(activity, null, null).getKnownActivity());
        }
        assertEquals(UltrahumanHeartScanLabels.SYMPTOMS,
                UltrahumanHeartScanLabels.of(null, UltrahumanHeartScanLabels.SYMPTOMS, null).getKnownSymptoms());
        assertEquals(8, UltrahumanHeartScanLabels.ACTIVITIES.size());
        assertEquals(12, UltrahumanHeartScanLabels.SYMPTOMS.size());
    }

    @Test
    public void theSymptomsAreInTheOrderOfTheList() {
        final UltrahumanHeartScanLabels labels = UltrahumanHeartScanLabels.parse(null, "other; headache ;palpitations;headache;", null);
        assertEquals(Arrays.asList("palpitations", "headache", "other"), labels.getSymptoms());
    }

    @Test
    public void unknownKeysAreKeptButNotShown() {
        final UltrahumanHeartScanLabels labels = UltrahumanHeartScanLabels.parse("gardening", "headache;itching;dizziness;tingling", "x");

        assertEquals("gardening", labels.getActivity());
        assertNull(labels.getKnownActivity());
        // the known ones in the order of the list, the unknown ones after them
        assertEquals(Arrays.asList("dizziness", "headache", "itching", "tingling"), labels.getSymptoms());
        assertEquals(Arrays.asList("dizziness", "headache"), labels.getKnownSymptoms());
        assertEquals(Arrays.asList("# label_activity=gardening", "# label_symptoms=dizziness;headache;itching;tingling", "# label_note=x"),
                labels.toHeaderLines());
    }

    @Test
    public void editingKeepsTheUnknownKeys() {
        final UltrahumanHeartScanLabels labels = UltrahumanHeartScanLabels.parse("gardening", "headache;itching", "old");

        // the dialog shows no activity, so nothing is chosen, and the symptoms are changed
        final UltrahumanHeartScanLabels edited = labels.edited(null, Arrays.asList("fatigue", "dizziness"), "new");
        assertEquals("gardening", edited.getActivity());
        assertEquals(Arrays.asList("dizziness", "fatigue", "itching"), edited.getSymptoms());
        assertEquals("new", edited.getNote());

        // another activity replaces the unknown one
        assertEquals("sleeping", labels.edited("sleeping", Collections.emptyList(), "").getActivity());
        // all symptoms cleared, the unknown one stays
        assertEquals(Collections.singletonList("itching"), labels.edited(null, Collections.emptyList(), "").getSymptoms());
    }

    @Test
    public void editingAKnownActivityCanClearIt() {
        final UltrahumanHeartScanLabels labels = UltrahumanHeartScanLabels.of("sitting", Collections.singletonList("none"), "");
        final UltrahumanHeartScanLabels edited = labels.edited(null, Collections.emptyList(), "");
        assertTrue(edited.isEmpty());
        assertEquals(UltrahumanHeartScanLabels.EMPTY, edited);
    }

    @Test
    public void noSymptomsExcludesTheOthers() {
        List<String> selected = Collections.emptyList();
        selected = UltrahumanHeartScanLabels.toggleSymptom(selected, "dizziness", true);
        selected = UltrahumanHeartScanLabels.toggleSymptom(selected, "headache", true);
        assertEquals(Arrays.asList("dizziness", "headache"), selected);

        // none clears the others
        selected = UltrahumanHeartScanLabels.toggleSymptom(selected, "none", true);
        assertEquals(Collections.singletonList("none"), selected);

        // and another symptom clears none
        selected = UltrahumanHeartScanLabels.toggleSymptom(selected, "fatigue", true);
        assertEquals(Collections.singletonList("fatigue"), selected);

        // switching a symptom off only removes it
        selected = UltrahumanHeartScanLabels.toggleSymptom(selected, "fatigue", false);
        assertTrue(selected.isEmpty());
    }

    @Test
    public void toggleWorksOnASelectionThatHasTheChangeAlready() {
        // the chip that was tapped is checked already when the rule is applied
        assertEquals(Collections.singletonList("none"),
                UltrahumanHeartScanLabels.toggleSymptom(Arrays.asList("none", "dizziness"), "none", true));
        assertEquals(Collections.singletonList("dizziness"),
                UltrahumanHeartScanLabels.toggleSymptom(Arrays.asList("none", "dizziness"), "dizziness", true));
    }

    @Test
    public void aNoteIsOneLine() {
        assertEquals("one two three", UltrahumanHeartScanLabels.sanitizeNote("one\ntwo\r\nthree"));
        assertEquals("a b", UltrahumanHeartScanLabels.sanitizeNote("a\t\tb"));
        assertEquals("a b", UltrahumanHeartScanLabels.sanitizeNote("\n  a b \r\n"));
        assertEquals("", UltrahumanHeartScanLabels.sanitizeNote(" \n\t "));
        assertEquals("", UltrahumanHeartScanLabels.sanitizeNote(null));
        assertEquals("café ❤", UltrahumanHeartScanLabels.sanitizeNote("café ❤"));
    }

    @Test
    public void aNoteIsCutToTwoHundredCharacters() {
        final StringBuilder text = new StringBuilder();
        for (int i = 0; i < 300; i++) {
            text.append((char) ('a' + i % 26));
        }
        assertEquals(200, UltrahumanHeartScanLabels.sanitizeNote(text.toString()).length());
        assertEquals(text.substring(0, 200), UltrahumanHeartScanLabels.sanitizeNote(text.toString()));
        assertEquals(text.substring(0, 200), UltrahumanHeartScanLabels.sanitizeNote(text.substring(0, 200)));

        // a space at the cut goes away, and a character of two chars is not cut in the middle
        assertEquals(text.substring(0, 199), UltrahumanHeartScanLabels.sanitizeNote(text.substring(0, 199) + " tail"));
        final String emoji = "😀";
        final String withEmoji = text.substring(0, 199) + emoji;
        assertEquals(withEmoji, UltrahumanHeartScanLabels.sanitizeNote(withEmoji));
        assertEquals(text.substring(0, 199) + emoji, UltrahumanHeartScanLabels.sanitizeNote(withEmoji + "more"));
    }

    @Test
    public void replacesTheLabelsInAHeader() {
        final List<String> header = Arrays.asList(
                "# Raw PPG of a heart scan",
                "# start=2023-11-14T22:13:20Z",
                "# label_activity=sitting",
                "# label_symptoms=none",
                "# label_note=old",
                "# note=not a label",
                "# label_mood=calm",
                "# label_activity = walking");
        final UltrahumanHeartScanLabels labels = UltrahumanHeartScanLabels.of("working", Collections.singletonList("fatigue"), "");

        assertEquals(Arrays.asList(
                "# Raw PPG of a heart scan",
                "# start=2023-11-14T22:13:20Z",
                "# note=not a label",
                // a label of a newer version is not touched
                "# label_mood=calm",
                "# label_activity=working",
                "# label_symptoms=fatigue"), UltrahumanHeartScanLabels.replaceInHeader(header, labels));
    }

    @Test
    public void emptyLabelsRemoveAllLabelLines() {
        final List<String> header = Arrays.asList("# start=x", "# label_activity=sitting", "# label_note=old");
        assertEquals(Collections.singletonList("# start=x"),
                UltrahumanHeartScanLabels.replaceInHeader(header, UltrahumanHeartScanLabels.EMPTY));
    }

    @Test
    public void aHeaderWithoutLinesGetsTheLabels() {
        assertEquals(Collections.singletonList("# label_activity=other"),
                UltrahumanHeartScanLabels.replaceInHeader(Collections.emptyList(), UltrahumanHeartScanLabels.of("other", null, null)));
    }
}
