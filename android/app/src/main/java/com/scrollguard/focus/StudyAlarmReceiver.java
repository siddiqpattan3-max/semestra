package com.scrollguard.focus;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.PowerManager;

import java.time.LocalTime;

/** Receives scheduled study alarms, snooze/dismiss actions, wake-up checks, and routes playback to AlarmPlaybackService. */
public final class StudyAlarmReceiver extends BroadcastReceiver {
    static final String ACTION_FIRE = "com.scrollguard.focus.STUDY_ALARM_FIRE";
    static final String ACTION_DISMISS = "com.scrollguard.focus.STUDY_ALARM_DISMISS";
    static final String ACTION_SNOOZE = "com.scrollguard.focus.STUDY_ALARM_SNOOZE";
    static final String ACTION_WAKE_CHECK_FIRE = "com.scrollguard.focus.STUDY_ALARM_WAKE_CHECK";
    static final String ACTION_WAKE_CHECK_CONFIRM = "com.scrollguard.focus.STUDY_ALARM_WAKE_CONFIRM";

    static final String EXTRA_ID = "alarm_id";
    static final String EXTRA_LABEL = "alarm_label";
    static final String EXTRA_TIME = "alarm_time";
    static final String EXTRA_VIBRATE = "alarm_vibrate";
    static final String EXTRA_SNOOZE = "alarm_snooze";
    static final String EXTRA_RINGTONE_URI = "alarm_ringtone_uri";
    static final String EXTRA_SNOOZE_COUNT = "alarm_snooze_count";
    static final String EXTRA_SNOOZE_MINUTES = "alarm_snooze_minutes";
    static final String EXTRA_STRICT = "alarm_strict";
    static final String EXTRA_PUZZLE = "alarm_puzzle";
    static final String EXTRA_SOLVED = "alarm_solved";
    static final String EXTRA_AUTO_SNOOZE = "alarm_auto_snooze";

    private static final String CHANNEL_WAKE_CHECK = "study_alarms_wake_check_v1";
    private static final int REQUEST_FIRE = 8401;
    private static final int REQUEST_SNOOZE = 8403;
    private static final int REQUEST_WAKE_CHECK = 8408;
    private static final int NOTIFICATION_ID = 8401;
    private static final int WAKE_CHECK_NOTIFICATION_ID = 8409;

    static PendingIntent fireIntent(Context context, String id, String label, String timeText, boolean vibrate) {
        return fireIntent(context, id, label, timeText, vibrate, "", false, "");
    }

    static PendingIntent fireIntent(Context context, String id, String label, String timeText,
                                    boolean vibrate, String ringtoneUri) {
        return fireIntent(context, id, label, timeText, vibrate, ringtoneUri, false, "");
    }

    static PendingIntent fireIntent(Context context, String id, String label, String timeText,
                                    boolean vibrate, String ringtoneUri, boolean strict, String puzzle) {
        Intent intent = new Intent(context, StudyAlarmReceiver.class)
                .setAction(ACTION_FIRE)
                .putExtra(EXTRA_ID, id)
                .putExtra(EXTRA_LABEL, label)
                .putExtra(EXTRA_TIME, timeText)
                .putExtra(EXTRA_VIBRATE, vibrate)
                .putExtra(EXTRA_RINGTONE_URI, ringtoneUri == null ? "" : ringtoneUri)
                .putExtra(EXTRA_STRICT, strict)
                .putExtra(EXTRA_PUZZLE, puzzle == null ? "" : puzzle);
        return PendingIntent.getBroadcast(context, REQUEST_FIRE, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void cancelScheduled(Context context) {
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarms != null) alarms.cancel(fireIntent(context, "", "", "", true, "", false, ""));
    }

    static void cancelNotification(Context context) {
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm != null) nm.cancel(NOTIFICATION_ID);
    }

    static void scheduleWakeCheck(Context context, String id, String label, String ringtoneUri, String puzzle) {
        long at = System.currentTimeMillis() + 3 * 60_000L;
        Intent check = new Intent(context, StudyAlarmReceiver.class)
                .setAction(ACTION_WAKE_CHECK_FIRE)
                .putExtra(EXTRA_ID, safe(id, ""))
                .putExtra(EXTRA_LABEL, safe(label, "Study alarm"))
                .putExtra(EXTRA_RINGTONE_URI, ringtoneUri == null ? "" : ringtoneUri)
                .putExtra(EXTRA_PUZZLE, puzzle == null ? "" : puzzle);
        PendingIntent pi = PendingIntent.getBroadcast(context, REQUEST_WAKE_CHECK, check,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        AlarmReliability.scheduleExactOrIdle(context, at, pi);
    }

    static void scheduleSnooze(Context context, String id, String label, boolean vibrate,
                               String ringtoneUri, int snoozeCount, int snoozeMinutes) {
        scheduleSnooze(context, id, label, vibrate, ringtoneUri, snoozeCount, snoozeMinutes, false, "");
    }

    static void scheduleSnooze(Context context, String id, String label, boolean vibrate,
                               String ringtoneUri, int snoozeCount, int snoozeMinutes,
                               boolean strict, String puzzle) {
        int clampedMins = Math.max(1, Math.min(30, snoozeMinutes));
        long snoozeAt = System.currentTimeMillis() + clampedMins * 60_000L;
        LocalTime target = LocalTime.now().plusMinutes(clampedMins);
        String baseLabel = safe(label, "Study alarm").replaceAll("\\s*\\(Snoozed.*\\)$", "");
        Intent fire = new Intent(context, StudyAlarmReceiver.class)
                .setAction(ACTION_FIRE)
                .putExtra(EXTRA_ID, safe(id, ""))
                .putExtra(EXTRA_LABEL, baseLabel)
                .putExtra(EXTRA_TIME, StudyAlarms.formatTime(target.getHour(), target.getMinute()))
                .putExtra(EXTRA_VIBRATE, vibrate)
                .putExtra(EXTRA_RINGTONE_URI, ringtoneUri == null ? "" : ringtoneUri)
                .putExtra(EXTRA_SNOOZE, true)
                .putExtra(EXTRA_SNOOZE_COUNT, Math.max(1, snoozeCount))
                .putExtra(EXTRA_STRICT, strict)
                .putExtra(EXTRA_PUZZLE, puzzle == null ? "" : puzzle);
        PendingIntent pendingSnooze = PendingIntent.getBroadcast(context, REQUEST_SNOOZE, fire,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent showIntent = PendingIntent.getActivity(
                context,
                8400,
                new Intent(context, MainActivity.class)
                        .putExtra("open_alarms", true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        AlarmReliability.scheduleAlarmClockOrIdle(context, snoozeAt, showIntent, pendingSnooze);
    }

    @Override public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (ACTION_WAKE_CHECK_CONFIRM.equals(action)) {
            NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) nm.cancel(WAKE_CHECK_NOTIFICATION_ID);
            return;
        }
        if (ACTION_WAKE_CHECK_FIRE.equals(action)) {
            postWakeCheckNotification(context,
                    safe(intent.getStringExtra(EXTRA_ID), ""),
                    safe(intent.getStringExtra(EXTRA_LABEL), "Study alarm"),
                    intent.getStringExtra(EXTRA_RINGTONE_URI),
                    intent.getStringExtra(EXTRA_PUZZLE));
            return;
        }
        if (ACTION_DISMISS.equals(action)) {
            if (AlarmPlaybackService.isStrictRinging()) {
                Intent open = new Intent(context, AlarmRingActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                context.startActivity(open);
                return;
            }
            cancelNotification(context);
            AlarmRingActivity.stopActive();
            try {
                context.startService(new Intent(context, AlarmPlaybackService.class)
                        .setAction(AlarmPlaybackService.ACTION_DISMISS));
            } catch (Throwable ignored) { }
            return;
        }
        if (ACTION_SNOOZE.equals(action)) {
            if (AlarmPlaybackService.isStrictRinging()) {
                Intent open = new Intent(context, AlarmRingActivity.class)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
                context.startActivity(open);
                return;
            }
            int mins = intent.getIntExtra(EXTRA_SNOOZE_MINUTES, AlarmSettings.snoozeMinutes(context));
            try {
                context.startService(new Intent(context, AlarmPlaybackService.class)
                        .setAction(AlarmPlaybackService.ACTION_SNOOZE)
                        .putExtra(EXTRA_SNOOZE_MINUTES, mins));
            } catch (Throwable ignored) {
                cancelNotification(context);
                AlarmRingActivity.stopActive();
                String fallbackLabel = safe(intent.getStringExtra(EXTRA_LABEL), "Study alarm");
                String fallbackId = safe(intent.getStringExtra(EXTRA_ID), "");
                AlarmHistory.log(context, fallbackId, fallbackLabel,
                        safe(intent.getStringExtra(EXTRA_TIME), ""),
                        AlarmHistory.STATUS_SNOOZED, "Snoozed " + mins + " min");
                scheduleSnooze(context,
                        fallbackId,
                        fallbackLabel,
                        intent.getBooleanExtra(EXTRA_VIBRATE, true),
                        intent.getStringExtra(EXTRA_RINGTONE_URI),
                        Math.max(1, intent.getIntExtra(EXTRA_SNOOZE_COUNT, 0) + 1),
                        mins,
                        false,
                        "");
            }
            return;
        }
        if (!ACTION_FIRE.equals(action)) return;

        PowerManager pm = (PowerManager) context.getSystemService(Context.POWER_SERVICE);
        PowerManager.WakeLock wakeLock = null;
        if (pm != null) {
            wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "semestra:study_alarm_wake");
            wakeLock.acquire(15_000L);
        }
        try {
            String id = safe(intent.getStringExtra(EXTRA_ID), "");
            String label = safe(intent.getStringExtra(EXTRA_LABEL), "Study alarm");
            String timeText = safe(intent.getStringExtra(EXTRA_TIME), "");
            boolean vibrate = intent.getBooleanExtra(EXTRA_VIBRATE, true);
            String ringtoneUri = intent.getStringExtra(EXTRA_RINGTONE_URI);
            boolean isSnooze = intent.getBooleanExtra(EXTRA_SNOOZE, false);
            int snoozeCount = Math.max(0, intent.getIntExtra(EXTRA_SNOOZE_COUNT, 0));
            boolean strict = intent.getBooleanExtra(EXTRA_STRICT, false);
            String puzzle = intent.getStringExtra(EXTRA_PUZZLE);

            if (!isSnooze && !id.isEmpty()) StudyAlarms.markFired(context, id);
            else {
                StudyAlarms.syncAll(context);
                StudyAlarmsWidget.updateAll(context);
            }

            Intent svc = new Intent(context, AlarmPlaybackService.class)
                    .setAction(AlarmPlaybackService.ACTION_START)
                    .putExtra(EXTRA_ID, id)
                    .putExtra(EXTRA_LABEL, label)
                    .putExtra(EXTRA_TIME, timeText)
                    .putExtra(EXTRA_VIBRATE, vibrate)
                    .putExtra(EXTRA_RINGTONE_URI, ringtoneUri == null ? "" : ringtoneUri)
                    .putExtra(EXTRA_SNOOZE_COUNT, snoozeCount)
                    .putExtra(EXTRA_STRICT, strict)
                    .putExtra(EXTRA_PUZZLE, puzzle == null ? "" : puzzle);
            context.startForegroundService(svc);
        } finally {
            if (wakeLock != null && wakeLock.isHeld()) wakeLock.release();
        }
    }

    private void postWakeCheckNotification(Context context, String id, String label,
                                           String ringtoneUri, String puzzle) {
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        NotificationChannel ch = new NotificationChannel(
                CHANNEL_WAKE_CHECK, "Alarm wake-up check", NotificationManager.IMPORTANCE_HIGH);
        ch.setDescription("Confirms you are awake after dismissing a strict alarm.");
        nm.createNotificationChannel(ch);

        PendingIntent confirm = PendingIntent.getBroadcast(context, 8410,
                new Intent(context, StudyAlarmReceiver.class).setAction(ACTION_WAKE_CHECK_CONFIRM),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        PendingIntent reRing = PendingIntent.getBroadcast(context, 8411,
                new Intent(context, StudyAlarmReceiver.class)
                        .setAction(ACTION_FIRE)
                        .putExtra(EXTRA_ID, id)
                        .putExtra(EXTRA_LABEL, label + " (Wake check)")
                        .putExtra(EXTRA_TIME, StudyAlarms.formatTime(LocalTime.now().getHour(), LocalTime.now().getMinute()))
                        .putExtra(EXTRA_VIBRATE, true)
                        .putExtra(EXTRA_RINGTONE_URI, ringtoneUri == null ? "" : ringtoneUri)
                        .putExtra(EXTRA_STRICT, true)
                        .putExtra(EXTRA_PUZZLE, puzzle == null ? "" : puzzle),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);

        Notification notice = new Notification.Builder(context, CHANNEL_WAKE_CHECK)
                .setSmallIcon(R.drawable.ic_scrollguard)
                .setContentTitle("Are you still awake?")
                .setContentText("Tap \"I'm awake\" to confirm after: " + label)
                .setCategory(Notification.CATEGORY_ALARM)
                .setAutoCancel(true)
                .setContentIntent(confirm)
                .addAction(new Notification.Action.Builder(null, "I'm awake ✓", confirm).build())
                .addAction(new Notification.Action.Builder(null, "Re-ring", reRing).build())
                .build();
        nm.notify(WAKE_CHECK_NOTIFICATION_ID, notice);
    }

    private static String safe(String value, String fallback) {
        return value == null || value.trim().isEmpty() ? fallback : value.trim();
    }
}
