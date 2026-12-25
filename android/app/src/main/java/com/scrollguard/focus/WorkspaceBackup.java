package com.scrollguard.focus;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

/** User-directed portable study backup. Runtime locks, account details and server addresses are excluded. */
final class WorkspaceBackup {
    static final int EXPORT = 710, IMPORT = 711;
    private static final long MAX = 200L * 1024 * 1024;
    private static String type(String k) {
        if (k.matches("reader_[A-Za-z0-9_=-]+_page")) return "int";
        if (k.matches("reader_[A-Za-z0-9_=-]+_marks")) return "set";
        if (k.equals("personal_library_v1") || k.equals("tasks") || k.equals("focus_side_apps")
                || k.equals(StudyAlarms.KEY)
                || k.equals("discipline_habits_v1") || k.equals("focus_session_history_v1") || k.equals("focus_parking_lot_v1")
                || k.equals("schedule_windows_v2") || k.startsWith("class_timetable_v1_")
                || k.startsWith("subject_reminders_v1_") || k.startsWith("personal_subjects_v1_")
                || k.startsWith("gpa_subjects_v1_") || k.startsWith("gpa_prior_v1_")
                || k.startsWith("workspace_cards_") || k.startsWith("workspace_holidays_") || k.startsWith("official_attendance_")
                || k.startsWith("official_results_")
                || k.matches("study_(state|university|institution_name|stream|scheme)") || k.startsWith("mode_")) return "string";
        if (k.equals("study_semester") || k.equals("daily_focus_goal") || k.equals("engineering_alert_minute")
                || k.equals("short_video_daily_budget")
                || k.startsWith("limit_") || k.startsWith("launch_limit_") || k.startsWith("focus_engine_daily_") || k.equals("focus_engine_completed_sessions")
                || k.startsWith("focus_subject_") || k.startsWith("insights_blocks_")) return "int";
        if (k.startsWith("insights_videos_")) return "long";
        if (k.matches("instagram|youtube|snapchat|strict|focus_dnd|explore_one_reel|scroll_count_unblocked|scroll_counter_overlay|engineering_alerts_enabled|workspace_tasks_migrated|mindful_pause_friction|focus_phase_alerts|reader_night_mode")
                || k.startsWith("focus_allow_") || k.startsWith("timetable_project_removed_v2_")
                || k.startsWith("academic_holidays_photo_v1_")
                || k.startsWith("academic_exams_vtu2025_v1_")
                || k.equals(AttendancePortal.AUTO_SYNC_KEY)
                || k.equals(ResultsPortal.ENABLED_KEY)) return "boolean";
        if (k.equals("focus_blocked_packages")) return "set";
        return "";
    }
    static void export(Context c, OutputStream output) throws Exception {
        JSONObject root = new JSONObject().put("format", "discipline-study").put("version", 1);
        JSONObject prefs = new JSONObject();
        for (Map.Entry<String, ?> entry : Prefs.get(c).getAll().entrySet()) {
            String kind = type(entry.getKey()); if (kind.isEmpty()) continue;
            Object value = entry.getValue();
            if (value instanceof Set) value = new JSONArray((Set<?>) value);
            prefs.put(entry.getKey(), new JSONObject().put("type", kind).put("value", value));
        }
        root.put("preferences", prefs);
        Set<String> files = new HashSet<>(); JSONArray library = StudyLibrary.all(c);
        for (int i = 0; i < library.length(); i++) {
            JSONObject item = library.optJSONObject(i); if (item == null) continue;
            if (!"file".equals(item.optString("type"))) continue;
            Uri uri = Uri.parse(item.optString("uri"));
            if (!LibraryFiles.own(c, uri)) throw new IOException("Make older linked books available offline before exporting a complete backup.");
            files.add(uri.getLastPathSegment());
        }
        try (ZipOutputStream zip = new ZipOutputStream(output)) {
            zip.putNextEntry(new ZipEntry("workspace.json")); zip.write(root.toString().getBytes(StandardCharsets.UTF_8)); zip.closeEntry();
            long total = 0;
            for (String name : files) {
                File file = new File(LibraryFiles.directory(c), name);
                if (!file.isFile()) throw new IOException("An offline book is missing. Repair or remove its entry before exporting.");
                total += file.length(); if (total > MAX) throw new IOException("Backup is larger than 200 MB");
                zip.putNextEntry(new ZipEntry("library/" + name));
                try (InputStream in = new FileInputStream(file)) { transfer(in, zip, LibraryFiles.MAX_FILE); }
                zip.closeEntry();
            }
        }
    }
    static void restore(Context c, InputStream input) throws Exception {
        File stage = new File(c.getCacheDir(), "restore-" + UUID.randomUUID());
        if (!stage.mkdir()) throw new IOException("Cannot prepare restore");
        Map<String, File> imported = new HashMap<>(); java.util.List<File> installed = new ArrayList<>(); boolean committed = false;
        JSONObject root = null; long total = 0;
        try {
            try (ZipInputStream zip = new ZipInputStream(input)) {
                ZipEntry entry;
                while ((entry = zip.getNextEntry()) != null) {
                    if (entry.getName().equals("workspace.json")) {
                        if (root != null) throw new IOException("Duplicate backup manifest");
                        ByteArrayOutputStream bytes = new ByteArrayOutputStream(); transfer(zip, bytes, 8 * 1024 * 1024);
                        root = new JSONObject(bytes.toString("UTF-8"));
                    } else if (entry.getName().startsWith("library/") && LibraryFiles.validName(entry.getName().substring(8))) {
                        String name = entry.getName().substring(8);
                        if (imported.size() >= 500 || imported.containsKey(name)) throw new IOException("Invalid file list");
                        File file = new File(stage, name);
                        try (OutputStream out = new FileOutputStream(file)) { total += transfer(zip, out, Math.min(LibraryFiles.MAX_FILE, MAX - total)); }
                        imported.put(name, file);
                    } else throw new IOException("Unrecognized backup entry");
                    zip.closeEntry();
                }
            }
            if (root == null || !"discipline-study".equals(root.optString("format")) || root.optInt("version") != 1) throw new IOException("Choose a Semestra study backup");
            JSONObject values = root.getJSONObject("preferences");
            if (values.length() > 10000) throw new IOException("Backup contains too many settings");
            // Validate the entire manifest before changing preferences or permanent files.
            for (Iterator<String> keys = values.keys(); keys.hasNext();) {
                String key = keys.next(), expected = type(key); JSONObject item = values.getJSONObject(key);
                if (expected.isEmpty() || !expected.equals(item.optString("type"))) throw new IOException("Unsupported setting in backup");
                Object value = item.get("value");
                boolean valid = expected.equals("string") ? value instanceof String
                        : expected.equals("boolean") ? value instanceof Boolean
                        : expected.equals("set") ? value instanceof JSONArray : value instanceof Number;
                if (!valid) throw new IOException("Invalid setting value");
                if (expected.equals("string") && ((String) value).startsWith("[")) new JSONArray((String) value);
                if (expected.equals("string") && ((String) value).startsWith("{")) new JSONObject((String) value);
                if (key.equals("study_semester") && (item.getInt("value") < 1 || item.getInt("value") > 8)) throw new IOException("Invalid semester");
                if (key.startsWith("reader_") && key.endsWith("_page") && item.getInt("value") < 0) throw new IOException("Invalid reading position");
                if (key.startsWith("reader_") && key.endsWith("_marks")) {
                    JSONArray marks = item.getJSONArray("value");
                    for (int m = 0; m < marks.length(); m++) {
                        String mark = marks.getString(m);
                        if (!mark.matches("[1-9][0-9]{0,7}")) throw new IOException("Invalid PDF bookmark");
                    }
                }
            }
            JSONArray library = values.has("personal_library_v1") ? new JSONArray(values.getJSONObject("personal_library_v1").getString("value")) : new JSONArray();
            for (int i = 0; i < library.length(); i++) {
                JSONObject item = library.getJSONObject(i); Uri uri = Uri.parse(item.optString("uri"));
                if (LibraryFiles.own(c, uri) && !imported.containsKey(uri.getLastPathSegment())) throw new IOException("A book is missing from this backup");
            }
            // Save a rollback archive before applying an incoming backup.
            File rollback = new File(c.getFilesDir(), "before-restore.zip");
            try (OutputStream out = new FileOutputStream(rollback)) { export(c, out); }
            Map<String, String> renamed = new HashMap<>();
            for (Map.Entry<String, File> entry : imported.entrySet()) {
                String name = UUID.randomUUID() + entry.getKey().substring(entry.getKey().lastIndexOf('.'));
                File target = new File(LibraryFiles.directory(c), name);
                if (!entry.getValue().renameTo(target)) throw new IOException("Cannot restore book");
                installed.add(target);
                renamed.put(entry.getKey(), name);
            }
            for (int i = 0; i < library.length(); i++) {
                JSONObject item = library.getJSONObject(i); Uri uri = Uri.parse(item.optString("uri"));
                if (LibraryFiles.own(c, uri)) {
                    String restoredUri = LibraryFiles.uri(c, renamed.get(uri.getLastPathSegment())).toString();
                    for (String suffix : new String[]{"_page", "_marks"}) {
                        String oldKey = BundledPdfReader.preferenceKey(uri.toString()) + suffix;
                        if (values.has(oldKey)) values.put(BundledPdfReader.preferenceKey(restoredUri) + suffix, values.get(oldKey));
                    }
                    item.put("uri", restoredUri).put("offline", true);
                }
            }
            if (values.has("personal_library_v1")) values.getJSONObject("personal_library_v1").put("value", library.toString());
            SharedPreferences.Editor edit = Prefs.get(c).edit();
            for (Iterator<String> keys = values.keys(); keys.hasNext();) {
                String key = keys.next(); JSONObject item = values.getJSONObject(key);
                switch (type(key)) {
                    case "string": edit.putString(key, item.getString("value")); break;
                    case "int": edit.putInt(key, item.getInt("value")); break;
                    case "long": edit.putLong(key, item.getLong("value")); break;
                    case "boolean": edit.putBoolean(key, item.getBoolean("value")); break;
                    case "set": Set<String> set = new HashSet<>(); JSONArray array = item.getJSONArray("value"); for (int j = 0; j < array.length(); j++) set.add(array.getString(j)); edit.putStringSet(key, set); break;
                }
            }
            if (!edit.commit()) throw new IOException("Could not save restored settings");
            StudyAlarms.syncAll(c);
            StudyAlarmsWidget.updateAll(c);
            AttendanceSyncScheduler.schedule(c);
            committed = true;
        } finally {
            if (!committed) for (File file : installed) file.delete();
            File[] files = stage.listFiles(); if (files != null) for (File file : files) file.delete(); stage.delete();
        }
    }
    private static long transfer(InputStream in, OutputStream out, long max) throws IOException {
        byte[] buffer = new byte[32768]; long total = 0; int count;
        while ((count = in.read(buffer)) != -1) { total += count; if (total > max) throw new IOException("Backup or file is too large"); out.write(buffer, 0, count); }
        return total;
    }
}
