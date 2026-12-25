package com.scrollguard.focus;

import java.util.Set;

/** Standalone JVM regression checks: javac -d out ViewerClassifier.java ViewerClassifierTest.java && java -cp out com.scrollguard.focus.ViewerClassifierTest */
public final class ViewerClassifierTest {
    private static void check(String name, boolean actual, boolean expected) {
        if (actual != expected) throw new AssertionError(name + ": expected " + expected + ", got " + actual);
    }

    public static void main(String[] args) {
        Set<String> videoActions = Set.of("like", "comment", "share", "follow");
        String instagram = "com.instagram.android";
        String youtube = "com.google.android.youtube";
        String snapchat = "com.snapchat.android";
        check("Instagram reel opened from home", ViewerClassifier.isViewer(instagram, false, false, false, false, videoActions, 580, 2000), true);
        check("YouTube short opened from home", ViewerClassifier.isViewer(youtube, false, false, false, false, videoActions, 580, 2000), true);
        check("Instagram ordinary horizontal feed actions", ViewerClassifier.isViewer(instagram, false, false, false, false, videoActions, 50, 2000), false);
        check("YouTube ordinary watch screen", ViewerClassifier.isViewer(youtube, false, false, false, false, Set.of("like", "share"), 70, 2000), false);
        check("Shorts tab loading without controls", ViewerClassifier.isViewer(youtube, true, false, true, false, Set.of(), 0, 2000), false);
        check("Instagram opening transient Reels selection", ViewerClassifier.isViewer(instagram, true, false, true, false, Set.of(), 0, 2000), false);
        check("Tab tap alone is not a loaded viewer", ViewerClassifier.isViewer(youtube, true, false, true, true, Set.of(), 0, 2000), false);
        check("Count prefix before action", "like".equals(ViewerClassifier.controlFrom("", "12.5K Likes", "")), true);
        check("Vertical controls plus selected Shorts tab", ViewerClassifier.isViewer(youtube, true, false, true, true, Set.of("like", "share"), 500, 2000), true);
        check("Count-first Like button", "like".equals(ViewerClassifier.controlFrom("12K", "Like this video", "")), true);
        check("Count-first Comments button", "comment".equals(ViewerClassifier.controlFrom("901", "Comments", "")), true);
        check("YouTube native Shorts viewer ID", ViewerClassifier.viewerResource(youtube, "com.google.android.youtube:id/reel_watch_fragment_root"), true);
        check("YouTube home preview progress bar", ViewerClassifier.viewerResource(youtube, "com.google.android.youtube:id/reel_time_bar"), false);
        check("Instagram feed video is not viewer ID", ViewerClassifier.viewerResource(instagram, "com.instagram.android:id/clips_video_container"), false);
        check("Reel viewer ID", ViewerClassifier.isViewer(instagram, false, true, false, false, Set.of(), 0, 2000), true);
        check("Snapchat story actions", ViewerClassifier.isViewer(snapchat, false, false, false, false, videoActions, 580, 2000), false);
        check("Snapchat Spotlight title", ViewerClassifier.isViewer(snapchat, false, false, true, false, videoActions, 580, 2000), true);
        check("Snapchat Spotlight click", ViewerClassifier.isViewer(snapchat, false, false, false, true, videoActions, 580, 2000), true);
        check("Home feed section title only", ViewerClassifier.isViewer(youtube, false, false, true, false, Set.of(), 0, 2000), false);
        System.out.println("19 viewer classification checks passed");
    }
}
