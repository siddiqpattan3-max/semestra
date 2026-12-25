package com.scrollguard.focus;

import android.app.AlarmManager;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

/** Optional, user-authorized Do Not Disturb for the lifetime of one focus session. */
final class FocusDnd {
    private static final int REQUEST = 8061;
    private FocusDnd() { }

    static boolean hasAccess(Context c) {
        NotificationManager manager = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        return manager != null && manager.isNotificationPolicyAccessGranted();
    }

    static void start(Context c, String mode, int focusMinutes, int breakMinutes, int cycles) {
        if (!Prefs.get(c).getBoolean("focus_dnd", false) || !hasAccess(c)) return;
        NotificationManager manager = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;
        if (!Prefs.get(c).getBoolean("focus_dnd_active", false)) {
            Prefs.get(c).edit().putInt("focus_dnd_previous", manager.getCurrentInterruptionFilter())
                    .putBoolean("focus_dnd_active", true).apply();
        }
        manager.setInterruptionFilter(NotificationManager.INTERRUPTION_FILTER_PRIORITY);
        int rounds = "pomodoro".equals(mode) ? Math.max(1, cycles) : 1;
        long totalMinutes = (long) focusMinutes * rounds
                + ("pomodoro".equals(mode) ? (long) breakMinutes * Math.max(0, rounds - 1) : 0);
        schedule(c, System.currentTimeMillis() + Math.max(1, totalMinutes) * 60_000L);
    }

    static void restore(Context c) {
        cancel(c);
        if (!Prefs.get(c).getBoolean("focus_dnd_active", false)) return;
        NotificationManager manager = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null && manager.isNotificationPolicyAccessGranted()) {
            int previous = Prefs.get(c).getInt("focus_dnd_previous", NotificationManager.INTERRUPTION_FILTER_ALL);
            manager.setInterruptionFilter(previous);
        }
        Prefs.get(c).edit().remove("focus_dnd_active").remove("focus_dnd_previous")
                .remove("focus_dnd_restore_at").apply();
    }

    /** Re-establishes the safety alarm after restart, or restores DND after a stale session. */
    static void recover(Context c) {
        if (!Prefs.get(c).getBoolean("focus_dnd_active", false)) return;
        long restoreAt = Prefs.get(c).getLong("focus_dnd_restore_at", 0L);
        if (restoreAt <= System.currentTimeMillis() || "idle".equals(FocusEngine.mode(c))) restore(c);
        else schedule(c, restoreAt);
    }

    private static PendingIntent alarm(Context c) {
        Intent intent = new Intent(c, FocusDndReceiver.class).setAction("com.scrollguard.focus.RESTORE_DND");
        return PendingIntent.getBroadcast(c, REQUEST, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void schedule(Context c, long at) {
        Prefs.get(c).edit().putLong("focus_dnd_restore_at", at).apply();
        AlarmReliability.scheduleExactOrIdle(c, at, alarm(c));
    }

    private static void cancel(Context c) {
        AlarmManager alarms = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (alarms != null) alarms.cancel(alarm(c));
    }
}
