package com.scrollguard.focus;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.DateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Direct official attendance launcher, portal link config, and snapshot collector/analyzer. */
final class AttendancePortal {
    static final String DEFAULT_URL = "https://attendancex.expo.app/auth";
    static final String AUTO_SYNC_KEY = "attendance_auto_sync_v1";
    static final String SYNC_STATUS_KEY = "official_attendance_sync_status";

    private static final Pattern PCT_PATTERN = Pattern.compile("^(\\d{1,3})%$");
    private static final Pattern OF_CLASSES_PATTERN = Pattern.compile("^(\\d+)\\s+of\\s+(\\d+)\\s+classes$", Pattern.CASE_INSENSITIVE);
    private static final Pattern CODE_PATTERN = Pattern.compile("^(?:[0-9]{1,2}[A-Z]{2,}[0-9]{2,}[A-Z0-9]*|[A-Z]{2,}[0-9]{2,}[A-Z0-9]*)$");
    private static final Pattern RECENT_CODE_DATE = Pattern.compile("^([A-Za-z0-9]{4,16}),\\s*(.+)$");

    private AttendancePortal() { }

    static String appKey(Context context) {
        return "official_attendance_app_" + StudyCatalog.selectionKey(context);
    }

    static String urlKey(Context context) {
        return "official_attendance_url_" + StudyCatalog.selectionKey(context);
    }

    static String snapshotKey(Context context) {
        return "official_attendance_snapshot_v1_" + StudyCatalog.selectionKey(context);
    }

    static String portalUrl(Context context) {
        String saved = Prefs.get(context).getString(urlKey(context), "").trim();
        return saved.isEmpty() ? DEFAULT_URL : saved;
    }

    static String customAppPackage(Context context) {
        return Prefs.get(context).getString(appKey(context), "").trim();
    }

    static boolean isAutoSyncEnabled(Context context) {
        return Prefs.get(context).getBoolean(AUTO_SYNC_KEY, true);
    }

    static void setAutoSyncEnabled(Context context, boolean enabled) {
        Prefs.get(context).edit().putBoolean(AUTO_SYNC_KEY, enabled).apply();
        AttendanceSyncScheduler.schedule(context);
    }

    static String lastSyncStatus(Context context) {
        return Prefs.get(context).getString(SYNC_STATUS_KEY, "");
    }

    static void setLastSyncStatus(Context context, String status) {
        Prefs.get(context).edit().putString(SYNC_STATUS_KEY, status == null ? "" : status).apply();
    }

    /** Opens the official attendance website directly in MiniBrowserActivity (or chosen app if explicitly set). */
    static void openDirect(Context context) {
        String appPackage = customAppPackage(context);
        String savedUrl = Prefs.get(context).getString(urlKey(context), "").trim();
        if (!appPackage.isEmpty() && savedUrl.isEmpty()) {
            Intent launch = context.getPackageManager().getLaunchIntentForPackage(appPackage);
            if (launch != null) {
                try {
                    if (!(context instanceof Activity)) launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                    context.startActivity(launch);
                    return;
                } catch (Exception ignored) { }
            }
        }
        MiniBrowserActivity.open(context, portalUrl(context), "Official attendance", true);
    }

    static void editLinkDialog(Activity activity, Runnable onSaved) {
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(18 * activity.getResources().getDisplayMetrics().density);
        form.setPadding(pad, pad / 2, pad, 0);

        EditText urlInput = new EditText(activity);
        urlInput.setHint("https://attendancex.expo.app/auth");
        urlInput.setText(portalUrl(activity));
        urlInput.setSingleLine(true);
        form.addView(urlInput);

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("Official attendance link")
                .setMessage("Tapping Official attendance opens this HTTPS portal directly inside Semestra's mini browser with saved login cookies.")
                .setView(form)
                .setNegativeButton("Cancel", null)
                .setNeutralButton("Reset default", (d, w) -> {
                    Prefs.get(activity).edit()
                            .putString(urlKey(activity), DEFAULT_URL)
                            .remove("official_attendance_last_url_" + StudyCatalog.selectionKey(activity))
                            .apply();
                    Toast.makeText(activity, "Reset to default attendance portal", Toast.LENGTH_SHORT).show();
                    if (onSaved != null) onSaved.run();
                })
                .setPositiveButton("Save", null)
                .create();
        dialog.setOnShowListener(shown -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String candidate = urlInput.getText().toString().trim();
            if (!MiniBrowserActivity.isHttpsUrl(candidate)) {
                urlInput.setError("Enter a complete https:// address");
                return;
            }
            Prefs.get(activity).edit()
                    .putString(urlKey(activity), candidate)
                    .remove("official_attendance_last_url_" + StudyCatalog.selectionKey(activity))
                    .apply();
            dialog.dismiss();
            Toast.makeText(activity, "Saved attendance link", Toast.LENGTH_SHORT).show();
            if (onSaved != null) onSaved.run();
        }));
        dialog.show();
    }

    static JSONObject snapshot(Context context) {
        String raw = Prefs.get(context).getString(snapshotKey(context), "");
        if (raw.isEmpty()) return new JSONObject();
        try {
            return new JSONObject(raw);
        } catch (JSONException ignored) {
            return new JSONObject();
        }
    }

    /** Parses visible portal text (e.g. attendancex.expo.app Home, Subjects, or Subject Detail) and persists merged snapshot. */
    static boolean parseAndSaveText(Context context, String rawText, String pageUrl) {
        if (rawText == null || rawText.trim().isEmpty()) return false;
        JSONObject existing = snapshot(context);
        JSONObject parsed = mergeParsedSnapshot(existing, rawText, pageUrl, System.currentTimeMillis());
        if (parsed == null) return false;
        Prefs.get(context).edit().putString(snapshotKey(context), parsed.toString()).apply();
        SupabaseClient.syncAllSilentIfSignedIn(context);
        return true;
    }

    static JSONObject mergeParsedSnapshot(JSONObject existing, String rawText, String pageUrl, long timestampMillis) {
        List<String> lines = cleanLines(rawText);
        if (lines.isEmpty()) return null;

        JSONObject result;
        try {
            result = existing != null && existing.length() > 0
                    ? new JSONObject(existing.toString())
                    : new JSONObject();
        } catch (JSONException ignored) {
            result = new JSONObject();
        }

        boolean foundAny = false;
        int oldAttended = existing != null ? existing.optInt("attended", -1) : -1;
        int oldTotal = existing != null ? existing.optInt("total", -1) : -1;
        int oldPercent = existing != null ? existing.optInt("overallPercent", -1) : -1;
        long oldUpdatedAt = existing != null ? existing.optLong("updatedAt", 0L) : 0L;

        // 1. Parse Home overview summary ("Attendance" -> "85%" -> "50 of 59 classes")
        //    OR Subject Detail screen ("Overview" + "SELECT PERIOD" -> accurate per-subject attendance)
        boolean isDetailScreen = containsLine(lines, "Overview") && containsLine(lines, "SELECT PERIOD");
        Integer detailPct = null;
        int[] detailCounts = null;
        int detailPresent = -1;
        int detailAbsent = -1;
        for (int i = 0; i < lines.size(); i++) {
            if (!"Attendance".equalsIgnoreCase(lines.get(i))) continue;
            Integer pct = i + 1 < lines.size() ? parsePercent(lines.get(i + 1)) : null;
            int[] counts = i + 2 < lines.size() ? parseOfClasses(lines.get(i + 2)) : null;
            if (pct != null && counts != null) {
                if (isDetailScreen) {
                    detailPct = pct;
                    detailCounts = counts;
                } else {
                    putSafe(result, "overallPercent", pct);
                    putSafe(result, "attended", counts[0]);
                    putSafe(result, "total", counts[1]);
                    putSafe(result, "absent", Math.max(0, counts[1] - counts[0]));
                    foundAny = true;
                }
                break;
            }
        }

        for (int i = 0; i < lines.size() - 1; i++) {
            String cur = lines.get(i);
            String next = lines.get(i + 1);
            if ("Present".equalsIgnoreCase(cur) && isDigits(next) && i + 2 < lines.size()
                    && lines.get(i + 2).toLowerCase(Locale.ROOT).contains("classes attended")) {
                if (isDetailScreen) detailPresent = Integer.parseInt(next);
                else {
                    putSafe(result, "attended", Integer.parseInt(next));
                    foundAny = true;
                }
            } else if ("Absent".equalsIgnoreCase(cur) && isDigits(next) && i + 2 < lines.size()
                    && lines.get(i + 2).toLowerCase(Locale.ROOT).contains("classes missed")) {
                if (isDetailScreen) detailAbsent = Integer.parseInt(next);
                else {
                    putSafe(result, "absent", Integer.parseInt(next));
                    foundAny = true;
                }
            } else if (cur.toLowerCase(Locale.ROOT).contains("classes in a row")) {
                if (!isDetailScreen) putSafe(result, "streakText", cur);
            } else if (cur.toLowerCase(Locale.ROOT).contains("this week")) {
                if (!isDetailScreen) putSafe(result, "weekSummary", cur);
            } else if (cur.toLowerCase(Locale.ROOT).contains("on duty")) {
                if (!isDetailScreen) putSafe(result, "odLeaveSummary", cur);
            } else if (cur.toUpperCase(Locale.ROOT).startsWith("USN ")) {
                putSafe(result, "studentUsn", cur.substring(4).trim());
            }
        }

        if (isDetailScreen) {
            if (detailCounts == null && detailPresent >= 0 && detailAbsent >= 0) {
                int tot = detailPresent + detailAbsent;
                detailCounts = new int[]{detailPresent, tot};
                if (detailPct == null && tot > 0) detailPct = Math.round(detailPresent * 100f / tot);
            }
            if (detailCounts != null && detailPct != null) {
                if (updateSubjectFromDetail(result, lines, detailPct, detailCounts[0], detailCounts[1])) {
                    foundAny = true;
                }
            }
        }

        // 2. Parse Subjects tab cards: [pct or —] -> [Subject Name] -> [CODE] -> [X of Y classes | no classes yet]
        Map<String, JSONObject> subjectMap = new LinkedHashMap<>();
        JSONArray prevSubjects = result.optJSONArray("subjects");
        if (prevSubjects != null) {
            for (int i = 0; i < prevSubjects.length(); i++) {
                JSONObject s = prevSubjects.optJSONObject(i);
                if (s != null && !s.optString("code").isEmpty()) subjectMap.put(s.optString("code"), s);
            }
        }
        int parsedSubjectsCount = 0;
        for (int i = 0; i + 3 < lines.size(); i++) {
            String pctLine = lines.get(i);
            Integer pct = parsePercent(pctLine);
            boolean dash = "—".equals(pctLine) || "-".equals(pctLine);
            if (pct == null && !dash) continue;

            String nameLine = lines.get(i + 1);
            String codeLine = lines.get(i + 2);
            String countLine = lines.get(i + 3);
            if (!CODE_PATTERN.matcher(codeLine).matches()) continue;

            int[] counts = parseOfClasses(countLine);
            boolean noClasses = "no classes yet".equalsIgnoreCase(countLine);
            if (counts == null && !noClasses) continue;

            JSONObject sub = new JSONObject();
            putSafe(sub, "code", codeLine);
            putSafe(sub, "name", nameLine);
            putSafe(sub, "attended", counts == null ? 0 : counts[0]);
            putSafe(sub, "total", counts == null ? 0 : counts[1]);
            putSafe(sub, "percent", pct == null ? -1 : pct);
            putSafe(sub, "statusText", countLine);
            subjectMap.put(codeLine, sub);
            parsedSubjectsCount++;
            foundAny = true;
            i += 3;
        }
        if (parsedSubjectsCount > 0) {
            JSONArray mergedSubjects = new JSONArray();
            for (JSONObject s : subjectMap.values()) mergedSubjects.put(s);
            putSafe(result, "subjects", mergedSubjects);
        }

        // 3. Parse Recent classes list on Home tab: [Subject Name] -> [CODE, Day Date] -> [Present|Absent|On duty|Leave]
        int recentIdx = indexOfIgnoreCase(lines, "Recent classes");
        if (recentIdx >= 0) {
            JSONArray recent = new JSONArray();
            for (int i = recentIdx + 1; i + 2 < lines.size(); i++) {
                String status = lines.get(i + 2);
                if (!isAttendanceStatus(status)) continue;
                Matcher m = RECENT_CODE_DATE.matcher(lines.get(i + 1));
                if (!m.matches()) continue;
                JSONObject item = new JSONObject();
                putSafe(item, "subject", lines.get(i));
                putSafe(item, "code", m.group(1));
                putSafe(item, "date", m.group(2));
                putSafe(item, "status", status);
                recent.put(item);
                foundAny = true;
                if (recent.length() >= 15) break;
                i += 2;
            }
            if (recent.length() > 0) putSafe(result, "recentClasses", recent);
        }

        if (!foundAny) return null;

        int newAttended = result.optInt("attended", -1);
        int newTotal = result.optInt("total", -1);
        int newPercent = result.optInt("overallPercent", -1);
        if (oldUpdatedAt > 0 && (oldAttended != newAttended || oldTotal != newTotal || oldPercent != newPercent)) {
            JSONObject prev = new JSONObject();
            putSafe(prev, "attended", oldAttended);
            putSafe(prev, "total", oldTotal);
            putSafe(prev, "overallPercent", oldPercent);
            putSafe(prev, "updatedAt", oldUpdatedAt);
            putSafe(result, "previous", prev);
        }

        putSafe(result, "updatedAt", timestampMillis);
        if (pageUrl != null && !pageUrl.trim().isEmpty()) putSafe(result, "portalUrl", pageUrl.trim());
        return result;
    }

    /** Classes you can miss and stay >= 75% (0 or positive), or negative if below 75%. */
    static int safeBunkBuffer(int attended, int total) {
        if (total <= 0) return 0;
        if (attended * 100 < 75 * total) return 0;
        return Math.max(0, (int) Math.floor((attended / 0.75) - total));
    }

    /** Consecutive classes needed to reach >= 75% if currently below 75%. */
    static int classesNeededFor75(int attended, int total) {
        if (total <= 0 || attended * 100 >= 75 * total) return 0;
        return Math.max(1, (int) Math.ceil((0.75 * total - attended) / 0.25));
    }

    static String formatTimestamp(long millis) {
        if (millis <= 0) return "Never";
        return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(new Date(millis));
    }

    private static boolean updateSubjectFromDetail(JSONObject result, List<String> lines, int pct, int attended, int total) {
        JSONArray subjects = result.optJSONArray("subjects");
        if (subjects == null || subjects.length() == 0) return false;
        int matchedIdx = -1;
        int headerScan = Math.min(lines.size(), 15);
        for (int i = 0; i < headerScan && matchedIdx < 0; i++) {
            String line = lines.get(i).trim();
            for (int s = 0; s < subjects.length(); s++) {
                JSONObject sub = subjects.optJSONObject(s);
                if (sub == null) continue;
                String code = sub.optString("code", "").trim();
                String name = sub.optString("name", "").trim();
                if ((!code.isEmpty() && line.equalsIgnoreCase(code))
                        || (!name.isEmpty() && line.equalsIgnoreCase(name))) {
                    matchedIdx = s;
                    break;
                }
            }
        }
        if (matchedIdx < 0) return false;
        JSONObject sub = subjects.optJSONObject(matchedIdx);
        putSafe(sub, "attended", attended);
        putSafe(sub, "total", total);
        putSafe(sub, "percent", pct);
        putSafe(sub, "statusText", attended + " of " + total + " classes");
        int sumAttended = 0;
        int sumTotal = 0;
        for (int s = 0; s < subjects.length(); s++) {
            JSONObject item = subjects.optJSONObject(s);
            if (item == null) continue;
            sumAttended += Math.max(0, item.optInt("attended", 0));
            sumTotal += Math.max(0, item.optInt("total", 0));
        }
        if (sumTotal > 0) {
            putSafe(result, "attended", sumAttended);
            putSafe(result, "total", sumTotal);
            putSafe(result, "absent", Math.max(0, sumTotal - sumAttended));
            putSafe(result, "overallPercent", Math.round(sumAttended * 100f / sumTotal));
        }
        return true;
    }

    private static List<String> cleanLines(String rawText) {
        List<String> out = new ArrayList<>();
        for (String line : rawText.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty()) out.add(trimmed);
        }
        return out;
    }

    private static boolean containsLine(List<String> lines, String needle) {
        for (String line : lines) if (needle.equalsIgnoreCase(line)) return true;
        return false;
    }

    private static int indexOfIgnoreCase(List<String> lines, String needle) {
        for (int i = 0; i < lines.size(); i++) if (needle.equalsIgnoreCase(lines.get(i))) return i;
        return -1;
    }

    private static Integer parsePercent(String line) {
        Matcher m = PCT_PATTERN.matcher(line);
        if (!m.matches()) return null;
        try {
            int val = Integer.parseInt(m.group(1));
            return val >= 0 && val <= 100 ? val : null;
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static int[] parseOfClasses(String line) {
        Matcher m = OF_CLASSES_PATTERN.matcher(line);
        if (!m.matches()) return null;
        try {
            return new int[]{Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2))};
        } catch (NumberFormatException ignored) {
            return null;
        }
    }

    private static boolean isDigits(String value) {
        if (value == null || value.isEmpty()) return false;
        for (int i = 0; i < value.length(); i++) if (!Character.isDigit(value.charAt(i))) return false;
        return true;
    }

    private static boolean isAttendanceStatus(String line) {
        return "Present".equalsIgnoreCase(line)
                || "Absent".equalsIgnoreCase(line)
                || "On duty".equalsIgnoreCase(line)
                || "OD".equalsIgnoreCase(line)
                || "Leave".equalsIgnoreCase(line);
    }

    private static void putSafe(JSONObject obj, String key, Object value) {
        try { obj.put(key, value); } catch (JSONException ignored) { }
    }
}
