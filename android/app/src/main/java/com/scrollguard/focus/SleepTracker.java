package com.scrollguard.focus;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/**
 * Tracks night sleep and daytime naps with cumulative daily totals,
 * weekly averages, mood check-ins, and daily life reflections.
 */
final class SleepTracker {
    private static final String KEY_ACTIVE_START = "sleep_active_start_ms_v1";
    private static final String KEY_SESSIONS = "sleep_sessions_v1";
    private static final String KEY_NOTES = "routine_daily_notes_v1";
    private static final int MAX_SESSIONS = 120;

    private SleepTracker() { }

    static boolean isSleeping(Context context) {
        return activeStartMs(context) > 0;
    }

    static long activeStartMs(Context context) {
        return Prefs.get(context).getLong(KEY_ACTIVE_START, 0L);
    }

    static synchronized void startSleep(Context context) {
        if (isSleeping(context)) return;
        Prefs.get(context).edit().putLong(KEY_ACTIVE_START, System.currentTimeMillis()).apply();
        StudyRoutineWidget.updateAll(context);
        ScheduleWallpaper.refreshIfEnabledAsync(context);
        SupabaseClient.syncAllSilentIfSignedIn(context);
    }

    static synchronized long wakeUp(Context context) {
        long start = activeStartMs(context);
        long now = System.currentTimeMillis();
        Prefs.get(context).edit().putLong(KEY_ACTIVE_START, 0L).apply();
        if (start <= 0 || now <= start) {
            StudyRoutineWidget.updateAll(context);
            ScheduleWallpaper.refreshIfEnabledAsync(context);
            SupabaseClient.syncAllSilentIfSignedIn(context);
            return 0L;
        }
        long durMs = now - start;
        String dateKey = Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate().toString();
        JSONArray all = readSessions(context);
        JSONArray next = new JSONArray();
        try {
            next.put(new JSONObject()
                    .put("start", start)
                    .put("end", now)
                    .put("dur_ms", durMs)
                    .put("date", dateKey));
            for (int i = 0; i < all.length() && next.length() < MAX_SESSIONS; i++) {
                JSONObject o = all.optJSONObject(i);
                if (o != null) next.put(o);
            }
            Prefs.get(context).edit().putString(KEY_SESSIONS, next.toString()).apply();
        } catch (Exception ignored) { }
        StudyRoutineWidget.updateAll(context);
        ScheduleWallpaper.refreshIfEnabledAsync(context);
        SupabaseClient.syncAllSilentIfSignedIn(context);
        return durMs / 60_000L;
    }

    static synchronized boolean toggleSleep(Context context) {
        if (isSleeping(context)) {
            wakeUp(context);
            return false; // now awake
        } else {
            startSleep(context);
            return true; // now sleeping
        }
    }

    static long totalMinutesOn(Context context, LocalDate date) {
        String key = date.toString();
        JSONArray all = readSessions(context);
        long totalMs = 0L;
        for (int i = 0; i < all.length(); i++) {
            JSONObject s = all.optJSONObject(i);
            if (s != null && key.equals(s.optString("date"))) {
                totalMs += Math.max(0L, s.optLong("dur_ms", 0L));
            }
        }
        if (date.equals(LocalDate.now()) && isSleeping(context)) {
            long start = activeStartMs(context);
            if (System.currentTimeMillis() > start) {
                totalMs += (System.currentTimeMillis() - start);
            }
        }
        return totalMs / 60_000L;
    }

    static List<JSONObject> sessionsOn(Context context, LocalDate date) {
        String key = date.toString();
        JSONArray all = readSessions(context);
        List<JSONObject> out = new ArrayList<>();
        for (int i = 0; i < all.length(); i++) {
            JSONObject s = all.optJSONObject(i);
            if (s != null && key.equals(s.optString("date"))) out.add(s);
        }
        return out;
    }

    static long weeklyAverageMinutes(Context context, LocalDate today) {
        long sum = 0;
        int days = 0;
        for (int i = 0; i < 7; i++) {
            long m = totalMinutesOn(context, today.minusDays(i));
            if (m > 0) {
                sum += m;
                days++;
            }
        }
        return days == 0 ? 0 : sum / days;
    }

    static String formatDuration(long minutes) {
        if (minutes <= 0) return "0m";
        long h = minutes / 60;
        long m = minutes % 60;
        if (h == 0) return m + "m";
        return h + "h " + m + "m";
    }

    static String formatClock(long millis) {
        if (millis <= 0) return "";
        return new SimpleDateFormat("hh:mm a", Locale.getDefault()).format(new Date(millis));
    }

    static void saveDailyCheckIn(Context context, LocalDate date, String mood, String note) {
        JSONObject map = readNotes(context);
        try {
            map.put(date.toString(), new JSONObject()
                    .put("mood", mood == null ? "" : mood)
                    .put("note", note == null ? "" : note.trim()));
            Prefs.get(context).edit().putString(KEY_NOTES, map.toString()).apply();
        } catch (Exception ignored) { }
    }

    static JSONObject dailyCheckIn(Context context, LocalDate date) {
        return readNotes(context).optJSONObject(date.toString());
    }

    static JSONArray allSessions(Context context) {
        return readSessions(context);
    }

    static JSONObject allNotes(Context context) {
        return readNotes(context);
    }

    static void restoreCloud(Context context, long activeStartMs, JSONArray sessions, JSONObject notes) {
        if (context == null) return;
        android.content.SharedPreferences.Editor ed = Prefs.get(context).edit();
        if (activeStartMs >= 0L) ed.putLong(KEY_ACTIVE_START, activeStartMs);
        if (sessions != null) ed.putString(KEY_SESSIONS, sessions.toString());
        if (notes != null) ed.putString(KEY_NOTES, notes.toString());
        ed.apply();
    }

    private static JSONArray readSessions(Context context) {
        try { return new JSONArray(Prefs.get(context).getString(KEY_SESSIONS, "[]")); }
        catch (Exception ignored) { return new JSONArray(); }
    }

    private static JSONObject readNotes(Context context) {
        try { return new JSONObject(Prefs.get(context).getString(KEY_NOTES, "{}")); }
        catch (Exception ignored) { return new JSONObject(); }
    }
}
