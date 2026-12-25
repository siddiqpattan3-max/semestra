package com.scrollguard.focus;

import android.Manifest;
import android.app.Activity;
import android.app.AlarmManager;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.os.Build;
import android.provider.Settings;
import org.json.JSONArray;
import org.json.JSONObject;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

/** One inexact daily alarm; no polling or long-running background service. */
public final class EngineeringReminderAlarm extends BroadcastReceiver {
    private static final String ACTION = "com.scrollguard.focus.ENGINEERING_DAILY";
    private static final String CHANNEL = "engineering_reminders";
    static final int PERMISSION_REQUEST = 617;

    private static PendingIntent alarmIntent(Context c) {
        Intent intent = new Intent(c, EngineeringReminderAlarm.class).setAction(ACTION);
        return PendingIntent.getBroadcast(c, 10, intent, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
    static boolean permissionNeeded(Context c) {
        if (Build.VERSION.SDK_INT >= 33 && c.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return true;
        NotificationManager notifications = (NotificationManager) c.getSystemService(Context.NOTIFICATION_SERVICE);
        return notifications != null && !notifications.areNotificationsEnabled();
    }
    static void requestPermission(Activity activity) {
        if (Build.VERSION.SDK_INT >= 33 && activity.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            activity.requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, PERMISSION_REQUEST);
        } else {
            Intent settings = new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, activity.getPackageName());
            activity.startActivity(settings);
        }
    }
    static void schedule(Context c) {
        if (!Prefs.get(c).getBoolean("engineering_alerts_enabled", false) || permissionNeeded(c)) { cancel(c); return; }
        Calendar next = Calendar.getInstance();
        int minute = Math.max(0, Math.min(1439, Prefs.get(c).getInt("engineering_alert_minute", 1080)));
        next.set(Calendar.HOUR_OF_DAY, minute / 60); next.set(Calendar.MINUTE, minute % 60);
        next.set(Calendar.SECOND, 0); next.set(Calendar.MILLISECOND, 0);
        if (next.getTimeInMillis() <= System.currentTimeMillis()) next.add(Calendar.DAY_OF_YEAR, 1);
        AlarmReliability.scheduleExactOrIdle(c, next.getTimeInMillis(), alarmIntent(c));
    }
    static void cancel(Context c) {
        AlarmManager alarms = (AlarmManager) c.getSystemService(Context.ALARM_SERVICE);
        if (alarms != null) alarms.cancel(alarmIntent(c));
    }
    @Override public void onReceive(Context context, Intent intent) {
        if (intent == null) return;
        String action = intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(action) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)
                || Intent.ACTION_TIME_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)
                || "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED".equals(action)) {
            FocusDnd.recover(context);
            FocusReminderAlarm.sync(context);
            schedule(context);
            StudyAlarms.syncAll(context);
            StudyAlarmsWidget.updateAll(context);
            AttendanceSyncScheduler.schedule(context);
            return;
        }
        if (!ACTION.equals(action)) return;
        schedule(context);
        if (permissionNeeded(context)
                || !Prefs.get(context).getBoolean("engineering_alerts_enabled", false)) return;
        LocalDate today = LocalDate.now(), tomorrow = today.plusDays(1);
        List<String> alerts = new ArrayList<>();
        JSONArray nextClasses = EngineeringPlanner.today(context, tomorrow);
        for (int i = 0; i < nextClasses.length(); i++) {
            JSONObject slot = nextClasses.optJSONObject(i);
            if (slot != null && slot.optBoolean("lab")) alerts.add(slot.optString("title") + " tomorrow: finish the lab record and check signatures.");
        }
        JSONArray reminders = EngineeringPlanner.reminders(context);
        for (int i = 0; i < reminders.length(); i++) {
            JSONObject item = reminders.optJSONObject(i);
            if (item == null || item.optBoolean("done")) continue;
            LocalDate due;
            try { due = LocalDate.parse(item.optString("due")); } catch (RuntimeException error) { continue; }
            if (due.isAfter(tomorrow)) continue;
            String label = due.isBefore(today) ? "Overdue" : due.equals(today) ? "Due today" : "Due tomorrow";
            alerts.add(label + ": " + item.optString("subjectName") + " - " + item.optString("title"));
        }
        if (alerts.isEmpty()) return;
        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;
        manager.createNotificationChannel(new NotificationChannel(CHANNEL, "Engineering study", NotificationManager.IMPORTANCE_DEFAULT));
        Intent open = new Intent(context, MainActivity.class).putExtra("engineering_today", true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent pending = PendingIntent.getActivity(context, 11, open, PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification.InboxStyle inbox = new Notification.InboxStyle();
        for (int i = 0; i < Math.min(alerts.size(), 5); i++) inbox.addLine(alerts.get(i));
        if (alerts.size() > 5) inbox.setSummaryText("And " + (alerts.size() - 5) + " more in Engineering");
        Notification notice = new Notification.Builder(context, CHANNEL)
                .setSmallIcon(R.drawable.ic_scrollguard).setContentTitle("Prepare for your studies")
                .setContentText(alerts.get(0)).setStyle(inbox).setContentIntent(pending)
                .setAutoCancel(true).build();
        manager.notify(10, notice);
    }
}
