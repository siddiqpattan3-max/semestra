package com.scrollguard.focus;

import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/** Fires local phase-transition alerts for timed Focus and Pomodoro sessions without polling. */
public final class FocusReminderAlarm extends BroadcastReceiver {
    private static final String ACTION = "com.scrollguard.focus.FOCUS_PHASE_END";
    private static final String CHANNEL = "focus_phase_alerts";
    private static final int REQUEST = 8072;
    private static final int NOTIFICATION_ID = 8072;

    static void sync(Context context) {
        Context app = context.getApplicationContext();
        String mode = FocusEngine.mode(app);
        if ("idle".equals(mode) || "stopwatch".equals(mode) || FocusEngine.isPaused(app)) {
            cancel(app);
            return;
        }
        long end = Prefs.get(app).getLong("focus_engine_phase_end", 0L);
        if (end <= System.currentTimeMillis()) {
            cancel(app);
            return;
        }
        schedule(app, end);
    }

    static void schedule(Context context, long atMillis) {
        if (!Prefs.get(context).getBoolean("focus_phase_alerts", true)) {
            cancel(context);
            return;
        }
        AlarmReliability.scheduleExactOrIdle(context, atMillis, alarmIntent(context));
    }

    static void cancel(Context context) {
        AlarmManager alarms = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarms != null) alarms.cancel(alarmIntent(context));
    }

    private static PendingIntent alarmIntent(Context context) {
        Intent intent = new Intent(context, FocusReminderAlarm.class).setAction(ACTION);
        return PendingIntent.getBroadcast(context, REQUEST, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || !ACTION.equals(intent.getAction())) return;
        String prevPhase = Prefs.get(context).getString("focus_engine_phase", "idle");
        String prevSubject = Prefs.get(context).getString("focus_session_subject", "General study");
        int focusMins = Math.max(1, Prefs.get(context).getInt("focus_engine_focus_minutes", 25));
        int breakMins = Math.max(1, Prefs.get(context).getInt("focus_engine_break_minutes", 5));

        // Advancing resolves phase transition, credits completed focus minutes, and restores DND if finished.
        String nextPhase = FocusEngine.phase(context);
        sync(context);

        if (!Prefs.get(context).getBoolean("focus_phase_alerts", true)
                || EngineeringReminderAlarm.permissionNeeded(context)
                || "idle".equals(prevPhase)
                || prevPhase.equals(nextPhase)) {
            return;
        }

        String title;
        String body;
        if ("idle".equals(nextPhase)) {
            title = "Focus session complete";
            body = "Well done! Logged " + focusMins + " min on " + prevSubject + ".";
        } else if ("break".equals(nextPhase)) {
            title = "Focus round complete";
            body = "Take a " + breakMins + "-minute break (Round " + FocusEngine.cycle(context)
                    + " of " + FocusEngine.targetCycles(context) + ").";
        } else {
            title = "Break over — back to focus";
            body = "Round " + FocusEngine.cycle(context) + " of " + FocusEngine.targetCycles(context)
                    + " on " + prevSubject + " is underway.";
        }

        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;
        NotificationChannel channel = new NotificationChannel(CHANNEL, "Focus timer alerts",
                NotificationManager.IMPORTANCE_HIGH);
        channel.setDescription("Alerts when a focus round, Pomodoro break, or session finishes.");
        manager.createNotificationChannel(channel);
        Intent open = new Intent(context, MainActivity.class)
                .putExtra("open_focus", true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pending = PendingIntent.getActivity(context, REQUEST, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notice = new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_scrollguard)
                .setContentTitle(title)
                .setContentText(body)
                .setStyle(new Notification.BigTextStyle().bigText(body))
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build();
        manager.notify(NOTIFICATION_ID, notice);
    }
}
