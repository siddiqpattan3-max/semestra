package com.scrollguard.focus;

import android.app.AlarmManager;
import android.app.PendingIntent;
import android.app.WallpaperManager;
import android.content.BroadcastReceiver;
import android.content.ContentValues;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Generates and automatically applies a high-resolution home/lock-screen wallpaper
 * displaying pending tasks, overdue alerts, next exam countdown, future deadlines,
 * today's/tomorrow's timetable, active study windows, routine progress, next alarm,
 * focus streak, and sleep total. Includes scheduled periodic refresh + Gallery export.
 */
final class ScheduleWallpaper {
    private static final String KEY_ENABLED = "auto_wallpaper_enabled_v1";
    private static final String KEY_TARGET = "auto_wallpaper_target_v1"; // both | lock | home
    private static final String KEY_THEME = "auto_wallpaper_theme_v1";   // slate | indigo | amoled | light
    private static final String KEY_TOP_PCT = "auto_wallpaper_top_pct_v1"; // 14 | 23 | 31
    private static final String KEY_SHOW_PENDING = "auto_wallpaper_show_pending_v1";
    private static final String KEY_SHOW_FUTURE = "auto_wallpaper_show_future_v1";
    private static final String KEY_SHOW_SCHED = "auto_wallpaper_show_sched_v1";
    private static final String KEY_SHOW_PULSE = "auto_wallpaper_show_pulse_v1";
    private static final String KEY_LAST_APPLIED = "auto_wallpaper_last_ms_v1";
    private static final String KEY_LAST_ERROR = "auto_wallpaper_last_err_v1";
    private static final String KEY_LAST_RES = "auto_wallpaper_last_res_v1";

    static final String ACTION_REFRESH = "com.scrollguard.focus.AUTO_WALLPAPER_REFRESH";
    private static final int REQUEST_ALARM = 9104;

    private static final ExecutorService EXEC = Executors.newSingleThreadExecutor();
    private static volatile long lastAutoApplyMs = 0L;

    interface Callback {
        void onDone(boolean ok, String message, Bitmap preview);
    }

    /** Receiver for periodic background refresh (even if the user doesn't open Semestra). */
    public static final class RefreshReceiver extends BroadcastReceiver {
        @Override public void onReceive(Context context, Intent intent) {
            if (context == null) return;
            if (isEnabled(context)) {
                EXEC.execute(() -> {
                    try {
                        Bitmap bmp = renderBitmap(context.getApplicationContext());
                        applyBitmap(context.getApplicationContext(), bmp);
                        if (!bmp.isRecycled()) bmp.recycle();
                    } catch (Throwable ignored) { }
                    scheduleNextRefresh(context.getApplicationContext());
                });
            }
        }
    }

    private static final class Palette {
        final int bgTop, bgBottom, cardBg, cardBorder, ink, muted, accent, lime, coral, amber, barBg;
        Palette(int bgTop, int bgBottom, int cardBg, int cardBorder, int ink, int muted,
                int accent, int lime, int coral, int amber, int barBg) {
            this.bgTop = bgTop; this.bgBottom = bgBottom; this.cardBg = cardBg;
            this.cardBorder = cardBorder; this.ink = ink; this.muted = muted;
            this.accent = accent; this.lime = lime; this.coral = coral;
            this.amber = amber; this.barBg = barBg;
        }
    }

    private ScheduleWallpaper() { }

    static boolean isEnabled(Context c) { return c != null && Prefs.get(c).getBoolean(KEY_ENABLED, false); }
    static void setEnabled(Context c, boolean enabled) {
        Prefs.get(c).edit().putBoolean(KEY_ENABLED, enabled).apply();
        if (enabled) scheduleNextRefresh(c);
        else cancelScheduledRefresh(c);
    }

    static String target(Context c) { return Prefs.get(c).getString(KEY_TARGET, "both"); }
    static void setTarget(Context c, String t) { Prefs.get(c).edit().putString(KEY_TARGET, t).apply(); }

    static String theme(Context c) { return Prefs.get(c).getString(KEY_THEME, "slate"); }
    static void setTheme(Context c, String t) { Prefs.get(c).edit().putString(KEY_THEME, t).apply(); }

    static int topOffsetPct(Context c) { return Prefs.get(c).getInt(KEY_TOP_PCT, 8); }
    static void setTopOffsetPct(Context c, int pct) { Prefs.get(c).edit().putInt(KEY_TOP_PCT, Math.max(4, Math.min(40, pct))).apply(); }

    static boolean showPending(Context c) { return Prefs.get(c).getBoolean(KEY_SHOW_PENDING, true); }
    static boolean showFuture(Context c) { return Prefs.get(c).getBoolean(KEY_SHOW_FUTURE, true); }
    static boolean showSchedule(Context c) { return Prefs.get(c).getBoolean(KEY_SHOW_SCHED, true); }
    static boolean showPulse(Context c) { return Prefs.get(c).getBoolean(KEY_SHOW_PULSE, false); }
    static void setSection(Context c, String key, boolean val) { Prefs.get(c).edit().putBoolean(key, val).apply(); }

    static long lastAppliedMs(Context c) { return Prefs.get(c).getLong(KEY_LAST_APPLIED, 0L); }
    static String lastError(Context c) { return Prefs.get(c).getString(KEY_LAST_ERROR, ""); }
    static String lastRes(Context c) { return Prefs.get(c).getString(KEY_LAST_RES, ""); }

    static void scheduleNextRefresh(Context context) {
        if (context == null || !isEnabled(context)) return;
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent pi = PendingIntent.getBroadcast(
                context, REQUEST_ALARM,
                new Intent(context, RefreshReceiver.class).setAction(ACTION_REFRESH),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        long nextMs = System.currentTimeMillis() + 3 * 60 * 60_000L; // every 3h
        try {
            if (Build.VERSION.SDK_INT >= 23) am.setAndAllowWhileIdle(AlarmManager.RTC, nextMs, pi);
            else am.set(AlarmManager.RTC, nextMs, pi);
        } catch (Throwable ignored) { }
    }

    static void cancelScheduledRefresh(Context context) {
        AlarmManager am = (AlarmManager) context.getSystemService(Context.ALARM_SERVICE);
        if (am == null) return;
        PendingIntent pi = PendingIntent.getBroadcast(
                context, REQUEST_ALARM,
                new Intent(context, RefreshReceiver.class).setAction(ACTION_REFRESH),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        am.cancel(pi);
    }

    private static Palette palette(String theme) {
        switch (theme == null ? "slate" : theme) {
            case "indigo":
                return new Palette(0xff0f1035, 0xff1e1b4b, 0xdd282561, 0x55818cf8,
                        0xffffffff, 0xffc7d2fe, 0xff818cf8, 0xffbef264, 0xfffca5a5, 0xfffde047, 0xff3b3688);
            case "amoled":
                return new Palette(0xff000000, 0xff09090b, 0xe8111114, 0xff2e2e36,
                        0xfffafafa, 0xffa1a1aa, 0xffa3e635, 0xffbceb78, 0xfff87171, 0xfffacc15, 0xff27272a);
            case "light":
                return new Palette(0xfff4f7fe, 0xffe5ebfa, 0xf6ffffff, 0xffcbd5e1,
                        0xff0f172a, 0xff475569, 0xff4f46e5, 0xff15803d, 0xffdc2626, 0xffd97706, 0xffe2e8f0);
            case "aurora":
                return new Palette(0xff06181e, 0xff0a2a2e, 0xe60e2a32, 0x5f2dd4bf,
                        0xfff0fdfa, 0xff99f6e4, 0xff2dd4bf, 0xff86efac, 0xfffda4af, 0xfffde047, 0xff134e4a);
            case "sunset":
                return new Palette(0xff200e18, 0xff361620, 0xe8321a26, 0x69fb923c,
                        0xfffff7ed, 0xfffdba74, 0xfffb923c, 0xfffde047, 0xfffb7185, 0xfffbbf24, 0xff572430);
            case "cyber":
                return new Palette(0xff0c071c, 0xff1a0b2e, 0xec180e30, 0x6ee879f9,
                        0xfffaf5ff, 0xffd8b4fe, 0xff22d3ee, 0xff38ffc4, 0xfff472b6, 0xfffacc15, 0xff3b1860);
            case "forest":
                return new Palette(0xff0c1a12, 0xff142a1d, 0xe8182e21, 0x736ea880,
                        0xfff0fdf4, 0xffbbd9c5, 0xff4ade80, 0xffd9f99d, 0xfffca5a5, 0xfffde047, 0xff284834);
            case "ocean":
                return new Palette(0xff07142a, 0xff0c2648, 0xe810284a, 0x6938bdf8,
                        0xfff0f9ff, 0xff93c5fd, 0xff38bdf8, 0xff67e8f9, 0xfffb7185, 0xfffbbf24, 0xff1e4070);
            case "rose":
                return new Palette(0xff1c0e1a, 0xff30162a, 0xe82c1828, 0x69f472b6,
                        0xfffff1f2, 0xfffbcfe8, 0xfff472b6, 0xfffed7aa, 0xfffb7185, 0xfffde047, 0xff502642);
            default: // slate
                return new Palette(0xff0b1220, 0xff141e30, 0xe01a2438, 0x99384866,
                        0xfff8fafc, 0xff94a3b8, 0xff6366f1, 0xffbceb78, 0xfffb7185, 0xfffbbf24, 0xff2a364e);
        }
    }

    /** Debounced background auto-refresh when enabled. */
    static void refreshIfEnabledAsync(Context context) {
        if (context == null || !isEnabled(context)) return;
        long now = System.currentTimeMillis();
        if (now - lastAutoApplyMs < 10_000L) return;
        lastAutoApplyMs = now;
        Context app = context.getApplicationContext();
        EXEC.execute(() -> applyNowSync(app));
    }

    static void refreshIfStaleAsync(Context context, long maxAgeMs) {
        if (context == null || !isEnabled(context)) return;
        if (System.currentTimeMillis() - lastAppliedMs(context) < maxAgeMs) return;
        refreshIfEnabledAsync(context);
    }

    static void applyAsync(Context context, Callback cb) {
        Context app = context.getApplicationContext();
        EXEC.execute(() -> {
            Bitmap bmp = null;
            try {
                bmp = renderBitmap(app);
                String err = applyBitmap(app, bmp);
                scheduleNextRefresh(app);
                boolean ok = err.isEmpty();
                if (cb != null) {
                    Bitmap finalBmp = bmp;
                    new android.os.Handler(android.os.Looper.getMainLooper()).post(() ->
                            cb.onDone(ok, ok ? "Wallpaper applied (" + finalBmp.getWidth() + "×" + finalBmp.getHeight() + ")!" : err, finalBmp));
                }
            } catch (Throwable t) {
                String msg = "Could not update wallpaper: " + (t.getMessage() == null ? t.getClass().getSimpleName() : t.getMessage());
                Prefs.get(app).edit().putString(KEY_LAST_ERROR, msg).apply();
                if (cb != null) {
                    Bitmap finalBmp = bmp;
                    new android.os.Handler(android.os.Looper.getMainLooper()).post(() -> cb.onDone(false, msg, finalBmp));
                }
            }
        });
    }

    static void saveToGalleryAsync(Context context, Callback cb) {
        Context app = context.getApplicationContext();
        EXEC.execute(() -> {
            try {
                Bitmap bmp = renderBitmap(app);
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Images.Media.DISPLAY_NAME, "Semestra_Schedule_" + LocalDate.now() + ".png");
                cv.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
                if (Build.VERSION.SDK_INT >= 29) {
                    cv.put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES + "/Semestra");
                }
                Uri uri = app.getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, cv);
                if (uri == null) throw new IllegalStateException("MediaStore rejected save.");
                try (OutputStream out = app.getContentResolver().openOutputStream(uri)) {
                    if (out == null) throw new IllegalStateException("Could not open output stream.");
                    bmp.compress(Bitmap.CompressFormat.PNG, 95, out);
                }
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() ->
                        cb.onDone(true, "Saved to Pictures/Semestra!", bmp));
            } catch (Throwable t) {
                new android.os.Handler(android.os.Looper.getMainLooper()).post(() ->
                        cb.onDone(false, "Save failed: " + t.getMessage(), null));
            }
        });
    }

    private static void applyNowSync(Context app) {
        try {
            Bitmap bmp = renderBitmap(app);
            applyBitmap(app, bmp);
            if (!bmp.isRecycled()) bmp.recycle();
        } catch (Throwable t) {
            Prefs.get(app).edit().putString(KEY_LAST_ERROR, String.valueOf(t.getMessage())).apply();
        }
    }

    private static String applyBitmap(Context app, Bitmap bmp) {
        WallpaperManager wm = WallpaperManager.getInstance(app);
        if (wm == null) return "WallpaperManager unavailable on this device.";
        if (!wm.isSetWallpaperAllowed()) return "Device policy blocks changing wallpaper automatically.";

        String tgt = target(app);
        int flags;
        if ("lock".equals(tgt)) flags = WallpaperManager.FLAG_LOCK;
        else if ("home".equals(tgt)) flags = WallpaperManager.FLAG_SYSTEM;
        else flags = WallpaperManager.FLAG_SYSTEM | WallpaperManager.FLAG_LOCK;

        String note = "";
        try {
            wm.setBitmap(bmp, null, true, flags);
        } catch (Throwable first) {
            try {
                wm.setBitmap(bmp);
                note = "Applied to home screen (OEM ROM restricted lock-screen flag).";
            } catch (Throwable second) {
                saveFallbackPng(app, bmp);
                String err = "ROM blocked auto-apply (" + second.getMessage() + "). Tap 'Save to Pictures' to set manually.";
                Prefs.get(app).edit().putString(KEY_LAST_ERROR, err).apply();
                return err;
            }
        }
        saveFallbackPng(app, bmp);
        Prefs.get(app).edit()
                .putLong(KEY_LAST_APPLIED, System.currentTimeMillis())
                .putString(KEY_LAST_RES, bmp.getWidth() + "×" + bmp.getHeight())
                .putString(KEY_LAST_ERROR, note)
                .apply();
        return "";
    }

    static File saveFallbackPng(Context app, Bitmap bmp) {
        try {
            File dir = new File(app.getFilesDir(), "wallpaper");
            if (!dir.exists()) dir.mkdirs();
            File f = new File(dir, "semestra_schedule_wallpaper.png");
            try (FileOutputStream out = new FileOutputStream(f)) {
                bmp.compress(Bitmap.CompressFormat.PNG, 95, out);
            }
            return f;
        } catch (Throwable ignored) {
            return null;
        }
    }

    static Bitmap renderBitmap(Context context) {
        int width = 1080;
        int height = 2400;
        try {
            WindowManager wm = (WindowManager) context.getSystemService(Context.WINDOW_SERVICE);
            if (wm != null) {
                DisplayMetrics dm = new DisplayMetrics();
                wm.getDefaultDisplay().getRealMetrics(dm);
                if (dm.widthPixels > 400 && dm.heightPixels > 600) {
                    float scale = Math.min(1f, 1080f / dm.widthPixels);
                    width = Math.max(720, Math.round(dm.widthPixels * scale));
                    height = Math.max(1280, Math.round(dm.heightPixels * scale));
                }
            }
        } catch (Throwable ignored) { }

        Palette pal = palette(theme(context));
        Bitmap bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
        Canvas c = new Canvas(bmp);
        float s = width / 1080f;

        // Background gradient
        Paint bg = new Paint();
        bg.setShader(new LinearGradient(0, 0, 0, height, pal.bgTop, pal.bgBottom, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, width, height, bg);

        // Soft radial ambient glow (no hard circle edges!)
        Paint g1 = new Paint(Paint.ANTI_ALIAS_FLAG);
        g1.setShader(new android.graphics.RadialGradient(
                width * 0.88f, height * 0.12f, 520 * s,
                (pal.accent & 0x00ffffff) | 0x33000000, Color.TRANSPARENT, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, width, height, g1);

        Paint g2 = new Paint(Paint.ANTI_ALIAS_FLAG);
        g2.setShader(new android.graphics.RadialGradient(
                width * 0.10f, height * 0.78f, 480 * s,
                (pal.lime & 0x00ffffff) | 0x22000000, Color.TRANSPARENT, Shader.TileMode.CLAMP));
        c.drawRect(0, 0, width, height, g2);

        float pad = 52 * s;
        float contentW = width - pad * 2;
        float y = height * (topOffsetPct(context) / 100f);

        LocalDate today = LocalDate.now();
        String updated = LocalTime.now().format(DateTimeFormatter.ofPattern("hh:mm a", Locale.getDefault()));
        String dateLabel = today.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy", Locale.getDefault()));

        Paint pEyebrow = paint(20 * s, pal.lime, true);
        Paint pTitle = paint(44 * s, pal.ink, true);
        Paint pMuted = paint(22 * s, pal.muted, false);
        Paint pSection = paint(19 * s, pal.lime, true);
        Paint pRow = paint(25 * s, pal.ink, true);
        Paint pRowSub = paint(19 * s, pal.muted, false);
        Paint pBadge = paint(18 * s, pal.ink, true);

        // Header
        c.drawText("SEMESTRA · LIVE SCHEDULE  ·  " + updated.toUpperCase(Locale.ROOT), pad, y, pEyebrow);
        y += 50 * s;
        c.drawText(dateLabel, pad, y, pTitle);
        y += 30 * s;
        String uni = StudyCatalog.configured(context)
                ? (StudyCatalog.isVtu(context) ? "VTU" : StudyCatalog.institutionName(context))
                + " · " + Prefs.get(context).getString("study_stream", "")
                + " · Sem " + Prefs.get(context).getInt("study_semester", 3)
                : "Your engineering day at a glance";
        c.drawText(ellipsize(uni, pMuted, contentW), pad, y, pMuted);
        y += 30 * s;

        // Live data — unfinished tasks NEVER auto-expire; finished tasks stay visible for 3 days with strikethrough
        AcademicExams.ensureImported(context);
        List<JSONObject> openTasks = WorkspaceData.sortedTasks(context, false);
        List<JSONObject> doneTasks = WorkspaceData.sortedTasks(context, true);
        long nowMs = System.currentTimeMillis();
        long threeDaysMs = 3L * 24 * 60 * 60_000L;
        List<JSONObject> recentDone = new ArrayList<>();
        for (JSONObject dt : doneTasks) {
            long doneAt = dt.optLong("doneAt", 0L);
            if (doneAt > 0 && (nowMs - doneAt) <= threeDaysMs) recentDone.add(dt);
        }
        List<JSONObject> personal = new ArrayList<>();
        List<JSONObject> pending = new ArrayList<>();
        List<JSONObject> future = new ArrayList<>();
        LocalTime nowTime = LocalTime.now();
        int overdueCount = 0;
        JSONObject nextExam = null;
        for (JSONObject t : openTasks) {
            String k = t.optString("kind", "Task").trim().toLowerCase(Locale.ROOT);
            boolean isPers = "personal".equals(k) || "life".equals(k) || "errand".equals(k) || "general".equals(k);
            LocalDate due = parseDate(t.optString("due"));
            boolean late = isTaskOverdue(t, today, nowTime);
            if (late) overdueCount++;
            if (isPers) {
                personal.add(t);
            } else if (due == null || !due.isAfter(today)) {
                pending.add(t);
            } else {
                future.add(t);
                if (nextExam == null && "Exam".equalsIgnoreCase(t.optString("kind"))) nextExam = t;
            }
        }
        Comparator<JSONObject> overdueFirst = (a, b) -> Boolean.compare(isTaskOverdue(b, today, nowTime), isTaskOverdue(a, today, nowTime));
        personal.sort(overdueFirst);
        pending.sort(overdueFirst);
        for (JSONObject rd : recentDone) {
            String k = rd.optString("kind", "Task").trim().toLowerCase(Locale.ROOT);
            boolean isPers = "personal".equals(k) || "life".equals(k) || "errand".equals(k) || "general".equals(k);
            if (isPers) personal.add(rd); else pending.add(rd);
        }
        int focusMin = FocusEngine.dailyMinutes(context);
        int focusGoal = Math.max(30, Prefs.get(context).getInt("daily_focus_goal", 180));
        int streak = FocusEngine.streakDays(context);
        boolean sleeping = SleepTracker.isSleeping(context);
        long sleepMin = SleepTracker.totalMinutesOn(context, today);

        // KPI Strip (4 tiles)
        float kpiH = 92 * s;
        float kpiGap = 14 * s;
        float kpiW = (contentW - kpiGap * 3) / 4f;
        drawKpi(c, pal, pad, y, kpiW, kpiH, String.valueOf(openTasks.size()), "OPEN", s, pal.ink);
        drawKpi(c, pal, pad + (kpiW + kpiGap), y, kpiW, kpiH, String.valueOf(overdueCount), "OVERDUE", s, overdueCount > 0 ? pal.coral : pal.lime);
        drawKpi(c, pal, pad + (kpiW + kpiGap) * 2, y, kpiW, kpiH, focusMin + "m", "FOCUS", s, pal.lime);
        drawKpi(c, pal, pad + (kpiW + kpiGap) * 3, y, kpiW, kpiH, SleepTracker.formatDuration(sleepMin), sleeping ? "SLEEPING" : "SLEEP", s, sleeping ? pal.amber : pal.ink);
        y += kpiH + 22 * s;

        float bottomLimit = height - (showPulse(context) ? 185 * s : 72 * s);

        // Next Exam Countdown Hero banner
        if (showFuture(context) && nextExam != null && y + 92 * s < bottomLimit) {
            LocalDate exDue = parseDate(nextExam.optString("due"));
            long daysLeft = exDue == null ? 0 : Math.max(0, ChronoUnit.DAYS.between(today, exDue));
            RectF er = new RectF(pad, y, pad + contentW, y + 84 * s);
            Paint ef = new Paint(Paint.ANTI_ALIAS_FLAG);
            ef.setColor((pal.accent & 0x00ffffff) | 0x2e000000);
            c.drawRoundRect(er, 24 * s, 24 * s, ef);
            Paint eb = new Paint(Paint.ANTI_ALIAS_FLAG);
            eb.setStyle(Paint.Style.STROKE); eb.setStrokeWidth(2 * s);
            eb.setColor((pal.accent & 0x00ffffff) | 0x88000000);
            c.drawRoundRect(er, 24 * s, 24 * s, eb);
            float bw = drawBadge(c, pad + contentW - 22 * s, y + 25 * s, daysLeft + " DAYS", pal.lime, pBadge, s);
            c.drawText("NEXT EXAM COUNTDOWN", pad + 24 * s, y + 28 * s, paint(16 * s, pal.lime, true));
            c.drawText(ellipsize(nextExam.optString("title", "Exam"), pRow, contentW - bw - 68 * s), pad + 24 * s, y + 60 * s, pRow);
            y += 102 * s;
        }

        // Card 1: Pending & Due Today
        if (showPending(context)) {
            int maxPending = Math.min(4, pending.size());
            float card1H = (62 + Math.max(1, maxPending) * 56 + 18) * s;
            if (y + card1H < bottomLimit) {
                drawCard(c, pal, pad, y, contentW, card1H, s);
                c.drawText("PENDING & DUE TODAY (" + pending.size() + ")", pad + 26 * s, y + 38 * s,
                        paint(19 * s, overdueCount > 0 ? pal.coral : pal.lime, true));
                float ry = y + 76 * s;
                if (pending.isEmpty()) {
                    c.drawText("All caught up! Zero pending or overdue items.", pad + 26 * s, ry, pRowSub);
                } else {
                    for (int i = 0; i < maxPending; i++) {
                        JSONObject t = pending.get(i);
                        boolean isDone = t.optBoolean("done", false);
                        LocalDate due = parseDate(t.optString("due"));
                        String dueTime = t.optString("dueTime", "").trim();
                        boolean late = !isDone && isTaskOverdue(t, today, nowTime);
                        int redSolid = 0xffef4444, redTitle = 0xffff7b7b, redSub = 0xfffca5a5;
                        if (late) {
                            RectF rr = new RectF(pad + 14 * s, ry - 26 * s, pad + contentW - 14 * s, ry + 26 * s);
                            Paint rf = new Paint(Paint.ANTI_ALIAS_FLAG); rf.setColor(0x28ef4444);
                            c.drawRoundRect(rr, 14 * s, 14 * s, rf);
                            Paint rb = new Paint(Paint.ANTI_ALIAS_FLAG); rb.setStyle(Paint.Style.STROKE); rb.setStrokeWidth(2 * s); rb.setColor(0xc8ef4444);
                            c.drawRoundRect(rr, 14 * s, 14 * s, rb);
                        }
                        int dot = isDone ? pal.lime : (late ? redSolid : ("High".equals(t.optString("priority")) ? pal.lime : pal.accent));
                        drawDot(c, pad + 34 * s, ry - 8 * s, 8 * s, dot);
                        String badge = isDone ? "DONE ✓" : (late ? ((due != null && due.isBefore(today)) ? ChronoUnit.DAYS.between(due, today) + "D LATE" : "TIME UP") : (due == null ? "NO LIMIT" : (dueTime.isEmpty() ? "TODAY" : "BY " + dueTime)));
                        int badgeCol = isDone ? pal.lime : (late ? redSolid : pal.accent);
                        float bw = drawBadge(c, pad + contentW - 24 * s, ry - 20 * s, badge, badgeCol, pBadge, s);
                        Paint titlePaint = new Paint(pRow);
                        if (isDone) {
                            titlePaint.setFlags(titlePaint.getFlags() | Paint.STRIKE_THRU_TEXT_FLAG);
                            titlePaint.setColor(pal.muted);
                        } else if (late) {
                            titlePaint.setColor(redTitle);
                        }
                        c.drawText(ellipsize(t.optString("title", "Task"), titlePaint, contentW - bw - 82 * s), pad + 56 * s, ry, titlePaint);
                        String sub = (isDone ? "Finished · " : "") + t.optString("kind", "Task")
                                + (t.optString("subjectCode").isEmpty() ? "" : " · " + t.optString("subjectCode"))
                                + (late ? " · Overdue · Mark done" : (!dueTime.isEmpty() ? " · Ends " + dueTime : ""));
                        Paint sp = new Paint(pRowSub);
                        if (late) sp.setColor(redSub);
                        c.drawText(ellipsize(sub, sp, contentW - 82 * s), pad + 56 * s, ry + 23 * s, sp);
                        ry += 56 * s;
                    }
                }
                y += card1H + 18 * s;
            }
        }

        // Card 2: Future Tasks & Exams
        if (showFuture(context)) {
            List<JSONObject> shownFuture = new ArrayList<>();
            for (JSONObject t : future) if (t != nextExam) shownFuture.add(t);
            int maxFuture = Math.min(4, shownFuture.size());
            if (maxFuture > 0 || nextExam == null) {
                float card2H = (62 + Math.max(1, maxFuture) * 56 + 18) * s;
                if (y + card2H < bottomLimit) {
                    drawCard(c, pal, pad, y, contentW, card2H, s);
                    c.drawText("UPCOMING DEADLINES (" + future.size() + ")", pad + 26 * s, y + 38 * s, pSection);
                    float ry = y + 76 * s;
                    if (shownFuture.isEmpty()) {
                        c.drawText("No other upcoming deadlines.", pad + 26 * s, ry, pRowSub);
                    } else {
                        for (int i = 0; i < maxFuture; i++) {
                            JSONObject t = shownFuture.get(i);
                            LocalDate due = parseDate(t.optString("due"));
                            long days = due == null ? 0 : Math.max(0, ChronoUnit.DAYS.between(today, due));
                            boolean isExam = "Exam".equalsIgnoreCase(t.optString("kind"));
                            String tag = days == 1 ? "TMR" : "IN " + days + "D";
                            float bw = drawBadge(c, pad + contentW - 24 * s, ry - 20 * s, tag, isExam ? pal.coral : pal.lime, pBadge, s);
                            drawDot(c, pad + 34 * s, ry - 8 * s, 8 * s, isExam ? pal.coral : pal.lime);
                            c.drawText(ellipsize(t.optString("title", "Upcoming"), pRow, contentW - bw - 82 * s), pad + 56 * s, ry, pRow);
                            String sub = t.optString("kind", "Task") + (due != null ? " · " + due.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())) : "");
                            c.drawText(ellipsize(sub, pRowSub, contentW - 82 * s), pad + 56 * s, ry + 23 * s, pRowSub);
                            ry += 56 * s;
                        }
                    }
                    y += card2H + 18 * s;
                }
            }
        }

        // Card 3: Class Schedule
        if (showSchedule(context)) {
            LocalDate schedDate = LocalTime.now().getHour() >= 17 ? today.plusDays(1) : today;
            JSONArray daySlots = EngineeringPlanner.today(context, schedDate);
            if (daySlots.length() == 0) {
                for (int d = 0; d < 7; d++) {
                    LocalDate cand = today.plusDays(d);
                    JSONArray candSlots = EngineeringPlanner.today(context, cand);
                    if (candSlots.length() > 0) { schedDate = cand; daySlots = candSlots; break; }
                }
            }
            List<JSONObject> classes = new ArrayList<>();
            for (int i = 0; i < daySlots.length(); i++) {
                JSONObject slot = daySlots.optJSONObject(i);
                if (slot != null) classes.add(slot);
            }
            classes.sort(Comparator.comparingInt(o -> o.optInt("start", 0)));
            int maxClasses = Math.min(5, classes.size());
            float card3H = (56 + Math.max(1, maxClasses) * 38 + 14) * s;
            if (y + card3H < bottomLimit) {
                drawCard(c, pal, pad, y, contentW, card3H, s);
                String dayTag = schedDate.equals(today) ? "TODAY'S SCHEDULE"
                        : schedDate.equals(today.plusDays(1)) ? "TOMORROW'S SCHEDULE" : "NEXT CLASS DAY";
                c.drawText(dayTag + " · " + schedDate.format(DateTimeFormatter.ofPattern("EEE d MMM", Locale.getDefault())).toUpperCase(Locale.ROOT),
                        pad + 26 * s, y + 34 * s, pSection);
                float ry = y + 66 * s;
                if (classes.isEmpty()) {
                    c.drawText("No classes scheduled · open day for deep revision.", pad + 26 * s, ry, pRowSub);
                } else {
                    Paint pSchedRow = paint(19 * s, pal.ink, false);
                    for (int i = 0; i < maxClasses; i++) {
                        JSONObject slot = classes.get(i);
                        int st = slot.optInt("start", 0);
                        String clk = String.format(Locale.getDefault(), "%02d:%02d", st / 60, st % 60);
                        Paint pClk = paint(18 * s, slot.optBoolean("lab") ? pal.lime : pal.accent, true);
                        c.drawText(clk, pad + 26 * s, ry, pClk);
                        c.drawText(ellipsize(slot.optString("title", "Class"), pSchedRow, contentW - 130 * s), pad + 104 * s, ry, pSchedRow);
                        ry += 38 * s;
                    }
                }
                y += card3H + 18 * s;
            }
        }

        // Card 4: Personal Tasks (Non-College)
        if (!personal.isEmpty()) {
            int maxPers = Math.min(3, personal.size());
            float card4H = (60 + maxPers * 54 + 14) * s;
            if (y + card4H < bottomLimit) {
                drawCard(c, pal, pad, y, contentW, card4H, s);
                c.drawText("PERSONAL TASKS (" + personal.size() + ")", pad + 26 * s, y + 36 * s, paint(19 * s, pal.lime, true));
                float ry = y + 72 * s;
                for (int i = 0; i < maxPers; i++) {
                    JSONObject t = personal.get(i);
                    boolean isDone = t.optBoolean("done", false);
                    LocalDate due = parseDate(t.optString("due"));
                    String dueTime = t.optString("dueTime", "").trim();
                    boolean late = !isDone && isTaskOverdue(t, today, nowTime);
                    int redSolid = 0xffef4444, redTitle = 0xffff7b7b, redSub = 0xfffca5a5;
                    if (late) {
                        RectF rr = new RectF(pad + 14 * s, ry - 25 * s, pad + contentW - 14 * s, ry + 25 * s);
                        Paint rf = new Paint(Paint.ANTI_ALIAS_FLAG); rf.setColor(0x28ef4444);
                        c.drawRoundRect(rr, 14 * s, 14 * s, rf);
                        Paint rb = new Paint(Paint.ANTI_ALIAS_FLAG); rb.setStyle(Paint.Style.STROKE); rb.setStrokeWidth(2 * s); rb.setColor(0xc8ef4444);
                        c.drawRoundRect(rr, 14 * s, 14 * s, rb);
                    }
                    drawDot(c, pad + 34 * s, ry - 8 * s, 8 * s, isDone ? pal.lime : (late ? redSolid : pal.accent));
                    String badge = isDone ? "DONE ✓" : (due == null ? "NO LIMIT" : (late ? (due.isBefore(today) ? ChronoUnit.DAYS.between(due, today) + "D LATE" : "TIME UP") : (dueTime.isEmpty() ? "TODAY" : "BY " + dueTime)));
                    float bw = drawBadge(c, pad + contentW - 24 * s, ry - 20 * s, badge, isDone ? pal.lime : (late ? redSolid : pal.accent), pBadge, s);
                    Paint tp = new Paint(pRow);
                    if (isDone) { tp.setFlags(tp.getFlags() | Paint.STRIKE_THRU_TEXT_FLAG); tp.setColor(pal.muted); }
                    else if (late) { tp.setColor(redTitle); }
                    c.drawText(ellipsize(t.optString("title", "Personal"), tp, contentW - bw - 82 * s), pad + 56 * s, ry, tp);
                    Paint sp = new Paint(pRowSub);
                    if (late) sp.setColor(redSub);
                    c.drawText(ellipsize("Personal · " + (late ? "Overdue · Mark done" : (!dueTime.isEmpty() ? "Ends " + dueTime : t.optString("priority", "Normal"))), sp, contentW - 82 * s), pad + 56 * s, ry + 22 * s, sp);
                    ry += 54 * s;
                }
                y += card4H + 18 * s;
            }
        }

        // Daily Pulse Footer Card (Focus goal bar + Routine + Next Alarm + Active Windows)
        if (showPulse(context)) {
            float fy = height - 168 * s;
            float fh = 122 * s;
            drawCard(c, pal, pad, fy, contentW, fh, s);
            float pct = Math.min(1f, (float) focusMin / focusGoal);
            c.drawText("FOCUS " + focusMin + "/" + focusGoal + "m (" + Math.round(pct * 100) + "%)  ·  STREAK " + streak + "D",
                    pad + 26 * s, fy + 34 * s, paint(17 * s, pal.amber, true));
            RectF track = new RectF(pad + 26 * s, fy + 48 * s, pad + contentW - 26 * s, fy + 62 * s);
            Paint pTr = new Paint(Paint.ANTI_ALIAS_FLAG); pTr.setColor(pal.barBg);
            c.drawRoundRect(track, 7 * s, 7 * s, pTr);
            if (pct > 0) {
                Paint pFi = new Paint(Paint.ANTI_ALIAS_FLAG); pFi.setColor(pal.lime);
                float fw = Math.max(14 * s, track.width() * pct);
                c.drawRoundRect(new RectF(track.left, track.top, track.left + fw, track.bottom), 7 * s, 7 * s, pFi);
            }
            int totalH = DisciplineHabits.totalCount(context);
            int doneH = DisciplineHabits.doneTodayCount(context, today);
            StudyAlarms.NextAlarm na = StudyAlarms.nextScheduled(context, ZonedDateTime.now());
            String nextAlarm = na == null ? "None" : StudyAlarms.formatTime(na.alarm.optInt("hour", 7), na.alarm.optInt("minute", 0));
            String activeSched = StudySchedules.activeNames(context);
            String line2 = "Routine: " + doneH + "/" + totalH + "  ·  Next alarm: " + nextAlarm
                    + (activeSched.isEmpty() ? "" : "  ·  " + activeSched);
            c.drawText(ellipsize(line2, pRowSub, contentW - 52 * s), pad + 26 * s, fy + 94 * s, pRowSub);
        }
        return bmp;
    }

    private static boolean isTaskOverdue(JSONObject t, LocalDate today, LocalTime nowTime) {
        if (t == null || t.optBoolean("done", false)) return false;
        LocalDate due = parseDate(t.optString("due"));
        if (due == null) return false;
        if (due.isBefore(today)) return true;
        if (due.equals(today)) {
            String dt = t.optString("dueTime", "").trim();
            if (dt.length() >= 5 && dt.charAt(2) == ':') {
                try {
                    LocalTime end = LocalTime.parse(dt.substring(0, 5));
                    return !nowTime.isBefore(end);
                } catch (Exception ignored) { }
            }
        }
        return false;
    }

    private static void drawCard(Canvas c, Palette pal, float x, float y, float w, float h, float s) {
        RectF r = new RectF(x, y, x + w, y + h);
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setColor(pal.cardBg);
        c.drawRoundRect(r, 26 * s, 26 * s, fill);
        Paint border = new Paint(Paint.ANTI_ALIAS_FLAG);
        border.setStyle(Paint.Style.STROKE);
        border.setStrokeWidth(2 * s);
        border.setColor(pal.cardBorder);
        c.drawRoundRect(r, 26 * s, 26 * s, border);
    }

    private static void drawKpi(Canvas c, Palette pal, float x, float y, float w, float h,
                                String val, String lbl, float s, int valColor) {
        drawCard(c, pal, x, y, w, h, s);
        float textSize = val.length() > 4 ? 25 * s : 32 * s;
        Paint pVal = paint(textSize, valColor, true);
        pVal.setTextAlign(Paint.Align.CENTER);
        Paint pLbl = paint(15 * s, pal.muted, true);
        pLbl.setTextAlign(Paint.Align.CENTER);
        c.drawText(val, x + w / 2f, y + 48 * s, pVal);
        c.drawText(lbl, x + w / 2f, y + 74 * s, pLbl);
    }

    private static void drawDot(Canvas c, float cx, float cy, float r, int color) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setColor(color);
        c.drawCircle(cx, cy, r, p);
    }

    private static float drawBadge(Canvas c, float right, float top, String text, int color, Paint pText, float s) {
        float tw = pText.measureText(text);
        float bw = tw + 26 * s;
        float bh = 30 * s;
        RectF r = new RectF(right - bw, top, right, top + bh);
        Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
        bg.setColor((color & 0x00ffffff) | 0x33000000);
        c.drawRoundRect(r, 11 * s, 11 * s, bg);
        Paint txt = new Paint(pText);
        txt.setColor(color);
        txt.setTextAlign(Paint.Align.CENTER);
        c.drawText(text, r.centerX(), r.centerY() + 6.5f * s, txt);
        return bw;
    }

    private static Paint paint(float size, int color, boolean bold) {
        Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        p.setTextSize(size);
        p.setColor(color);
        p.setTypeface(Typeface.create(Typeface.SANS_SERIF, bold ? Typeface.BOLD : Typeface.NORMAL));
        return p;
    }

    private static String ellipsize(String text, Paint p, float maxW) {
        if (text == null) return "";
        if (p.measureText(text) <= maxW) return text;
        int n = text.length();
        while (n > 1 && p.measureText(text.substring(0, n) + "…") > maxW) n--;
        return text.substring(0, Math.max(0, n)) + "…";
    }

    private static LocalDate parseDate(String raw) {
        if (raw == null || raw.trim().isEmpty()) return null;
        try { return LocalDate.parse(raw.trim()); } catch (Exception ignored) { return null; }
    }

    // -------------------------------------------------------------------------
    // In-App Auto-Wallpaper Studio Screen
    // -------------------------------------------------------------------------
    static void renderScreen(MainActivity a, LinearLayout p) {
        int ink = 0xff0f172a, muted = 0xff64748b, accent = 0xff4f46e5, soft = 0xffeef2ff;

        LinearLayout hero = a.card(p);
        hero.setBackground(a.gradientRounded(0xff111827, 0xff1e293b, 22));
        hero.addView(a.text("AUTOMATIC SCHEDULE WALLPAPER", 10, 0xffbceb78, true));
        a.spacer(hero, 6);
        hero.addView(a.text("Your pending tasks, exams, timetable & sleep right on your screen.", 18, Color.WHITE, true));
        a.spacer(hero, 4);
        long last = lastAppliedMs(a);
        String res = lastRes(a);
        hero.addView(a.text(last > 0
                ? "Last applied: " + android.text.format.DateFormat.format("EEE d MMM, hh:mm a", last) + (res.isEmpty() ? "" : " · " + res)
                : "Not applied yet — preview and tap Apply Wallpaper below.", 12, 0xffcbd5e1, false));
        String err = lastError(a);
        if (!err.isEmpty()) {
            a.spacer(hero, 6);
            hero.addView(a.text(err, 11, 0xffffb4a3, false));
        }

        a.spacer(hero, 12);
        LinearLayout toggleRow = new LinearLayout(a);
        toggleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView tLabel = a.text("Auto-update (edits, sync & every 3h)", 13, Color.WHITE, true);
        toggleRow.addView(tLabel, new LinearLayout.LayoutParams(0, -2, 1));
        Switch sw = new Switch(a);
        sw.setChecked(isEnabled(a));
        sw.setOnCheckedChangeListener((btn, checked) -> {
            setEnabled(a, checked);
            if (checked) {
                Toast.makeText(a, "Auto-wallpaper enabled — applying now…", Toast.LENGTH_SHORT).show();
                applyAsync(a, (ok, msg, bmp) -> Toast.makeText(a, msg, Toast.LENGTH_SHORT).show());
            }
        });
        toggleRow.addView(sw);
        hero.addView(toggleRow);

        a.spacer(p, 12);
        LinearLayout previewCard = a.card(p);
        previewCard.addView(a.text("Live preview", 16, ink, true));
        a.spacer(previewCard, 8);
        ImageView previewImg = new ImageView(a);
        previewImg.setAdjustViewBounds(true);
        previewImg.setScaleType(ImageView.ScaleType.FIT_CENTER);
        previewImg.setBackground(a.rounded(0xff0b1220, Color.TRANSPARENT, 14));
        previewCard.addView(previewImg, new LinearLayout.LayoutParams(-1, a.dp(380)));

        EXEC.execute(() -> {
            try {
                Bitmap b = renderBitmap(a);
                a.runOnUiThread(() -> previewImg.setImageBitmap(b));
            } catch (Throwable ignored) { }
        });

        a.spacer(previewCard, 10);
        Button applyBtn = a.button("Apply wallpaper to phone now", 0xffbceb78, 0xff111827);
        previewCard.addView(applyBtn);
        applyBtn.setOnClickListener(v -> {
            applyBtn.setEnabled(false); applyBtn.setText("Applying…");
            applyAsync(a, (ok, msg, bmp) -> {
                applyBtn.setEnabled(true); applyBtn.setText("Apply wallpaper to phone now");
                if (bmp != null) previewImg.setImageBitmap(bmp);
                Toast.makeText(a, msg, Toast.LENGTH_LONG).show();
                if (ok) a.refreshWorkspaceKeepingScroll();
            });
        });

        a.spacer(previewCard, 8);
        Button saveBtn = a.button("Save PNG to Pictures/Semestra", SOFT_FALLBACK(soft), ink);
        saveBtn.setTextSize(12);
        previewCard.addView(saveBtn);
        saveBtn.setOnClickListener(v -> saveToGalleryAsync(a, (ok, msg, bmp) ->
                Toast.makeText(a, msg, Toast.LENGTH_LONG).show()));

        a.spacer(p, 12);
        LinearLayout cfg = a.card(p);
        cfg.addView(a.text("Theme (10 styles)", 15, ink, true));
        a.spacer(cfg, 6);
        String[][] themes = {
                {"slate", "Slate"}, {"indigo", "Indigo"}, {"amoled", "AMOLED"}, {"light", "Light"}, {"aurora", "Aurora"},
                {"sunset", "Sunset"}, {"cyber", "Cyber"}, {"forest", "Forest"}, {"ocean", "Ocean"}, {"rose", "Rose"}
        };
        String curTheme = theme(a);
        for (int rowIdx = 0; rowIdx < 2; rowIdx++) {
            LinearLayout thRow = new LinearLayout(a);
            for (int i = rowIdx * 5; i < rowIdx * 5 + 5; i++) {
                String key = themes[i][0], lbl = themes[i][1];
                boolean sel = key.equals(curTheme);
                Button b = a.button(lbl, sel ? accent : soft, sel ? Color.WHITE : ink);
                b.setTextSize(10); b.setPadding(a.dp(2), a.dp(6), a.dp(2), a.dp(6));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, a.dp(34), 1);
                if (i % 5 < 4) lp.setMargins(0, 0, a.dp(4), 0);
                b.setOnClickListener(v -> { setTheme(a, key); if (isEnabled(a)) refreshIfEnabledAsync(a); a.refreshWorkspaceKeepingScroll(); });
                thRow.addView(b, lp);
            }
            cfg.addView(thRow);
            if (rowIdx == 0) a.spacer(cfg, 6);
        }

        a.spacer(cfg, 12);
        cfg.addView(a.text("Apply target", 15, ink, true));
        a.spacer(cfg, 6);
        LinearLayout tgRow = new LinearLayout(a);
        String[][] targets = {{"both", "Both"}, {"lock", "Lock Screen"}, {"home", "Home Screen"}};
        String curTarget = target(a);
        for (int i = 0; i < targets.length; i++) {
            String key = targets[i][0], lbl = targets[i][1];
            boolean sel = key.equals(curTarget);
            Button b = a.button(lbl, sel ? accent : soft, sel ? Color.WHITE : ink);
            b.setTextSize(11); b.setPadding(a.dp(4), a.dp(6), a.dp(4), a.dp(6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, a.dp(36), 1);
            if (i < targets.length - 1) lp.setMargins(0, 0, a.dp(4), 0);
            b.setOnClickListener(v -> { setTarget(a, key); a.refreshWorkspaceKeepingScroll(); });
            tgRow.addView(b, lp);
        }
        cfg.addView(tgRow);

        a.spacer(cfg, 12);
        int curPct = topOffsetPct(a);
        cfg.addView(a.text("Vertical position on screen (" + curPct + "% from top)", 15, ink, true));
        a.spacer(cfg, 6);
        LinearLayout clRow = new LinearLayout(a);
        int[] pcts = {8, 16, 24};
        String[] pLbls = {"Top (8%)", "Mid (16%)", "Lock (24%)"};
        for (int i = 0; i < pcts.length; i++) {
            int val = pcts[i];
            boolean sel = val == curPct;
            Button b = a.button(pLbls[i], sel ? accent : soft, sel ? Color.WHITE : ink);
            b.setTextSize(10); b.setPadding(a.dp(4), a.dp(6), a.dp(4), a.dp(6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, a.dp(36), 1);
            if (i < pcts.length - 1) lp.setMargins(0, 0, a.dp(4), 0);
            b.setOnClickListener(v -> { setTopOffsetPct(a, val); if (isEnabled(a)) refreshIfEnabledAsync(a); a.refreshWorkspaceKeepingScroll(); });
            clRow.addView(b, lp);
        }
        cfg.addView(clRow);
        a.spacer(cfg, 6);
        LinearLayout fineRow = new LinearLayout(a);
        Button upBtn = a.button("▲ Move Higher (-2%)", soft, ink);
        upBtn.setTextSize(11);
        LinearLayout.LayoutParams uLp = new LinearLayout.LayoutParams(0, a.dp(34), 1);
        uLp.setMargins(0, 0, a.dp(4), 0);
        upBtn.setOnClickListener(v -> { setTopOffsetPct(a, curPct - 2); if (isEnabled(a)) refreshIfEnabledAsync(a); a.refreshWorkspaceKeepingScroll(); });
        Button dnBtn = a.button("▼ Move Lower (+2%)", soft, ink);
        dnBtn.setTextSize(11);
        dnBtn.setOnClickListener(v -> { setTopOffsetPct(a, curPct + 2); if (isEnabled(a)) refreshIfEnabledAsync(a); a.refreshWorkspaceKeepingScroll(); });
        fineRow.addView(upBtn, uLp);
        fineRow.addView(dnBtn, new LinearLayout.LayoutParams(0, a.dp(34), 1));
        cfg.addView(fineRow);

        a.spacer(cfg, 12);
        cfg.addView(a.text("Visible sections", 15, ink, true));
        addSecSwitch(a, cfg, "Pending & overdue tasks", KEY_SHOW_PENDING, showPending(a));
        addSecSwitch(a, cfg, "Next exam countdown & future tasks", KEY_SHOW_FUTURE, showFuture(a));
        addSecSwitch(a, cfg, "Today's / tomorrow's timetable", KEY_SHOW_SCHED, showSchedule(a));
        addSecSwitch(a, cfg, "Focus goal, routine & next alarm bar", KEY_SHOW_PULSE, showPulse(a));
    }

    private static int SOFT_FALLBACK(int c) { return c; }

    private static void addSecSwitch(MainActivity a, LinearLayout parent, String label, String key, boolean val) {
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(0, a.dp(4), 0, a.dp(4));
        row.addView(a.text(label, 13, 0xff334155, false), new LinearLayout.LayoutParams(0, -2, 1));
        Switch sw = new Switch(a);
        sw.setChecked(val);
        sw.setOnCheckedChangeListener((btn, checked) -> {
            setSection(a, key, checked);
            if (isEnabled(a)) refreshIfEnabledAsync(a);
            a.refreshWorkspaceKeepingScroll();
        });
        row.addView(sw);
        parent.addView(row);
    }
}
