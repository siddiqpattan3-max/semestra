package com.scrollguard.focus;

import android.content.Context;
import android.util.Log;
import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Daily discipline habit tracker with streak computation and 7-day history. */
final class DisciplineHabits {
    static final String KEY = "discipline_habits_v1";
    static final String[] CUES = {"Morning", "Study", "Evening", "Anytime"};
    private static final int MAX_HABITS = 30;
    private static final int MAX_DAYS = 400;

    private DisciplineHabits() { }
    private static final String TAG = "DisciplineHabits";

    static JSONArray all(Context context) {
        try { return new JSONArray(Prefs.get(context).getString(KEY, "[]")); }
        catch (Exception ignored) { Log.w(TAG, "Failed to read discipline habits", ignored); return new JSONArray(); }
    }

    static void save(Context context, JSONArray habits) {
        Prefs.get(context).edit().putString(KEY, habits.toString()).apply();
        StudyRoutineWidget.updateAll(context);
        SupabaseClient.syncAllSilentIfSignedIn(context);
    }

    static boolean saveHabit(Context context, String id, String title, String cue) {
        return saveHabit(context, id, title, cue, 0);
    }

    static boolean saveHabit(Context context, String id, String title, String cue, int targetMinutes) {
        String cleanTitle = title == null ? "" : title.trim();
        if (cleanTitle.isEmpty() || cleanTitle.length() > 100) return false;
        String cleanCue = cue == null || cue.trim().isEmpty() ? "Anytime" : cue.trim();
        int clampedMinutes = Math.max(0, Math.min(240, targetMinutes));
        JSONArray all = all(context);
        try {
            if (id != null && !id.isEmpty()) {
                for (int i = 0; i < all.length(); i++) {
                    JSONObject item = all.optJSONObject(i);
                    if (item != null && id.equals(item.optString("id"))) {
                        item.put("title", cleanTitle).put("cue", cleanCue).put("targetMinutes", clampedMinutes);
                        save(context, all);
                        return true;
                    }
                }
            }
            if (all.length() >= MAX_HABITS) return false;
            JSONObject created = new JSONObject()
                    .put("id", UUID.randomUUID().toString())
                    .put("title", cleanTitle)
                    .put("cue", cleanCue)
                    .put("targetMinutes", clampedMinutes)
                    .put("days", new JSONArray());
            all.put(created);
            save(context, all);
            return true;
        } catch (Exception ignored) {
            Log.w(TAG, "Failed to save discipline habit", ignored);
            return false;
        }
    }

    static void remove(Context context, String id) {
        if (id == null || id.trim().isEmpty()) return;
        SupabaseClient.recordDeletedId(context, id);
        JSONArray all = all(context);
        for (int i = all.length() - 1; i >= 0; i--) {
            JSONObject item = all.optJSONObject(i);
            if (item != null && id.equals(item.optString("id"))) all.remove(i);
        }
        save(context, all);
    }

    static int addStarterPack(Context context) {
        String[][] starters = {
                {"30 min phone-free after waking up", "Morning"},
                {"Review today's class notes", "Evening"},
                {"Complete 1 deep focus session", "Study"},
                {"Prepare tomorrow's bag & lab record", "Evening"}
        };
        JSONArray existing = all(context);
        Set<String> titles = new HashSet<>();
        for (int i = 0; i < existing.length(); i++) {
            JSONObject item = existing.optJSONObject(i);
            if (item != null) titles.add(item.optString("title").trim().toLowerCase(java.util.Locale.ROOT));
        }
        int added = 0;
        for (String[] starter : starters) {
            if (!titles.contains(starter[0].toLowerCase(java.util.Locale.ROOT))
                    && saveHabit(context, "", starter[0], starter[1])) {
                added++;
            }
        }
        return added;
    }

    static boolean isDoneOn(JSONObject habit, LocalDate date) {
        if (habit == null || date == null) return false;
        JSONArray days = habit.optJSONArray("days");
        if (days == null) return false;
        String target = date.toString();
        for (int i = 0; i < days.length(); i++) {
            if (target.equals(days.optString(i))) return true;
        }
        return false;
    }

    static boolean toggle(Context context, String id, LocalDate date) {
        JSONArray all = all(context);
        String target = date.toString();
        for (int i = 0; i < all.length(); i++) {
            JSONObject habit = all.optJSONObject(i);
            if (habit == null || !id.equals(habit.optString("id"))) continue;
            Set<String> set = new HashSet<>();
            JSONArray days = habit.optJSONArray("days");
            if (days != null) {
                for (int j = 0; j < days.length(); j++) {
                    String value = days.optString(j);
                    if (!value.isEmpty()) set.add(value);
                }
            }
            boolean nowDone;
            if (set.contains(target)) {
                set.remove(target);
                nowDone = false;
            } else {
                set.add(target);
                nowDone = true;
            }
            List<String> sorted = new ArrayList<>(set);
            Collections.sort(sorted);
            if (sorted.size() > MAX_DAYS) sorted = sorted.subList(sorted.size() - MAX_DAYS, sorted.size());
            try {
                habit.put("days", new JSONArray(sorted));
                save(context, all);
                return nowDone;
            } catch (Exception ignored) {
                Log.w(TAG, "Failed to toggle discipline habit", ignored);
                return false;
            }
        }
        return false;
    }

    static int streak(JSONObject habit, LocalDate today) {
        if (habit == null) return 0;
        LocalDate cursor = isDoneOn(habit, today) ? today : today.minusDays(1);
        int run = 0;
        while (run < MAX_DAYS && isDoneOn(habit, cursor)) {
            run++;
            cursor = cursor.minusDays(1);
        }
        return run;
    }

    static int bestStreak(JSONObject habit) {
        if (habit == null) return 0;
        JSONArray days = habit.optJSONArray("days");
        if (days == null || days.length() == 0) return 0;
        List<LocalDate> dates = new ArrayList<>();
        for (int i = 0; i < days.length(); i++) {
            try { dates.add(LocalDate.parse(days.optString(i))); }
            catch (Exception ignored) { }
        }
        if (dates.isEmpty()) return 0;
        Collections.sort(dates);
        int best = 1, run = 1;
        for (int i = 1; i < dates.size(); i++) {
            if (dates.get(i).equals(dates.get(i - 1).plusDays(1))) {
                run++;
                best = Math.max(best, run);
            } else if (!dates.get(i).equals(dates.get(i - 1))) {
                run = 1;
            }
        }
        return best;
    }

    static int doneTodayCount(Context context, LocalDate today) {
        JSONArray all = all(context);
        int count = 0;
        for (int i = 0; i < all.length(); i++) {
            if (isDoneOn(all.optJSONObject(i), today)) count++;
        }
        return count;
    }

    static int totalCount(Context context) {
        return all(context).length();
    }

    static int weeklyRatePercent(Context context, LocalDate today) {
        JSONArray all = all(context);
        if (all.length() == 0) return 0;
        int doneSlots = 0;
        int totalSlots = all.length() * 7;
        for (int i = 0; i < all.length(); i++) {
            JSONObject habit = all.optJSONObject(i);
            for (int d = 0; d < 7; d++) {
                if (isDoneOn(habit, today.minusDays(d))) doneSlots++;
            }
        }
        return Math.round(doneSlots * 100f / totalSlots);
    }

    static int markAllDone(Context context, LocalDate date) {
        JSONArray all = all(context);
        String target = date.toString();
        int changed = 0;
        for (int i = 0; i < all.length(); i++) {
            JSONObject habit = all.optJSONObject(i);
            if (habit == null || isDoneOn(habit, date)) continue;
            JSONArray days = habit.optJSONArray("days");
            Set<String> set = new HashSet<>();
            if (days != null) {
                for (int j = 0; j < days.length(); j++) {
                    String val = days.optString(j);
                    if (!val.isEmpty()) set.add(val);
                }
            }
            set.add(target);
            List<String> sorted = new ArrayList<>(set);
            Collections.sort(sorted);
            if (sorted.size() > MAX_DAYS) sorted = sorted.subList(sorted.size() - MAX_DAYS, sorted.size());
            try {
                habit.put("days", new JSONArray(sorted));
                changed++;
            } catch (Exception ignored) { Log.w(TAG, "Failed to mark all habits done", ignored); }
        }
        if (changed > 0) save(context, all);
        return changed;
    }

    static int missingStarterCount(Context context) {
        String[] titles = {
                "30 min phone-free after waking up",
                "Review today's class notes",
                "Complete 1 deep focus session",
                "Prepare tomorrow's bag & lab record"
        };
        JSONArray existing = all(context);
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < existing.length(); i++) {
            JSONObject item = existing.optJSONObject(i);
            if (item != null) seen.add(item.optString("title").trim().toLowerCase(java.util.Locale.ROOT));
        }
        int missing = 0;
        for (String title : titles) {
            if (!seen.contains(title.toLowerCase(java.util.Locale.ROOT))) missing++;
        }
        return missing;
    }
}
