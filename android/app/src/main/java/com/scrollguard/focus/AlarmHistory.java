package com.scrollguard.focus;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * Persistent alarm ring & dismissal history so students always know whether
 * their alarm actually rang, when they turned it off, snoozed it, or missed it.
 */
final class AlarmHistory {
    static final String STATUS_RANG = "RANG";
    static final String STATUS_DISMISSED = "DISMISSED";
    static final String STATUS_SNOOZED = "SNOOZED";
    static final String STATUS_MISSED = "MISSED";

    private static final String KEY = "study_alarm_history_v1";
    private static final int MAX_ITEMS = 40;

    private AlarmHistory() { }

    static synchronized void log(Context context, String alarmId, String label,
                                 String scheduledTime, String status, String detail) {
        if (context == null) return;
        JSONArray all = readAll(context);
        JSONArray next = new JSONArray();
        try {
            JSONObject entry = new JSONObject()
                    .put("id", alarmId == null ? "" : alarmId)
                    .put("label", (label == null || label.trim().isEmpty()) ? "Study alarm" : label.trim())
                    .put("scheduled", scheduledTime == null ? "" : scheduledTime)
                    .put("status", status == null ? STATUS_RANG : status)
                    .put("detail", detail == null ? "" : detail)
                    .put("at", System.currentTimeMillis());
            next.put(entry);
            for (int i = 0; i < all.length() && next.length() < MAX_ITEMS; i++) {
                JSONObject old = all.optJSONObject(i);
                if (old != null) next.put(old);
            }
            Prefs.get(context).edit().putString(KEY, next.toString()).apply();
        } catch (Exception ignored) { }
    }

    static JSONArray recent(Context context, int limit) {
        JSONArray all = readAll(context);
        int max = Math.max(0, Math.min(limit, all.length()));
        JSONArray out = new JSONArray();
        for (int i = 0; i < max; i++) {
            JSONObject o = all.optJSONObject(i);
            if (o != null) out.put(o);
        }
        return out;
    }

    static void replaceAll(Context context, JSONArray items) {
        if (context == null || items == null) return;
        JSONArray trimmed = new JSONArray();
        for (int i = 0; i < items.length() && trimmed.length() < MAX_ITEMS; i++) {
            JSONObject o = items.optJSONObject(i);
            if (o != null) trimmed.put(o);
        }
        Prefs.get(context).edit().putString(KEY, trimmed.toString()).apply();
    }

    static void clear(Context context) {
        if (context == null) return;
        Prefs.get(context).edit().remove(KEY).apply();
    }

    static String formatEventTime(long millis) {
        if (millis <= 0) return "";
        SimpleDateFormat fmt = new SimpleDateFormat("EEE d MMM, hh:mm a", Locale.getDefault());
        return fmt.format(new Date(millis));
    }

    private static JSONArray readAll(Context context) {
        String raw = Prefs.get(context).getString(KEY, "[]");
        try {
            return new JSONArray(raw);
        } catch (Exception ignored) {
            return new JSONArray();
        }
    }
}
