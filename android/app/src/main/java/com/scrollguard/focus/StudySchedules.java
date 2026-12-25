package com.scrollguard.focus;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.UUID;

/** Multiple named windows. All windows share the user's configured scheduled-app rules. */
final class StudySchedules {
    static final String KEY = "schedule_windows_v2";
    static JSONArray all(Context c) {
        String saved = Prefs.get(c).getString(KEY, null);
        if (saved != null) {
            try { return new JSONArray(saved); } catch (Exception ignored) { return new JSONArray(); }
        }
        JSONArray migrated = new JSONArray();
        if (Prefs.get(c).getBoolean("schedule_enabled", false)) migrated.put(make("Daily study",
                Prefs.get(c).getInt("schedule_start", 540), Prefs.get(c).getInt("schedule_end", 660),
                Prefs.get(c).getBoolean("schedule_weekdays", false) ? 31 : 127));
        save(c, migrated);
        return migrated;
    }
    static JSONObject make(String name, int start, int end, int days) {
        JSONObject item = new JSONObject();
        try { item.put("id", UUID.randomUUID().toString()).put("name", name).put("start", start)
                .put("end", end).put("days", days).put("enabled", true); } catch (Exception ignored) { }
        return item;
    }
    static void save(Context c, JSONArray values) {
        Prefs.get(c).edit().putString(KEY, values.toString()).apply();
        ScheduleWallpaper.refreshIfEnabledAsync(c);
        SupabaseClient.syncAllSilentIfSignedIn(c);
    }
    static boolean active(Context c) { return !activeNames(c).isEmpty(); }
    static String activeNames(Context c) {
        JSONArray all = all(c); StringBuilder names = new StringBuilder();
        for (int i = 0; i < all.length(); i++) {
            JSONObject item = all.optJSONObject(i);
            if (item != null && item.optBoolean("enabled") && ScheduleWindow.active(item.optInt("days"),
                    item.optInt("start"), item.optInt("end"), LocalDateTime.now())
                    && NetworkConditions.matches(c, item.optString("wifi"))) {
                if (names.length() > 0) names.append(", "); names.append(item.optString("name"));
            }
        }
        return names.toString();
    }
    static boolean hasEnabled(Context c) {
        JSONArray all = all(c);
        for (int i = 0; i < all.length(); i++) if (all.optJSONObject(i) != null && all.optJSONObject(i).optBoolean("enabled")) return true;
        return false;
    }
    static long nextBoundary(Context c) {
        long now = System.currentTimeMillis(), best = Long.MAX_VALUE;
        JSONArray all = all(c); LocalDateTime base = LocalDateTime.now().toLocalDate().atStartOfDay();
        for (int i = 0; i < all.length(); i++) {
            JSONObject item = all.optJSONObject(i);
            if (item == null || !item.optBoolean("enabled") || item.optInt("start") == item.optInt("end")) continue;
            for (int d = -1; d < 8; d++) {
                LocalDateTime day = base.plusDays(d);
                if ((item.optInt("days") & (1 << (day.getDayOfWeek().getValue() - 1))) == 0) continue;
                int start = item.optInt("start"), end = item.optInt("end");
                for (LocalDateTime edge : new LocalDateTime[]{day.plusMinutes(start), day.plusDays(end < start ? 1 : 0).plusMinutes(end)}) {
                    long value = edge.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
                    if (value > now && value < best) best = value;
                }
            }
        }
        return best == Long.MAX_VALUE ? 0 : best;
    }
}
