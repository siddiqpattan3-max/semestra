package com.scrollguard.focus;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Backend client for Campus.Life features inside Semestra:
 * - Clubs, Events & Internships (`campus_clubs_events`)
 * - Student Activities & Rewards XP (`campus_activities`)
 * - Quick Help Requests (`campus_help_requests`)
 */
final class CampusLifeClient {
    private static final ExecutorService IO = Executors.newFixedThreadPool(3);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    interface ListCallback { void onResult(boolean ok, String msg, JSONArray items); }
    interface ActionCallback { void onResult(boolean ok, String msg); }

    private CampusLifeClient() { }

    static void fetchClubsAndEvents(Context context, ListCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            if (token.isEmpty()) { postList(cb, false, "Sign in first.", new JSONArray()); return; }
            try {
                HttpResult res = req(app, "GET", "/rest/v1/campus_clubs_events?select=*&order=created_at.desc&limit=80", token, null, null);
                if (res.code >= 200 && res.code < 300) postList(cb, true, "OK", new JSONArray(res.body.isEmpty() ? "[]" : res.body));
                else postList(cb, false, parseErr(res), new JSONArray());
            } catch (Exception e) {
                postList(cb, false, e.getMessage(), new JSONArray());
            }
        });
    }

    static void createClubOrEvent(Context context, String title, String kind, String college,
                                  String eventDate, String location, String desc, ActionCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String uid = SupabaseClient.userId(app);
            if (token.isEmpty() || uid.isEmpty()) { postAction(cb, false, "Sign in first."); return; }
            try {
                JSONObject row = new JSONObject()
                        .put("title", title.trim())
                        .put("kind", kind)
                        .put("college", college == null || college.isEmpty() ? "VTU" : college)
                        .put("event_date", eventDate == null ? "" : eventDate.trim())
                        .put("location", location == null ? "" : location.trim())
                        .put("description", desc == null ? "" : desc.trim())
                        .put("created_by", uid)
                        .put("members_json", new JSONArray().put(uid));
                HttpResult res = req(app, "POST", "/rest/v1/campus_clubs_events", token, row.toString(), "return=minimal");
                postAction(cb, res.code >= 200 && res.code < 300, res.code >= 200 && res.code < 300 ? "Published!" : parseErr(res));
            } catch (Exception e) {
                postAction(cb, false, e.getMessage());
            }
        });
    }

    static void toggleJoinClubEvent(Context context, String id, JSONArray currentMembers, ActionCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String uid = SupabaseClient.userId(app);
            if (token.isEmpty() || uid.isEmpty()) { postAction(cb, false, "Sign in first."); return; }
            try {
                JSONArray next = new JSONArray();
                boolean joined = false;
                if (currentMembers != null) {
                    for (int i = 0; i < currentMembers.length(); i++) {
                        String m = currentMembers.optString(i);
                        if (uid.equals(m)) joined = true;
                        else next.put(m);
                    }
                }
                if (!joined) next.put(uid);
                String path = "/rest/v1/campus_clubs_events?id=eq." + URLEncoder.encode(id, "UTF-8");
                HttpResult res = req(app, "PATCH", path, token, new JSONObject().put("members_json", next).toString(), "return=minimal");
                postAction(cb, res.code >= 200 && res.code < 300,
                        res.code >= 200 && res.code < 300 ? (joined ? "Left" : "Joined! 🎉") : parseErr(res));
            } catch (Exception e) {
                postAction(cb, false, e.getMessage());
            }
        });
    }

    static void fetchActivities(Context context, ListCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            if (token.isEmpty()) { postList(cb, false, "Sign in first.", new JSONArray()); return; }
            try {
                HttpResult res = req(app, "GET", "/rest/v1/campus_activities?select=*&order=created_at.desc&limit=100", token, null, null);
                if (res.code >= 200 && res.code < 300) postList(cb, true, "OK", new JSONArray(res.body.isEmpty() ? "[]" : res.body));
                else postList(cb, false, parseErr(res), new JSONArray());
            } catch (Exception e) {
                postList(cb, false, e.getMessage(), new JSONArray());
            }
        });
    }

    static void recordActivity(Context context, String title, String category, int points, String note, ActionCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String uid = SupabaseClient.userId(app);
            if (token.isEmpty() || uid.isEmpty()) { postAction(cb, false, "Sign in first."); return; }
            try {
                String uname = CommunityClient.cachedUsername(app);
                JSONObject row = new JSONObject()
                        .put("user_id", uid)
                        .put("username", uname.isEmpty() ? "student" : uname)
                        .put("title", title.trim())
                        .put("category", category)
                        .put("points", Math.max(5, points))
                        .put("note", note == null ? "" : note.trim());
                HttpResult res = req(app, "POST", "/rest/v1/campus_activities", token, row.toString(), "return=minimal");
                postAction(cb, res.code >= 200 && res.code < 300,
                        res.code >= 200 && res.code < 300 ? "Recorded! +" + points + " pts ⭐" : parseErr(res));
            } catch (Exception e) {
                postAction(cb, false, e.getMessage());
            }
        });
    }

    static void submitHelpRequest(Context context, String subject, String message, ActionCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String uid = SupabaseClient.userId(app);
            if (token.isEmpty() || uid.isEmpty()) { postAction(cb, false, "Sign in first."); return; }
            try {
                String uname = CommunityClient.cachedUsername(app);
                JSONObject row = new JSONObject()
                        .put("user_id", uid)
                        .put("username", uname.isEmpty() ? "student" : uname)
                        .put("subject", subject.trim())
                        .put("message", message.trim());
                HttpResult res = req(app, "POST", "/rest/v1/campus_help_requests", token, row.toString(), "return=minimal");
                postAction(cb, res.code >= 200 && res.code < 300,
                        res.code >= 200 && res.code < 300 ? "Quick Help request sent!" : parseErr(res));
            } catch (Exception e) {
                postAction(cb, false, e.getMessage());
            }
        });
    }

    static String memberIdForUser(Context context) {
        String uid = SupabaseClient.userId(context);
        if (uid == null || uid.isEmpty()) return "LOCAL";
        int hash = Math.abs(uid.hashCode());
        return String.format(java.util.Locale.US, "SEM-%06d", hash % 1000000);
    }

    private static final class HttpResult {
        final int code;
        final String body;
        HttpResult(int code, String body) { this.code = code; this.body = body == null ? "" : body; }
    }

    private static HttpResult req(Context app, String method, String path, String token,
                                  String jsonBody, String prefer) throws IOException {
        HttpURLConnection conn = DohHttps.open(new URL(SupabaseClient.projectUrl(app) + path));
        try {
            conn.setRequestMethod(method);
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(18000);
            conn.setRequestProperty("apikey", SupabaseClient.anonKey(app));
            conn.setRequestProperty("Authorization", "Bearer " + token);
            if (prefer != null && !prefer.isEmpty()) conn.setRequestProperty("Prefer", prefer);
            if (jsonBody != null) {
                byte[] bytes = jsonBody.getBytes(StandardCharsets.UTF_8);
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = conn.getOutputStream()) {
                    out.write(bytes);
                    out.flush();
                }
            }
            int code = conn.getResponseCode();
            InputStream s = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            return new HttpResult(code, readUtf8(s));
        } finally {
            conn.disconnect();
        }
    }

    private static String readUtf8(InputStream in) throws IOException {
        if (in == null) return "";
        try (ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static String parseErr(HttpResult res) {
        try {
            JSONObject j = new JSONObject(res.body);
            String m = j.optString("message");
            if (!m.isEmpty()) return m;
        } catch (Exception ignored) { }
        return "Request failed (HTTP " + res.code + ")";
    }

    private static void postList(ListCallback cb, boolean ok, String msg, JSONArray items) {
        if (cb != null) MAIN.post(() -> cb.onResult(ok, msg, items));
    }

    private static void postAction(ActionCallback cb, boolean ok, String msg) {
        if (cb != null) MAIN.post(() -> cb.onResult(ok, msg));
    }
}
