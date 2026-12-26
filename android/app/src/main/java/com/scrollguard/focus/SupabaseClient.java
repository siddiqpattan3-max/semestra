package com.scrollguard.focus;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Lightweight, zero-dependency Supabase REST client (Auth, Profiles, Cloud Sync, Private Storage).
 * Uses only the publishable anon key on the client; Row Level Security protects all user data.
 */
final class SupabaseClient {
    static final String DEFAULT_URL = "https://mhoevzdipytoclepbiss.supabase.co";
    static final String DEFAULT_ANON_KEY = "sb_publishable_Tuvu5bbCklSLeETv1-4bCw_Rt3ZvF1c";
    static final String STORAGE_BUCKET = "semestra-files";

    private static final String KEY_URL = "supabase_url_v1";
    private static final String KEY_ANON_KEY = "supabase_anon_key_v1";
    private static final String KEY_ACCESS_TOKEN = "supabase_access_token_v1";
    private static final String KEY_REFRESH_TOKEN = "supabase_refresh_token_v1";
    private static final String KEY_USER_ID = "supabase_user_id_v1";
    private static final String KEY_USER_EMAIL = "supabase_user_email_v1";
    private static final String KEY_USER_NAME = "supabase_user_name_v1";
    private static final String KEY_USER_PHONE = "supabase_user_phone_v1";
    private static final String KEY_USER_SECTION = "supabase_user_section_v1";
    private static final String KEY_SHARE_PROGRESS = "supabase_share_progress_v1";
    private static final String KEY_EXPIRES_AT = "supabase_expires_at_v1";
    private static final String KEY_LAST_SYNC = "supabase_last_sync_v1";
    private static final String KEY_CLOUD_UPDATED_AT = "supabase_cloud_updated_at_v1";
    private static final String KEY_PENDING_PROFILE = "supabase_pending_profile_v1";

    private static final int CONNECT_TIMEOUT_MS = 12_000;
    private static final int READ_TIMEOUT_MS = 20_000;
    private static volatile long lastSilentSyncAttempt = 0L;
    private static volatile long lastSilentPullCheck = 0L;
    static volatile boolean isRestoringFromCloud = false;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    interface Callback {
        void onResult(boolean ok, String message, JSONObject data);
    }

    interface ListCallback {
        void onResult(boolean ok, String message, JSONArray items);
    }

    private static final class HttpResult {
        final int code;
        final String body;
        HttpResult(int code, String body) {
            this.code = code;
            this.body = body == null ? "" : body;
        }
    }

    private SupabaseClient() { }

    static String projectUrl(Context context) {
        String saved = Prefs.get(context).getString(KEY_URL, DEFAULT_URL);
        String clean = normalizeUrl(saved);
        if (clean.isEmpty() || clean.contains("mhoevzdipytoclebpiss")) return DEFAULT_URL;
        return clean;
    }

    static String normalizeUrl(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        while (s.endsWith("/")) s = s.substring(0, s.length() - 1);
        return s;
    }

    static void setProjectConfig(Context context, String url, String anonKey) {
        String cleanUrl = normalizeUrl(url);
        if (cleanUrl.isEmpty()) cleanUrl = DEFAULT_URL;
        String cleanKey = anonKey == null ? "" : anonKey.trim();
        Prefs.get(context).edit()
                .putString(KEY_URL, cleanUrl)
                .putString(KEY_ANON_KEY, cleanKey)
                .apply();
    }

    static String anonKey(Context context) {
        String saved = Prefs.get(context).getString(KEY_ANON_KEY, "");
        return saved.isEmpty() ? DEFAULT_ANON_KEY : saved;
    }

    static boolean isConfigured(Context context) {
        String url = projectUrl(context);
        return url.startsWith("https://") && !anonKey(context).isEmpty();
    }

    static boolean isSignedIn(Context context) {
        SharedPreferences p = Prefs.get(context);
        return !p.getString(KEY_ACCESS_TOKEN, "").isEmpty()
                && !p.getString(KEY_USER_ID, "").isEmpty();
    }

    static String userId(Context context) { return Prefs.get(context).getString(KEY_USER_ID, ""); }
    static String userEmail(Context context) { return Prefs.get(context).getString(KEY_USER_EMAIL, ""); }
    static String userName(Context context) { return Prefs.get(context).getString(KEY_USER_NAME, ""); }
    static String userPhone(Context context) { return Prefs.get(context).getString(KEY_USER_PHONE, ""); }
    static String userSection(Context context) { return Prefs.get(context).getString(KEY_USER_SECTION, ""); }
    static boolean shareProgress(Context context) { return Prefs.get(context).getBoolean(KEY_SHARE_PROGRESS, true); }
    static long lastSyncAt(Context context) { return Prefs.get(context).getLong(KEY_LAST_SYNC, 0L); }

    static String safeStorageName(String raw) {
        String s = raw == null ? "file" : raw.trim().toLowerCase(Locale.ROOT);
        s = s.replaceAll("[^a-z0-9._-]", "_");
        if (s.isEmpty() || s.startsWith(".")) s = "file_" + UUID.randomUUID().toString().substring(0, 6);
        if (s.length() > 80) s = s.substring(s.length() - 80);
        return s;
    }

    static void clearSession(Context context) {
        Prefs.get(context).edit()
                .remove(KEY_ACCESS_TOKEN)
                .remove(KEY_REFRESH_TOKEN)
                .remove(KEY_USER_ID)
                .remove(KEY_USER_EMAIL)
                .remove(KEY_USER_NAME)
                .remove(KEY_EXPIRES_AT)
                .apply();
    }

    private static void saveSession(Context context, JSONObject authJson, String fallbackName) {
        String access = authJson.optString("access_token", "");
        String refresh = authJson.optString("refresh_token", "");
        long expiresIn = authJson.optLong("expires_in", 3600L);
        JSONObject user = authJson.optJSONObject("user");
        String uid = user != null ? user.optString("id", "") : "";
        String email = user != null ? user.optString("email", "") : "";
        String fullName = fallbackName == null ? "" : fallbackName.trim();
        if (user != null) {
            JSONObject meta = user.optJSONObject("user_metadata");
            if (meta != null && !meta.optString("full_name", "").isEmpty()) {
                fullName = meta.optString("full_name", fullName);
            }
        }
        Prefs.get(context).edit()
                .putString(KEY_ACCESS_TOKEN, access)
                .putString(KEY_REFRESH_TOKEN, refresh)
                .putString(KEY_USER_ID, uid)
                .putString(KEY_USER_EMAIL, email)
                .putString(KEY_USER_NAME, fullName)
                .putLong(KEY_EXPIRES_AT, System.currentTimeMillis() + expiresIn * 1000L)
                .apply();
    }

    // -------------------------------------------------------------------------
    // AUTH (Email + Password, Detailed Registration, OTP, Verify, Resend, Reset)
    // -------------------------------------------------------------------------

    static void savePendingRegistrationProfile(Context context, String fullName, String phone, String usn,
                                               String college, String stream, int semester, String section,
                                               boolean shareProgress) {
        try {
            JSONObject obj = new JSONObject()
                    .put("full_name", fullName == null ? "" : fullName.trim())
                    .put("phone", phone == null ? "" : phone.trim())
                    .put("usn", usn == null ? "" : usn.trim().toUpperCase(Locale.ROOT))
                    .put("college", college == null ? "" : college.trim())
                    .put("stream", stream == null ? "" : stream.trim())
                    .put("semester", Math.max(1, Math.min(8, semester)))
                    .put("section", section == null ? "" : section.trim().toUpperCase(Locale.ROOT))
                    .put("share_progress", shareProgress);
            Prefs.get(context).edit()
                    .putString(KEY_PENDING_PROFILE, obj.toString())
                    .putString(KEY_USER_NAME, obj.optString("full_name"))
                    .putString(KEY_USER_PHONE, obj.optString("phone"))
                    .putString(KEY_USER_SECTION, obj.optString("section"))
                    .putBoolean(KEY_SHARE_PROGRESS, shareProgress)
                    .apply();
        } catch (JSONException ignored) { }
    }

    static JSONObject pendingRegistrationProfile(Context context) {
        try {
            String raw = Prefs.get(context).getString(KEY_PENDING_PROFILE, "");
            return raw.isEmpty() ? null : new JSONObject(raw);
        } catch (JSONException ignored) {
            return null;
        }
    }

    private static void flushPendingProfileSync(Context app, String token) {
        JSONObject pending = pendingRegistrationProfile(app);
        if (pending == null || token.isEmpty()) return;
        try {
            JSONObject row = new JSONObject()
                    .put("id", userId(app))
                    .put("email", userEmail(app))
                    .put("full_name", pending.optString("full_name"))
                    .put("phone", pending.optString("phone"))
                    .put("usn", pending.optString("usn"))
                    .put("college", pending.optString("college"))
                    .put("stream", pending.optString("stream"))
                    .put("semester", pending.optInt("semester", 3))
                    .put("section", pending.optString("section"))
                    .put("daily_focus_goal", Prefs.get(app).getInt("daily_focus_goal", 180))
                    .put("share_progress", pending.optBoolean("share_progress", true));
            HttpResult res = request(app, "POST", "/rest/v1/profiles?on_conflict=id", token,
                    row.toString().getBytes(StandardCharsets.UTF_8), "application/json",
                    "resolution=merge-duplicates,return=minimal");
            if (res.code >= 200 && res.code < 300) {
                Prefs.get(app).edit().remove(KEY_PENDING_PROFILE).apply();
                try {
                    JSONObject lb = buildLeaderboardPayload(app);
                    request(app, "POST", "/rest/v1/study_leaderboard?on_conflict=user_id", token,
                            lb.toString().getBytes(StandardCharsets.UTF_8), "application/json",
                            "resolution=merge-duplicates,return=minimal");
                } catch (Throwable ignored) { }
            }
        } catch (Throwable ignored) { }
    }

    static void signUp(Context context, String email, String password, String fullName, Callback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            if (!isConfigured(app)) {
                post(cb, false, "Supabase configuration missing.", null);
                return;
            }
            try {
                JSONObject dataObj = new JSONObject().put("full_name", fullName == null ? "" : fullName.trim());
                JSONObject pending = pendingRegistrationProfile(app);
                if (pending != null) {
                    dataObj.put("phone", pending.optString("phone"));
                    dataObj.put("usn", pending.optString("usn"));
                }
                JSONObject payload = new JSONObject()
                        .put("email", email.trim())
                        .put("password", password)
                        .put("data", dataObj);
                HttpResult res = request(app, "POST", "/auth/v1/signup", null,
                        payload.toString().getBytes(StandardCharsets.UTF_8), "application/json", null);
                JSONObject json = parseObject(res.body);
                if (res.code >= 200 && res.code < 300) {
                    if (json.has("access_token") && !json.optString("access_token").isEmpty()) {
                        saveSession(app, json, fullName);
                        flushPendingProfileSync(app, json.optString("access_token"));
                        post(cb, true, "Account created and signed in!", json);
                    } else {
                        post(cb, true, "Verification sent to " + email.trim() + ". Enter the OTP code or click the link in your email.", json);
                    }
                } else {
                    post(cb, false, extractError(res, json), null);
                }
            } catch (Exception e) {
                post(cb, false, friendlyException(e), null);
            }
        });
    }

    static void signIn(Context context, String email, String password, Callback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            if (!isConfigured(app)) {
                post(cb, false, "Supabase configuration missing.", null);
                return;
            }
            try {
                JSONObject payload = new JSONObject()
                        .put("email", email.trim())
                        .put("password", password);
                HttpResult res = request(app, "POST", "/auth/v1/token?grant_type=password", null,
                        payload.toString().getBytes(StandardCharsets.UTF_8), "application/json", null);
                JSONObject json = parseObject(res.body);
                if (res.code >= 200 && res.code < 300 && !json.optString("access_token").isEmpty()) {
                    saveSession(app, json, "");
                    flushPendingProfileSync(app, json.optString("access_token"));
                    post(cb, true, "Signed in successfully!", json);
                } else {
                    post(cb, false, extractError(res, json), json);
                }
            } catch (Exception e) {
                post(cb, false, friendlyException(e), null);
            }
        });
    }

    static void sendEmailOtp(Context context, String email, boolean allowCreateUser, Callback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            try {
                JSONObject payload = new JSONObject()
                        .put("email", email.trim())
                        .put("create_user", allowCreateUser);
                HttpResult res = request(app, "POST", "/auth/v1/otp", null,
                        payload.toString().getBytes(StandardCharsets.UTF_8), "application/json", null);
                JSONObject json = parseObject(res.body);
                if (res.code >= 200 && res.code < 300) {
                    post(cb, true, "OTP / login link sent to " + email.trim() + "!", json);
                } else {
                    post(cb, false, extractError(res, json), json);
                }
            } catch (Exception e) {
                post(cb, false, friendlyException(e), null);
            }
        });
    }

    /** Verifies a 6–8 digit email OTP code (type: "signup" for new account, "email" for OTP login). */
    static void verifyEmailOtp(Context context, String email, String tokenCode, String type, Callback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            try {
                JSONObject payload = new JSONObject()
                        .put("email", email.trim())
                        .put("token", tokenCode.trim())
                        .put("type", type);
                HttpResult res = request(app, "POST", "/auth/v1/verify", null,
                        payload.toString().getBytes(StandardCharsets.UTF_8), "application/json", null);
                JSONObject json = parseObject(res.body);
                if (res.code >= 200 && res.code < 300 && !json.optString("access_token").isEmpty()) {
                    saveSession(app, json, userName(app));
                    flushPendingProfileSync(app, json.optString("access_token"));
                    post(cb, true, "Verified and signed in!", json);
                } else {
                    post(cb, false, extractError(res, json), json);
                }
            } catch (Exception e) {
                post(cb, false, friendlyException(e), null);
            }
        });
    }

    static void resendVerification(Context context, String email, Callback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            try {
                JSONObject payload = new JSONObject()
                        .put("type", "signup")
                        .put("email", email.trim());
                HttpResult res = request(app, "POST", "/auth/v1/resend", null,
                        payload.toString().getBytes(StandardCharsets.UTF_8), "application/json", null);
                JSONObject json = parseObject(res.body);
                if (res.code >= 200 && res.code < 300) {
                    post(cb, true, "Verification email / OTP resent to " + email.trim() + "!", json);
                } else {
                    post(cb, false, extractError(res, json), json);
                }
            } catch (Exception e) {
                post(cb, false, friendlyException(e), null);
            }
        });
    }

    static void sendPasswordReset(Context context, String email, Callback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            try {
                JSONObject payload = new JSONObject().put("email", email.trim());
                HttpResult res = request(app, "POST", "/auth/v1/recover", null,
                        payload.toString().getBytes(StandardCharsets.UTF_8), "application/json", null);
                JSONObject json = parseObject(res.body);
                if (res.code >= 200 && res.code < 300) {
                    post(cb, true, "Password reset email sent to " + email.trim() + "!", json);
                } else {
                    post(cb, false, extractError(res, json), json);
                }
            } catch (Exception e) {
                post(cb, false, friendlyException(e), null);
            }
        });
    }

    static void signOut(Context context, Callback cb) {
        Context app = context.getApplicationContext();
        String token = Prefs.get(app).getString(KEY_ACCESS_TOKEN, "");
        IO.execute(() -> {
            try {
                if (isConfigured(app) && !token.isEmpty()) {
                    request(app, "POST", "/auth/v1/logout", token, null, null, null);
                }
            } catch (Throwable ignored) { }
            clearSession(app);
            post(cb, true, "Signed out.", null);
        });
    }

    static String currentAccessToken(Context context) {
        return ensureFreshToken(context.getApplicationContext());
    }

    private static String ensureFreshToken(Context app) {
        SharedPreferences p = Prefs.get(app);
        String access = p.getString(KEY_ACCESS_TOKEN, "");
        String refresh = p.getString(KEY_REFRESH_TOKEN, "");
        long expiresAt = p.getLong(KEY_EXPIRES_AT, 0L);
        if (access.isEmpty()) return "";
        if (System.currentTimeMillis() + 60_000L < expiresAt) return access;
        if (refresh.isEmpty()) return access;
        try {
            JSONObject body = new JSONObject().put("refresh_token", refresh);
            HttpResult res = request(app, "POST", "/auth/v1/token?grant_type=refresh_token", null,
                    body.toString().getBytes(StandardCharsets.UTF_8), "application/json", null);
            if (res.code >= 200 && res.code < 300) {
                JSONObject json = parseObject(res.body);
                if (!json.optString("access_token").isEmpty()) {
                    saveSession(app, json, userName(app));
                    return json.optString("access_token");
                }
            }
        } catch (Throwable ignored) { }
        return access;
    }

    // -------------------------------------------------------------------------
    // USER PROFILES
    // -------------------------------------------------------------------------

    static void fetchProfile(Context context, Callback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = ensureFreshToken(app);
            if (token.isEmpty()) { post(cb, false, "Sign in first.", null); return; }
            try {
                String uid = URLEncoder.encode(userId(app), "UTF-8");
                HttpResult res = request(app, "GET", "/rest/v1/profiles?id=eq." + uid + "&select=*", token, null, null, null);
                if (res.code >= 200 && res.code < 300) {
                    JSONArray arr = new JSONArray(res.body.isEmpty() ? "[]" : res.body);
                    JSONObject row = arr.length() > 0 ? arr.optJSONObject(0) : new JSONObject();
                    if (row != null && !row.optString("full_name", "").isEmpty()) {
                        Prefs.get(app).edit().putString(KEY_USER_NAME, row.optString("full_name")).apply();
                    }
                    post(cb, true, "Profile loaded.", row);
                } else {
                    post(cb, false, extractError(res, parseObject(res.body)), null);
                }
            } catch (Exception e) {
                post(cb, false, friendlyException(e), null);
            }
        });
    }

    static void upsertProfile(Context context, String fullName, String usn, String college,
                              String stream, int semester, int dailyGoal, Callback cb) {
        upsertProfile(context, fullName, "", usn, college, stream, semester, "", dailyGoal, true, cb);
    }

    static void upsertProfile(Context context, String fullName, String phone, String usn, String college,
                              String stream, int semester, String section, int dailyGoal,
                              boolean shareProgress, Callback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = ensureFreshToken(app);
            if (token.isEmpty()) { post(cb, false, "Sign in first.", null); return; }
            try {
                String cleanName = fullName == null ? "" : fullName.trim();
                String cleanPhone = phone == null ? "" : phone.trim();
                String cleanUsn = usn == null ? "" : usn.trim().toUpperCase(Locale.ROOT);
                String cleanCollege = college == null ? "" : college.trim();
                String cleanStream = stream == null ? "" : stream.trim();
                String cleanSection = section == null ? "" : section.trim().toUpperCase(Locale.ROOT);
                int clampedSem = Math.max(1, Math.min(8, semester));
                int clampedGoal = Math.max(15, Math.min(600, dailyGoal));

                JSONObject row = new JSONObject()
                        .put("id", userId(app))
                        .put("email", userEmail(app))
                        .put("full_name", cleanName)
                        .put("phone", cleanPhone)
                        .put("usn", cleanUsn)
                        .put("college", cleanCollege)
                        .put("stream", cleanStream)
                        .put("semester", clampedSem)
                        .put("section", cleanSection)
                        .put("daily_focus_goal", clampedGoal)
                        .put("share_progress", shareProgress);
                HttpResult res = request(app, "POST", "/rest/v1/profiles?on_conflict=id", token,
                        row.toString().getBytes(StandardCharsets.UTF_8), "application/json",
                        "resolution=merge-duplicates,return=representation");
                if (res.code >= 200 && res.code < 300) {
                    Prefs.get(app).edit()
                            .putString(KEY_USER_NAME, cleanName)
                            .putString(KEY_USER_PHONE, cleanPhone)
                            .putString(KEY_USER_SECTION, cleanSection)
                            .putBoolean(KEY_SHARE_PROGRESS, shareProgress)
                            .putInt("daily_focus_goal", clampedGoal)
                            .apply();
                    // Best-effort leaderboard update
                    try {
                        JSONObject lb = buildLeaderboardPayload(app);
                        request(app, "POST", "/rest/v1/study_leaderboard?on_conflict=user_id", token,
                                lb.toString().getBytes(StandardCharsets.UTF_8), "application/json",
                                "resolution=merge-duplicates,return=minimal");
                    } catch (Throwable ignored) { }
                    post(cb, true, "Profile & study sharing saved to Supabase!", row);
                } else {
                    post(cb, false, extractError(res, parseObject(res.body)), null);
                }
            } catch (Exception e) {
                post(cb, false, friendlyException(e), null);
            }
        });
    }

    // -------------------------------------------------------------------------
    // WORKSPACE CLOUD SYNC
    // -------------------------------------------------------------------------

    static JSONObject buildSnapshotPayload(Context context) {
        JSONObject out = new JSONObject();
        try {
            JSONObject focusStats = new JSONObject()
                    .put("dailyMinutes", FocusEngine.dailyMinutes(context))
                    .put("weeklyMinutes", FocusEngine.weeklyMinutes(context))
                    .put("totalMinutes", FocusEngine.totalMinutes(context))
                    .put("streakDays", FocusEngine.streakDays(context))
                    .put("longestStreakDays", FocusEngine.longestStreakDays(context))
                    .put("completedSessions", FocusEngine.completedSessions(context))
                    .put("dailyGoal", Prefs.get(context).getInt("daily_focus_goal", 180))
                    .put("history", FocusEngine.dailyHistoryMap(context))
                    .put("parkingLot", FocusEngine.parkingLot(context));
            JSONArray deletedArr;
            try { deletedArr = new JSONArray(Prefs.get(context).getString("sync_deleted_ids_v1", "[]")); }
            catch (Exception ignored) { deletedArr = new JSONArray(); }
            JSONObject profilePrefs = new JSONObject()
                    .put("college", StudyCatalog.institutionName(context))
                    .put("stream", Prefs.get(context).getString("study_stream", ""))
                    .put("semester", Prefs.get(context).getInt("study_semester", 3))
                    .put("section", userSection(context))
                    .put("phone", userPhone(context))
                    .put("share_progress", shareProgress(context))
                    .put("timetable", EngineeringPlanner.timetable(context))
                    .put("sleep_active_start_ms", SleepTracker.activeStartMs(context))
                    .put("sleep_sessions", SleepTracker.allSessions(context))
                    .put("routine_notes", SleepTracker.allNotes(context))
                    .put("alarm_history", AlarmHistory.recent(context, 40))
                    .put("deleted_ids", deletedArr);

            out.put("user_id", userId(context))
                    .put("tasks_json", WorkspaceData.tasks(context))
                    .put("cards_json", WorkspaceData.read(context, "cards"))
                    .put("alarms_json", new JSONArray(Prefs.get(context).getString(StudyAlarms.KEY, "[]")))
                    .put("habits_json", DisciplineHabits.all(context))
                    .put("gpa_subjects_json", GpaCalculator.subjects(context))
                    .put("gpa_prior_json", GpaCalculator.prior(context))
                    .put("attendance_json", AttendancePortal.snapshot(context))
                    .put("results_json", ResultsPortal.snapshot(context))
                    .put("schedules_json", StudySchedules.all(context))
                    .put("holidays_json", WorkspaceData.read(context, "holidays"))
                    .put("focus_stats_json", focusStats)
                    .put("profile_prefs_json", profilePrefs);
        } catch (JSONException ignored) { }
        return out;
    }

    static void pushWorkspaceSnapshot(Context context, Callback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = ensureFreshToken(app);
            if (token.isEmpty()) { post(cb, false, "Sign in first.", null); return; }
            try {
                JSONObject payload = buildSnapshotPayload(app);
                HttpResult res = request(app, "POST", "/rest/v1/workspace_snapshots?on_conflict=user_id", token,
                        payload.toString().getBytes(StandardCharsets.UTF_8), "application/json",
                        "resolution=merge-duplicates,return=minimal");
                if (res.code >= 200 && res.code < 300) {
                    Prefs.get(app).edit().putLong(KEY_LAST_SYNC, System.currentTimeMillis()).apply();
                    post(cb, true, "Workspace synced to cloud!", null);
                } else {
                    post(cb, false, extractError(res, parseObject(res.body)), null);
                }
            } catch (Exception e) {
                post(cb, false, friendlyException(e), null);
            }
        });
    }

    private static java.util.Set<String> mergeDeletedIds(Context app, JSONArray cloudDeleted) {
        java.util.LinkedHashSet<String> dead = new java.util.LinkedHashSet<>();
        try {
            JSONArray local = new JSONArray(Prefs.get(app).getString("sync_deleted_ids_v1", "[]"));
            for (int i = 0; i < local.length(); i++) { String id = local.optString(i, ""); if (!id.isEmpty()) dead.add(id); }
        } catch (Exception ignored) { }
        if (cloudDeleted != null) {
            for (int i = 0; i < cloudDeleted.length(); i++) { String id = cloudDeleted.optString(i, ""); if (!id.isEmpty()) dead.add(id); }
        }
        java.util.List<String> list = new java.util.ArrayList<>(dead);
        if (list.size() > 400) list = list.subList(list.size() - 400, list.size());
        JSONArray out = new JSONArray();
        for (String s : list) out.put(s);
        Prefs.get(app).edit().putString("sync_deleted_ids_v1", out.toString()).apply();
        return new java.util.LinkedHashSet<>(list);
    }

    static JSONArray mergeArraysById(JSONArray local, JSONArray cloud, java.util.Set<String> dead) {
        java.util.LinkedHashMap<String, JSONObject> map = new java.util.LinkedHashMap<>();
        java.util.LinkedHashMap<String, JSONObject> noId = new java.util.LinkedHashMap<>();
        if (cloud != null) {
            for (int i = 0; i < cloud.length(); i++) {
                JSONObject o = cloud.optJSONObject(i);
                if (o == null) continue;
                String id = o.optString("id", "");
                if (!id.isEmpty()) { if (!dead.contains(id)) map.put(id, o); }
                else noId.put(o.toString(), o);
            }
        }
        if (local != null) {
            for (int i = 0; i < local.length(); i++) {
                JSONObject o = local.optJSONObject(i);
                if (o == null) continue;
                String id = o.optString("id", "");
                if (!id.isEmpty()) { if (!dead.contains(id)) map.put(id, o); }
                else noId.put(o.toString(), o);
            }
        }
        JSONArray out = new JSONArray();
        for (JSONObject o : map.values()) out.put(o);
        for (JSONObject o : noId.values()) out.put(o);
        return out;
    }

    static void recordDeletedId(Context context, String id) {
        if (context == null || id == null || id.trim().isEmpty()) return;
        JSONArray arr = new JSONArray().put(id.trim());
        mergeDeletedIds(context.getApplicationContext(), arr);
    }

    static void pullWorkspaceSnapshot(Context context, Callback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = ensureFreshToken(app);
            if (token.isEmpty()) { post(cb, false, "Sign in first.", null); return; }
            try {
                String uid = URLEncoder.encode(userId(app), "UTF-8");
                HttpResult res = request(app, "GET",
                        "/rest/v1/workspace_snapshots?user_id=eq." + uid + "&select=*", token, null, null, null);
                if (res.code < 200 || res.code >= 300) {
                    post(cb, false, extractError(res, parseObject(res.body)), null);
                    return;
                }
                JSONArray rows = new JSONArray(res.body.isEmpty() ? "[]" : res.body);
                if (rows.length() == 0) {
                    post(cb, false, "No cloud backup found yet. Upload once first.", null);
                    return;
                }
                JSONObject snap = rows.getJSONObject(0);
                isRestoringFromCloud = true;
                try {
                    JSONObject pPrefs = snap.optJSONObject("profile_prefs_json");
                    java.util.Set<String> deadIds = mergeDeletedIds(app, pPrefs == null ? null : pPrefs.optJSONArray("deleted_ids"));
                    SharedPreferences.Editor ed = Prefs.get(app).edit();
                    if (snap.optJSONArray("tasks_json") != null) {
                        EngineeringPlanner.saveReminders(app, mergeArraysById(WorkspaceData.tasks(app), snap.optJSONArray("tasks_json"), deadIds));
                    }
                    if (snap.optJSONArray("cards_json") != null) {
                        WorkspaceData.save(app, "cards", mergeArraysById(WorkspaceData.read(app, "cards"), snap.optJSONArray("cards_json"), deadIds));
                    }
                    if (snap.optJSONArray("alarms_json") != null) {
                        JSONArray localAl = new JSONArray();
                        try { localAl = new JSONArray(Prefs.get(app).getString(StudyAlarms.KEY, "[]")); } catch (Exception ignored) { }
                        ed.putString(StudyAlarms.KEY, mergeArraysById(localAl, snap.optJSONArray("alarms_json"), deadIds).toString());
                    }
                    if (snap.optJSONArray("habits_json") != null) {
                        ed.putString("discipline_habits_v1", mergeArraysById(DisciplineHabits.all(app), snap.optJSONArray("habits_json"), deadIds).toString());
                    }
                    if (snap.optJSONArray("schedules_json") != null) {
                        StudySchedules.save(app, mergeArraysById(StudySchedules.all(app), snap.optJSONArray("schedules_json"), deadIds));
                    }
                    if (snap.optJSONArray("holidays_json") != null) {
                        WorkspaceData.save(app, "holidays", snap.optJSONArray("holidays_json"));
                    }
                    if (snap.optJSONArray("gpa_subjects_json") != null) {
                        ed.putString("gpa_subjects_v1_" + StudyCatalog.selectionKey(app), mergeArraysById(GpaCalculator.subjects(app), snap.optJSONArray("gpa_subjects_json"), deadIds).toString());
                    }
                    if (snap.optJSONObject("gpa_prior_json") != null && snap.optJSONObject("gpa_prior_json").length() > 0) {
                        ed.putString("gpa_prior_v1_" + StudyCatalog.selectionKey(app), snap.optJSONObject("gpa_prior_json").toString());
                    }
                    if (snap.optJSONObject("attendance_json") != null && snap.optJSONObject("attendance_json").length() > 0) {
                        ed.putString("official_attendance_snap_" + StudyCatalog.selectionKey(app), snap.optJSONObject("attendance_json").toString());
                    }
                    if (snap.optJSONObject("results_json") != null && snap.optJSONObject("results_json").length() > 0) {
                        ed.putString("official_results_snap_" + StudyCatalog.selectionKey(app), snap.optJSONObject("results_json").toString());
                    }
                    JSONObject fStats = snap.optJSONObject("focus_stats_json");
                    if (fStats != null) {
                        FocusEngine.restoreCloudStats(app, fStats);
                    }
                    if (pPrefs != null) {
                        if (!pPrefs.optString("section").isEmpty()) ed.putString(KEY_USER_SECTION, pPrefs.optString("section"));
                        if (!pPrefs.optString("phone").isEmpty()) ed.putString(KEY_USER_PHONE, pPrefs.optString("phone"));
                        if (pPrefs.optJSONArray("timetable") != null) {
                            EngineeringPlanner.saveTimetable(app, mergeArraysById(EngineeringPlanner.timetable(app), pPrefs.optJSONArray("timetable"), deadIds));
                        }
                        if (pPrefs.has("sleep_active_start_ms") || pPrefs.optJSONArray("sleep_sessions") != null
                                || pPrefs.optJSONObject("routine_notes") != null) {
                            SleepTracker.restoreCloud(app,
                                    pPrefs.has("sleep_active_start_ms") ? Math.max(0L, pPrefs.optLong("sleep_active_start_ms", 0L)) : -1L,
                                    pPrefs.optJSONArray("sleep_sessions"),
                                    pPrefs.optJSONObject("routine_notes"));
                        }
                        if (pPrefs.optJSONArray("alarm_history") != null) {
                            AlarmHistory.replaceAll(app, pPrefs.optJSONArray("alarm_history"));
                        }
                    }
                    String cloudTs = snap.optString("updated_at", "");
                    if (!cloudTs.isEmpty()) ed.putString(KEY_CLOUD_UPDATED_AT, cloudTs);
                    ed.putLong(KEY_LAST_SYNC, System.currentTimeMillis()).apply();
                    StudyAlarms.syncAll(app);
                    StudyAlarmsWidget.updateAll(app);
                    TodayClassesWidget.updateAll(app);
                    TodayTasksWidget.updateAll(app);
                    StudyRoutineWidget.updateAll(app);
                    ScheduleWallpaper.refreshIfEnabledAsync(app);
                } finally {
                    isRestoringFromCloud = false;
                }
                post(cb, true, "Cloud workspace restored!", snap);
            } catch (Exception e) {
                post(cb, false, friendlyException(e), null);
            }
        });
    }

    // -------------------------------------------------------------------------
    // CLASSMATES & UNIVERSITY STUDY LEADERBOARD
    // -------------------------------------------------------------------------

    static JSONObject buildLeaderboardPayload(Context context) {
        JSONObject out = new JSONObject();
        try {
            String name = userName(context);
            if (name.isEmpty()) {
                String email = userEmail(context);
                name = email.contains("@") ? email.substring(0, email.indexOf('@')) : "Student";
            }
            DisciplineScore.Result score = DisciplineScore.compute(context, java.time.LocalDate.now());
            JSONObject att = AttendancePortal.snapshot(context);
            int attPct = att != null ? Math.max(0, att.optInt("overallPercent", 0)) : 0;
            double sgpa = GpaCalculator.calculateSgpa(GpaCalculator.subjects(context));

            out.put("user_id", userId(context))
                    .put("display_name", name)
                    .put("college", StudyCatalog.institutionName(context))
                    .put("stream", Prefs.get(context).getString("study_stream", ""))
                    .put("semester", Prefs.get(context).getInt("study_semester", 3))
                    .put("section", userSection(context))
                    .put("focus_today", FocusEngine.dailyMinutes(context))
                    .put("focus_week", FocusEngine.weeklyMinutes(context))
                    .put("streak_days", FocusEngine.streakDays(context))
                    .put("readiness_score", score.score)
                    .put("attendance_pct", attPct)
                    .put("sgpa", Math.round(sgpa * 100.0) / 100.0)
                    .put("share_enabled", shareProgress(context));
        } catch (JSONException ignored) { }
        return out;
    }

    /** Silently pushes workspace + leaderboard progress in the background when signed in (1.5s debounce). */
    static void syncAllSilentIfSignedIn(Context context) {
        if (context == null || isRestoringFromCloud || !isConfigured(context) || !isSignedIn(context)) return;
        long now = System.currentTimeMillis();
        if (now - lastSilentSyncAttempt < 1_500L) return;
        lastSilentSyncAttempt = now;
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = ensureFreshToken(app);
            if (token.isEmpty()) return;
            try {
                // Conflict check: if cloud has a newer timestamp, pull & merge first so we never wipe PC edits.
                String uid = URLEncoder.encode(userId(app), "UTF-8");
                HttpResult head = request(app, "GET",
                        "/rest/v1/workspace_snapshots?user_id=eq." + uid + "&select=updated_at", token, null, null, null);
                if (head.code >= 200 && head.code < 300) {
                    JSONArray hArr = new JSONArray(head.body.isEmpty() ? "[]" : head.body);
                    if (hArr.length() > 0) {
                        String cloudTs = hArr.getJSONObject(0).optString("updated_at", "");
                        String localTs = Prefs.get(app).getString(KEY_CLOUD_UPDATED_AT, "");
                        if (!cloudTs.isEmpty() && !localTs.isEmpty() && !cloudTs.equals(localTs)) {
                            HttpResult full = request(app, "GET",
                                    "/rest/v1/workspace_snapshots?user_id=eq." + uid + "&select=*", token, null, null, null);
                            if (full.code >= 200 && full.code < 300) {
                                JSONArray fRows = new JSONArray(full.body.isEmpty() ? "[]" : full.body);
                                if (fRows.length() > 0) {
                                    JSONObject cSnap = fRows.getJSONObject(0);
                                    JSONObject cPrefs = cSnap.optJSONObject("profile_prefs_json");
                                    java.util.Set<String> dead = mergeDeletedIds(app, cPrefs == null ? null : cPrefs.optJSONArray("deleted_ids"));
                                    isRestoringFromCloud = true;
                                    try {
                                        if (cSnap.optJSONArray("tasks_json") != null)
                                            EngineeringPlanner.saveReminders(app, mergeArraysById(WorkspaceData.tasks(app), cSnap.optJSONArray("tasks_json"), dead));
                                        if (cSnap.optJSONArray("cards_json") != null)
                                            WorkspaceData.save(app, "cards", mergeArraysById(WorkspaceData.read(app, "cards"), cSnap.optJSONArray("cards_json"), dead));
                                        if (cSnap.optJSONArray("alarms_json") != null) {
                                            JSONArray localAl = new JSONArray();
                                            try { localAl = new JSONArray(Prefs.get(app).getString(StudyAlarms.KEY, "[]")); } catch (Exception ignored) { }
                                            Prefs.get(app).edit().putString(StudyAlarms.KEY, mergeArraysById(localAl, cSnap.optJSONArray("alarms_json"), dead).toString()).apply();
                                        }
                                        if (cSnap.optJSONArray("habits_json") != null) {
                                            Prefs.get(app).edit().putString("discipline_habits_v1", mergeArraysById(DisciplineHabits.all(app), cSnap.optJSONArray("habits_json"), dead).toString()).apply();
                                        }
                                        if (cSnap.optJSONArray("schedules_json") != null) {
                                            StudySchedules.save(app, mergeArraysById(StudySchedules.all(app), cSnap.optJSONArray("schedules_json"), dead));
                                        }
                                        if (cSnap.optJSONArray("gpa_subjects_json") != null) {
                                            Prefs.get(app).edit().putString("gpa_subjects_v1_" + StudyCatalog.selectionKey(app), mergeArraysById(GpaCalculator.subjects(app), cSnap.optJSONArray("gpa_subjects_json"), dead).toString()).apply();
                                        }
                                        if (cPrefs != null && cPrefs.optJSONArray("timetable") != null) {
                                            EngineeringPlanner.saveTimetable(app, mergeArraysById(EngineeringPlanner.timetable(app), cPrefs.optJSONArray("timetable"), dead));
                                        }
                                        if (cSnap.optJSONObject("focus_stats_json") != null)
                                            FocusEngine.restoreCloudStats(app, cSnap.optJSONObject("focus_stats_json"));
                                    } finally {
                                        isRestoringFromCloud = false;
                                    }
                                }
                            }
                        }
                    }
                }
                JSONObject snap = buildSnapshotPayload(app);
                HttpResult res = request(app, "POST", "/rest/v1/workspace_snapshots?on_conflict=user_id", token,
                        snap.toString().getBytes(StandardCharsets.UTF_8), "application/json",
                        "resolution=merge-duplicates,return=representation");
                if (res.code >= 200 && res.code < 300) {
                    SharedPreferences.Editor ed = Prefs.get(app).edit().putLong(KEY_LAST_SYNC, System.currentTimeMillis());
                    try {
                        JSONArray arr = new JSONArray(res.body.isEmpty() ? "[]" : res.body);
                        if (arr.length() > 0) {
                            String ts = arr.getJSONObject(0).optString("updated_at", "");
                            if (!ts.isEmpty()) ed.putString(KEY_CLOUD_UPDATED_AT, ts);
                        }
                    } catch (Throwable ignored) { }
                    ed.apply();
                }
            } catch (Throwable ignored) { }
            try {
                JSONObject lb = buildLeaderboardPayload(app);
                request(app, "POST", "/rest/v1/study_leaderboard?on_conflict=user_id", token,
                        lb.toString().getBytes(StandardCharsets.UTF_8), "application/json",
                        "resolution=merge-duplicates,return=minimal");
            } catch (Throwable ignored) { }
        });
    }

    /** Checks whether laptop/cloud has a newer snapshot; pulls it automatically if newer (4s debounce). */
    static void syncPullIfNewerSilent(Context context, Runnable onUpdated) {
        if (context == null || isRestoringFromCloud || !isConfigured(context) || !isSignedIn(context)) return;
        long now = System.currentTimeMillis();
        if (now - lastSilentPullCheck < 4_000L) return;
        lastSilentPullCheck = now;
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = ensureFreshToken(app);
            if (token.isEmpty()) return;
            try {
                String uid = URLEncoder.encode(userId(app), "UTF-8");
                HttpResult res = request(app, "GET",
                        "/rest/v1/workspace_snapshots?user_id=eq." + uid + "&select=updated_at", token, null, null, null);
                if (res.code < 200 || res.code >= 300) return;
                JSONArray rows = new JSONArray(res.body.isEmpty() ? "[]" : res.body);
                if (rows.length() == 0) return;
                String cloudTs = rows.getJSONObject(0).optString("updated_at", "");
                String localTs = Prefs.get(app).getString(KEY_CLOUD_UPDATED_AT, "");
                if (!cloudTs.isEmpty() && !cloudTs.equals(localTs)) {
                    pullWorkspaceSnapshot(app, (ok, msg, data) -> {
                        if (ok && onUpdated != null) MAIN.post(onUpdated);
                    });
                }
            } catch (Throwable ignored) { }
        });
    }

    /** After sign-in, pulls cloud profile (and restores workspace if local device has no tasks/cards). */
    static void syncAfterSignIn(Context context, Runnable onDone) {
        if (context == null || !isSignedIn(context)) {
            if (onDone != null) MAIN.post(onDone);
            return;
        }
        Context app = context.getApplicationContext();
        fetchProfile(app, (ok, msg, row) -> {
            if (ok && row != null) {
                String fn = row.optString("full_name");
                String usn = row.optString("usn");
                String col = row.optString("college");
                String ph = row.optString("phone");
                String sec = row.optString("section");
                int goal = row.optInt("daily_focus_goal", 0);
                PortalCredentials.save(app, fn, usn, col, "", "");
                SharedPreferences.Editor ed = Prefs.get(app).edit();
                if (!ph.isEmpty()) ed.putString(KEY_USER_PHONE, ph);
                if (!sec.isEmpty()) ed.putString(KEY_USER_SECTION, sec);
                if (goal > 0) ed.putInt("daily_focus_goal", goal);
                ed.putBoolean(KEY_SHARE_PROGRESS, row.optBoolean("share_progress", true));
                ed.apply();
            }
            boolean localEmpty = WorkspaceData.tasks(app).length() == 0
                    && WorkspaceData.read(app, "cards").length() == 0;
            if (localEmpty) {
                pullWorkspaceSnapshot(app, (pOk, pMsg, pData) -> {
                    if (onDone != null) onDone.run();
                });
            } else {
                syncAllSilentIfSignedIn(app);
                if (onDone != null) onDone.run();
            }
        });
    }

    static void syncStudyStatsToLeaderboard(Context context, Callback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = ensureFreshToken(app);
            if (token.isEmpty()) { post(cb, false, "Sign in first.", null); return; }
            try {
                JSONObject payload = buildLeaderboardPayload(app);
                HttpResult res = request(app, "POST", "/rest/v1/study_leaderboard?on_conflict=user_id", token,
                        payload.toString().getBytes(StandardCharsets.UTF_8), "application/json",
                        "resolution=merge-duplicates,return=representation");
                if (res.code >= 200 && res.code < 300) {
                    post(cb, true, "Your study progress is synced with classmates!", payload);
                } else {
                    post(cb, false, extractError(res, parseObject(res.body)), null);
                }
            } catch (Exception e) {
                post(cb, false, friendlyException(e), null);
            }
        });
    }

    static void fetchClassmateLeaderboard(Context context, boolean sameClassOnly, ListCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = ensureFreshToken(app);
            if (token.isEmpty()) { postList(cb, false, "Sign in first.", new JSONArray()); return; }
            try {
                StringBuilder query = new StringBuilder("/rest/v1/study_leaderboard?select=*");
                String college = StudyCatalog.institutionName(app).trim();
                if (!college.isEmpty()) {
                    query.append("&college=eq.").append(URLEncoder.encode(college, "UTF-8"));
                }
                if (sameClassOnly) {
                    String stream = Prefs.get(app).getString("study_stream", "").trim();
                    int sem = Prefs.get(app).getInt("study_semester", 3);
                    String sec = userSection(app).trim();
                    if (!stream.isEmpty()) query.append("&stream=eq.").append(URLEncoder.encode(stream, "UTF-8"));
                    query.append("&semester=eq.").append(sem);
                    if (!sec.isEmpty()) query.append("&section=eq.").append(URLEncoder.encode(sec, "UTF-8"));
                }
                query.append("&order=focus_week.desc,readiness_score.desc&limit=50");

                HttpResult res = request(app, "GET", query.toString(), token, null, null, null);
                if (res.code >= 200 && res.code < 300) {
                    JSONArray arr = new JSONArray(res.body.isEmpty() ? "[]" : res.body);
                    postList(cb, true, "Loaded " + arr.length() + (arr.length() == 1 ? " student." : " students."), arr);
                } else {
                    postList(cb, false, extractError(res, parseObject(res.body)), new JSONArray());
                }
            } catch (Exception e) {
                postList(cb, false, friendlyException(e), new JSONArray());
            }
        });
    }

    // -------------------------------------------------------------------------
    // STORAGE (Private User File & Image Upload / Download / Delete)
    // -------------------------------------------------------------------------

    static void uploadFile(Context context, String displayName, String mimeType,
                           byte[] bytes, String subject, Callback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = ensureFreshToken(app);
            if (token.isEmpty()) { post(cb, false, "Sign in first.", null); return; }
            if (bytes == null || bytes.length == 0) { post(cb, false, "File is empty.", null); return; }
            if (bytes.length > 50 * 1024 * 1024) { post(cb, false, "Free tier limit is 50 MB per file.", null); return; }
            try {
                String safeName = System.currentTimeMillis() + "_" + safeStorageName(displayName);
                String storagePath = userId(app) + "/" + safeName;
                String ct = (mimeType == null || mimeType.trim().isEmpty()) ? "application/octet-stream" : mimeType.trim();

                HttpResult uploadRes = request(app, "POST",
                        "/storage/v1/object/" + STORAGE_BUCKET + "/" + storagePath,
                        token, bytes, ct, null);
                if (uploadRes.code < 200 || uploadRes.code >= 300) {
                    post(cb, false, extractError(uploadRes, parseObject(uploadRes.body)), null);
                    return;
                }

                JSONObject meta = new JSONObject()
                        .put("user_id", userId(app))
                        .put("file_name", displayName == null ? safeName : displayName)
                        .put("subject", subject == null ? "" : subject)
                        .put("mime_type", ct)
                        .put("storage_path", storagePath)
                        .put("size_bytes", bytes.length);
                HttpResult dbRes = request(app, "POST", "/rest/v1/study_files", token,
                        meta.toString().getBytes(StandardCharsets.UTF_8), "application/json", "return=representation");
                if (dbRes.code >= 200 && dbRes.code < 300) {
                    post(cb, true, "Uploaded " + displayName + "!", meta);
                } else {
                    post(cb, false, "File uploaded, metadata failed: " + extractError(dbRes, parseObject(dbRes.body)), null);
                }
            } catch (Exception e) {
                post(cb, false, friendlyException(e), null);
            }
        });
    }

    static void listUserFiles(Context context, ListCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = ensureFreshToken(app);
            if (token.isEmpty()) { postList(cb, false, "Sign in first.", new JSONArray()); return; }
            try {
                HttpResult res = request(app, "GET",
                        "/rest/v1/study_files?select=*&order=created_at.desc&limit=50", token, null, null, null);
                if (res.code >= 200 && res.code < 300) {
                    JSONArray arr = new JSONArray(res.body.isEmpty() ? "[]" : res.body);
                    postList(cb, true, "Loaded " + arr.length() + " files.", arr);
                } else {
                    postList(cb, false, extractError(res, parseObject(res.body)), new JSONArray());
                }
            } catch (Exception e) {
                postList(cb, false, friendlyException(e), new JSONArray());
            }
        });
    }

    static void downloadFile(Context context, String storagePath, File destFile, Callback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = ensureFreshToken(app);
            if (token.isEmpty()) { post(cb, false, "Sign in first.", null); return; }
            HttpURLConnection conn = null;
            try {
                URL url = new URL(projectUrl(app) + "/storage/v1/object/" + STORAGE_BUCKET + "/" + storagePath);
                conn = DohHttps.open(url);
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
                conn.setReadTimeout(READ_TIMEOUT_MS);
                conn.setRequestProperty("apikey", anonKey(app));
                conn.setRequestProperty("Authorization", "Bearer " + token);
                int code = conn.getResponseCode();
                if (code < 200 || code >= 300) {
                    String err = readStream(conn.getErrorStream());
                    post(cb, false, extractError(new HttpResult(code, err), parseObject(err)), null);
                    return;
                }
                try (InputStream in = conn.getInputStream(); FileOutputStream out = new FileOutputStream(destFile)) {
                    byte[] buf = new byte[16_384];
                    int n;
                    while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
                    out.flush();
                }
                post(cb, true, "Saved to " + destFile.getName(), null);
            } catch (Exception e) {
                post(cb, false, friendlyException(e), null);
            } finally {
                if (conn != null) conn.disconnect();
            }
        });
    }

    static void deleteUserFile(Context context, String rowId, String storagePath, Callback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = ensureFreshToken(app);
            if (token.isEmpty()) { post(cb, false, "Sign in first.", null); return; }
            try {
                request(app, "DELETE", "/storage/v1/object/" + STORAGE_BUCKET + "/" + storagePath, token, null, null, null);
                HttpResult dbRes = request(app, "DELETE",
                        "/rest/v1/study_files?id=eq." + URLEncoder.encode(rowId, "UTF-8"), token, null, null, null);
                if (dbRes.code >= 200 && dbRes.code < 300) {
                    post(cb, true, "Deleted cloud file.", null);
                } else {
                    post(cb, false, extractError(dbRes, parseObject(dbRes.body)), null);
                }
            } catch (Exception e) {
                post(cb, false, friendlyException(e), null);
            }
        });
    }

    // -------------------------------------------------------------------------
    // HTTP HELPERS
    // -------------------------------------------------------------------------

    private static HttpResult request(Context app, String method, String path, String bearerToken,
                                      byte[] body, String contentType, String preferHeader) throws IOException {
        URL url = new URL(projectUrl(app) + path);
        HttpURLConnection conn = DohHttps.open(url);
        try {
            conn.setRequestMethod(method);
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("apikey", anonKey(app));
            if (bearerToken != null && !bearerToken.isEmpty()) {
                conn.setRequestProperty("Authorization", "Bearer " + bearerToken);
            }
            if (preferHeader != null && !preferHeader.isEmpty()) {
                conn.setRequestProperty("Prefer", preferHeader);
            }
            if (body != null) {
                conn.setDoOutput(true);
                if (contentType != null) conn.setRequestProperty("Content-Type", contentType);
                conn.setFixedLengthStreamingMode(body.length);
                try (OutputStream out = conn.getOutputStream()) {
                    out.write(body);
                    out.flush();
                }
            }
            int code = conn.getResponseCode();
            InputStream stream = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            return new HttpResult(code, readStream(stream));
        } finally {
            conn.disconnect();
        }
    }

    private static String readStream(InputStream in) throws IOException {
        if (in == null) return "";
        try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) out.write(buf, 0, n);
            return out.toString("UTF-8");
        }
    }

    private static JSONObject parseObject(String raw) {
        if (raw == null || raw.trim().isEmpty()) return new JSONObject();
        try { return new JSONObject(raw); } catch (JSONException ignored) { return new JSONObject(); }
    }

    static String extractError(HttpResult res, JSONObject json) {
        String msg = json.optString("error_description");
        if (msg.isEmpty()) msg = json.optString("msg");
        if (msg.isEmpty()) msg = json.optString("message");
        if (msg.isEmpty()) msg = json.optString("error");
        String lower = msg.toLowerCase(Locale.ROOT);
        if (lower.contains("email rate limit")) {
            return "Too many verification emails sent recently. Wait a few minutes or disable Confirm email in Supabase Auth settings.";
        }
        if (lower.contains("invalid login credentials")) {
            return "Incorrect email or password. Double-check your details or sign in with Email OTP.";
        }
        if (lower.contains("user already registered") || lower.contains("already been registered")) {
            return "An account with this email already exists. Switch to Sign in instead.";
        }
        if (lower.contains("email not confirmed")) {
            return "Please confirm your email address first, or tap Verify account with your OTP code.";
        }
        if (!msg.isEmpty()) return msg;
        if (res.code == 401) return "Session expired or invalid anon key (401).";
        if (res.code == 403) return "Access denied by Row Level Security policy (403).";
        if (res.code == 404) return "Table or bucket not found — check Supabase migrations and Data API exposure.";
        return "Request failed (HTTP " + res.code + ").";
    }

    private static String friendlyException(Exception e) {
        String m = e.getMessage() == null ? e.getClass().getSimpleName() : e.getMessage();
        if (m.toLowerCase(Locale.ROOT).contains("unable to resolve host")) {
            return "No internet connection or cannot reach Supabase.";
        }
        return "Network error: " + m;
    }

    private static void post(Callback cb, boolean ok, String msg, JSONObject data) {
        if (cb == null) return;
        MAIN.post(() -> cb.onResult(ok, msg, data));
    }

    private static void postList(ListCallback cb, boolean ok, String msg, JSONArray items) {
        if (cb == null) return;
        MAIN.post(() -> cb.onResult(ok, msg, items));
    }
}
