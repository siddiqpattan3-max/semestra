package com.scrollguard.focus;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Signed-app code stays fixed; optional HTTPS data can add narrowly scoped viewer resource IDs. */
final class DetectorRules {
    interface Callback { void complete(boolean ok, String message); }
    private static volatile Set<String> instagram = Collections.emptySet(), youtube = Collections.emptySet(), snapchat = Collections.emptySet();
    private DetectorRules() { }

    static void configure(Context c) {
        try {
            JSONObject root = new JSONObject(Prefs.get(c).getString("detector_rules_json", "{}"));
            JSONObject ids = root.optJSONObject("viewerIds");
            instagram = read(ids, "instagram"); youtube = read(ids, "youtube"); snapchat = read(ids, "snapchat");
        } catch (Exception ignored) { instagram = youtube = snapchat = Collections.emptySet(); }
    }

    static boolean viewerResource(String pkg, String id) {
        Set<String> values = Prefs.INSTAGRAM.equals(pkg) ? instagram : Prefs.isYoutube(pkg) ? youtube : Prefs.SNAPCHAT.equals(pkg) ? snapchat : Collections.emptySet();
        for (String value : values) if (id.equals(value) || id.endsWith(":" + value) || id.endsWith("/" + value)) return true;
        return false;
    }

    static String version(Context c) { return Prefs.get(c).getString("detector_rules_version", "Built-in"); }

    static void sync(Context c, Callback callback) {
        String endpoint = Prefs.get(c).getString("detector_rules_url", "").trim();
        if (!endpoint.startsWith("https://")) { callback.complete(false, "Add an HTTPS detector-rule URL in Settings first."); return; }
        new Thread(() -> {
            boolean ok = false; String message;
            HttpURLConnection connection = null;
            try {
                connection = DohHttps.open(new URL(endpoint)); connection.setConnectTimeout(10_000); connection.setReadTimeout(15_000);
                connection.setRequestProperty("Accept", "application/json");
                if (connection.getResponseCode() != 200) throw new Exception("Server returned " + connection.getResponseCode());
                String raw; try (InputStream in = connection.getInputStream()) { raw = readBody(in, 128_000); }
                JSONObject rules = validate(new JSONObject(raw));
                Prefs.get(c).edit().putString("detector_rules_json", rules.toString())
                        .putString("detector_rules_version", rules.optString("version", "Updated"))
                        .putLong("detector_rules_at", System.currentTimeMillis()).apply();
                configure(c); ok = true; message = "Detector rules updated to " + version(c) + ".";
            } catch (Exception e) { message = e.getMessage() == null ? "Could not update detector rules." : e.getMessage(); }
            finally { if (connection != null) connection.disconnect(); }
            boolean result = ok; String resultMessage = message; new Handler(Looper.getMainLooper()).post(() -> callback.complete(result, resultMessage));
        }, "detector-rule-sync").start();
    }

    private static JSONObject validate(JSONObject root) throws Exception {
        String version = root.optString("version").trim(); JSONObject ids = root.optJSONObject("viewerIds");
        if (version.isEmpty() || version.length() > 40 || ids == null) throw new IllegalArgumentException("Invalid detector-rule file");
        for (String app : new String[]{"instagram", "youtube", "snapchat"}) read(ids, app);
        return root;
    }
    private static Set<String> read(JSONObject ids, String key) throws Exception {
        if (ids == null) return Collections.emptySet(); JSONArray array = ids.optJSONArray(key); if (array == null) return Collections.emptySet();
        if (array.length() > 100) throw new IllegalArgumentException("Too many detector IDs"); Set<String> values = new HashSet<>();
        for (int i = 0; i < array.length(); i++) {
            String value = array.optString(i).trim().toLowerCase(Locale.ROOT);
            if (value.isEmpty() || value.length() > 160 || !value.matches("[a-z0-9_./:-]+")) throw new IllegalArgumentException("Invalid detector ID");
            values.add(value);
        }
        return Collections.unmodifiableSet(values);
    }
    private static String readBody(InputStream input, int max) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream(); byte[] buffer = new byte[8192]; int count;
        while ((count = input.read(buffer)) != -1) { if (out.size() + count > max) throw new Exception("Detector file is too large"); out.write(buffer, 0, count); }
        return out.toString("UTF-8");
    }
}
