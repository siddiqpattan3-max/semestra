package com.scrollguard.focus;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.view.View;

/**
 * Custom-drawn, animated 3-slide hero illustration for the Semestra intro & login screen.
 * Cycles smoothly between Semester Hub, Focus Shield + Strict Alarms, and Cloud PDFs + Classmates.
 */
final class IntroShowcaseView extends View {
    private static final String[] TITLES = {
            "Timetable, Attendance & SGPA",
            "Strict Focus & Wake-Up Alarms",
            "Cloud PDFs & Classmate Sync"
    };
    private static final String[] SUBTITLES = {
            "Live 75% bunk buffer, exam countdowns & CIE targets in one place",
            "Block Reels & Shorts automatically; solve Photo/Math puzzles to wake",
            "Store 10 MB PDFs privately on Tigris & compare study streaks"
    };

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private final Handler handler = new Handler(Looper.getMainLooper());

    private int slide = 0;
    private float pulse = 0f;
    private long tickCount = 0L;
    private OnSlideChangeListener listener;

    interface OnSlideChangeListener {
        void onSlideChanged(int index, String title, String subtitle);
    }

    private final Runnable animator = new Runnable() {
        @Override public void run() {
            tickCount++;
            pulse = (float) ((Math.sin(tickCount * 0.14) + 1.0) * 0.5);
            if (tickCount % 75 == 0) {
                setSlide((slide + 1) % 3);
            } else {
                invalidate();
            }
            handler.postDelayed(this, 50L);
        }
    };

    IntroShowcaseView(Context context) {
        super(context);
        setOnClickListener(v -> setSlide((slide + 1) % 3));
    }

    void setOnSlideChangeListener(OnSlideChangeListener l) {
        this.listener = l;
        if (l != null) l.onSlideChanged(slide, TITLES[slide], SUBTITLES[slide]);
    }

    void setSlide(int index) {
        slide = ((index % 3) + 3) % 3;
        if (listener != null) listener.onSlideChanged(slide, TITLES[slide], SUBTITLES[slide]);
        invalidate();
    }

    int currentSlide() { return slide; }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        handler.removeCallbacks(animator);
        handler.post(animator);
    }

    @Override protected void onDetachedFromWindow() {
        handler.removeCallbacks(animator);
        super.onDetachedFromWindow();
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;
        float d = getResources().getDisplayMetrics().density;

        // Soft glowing backdrop card
        rect.set(0, 0, w, h);
        paint.setShader(new LinearGradient(0, 0, w, h, 0xff162038, 0xff1e1b4b, Shader.TileMode.CLAMP));
        paint.setStyle(Paint.Style.FILL);
        canvas.drawRoundRect(rect, 20 * d, 20 * d, paint);
        paint.setShader(null);

        // Subtle glass border
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(1.2f * d);
        paint.setColor(0x33bceb78);
        canvas.drawRoundRect(rect, 20 * d, 20 * d, paint);

        // Ambient glow orb
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(Color.argb((int) (24 + pulse * 18), 188, 235, 120));
        canvas.drawCircle(w * 0.82f, h * 0.25f, 44 * d + pulse * 6 * d, paint);
        paint.setColor(Color.argb(26, 79, 70, 229));
        canvas.drawCircle(w * 0.16f, h * 0.78f, 38 * d, paint);

        if (slide == 0) drawSemesterSlide(canvas, w, h, d);
        else if (slide == 1) drawShieldAlarmSlide(canvas, w, h, d);
        else drawCloudSlide(canvas, w, h, d);

        // Slide indicator dots at bottom center
        float dotY = h - 12 * d;
        float totalDotsW = 3 * 16 * d;
        float startX = (w - totalDotsW) * 0.5f + 8 * d;
        for (int i = 0; i < 3; i++) {
            boolean active = i == slide;
            paint.setColor(active ? 0xffbceb78 : 0x44ffffff);
            rect.set(startX + i * 16 * d - (active ? 8 * d : 3 * d), dotY - 3 * d,
                    startX + i * 16 * d + (active ? 8 * d : 3 * d), dotY + 3 * d);
            canvas.drawRoundRect(rect, 3 * d, 3 * d, paint);
        }
    }

    private void drawSemesterSlide(Canvas c, float w, float h, float d) {
        // Left: animated Attendance arc
        float cx = w * 0.27f, cy = h * 0.47f, r = 34 * d;
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(7 * d);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(0x28ffffff);
        c.drawCircle(cx, cy, r, paint);
        paint.setColor(0xffbceb78);
        rect.set(cx - r, cy - r, cx + r, cy + r);
        c.drawArc(rect, -90, 306 + pulse * 10, false, paint);

        paint.setStyle(Paint.Style.FILL);
        textPaint.setColor(Color.WHITE);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        textPaint.setTextSize(16 * d);
        c.drawText("88%", cx, cy + 5 * d, textPaint);
        textPaint.setColor(0xff94a3b8);
        textPaint.setTextSize(9 * d);
        c.drawText("ATTENDANCE", cx, cy + 18 * d, textPaint);

        // Right: mini class cards + SGPA pill
        float rx = w * 0.50f, rw = w * 0.42f;
        drawMiniBar(c, rx, h * 0.24f, rw, 22 * d, 0xff273553, "09:00  Java OOP", 0xffbceb78, d);
        drawMiniBar(c, rx, h * 0.44f, rw, 22 * d, 0xff273553, "11:00  OS & Labs", 0xff818cf8, d);
        drawMiniBar(c, rx, h * 0.64f, rw, 22 * d, 0xff223c34, "SGPA  9.10  ★", 0xffbceb78, d);
    }

    private void drawShieldAlarmSlide(Canvas c, float w, float h, float d) {
        float cx = w * 0.27f, cy = h * 0.47f;
        // Pulsing ring
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2.5f * d);
        paint.setColor(Color.argb((int) (90 + pulse * 90), 188, 235, 120));
        c.drawCircle(cx, cy, 34 * d + pulse * 6 * d, paint);

        paint.setStyle(Paint.Style.FILL);
        paint.setColor(0xff23324d);
        c.drawCircle(cx, cy, 29 * d, paint);

        textPaint.setColor(0xffbceb78);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(Typeface.DEFAULT_BOLD);
        textPaint.setTextSize(11 * d);
        c.drawText("SHIELD", cx, cy - 2 * d, textPaint);
        textPaint.setColor(Color.WHITE);
        textPaint.setTextSize(10 * d);
        c.drawText("ACTIVE", cx, cy + 12 * d, textPaint);

        float rx = w * 0.50f, rw = w * 0.42f;
        drawMiniBar(c, rx, h * 0.24f, rw, 22 * d, 0xff3b2330, "06:00  STRICT ALARM", 0xfffca5a5, d);
        drawMiniBar(c, rx, h * 0.44f, rw, 22 * d, 0xff273553, "Photo / Math Puzzle", 0xffbceb78, d);
        drawMiniBar(c, rx, h * 0.64f, rw, 22 * d, 0xff273553, "Reels & Shorts Blocked", 0xff818cf8, d);
    }

    private void drawCloudSlide(Canvas c, float w, float h, float d) {
        // Left: stacked PDF cards
        paint.setStyle(Paint.Style.FILL);
        rect.set(w * 0.13f, h * 0.25f, w * 0.41f, h * 0.72f);
        paint.setColor(0xff312e81);
        c.drawRoundRect(rect, 10 * d, 10 * d, paint);

        rect.set(w * 0.17f, h * 0.21f + pulse * 2 * d, w * 0.45f, h * 0.68f + pulse * 2 * d);
        paint.setColor(0xff4f46e5);
        c.drawRoundRect(rect, 10 * d, 10 * d, paint);

        textPaint.setColor(0xffbceb78);
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTypeface(Typeface.DEFAULT_BOLD);
        textPaint.setTextSize(12 * d);
        c.drawText("PDF", w * 0.31f, h * 0.42f, textPaint);
        textPaint.setColor(Color.WHITE);
        textPaint.setTextSize(9 * d);
        c.drawText("TIGRIS CLOUD", w * 0.31f, h * 0.54f, textPaint);

        // Right: classmate progress bars
        float rx = w * 0.51f, rw = w * 0.41f;
        drawMiniBar(c, rx, h * 0.24f, rw, 22 * d, 0xff223c34, "#1 You · 420m/wk", 0xffbceb78, d);
        drawMiniBar(c, rx, h * 0.44f, rw, 22 * d, 0xff273553, "#2 Class · 380m/wk", 0xffe2e8f0, d);
        drawMiniBar(c, rx, h * 0.64f, rw, 22 * d, 0xff273553, "Supabase Sync ✓", 0xff818cf8, d);
    }

    private void drawMiniBar(Canvas c, float x, float y, float w, float h, int bg, String label, int textColor, float d) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(bg);
        rect.set(x, y, x + w, y + h);
        c.drawRoundRect(rect, 8 * d, 8 * d, paint);
        textPaint.setColor(textColor);
        textPaint.setTextAlign(Paint.Align.LEFT);
        textPaint.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        textPaint.setTextSize(10 * d);
        c.drawText(label, x + 9 * d, y + h * 0.65f, textPaint);
    }
}
