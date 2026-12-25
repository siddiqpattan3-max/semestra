package com.scrollguard.focus;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Local timetable and subject deadlines, scoped to the selected academic profile. */
final class EngineeringPlanner {
    private EngineeringPlanner() { }
    private static String timetableKey(Context c) { return "class_timetable_v1_" + StudyCatalog.selectionKey(c); }
    private static String reminderKey(Context c) { return "subject_reminders_v1_" + StudyCatalog.selectionKey(c); }
    private static String subjectKey(Context c) { return "personal_subjects_v1_" + StudyCatalog.selectionKey(c); }
    private static String projectRemovalKey(Context c) { return "timetable_project_removed_v2_" + StudyCatalog.selectionKey(c); }
    static boolean suppliedProfile(Context c) { return "vtu_AIML_3_2025".equals(StudyCatalog.selectionKey(c)); }

    static JSONArray timetable(Context c) {
        String raw = Prefs.get(c).getString(timetableKey(c), null);
        if (raw == null) {
            JSONArray initial = suppliedProfile(c) ? suppliedTimetable() : new JSONArray();
            Prefs.get(c).edit().putString(timetableKey(c), initial.toString())
                    .putBoolean(projectRemovalKey(c), true).apply();
            return initial;
        }
        try {
            JSONArray saved = new JSONArray(raw);
            if (!suppliedProfile(c) || Prefs.get(c).getBoolean(projectRemovalKey(c), false)) return saved;
            JSONArray withoutProject = new JSONArray();
            for (int i = 0; i < saved.length(); i++) {
                JSONObject slot = saved.optJSONObject(i);
                if (slot == null) continue;
                if ("1BCP308".equalsIgnoreCase(slot.optString("code").trim())
                        || "Project".equalsIgnoreCase(slot.optString("title").trim())) continue;
                withoutProject.put(slot);
            }
            Prefs.get(c).edit().putString(timetableKey(c), withoutProject.toString())
                    .putBoolean(projectRemovalKey(c), true).apply();
            return withoutProject;
        } catch (JSONException error) { return new JSONArray(); }
    }

    static JSONArray today(Context c, LocalDate date) {
        JSONArray result = new JSONArray(), all = timetable(c);
        if (WorkspaceData.holiday(c, date)) return result;
        int day = AcademicHolidays.effectiveTimetableDay(c, date);
        for (int i = 0; i < all.length(); i++) {
            JSONObject item = all.optJSONObject(i);
            if (item != null && item.optInt("day") == day) result.put(item);
        }
        return result;
    }

    static void saveTimetable(Context c, JSONArray entries) {
        Prefs.get(c).edit().putString(timetableKey(c), entries.toString()).apply();
        ScheduleWallpaper.refreshIfEnabledAsync(c);
        SupabaseClient.syncAllSilentIfSignedIn(c);
    }

    static JSONArray reminders(Context c) {
        try { return new JSONArray(Prefs.get(c).getString(reminderKey(c), "[]")); }
        catch (JSONException error) { return new JSONArray(); }
    }
    static void saveReminders(Context c, JSONArray reminders) {
        Prefs.get(c).edit().putString(reminderKey(c), reminders.toString()).apply();
        TodayClassesWidget.updateAll(c);
        TodayTasksWidget.updateAll(c);
        ScheduleWallpaper.refreshIfEnabledAsync(c);
        SupabaseClient.syncAllSilentIfSignedIn(c);
    }
    static JSONArray personalSubjects(Context c) {
        try { return new JSONArray(Prefs.get(c).getString(subjectKey(c), "[]")); }
        catch (JSONException error) { return new JSONArray(); }
    }
    static void saveSubjects(Context c, JSONArray subjects) {
        Prefs.get(c).edit().putString(subjectKey(c), subjects.toString()).apply();
    }

    /** Merge syllabus, class timetable and the student's own subjects without duplicate codes. */
    static List<JSONObject> subjects(Context c) {
        LinkedHashMap<String, JSONObject> combined = new LinkedHashMap<>();
        addSubjects(combined, BundledCatalog.subjects(c));
        addSubjects(combined, StudyCatalog.cached(c).optJSONArray("subjects"));
        addSubjects(combined, personalSubjects(c));
        JSONArray classes = timetable(c);
        for (int i = 0; i < classes.length(); i++) {
            JSONObject slot = classes.optJSONObject(i);
            if (slot == null || !slot.optBoolean("subject", true)) continue;
            String code = slot.optString("code"), name = slot.optString("title");
            if (code.isEmpty() && name.isEmpty()) continue;
            JSONObject subject = new JSONObject();
            try { subject.put("code", code).put("name", name); }
            catch (JSONException ignored) { continue; }
            addSubject(combined, subject);
        }
        return new ArrayList<>(combined.values());
    }
    private static void addSubjects(LinkedHashMap<String, JSONObject> into, JSONArray values) {
        if (values == null) return;
        for (int i = 0; i < values.length(); i++) {
            JSONObject item = values.optJSONObject(i);
            if (item != null) addSubject(into, item);
        }
    }
    private static void addSubject(LinkedHashMap<String, JSONObject> into, JSONObject item) {
        String code = item.optString("code").trim(), name = item.optString("name").trim();
        if (name.isEmpty()) return;
        String key = (code.isEmpty() ? name : code).toLowerCase(Locale.ROOT);
        JSONObject old = into.get(key);
        if (old == null || (old.optJSONArray("materials") == null && item.optJSONArray("materials") != null)) into.put(key, item);
    }

    static JSONObject newClass(int day, int start, int end, String title, String code, boolean lab, boolean subject) {
        JSONObject item = new JSONObject();
        try {
            item.put("id", UUID.randomUUID().toString()); item.put("day", day); item.put("start", start);
            item.put("end", end); item.put("title", title); item.put("code", code);
            item.put("lab", lab); item.put("subject", subject);
        } catch (JSONException ignored) { }
        return item;
    }
    private static void add(JSONArray into, int day, int start, int end, String title, String code, boolean lab, boolean subject) {
        into.put(newClass(day, start, end, title, code, lab, subject));
    }
    private static JSONArray suppliedTimetable() {
        JSONArray slots = new JSONArray();
        // Supplied image: AX, AIML third semester, 2025 regulation. FRI/SUN is printed as one row.
        add(slots, 1, 540, 595, "Mathematics III", "1BCS301", false, true);
        add(slots, 1, 595, 650, "Operating Systems", "1BCS304", false, true);
        add(slots, 1, 665, 775, "DSA Lab", "1BCSL306", true, true);
        add(slots, 1, 840, 1005, "Java Lab", "JAVA LAB", true, true);
        add(slots, 2, 540, 595, "Operating Systems", "1BCS304", false, true);
        add(slots, 2, 595, 650, "Digital Design & Computer Organization", "1BCS303", false, true);
        add(slots, 2, 665, 720, "Java", "1BCS302", false, true);
        add(slots, 2, 720, 775, "Library", "", false, false);
        add(slots, 2, 840, 950, "Math for Lateral Entry", "", false, false);
        add(slots, 3, 540, 595, "Data Structures & Algorithms", "1BCS305", false, true);
        add(slots, 3, 595, 650, "Operating Systems", "1BCS304", false, true);
        add(slots, 3, 665, 775, "Git Lab", "1BCSL307A", true, true);
        add(slots, 4, 540, 595, "Mathematics III", "1BCS301", false, true);
        add(slots, 4, 595, 650, "Java", "1BCS302", false, true);
        add(slots, 4, 665, 720, "Data Structures & Algorithms", "1BCS305", false, true);
        add(slots, 4, 720, 775, "Digital Design & Computer Organization", "1BCS303", false, true);
        for (int day : new int[]{5, 7}) {
            add(slots, day, 540, 595, "Data Structures & Algorithms", "1BCS305", false, true);
            add(slots, day, 595, 650, "Mathematics III", "1BCS301", false, true);
            add(slots, day, 665, 720, "Java", "1BCS302", false, true);
            add(slots, day, 720, 775, "Digital Design & Computer Organization", "1BCS303", false, true);
        }
        add(slots, 6, 540, 595, "Mathematics III", "1BCS301", false, true);
        add(slots, 6, 595, 650, "Digital Design & Computer Organization", "1BCS303", false, true);
        add(slots, 6, 665, 720, "Java", "1BCS302", false, true);
        add(slots, 6, 720, 775, "Library", "", false, false);
        add(slots, 6, 840, 1005, "Physical Education", "", false, false);
        return slots;
    }
}
