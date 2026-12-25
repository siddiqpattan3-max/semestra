package com.scrollguard.focus;

import java.util.Set;
import java.util.Locale;

/** Classifies a viewer from screen geometry and controls, without retaining screen content. */
final class ViewerClassifier {
    private ViewerClassifier() { }

    static boolean isViewer(String pkg, boolean selectedTab, boolean viewerId, boolean title,
                            boolean clickedShort, Set<String> controls, int verticalSpan, int screenHeight) {
        if (viewerId) return true;
        boolean tallStack = screenHeight > 0 && verticalSpan >= screenHeight * 0.15;
        boolean actions = controls.contains("like") && (controls.contains("comment") || controls.contains("share"));
        boolean strongStack = tallStack && controls.size() >= 3 && actions;
        boolean hintedStack = tallStack && controls.size() >= 2 && (title || clickedShort || selectedTab);
        if ("com.snapchat.android".equals(pkg)) {
            // Stories can have a similar action stack; require a Spotlight clue there.
            return (title || clickedShort) && (strongStack || hintedStack);
        }
        return strongStack || hintedStack;
    }

    static boolean viewerResource(String pkg, String id) {
        String value = id.toLowerCase(Locale.ROOT);
        if ("com.instagram.android".equals(pkg)) return value.contains("clips_viewer")
                || value.contains("reel_viewer") || value.contains("reels_viewer");
        if ("com.google.android.youtube".equals(pkg) || "app.revanced.android.youtube".equals(pkg)) return value.contains("reel_watch")
                || value.contains("reel_recycler") || value.contains("reel_player")
                || value.contains("shorts_player") || value.contains("shorts_viewer");
        return value.contains("spotlight") && (value.contains("viewer") || value.contains("player"));
    }

    static String controlFrom(String text, String description, String id) {
        String action = actionLabel(description.toLowerCase(Locale.ROOT));
        if (action == null) action = actionLabel(text.toLowerCase(Locale.ROOT));
        if (action != null) return action;
        String resource = id.toLowerCase(Locale.ROOT);
        if (resource.contains("dislike")) return "extra";
        if (resource.contains("like_button") || resource.contains("button_like") || resource.contains("favorite_button")) return "like";
        if (resource.contains("comment_button") || resource.contains("button_comment") || resource.contains("comments_button")) return "comment";
        if (resource.contains("share_button") || resource.contains("button_share") || resource.contains("button_send")) return "share";
        return null;
    }

    private static String actionLabel(String value) {
        value = value.trim().replaceFirst("^[\\d\\s.,]+[kmb]?\\s*", "");
        if (value.startsWith("dislike") || value.startsWith("remix")) return "extra";
        if (value.startsWith("like") || value.startsWith("unlike") || value.startsWith("favorite") || value.startsWith("favourite")) return "like";
        if (value.startsWith("comment") || value.startsWith("reply") || value.startsWith("view comment")) return "comment";
        if (value.startsWith("share") || value.startsWith("send")) return "share";
        if (value.startsWith("subscribe") || value.startsWith("follow")) return "follow";
        return null;
    }
}
