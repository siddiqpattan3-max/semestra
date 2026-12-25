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
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** Launcher-only widget backed by the student's selected timetable. */
public final class TodayClassesWidget extends AppWidgetProvider {
    // Keep the existing action so upgrading replaces the old repeating alarm.
    private static final String ACTION_REFRESH = "com.scrollguard.focus.WIDGET_NEXT_DAY";
    private static final int[] ROW_IDS = {
            R.id.widget_row_1, R.id.widget_row_2, R.id.widget_row_3,
            R.id.widget_row_4, R.id.widget_row_5, R.id.widget_row_6
    };

    static void updateAll(Context context) {
        Context app = context.getApplicationContext();
        AppWidgetManager manager = AppWidgetManager.getInstance(app);
        int[] ids = manager.getAppWidgetIds(new ComponentName(app, TodayClassesWidget.class));
        for (int id : ids) updateOne(app, manager, id);
        scheduleNextUpdate(app);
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
        if (ACTION_REFRESH.equals(action) || Intent.ACTION_DATE_CHANGED.equals(action)
                || Intent.ACTION_TIME_CHANGED.equals(action) || Intent.ACTION_TIMEZONE_CHANGED.equals(action)
                || Intent.ACTION_BOOT_COMPLETED.equals(action)
                || Intent.ACTION_MY_PACKAGE_REPLACED.equals(action)) updateAll(context);
    }

    private static void updateOne(Context context, AppWidgetManager manager, int id) {
        RemoteViews views = new RemoteViews(context.getPackageName(), R.layout.widget_today_classes);
        LocalDate today = LocalDate.now();
        boolean configured = StudyCatalog.configured(context);
        LocalDate date = displayDate(context, today, currentMinute());
        boolean tomorrow = date.isAfter(today);
        views.setTextViewText(R.id.widget_date,
                (tomorrow ? "Tomorrow · " : "Today · ")
                        + date.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault())));
        if (configured) {
            String stream = Prefs.get(context).getString("study_stream", "");
            int semester = Prefs.get(context).getInt("study_semester", 0);
            views.setTextViewText(R.id.widget_profile, (StudyCatalog.isVtu(context) ? "VTU" : StudyCatalog.institutionName(context))
                    + "  ·  " + stream + "  ·  Semester " + semester);
        } else {
            views.setTextViewText(R.id.widget_profile, "Engineering timetable");
        }

        List<JSONObject> classes = new ArrayList<>();
        if (configured) {
            JSONArray dayClasses = EngineeringPlanner.today(context, date);
            for (int i = 0; i < dayClasses.length(); i++) {
                JSONObject slot = dayClasses.optJSONObject(i);
                if (slot != null) classes.add(slot);
            }
            classes.sort(Comparator.comparingInt(slot -> slot.optInt("start", 0)));
        }
        Bundle options = manager.getAppWidgetOptions(id);
        int height = options == null ? 0 : options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0);
        int availableHeight = height <= 0 ? 220 : height;
        String reminder = configured ? reminderText(context, today) : "";
        boolean showReminder = !reminder.isEmpty() && availableHeight >= 220;
        views.setViewVisibility(R.id.widget_profile, availableHeight < 180 ? View.GONE : View.VISIBLE);
        int visibleRows = Math.max(1, Math.min(6, (availableHeight - (availableHeight < 180 ? 92 : 115) - (showReminder ? 40 : 0)) / 26));
        for (int i = 0; i < ROW_IDS.length; i++) {
            if (i < visibleRows && i < classes.size()) {
                JSONObject slot = classes.get(i);
                views.setTextViewText(ROW_IDS[i], clock(slot.optInt("start")) + "  " + slot.optString("title"));
                views.setTextColor(ROW_IDS[i], slot.optBoolean("lab") ? Color.rgb(198, 237, 138) : Color.WHITE);
                views.setViewVisibility(ROW_IDS[i], View.VISIBLE);
            } else {
                views.setViewVisibility(ROW_IDS[i], View.GONE);
            }
        }
        if (classes.isEmpty()) {
            views.setTextViewText(R.id.widget_empty,
                    configured ? emptyDayText(context, date)
                            : "Choose your academic profile in Semestra");
            views.setInt(R.id.widget_empty, "setMaxLines", availableHeight >= 220 ? 3 : 2);
            views.setViewVisibility(R.id.widget_empty, View.VISIBLE);
        } else {
            views.setViewVisibility(R.id.widget_empty, View.GONE);
        }
        if (classes.isEmpty() && configured && availableHeight >= 220) {
            views.setTextViewText(R.id.widget_more, nextClassDayText(context, date));
            views.setViewVisibility(R.id.widget_more, View.VISIBLE);
        } else if (classes.size() > visibleRows && availableHeight >= 180) {
            views.setTextViewText(R.id.widget_more, "+" + (classes.size() - visibleRows) + " more · tap to open");
            views.setViewVisibility(R.id.widget_more, View.VISIBLE);
        } else {
            views.setViewVisibility(R.id.widget_more, View.GONE);
        }
        views.setTextViewText(R.id.widget_reminder, reminder);
        views.setViewVisibility(R.id.widget_reminder, showReminder ? View.VISIBLE : View.GONE);

        Intent open = new Intent(context, MainActivity.class)
                .putExtra("engineering_today", true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        PendingIntent click = PendingIntent.getActivity(context, 0, open,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        views.setOnClickPendingIntent(R.id.widget_root, click);
        manager.updateAppWidget(id, views);
    }

    static LocalDate displayDate(Context context, LocalDate today, int minute) {
        int end = StudyCatalog.configured(context) ? lastClassEnd(context, today) : 0;
        // Keep a holiday/no-class day visible instead of rolling it away at midnight.
        return end > 0 && end <= minute ? today.plusDays(1) : today;
    }

    static String emptyDayText(Context context, LocalDate date) {
        String holiday = WorkspaceData.holidayName(context, date);
        return holiday.isEmpty() ? "No classes scheduled" : "Holiday — no classes\n" + holiday;
    }

    static String nextClassDayText(Context context, LocalDate date) {
        for (int offset = 1; offset <= 60; offset++) {
            LocalDate next = date.plusDays(offset);
            if (EngineeringPlanner.today(context, next).length() > 0)
                return "Next class day: " + next.format(DateTimeFormatter.ofPattern("EEE, d MMM", Locale.getDefault()));
        }
        return "No classes scheduled in the next 60 days";
    }

    static String reminderText(Context context, LocalDate today) {
        JSONObject first = null; LocalDate firstDue = null;
        JSONArray reminders = EngineeringPlanner.reminders(context);
        for (int i = 0; i < reminders.length(); i++) {
            JSONObject item = reminders.optJSONObject(i);
            if (item == null || item.optBoolean("done")) continue;
            try {
                LocalDate due = LocalDate.parse(item.optString("due"));
                if (!due.isAfter(today.plusDays(1)) && (firstDue == null || due.isBefore(firstDue))) { first = item; firstDue = due; }
            } catch (RuntimeException ignored) { }
        }
        List<String> lines = new ArrayList<>();
        if (first != null) lines.add((firstDue.isBefore(today) ? "Overdue: " : firstDue.equals(today) ? "Due today: " : "Due tomorrow: ") + first.optString("title"));
        JSONArray tomorrow = EngineeringPlanner.today(context, today.plusDays(1));
        for (int i = 0; i < tomorrow.length(); i++) {
            JSONObject slot = tomorrow.optJSONObject(i);
            if (slot != null && slot.optBoolean("lab")) { lines.add("Tomorrow: " + slot.optString("title") + " — prepare your record"); break; }
        }
        return String.join("\n", lines);
    }

    private static String clock(int minute) {
        return String.format(Locale.getDefault(), "%02d:%02d", minute / 60, minute % 60);
    }

    private static int currentMinute() {
        LocalTime now = LocalTime.now();
        return now.getHour() * 60 + now.getMinute();
    }

    private static int lastClassEnd(Context context, LocalDate date) {
        JSONArray classes = EngineeringPlanner.today(context, date);
        int lastEnd = 0;
        for (int i = 0; i < classes.length(); i++) {
            JSONObject slot = classes.optJSONObject(i);
            if (slot != null) lastEnd = Math.max(lastEnd, slot.optInt("end", 0));
        }
        return lastEnd;
    }

    private static PendingIntent refreshIntent(Context context) {
        Intent intent = new Intent(context, TodayClassesWidget.class).setAction(ACTION_REFRESH);
        return PendingIntent.getBroadcast(context, 1, intent,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    private static void scheduleNextUpdate(Context context) {
        AlarmManager alarm = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (alarm == null) return;
        int[] ids = AppWidgetManager.getInstance(context).getAppWidgetIds(
                new ComponentName(context, TodayClassesWidget.class));
        if (ids.length == 0) { alarm.cancel(refreshIntent(context)); return; }
        LocalDate today = LocalDate.now();
        ZoneId zone = ZoneId.systemDefault();
        long nextMidnight = today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli();
        long next = nextMidnight;
        if (StudyCatalog.configured(context)) {
            int lastEnd = lastClassEnd(context, today);
            long classEnd = today.atStartOfDay(zone).plusMinutes(lastEnd).toInstant().toEpochMilli();
            if (lastEnd > 0 && classEnd > System.currentTimeMillis()) next = Math.min(next, classEnd);
        }
        alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, next, refreshIntent(context));
    }
}
