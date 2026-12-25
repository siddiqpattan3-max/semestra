package com.scrollguard.focus;

import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.ResolveInfo;
import android.util.Log;
import java.util.Calendar;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class Prefs {
    private static final String TAG = "Prefs";
    private static final String NAME = "scrollguard";
    static final String INSTAGRAM = "com.instagram.android";
    static final String YOUTUBE = "com.google.android.youtube";
    static final String YOUTUBE_REVANCED = "app.revanced.android.youtube";
    static final String YOUTUBE_RVX = "app.rvx.android.youtube";
    static final String YOUTUBE_VANCED = "com.vanced.android.youtube";
    static final String SNAPCHAT = "com.snapchat.android";

    static SharedPreferences get(Context c) { return c.getSharedPreferences(NAME, Context.MODE_PRIVATE); }
    static Set<String> focusBlockedPackages(Context c) { return new HashSet<>(get(c).getStringSet("focus_blocked_packages", Collections.emptySet())); }
    static boolean isImportantApp(Context c, String pkg) {
        try {
            JSONArray apps = new JSONArray(get(c).getString("focus_side_apps", "[]"));
            for (int i = 0; i < apps.length(); i++) {
                JSONObject item = apps.optJSONObject(i);
                if (item != null && pkg.equals(item.optString("package"))) return true;
            }
        } catch (JSONException ignored) { Log.w(TAG, "Failed to parse focus side apps", ignored); }
        return false;
    }
    /** User-approved apps and essential Android surfaces remain reachable during focus. */
    static boolean allowedDuringFocus(Context c, String pkg) {
        if (pkg == null || pkg.isEmpty() || pkg.equals(c.getPackageName()) || pkg.equals("android")
                || pkg.equals("com.android.systemui") || pkg.equals("com.android.settings")
                || pkg.equals("com.android.phone") || pkg.equals("com.android.dialer")
                || pkg.equals("com.google.android.dialer") || pkg.equals("com.android.emergency")
                || pkg.equals("com.android.permissioncontroller")
                || pkg.equals("com.google.android.permissioncontroller")
                || pkg.equals("com.android.documentsui") || pkg.equals("com.google.android.documentsui")
                || pkg.equals("com.android.intentresolver")) return true;
        String key = key(pkg);
        if (!key.isEmpty()) return get(c).getBoolean("focus_allow_" + key, false);
        if (isImportantApp(c, pkg)) return true;
        Intent home = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME);
        for (ResolveInfo app : c.getPackageManager().queryIntentActivities(home, 0)) {
            if (app.activityInfo != null && pkg.equals(app.activityInfo.packageName)) return true;
        }
        return false;
    }
    static String[] monitoredPackages(Context c) {
        Set<String> packages = focusBlockedPackages(c);
        packages.add(INSTAGRAM); packages.add(YOUTUBE); packages.add(YOUTUBE_REVANCED);
        packages.add(YOUTUBE_RVX); packages.add(YOUTUBE_VANCED); packages.add(SNAPCHAT);
        try {
            Intent q = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
            for (ResolveInfo app : c.getPackageManager().queryIntentActivities(q, 0)) {
                if (app.activityInfo != null && isYoutube(app.activityInfo.packageName)) {
                    packages.add(app.activityInfo.packageName);
                }
            }
        } catch (Throwable ignored) { }
        return packages.toArray(new String[0]);
    }
    static boolean isYoutube(String pkg) {
        if (pkg == null || pkg.isEmpty()) return false;
        if (YOUTUBE.equals(pkg) || YOUTUBE_REVANCED.equals(pkg)
                || YOUTUBE_RVX.equals(pkg) || YOUTUBE_VANCED.equals(pkg)) return true;
        return pkg.contains("youtube") && (pkg.contains("revanced") || pkg.contains("rvx") || pkg.contains("vanced"));
    }
    static String key(String pkg) {
        if (INSTAGRAM.equals(pkg)) return "instagram";
        if (isYoutube(pkg)) return "youtube";
        if (SNAPCHAT.equals(pkg)) return "snapchat";
        return "";
    }
    static boolean protectedShorts(Context c, String pkg) {
        String key = key(pkg);
        return !key.isEmpty() && (focusActive(c) || get(c).getBoolean(key, true));
    }
    static boolean countOnly(Context c) { return get(c).getBoolean("scroll_count_only", false) && !focusActive(c); }
    static boolean countUnblocked(Context c) { return get(c).getBoolean("scroll_count_unblocked", true); }
    static boolean showScrollOverlay(Context c) { return get(c).getBoolean("scroll_counter_overlay", true); }
    static boolean allowExploreOne(Context c) { return get(c).getBoolean("explore_one_reel", true) && !focusActive(c); }
    static int shortVideoBudget(Context c) { return Math.max(0, get(c).getInt("short_video_daily_budget", 0)); }
    static boolean budgetAllows(Context c, boolean activeViewerSession) {
        int budget = shortVideoBudget(c);
        if (budget <= 0 || focusActive(c) || countOnly(c)) return false;
        long seen = videosSeenToday(c);
        return activeViewerSession ? seen <= budget : seen < budget;
    }
    static boolean mindfulPause(Context c) { return get(c).getBoolean("mindful_pause_friction", true); }
    static int pausesToday(Context c) {
        SharedPreferences p = get(c);
        return dayKey().equals(p.getString("pause_count_day", "")) ? p.getInt("pause_count_today", 0) : 0;
    }
    static void recordPause(Context c, int minutes, String reason) {
        int used = pausesToday(c) + 1;
        get(c).edit().putString("pause_count_day", dayKey())
                .putInt("pause_count_today", used)
                .putString("last_pause_reason", reason == null ? "" : reason.trim())
                .putLong("pause_end", System.currentTimeMillis() + Math.max(1, minutes) * 60_000L)
                .apply();
    }
    static long scrollTotal(Context c) { return get(c).getLong("scroll_count_total", 0); }
    static long scrollToday(Context c) {
        SharedPreferences p = get(c);
        return dayKey().equals(p.getString("scroll_count_day", "")) ? p.getLong("scroll_count_today", 0) : 0;
    }
    static long scrollTotalFor(Context c, String pkg) { return get(c).getLong("scroll_count_" + key(pkg), 0); }
    static long videosSeenToday(Context c) {
        SharedPreferences p = get(c);
        return dayKey().equals(p.getString("video_seen_day", "")) ? p.getLong("video_seen_today", 0) : 0;
    }
    static long videosSeenTodayFor(Context c, String pkg) {
        String app = key(pkg);
        if (app.isEmpty()) return 0;
        SharedPreferences p = get(c);
        return dayKey().equals(p.getString("video_seen_day", "")) ? p.getLong("video_seen_today_" + app, 0) : 0;
    }
    static synchronized long recordVideoSeen(Context c, String pkg) {
        String app = key(pkg);
        if (app.isEmpty()) return 0;
        SharedPreferences p = get(c);
        boolean sameDay = dayKey().equals(p.getString("video_seen_day", ""));
        long appToday = (sameDay ? p.getLong("video_seen_today_" + app, 0) : 0) + 1;
        SharedPreferences.Editor edit = p.edit().putString("video_seen_day", dayKey())
                .putLong("insights_videos_" + java.time.LocalDate.now(), p.getLong("insights_videos_" + java.time.LocalDate.now(), 0) + 1)
                .putLong("video_seen_today", (sameDay ? p.getLong("video_seen_today", 0) : 0) + 1)
                .putLong("video_seen_today_" + app, appToday);
        if (!sameDay) for (String other : new String[]{"instagram", "youtube", "snapchat"}) {
            if (!other.equals(app)) edit.putLong("video_seen_today_" + other, 0);
        }
        edit.apply();
        return appToday;
    }
    static synchronized long recordScroll(Context c, String pkg) {
        String app = key(pkg);
        if (app.isEmpty()) return scrollTotal(c);
        SharedPreferences p = get(c);
        String today = dayKey();
        long total = p.getLong("scroll_count_total", 0) + 1;
        long daily = today.equals(p.getString("scroll_count_day", "")) ? p.getLong("scroll_count_today", 0) : 0;
        p.edit().putLong("scroll_count_total", total).putString("scroll_count_day", today)
                .putLong("scroll_count_today", daily + 1)
                .putLong("scroll_count_" + app, p.getLong("scroll_count_" + app, 0) + 1).apply();
        return total;
    }
    static void resetScrollCounts(Context c) {
        get(c).edit().remove("scroll_count_total").remove("scroll_count_day").remove("scroll_count_today")
                .remove("scroll_count_instagram").remove("scroll_count_youtube").remove("scroll_count_snapchat")
                .remove("video_seen_day").remove("video_seen_today")
                .remove("video_seen_today_instagram").remove("video_seen_today_youtube")
                .remove("video_seen_today_snapchat").apply();
    }
    static boolean wholeApp(Context c, String pkg) {
        String key = key(pkg);
        // A user-selected Side app stays usable during focus, while short-video protection remains on.
        boolean sideApp = focusActive(c) && !key.isEmpty() && get(c).getBoolean("focus_allow_" + key, false);
        return !sideApp && !key.isEmpty() && get(c).getString("mode_" + key, "shorts").equals("app") && protectedShorts(c, pkg);
    }
    static boolean studying(Context c) { return FocusEngine.protectionActive(c); }
    static boolean focusActive(Context c) { return studying(c) || scheduled(c); }
    static boolean strict(Context c) { return get(c).getBoolean("strict", false); }
    static boolean paused(Context c) {
        long now = System.currentTimeMillis();
        SharedPreferences p = get(c);
        boolean focusSession = studying(c);
        boolean regularPause = p.getLong("pause_end", 0) > now && !focusSession && !scheduled(c);
        boolean studyBreak = focusSession && p.getLong("break_end", 0) > now && !FocusEngine.strictSession(c);
        return regularPause || studyBreak;
    }
    static int breaksUsed(Context c) {
        SharedPreferences p = get(c);
        String day = dayKey();
        return day.equals(p.getString("break_day", "")) ? p.getInt("breaks_used", 0) : 0;
    }
    static boolean startBreak(Context c) {
        if (!studying(c) || FocusEngine.strictSession(c) || breaksUsed(c) >= 2 || get(c).getLong("break_end", 0) > System.currentTimeMillis()) return false;
        get(c).edit().putString("break_day", dayKey()).putInt("breaks_used", breaksUsed(c) + 1)
                .putLong("break_end", System.currentTimeMillis() + 5 * 60_000L).apply();
        return true;
    }
    static void endBreak(Context c) { get(c).edit().remove("break_end").apply(); }
    private static String dayKey() { Calendar d = Calendar.getInstance(); return d.get(Calendar.YEAR) + "-" + d.get(Calendar.DAY_OF_YEAR); }
    static boolean scheduled(Context c) {
        return StudySchedules.active(c);
    }
    private static boolean weekday(int day) { return day >= Calendar.MONDAY && day <= Calendar.FRIDAY; }
    static long nextScheduleBoundary(Context c) {
        return StudySchedules.nextBoundary(c);
    }
    static int limit(Context c, String pkg) {
        String key = key(pkg);
        return key.isEmpty() ? 0 : get(c).getInt("limit_" + key, 0);
    }
    static int launchLimit(Context c, String pkg) {
        String key = key(pkg); return key.isEmpty() ? 0 : get(c).getInt("launch_limit_" + key, 0);
    }
    static void countBlock(Context c, String pkg, String action) {
        SharedPreferences p = get(c);
        p.edit().putInt("blocks", p.getInt("blocks", 0) + 1)
                .putInt("insights_blocks_" + java.time.LocalDate.now(), p.getInt("insights_blocks_" + java.time.LocalDate.now(), 0) + 1)
                .putLong("guard_last_block", System.currentTimeMillis())
                .putString("guard_last_block_pkg", key(pkg))
                .putString("guard_last_block_action", action).apply();
    }

    static String effectiveRule(Context c, String pkg) {
        if (paused(c)) return "Paused temporarily";
        if (studying(c) && !allowedDuringFocus(c, pkg)) return "Entire app closed by focus allowlist";
        if (wholeApp(c, pkg)) return "Entire app blocked";
        String source = scheduled(c) ? " · " + StudySchedules.activeNames(c) : studying(c) ? " · Focus session" : "";
        int budget = shortVideoBudget(c);
        String rule;
        if (countOnly(c)) {
            rule = "Count only";
        } else if (protectedShorts(c, pkg)) {
            if (budget > 0 && !focusActive(c)) {
                long left = Math.max(0, budget - videosSeenToday(c));
                rule = left > 0 ? "Daily video budget (" + left + " of " + budget + " left)" : "Daily video budget reached — blocking short videos";
            } else {
                rule = INSTAGRAM.equals(pkg) && allowExploreOne(c) ? "Reels blocked · one from Explore allowed" : "Short videos blocked";
            }
        } else {
            rule = "Short-video blocking off";
        }
        int minutes = limit(c, pkg);
        return rule + source + (minutes > 0 ? " · " + minutes + " min daily whole-app limit" : "");
    }
}
