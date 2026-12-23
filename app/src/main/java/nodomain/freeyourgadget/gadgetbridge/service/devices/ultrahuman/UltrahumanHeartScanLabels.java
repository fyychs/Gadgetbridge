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

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * What the user says about a heart scan: the activity right before it, the symptoms during it and a note.
 * The official app asks the same two questions after a measurement, and the context is what anyone who looks at the
 * raw scan later needs. The lists of activities and symptoms are those of the official app, with "headache" added.
 * All of it is optional. The labels are kept in the comment lines at the start of the scan file, so they
 * travel with every export:
 * <pre>
 * # label_activity=sitting
 * # label_symptoms=dizziness;headache
 * # label_note=after the stairs
 * </pre>
 * A line that is absent means unset. Keys this version doesn't know are kept when the labels are written again,
 * so a file of a newer version loses nothing, but they are not shown. Pure Java, immutable.
 */
public final class UltrahumanHeartScanLabels {
    /// the longest note, in characters: a note is one line of the file header
    public static final int MAX_NOTE_LENGTH = 200;

    /// "No symptoms", which excludes all other symptoms, as in the official app
    public static final String SYMPTOM_NONE = "none";

    /// the keys of the activities, in the order they are shown
    public static final List<String> ACTIVITIES = Collections.unmodifiableList(Arrays.asList(
            "resting", "sitting", "standing", "walking", "working", "exercising", "sleeping", "other"));

    /// the keys of the symptoms, in the order they are shown and written
    public static final List<String> SYMPTOMS = Collections.unmodifiableList(Arrays.asList(
            SYMPTOM_NONE, "palpitations", "racing_heart", "shortness_of_breath", "chest_pain", "dizziness",
            "lightheadedness", "faintness", "confusion", "fatigue", "headache", "other"));

    public static final UltrahumanHeartScanLabels EMPTY = new UltrahumanHeartScanLabels(null, Collections.emptyList(), "");

    static final String KEY_ACTIVITY = "label_activity";
    static final String KEY_SYMPTOMS = "label_symptoms";
    static final String KEY_NOTE = "label_note";
    private static final String SYMPTOM_SEPARATOR = ";";

    @Nullable
    private final String activity;
    private final List<String> symptoms;
    @NonNull
    private final String note;

    private UltrahumanHeartScanLabels(@Nullable final String activity, @NonNull final List<String> symptoms, @NonNull final String note) {
        this.activity = activity;
        this.symptoms = symptoms;
        this.note = note;
    }

    /**
     * @param activity the key of the activity, {@code null} or empty if unset
     * @param symptoms the keys of the symptoms, the known ones are put into the order of {@link #SYMPTOMS} and
     *                 the unknown ones follow in the order given
     * @param note     free text, see {@link #sanitizeNote}
     */
    @NonNull
    public static UltrahumanHeartScanLabels of(@Nullable final String activity, @Nullable final Collection<String> symptoms,
                                               @Nullable final String note) {
        final String cleanActivity = activity == null || activity.trim().isEmpty() ? null : activity.trim();
        final List<String> cleanSymptoms = orderSymptoms(symptoms);
        final String cleanNote = sanitizeNote(note);
        if (cleanActivity == null && cleanSymptoms.isEmpty() && cleanNote.isEmpty()) {
            return EMPTY;
        }
        return new UltrahumanHeartScanLabels(cleanActivity, cleanSymptoms, cleanNote);
    }

    /**
     * The labels from the values of the header lines.
     *
     * @param symptoms the value of {@code label_symptoms}: keys separated by {@code ;}
     */
    @NonNull
    public static UltrahumanHeartScanLabels parse(@Nullable final String activity, @Nullable final String symptoms,
                                                  @Nullable final String note) {
        final List<String> keys = new ArrayList<>();
        if (symptoms != null) {
            keys.addAll(Arrays.asList(symptoms.split(SYMPTOM_SEPARATOR)));
        }
        return of(activity, keys, note);
    }

    /**
     * Makes a note fit on one line of the file: runs of line breaks, tabs and other control characters become one
     * space, the ends are trimmed, and it is cut to {@link #MAX_NOTE_LENGTH} characters.
     * A note with a line break could otherwise add header lines of its own, such as another {@code # key=value} pair.
     */
    @NonNull
    public static String sanitizeNote(@Nullable final String note) {
        if (note == null) {
            return "";
        }

        String clean = note.replaceAll("[\\p{Cc}\\p{Zl}\\p{Zp}]+", " ").trim();
        if (clean.codePointCount(0, clean.length()) > MAX_NOTE_LENGTH) {
            clean = clean.substring(0, clean.offsetByCodePoints(0, MAX_NOTE_LENGTH)).trim();
        }
        return clean;
    }

    /**
     * The symptoms that are selected after one was switched on or off: {@value #SYMPTOM_NONE} excludes all
     * others, so it clears them and every other symptom clears it.
     *
     * @param selected the keys that are selected, the change may be applied to them already
     */
    @NonNull
    public static List<String> toggleSymptom(@NonNull final Collection<String> selected, @NonNull final String key, final boolean checked) {
        final Set<String> result = new LinkedHashSet<>(selected);
        if (!checked) {
            result.remove(key);
        } else if (SYMPTOM_NONE.equals(key)) {
            result.clear();
            result.add(key);
        } else {
            result.remove(SYMPTOM_NONE);
            result.add(key);
        }
        return orderSymptoms(result);
    }

    private static List<String> orderSymptoms(@Nullable final Collection<String> symptoms) {
        if (symptoms == null || symptoms.isEmpty()) {
            return Collections.emptyList();
        }

        final Set<String> given = new LinkedHashSet<>();
        for (final String symptom : symptoms) {
            if (symptom != null && !symptom.trim().isEmpty()) {
                given.add(symptom.trim());
            }
        }

        final List<String> ordered = new ArrayList<>(given.size());
        for (final String known : SYMPTOMS) {
            if (given.remove(known)) {
                ordered.add(known);
            }
        }
        ordered.addAll(given);
        return Collections.unmodifiableList(ordered);
    }

    /// @return the key of the activity, which may be one this version doesn't know, or {@code null} if unset
    @Nullable
    public String getActivity() {
        return activity;
    }

    /// @return the activity if this version knows it, so the one that is shown
    @Nullable
    public String getKnownActivity() {
        return activity != null && ACTIVITIES.contains(activity) ? activity : null;
    }

    /// @return the keys of the symptoms in the order of {@link #SYMPTOMS}, the unknown ones last
    @NonNull
    public List<String> getSymptoms() {
        return symptoms;
    }

    /// @return the symptoms this version knows, so the ones that are shown
    @NonNull
    public List<String> getKnownSymptoms() {
        final List<String> known = new ArrayList<>(symptoms.size());
        for (final String symptom : symptoms) {
            if (SYMPTOMS.contains(symptom)) {
                known.add(symptom);
            }
        }
        return known;
    }

    /// @return the symptoms as in the file: the keys separated by {@code ;}, empty if there are none
    @NonNull
    public String formatSymptoms() {
        return String.join(SYMPTOM_SEPARATOR, symptoms);
    }

    /// @return the note, empty if there is none
    @NonNull
    public String getNote() {
        return note;
    }

    public boolean isEmpty() {
        return activity == null && symptoms.isEmpty() && note.isEmpty();
    }

    /**
     * The labels after the user changed what is shown: the known keys come from the dialog, and the keys this
     * version doesn't know stay as they were. An unknown activity is only replaced if another one is chosen.
     *
     * @param newActivity the chosen activity, {@code null} if none
     * @param newSymptoms the chosen symptoms
     */
    @NonNull
    public UltrahumanHeartScanLabels edited(@Nullable final String newActivity, @NonNull final Collection<String> newSymptoms,
                                            @Nullable final String newNote) {
        final List<String> merged = new ArrayList<>(newSymptoms);
        for (final String symptom : symptoms) {
            if (!SYMPTOMS.contains(symptom)) {
                merged.add(symptom);
            }
        }
        final String keptActivity = newActivity == null && activity != null && getKnownActivity() == null ? activity : newActivity;
        return of(keptActivity, merged, newNote);
    }

    /// @return the header lines of the labels, none for what is unset
    @NonNull
    public List<String> toHeaderLines() {
        final List<String> lines = new ArrayList<>(3);
        if (activity != null) {
            lines.add("# " + KEY_ACTIVITY + "=" + activity);
        }
        if (!symptoms.isEmpty()) {
            lines.add("# " + KEY_SYMPTOMS + "=" + formatSymptoms());
        }
        if (!note.isEmpty()) {
            lines.add("# " + KEY_NOTE + "=" + note);
        }
        return lines;
    }

    /**
     * The comment lines at the start of a scan file with the labels replaced: the old lines of the three labels are
     * dropped, all other lines stay as they are (also lines of labels a newer version added), and the new lines
     * follow the last one.
     *
     * @param header the comment lines of the file, each without its line break
     */
    @NonNull
    public static List<String> replaceInHeader(@NonNull final List<String> header, @NonNull final UltrahumanHeartScanLabels labels) {
        final List<String> result = new ArrayList<>(header.size() + 3);
        for (final String line : header) {
            if (!isLabelLine(line)) {
                result.add(line);
            }
        }
        result.addAll(labels.toHeaderLines());
        return result;
    }

    private static boolean isLabelLine(@NonNull final String line) {
        final int equals = line.indexOf('=');
        if (!line.startsWith("#") || equals < 0) {
            return false;
        }
        final String key = line.substring(1, equals).trim();
        return KEY_ACTIVITY.equals(key) || KEY_SYMPTOMS.equals(key) || KEY_NOTE.equals(key);
    }

    @Override
    public boolean equals(final Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof UltrahumanHeartScanLabels)) {
            return false;
        }
        final UltrahumanHeartScanLabels that = (UltrahumanHeartScanLabels) other;
        return Objects.equals(activity, that.activity) && symptoms.equals(that.symptoms) && note.equals(that.note);
    }

    @Override
    public int hashCode() {
        return Objects.hash(activity, symptoms, note);
    }

    @NonNull
    @Override
    public String toString() {
        return "UltrahumanHeartScanLabels{activity=" + activity + ", symptoms=" + symptoms + ", note=" + note + '}';
    }
}
