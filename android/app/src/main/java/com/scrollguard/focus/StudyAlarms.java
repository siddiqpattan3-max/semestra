package com.scrollguard.focus;

import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Persistent wake-up and study alarms backed by AlarmManager.setAlarmClock. */
final class StudyAlarms {
    static final String KEY = "study_alarms_v1";
    private static final int MAX_ALARMS = 24;

    static final class NextAlarm {
        final JSONObject alarm;
        final long triggerAtMillis;
        final ZonedDateTime triggerTime;

        NextAlarm(JSONObject alarm, long triggerAtMillis, ZonedDateTime triggerTime) {
            this.alarm = alarm;
            this.triggerAtMillis = triggerAtMillis;
            this.triggerTime = triggerTime;
        }
    }

    private StudyAlarms() { }

    static List<JSONObject> list(Context context) {
        List<JSONObject> items = new ArrayList<>();
        try {
            JSONArray raw = new JSONArray(Prefs.get(context).getString(KEY, "[]"));
            for (int i = 0; i < raw.length(); i++) {
                JSONObject item = raw.optJSONObject(i);
                if (item != null) items.add(item);
            }
        } catch (JSONException ignored) { }
        items.sort(Comparator.comparingInt((JSONObject a) -> a.optInt("hour", 7) * 60 + a.optInt("minute", 0))
                .thenComparing(a -> a.optString("label", "")));
        return items;
    }

    static boolean save(Context context, String id, int hour, int minute, String label,
                        int daysMask, boolean enabled, boolean skipHolidays, boolean vibrate) {
        return save(context, id, hour, minute, label, daysMask, enabled, skipHolidays, vibrate, "", "");
    }

    static boolean save(Context context, String id, int hour, int minute, String label,
                        int daysMask, boolean enabled, boolean skipHolidays, boolean vibrate,
                        String ringtoneUri, String ringtoneTitle) {
        return save(context, id, hour, minute, label, daysMask, enabled, skipHolidays, vibrate,
                ringtoneUri, ringtoneTitle, false, "");
    }

    static boolean save(Context context, String id, int hour, int minute, String label,
                        int daysMask, boolean enabled, boolean skipHolidays, boolean vibrate,
                        String ringtoneUri, String ringtoneTitle, boolean strict, String puzzle) {
        String cleanLabel = label == null || label.trim().isEmpty() ? "Study alarm" : label.trim();
        if (cleanLabel.length() > 60) cleanLabel = cleanLabel.substring(0, 60);
        int clampedHour = Math.max(0, Math.min(23, hour));
        int clampedMinute = Math.max(0, Math.min(59, minute));
        String alarmId = id == null || id.trim().isEmpty() ? UUID.randomUUID().toString() : id.trim();
        String cleanUri = ringtoneUri == null ? "" : ringtoneUri.trim();
        String cleanTitle = ringtoneTitle == null ? "" : ringtoneTitle.trim();
        String cleanPuzzle = puzzle == null ? "" : puzzle.trim();

        List<JSONObject> items = list(context);
        JSONArray updated = new JSONArray();
        boolean replaced = false;
        for (JSONObject item : items) {
            if (alarmId.equals(item.optString("id"))) {
                updated.put(buildAlarm(alarmId, clampedHour, clampedMinute, cleanLabel, daysMask,
                        enabled, skipHolidays, vibrate, cleanUri, cleanTitle, strict, cleanPuzzle));
                replaced = true;
            } else {
                updated.put(item);
            }
        }
        if (!replaced) {
            if (items.size() >= MAX_ALARMS) return false;
            updated.put(buildAlarm(alarmId, clampedHour, clampedMinute, cleanLabel, daysMask,
                    enabled, skipHolidays, vibrate, cleanUri, cleanTitle, strict, cleanPuzzle));
        }
        persistAndRefresh(context, updated);
        return true;
    }

    static void setEnabled(Context context, String id, boolean enabled) {
        if (id == null || id.trim().isEmpty()) return;
        JSONArray updated = new JSONArray();
        for (JSONObject item : list(context)) {
            if (id.equals(item.optString("id"))) {
                try { item.put("enabled", enabled); } catch (JSONException ignored) { }
            }
            updated.put(item);
        }
        persistAndRefresh(context, updated);
    }

    static void delete(Context context, String id) {
        if (id == null || id.trim().isEmpty()) return;
        SupabaseClient.recordDeletedId(context, id);
        JSONArray updated = new JSONArray();
        for (JSONObject item : list(context)) {
            if (!id.equals(item.optString("id"))) updated.put(item);
        }
        persistAndRefresh(context, updated);
    }

    static void markFired(Context context, String id) {
        if (id == null || id.trim().isEmpty()) return;
        boolean changed = false;
        JSONArray updated = new JSONArray();
        for (JSONObject item : list(context)) {
            if (id.equals(item.optString("id")) && item.optInt("daysMask", 0) == 0 && item.optBoolean("enabled", true)) {
                try {
                    item.put("enabled", false);
                    changed = true;
                } catch (JSONException ignored) { }
            }
            updated.put(item);
        }
        if (changed) persistAndRefresh(context, updated);
        else {
            syncAll(context);
            StudyAlarmsWidget.updateAll(context);
        }
    }

    static boolean toggleNext(Context context) {
        List<JSONObject> alarms = list(context);
        if (alarms.isEmpty()) return false;
        NextAlarm next = nextScheduled(context, ZonedDateTime.now());
        if (next != null) {
            setEnabled(context, next.alarm.optString("id"), false);
            return false;
        }
        setEnabled(context, alarms.get(0).optString("id"), true);
        return true;
    }

    static NextAlarm nextScheduled(Context context, ZonedDateTime now) {
        NextAlarm earliest = null;
        for (JSONObject item : list(context)) {
            if (!item.optBoolean("enabled", false)) continue;
            ZonedDateTime trigger = nextTriggerTime(context, item, now);
            if (trigger == null) continue;
            long triggerMillis = trigger.toInstant().toEpochMilli();
            if (earliest == null || triggerMillis < earliest.triggerAtMillis) {
                earliest = new NextAlarm(item, triggerMillis, trigger);
            }
        }
        return earliest;
    }

    static ZonedDateTime nextTriggerTime(Context context, JSONObject alarm, ZonedDateTime now) {
        int hour = Math.max(0, Math.min(23, alarm.optInt("hour", 7)));
        int minute = Math.max(0, Math.min(59, alarm.optInt("minute", 0)));
        int daysMask = alarm.optInt("daysMask", 0);
        boolean skipHolidays = alarm.optBoolean("skipHolidays", false);

        for (int offset = 0; offset < 90; offset++) {
            LocalDate date = now.toLocalDate().plusDays(offset);
            if (daysMask != 0) {
                int bit = 1 << (date.getDayOfWeek().getValue() - 1);
                if ((daysMask & bit) == 0) continue;
            }
            if (skipHolidays && WorkspaceData.holiday(context, date)) continue;
            ZonedDateTime candidate = date.atTime(hour, minute).atZone(now.getZone());
            if (candidate.isAfter(now)) return candidate;
        }
        return null;
    }

    static void syncAll(Context context) {
        NextAlarm next = nextScheduled(context, ZonedDateTime.now());
        if (next == null) {
            StudyAlarmReceiver.cancelScheduled(context);
            return;
        }
        PendingIntent showIntent = PendingIntent.getActivity(
                context,
                8400,
                new Intent(context, MainActivity.class)
                        .putExtra("open_alarms", true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent fireIntent = StudyAlarmReceiver.fireIntent(
                context,
                next.alarm.optString("id"),
                next.alarm.optString("label", "Study alarm"),
                formatTime(next.alarm.optInt("hour", 7), next.alarm.optInt("minute", 0)),
                next.alarm.optBoolean("vibrate", true),
                next.alarm.optString("ringtoneUri", ""),
                next.alarm.optBoolean("strict", false),
                next.alarm.optString("puzzle", ""));
        AlarmReliability.scheduleAlarmClockOrIdle(context, next.triggerAtMillis, showIntent, fireIntent);
    }

    static ZonedDateTime targetTimeAfterHours(ZonedDateTime now, double hours) {
        if (now == null || Double.isNaN(hours) || Double.isInfinite(hours) || hours <= 0 || hours >= 24.0) return null;
        long addMinutes = Math.max(1L, Math.round(hours * 60.0));
        return now.plusMinutes(addMinutes);
    }

    static boolean saveAfterHours(Context context, double hours, String label) {
        return saveAfterHours(context, hours, label, false, "");
    }

    static boolean saveAfterHours(Context context, double hours, String label, boolean strict, String puzzle) {
        ZonedDateTime target = targetTimeAfterHours(ZonedDateTime.now(), hours);
        if (target == null) return false;
        String cleanHours = hours == Math.rint(hours)
                ? String.format(Locale.US, "%dh", Math.round(hours))
                : String.format(Locale.US, "%.1fh", hours);
        String cleanLabel = label == null || label.trim().isEmpty()
                ? "Quick alarm (+" + cleanHours + ")"
                : label.trim();
        return save(context, "", target.getHour(), target.getMinute(), cleanLabel, 0, true, false, true,
                "", "", strict, puzzle);
    }

    static String formatTime(int hour, int minute) {
        return String.format(Locale.getDefault(), "%02d:%02d", Math.max(0, Math.min(23, hour)), Math.max(0, Math.min(59, minute)));
    }

    static String daysLabel(int daysMask) {
        if (daysMask == 0) return "Once";
        if ((daysMask & 0b1111111) == 0b1111111) return "Daily";
        if ((daysMask & 0b1111111) == 0b0011111) return "Mon–Fri";
        if ((daysMask & 0b1111111) == 0b1100000) return "Sat–Sun";
        List<String> names = new ArrayList<>();
        for (int i = 0; i < 7; i++) {
            if ((daysMask & (1 << i)) != 0) {
                names.add(DayOfWeek.of(i + 1).getDisplayName(TextStyle.SHORT, Locale.getDefault()));
            }
        }
        return names.isEmpty() ? "Once" : String.join(", ", names);
    }

    static String nextSummary(Context context, NextAlarm next) {
        if (next == null) return "No alarms active";
        ZonedDateTime now = ZonedDateTime.now();
        LocalDate target = next.triggerTime.toLocalDate();
        String dayPrefix = target.equals(now.toLocalDate()) ? "Today"
                : target.equals(now.toLocalDate().plusDays(1)) ? "Tomorrow"
                : next.triggerTime.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault()));
        String repeat = daysLabel(next.alarm.optInt("daysMask", 0));
        return dayPrefix + " · " + repeat + (next.alarm.optBoolean("skipHolidays") ? " · Skip holidays" : "");
    }

    private static void persistAndRefresh(Context context, JSONArray updated) {
        Prefs.get(context).edit().putString(KEY, updated.toString()).apply();
        syncAll(context);
        StudyAlarmsWidget.updateAll(context);
        ScheduleWallpaper.refreshIfEnabledAsync(context);
        SupabaseClient.syncAllSilentIfSignedIn(context);
    }

    private static JSONObject buildAlarm(String id, int hour, int minute, String label,
                                        int daysMask, boolean enabled, boolean skipHolidays, boolean vibrate,
                                        String ringtoneUri, String ringtoneTitle, boolean strict, String puzzle) {
        JSONObject item = new JSONObject();
        try {
            item.put("id", id)
                    .put("hour", hour)
                    .put("minute", minute)
                    .put("label", label)
                    .put("daysMask", daysMask)
                    .put("enabled", enabled)
                    .put("skipHolidays", skipHolidays)
                    .put("vibrate", vibrate)
                    .put("ringtoneUri", ringtoneUri == null ? "" : ringtoneUri)
                    .put("ringtoneTitle", ringtoneTitle == null ? "" : ringtoneTitle)
                    .put("strict", strict)
                    .put("puzzle", puzzle == null ? "" : puzzle);
        } catch (JSONException ignored) { }
        return item;
    }
}
