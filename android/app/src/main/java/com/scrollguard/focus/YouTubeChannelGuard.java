package com.scrollguard.focus;

import android.content.Context;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import org.json.JSONArray;

/**
 * Enforces an optional "productive channels only" allowlist when YouTube (official or ReVanced)
 * is allowed during Study Focus sessions, prompting the user on-screen for unknown channels.
 */
final class YouTubeChannelGuard {
    static final String PREF_PRODUCTIVE_ONLY = "focus_youtube_productive_only";
    static final String PREF_CHANNELS = "focus_youtube_productive_channels_v1";
    static final String PREF_BLOCKED_CHANNELS = "focus_youtube_blocked_channels_v1";

    enum Decision { NONE, ALLOWED, BLOCKED, ASK }

    static final class WatchInspection {
        final Decision decision;
        final String channelLabel;
        final String videoTitle;
        final String lookupKey;

        WatchInspection(Decision decision, String channelLabel, String videoTitle, String lookupKey) {
            this.decision = decision;
            this.channelLabel = channelLabel;
            this.videoTitle = videoTitle;
            this.lookupKey = lookupKey;
        }
    }

    private static final List<String> DEFAULT_CHANNELS = Collections.unmodifiableList(Arrays.asList(
            "Neso Academy",
            "Gate Smashers",
            "Abdul Bari",
            "Jenny's Lectures",
            "Telusko",
            "CodeWithHarry",
            "Kunal Kushwaha",
            "Apna College",
            "Gajendra Purohit",
            "3Blue1Brown",
            "MIT OpenCourseWare",
            "freeCodeCamp",
            "GeeksforGeeks",
            "Take U Forward",
            "KnowledgeGATE"
    ));

    private YouTubeChannelGuard() { }

    static boolean isProductiveOnlyEnabled(Context context) {
        return Prefs.get(context).getBoolean(PREF_PRODUCTIVE_ONLY, false);
    }

    static void setProductiveOnlyEnabled(Context context, boolean enabled) {
        Prefs.get(context).edit().putBoolean(PREF_PRODUCTIVE_ONLY, enabled).apply();
    }

    static List<String> allowedChannels(Context context) {
        String raw = Prefs.get(context).getString(PREF_CHANNELS, "");
        if (raw.isEmpty()) return new ArrayList<>(DEFAULT_CHANNELS);
        return parseList(raw, DEFAULT_CHANNELS);
    }

    static List<String> blockedChannels(Context context) {
        String raw = Prefs.get(context).getString(PREF_BLOCKED_CHANNELS, "[]");
        return parseList(raw, Collections.emptyList());
    }

    private static List<String> parseList(String raw, List<String> fallback) {
        try {
            JSONArray array = new JSONArray(raw);
            List<String> list = new ArrayList<>();
            for (int i = 0; i < array.length(); i++) {
                String value = array.optString(i, "").trim();
                if (!value.isEmpty()) list.add(value);
            }
            return list;
        } catch (Exception ignored) {
            return new ArrayList<>(fallback);
        }
    }

    static void saveChannels(Context context, List<String> channels) {
        saveList(context, PREF_CHANNELS, channels);
    }

    private static void saveList(Context context, String key, List<String> values) {
        JSONArray array = new JSONArray();
        for (String item : values) {
            String trimmed = item == null ? "" : item.trim();
            if (!trimmed.isEmpty()) array.put(trimmed);
        }
        Prefs.get(context).edit().putString(key, array.toString()).apply();
    }

    static boolean addChannel(Context context, String channel) {
        String trimmed = channel == null ? "" : channel.trim();
        if (trimmed.isEmpty()) return false;
        removeFromList(context, PREF_BLOCKED_CHANNELS, trimmed);
        List<String> current = allowedChannels(context);
        String targetNorm = normalize(trimmed);
        for (String existing : current) {
            if (normalize(existing).equals(targetNorm)) return false;
        }
        current.add(0, trimmed);
        saveChannels(context, current);
        return true;
    }

    static void removeChannel(Context context, String channel) {
        removeFromList(context, PREF_CHANNELS, channel);
    }

    static boolean addBlockedChannel(Context context, String channel) {
        String trimmed = channel == null ? "" : channel.trim();
        if (trimmed.isEmpty()) return false;
        List<String> current = blockedChannels(context);
        String targetNorm = normalize(trimmed);
        for (String existing : current) {
            if (normalize(existing).equals(targetNorm)) return false;
        }
        current.add(0, trimmed);
        saveList(context, PREF_BLOCKED_CHANNELS, current);
        return true;
    }

    static void clearBlockedChannels(Context context) {
        Prefs.get(context).edit().remove(PREF_BLOCKED_CHANNELS).apply();
    }

    private static void removeFromList(Context context, String prefKey, String channel) {
        String targetNorm = normalize(channel);
        List<String> current = prefKey.equals(PREF_CHANNELS) ? allowedChannels(context) : blockedChannels(context);
        List<String> updated = new ArrayList<>();
        for (String existing : current) {
            if (!normalize(existing).equals(targetNorm)) updated.add(existing);
        }
        saveList(context, prefKey, updated);
    }

    static void resetDefaults(Context context) {
        Prefs.get(context).edit().remove(PREF_CHANNELS).remove(PREF_BLOCKED_CHANNELS).apply();
    }

    static String normalize(String input) {
        if (input == null) return "";
        return input.toLowerCase(Locale.US)
                .replace("@", "")
                .replaceAll("[^a-z0-9]", "");
    }

    static boolean isChannelAllowed(String visibleText, List<String> channels) {
        return matchesAny(visibleText, channels);
    }

    static boolean isChannelBlocked(String visibleText, List<String> channels) {
        return matchesAny(visibleText, channels);
    }

    private static boolean matchesAny(String visibleText, List<String> channels) {
        if (channels == null || channels.isEmpty()) return false;
        String textNorm = normalize(visibleText);
        if (textNorm.isEmpty()) return false;
        for (String channel : channels) {
            String chNorm = normalize(channel);
            if (!chNorm.isEmpty() && textNorm.contains(chNorm)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Inspects a live YouTube / ReVanced Accessibility tree and decides whether the current
     * watch screen is allowed, blocked, or needs an on-screen productivity prompt.
     */
    static WatchInspection inspectWatchScreen(Context context, AccessibilityNodeInfo root) {
        if (root == null || !isProductiveOnlyEnabled(context)) {
            return new WatchInspection(Decision.NONE, "", "", "");
        }
        ScreenScan scan = new ScreenScan();
        collect(root, scan, 0);
        if (!scan.hasWatchPlayer) {
            return new WatchInspection(Decision.NONE, "", "", "");
        }
        String channelLabel = scan.channelText.trim();
        String videoTitle = scan.videoTitle.trim();
        String candidateText = (channelLabel + " " + videoTitle + " " + scan.metadataText).trim();
        if (candidateText.isEmpty()) {
            return new WatchInspection(Decision.NONE, "", "", "");
        }
        if (isChannelAllowed(candidateText, allowedChannels(context))) {
            return new WatchInspection(Decision.ALLOWED, channelLabel, videoTitle, "");
        }
        if (isChannelBlocked(candidateText, blockedChannels(context))) {
            return new WatchInspection(Decision.BLOCKED, channelLabel, videoTitle, "");
        }
        String displayLabel = !channelLabel.isEmpty() ? channelLabel
                : (!videoTitle.isEmpty() ? videoTitle : "this YouTube channel");
        if (displayLabel.length() > 70) displayLabel = displayLabel.substring(0, 70).trim();
        String key = normalize(!channelLabel.isEmpty() ? channelLabel : displayLabel);
        return new WatchInspection(Decision.ASK, displayLabel, videoTitle, key);
    }

    private static void collect(AccessibilityNodeInfo node, ScreenScan scan, int depth) {
        if (node == null || depth > 15 || scan.visited > 180) return;
        scan.visited++;
        String id = node.getViewIdResourceName();
        String idLower = id == null ? "" : id.toLowerCase(Locale.US);
        CharSequence textCs = node.getText();
        CharSequence descCs = node.getContentDescription();
        String text = textCs == null ? "" : textCs.toString().trim();
        String desc = descCs == null ? "" : descCs.toString().trim();

        if (idLower.contains("watch_player")
                || idLower.contains("player_fragment_container")
                || idLower.contains("next_gen_watch_layout")
                || idLower.contains("video_metadata_layout")
                || idLower.contains("subscribe_button")) {
            scan.hasWatchPlayer = true;
        }
        if (idLower.contains("channel_name")
                || idLower.contains("owner_text")
                || idLower.contains("channel_title")
                || idLower.contains("byline")
                || idLower.contains("channel_handle")) {
            if (!text.isEmpty() && scan.channelText.isEmpty()) scan.channelText = text;
            else if (!desc.isEmpty() && scan.channelText.isEmpty()) scan.channelText = desc;
        } else if (idLower.contains("video_title") || idLower.endsWith(":id/title")) {
            if (!text.isEmpty() && scan.videoTitle.isEmpty()) scan.videoTitle = text;
            else if (!desc.isEmpty() && scan.videoTitle.isEmpty()) scan.videoTitle = desc;
        } else {
            if (!text.isEmpty() && scan.metadataText.length() < 1200) scan.metadataText += " " + text;
            if (!desc.isEmpty() && scan.metadataText.length() < 1200) scan.metadataText += " " + desc;
        }

        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                collect(child, scan, depth + 1);
                if (android.os.Build.VERSION.SDK_INT < 33) child.recycle();
            }
        }
    }

    private static final class ScreenScan {
        int visited;
        boolean hasWatchPlayer;
        String channelText = "";
        String videoTitle = "";
        String metadataText = "";
    }
}
