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

import static nodomain.freeyourgadget.gadgetbridge.externalevents.heartrate.HeartRatePrefs.THIRD_PARTY_APPS_HEART_RATE;
import static nodomain.freeyourgadget.gadgetbridge.externalevents.heartrate.HeartRatePrefs.THIRD_PARTY_APPS_HEART_RATE_LAST_ASKED;
import static nodomain.freeyourgadget.gadgetbridge.externalevents.heartrate.HeartRatePrefs.THIRD_PARTY_APPS_HEART_RATE_LAST_ASKER;

import android.content.SharedPreferences;

import androidx.annotation.NonNull;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * Moves the switch that lets other apps read the heart rate of the ring, and the app that asked last, from the old
 * Ultrahuman specific preference keys to the keys that every device uses, once, when the ring connects, so a user who
 * allowed it keeps it allowed. Upstream never had the old keys: there nothing is found and nothing happens, so this class
 * can be dropped without any effect.
 * <p>
 * Pure Java apart from {@link #apply}, the decision is {@link #decide}.
 */
final class UltrahumanHeartRateMigration {
    static final String OLD_ALLOW = "ultrahuman_allow_app_heart_rate";
    static final String OLD_LAST_ASKER = "ultrahuman_last_heart_rate_asker";
    static final String OLD_LAST_ASKED = "ultrahuman_last_heart_rate_asked";

    /// What to write and what to remove
    static final class Edits {
        final Map<String, Object> put = new HashMap<>();
        final Set<String> remove = new TreeSet<>();

        boolean isEmpty() {
            return put.isEmpty() && remove.isEmpty();
        }
    }

    private UltrahumanHeartRateMigration() {
    }

    /**
     * A value of the old key is copied only if the new key is not set yet, so a user who already chose in the new settings
     * is not overruled. The old keys are removed in any case.
     *
     * @param prefs all preferences of the ring
     */
    @NonNull
    static Edits decide(@NonNull final Map<String, ?> prefs) {
        final Edits edits = new Edits();

        if (prefs.containsKey(OLD_ALLOW)) {
            if (prefs.get(OLD_ALLOW) instanceof Boolean && !prefs.containsKey(THIRD_PARTY_APPS_HEART_RATE)) {
                edits.put.put(THIRD_PARTY_APPS_HEART_RATE, prefs.get(OLD_ALLOW));
            }
            edits.remove.add(OLD_ALLOW);
        }

        if (prefs.containsKey(OLD_LAST_ASKER) || prefs.containsKey(OLD_LAST_ASKED)) {
            final boolean newSet = prefs.containsKey(THIRD_PARTY_APPS_HEART_RATE_LAST_ASKER)
                    || prefs.containsKey(THIRD_PARTY_APPS_HEART_RATE_LAST_ASKED);
            if (!newSet && prefs.get(OLD_LAST_ASKER) instanceof String && prefs.get(OLD_LAST_ASKED) instanceof Long) {
                edits.put.put(THIRD_PARTY_APPS_HEART_RATE_LAST_ASKER, prefs.get(OLD_LAST_ASKER));
                edits.put.put(THIRD_PARTY_APPS_HEART_RATE_LAST_ASKED, prefs.get(OLD_LAST_ASKED));
            }
            edits.remove.add(OLD_LAST_ASKER);
            edits.remove.add(OLD_LAST_ASKED);
        }

        return edits;
    }

    /// Moves the old preferences to the new keys, if there are any
    static void apply(@NonNull final SharedPreferences prefs) {
        final Edits edits = decide(prefs.getAll());
        if (edits.isEmpty()) {
            return;
        }
        final SharedPreferences.Editor editor = prefs.edit();
        for (final Map.Entry<String, Object> entry : edits.put.entrySet()) {
            if (entry.getValue() instanceof Boolean) {
                editor.putBoolean(entry.getKey(), (Boolean) entry.getValue());
            } else if (entry.getValue() instanceof Long) {
                editor.putLong(entry.getKey(), (Long) entry.getValue());
            } else if (entry.getValue() instanceof String) {
                editor.putString(entry.getKey(), (String) entry.getValue());
            }
        }
        for (final String key : edits.remove) {
            editor.remove(key);
        }
        editor.apply();
    }
}
