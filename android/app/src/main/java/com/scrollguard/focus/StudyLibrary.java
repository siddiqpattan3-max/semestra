package com.scrollguard.focus;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.provider.OpenableColumns;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.File;
import java.util.UUID;

/** Profile-scoped private notes and references to offline copies or legacy document-provider files. */
final class StudyLibrary {
    static final String[] CATEGORIES = {"Notes", "Books", "Question papers", "Other"};
    private static final String PREF_KEY = "personal_library_v1";

    private StudyLibrary() { }

    static JSONArray all(Context context) {
        try { return new JSONArray(Prefs.get(context).getString(PREF_KEY, "[]")); }
        catch (JSONException error) { return new JSONArray(); }
    }

    static JSONArray current(Context context) {
        JSONArray result = new JSONArray();
        JSONArray saved = all(context);
        String selection = StudyCatalog.selectionKey(context);
        for (int index = 0; index < saved.length(); index++) {
            JSONObject item = saved.optJSONObject(index);
            if (item != null && selection.equals(item.optString("selection"))) result.put(item);
        }
        return result;
    }

    static String displayName(Context context, Uri uri) {
        try (Cursor cursor = context.getContentResolver().query(uri, new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst()) {
                String name = cursor.getString(0);
                if (name != null && !name.trim().isEmpty()) return name.trim();
            }
        } catch (RuntimeException ignored) { }
        return "Study file";
    }

    static boolean addFile(Context context, Uri uri, String title, String category, String subject) {
        return addFile(context, uri, title, category, subject, "");
    }
    static boolean addFile(Context context, Uri uri, String title, String category, String subject, String tags) {
        JSONObject item = new JSONObject();
        try {
            item.put("id", UUID.randomUUID().toString());
            item.put("selection", StudyCatalog.selectionKey(context));
            item.put("type", "file");
            item.put("uri", uri.toString());
            item.put("offline", LibraryFiles.own(context, uri));
            item.put("title", title.trim());
            item.put("category", category);
            item.put("subject", subject.trim());
            item.put("tags", tags.trim());
            item.put("added", System.currentTimeMillis());
            return append(context, item);
        } catch (JSONException error) { return false; }
    }

    static boolean addNote(Context context, String title, String category, String subject, String body) {
        return addNote(context, title, category, subject, body, "");
    }
    static boolean addNote(Context context, String title, String category, String subject, String body, String tags) {
        JSONObject item = new JSONObject();
        try {
            item.put("id", UUID.randomUUID().toString());
            item.put("selection", StudyCatalog.selectionKey(context));
            item.put("type", "note");
            item.put("title", title.trim());
            item.put("category", category);
            item.put("subject", subject.trim());
            item.put("body", body);
            item.put("tags", tags.trim());
            item.put("added", System.currentTimeMillis());
            return append(context, item);
        } catch (JSONException error) { return false; }
    }

    private static boolean append(Context context, JSONObject item) {
        JSONArray saved = all(context);
        if (saved.length() >= 500) return false;
        saved.put(item);
        Prefs.get(context).edit().putString(PREF_KEY, saved.toString()).apply();
        return true;
    }

    static boolean update(Context context, String id, String title, String category, String subject, String body) {
        JSONArray saved = all(context);
        for (int index = 0; index < saved.length(); index++) {
            JSONObject item = saved.optJSONObject(index);
            if (item == null || !id.equals(item.optString("id"))) continue;
            try {
                item.put("title", title.trim());
                item.put("category", category);
                item.put("subject", subject.trim());
                if ("note".equals(item.optString("type"))) item.put("body", body);
                Prefs.get(context).edit().putString(PREF_KEY, saved.toString()).apply();
                return true;
            } catch (JSONException error) { return false; }
        }
        return false;
    }

    static void remove(Context context, String id) {
        JSONArray saved = all(context);
        for (int index = 0; index < saved.length(); index++) {
            JSONObject item = saved.optJSONObject(index);
            if (item != null && id.equals(item.optString("id"))) {
                Uri fileUri = Uri.parse(item.optString("uri", ""));
                saved.remove(index);
                Prefs.get(context).edit().putString(PREF_KEY, saved.toString()).apply();
                if (LibraryFiles.own(context, fileUri)) {
                    boolean referenced = false;
                    for (int other = 0; other < saved.length(); other++) {
                        JSONObject remaining = saved.optJSONObject(other);
                        if (remaining != null && fileUri.toString().equals(remaining.optString("uri"))) { referenced = true; break; }
                    }
                    if (!referenced) new File(context.getFilesDir(), "library/" + fileUri.getLastPathSegment()).delete();
                }
                return;
            }
        }
    }

    static void rememberOpened(Context c, JSONObject item) {
        change(c, item.optString("id"), "lastOpened", System.currentTimeMillis());
    }
    static void change(Context c, String id, String property, Object value) {
        JSONArray saved = all(c);
        for (int i = 0; i < saved.length(); i++) {
            JSONObject item = saved.optJSONObject(i);
            if (item != null && id.equals(item.optString("id"))) try {
                item.put(property, value); Prefs.get(c).edit().putString(PREF_KEY, saved.toString()).apply(); return;
            } catch (JSONException ignored) { }
        }
    }
}
