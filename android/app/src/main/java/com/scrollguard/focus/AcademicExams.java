package com.scrollguard.focus;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

/** One-time editable import of the VTU 2025 Scheme Semester 3 (Jan/Feb 2027, 2:00–5:00 PM) exam timetable. */
final class AcademicExams {
    private static final String[][] EXAMS = {
            {"1BCS301", "Mathematics III (1BMATCS301)", "1BCS301 SEE Exam (2:00–5:00 PM)", "2027-01-18"},
            {"1BCS302", "Object Oriented Programming with Java", "1BCS302 Java SEE Exam (2:00–5:00 PM)", "2027-01-21"},
            {"1BCS303", "Digital Design & Computer Organization", "1BCS303 DD&CO SEE Exam (2:00–5:00 PM)", "2027-01-27"},
            {"1BCS304", "Operating Systems", "1BCS304 OS SEE Exam (2:00–5:00 PM)", "2027-02-01"},
            {"1BCS305", "Data Structures and Applications", "1BCS305 DSA SEE Exam (2:00–5:00 PM)", "2027-02-03"}
    };

    private AcademicExams() { }

    static String marker(Context context) {
        return "academic_exams_vtu2025_v1_" + StudyCatalog.selectionKey(context);
    }

    static synchronized void ensureImported(Context context) {
        if (!EngineeringPlanner.suppliedProfile(context) || Prefs.get(context).getBoolean(marker(context), false)) {
            return;
        }
        JSONArray existing = EngineeringPlanner.reminders(context);
        boolean changed = false;
        for (String[] row : EXAMS) {
            String code = row[0];
            String subjectName = row[1];
            String title = row[2];
            String due = row[3];
            String id = "vtu2025-see-" + code.toLowerCase(java.util.Locale.ROOT);
            if (alreadyExists(existing, id, code, due)) continue;
            try {
                existing.put(new JSONObject()
                        .put("id", id)
                        .put("subjectCode", code)
                        .put("subjectName", subjectName)
                        .put("title", title)
                        .put("kind", "Exam")
                        .put("priority", "High")
                        .put("due", due)
                        .put("done", false)
                        .put("notes", "VTU B.E. 2025 Scheme III Semester Examination · 2:00 PM to 5:00 PM"));
                changed = true;
            } catch (JSONException ignored) { }
        }
        if (changed) EngineeringPlanner.saveReminders(context, existing);
        Prefs.get(context).edit().putBoolean(marker(context), true).apply();
    }

    private static boolean alreadyExists(JSONArray existing, String id, String code, String due) {
        for (int i = 0; i < existing.length(); i++) {
            JSONObject item = existing.optJSONObject(i);
            if (item == null) continue;
            if (id.equals(item.optString("id"))) return true;
            if ("Exam".equalsIgnoreCase(item.optString("kind"))
                    && code.equalsIgnoreCase(item.optString("subjectCode").trim())
                    && due.equals(item.optString("due").trim())) {
                return true;
            }
        }
        return false;
    }
}
