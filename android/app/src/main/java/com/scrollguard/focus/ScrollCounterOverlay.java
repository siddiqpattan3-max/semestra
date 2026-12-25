package com.scrollguard.focus;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.TextView;

/** Non-interactive Accessibility overlay, shown while a counted short-video viewer is visible. */
final class ScrollCounterOverlay {
    private final AccessibilityService service;
    private final WindowManager windows;
    private TextView badge;
    private boolean attached;

    ScrollCounterOverlay(AccessibilityService service) {
        this.service = service;
        this.windows = (WindowManager) service.getSystemService(AccessibilityService.WINDOW_SERVICE);
    }

    void show(String pkg, long today) {
        show(pkg, today, today, 0);
    }

    void show(String pkg, long appToday, long totalToday, int budget) {
        if (windows == null) return;
        if (badge == null) {
            badge = new TextView(service);
            badge.setTextColor(Color.WHITE);
            badge.setTextSize(14);
            badge.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
            badge.setGravity(Gravity.CENTER);
            badge.setPadding(dp(15), dp(10), dp(15), dp(10));
            badge.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            badge.setElevation(dp(4));
        }
        boolean nearBudget = budget > 0 && totalToday >= Math.max(1, (int) Math.ceil(budget * 0.8));
        GradientDrawable background = new GradientDrawable();
        background.setColor(nearBudget ? 0xe68a3418 : 0xe61b2132);
        background.setCornerRadius(dp(18));
        badge.setBackground(background);
        String label = Prefs.INSTAGRAM.equals(pkg) ? "REELS" : Prefs.isYoutube(pkg) ? "SHORTS" : "SPOTLIGHT";
        badge.setText(budget > 0 ? label + " BUDGET  ·  " + totalToday + " / " + budget : label + " SEEN TODAY  ·  " + appToday);
        if (attached) return;
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.END;
        params.x = dp(14);
        params.y = dp(56);
        try { windows.addView(badge, params); attached = true; }
        catch (RuntimeException ignored) { attached = false; }
    }

    void hide() {
        if (!attached) return;
        try { windows.removeViewImmediate(badge); } catch (RuntimeException ignored) { }
        attached = false;
    }

    private int dp(int value) { return (int) (value * service.getResources().getDisplayMetrics().density + 0.5f); }
}
