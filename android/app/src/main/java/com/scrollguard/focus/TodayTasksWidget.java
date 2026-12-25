package com.scrollguard.focus;

import android.app.AlarmManager;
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

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Launcher-only widget for unfinished study work due today or earlier. */
public final class TodayTasksWidget extends AppWidgetProvider {
    private static final String ACTION_REFRESH = "com.scrollguard.focus.TASK_WIDGET_NEXT_DAY";
    private static final String ACTION_MARK_DONE = "com.scrollguard.focus.TASK_WIDGET_MARK_DONE";
    private static final int[] ROW_IDS = {
            R.id.task_widget_row_1, R.id.task_widget_row_2, R.id.task_widget_row_3,
            R.id.task_widget_row_4, R.id.task_widget_row_5, R.id.task_widget_row_6
    };

    static void updateAll(Context context) {
        Context app = context.getApplicationContext();
        AppWidgetManager manager = AppWidgetManager.getInstance(app);
        int[] ids = manager.getAppWidgetIds(new ComponentName(app, TodayTasksWidget.class));
        for (int id : ids) updateOne(app, manager, id);
        scheduleNextUpdate(app);
        ScheduleWallpaper.refreshIfStaleAsync(app, 60 * 60_000L);
    }

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        for (int id : ids) updateOne(context, manager, id);
        scheduleNextUpdate(context);
    }

    @Override public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager,
                                                     int id, Bundle newOptions) {
        updateOne(context, manager, id);
    }

    @Override public void onEnabled(Context context) { scheduleNextUpdate(context); }

    @Override public void onDisabled(Context context) {
        AlarmManager alarm = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarm != null) alarm.cancel(refreshIntent(context));
    }

    @Override public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        String action = intent.getAction();
        if (ACTION_MARK_DONE.equals(action)) {
            String tid = intent.getStringExtra("task_id");
            if (tid != null && !tid.isEmpty()) {
                for (JSONObject t : WorkspaceData.sortedTasks(context, false)) {
                    if (tid.equals(t.optString("id"))) {
                        WorkspaceData.complete(context, t);
                        break;
                    }
                }
            }
            updateAll(context);
            return;
        }
        if (ACTION_REFRESH.equals(action) || Intent.ACTION_DATE_CHANGED.equals(action)
                || Intent.ACTION_TIME_CHANGED.equals(action) || Intent.ACTION_TIMEZONE_CHANGED.equals(action)
                || Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) updateAll(context);
    }

    private static void updateOne(Context context, AppWidgetManager manager, int id) {
        LocalDate today = LocalDate.now();
        List<JSONObject> tasks = visibleTasks(context, today);
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_today_tasks);
        views.setTextViewText(R.id.task_widget_date,
                "Today · " + today.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault())));

        int dueToday = 0, overdue = 0, personalCount = 0;
        LocalTime nowTime = LocalTime.now();
        for (JSONObject task : tasks) {
            if ("Personal".equalsIgnoreCase(task.optString("kind"))) personalCount++;
            String ds = task.optString("due", "").trim();
            if (ds.isEmpty()) continue;
            try {
                LocalDate due = LocalDate.parse(ds);
                String dtStr = task.optString("dueTime", "").trim();
                boolean timeUp = due.equals(today) && dtStr.length() >= 5 && dtStr.charAt(2) == ':'
                        && !nowTime.isBefore(LocalTime.parse(dtStr.substring(0, 5)));
                if (due.isBefore(today) || timeUp) overdue++; else dueToday++;
            } catch (RuntimeException ignored) { }
        }
        String summary = dueToday + " due today";
        if (overdue > 0) summary += " · " + overdue + " overdue";
        if (personalCount > 0) summary += " · " + personalCount + " personal";
        views.setTextViewText(R.id.task_widget_summary, summary);

        Bundle options = manager.getAppWidgetOptions(id);
        int height = options == null ? 0 : options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0);
        int availableHeight = height <= 0 ? 180 : height;
        int visibleRows = Math.max(1, Math.min(6, (availableHeight - 108) / 28));
        for (int i = 0; i < ROW_IDS.length; i++) {
            if (i < visibleRows && i < tasks.size()) {
                JSONObject task = tasks.get(i);
                LocalDate due = null;
                try {
                    String ds = task.optString("due", "").trim();
                    if (!ds.isEmpty()) due = LocalDate.parse(ds);
                } catch (RuntimeException ignored) { }
                String dueTime = task.optString("dueTime", "").trim();
                boolean timeUp = false;
                if (due != null && due.equals(today) && dueTime.length() >= 5 && dueTime.charAt(2) == ':') {
                    try { timeUp = !nowTime.isBefore(LocalTime.parse(dueTime.substring(0, 5))); } catch (Exception ignored) { }
                }
                boolean late = (due != null && due.isBefore(today)) || timeUp;
                String kind = task.optString("kind", "Task").toUpperCase(Locale.getDefault());
                String prefix = timeUp ? "TIME UP" : (late ? "OVERDUE" : (due == null ? ("PERSONAL".equals(kind) ? "PERSONAL" : "NO LIMIT") : kind));
                views.setTextViewText(ROW_IDS[i], "○ " + prefix + " · " + task.optString("title", "Study task"));
                views.setTextColor(ROW_IDS[i], late ? Color.rgb(255, 107, 107)
                        : "High".equals(task.optString("priority")) ? Color.rgb(198, 237, 138) : Color.WHITE);
                Intent doneIntent = new Intent(context, TodayTasksWidget.class)
                        .setAction(ACTION_MARK_DONE)
                        .putExtra("task_id", task.optString("id"));
                PendingIntent donePi = PendingIntent.getBroadcast(context, 100 + i, doneIntent,
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                views.setOnClickPendingIntent(ROW_IDS[i], donePi);
                views.setViewVisibility(ROW_IDS[i], View.VISIBLE);
            } else views.setViewVisibility(ROW_IDS[i], View.GONE);
        }

        if (tasks.isEmpty()) {
            views.setTextViewText(R.id.task_widget_empty,
                    StudyCatalog.configured(context) ? "No study tasks due today\nTap to open your Planner"
                            : "Choose your academic profile in Semestra");
            views.setViewVisibility(R.id.task_widget_empty, View.VISIBLE);
        } else views.setViewVisibility(R.id.task_widget_empty, View.GONE);

        if (tasks.size() > visibleRows) {
            views.setTextViewText(R.id.task_widget_more, "+" + (tasks.size() - visibleRows) + " more · tap to open Planner");
            views.setViewVisibility(R.id.task_widget_more, View.VISIBLE);
        } else views.setViewVisibility(R.id.task_widget_more, View.GONE);

        Intent open = new Intent(context, MainActivity.class)
                .putExtra("open_planner", true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent click = PendingIntent.getActivity(context, 2, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Intent addIntent = new Intent(context, MainActivity.class)
                .putExtra("open_planner", true)
                .putExtra("quick_add_task", true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent addPi = PendingIntent.getActivity(context, 3, addIntent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        views.setOnClickPendingIntent(R.id.task_widget_add_btn, addPi);
        views.setOnClickPendingIntent(R.id.task_widget_root, click);
        manager.updateAppWidget(id, views);
    }

    static List<JSONObject> visibleTasks(Context context, LocalDate today) {
        List<JSONObject> visible = new ArrayList<>();
        for (JSONObject task : WorkspaceData.sortedTasks(context, false)) {
            String ds = task.optString("due", "").trim();
            if (ds.isEmpty()) { visible.add(task); continue; }
            try {
                if (!LocalDate.parse(ds).isAfter(today)) visible.add(task);
            } catch (RuntimeException ignored) { }
        }
        return visible;
    }

    private static PendingIntent refreshIntent(Context context) {
        Intent intent = new Intent(context, TodayTasksWidget.class).setAction(ACTION_REFRESH);
        return PendingIntent.getBroadcast(context, 2, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void scheduleNextUpdate(Context context) {
        AlarmManager alarm = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarm == null) return;
        int[] ids = AppWidgetManager.getInstance(context).getAppWidgetIds(
                new ComponentName(context, TodayTasksWidget.class));
        if (ids.length == 0) { alarm.cancel(refreshIntent(context)); return; }
        long nextMidnight = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault())
                .toInstant().toEpochMilli();
        alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextMidnight, refreshIntent(context));
    }
}
