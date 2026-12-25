package com.scrollguard.focus;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** 12-week (84-day) GitHub/YPT-style study consistency heatmap. */
final class StudyHeatmapView extends View {
    private static final int COLS = 12;
    private static final int ROWS = 7;
    private static final int[] PALETTE = {
            0xffe2e8f0, // 0: 0 min
            0xffbbf7d0, // 1: light
            0xff4ade80, // 2: medium
            0xff16a34a, // 3: high
            0xff14532d  // 4: goal+
    };

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF cell = new RectF();
    private int[] days84 = new int[COLS * ROWS];
    private int goal = 180;

    StudyHeatmapView(Context context) {
        super(context);
    }

    void setData(int[] last84DaysMinutes, int dailyGoalMinutes) {
        if (last84DaysMinutes != null && last84DaysMinutes.length == COLS * ROWS) {
            this.days84 = last84DaysMinutes.clone();
        }
        this.goal = Math.max(30, dailyGoalMinutes);
        invalidate();
    }

    static int intensityLevel(int minutes, int dailyGoal) {
        if (minutes <= 0) return 0;
        int g = Math.max(30, dailyGoal);
        if (minutes >= g) return 4;
        if (minutes >= g * 0.6f) return 3;
        if (minutes >= g * 0.25f) return 2;
        return 1;
    }

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 0 || h <= 0) return;

        float gap = Math.max(3f, w * 0.012f);
        float cellW = (w - gap * (COLS - 1)) / COLS;
        float cellH = (h - gap * (ROWS - 1)) / ROWS;
        float size = Math.min(cellW, cellH);
        float totalW = size * COLS + gap * (COLS - 1);
        float startX = (w - totalW) / 2f;
        float radius = Math.max(3f, size * 0.22f);

        for (int c = 0; c < COLS; c++) {
            for (int r = 0; r < ROWS; r++) {
                int idx = c * ROWS + r;
                int mins = idx < days84.length ? days84[idx] : 0;
                paint.setColor(PALETTE[intensityLevel(mins, goal)]);
                float left = startX + c * (size + gap);
                float top = r * (size + gap);
                cell.set(left, top, left + size, top + size);
                canvas.drawRoundRect(cell, radius, radius, paint);
            }
        }
    }
}
