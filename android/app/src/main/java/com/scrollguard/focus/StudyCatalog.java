package com.scrollguard.focus;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;

final class StudyCatalog {
    static final String DEFAULT_BACKEND_URL = "https://discipline-vtu-study-portal.siddiqpattan4.chatgpt.site/api/catalog";
    static final String SYLLABUS_URL = "https://vtu.ac.in/en/b-e-scheme-syllabus/";
    static final String MODEL_PAPERS_URL = "https://vtu.ac.in/en/model-question-paper-b-e-b-tech-b-arch/";
    static final String RESULTS_URL = "https://results.vtu.ac.in/";
    static final String VTU_ADDA_URL = "https://vtuadda.com/";
    static final String EXAMS_URL = "https://vtu.ac.in/en/category/examination/";

    interface Callback { void complete(boolean success, String message); }

    private StudyCatalog() { }

    static boolean configured(Context context) {
        SharedPreferences prefs = Prefs.get(context);
        if ("vtu".equals(prefs.getString("study_university", ""))
                && !prefs.getString("study_stream", "").isEmpty()
                && prefs.getInt("study_semester", 0) >= 1
                && prefs.getString("study_state", "").isEmpty()) {
            // Older VTU profiles predate state selection. Preserve their timetable and widget.
            prefs.edit().putString("study_state", "Karnataka")
                    .putString("study_institution_name", "Visvesvaraya Technological University (VTU)").apply();
        }
        return !prefs.getString("study_state", "").isEmpty()
                && !prefs.getString("study_institution_name", "").isEmpty()
                && !prefs.getString("study_stream", "").isEmpty()
                && prefs.getInt("study_semester", 0) >= 1
                && prefs.getInt("study_semester", 0) <= 8;
    }

    static boolean isVtu(Context context) {
        return "vtu".equals(Prefs.get(context).getString("study_university", ""));
    }

    static String institutionName(Context context) {
        return Prefs.get(context).getString("study_institution_name", "");
    }

    static String selectionKey(Context context) {
        SharedPreferences prefs = Prefs.get(context);
        String university = prefs.getString("study_university", "");
        String identity = "vtu".equals(university) ? "vtu" : "local_"
                + Integer.toHexString((prefs.getString("study_state", "") + "|"
                + prefs.getString("study_institution_name", "")).hashCode());
        return identity + "_"
                + prefs.getString("study_stream", "") + "_"
                + prefs.getInt("study_semester", 0) + "_"
                + prefs.getString("study_scheme", "2025");
    }

    static JSONObject cached(Context context) {
        String raw = Prefs.get(context).getString("catalog_" + selectionKey(context), "");
        try { return new JSONObject(raw); } catch (JSONException error) { return new JSONObject(); }
    }

    static long lastSynced(Context context) {
        return Prefs.get(context).getLong("catalog_at_" + selectionKey(context), 0);
    }

    static void refresh(Context context, Callback callback) {
        Context app = context.getApplicationContext();
        SharedPreferences prefs = Prefs.get(app);
        String endpoint = prefs.getString("study_backend_url", DEFAULT_BACKEND_URL).trim();
        String university = prefs.getString("study_university", "");
        String stream = prefs.getString("study_stream", "");
        int semester = prefs.getInt("study_semester", 0);
        String scheme = prefs.getString("study_scheme", "2025");
        String selectedKey = selectionKey(app);
        String cacheKey = "catalog_" + selectedKey;
        Handler main = new Handler(Looper.getMainLooper());
        if (!configured(app)) { callback.complete(false, "Choose your state, institution, stream, and semester first."); return; }
        if (!isVtu(app) && endpoint.equals(DEFAULT_BACKEND_URL)) {
            callback.complete(false, "The connected online catalog currently has VTU materials only. Add your institution's HTTPS catalog in Settings, or use your personal library.");
            return;
        }
        if (!endpoint.startsWith("https://")) { callback.complete(false, "Add an HTTPS catalog URL in Settings first."); return; }
        new Thread(() -> {
            HttpURLConnection connection = null;
            try {
                String separator = endpoint.contains("?") ? "&" : "?";
                String address = endpoint + separator + "university=" + encode(university)
                        + "&stream=" + encode(stream) + "&semester=" + semester + "&scheme=" + encode(scheme);
                connection = DohHttps.open(new URL(address));
                connection.setInstanceFollowRedirects(false);
                connection.setConnectTimeout(8000);
                connection.setReadTimeout(8000);
                connection.setRequestProperty("Accept", "application/json");
                if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) throw new IOException("Server returned " + connection.getResponseCode());
                String raw = readLimited(connection.getInputStream());
                JSONObject catalog = new JSONObject(raw);
                JSONArray subjects = catalog.optJSONArray("subjects");
                if (subjects == null) throw new JSONException("Catalog needs a subjects array");
                prefs.edit().putString(cacheKey, raw).putLong("catalog_at_" + selectedKey, System.currentTimeMillis()).apply();
                main.post(() -> callback.complete(true, "Study catalog updated."));
            } catch (Exception error) {
                String message = error.getMessage() == null ? "Could not load the study catalog." : error.getMessage();
                main.post(() -> callback.complete(false, message));
            } finally {
                if (connection != null) connection.disconnect();
            }
        }, "study-catalog-sync").start();
    }

    private static String encode(String value) throws IOException { return URLEncoder.encode(value, "UTF-8"); }

    private static String readLimited(InputStream input) throws IOException {
        try (InputStream stream = input; ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[8192];
            int count;
            while ((count = stream.read(buffer)) != -1) {
                if (output.size() + count > 512_000) throw new IOException("Catalog is too large (512 KB maximum)");
                output.write(buffer, 0, count);
            }
            return output.toString("UTF-8");
        }
    }
}
