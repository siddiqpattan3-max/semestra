package com.scrollguard.focus;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/** Subject tasks, exams, holidays and review cards; all scoped to the current academic profile. */
final class WorkspaceData {
    static String key(Context c, String area) { return "workspace_" + area + "_" + StudyCatalog.selectionKey(c); }
    static JSONArray read(Context c, String area) {
        if ("holidays".equals(area)) AcademicHolidays.ensureImported(c);
        try { return new JSONArray(Prefs.get(c).getString(key(c, area), "[]")); } catch (Exception ignored) { return new JSONArray(); }
    }
    static void save(Context c, String area, JSONArray values) {
        Prefs.get(c).edit().putString(key(c, area), values.toString()).apply();
        if ("cards".equals(area) || "holidays".equals(area)) SupabaseClient.syncAllSilentIfSignedIn(c);
    }
    static JSONArray tasks(Context c) {
        JSONArray all = EngineeringPlanner.reminders(c);
        if (!Prefs.get(c).getBoolean("workspace_tasks_migrated", false)) {
            try {
                JSONArray old = new JSONArray(Prefs.get(c).getString("tasks", "[]"));
                for (int i = 0; i < old.length(); i++) {
                    JSONObject task = old.optJSONObject(i); if (task == null) continue;
                    task.put("id", UUID.randomUUID().toString()).put("kind", "Task").put("priority", "Normal");
                    all.put(task);
                }
                EngineeringPlanner.saveReminders(c, all);
                Prefs.get(c).edit().putBoolean("workspace_tasks_migrated", true).apply();
            } catch (Exception ignored) { }
        }
        return all;
    }
    static List<JSONObject> sortedTasks(Context c, boolean done) {
        List<JSONObject> list = new ArrayList<>(); JSONArray all = tasks(c);
        for (int i = 0; i < all.length(); i++) {
            JSONObject item = all.optJSONObject(i); if (item != null && item.optBoolean("done") == done) list.add(item);
        }
        list.sort(Comparator.comparing((JSONObject o) -> o.optString("due").isEmpty() ? "9999" : o.optString("due"))
                .thenComparingInt(o -> "High".equals(o.optString("priority")) ? 0 : 1));
        return list;
    }
    static void putTask(Context c, JSONObject item) {
        JSONArray values = tasks(c); boolean found = false;
        for (int i = 0; i < values.length(); i++) if (values.optJSONObject(i) != null
                && values.optJSONObject(i).optString("id").equals(item.optString("id"))) {
            try { values.put(i, item); } catch (Exception ignored) { } found = true; break;
        }
        if (!found) values.put(item);
        EngineeringPlanner.saveReminders(c, values); EngineeringReminderAlarm.schedule(c);
    }
    static void complete(Context c, JSONObject item) {
        try {
            boolean done = !item.optBoolean("done");
            item.put("done", done);
            if (done) item.put("doneAt", System.currentTimeMillis());
            else item.remove("doneAt");
            putTask(c, item);
            if (done && item.optInt("repeatDays") > 0) {
                JSONObject next = new JSONObject(item.toString());
                LocalDate date;
                try { date = LocalDate.parse(item.optString("due")); } catch (Exception e) { date = LocalDate.now(); }
                int repeat = item.optInt("repeatDays");
                do { date = date.plusDays(repeat); } while (!date.isAfter(LocalDate.now()));
                next.put("id", UUID.randomUUID().toString()).put("done", false).put("due", date.toString()).put("stepsDone", "");
                // A repeat is generated once even if a completed item is reopened.
                if (!item.optBoolean("repeatGenerated")) { item.put("repeatGenerated", true); putTask(c, item); next.remove("repeatGenerated"); putTask(c, next); }
            }
        } catch (Exception ignored) { }
    }
    static boolean holiday(Context c, LocalDate date) {
        return !holidayName(c, date).isEmpty();
    }
    static String holidayName(Context c, LocalDate date) {
        boolean sundaySwap = AcademicHolidays.isWeeklyHolidaySwapActive(c);
        JSONArray all = read(c, "holidays");
        for (int i = 0; i < all.length(); i++) {
            JSONObject item = all.optJSONObject(i); if (item == null) continue;
            try {
                if (!date.isBefore(LocalDate.parse(item.optString("start"))) && !date.isAfter(LocalDate.parse(item.optString("end")))) {
                    String name = item.optString("name").trim();
                    if (sundaySwap && AcademicHolidays.isAutoFridayHolidayEntry(name)) continue;
                    return name.isEmpty() ? "Holiday" : name;
                }
            } catch (Exception ignored) { }
        }
        if (sundaySwap && date.getDayOfWeek() == java.time.DayOfWeek.SUNDAY) return "Sunday holiday";
        return "";
    }
    static void rateCard(Context c, JSONObject card, boolean remembered) {
        rateCard(c, card, remembered ? 1 : 0);
    }

    /** quality: 0 = Again (today), 1 = Good (2x interval), 2 = Easy (3x interval, min 4d). */
    static void rateCard(Context c, JSONObject card, int quality) {
        try {
            int prev = card.optInt("interval");
            int interval = quality <= 0 ? 0
                    : quality >= 2 ? Math.min(90, Math.max(4, prev * 3))
                    : Math.min(90, Math.max(1, prev * 2));
            card.put("interval", interval).put("reviews", card.optInt("reviews") + 1)
                    .put("due", LocalDate.now().plusDays(interval).toString());
            JSONArray all = read(c, "cards");
            for (int i = 0; i < all.length(); i++) if (all.optJSONObject(i) != null && all.optJSONObject(i).optString("id").equals(card.optString("id"))) all.put(i, card);
            save(c, "cards", all);
        } catch (Exception ignored) { }
    }
}
