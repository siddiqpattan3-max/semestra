package com.scrollguard.focus;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

/** Lightweight native bar chart for 7-day focus progress and daily goal comparison. */
final class FocusChartView extends View {
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint goalPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF rect = new RectF();
    private int[] values = new int[7];
    private String[] labels = {"", "", "", "", "", "", ""};
    private int goal = 180;

    FocusChartView(Context context) {
        super(context);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        float d = getResources().getDisplayMetrics().density;
        goalPaint.setStyle(Paint.Style.STROKE);
        goalPaint.setStrokeWidth(1.2f * d);
        goalPaint.setColor(0x8847733c);
        goalPaint.setPathEffect(new DashPathEffect(new float[]{5 * d, 4 * d}, 0));
    }

    void setData(int[] dayValues, String[] dayLabels, int dailyGoal) {
        if (dayValues != null && dayValues.length == 7) values = dayValues.clone();
        if (dayLabels != null && dayLabels.length == 7) labels = dayLabels.clone();
        goal = Math.max(1, dailyGoal);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        float d = getResources().getDisplayMetrics().density;
        float w = getWidth(), h = getHeight();
        if (w <= 0 || h <= 0) return;

        float topPad = 20 * d;
        float bottomPad = 24 * d;
        float chartH = Math.max(10 * d, h - topPad - bottomPad);
        int maxVal = Math.max(goal, 30);
        for (int v : values) if (v > maxVal) maxVal = v;

        // Draw dashed goal line
        float goalY = topPad + chartH * (1f - (float) goal / maxVal);
        canvas.drawLine(4 * d, goalY, w - 4 * d, goalY, goalPaint);

        textPaint.setTextAlign(Paint.Align.CENTER);
        float slotW = w / 7f;
        float barW = Math.min(26 * d, slotW * 0.56f);
        float radius = 6 * d;

        for (int i = 0; i < 7; i++) {
            float cx = slotW * i + slotW / 2f;
            int val = Math.max(0, values[i]);
            float barH = val == 0 ? 4 * d : Math.max(6 * d, chartH * ((float) val / maxVal));
            float top = topPad + chartH - barH;
            float bottom = topPad + chartH;
            rect.set(cx - barW / 2f, top, cx + barW / 2f, bottom);

            if (val == 0) barPaint.setColor(0xffe5e9f4);
            else if (val >= goal) barPaint.setColor(0xff4f8a36);
            else barPaint.setColor(0xff5b5bd6);
            canvas.drawRoundRect(rect, radius, radius, barPaint);

            textPaint.setTextSize(10 * d);
            textPaint.setColor(val > 0 ? 0xff1b2132 : 0xff98a2b3);
            canvas.drawText(val + "m", cx, Math.max(11 * d, top - 5 * d), textPaint);

            textPaint.setTextSize(11 * d);
            textPaint.setColor(i == 6 ? 0xff5b5bd6 : 0xff626b7e);
            canvas.drawText(labels[i] == null ? "" : labels[i], cx, h - 6 * d, textPaint);
        }
    }
}
