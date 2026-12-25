package com.scrollguard.focus;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Schedules a daily background attendance sync 15 minutes after the day's last class. */
final class AttendanceSyncScheduler {
    private static final String ACTION = "com.scrollguard.focus.ATTENDANCE_DAILY_SYNC";
    private static final int REQUEST_CODE = 8451;
    private static final int FALLBACK_MINUTE = 17 * 60 + 15; // 5:15 PM on days without classes

    private AttendanceSyncScheduler() { }

    static PendingIntent syncIntent(Context context) {
        Intent intent = new Intent(context, AttendanceSyncReceiver.class).setAction(ACTION);
        return PendingIntent.getBroadcast(context, REQUEST_CODE, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static ZonedDateTime nextSyncTime(Context context, ZonedDateTime now) {
        for (int offset = 0; offset < 8; offset++) {
            LocalDate date = now.toLocalDate().plusDays(offset);
            int minuteOfDay = syncMinuteForDate(context, date);
            ZonedDateTime candidate = date.atTime(minuteOfDay / 60, minuteOfDay % 60).atZone(now.getZone());
            if (candidate.isAfter(now)) return candidate;
        }
        return null;
    }

    static int syncMinuteForDate(Context context, LocalDate date) {
        JSONArray classes = EngineeringPlanner.today(context, date);
        int maxEnd = -1;
        for (int i = 0; i < classes.length(); i++) {
            JSONObject slot = classes.optJSONObject(i);
            if (slot != null) maxEnd = Math.max(maxEnd, slot.optInt("end", -1));
        }
        if (maxEnd > 0) return Math.min(23 * 60 + 45, maxEnd + 15);
        return FALLBACK_MINUTE;
    }

    static void schedule(Context context) {
        Context app = context.getApplicationContext();
        if (!AttendancePortal.isAutoSyncEnabled(app)) {
            cancel(app);
            return;
        }
        ZonedDateTime next = nextSyncTime(app, ZonedDateTime.now());
        if (next == null) return;
        AlarmReliability.scheduleExactOrIdle(app, next.toInstant().toEpochMilli(), syncIntent(app));
    }

    static void cancel(Context context) {
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarms != null) alarms.cancel(syncIntent(context));
    }

    static String nextSummary(Context context) {
        if (!AttendancePortal.isAutoSyncEnabled(context)) return "Paused · tap toggle to enable";
        ZonedDateTime now = ZonedDateTime.now();
        ZonedDateTime next = nextSyncTime(context, now);
        if (next == null) return "Not scheduled";
        String day = next.toLocalDate().equals(now.toLocalDate()) ? "Today"
                : next.toLocalDate().equals(now.toLocalDate().plusDays(1)) ? "Tomorrow"
                : next.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault()));
        String time = StudyAlarms.formatTime(next.getHour(), next.getMinute());
        boolean hasClasses = EngineeringPlanner.today(context, next.toLocalDate()).length() > 0;
        return day + " at " + time + (hasClasses ? " (15m after last class)" : " (daily fallback)");
    }
}
