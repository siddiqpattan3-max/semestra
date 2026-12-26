package com.scrollguard.focus;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import android.util.Log;

/**
 * Persistent focus sessions. Every transition is resolved from the wall clock when a caller
 * reads the state, so this class needs no alarm, service, or background polling.
 */
final class FocusEngine {
    private static final String TAG = "FocusEngine";
    private static final String MODE = "focus_engine_mode";
    private static final String PHASE = "focus_engine_phase";
    private static final String PHASE_START = "focus_engine_phase_start";
    private static final String PHASE_END = "focus_engine_phase_end";
    private static final String FOCUS_MINUTES = "focus_engine_focus_minutes";
    private static final String BREAK_MINUTES = "focus_engine_break_minutes";
    private static final String CYCLE = "focus_engine_cycle";
    private static final String CYCLES = "focus_engine_cycles";
    private static final String PAUSED_AT = "focus_engine_paused_at";
    private static final String STRICT_SESSION = "focus_engine_strict_session";
    private static final String DAILY_PREFIX = "focus_engine_daily_";
    private static final String COMPLETED_SESSIONS = "focus_engine_completed_sessions";
    private static final int POMODORO_CYCLES = 4;
    private static final long MINUTE_MILLIS = 60_000L;

    private FocusEngine() { }

    /** Modes: "timer", "stopwatch", or "pomodoro". Starts with a focus phase. */
    static synchronized void start(Context context, String mode, int focusMinutes, int breakMinutes) {
        start(context, mode, focusMinutes, breakMinutes, POMODORO_CYCLES);
    }

    static synchronized void start(Context context, String mode, int focusMinutes, int breakMinutes, int cycles) {
        String normalized = mode == null ? "" : mode.toLowerCase(Locale.US);
        if (!normalized.equals("timer") && !normalized.equals("stopwatch") && !normalized.equals("pomodoro")) {
            throw new IllegalArgumentException("Unknown focus mode: " + mode);
        }
        advance(context);
        SharedPreferences prefs = Prefs.get(context);
        if (strictSession(context) && !"idle".equals(prefs.getString(MODE, "idle"))) return;
        boolean strict = Prefs.strict(context);
        if (strict && "stopwatch".equals(normalized)) {
            throw new IllegalStateException("Strict mode needs a timed focus session");
        }
        int focus = Math.max(1, Math.min(240, focusMinutes));
        int rest = Math.max(1, Math.min(60, breakMinutes));
        long now = System.currentTimeMillis();
        long end = normalized.equals("stopwatch") ? 0 : now + focus * MINUTE_MILLIS;
        SharedPreferences.Editor edit = prefs.edit()
                .putString("focus_session_subject", prefs.getString("focus_context_subject", "General study"))
                .putString("focus_session_profile", prefs.getString("focus_context_profile", "general"))
                .putString("focus_session_task", prefs.getString("focus_context_task", ""))
                .putString("focus_session_title", prefs.getString("focus_context_title", ""))
                .putString("focus_session_mode", normalized)
                .putBoolean(STRICT_SESSION, strict)
                .putString(MODE, normalized)
                .putString(PHASE, "focus")
                .putLong(PHASE_START, now)
                .putLong(PHASE_END, end)
                .putInt(FOCUS_MINUTES, focus)
                .putInt(BREAK_MINUTES, rest)
                .putInt(CYCLES, Math.max(1, Math.min(8, cycles)))
                .putInt(CYCLE, 1)
                .remove(PAUSED_AT)
                .remove("pause_end")
                .remove("break_end");
        edit.putLong("focus_end", end == 0 ? Long.MAX_VALUE : end).apply();
        FocusDnd.start(context, normalized, focus, rest, Math.max(1, Math.min(8, cycles)));
        if (end > 0) FocusReminderAlarm.schedule(context, end);
        else FocusReminderAlarm.cancel(context);
    }

    /** An interrupted countdown is not counted as completed. Stopwatch minutes are counted on stop. */
    static synchronized void stop(Context context) {
        advance(context);
        SharedPreferences prefs = Prefs.get(context);
        if (strictSession(context) && !"idle".equals(prefs.getString(MODE, "idle"))) return;
        if ("stopwatch".equals(prefs.getString(MODE, "idle"))
                && "focus".equals(prefs.getString(PHASE, "idle"))) {
            long stoppedAt = effectiveNow(prefs);
            long startedAt = prefs.getLong(PHASE_START, stoppedAt);
            long elapsed = Math.max(0, stoppedAt - startedAt);
            int minutes = (int) Math.min(Integer.MAX_VALUE, elapsed / MINUTE_MILLIS);
            if (minutes > 0) recordCompleted(context, startedAt, stoppedAt, minutes);
        }
        Prefs.get(context).edit().putString(MODE, "idle").putString(PHASE, "idle")
                .remove(PHASE_START).remove(PHASE_END).remove(PAUSED_AT).remove(STRICT_SESSION)
                .remove("focus_end").remove("break_end").apply();
        FocusDnd.restore(context);
        FocusReminderAlarm.cancel(context);
    }

    static synchronized boolean isPaused(Context context) { return Prefs.get(context).getLong(PAUSED_AT, 0) > 0; }

    /** Pausing freezes the clock, not the user's blocking rules. Strict sessions cannot be paused. */
    static synchronized void togglePause(Context context) {
        advance(context);
        SharedPreferences p = Prefs.get(context);
        if (strictSession(context) || "idle".equals(p.getString(MODE, "idle"))) return;
        long pausedAt = p.getLong(PAUSED_AT, 0), now = System.currentTimeMillis();
        if (pausedAt == 0) {
            p.edit().putLong(PAUSED_AT, now).apply();
            FocusReminderAlarm.cancel(context);
            return;
        }
        long delta = Math.max(0, now - pausedAt);
        SharedPreferences.Editor edit = p.edit().remove(PAUSED_AT)
                .putLong(PHASE_START, p.getLong(PHASE_START, now) + delta);
        long end = p.getLong(PHASE_END, 0);
        if (end > 0) {
            edit.putLong(PHASE_END, end + delta);
            if ("focus".equals(p.getString(PHASE, "idle"))) edit.putLong("focus_end", end + delta);
        }
        edit.apply();
        if (end > 0) FocusReminderAlarm.schedule(context, end + delta);
    }

    private static long effectiveNow(SharedPreferences p) {
        long paused = p.getLong(PAUSED_AT, 0);
        return paused > 0 ? paused : System.currentTimeMillis();
    }

    static synchronized boolean activeFocus(Context context) { return phase(context).equals("focus"); }

    /** Strictness is captured when a session starts and cannot be changed until it finishes. */
    static synchronized boolean strictSession(Context context) {
        SharedPreferences prefs = Prefs.get(context);
        return !"idle".equals(prefs.getString(MODE, "idle"))
                && prefs.getBoolean(STRICT_SESSION, false);
    }

    /** Strict Pomodoro breaks keep the app allowlist enforced for the full locked session. */
    static synchronized boolean protectionActive(Context context) {
        advance(context);
        SharedPreferences prefs = Prefs.get(context);
        return "focus".equals(prefs.getString(PHASE, "idle"))
                || (!"idle".equals(prefs.getString(MODE, "idle"))
                    && prefs.getBoolean(STRICT_SESSION, false));
    }

    /** Returns "idle", "focus", or "break". */
    static synchronized String phase(Context context) {
        advance(context);
        return Prefs.get(context).getString(PHASE, "idle");
    }

    static synchronized String mode(Context context) {
        advance(context);
        return Prefs.get(context).getString(MODE, "idle");
    }

    /** Countdown remaining. Returns -1 for a running stopwatch and 0 when idle. */
    static synchronized long remainingMillis(Context context) {
        advance(context);
        SharedPreferences prefs = Prefs.get(context);
        if ("idle".equals(prefs.getString(PHASE, "idle"))) return 0;
        if ("stopwatch".equals(prefs.getString(MODE, "idle"))) return -1;
        return Math.max(0, prefs.getLong(PHASE_END, 0) - effectiveNow(prefs));
    }

    static synchronized long elapsedMillis(Context context) {
        advance(context);
        SharedPreferences prefs = Prefs.get(context);
        if ("idle".equals(prefs.getString(PHASE, "idle"))) return 0;
        return Math.max(0, effectiveNow(prefs) - prefs.getLong(PHASE_START, 0));
    }

    /** One-based Pomodoro focus interval, 1..4. */
    static synchronized int cycle(Context context) {
        advance(context);
        return Prefs.get(context).getInt(CYCLE, 1);
    }
    static synchronized int targetCycles(Context context) { return Math.max(1, Math.min(8, Prefs.get(context).getInt(CYCLES, POMODORO_CYCLES))); }

    static synchronized int dailyMinutes(Context context) {
        advance(context);
        return Prefs.get(context).getInt(dayKey(LocalDate.now()), 0);
    }

    static synchronized int weeklyMinutes(Context context) {
        advance(context);
        LocalDate monday = LocalDate.now().with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        SharedPreferences prefs = Prefs.get(context);
        int total = 0;
        for (int i = 0; i < 7; i++) total += prefs.getInt(dayKey(monday.plusDays(i)), 0);
        return total;
    }

    static synchronized int streakDays(Context context) {
        advance(context);
        SharedPreferences prefs = Prefs.get(context);
        LocalDate day = LocalDate.now();
        if (prefs.getInt(dayKey(day), 0) == 0) day = day.minusDays(1);
        int streak = 0;
        while (streak < 3650 && prefs.getInt(dayKey(day), 0) > 0) {
            streak++;
            day = day.minusDays(1);
        }
        return streak;
    }

    static synchronized int completedSessions(Context context) {
        advance(context);
        return Prefs.get(context).getInt(COMPLETED_SESSIONS, 0);
    }

    static synchronized int longestStreakDays(Context context) {
        advance(context);
        SharedPreferences prefs = Prefs.get(context);
        List<LocalDate> activeDays = new ArrayList<>();
        for (Map.Entry<String, ?> entry : prefs.getAll().entrySet()) {
            if (!entry.getKey().startsWith(DAILY_PREFIX)) continue;
            if (entry.getValue() instanceof Number && ((Number) entry.getValue()).intValue() > 0) {
                try { activeDays.add(LocalDate.parse(entry.getKey().substring(DAILY_PREFIX.length()))); }
                catch (Exception ignored) { Log.w(TAG, "Failed to parse active day key", ignored); }
            }
        }
        if (activeDays.isEmpty()) return 0;
        Collections.sort(activeDays);
        int best = 1, run = 1;
        for (int i = 1; i < activeDays.size(); i++) {
            if (activeDays.get(i).equals(activeDays.get(i - 1).plusDays(1))) {
                run++;
                best = Math.max(best, run);
            } else if (!activeDays.get(i).equals(activeDays.get(i - 1))) {
                run = 1;
            }
        }
        return best;
    }

    static synchronized int totalMinutes(Context context) {
        advance(context);
        int total = 0;
        for (Map.Entry<String, ?> entry : Prefs.get(context).getAll().entrySet()) {
            if (entry.getKey().startsWith(DAILY_PREFIX) && entry.getValue() instanceof Number) {
                total += Math.max(0, ((Number) entry.getValue()).intValue());
            }
        }
        return total;
    }

    static synchronized JSONArray history(Context context) {
        try { return new JSONArray(Prefs.get(context).getString("focus_session_history_v1", "[]")); }
        catch (Exception ignored) { Log.w(TAG, "Failed to read focus session history", ignored); return new JSONArray(); }
    }

    /** Daily focus minutes keyed by ISO date (yyyy-MM-dd) for cross-device cloud sync. */
    static synchronized JSONObject dailyHistoryMap(Context context) {
        advance(context);
        JSONObject map = new JSONObject();
        for (Map.Entry<String, ?> entry : Prefs.get(context).getAll().entrySet()) {
            String key = entry.getKey();
            if (key != null && key.startsWith(DAILY_PREFIX) && entry.getValue() instanceof Number) {
                String date = key.substring(DAILY_PREFIX.length());
                int mins = Math.max(0, ((Number) entry.getValue()).intValue());
                if (date.length() == 10 && mins > 0) {
                    try { map.put(date, mins); } catch (Exception ignored) { }
                }
            }
        }
        return map;
    }

    static synchronized JSONArray parkingLot(Context context) {
        try { return new JSONArray(Prefs.get(context).getString("focus_parking_lot_v1", "[]")); }
        catch (Exception ignored) { Log.w(TAG, "Failed to read focus parking lot", ignored); return new JSONArray(); }
    }

    static synchronized void restoreCloudStats(Context context, JSONObject fStats) {
        if (context == null || fStats == null) return;
        SharedPreferences prefs = Prefs.get(context);
        SharedPreferences.Editor ed = prefs.edit();
        if (fStats.optInt("dailyGoal", 0) > 0) {
            ed.putInt("daily_focus_goal", fStats.optInt("dailyGoal", 180));
        }
        String todayKey = dayKey(LocalDate.now());
        int cloudDaily = Math.max(0, fStats.optInt("dailyMinutes", 0));
        if (cloudDaily > prefs.getInt(todayKey, 0)) {
            ed.putInt(todayKey, cloudDaily);
        }
        int cloudSessions = Math.max(0, fStats.optInt("completedSessions", 0));
        if (cloudSessions > prefs.getInt(COMPLETED_SESSIONS, 0)) {
            ed.putInt(COMPLETED_SESSIONS, cloudSessions);
        }
        JSONObject histObj = fStats.optJSONObject("history");
        if (histObj != null) {
            java.util.Iterator<String> keys = histObj.keys();
            while (keys.hasNext()) {
                String d = keys.next();
                int m = Math.max(0, histObj.optInt(d, 0));
                if (d.length() == 10 && m > prefs.getInt(DAILY_PREFIX + d, 0)) {
                    ed.putInt(DAILY_PREFIX + d, m);
                }
            }
        }
        JSONArray cloudPark = fStats.optJSONArray("parkingLot");
        if (cloudPark != null && cloudPark.length() > 0) {
            JSONArray merged = parkingLot(context);
            java.util.LinkedHashSet<String> seen = new java.util.LinkedHashSet<>();
            for (int i = 0; i < merged.length(); i++) {
                String s = merged.optString(i, "").trim();
                if (!s.isEmpty()) seen.add(s);
            }
            for (int i = 0; i < cloudPark.length(); i++) {
                String s = cloudPark.optString(i, "").trim();
                if (!s.isEmpty()) seen.add(s);
            }
            JSONArray out = new JSONArray();
            for (String s : seen) out.put(s);
            ed.putString("focus_parking_lot_v1", out.toString());
        }
        ed.apply();
    }

    static synchronized void parkThought(Context context, String text) {
        String clean = text == null ? "" : text.trim();
        if (clean.isEmpty()) return;
        JSONArray list = parkingLot(context);
        while (list.length() >= 30) list.remove(0);
        try {
            list.put(new JSONObject().put("id", UUID.randomUUID().toString())
                    .put("text", clean.substring(0, Math.min(200, clean.length())))
                    .put("at", System.currentTimeMillis())
                    .put("subject", Prefs.get(context).getString("focus_session_subject", "General study")));
            Prefs.get(context).edit().putString("focus_parking_lot_v1", list.toString()).apply();
        } catch (Exception ignored) { Log.w(TAG, "Failed to park thought", ignored); }
    }

    static synchronized void removeParkedThought(Context context, String id) {
        JSONArray list = parkingLot(context);
        for (int i = list.length() - 1; i >= 0; i--) {
            JSONObject item = list.optJSONObject(i);
            if (item != null && id.equals(item.optString("id"))) list.remove(i);
        }
        Prefs.get(context).edit().putString("focus_parking_lot_v1", list.toString()).apply();
    }

    static synchronized void clearParkingLot(Context context) {
        Prefs.get(context).edit().remove("focus_parking_lot_v1").apply();
    }

    private static void advance(Context context) {
        SharedPreferences prefs = Prefs.get(context);
        String mode = prefs.getString(MODE, "idle");
        String phase = prefs.getString(PHASE, "idle");
        if ("idle".equals(mode) || "idle".equals(phase) || "stopwatch".equals(mode) || prefs.getLong(PAUSED_AT, 0) > 0) return;

        long now = System.currentTimeMillis();
        long end = prefs.getLong(PHASE_END, 0);
        if (end <= 0 || now < end) return;

        String sessionMode = mode;
        boolean sessionStrict = prefs.getBoolean(STRICT_SESSION, false);
        int focus = Math.max(1, prefs.getInt(FOCUS_MINUTES, 25));
        int rest = Math.max(1, prefs.getInt(BREAK_MINUTES, 5));
        int cycle = Math.max(1, prefs.getInt(CYCLE, 1));
        Map<String, Integer> credited = new HashMap<>();
        int completed = 0;
        boolean completedFocusPhase = false;
        // A Pomodoro is finite, with at most eight focus rounds.
        while (now >= end) {
            if ("focus".equals(phase)) {
                completedFocusPhase = true;
                creditInterval(credited, end - focus * MINUTE_MILLIS, end, focus);
                completed++;
                if ("timer".equals(mode) || cycle >= targetCycles(context)) {
                    mode = "idle";
                    phase = "idle";
                    break;
                }
                phase = "break";
                end += rest * MINUTE_MILLIS;
            } else if ("break".equals(phase)) {
                phase = "focus";
                cycle++;
                end += focus * MINUTE_MILLIS;
            } else {
                mode = "idle";
                phase = "idle";
                break;
            }
        }

        SharedPreferences.Editor edit = prefs.edit().putString(MODE, mode).putString(PHASE, phase)
                .putInt(CYCLE, cycle).putInt(COMPLETED_SESSIONS,
                        prefs.getInt(COMPLETED_SESSIONS, 0) + completed);
        for (Map.Entry<String, Integer> entry : credited.entrySet()) {
            edit.putInt(entry.getKey(), prefs.getInt(entry.getKey(), 0) + entry.getValue());
        }
        if (completedFocusPhase) edit.remove("break_end");
        if ("idle".equals(phase)) {
            edit.remove(PHASE_START).remove(PHASE_END).remove(STRICT_SESSION)
                    .remove("focus_end").remove("break_end");
        } else {
            long duration = ("focus".equals(phase) ? focus : rest) * MINUTE_MILLIS;
            edit.putLong(PHASE_START, end - duration).putLong(PHASE_END, end);
            if ("focus".equals(phase)) edit.putLong("focus_end", end);
            else edit.remove("focus_end");
        }
        edit.apply();
        if ("idle".equals(phase)) {
            FocusDnd.restore(context);
            FocusReminderAlarm.cancel(context);
        } else {
            FocusReminderAlarm.schedule(context, end);
        }
        if (completed > 0) creditSubject(context, completed * focus, sessionMode, sessionStrict);
    }

    private static void creditSubject(Context context, int minutes, String mode, boolean strict) {
        SharedPreferences prefs = Prefs.get(context);
        String subject = prefs.getString("focus_session_subject", "General study");
        String profile = prefs.getString("focus_session_profile", "general");
        String taskTitle = prefs.getString("focus_session_title", "");
        String key = "focus_subject_" + profile + "_" + subject;
        JSONArray history = history(context);
        while (history.length() >= 50) history.remove(0);
        try {
            history.put(new JSONObject()
                    .put("at", System.currentTimeMillis())
                    .put("minutes", minutes)
                    .put("mode", mode == null || mode.isEmpty() ? "timer" : mode)
                    .put("subject", subject)
                    .put("task", taskTitle)
                    .put("strict", strict));
        } catch (Exception ignored) { Log.w(TAG, "Failed to record focus session history", ignored); }
        prefs.edit().putInt(key, prefs.getInt(key, 0) + minutes)
                .putString("focus_session_history_v1", history.toString())
                .putBoolean("focus_review_pending", true).apply();
        autoTickFocusHabit(context);
        SupabaseClient.syncAllSilentIfSignedIn(context);
    }

    private static void autoTickFocusHabit(Context context) {
        try {
            JSONArray habits = DisciplineHabits.all(context);
            LocalDate today = LocalDate.now();
            for (int i = 0; i < habits.length(); i++) {
                JSONObject h = habits.optJSONObject(i);
                if (h == null) continue;
                String title = h.optString("title", "").toLowerCase(Locale.US);
                if (title.contains("focus") && !DisciplineHabits.isDoneOn(h, today)) {
                    DisciplineHabits.toggle(context, h.optString("id"), today);
                }
            }
        } catch (Exception ignored) { Log.w(TAG, "Failed to auto-tick focus habit", ignored); }
    }

    private static void recordCompleted(Context context, long start, long end, int minutes) {
        SharedPreferences prefs = Prefs.get(context);
        Map<String, Integer> credited = new HashMap<>();
        creditInterval(credited, start, end, minutes);
        SharedPreferences.Editor edit = prefs.edit()
                .putInt(COMPLETED_SESSIONS, prefs.getInt(COMPLETED_SESSIONS, 0) + 1);
        for (Map.Entry<String, Integer> entry : credited.entrySet()) {
            edit.putInt(entry.getKey(), prefs.getInt(entry.getKey(), 0) + entry.getValue());
        }
        edit.apply();
        creditSubject(context, minutes, "stopwatch", false);
    }

    /** Split completed minutes at local midnights; the last day receives any partial-minute remainder. */
    private static void creditInterval(Map<String, Integer> credited, long start, long end, int minutes) {
        ZoneId zone = ZoneId.systemDefault();
        long cursor = start;
        int remaining = minutes;
        while (cursor < end && remaining > 0) {
            LocalDate day = Instant.ofEpochMilli(cursor).atZone(zone).toLocalDate();
            long midnight = day.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();
            long segmentEnd = Math.min(end, midnight <= cursor ? end : midnight);
            int part = segmentEnd >= end ? remaining : (int) Math.min(remaining, (segmentEnd - cursor) / MINUTE_MILLIS);
            if (part > 0) {
                String key = dayKey(day);
                credited.put(key, credited.getOrDefault(key, 0) + part);
                remaining -= part;
            }
            cursor = segmentEnd;
        }
    }

    private static String dayKey(LocalDate day) { return DAILY_PREFIX + day; }
}
