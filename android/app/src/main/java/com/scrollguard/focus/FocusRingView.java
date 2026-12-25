package com.scrollguard.focus;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;

final class FocusRingView extends View {
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF circle = new RectF();
    private float progress = 1f;
    FocusRingView(Context context) { super(context); setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO); }
    void setProgress(float value) { progress = Math.max(0, Math.min(1, value)); invalidate(); }
    @Override protected void onDraw(Canvas canvas) {
        float stroke = getResources().getDisplayMetrics().density * 5;
        float size = Math.min(getWidth(), getHeight()) - stroke * 4;
        float left = (getWidth() - size) / 2f, top = (getHeight() - size) / 2f;
        circle.set(left,top,left+size,top+size);
        paint.setStyle(Paint.Style.STROKE); paint.setStrokeWidth(stroke); paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setColor(0xff30394d); canvas.drawOval(circle,paint);
        paint.setColor(0xffc6ed8a); canvas.drawArc(circle,-90,360*progress,false,paint);
        paint.setStyle(Paint.Style.FILL); paint.setColor(0xffc6ed8a);
        canvas.drawCircle(getWidth()/2f,top,stroke*1.1f,paint);
    }
}
