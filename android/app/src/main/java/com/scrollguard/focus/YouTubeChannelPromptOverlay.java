package com.scrollguard.focus;

import android.accessibilityservice.AccessibilityService;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Interactive Accessibility overlay displayed on YouTube / ReVanced when watching an uncategorized
 * channel during Study Focus, letting the user mark it productive or block it without interrupting
 * network playback or kicking them to Home prematurely.
 */
final class YouTubeChannelPromptOverlay {
    private final AccessibilityService service;
    private final WindowManager windows;
    private LinearLayout root;
    private TextView channelText;
    private Button allowBtn;
    private Button blockBtn;
    private Button laterBtn;
    private boolean attached;
    private String currentKey = "";

    YouTubeChannelPromptOverlay(AccessibilityService service) {
        this.service = service;
        this.windows = (WindowManager) service.getSystemService(AccessibilityService.WINDOW_SERVICE);
    }

    void show(String key, String label, Runnable onAllow, Runnable onBlock, Runnable onDismiss) {
        if (windows == null) return;
        if (attached && key.equals(currentKey)) return;
        currentKey = key;
        if (root == null) {
            root = new LinearLayout(service);
            root.setOrientation(LinearLayout.VERTICAL);
            root.setPadding(dp(16), dp(14), dp(16), dp(14));
            GradientDrawable bg = new GradientDrawable();
            bg.setColor(0xf2161c28);
            bg.setCornerRadius(dp(18));
            bg.setStroke(dp(1), 0xff3b4761);
            root.setBackground(bg);
            root.setElevation(dp(8));

            TextView title = new TextView(service);
            title.setText("Study Focus · Is this channel productive?");
            title.setTextColor(Color.WHITE);
            title.setTextSize(15);
            title.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            root.addView(title);

            channelText = new TextView(service);
            channelText.setTextColor(0xffcfd8ea);
            channelText.setTextSize(13);
            channelText.setPadding(0, dp(4), 0, dp(12));
            root.addView(channelText);

            LinearLayout actions = new LinearLayout(service);
            actions.setOrientation(LinearLayout.HORIZONTAL);
            allowBtn = styledButton("Yes, save & allow", 0xff2b6e4f);
            blockBtn = styledButton("No, block", 0xff8a3418);
            laterBtn = styledButton("Later", 0xff30394d);

            actions.addView(allowBtn, new LinearLayout.LayoutParams(0, dp(40), 1.5f));
            actions.addView(new View(service), new LinearLayout.LayoutParams(dp(6), 1));
            actions.addView(blockBtn, new LinearLayout.LayoutParams(0, dp(40), 1f));
            actions.addView(new View(service), new LinearLayout.LayoutParams(dp(6), 1));
            actions.addView(laterBtn, new LinearLayout.LayoutParams(0, dp(40), 0.8f));
            root.addView(actions);
        }

        channelText.setText(label);
        allowBtn.setOnClickListener(v -> { hide(); onAllow.run(); });
        blockBtn.setOnClickListener(v -> { hide(); onBlock.run(); });
        laterBtn.setOnClickListener(v -> { hide(); onDismiss.run(); });

        if (attached) return;
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        params.x = dp(12);
        params.y = dp(48);
        try {
            windows.addView(root, params);
            attached = true;
        } catch (RuntimeException ignored) {
            attached = false;
        }
    }

    void hide() {
        currentKey = "";
        if (!attached) return;
        try {
            windows.removeViewImmediate(root);
        } catch (RuntimeException ignored) { }
        attached = false;
    }

    private Button styledButton(String text, int color) {
        Button btn = new Button(service);
        btn.setText(text);
        btn.setAllCaps(false);
        btn.setTextColor(Color.WHITE);
        btn.setTextSize(12);
        btn.setPadding(dp(8), dp(4), dp(8), dp(4));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(color);
        bg.setCornerRadius(dp(10));
        btn.setBackground(bg);
        return btn;
    }

    private int dp(int value) {
        return (int) (value * service.getResources().getDisplayMetrics().density + 0.5f);
    }
}
