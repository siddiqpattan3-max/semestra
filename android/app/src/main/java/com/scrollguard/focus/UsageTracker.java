package com.scrollguard.focus;

import android.app.AppOpsManager;
import android.app.usage.UsageStats;
import android.app.usage.UsageStatsManager;
import android.app.usage.UsageEvents;
import android.content.Context;
import android.os.Process;
import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Reads Android's daily aggregates, avoiding a scan of every usage event. */
final class UsageTracker {
    static boolean hasAccess(Context context) {
        AppOpsManager ops = (AppOpsManager) context.getSystemService(Context.APP_OPS_SERVICE);
        return ops != null && ops.checkOpNoThrow(AppOpsManager.OPSTR_GET_USAGE_STATS, Process.myUid(), context.getPackageName()) == AppOpsManager.MODE_ALLOWED;
    }

    static Map<String, Long> today(Context context) {
        Map<String, Long> result = empty();
        if (!hasAccess(context)) return result;
        UsageStatsManager manager = (UsageStatsManager) context.getSystemService(Context.USAGE_STATS_SERVICE);
        if (manager == null) return result;
        Calendar midnight = Calendar.getInstance(); midnight.set(Calendar.HOUR_OF_DAY, 0); midnight.set(Calendar.MINUTE, 0); midnight.set(Calendar.SECOND, 0); midnight.set(Calendar.MILLISECOND, 0);
        long dayStart = midnight.getTimeInMillis();
        List<UsageStats> stats = manager.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, dayStart, System.currentTimeMillis());
        if (stats == null) return result;
        for (UsageStats stat : stats) {
            String pkg = stat.getPackageName();
            if (stat.getFirstTimeStamp() >= dayStart && result.containsKey(pkg))
                result.put(pkg, result.get(pkg) + Math.max(0, stat.getTotalTimeInForeground()));
        }
        long youtubeTotal = result.get(Prefs.YOUTUBE) + result.get(Prefs.YOUTUBE_REVANCED);
        result.put(Prefs.YOUTUBE, youtubeTotal);
        result.put(Prefs.YOUTUBE_REVANCED, youtubeTotal);
        return result;
    }

    /** Only checks the short interval since the last quota read, not the whole day's event log. */
    static boolean otherAppOpenedSince(Context context, String protectedPackage, long since, long now) {
        UsageStatsManager manager = (UsageStatsManager) context.getSystemService(Context.USAGE_STATS_SERVICE);
        if (manager == null || since <= 0 || now <= since) return false;
        UsageEvents events = manager.queryEvents(since, now);
        if (events == null) return false;
        UsageEvents.Event event = new UsageEvents.Event();
        while (events.hasNextEvent()) {
            events.getNextEvent(event);
            if (!protectedPackage.equals(event.getPackageName())
                    && (event.getEventType() == UsageEvents.Event.MOVE_TO_FOREGROUND
                    || event.getEventType() == UsageEvents.Event.ACTIVITY_RESUMED)) return true;
        }
        return false;
    }

    static long[] weekTotals(Context context) {
        long[] days = new long[7];
        if (!hasAccess(context)) return days;
        UsageStatsManager manager = (UsageStatsManager) context.getSystemService(Context.USAGE_STATS_SERVICE);
        if (manager == null) return days;
        Calendar start = Calendar.getInstance(); start.set(Calendar.HOUR_OF_DAY, 0); start.set(Calendar.MINUTE, 0); start.set(Calendar.SECOND, 0); start.set(Calendar.MILLISECOND, 0); start.add(Calendar.DAY_OF_YEAR, -6);
        List<UsageStats> stats = manager.queryUsageStats(UsageStatsManager.INTERVAL_DAILY, start.getTimeInMillis(), System.currentTimeMillis());
        if (stats == null) return days;
        for (UsageStats stat : stats) {
            if (Prefs.key(stat.getPackageName()).isEmpty()) continue;
            for (int i = 0; i < 7; i++) {
                Calendar date = (Calendar) start.clone(); date.add(Calendar.DAY_OF_YEAR, i);
                Calendar next = (Calendar) date.clone(); next.add(Calendar.DAY_OF_YEAR, 1);
                long at = stat.getFirstTimeStamp();
                if (at >= date.getTimeInMillis() && at < next.getTimeInMillis()) {
                    days[i] += Math.max(0, stat.getTotalTimeInForeground()); break;
                }
            }
        }
        return days;
    }

    /** Counts transitions into an app, not every Activity opened inside that app. */
    static int launchCountToday(Context context, String target) {
        if (!hasAccess(context)) return 0;
        UsageStatsManager manager = (UsageStatsManager) context.getSystemService(Context.USAGE_STATS_SERVICE);
        if (manager == null) return 0;
        Calendar midnight = Calendar.getInstance(); midnight.set(Calendar.HOUR_OF_DAY, 0); midnight.set(Calendar.MINUTE, 0); midnight.set(Calendar.SECOND, 0); midnight.set(Calendar.MILLISECOND, 0);
        UsageEvents events = manager.queryEvents(midnight.getTimeInMillis(), System.currentTimeMillis());
        if (events == null) return 0;
        UsageEvents.Event event = new UsageEvents.Event(); String foreground = ""; int count = 0;
        while (events.hasNextEvent()) {
            events.getNextEvent(event);
            int type = event.getEventType();
            if (type != UsageEvents.Event.MOVE_TO_FOREGROUND && type != UsageEvents.Event.ACTIVITY_RESUMED) continue;
            String pkg = event.getPackageName(); if (pkg == null || pkg.equals(foreground)) continue;
            foreground = pkg;
            if (Prefs.isYoutube(target) ? Prefs.isYoutube(pkg) : target.equals(pkg)) count++;
        }
        return count;
    }

    private static Map<String, Long> empty() {
        Map<String, Long> result = new HashMap<>();
        result.put(Prefs.INSTAGRAM, 0L); result.put(Prefs.YOUTUBE, 0L);
        result.put(Prefs.YOUTUBE_REVANCED, 0L); result.put(Prefs.SNAPCHAT, 0L);
        return result;
    }
}
