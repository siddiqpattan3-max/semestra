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

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Large launcher widget for daily study routines with direct Done buttons on the home screen. */
public final class StudyRoutineWidget extends AppWidgetProvider {
    static final String ACTION_TOGGLE_HABIT = "com.scrollguard.focus.ROUTINE_WIDGET_TOGGLE";
    static final String ACTION_TOGGLE_SLEEP = "com.scrollguard.focus.ROUTINE_WIDGET_TOGGLE_SLEEP";
    static final String ACTION_ADD_STARTERS = "com.scrollguard.focus.ROUTINE_WIDGET_ADD_STARTERS";
    static final String ACTION_REFRESH = "com.scrollguard.focus.ROUTINE_WIDGET_REFRESH";
    static final String EXTRA_HABIT_ID = "habit_id";

    private static final int[] ROW_IDS = {
            R.id.routine_row_1, R.id.routine_row_2, R.id.routine_row_3,
            R.id.routine_row_4, R.id.routine_row_5, R.id.routine_row_6
    };
    private static final int[] TITLE_IDS = {
            R.id.routine_title_1, R.id.routine_title_2, R.id.routine_title_3,
            R.id.routine_title_4, R.id.routine_title_5, R.id.routine_title_6
    };
    private static final int[] DONE_IDS = {
            R.id.routine_done_1, R.id.routine_done_2, R.id.routine_done_3,
            R.id.routine_done_4, R.id.routine_done_5, R.id.routine_done_6
    };

    static void updateAll(Context context) {
        Context app = context.getApplicationContext();
        AppWidgetManager manager = AppWidgetManager.getInstance(app);
        int[] ids = manager.getAppWidgetIds(new ComponentName(app, StudyRoutineWidget.class));
        for (int id : ids) updateOne(app, manager, id);
        scheduleMidnightRefresh(app);
    }

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
        for (int id : ids) updateOne(context, manager, id);
        scheduleMidnightRefresh(context);
    }

    @Override public void onAppWidgetOptionsChanged(Context context, AppWidgetManager manager,
                                                     int id, Bundle newOptions) {
        updateOne(context, manager, id);
    }

    @Override public void onEnabled(Context context) { scheduleMidnightRefresh(context); }

    @Override public void onDisabled(Context context) {
        AlarmManager alarm = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarm != null) alarm.cancel(refreshIntent(context));
    }

    @Override public void onReceive(Context context, Intent intent) {
        super.onReceive(context, intent);
        if (intent == null) return;
        String action = intent.getAction();
        if (ACTION_TOGGLE_SLEEP.equals(action)) {
            SleepTracker.toggleSleep(context);
            return;
        }
        if (ACTION_TOGGLE_HABIT.equals(action)) {
            String habitId = intent.getStringExtra(EXTRA_HABIT_ID);
            if (habitId != null && !habitId.isEmpty()) {
                DisciplineHabits.toggle(context, habitId, LocalDate.now());
            }
            return;
        }
        if (ACTION_ADD_STARTERS.equals(action)) {
            DisciplineHabits.addStarterPack(context);
            return;
        }
        if (ACTION_REFRESH.equals(action)
                || Intent.ACTION_DATE_CHANGED.equals(action)
                || Intent.ACTION_TIME_CHANGED.equals(action)
                || Intent.ACTION_TIMEZONE_CHANGED.equals(action)
                || Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) {
            updateAll(context);
        }
    }

    private static void updateOne(Context context, AppWidgetManager manager, int id) {
        LocalDate today = LocalDate.now();
        JSONArray all = DisciplineHabits.all(context);
        int total = all.length();
        int done = DisciplineHabits.doneTodayCount(context, today);
        int weeklyPct = DisciplineHabits.weeklyRatePercent(context, today);

        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_study_routine);
        views.setTextViewText(R.id.routine_widget_date,
                "Today · " + today.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault())));
        views.setTextViewText(R.id.routine_widget_badge, done + " / " + total + " DONE");
        views.setTextViewText(R.id.routine_widget_summary,
                total == 0 ? "Tap + Add starter routines below"
                        : weeklyPct + "% this week · tap Done to check in");

        // Direct Sleep / Awake toggle right on home screen
        boolean sleeping = SleepTracker.isSleeping(context);
        long todaySleepMin = SleepTracker.totalMinutesOn(context, today);
        String sleepStatus = sleeping
                ? "Sleeping since " + SleepTracker.formatClock(SleepTracker.activeStartMs(context))
                : "Slept " + SleepTracker.formatDuration(todaySleepMin) + " today";
        views.setTextViewText(R.id.routine_widget_sleep_status, sleepStatus);
        views.setTextViewText(R.id.routine_widget_sleep_btn, sleeping ? "Awake" : "Sleep");
        views.setTextColor(R.id.routine_widget_sleep_btn, sleeping ? Color.rgb(17, 24, 39) : Color.WHITE);
        views.setInt(R.id.routine_widget_sleep_btn, "setBackgroundResource",
                sleeping ? R.drawable.widget_done_button : R.drawable.widget_pill_background);
        PendingIntent toggleSleepPending = PendingIntent.getBroadcast(
                context,
                659,
                new Intent(context, StudyRoutineWidget.class).setAction(ACTION_TOGGLE_SLEEP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        views.setOnClickPendingIntent(R.id.routine_widget_sleep_btn, toggleSleepPending);

        Bundle options = manager.getAppWidgetOptions(id);
        int height = options == null ? 0 : options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0);
        int availableHeight = height <= 0 ? 220 : height;
        int visibleRows = Math.max(2, Math.min(ROW_IDS.length, (availableHeight - 96) / 34));

        for (int i = 0; i < ROW_IDS.length; i++) {
            if (i < visibleRows && i < total) {
                JSONObject habit = all.optJSONObject(i);
                if (habit == null) {
                    views.setViewVisibility(ROW_IDS[i], View.GONE);
                    continue;
                }
                String habitId = habit.optString("id");
                boolean isDone = DisciplineHabits.isDoneOn(habit, today);
                int streak = DisciplineHabits.streak(habit, today);
                String title = habit.optString("title", "Routine")
                        + (streak > 0 ? " · " + streak + "d" : "");
                views.setTextViewText(TITLE_IDS[i], title);
                views.setTextColor(TITLE_IDS[i], isDone ? Color.rgb(154, 170, 158) : Color.WHITE);
                views.setTextViewText(DONE_IDS[i], isDone ? "✓ Done" : "Done");
                views.setTextColor(DONE_IDS[i], isDone ? Color.rgb(188, 235, 120) : Color.rgb(17, 24, 39));
                views.setInt(DONE_IDS[i], "setBackgroundResource",
                        isDone ? R.drawable.widget_pill_background : R.drawable.widget_done_button);

                PendingIntent togglePending = PendingIntent.getBroadcast(
                        context,
                        600 + i,
                        new Intent(context, StudyRoutineWidget.class)
                                .setAction(ACTION_TOGGLE_HABIT)
                                .putExtra(EXTRA_HABIT_ID, habitId),
                        PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
                views.setOnClickPendingIntent(DONE_IDS[i], togglePending);
                views.setViewVisibility(ROW_IDS[i], View.VISIBLE);
            } else {
                views.setViewVisibility(ROW_IDS[i], View.GONE);
            }
        }

        views.setViewVisibility(R.id.routine_widget_empty_box, total == 0 ? View.VISIBLE : View.GONE);
        if (total == 0) {
            PendingIntent addStarters = PendingIntent.getBroadcast(
                    context,
                    650,
                    new Intent(context, StudyRoutineWidget.class).setAction(ACTION_ADD_STARTERS),
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            views.setOnClickPendingIntent(R.id.routine_widget_add_starters, addStarters);
        }

        if (total > visibleRows) {
            views.setTextViewText(R.id.routine_widget_more,
                    "+" + (total - visibleRows) + " more · tap Open to view all");
            views.setViewVisibility(R.id.routine_widget_more, View.VISIBLE);
        } else {
            views.setViewVisibility(R.id.routine_widget_more, View.GONE);
        }

        PendingIntent openHabits = PendingIntent.getActivity(
                context,
                651,
                new Intent(context, MainActivity.class)
                        .putExtra("open_habits", true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        views.setOnClickPendingIntent(R.id.routine_widget_root, openHabits);
        views.setOnClickPendingIntent(R.id.routine_widget_open_btn, openHabits);
        manager.updateAppWidget(id, views);
    }

    private static PendingIntent refreshIntent(Context context) {
        return PendingIntent.getBroadcast(
                context,
                652,
                new Intent(context, StudyRoutineWidget.class).setAction(ACTION_REFRESH),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void scheduleMidnightRefresh(Context context) {
        AlarmManager alarm = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarm == null) return;
        int[] ids = AppWidgetManager.getInstance(context).getAppWidgetIds(
                new ComponentName(context, StudyRoutineWidget.class));
        if (ids.length == 0) {
            alarm.cancel(refreshIntent(context));
            return;
        }
        long nextMidnight = LocalDate.now().plusDays(1).atStartOfDay(ZoneId.systemDefault())
                .toInstant().toEpochMilli();
        alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, nextMidnight, refreshIntent(context));
    }
}
