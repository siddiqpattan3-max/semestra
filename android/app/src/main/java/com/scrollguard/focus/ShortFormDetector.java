package com.scrollguard.focus;

import android.graphics.Rect;
import android.os.Build;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Locale;
import java.util.List;
import java.util.Set;

/** Looks for a full-screen short-video viewer, not merely a card on the home feed. */
final class ShortFormDetector {
    private ShortFormDetector() { }

    static final class ScreenState {
        final boolean viewer;
        final boolean instagramExplore;
        ScreenState(boolean viewer, boolean instagramExplore) { this.viewer = viewer; this.instagramExplore = instagramExplore; }
    }

    static boolean isViewer(AccessibilityNodeInfo root, String pkg, String recentClick, int screenWidth, int screenHeight) {
        return inspect(root, pkg, recentClick, screenWidth, screenHeight).viewer;
    }

    static ScreenState inspect(AccessibilityNodeInfo root, String pkg, String recentClick, int screenWidth, int screenHeight) {
        if (root == null || Prefs.key(pkg).isEmpty()) return new ScreenState(false, false);
        String word = Prefs.INSTAGRAM.equals(pkg) ? "reel" : Prefs.isYoutube(pkg) ? "short" : "spotlight";
        boolean selectedTab = false, viewerId = false, title = false;
        boolean selectedSearch = false, searchHeader = false, exploreGrid = false;
        Set<String> rightControls = new HashSet<>();
        ArrayDeque<AccessibilityNodeInfo> nodes = new ArrayDeque<>(); nodes.add(root);
        Rect screen = new Rect(); root.getBoundsInScreen(screen);
        int fullHeight = Math.max(screen.height(), screenHeight);
        Rect bounds = new Rect();
        int firstControlY = Integer.MAX_VALUE, lastControlY = 0;
        int visited = 0;
        while (!nodes.isEmpty() && visited++ < 1000) {
            AccessibilityNodeInfo node = nodes.removeFirst();
            String label = label(node);
            String id = node.getViewIdResourceName() == null ? "" : node.getViewIdResourceName().toLowerCase(Locale.ROOT);
            node.getBoundsInScreen(bounds);
            String text = node.getText() == null ? "" : node.getText().toString().toLowerCase(Locale.ROOT);
            String description = node.getContentDescription() == null ? "" : node.getContentDescription().toString().toLowerCase(Locale.ROOT);
            boolean visible = node.isVisibleToUser() && bounds.width() > 0 && bounds.height() > 0;
            if (visible && Prefs.INSTAGRAM.equals(pkg)) {
                boolean searchTab = id.endsWith(":id/search_tab") || id.endsWith(":id/explore_tab")
                        || id.endsWith(":id/tab_search") || id.endsWith(":id/search_and_explore_tab")
                        || matchesWord(label, "search") || matchesWord(label, "explore");
                boolean describedSelected = label.contains("selected") && !label.contains("not selected")
                        && !label.contains("unselected") && !label.contains("deselected");
                if (searchTab && (node.isSelected() || describedSelected) && bounds.centerY() > fullHeight * 0.60) selectedSearch = true;
                if (id.contains("search_bar") || id.contains("search_edit_text")) searchHeader = true;
                if (id.contains("explore_grid") || id.contains("explore_feed") || id.contains("search_results")) exploreGrid = true;
            }
            if (visible && matchesWord(label, word) && node.isSelected() && bounds.centerY() > fullHeight * 0.75) selectedTab = true;
            if (visible && (text.equals(word) || text.equals(word + "s") || description.equals(word) || description.equals(word + "s"))) title = true;
            if (visible && (ViewerClassifier.viewerResource(pkg, id) || DetectorRules.viewerResource(pkg, id))) {
                if (bounds.width() >= screenWidth * 0.60 && bounds.height() >= fullHeight * 0.55) viewerId = true;
            }
            if (visible && screenWidth > 0) {
                if (bounds.width() > 0 && bounds.centerX() > screenWidth * 0.67 && bounds.width() < screenWidth * 0.32) {
                    String control = ViewerClassifier.controlFrom(text, description, id);
                    if (control != null) {
                        rightControls.add(control);
                        firstControlY = Math.min(firstControlY, bounds.centerY());
                        lastControlY = Math.max(lastControlY, bounds.centerY());
                    }
                }
            }
            for (int i = 0; i < node.getChildCount(); i++) {
                AccessibilityNodeInfo child = node.getChild(i);
                if (child != null) nodes.add(child);
            }
            if (node != root && Build.VERSION.SDK_INT < 33) node.recycle();
        }
        while (!nodes.isEmpty()) {
            AccessibilityNodeInfo node = nodes.removeFirst();
            if (Build.VERSION.SDK_INT < 33) node.recycle();
        }
        boolean intent = matchesWord(recentClick, word);
        int span = firstControlY == Integer.MAX_VALUE ? 0 : lastControlY - firstControlY;
        boolean viewer = ViewerClassifier.isViewer(pkg, selectedTab, viewerId, title, intent,
                rightControls, span, fullHeight);
        return new ScreenState(viewer, selectedSearch || (searchHeader && exploreGrid));
    }

    /** Exclude comment lists and small controls; only a large vertical video pager can count. */
    static boolean isViewerScroll(AccessibilityEvent event, String pkg, int width, int height, int minimumDelta) {
        if (event.getEventType() != AccessibilityEvent.TYPE_VIEW_SCROLLED || Prefs.key(pkg).isEmpty()) return false;
        AccessibilityNodeInfo source = event.getSource();
        if (source == null) return false;
        try {
            String id = source.getViewIdResourceName() == null ? "" : source.getViewIdResourceName().toLowerCase(Locale.ROOT);
            String klass = source.getClassName() == null ? "" : source.getClassName().toString().toLowerCase(Locale.ROOT);
            if (id.contains("comment") || id.contains("reply") || id.contains("caption")
                    || id.contains("time_bar") || id.contains("timeline") || id.contains("progress") || id.contains("seek")) return false;
            Rect bounds = new Rect(); source.getBoundsInScreen(bounds);
            boolean fullPager = width > 0 && height > 0 && bounds.width() >= width * 0.55 && bounds.height() >= height * 0.45;
            boolean videoPager = id.contains("reel") || id.contains("clips_viewer") || id.contains("shorts")
                    || id.contains("spotlight") || klass.contains("viewpager")
                    || (klass.contains("recyclerview") && bounds.height() >= height * 0.70);
            int deltaY = Build.VERSION.SDK_INT >= 28 ? event.getScrollDeltaY() : 0;
            int deltaX = Build.VERSION.SDK_INT >= 28 ? event.getScrollDeltaX() : 0;
            if (Math.abs(deltaX) >= minimumDelta && Math.abs(deltaX) > Math.abs(deltaY)) return false;
            if (event.getMaxScrollX() > 0 && event.getMaxScrollY() <= 0 && deltaY == 0) return false;
            boolean moved = Math.abs(deltaY) >= minimumDelta || (event.getFromIndex() >= 0 && event.getToIndex() >= 0)
                    || (event.getMaxScrollY() > 0 && event.getScrollY() > 0);
            return fullPager && videoPager && moved;
        } finally {
            if (Build.VERSION.SDK_INT < 33) source.recycle();
        }
    }

    /** A selected Instagram Reels tab should return to the feed, not leave Instagram. */
    static boolean openInstagramFeed(AccessibilityNodeInfo root, String pkg) {
        if (!Prefs.INSTAGRAM.equals(pkg)) return false;
        List<AccessibilityNodeInfo> reels = root.findAccessibilityNodeInfosByViewId(pkg + ":id/clips_tab");
        List<AccessibilityNodeInfo> feeds = root.findAccessibilityNodeInfosByViewId(pkg + ":id/feed_tab");
        boolean onReelsTab = false;
        try {
            for (AccessibilityNodeInfo tab : reels) if (tab.isSelected()) onReelsTab = true;
            if (!onReelsTab) return false;
            for (AccessibilityNodeInfo feed : feeds) {
                if (feed.isSelected()) continue;
                if (feed.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
                AccessibilityNodeInfo parent = feed.getParent();
                try {
                    if (parent != null && parent.performAction(AccessibilityNodeInfo.ACTION_CLICK)) return true;
                } finally {
                    if (parent != null && Build.VERSION.SDK_INT < 33) parent.recycle();
                }
            }
            return false;
        } finally {
            if (Build.VERSION.SDK_INT < 33) {
                for (AccessibilityNodeInfo tab : reels) tab.recycle();
                for (AccessibilityNodeInfo tab : feeds) tab.recycle();
            }
        }
    }

    static String clickHint(AccessibilityNodeInfo source) {
        StringBuilder hint = new StringBuilder();
        AccessibilityNodeInfo node = source;
        for (int i = 0; i < 3 && node != null; i++) {
            hint.append(' ').append(label(node));
            if (node.getViewIdResourceName() != null) hint.append(' ').append(node.getViewIdResourceName());
            AccessibilityNodeInfo parent = node.getParent();
            if (node != source && Build.VERSION.SDK_INT < 33) node.recycle();
            node = parent;
        }
        if (node != null && node != source && Build.VERSION.SDK_INT < 33) node.recycle();
        return hint.toString().toLowerCase(Locale.ROOT);
    }

    static boolean matchesWord(String label, String word) {
        if (label == null) return false;
        String value = label.toLowerCase(Locale.ROOT);
        for (int at = value.indexOf(word); at >= 0; at = value.indexOf(word, at + 1)) {
            boolean before = at == 0 || !Character.isLetter(value.charAt(at - 1));
            int after = at + word.length();
            if (after < value.length() && value.charAt(after) == 's') after++;
            if (before && (after == value.length() || !Character.isLetter(value.charAt(after)))) return true;
        }
        return false;
    }

    private static String label(AccessibilityNodeInfo node) {
        String text = node.getText() == null ? "" : node.getText().toString();
        String description = node.getContentDescription() == null ? "" : node.getContentDescription().toString();
        return (text + " " + description).trim().toLowerCase(Locale.ROOT);
    }

}
