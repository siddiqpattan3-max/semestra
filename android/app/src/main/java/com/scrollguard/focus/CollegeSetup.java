package com.scrollguard.focus;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.Base64;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;

/** Imports a reviewed college configuration from JSON, a QR/deep link payload, or an owner server code. */
final class CollegeSetup {
    interface Callback { void complete(JSONObject setup, String error); }
    private CollegeSetup() { }

    static void resolve(Context c, String input, Callback callback) {
        String value = input == null ? "" : input.trim();
        if (value.isEmpty()) { callback.complete(null, "Enter a setup code, link or JSON."); return; }
        if (value.startsWith("{") || isSetupLink(value)) {
            try { callback.complete(parse(value), null); } catch (Exception e) { callback.complete(null, "This setup payload is invalid."); } return;
        }
        String endpoint = value.startsWith("https://") ? value : Prefs.get(c).getString("college_setup_url", "").trim();
        if (!endpoint.startsWith("https://")) { callback.complete(null, "Connect an HTTPS college setup server, or paste a full setup link/JSON."); return; }
        if (!value.startsWith("https://")) endpoint += (endpoint.contains("?") ? "&" : "?") + "code=" + urlEncode(value);
        String request = endpoint;
        new Thread(() -> {
            JSONObject setup = null; String error = null; HttpURLConnection connection = null;
            try {
                connection = DohHttps.open(new URL(request)); connection.setConnectTimeout(10_000); connection.setReadTimeout(15_000);
                if (connection.getResponseCode() != 200) throw new Exception("Server returned " + connection.getResponseCode());
                try (InputStream in = connection.getInputStream()) { setup = parse(read(in, 512_000)); }
            } catch (Exception e) { error = e.getMessage() == null ? "Could not load college setup." : e.getMessage(); }
            finally { if (connection != null) connection.disconnect(); }
            JSONObject result = setup; String problem = error; new Handler(Looper.getMainLooper()).post(() -> callback.complete(result, problem));
        }, "college-setup").start();
    }

    static JSONObject parse(String raw) throws Exception {
        String value = raw.trim();
        if (isSetupLink(value)) {
            Uri uri = Uri.parse(value); value = uri.getQueryParameter("payload");
            if (value == null) throw new IllegalArgumentException("Missing payload");
        }
        if (!value.startsWith("{")) value = new String(Base64.decode(value, Base64.URL_SAFE | Base64.NO_WRAP), StandardCharsets.UTF_8);
        JSONObject setup = new JSONObject(value); JSONObject institution = setup.optJSONObject("institution");
        if (institution == null || institution.optString("name").trim().isEmpty()) throw new IllegalArgumentException("Missing institution");
        int semester = institution.optInt("semester"); if (semester < 1 || semester > 8) throw new IllegalArgumentException("Invalid semester");
        if (setup.has("timetable")) TimetableImport.parse(setup.getJSONArray("timetable").toString());
        JSONArray holidays = setup.optJSONArray("holidays");
        if (holidays != null) {
            if (holidays.length() > 365) throw new IllegalArgumentException("Too many holidays");
            for (int index = 0; index < holidays.length(); index++) {
                JSONObject holiday = holidays.optJSONObject(index);
                if (holiday == null || holiday.optString("name").trim().isEmpty()
                        || holiday.optString("name").length() > 120) throw new IllegalArgumentException("Invalid holiday");
                LocalDate start = LocalDate.parse(holiday.optString("start"));
                LocalDate end = LocalDate.parse(holiday.optString("end", holiday.optString("start")));
                if (end.isBefore(start)) throw new IllegalArgumentException("Invalid holiday range");
            }
        }
        for (String key : new String[]{"catalogUrl", "aiUrl", "detectorRulesUrl"}) if (setup.has(key) && !setup.optString(key).isEmpty() && !setup.optString(key).startsWith("https://")) throw new IllegalArgumentException("HTTPS required");
        return setup;
    }

    static void apply(Context c, JSONObject setup) throws Exception {
        JSONObject i = setup.getJSONObject("institution");
        Prefs.get(c).edit().putString("study_state", i.optString("state"))
                .putString("study_university", i.optString("code", "custom"))
                .putString("study_institution_name", i.optString("name"))
                .putString("study_stream", i.optString("stream"))
                .putString("study_scheme", i.optString("scheme"))
                .putInt("study_semester", i.getInt("semester"))
                .putBoolean("entry_complete", true)
                .putString("study_backend_url", setup.optString("catalogUrl", Prefs.get(c).getString("study_backend_url", StudyCatalog.DEFAULT_BACKEND_URL)))
                .putString("study_ai_url", setup.optString("aiUrl", Prefs.get(c).getString("study_ai_url", "")))
                .putString("detector_rules_url", setup.optString("detectorRulesUrl", Prefs.get(c).getString("detector_rules_url", ""))).apply();
        if (setup.has("timetable")) EngineeringPlanner.saveTimetable(c, TimetableImport.parse(setup.getJSONArray("timetable").toString()));
        if (setup.has("holidays")) WorkspaceData.save(c, "holidays", new JSONArray(setup.getJSONArray("holidays").toString()));
        TodayClassesWidget.updateAll(c); TodayTasksWidget.updateAll(c); EngineeringReminderAlarm.schedule(c);
    }

    static String summary(JSONObject setup) {
        JSONObject i = setup.optJSONObject("institution");
        JSONArray timetable = setup.optJSONArray("timetable"), holidays = setup.optJSONArray("holidays");
        return (i == null ? "College setup" : i.optString("name") + " · " + i.optString("stream") + " · Semester " + i.optInt("semester"))
                + "\n" + (timetable == null ? 0 : timetable.length()) + " timetable entries · "
                + (holidays == null ? 0 : holidays.length()) + " holidays";
    }
    private static boolean isSetupLink(String value) {
        Uri uri = Uri.parse(value);
        String scheme = uri.getScheme();
        return ("semestra".equalsIgnoreCase(scheme) || "engineerly".equalsIgnoreCase(scheme) || "discipline".equalsIgnoreCase(scheme))
                && "setup".equalsIgnoreCase(uri.getHost());
    }
    private static String read(InputStream input, int max) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream(); byte[] buffer = new byte[8192]; int count;
        while ((count = input.read(buffer)) != -1) { if (out.size() + count > max) throw new Exception("Setup is too large"); out.write(buffer, 0, count); }
        return out.toString("UTF-8");
    }
    @SuppressWarnings("deprecation")
    private static String urlEncode(String value) {
        try { return URLEncoder.encode(value, "UTF-8"); }
        catch (Exception ignored) { return value; }
    }
}
