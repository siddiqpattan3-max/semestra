package com.scrollguard.focus;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.view.View;

/** Small, consistent vector icon family for the native interface. */
final class BrandIcon extends View {
    private final String name;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    public BrandIcon(Context context) { this(context,"logo",0xff6456db); }
    BrandIcon(Context context, String name, int color) {
        super(context); this.name = name; paint.setColor(color);
        paint.setStrokeWidth(1.7f); paint.setStrokeCap(Paint.Cap.ROUND); paint.setStrokeJoin(Paint.Join.ROUND);
        setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
    }
    private void line(Canvas c, float... points) {
        path.reset(); path.moveTo(points[0], points[1]);
        for (int i = 2; i < points.length; i += 2) path.lineTo(points[i], points[i + 1]);
        c.drawPath(path, paint);
    }
    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas); canvas.save();
        float scale = Math.min(getWidth(), getHeight()) / 24f;
        canvas.translate((getWidth() - 24 * scale) / 2f, (getHeight() - 24 * scale) / 2f); canvas.scale(scale, scale);
        paint.setStyle(Paint.Style.STROKE);
        switch (name) {
            case "logo":
                paint.setStrokeWidth(2.6f);
                path.reset();
                path.moveTo(16.6f, 6.8f);
                path.cubicTo(16.6f, 4.9f, 14.5f, 3.8f, 11.9f, 3.8f);
                path.cubicTo(8.3f, 3.8f, 6.2f, 5.7f, 6.2f, 8.2f);
                path.cubicTo(6.2f, 10.6f, 8.3f, 11.6f, 12.0f, 12.0f);
                canvas.drawPath(path, paint);
                paint.setColor(0xffffffff);
                path.reset();
                path.moveTo(7.4f, 17.2f);
                path.cubicTo(7.4f, 19.1f, 9.5f, 20.2f, 12.1f, 20.2f);
                path.cubicTo(15.7f, 20.2f, 17.8f, 18.3f, 17.8f, 15.8f);
                path.cubicTo(17.8f, 13.4f, 15.7f, 12.4f, 12.0f, 12.0f);
                canvas.drawPath(path, paint);
                paint.setStyle(Paint.Style.FILL);
                paint.setColor(0xffd9f99d);
                path.reset();
                path.moveTo(18.6f, 3.0f);
                path.lineTo(19.2f, 4.6f);
                path.lineTo(20.8f, 5.2f);
                path.lineTo(19.2f, 5.8f);
                path.lineTo(18.6f, 7.4f);
                path.lineTo(18.0f, 5.8f);
                path.lineTo(16.4f, 5.2f);
                path.lineTo(18.0f, 4.6f);
                path.close();
                canvas.drawPath(path, paint);
                break;
            case "home":
                line(canvas, 3,10, 12,3, 21,10, 21,21, 15,21, 15,14, 9,14, 9,21, 3,21, 3,10); break;
            case "book": case "study":
                line(canvas, 12,6, 12,21); line(canvas, 12,6, 8,4, 3,4, 3,18, 8,18, 12,21, 16,18, 21,18, 21,4, 16,4, 12,6); break;
            case "tasks":
                canvas.drawRoundRect(5,4,21,21,3,3,paint); line(canvas, 3,8,6,11,11,5); line(canvas, 10,14,17,14); line(canvas,10,18,16,18); break;
            case "settings":
                canvas.drawCircle(12,12,4,paint);
                for (int i=0;i<8;i++) { canvas.save(); canvas.rotate(i*45,12,12); line(canvas,12,2,12,5); canvas.restore(); } canvas.drawCircle(12,12,8,paint); break;
            case "shield":
                line(canvas,12,2,21,6,20,14,17,19,12,22,7,19,4,14,3,6,12,2); line(canvas,8,12,11,15,16,9); break;
            case "calendar":
                canvas.drawRoundRect(3,5,21,21,3,3,paint); line(canvas,3,10,21,10); line(canvas,8,2,8,7); line(canvas,16,2,16,7); line(canvas,8,14,11,14); line(canvas,8,18,16,18); break;
            case "clock": case "focus":
                canvas.drawCircle(12,12,9,paint); line(canvas,12,6,12,12,16,14); break;
            case "spark":
                line(canvas,12,2,15,9,22,12,15,15,12,22,9,15,2,12,9,9,12,2); break;
            case "user":
                canvas.drawCircle(12,8,4,paint); canvas.drawArc(4,14,20,27,180,180,false,paint); break;
            case "community":
                canvas.drawRoundRect(3,4,21,17,4,4,paint); line(canvas,7,17,7,21,12,17); line(canvas,8,9,16,9); line(canvas,8,13,13,13); break;
            case "play":
                line(canvas,9,5,20,12,9,19,9,5); break;
            case "plus":
                line(canvas,12,5,12,19); line(canvas,5,12,19,12); break;
            case "search":
                canvas.drawCircle(10.5f, 10.5f, 6.2f, paint); line(canvas, 15.2f, 15.2f, 20.5f, 20.5f); break;
            case "back":
                line(canvas,14,5,7,12,14,19); break;
            case "check":
                line(canvas,5,12,10,17,20,6); break;
            case "upload":
                line(canvas,12,16,12,3,7,8); line(canvas,12,3,17,8); line(canvas,4,16,4,21,20,21,20,16); break;
            default: line(canvas,5,12,19,12,13,6); line(canvas,19,12,13,18);
        }
        canvas.restore();
    }
}
