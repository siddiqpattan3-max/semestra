package com.scrollguard.focus;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.View;
import android.widget.RemoteViews;

import org.json.JSONObject;

import java.time.ZonedDateTime;
import java.util.List;

/** Launcher widget for wake-up/study alarms, reliability status, and one-tap study shortcuts. */
public final class StudyAlarmsWidget extends AppWidgetProvider {
    private static final String ACTION_TOGGLE_NEXT = "com.scrollguard.focus.ALARM_WIDGET_TOGGLE_NEXT";
    private static final String ACTION_REFRESH = "com.scrollguard.focus.ALARM_WIDGET_REFRESH";
    private static final int[] ROW_IDS = {
            R.id.alarm_widget_row_1, R.id.alarm_widget_row_2, R.id.alarm_widget_row_3
    };

    static void updateAll(Context context) {
        Context app = context.getApplicationContext();
        AppWidgetManager manager = AppWidgetManager.getInstance(app);
        int[] ids = manager.getAppWidgetIds(new ComponentName(app, StudyAlarmsWidget.class));
        for (int id : ids) updateOne(app, manager, id);
    }

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        for (int id : ids) updateOne(context, manager, id);
    }

    @Override public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager,
                                                     int id, Bundle newOptions) {
        updateOne(context, manager, id);
    }

    @Override public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (intent == null) return;
        String action = intent.getAction();
        if (ACTION_TOGGLE_NEXT.equals(action)) {
            StudyAlarms.toggleNext(context);
            return;
        }
        if (ACTION_REFRESH.equals(action)
                || Intent.ACTION_DATE_CHANGED.equals(action)
                || Intent.ACTION_TIME_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)
                || Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            StudyAlarms.syncAll(context);
            updateAll(context);
        }
    }

    private static void updateOne(Context context, AppWidgetManager manager, int id) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_study_alarms);
        List<JSONObject> all = StudyAlarms.list(context);
        StudyAlarms.NextAlarm next = StudyAlarms.nextScheduled(context, ZonedDateTime.now());

        if (next != null) {
            String time = StudyAlarms.formatTime(next.alarm.optInt("hour", 7), next.alarm.optInt("minute", 0));
            views.setTextViewText(R.id.alarm_widget_next_time, time + "  ·  " + next.alarm.optString("label", "Study alarm"));
            views.setTextViewText(R.id.alarm_widget_next_meta, StudyAlarms.nextSummary(context, next));
            views.setTextViewText(R.id.alarm_widget_btn_toggle, "Pause Next");
        } else if (!all.isEmpty()) {
            views.setTextViewText(R.id.alarm_widget_next_time, "All alarms paused");
            views.setTextViewText(R.id.alarm_widget_next_meta, all.size() + (all.size() == 1 ? " saved alarm · tap Enable" : " saved alarms · tap Enable"));
            views.setTextViewText(R.id.alarm_widget_btn_toggle, "Enable");
        } else {
            views.setTextViewText(R.id.alarm_widget_next_time, "No alarms set");
            views.setTextViewText(R.id.alarm_widget_next_meta, "Tap Alarms to create a wake-up or revision alarm");
            views.setTextViewText(R.id.alarm_widget_btn_toggle, "+ Add");
        }

        boolean exact = AlarmReliability.canScheduleExactAlarms(context);
        boolean batteryFree = AlarmReliability.isIgnoringBatteryOptimizations(context);
        boolean admin = AlarmReliability.isDeviceAdminActive(context);
        String badge = (exact && batteryFree ? "READY" : "CHECK") + (admin ? " · ADMIN" : "");
        views.setTextViewText(R.id.alarm_widget_status_badge, badge);
        views.setTextColor(R.id.alarm_widget_status_badge,
                exact && batteryFree ? Color.rgb(188, 235, 120) : Color.rgb(255, 204, 128));

        for (int i = 0; i < ROW_IDS.length; i++) {
            if (i < all.size()) {
                JSONObject item = all.get(i);
                boolean enabled = item.optBoolean("enabled", false);
                String rowText = (enabled ? "ON  " : "OFF ")
                        + StudyAlarms.formatTime(item.optInt("hour", 7), item.optInt("minute", 0))
                        + " · " + item.optString("label", "Study alarm")
                        + " (" + StudyAlarms.daysLabel(item.optInt("daysMask", 0)) + ")";
                views.setTextViewText(ROW_IDS[i], rowText);
                views.setTextColor(ROW_IDS[i], enabled ? Color.WHITE : Color.rgb(154, 165, 180));
                views.setViewVisibility(ROW_IDS[i], View.VISIBLE);
            } else {
                views.setViewVisibility(ROW_IDS[i], View.GONE);
            }
        }
        views.setViewVisibility(R.id.alarm_widget_empty, all.isEmpty() ? View.VISIBLE : View.GONE);

        PendingIntent openAlarms = activityPending(context, 31, "open_alarms");
        PendingIntent openFocus = activityPending(context, 32, "open_focus");
        PendingIntent openAttendance = activityPending(context, 33, "open_attendance");
        PendingIntent openReliability = activityPending(context, 34, "open_reliability");

        views.setOnClickPendingIntent(R.id.alarm_widget_root, openAlarms);
        views.setOnClickPendingIntent(R.id.alarm_widget_btn_alarms, openAlarms);
        views.setOnClickPendingIntent(R.id.alarm_widget_btn_focus, openFocus);
        views.setOnClickPendingIntent(R.id.alarm_widget_btn_attendance, openAttendance);
        views.setOnClickPendingIntent(R.id.alarm_widget_status_badge, openReliability);

        if (all.isEmpty()) {
            views.setOnClickPendingIntent(R.id.alarm_widget_btn_toggle, openAlarms);
        } else {
            PendingIntent togglePending = PendingIntent.getBroadcast(
                    context, 35,
                    new Intent(context, StudyAlarmsWidget.class).setAction(ACTION_TOGGLE_NEXT),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            views.setOnClickPendingIntent(R.id.alarm_widget_btn_toggle, togglePending);
        }

        manager.updateAppWidget(id, views);
    }

    private static PendingIntent activityPending(Context context, int requestCode, String extraFlag) {
        Intent intent = new Intent(context, MainActivity.class)
                .putExtra(extraFlag, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(context, requestCode, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
}
