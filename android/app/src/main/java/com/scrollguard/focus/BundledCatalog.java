package com.scrollguard.focus;

import android.content.Context;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.LinkedHashMap;
import java.util.Map;

/** Verified offline study files for VTU AIML, 2025 scheme. */
final class BundledCatalog {
    private static JSONObject catalog;

    private BundledCatalog() { }

    static JSONArray subjects(Context context) {
        if (!"vtu".equals(Prefs.get(context).getString("study_university", ""))
                || !"AIML".equals(Prefs.get(context).getString("study_stream", ""))
                || !"2025".equals(Prefs.get(context).getString("study_scheme", "2025"))) return new JSONArray();
        int semester = Prefs.get(context).getInt("study_semester", 0);
        if (semester != 1 && semester != 2 && semester != 3) return new JSONArray();
        JSONObject data = load(context);
        JSONArray items = data.optJSONArray("items");
        if (items == null) return new JSONArray();
        Map<String, JSONObject> grouped = new LinkedHashMap<>();
        for (int index = 0; index < items.length(); index++) {
            JSONObject item = items.optJSONObject(index);
            if (item == null || item.optInt("semester") != semester) continue;
            String code = item.optString("code");
            JSONObject subject = grouped.get(code);
            if (subject == null) {
                subject = new JSONObject();
                try {
                    subject.put("code", code);
                    subject.put("name", item.optString("subject"));
                    subject.put("materials", new JSONArray());
                } catch (JSONException ignored) { continue; }
                grouped.put(code, subject);
            }
            JSONObject resource = new JSONObject();
            try {
                resource.put("title", item.optString("title"));
                resource.put("category", item.optString("category"));
                resource.put("asset", item.optString("asset"));
                subject.getJSONArray("materials").put(resource);
            } catch (JSONException ignored) { }
        }
        JSONArray result = new JSONArray();
        for (JSONObject subject : grouped.values()) result.put(subject);
        return result;
    }

    static int fileCount(Context context) {
        JSONArray subjects = subjects(context);
        int count = 0;
        for (int index = 0; index < subjects.length(); index++) {
            JSONObject subject = subjects.optJSONObject(index);
            if (subject != null) count += subject.optJSONArray("materials") == null ? 0 : subject.optJSONArray("materials").length();
        }
        return count;
    }

    private static synchronized JSONObject load(Context context) {
        if (catalog != null) return catalog;
        try (InputStream input = context.getAssets().open("study/catalog.json"); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            catalog = new JSONObject(output.toString("UTF-8"));
        } catch (IOException | JSONException error) { catalog = new JSONObject(); }
        return catalog;
    }
}
