package com.scrollguard.focus;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Results portal link configuration, manual-only snapshot storage, and AITM Results parser. */
final class ResultsPortal {
    static final String DEFAULT_URL = "https://results.aitm.edu.in/";
    static final String ENABLED_KEY = "results_feature_enabled_v1";
    static final String SYNC_STATUS_KEY = "official_results_sync_status";
    static final String EXPAND_SEMESTERS_JS = "(function(){var btns=document.querySelectorAll('button,[role=\"button\"]');var n=0;for(var i=0;i<btns.length;i++){var b=btns[i];var t=(b.innerText||'').trim();if(/^Semester\\s+\\d+/im.test(t)){var exp=b.getAttribute('aria-expanded');if(exp==='false'||(exp===null&&t.indexOf('SGPA')>=0&&b.nextElementSibling&&b.nextElementSibling.offsetHeight===0)){b.click();n++;}}}return n;})()";
    static final String EXTRACT_PAYLOAD_JS = "(function(){var out={bodyText:document.body?document.body.innerText:'',tables:[]};var tbls=document.querySelectorAll('table');for(var i=0;i<tbls.length;i++){var rows=[];var trs=tbls[i].querySelectorAll('tr');for(var r=0;r<trs.length;r++){var cells=[];var tds=trs[r].querySelectorAll('th,td');for(var c=0;c<tds.length;c++){cells.push((tds[c].innerText||'').trim());}if(cells.length>0)rows.push(cells);}if(rows.length>0)out.tables.push(rows);}return JSON.stringify(out);})()";

    private static final Pattern CODE_PATTERN = Pattern.compile("^(?:[0-9]{1,2}[A-Z]{2,}[0-9]{2,}[A-Z0-9]*|[A-Z]{2,}[0-9]{2,}[A-Z0-9]*)$");
    private static final Pattern SEM_HEADER_PATTERN = Pattern.compile("^Semester\\s+(\\d+)$", Pattern.CASE_INSENSITIVE);
    private static final Pattern NUMBER_PATTERN = Pattern.compile("^\\d+(?:\\.\\d+)?$");

    private ResultsPortal() { }

    static String urlKey(Context context) {
        return "official_results_url_" + StudyCatalog.selectionKey(context);
    }

    static String snapshotKey(Context context) {
        return "official_results_snapshot_v1_" + StudyCatalog.selectionKey(context);
    }

    static String portalUrl(Context context) {
        String saved = Prefs.get(context).getString(urlKey(context), "").trim();
        return saved.isEmpty() ? DEFAULT_URL : saved;
    }

    static String lastSyncStatus(Context context) {
        return Prefs.get(context).getString(SYNC_STATUS_KEY, "");
    }

    static boolean isEnabled(Context context) {
        return Prefs.get(context).getBoolean(ENABLED_KEY, true);
    }

    static void setEnabled(Context context, boolean enabled) {
        Prefs.get(context).edit().putBoolean(ENABLED_KEY, enabled).apply();
    }

    static void setLastSyncStatus(Context context, String status) {
        Prefs.get(context).edit().putString(SYNC_STATUS_KEY, status == null ? "" : status).apply();
    }

    static void openPortal(Context context) {
        MiniBrowserActivity.openPortal(context, portalUrl(context), "AITM Results", MiniBrowserActivity.MODE_RESULTS);
    }

    static void editLinkDialog(Activity activity, Runnable onSaved) {
        LinearLayout form = new LinearLayout(activity);
        form.setOrientation(LinearLayout.VERTICAL);
        int pad = Math.round(18 * activity.getResources().getDisplayMetrics().density);
        form.setPadding(pad, pad / 2, pad, 0);

        EditText urlInput = new EditText(activity);
        urlInput.setHint(DEFAULT_URL);
        urlInput.setText(portalUrl(activity));
        urlInput.setSingleLine(true);
        form.addView(urlInput);

        AlertDialog dialog = new AlertDialog.Builder(activity)
                .setTitle("Results portal link")
                .setMessage("Opened when you tap Portal ↗ on the Results page. Session cookies stay saved locally.")
                .setView(form)
                .setNegativeButton("Cancel", null)
                .setNeutralButton("Reset default", (d, w) -> {
                    Prefs.get(activity).edit()
                            .putString(urlKey(activity), DEFAULT_URL)
                            .remove("official_results_last_url_" + StudyCatalog.selectionKey(activity))
                            .apply();
                    Toast.makeText(activity, "Reset to default results portal", Toast.LENGTH_SHORT).show();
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
                    .remove("official_results_last_url_" + StudyCatalog.selectionKey(activity))
                    .apply();
            dialog.dismiss();
            Toast.makeText(activity, "Saved results link", Toast.LENGTH_SHORT).show();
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

    static boolean parseAndSavePayload(Context context, String rawJson, String pageUrl) {
        if (rawJson == null || rawJson.trim().isEmpty()) return false;
        try {
            JSONObject payload = new JSONObject(rawJson);
            String bodyText = payload.optString("bodyText", "");
            JSONArray tables = payload.optJSONArray("tables");
            JSONObject existing = snapshot(context);
            JSONObject merged = mergeParsedSnapshot(existing, bodyText, tables, pageUrl, System.currentTimeMillis());
            if (merged == null) return false;
            Prefs.get(context).edit().putString(snapshotKey(context), merged.toString()).apply();
            SupabaseClient.syncAllSilentIfSignedIn(context);
            return true;
        } catch (JSONException ignored) {
            return false;
        }
    }

    static JSONObject mergeParsedSnapshot(JSONObject existing, String bodyText, JSONArray tables,
                                            String pageUrl, long timestampMillis) {
        if (bodyText == null || bodyText.trim().isEmpty()) return null;
        List<String> lines = cleanLines(bodyText);
        if (lines.isEmpty()) return null;

        JSONObject result;
        try {
            result = existing != null && existing.length() > 0
                    ? new JSONObject(existing.toString())
                    : new JSONObject();
        } catch (JSONException ignored) {
            result = new JSONObject();
        }

        double oldCgpa = existing != null ? existing.optDouble("cgpa", -1) : -1;
        int oldBacklogs = existing != null ? existing.optInt("backlogs", -1) : -1;
        int oldCleared = existing != null ? existing.optInt("subjectsCleared", -1) : -1;
        long oldUpdatedAt = existing != null ? existing.optLong("updatedAt", 0L) : 0L;

        boolean foundAny = false;
        for (int i = 0; i < lines.size(); i++) {
            String cur = lines.get(i);
            String next = i + 1 < lines.size() ? lines.get(i + 1) : "";
            String prev = i > 0 ? lines.get(i - 1) : "";

            if (cur.contains("·") && cur.toLowerCase(Locale.ROOT).contains("sem")) {
                putSafe(result, "studentMeta", cur);
                if (i > 0 && !lines.get(i - 1).contains("Student")) putSafe(result, "studentName", lines.get(i - 1));
            }
            // Match both "3.52" followed by "CGPA" and "CGPA" followed by "3.52"
            if ("CGPA".equalsIgnoreCase(cur) && isNumber(prev)) {
                putSafe(result, "cgpa", Double.parseDouble(prev));
                foundAny = true;
            } else if ("CGPA".equalsIgnoreCase(cur) && isNumber(next)) {
                putSafe(result, "cgpa", Double.parseDouble(next));
                foundAny = true;
            } else if ("Backlogs".equalsIgnoreCase(cur) && isInteger(prev)) {
                putSafe(result, "backlogs", Integer.parseInt(prev));
                foundAny = true;
            } else if ("Credits Earned".equalsIgnoreCase(cur) && isNumber(prev)) {
                putSafe(result, "creditsEarned", Double.parseDouble(prev));
            } else if ("Subjects Cleared".equalsIgnoreCase(cur) && isInteger(prev)) {
                putSafe(result, "subjectsCleared", Integer.parseInt(prev));
                foundAny = true;
            } else if ("Subjects Failed".equalsIgnoreCase(cur) && isInteger(prev)) {
                putSafe(result, "subjectsFailed", Integer.parseInt(prev));
            } else if ("Best SGPA".equalsIgnoreCase(cur) && isNumber(prev)) {
                putSafe(result, "bestSgpa", Double.parseDouble(prev));
            }
        }

        // Parse Active Backlogs cards: Code -> Subject -> "Sem X · Attempt Y"
        int activeStart = indexOfIgnoreCase(lines, "Active Backlogs");
        int semStart = indexOfIgnoreCase(lines, "Semester Results");
        if (activeStart >= 0) {
            int limit = semStart > activeStart ? semStart : lines.size();
            JSONArray activeBacklogs = new JSONArray();
            for (int i = activeStart + 1; i + 2 < limit; i++) {
                String code = lines.get(i);
                if (!CODE_PATTERN.matcher(code).matches()) continue;
                String subject = lines.get(i + 1);
                String meta = lines.get(i + 2);
                if (meta.toLowerCase(Locale.ROOT).contains("sem") || meta.toLowerCase(Locale.ROOT).contains("attempt")) {
                    JSONObject item = new JSONObject();
                    putSafe(item, "code", code);
                    putSafe(item, "subject", subject);
                    putSafe(item, "meta", meta);
                    activeBacklogs.put(item);
                    foundAny = true;
                    i += 2;
                }
            }
            putSafe(result, "activeBacklogs", activeBacklogs);
        }

        // Parse Semester accordion headers: "Semester 2" -> "9 subj · 8 cleared · 1 failed" -> "3.95" -> "SGPA"
        Map<Integer, JSONObject> semMap = new LinkedHashMap<>();
        for (int i = 0; i < lines.size(); i++) {
            Matcher m = SEM_HEADER_PATTERN.matcher(lines.get(i));
            if (!m.matches()) continue;
            int semNum = Integer.parseInt(m.group(1));
            JSONObject semObj = new JSONObject();
            putSafe(semObj, "semester", semNum);
            String summary = "";
            double sgpa = -1;
            for (int j = i + 1; j < Math.min(lines.size(), i + 6); j++) {
                String probe = lines.get(j);
                if (probe.toLowerCase(Locale.ROOT).contains("subj")) summary = probe;
                if ("SGPA".equalsIgnoreCase(probe) && j > i + 1 && isNumber(lines.get(j - 1))) {
                    sgpa = Double.parseDouble(lines.get(j - 1));
                    break;
                }
            }
            putSafe(semObj, "summary", summary);
            putSafe(semObj, "sgpa", sgpa);
            putSafe(semObj, "subjects", new JSONArray());
            semMap.put(semNum, semObj);
            foundAny = true;
        }

        // Attach parsed table rows (Code | Subject | Int | Ext | Total | Grade | GP | Result | Session)
        if (tables != null) {
            List<JSONArray> semesterTables = new ArrayList<>();
            for (int t = 0; t < tables.length(); t++) {
                JSONArray rows = tables.optJSONArray(t);
                if (rows == null || rows.length() == 0) continue;
                JSONArray parsedRows = new JSONArray();
                for (int r = 0; r < rows.length(); r++) {
                    JSONArray cells = rows.optJSONArray(r);
                    if (cells == null || cells.length() < 8) continue;
                    String code = cells.optString(0).trim();
                    if ("Code".equalsIgnoreCase(code) || !CODE_PATTERN.matcher(code).matches()) continue;
                    JSONObject rowObj = new JSONObject();
                    putSafe(rowObj, "code", code);
                    putSafe(rowObj, "subject", cells.optString(1).trim());
                    putSafe(rowObj, "internal", cells.optString(2).trim());
                    putSafe(rowObj, "external", cells.optString(3).trim());
                    putSafe(rowObj, "total", cells.optString(4).trim());
                    putSafe(rowObj, "grade", cells.optString(5).trim());
                    putSafe(rowObj, "gp", cells.optString(6).trim());
                    putSafe(rowObj, "result", cells.optString(7).trim());
                    putSafe(rowObj, "session", cells.length() > 8 ? cells.optString(8).trim() : "");
                    parsedRows.put(rowObj);
                    foundAny = true;
                }
                if (parsedRows.length() > 0) semesterTables.add(parsedRows);
            }

            List<JSONObject> semList = new ArrayList<>(semMap.values());
            for (int idx = 0; idx < semList.size() && idx < semesterTables.size(); idx++) {
                putSafe(semList.get(idx), "subjects", semesterTables.get(idx));
            }
        }

        if (!semMap.isEmpty()) {
            JSONArray sems = new JSONArray();
            for (JSONObject s : semMap.values()) sems.put(s);
            putSafe(result, "semesters", sems);
        }

        if (!foundAny) return null;

        double newCgpa = result.optDouble("cgpa", -1);
        int newBacklogs = result.optInt("backlogs", -1);
        int newCleared = result.optInt("subjectsCleared", -1);
        if (oldUpdatedAt > 0 && (Math.abs(oldCgpa - newCgpa) > 0.001 || oldBacklogs != newBacklogs || oldCleared != newCleared)) {
            JSONObject prev = new JSONObject();
            putSafe(prev, "cgpa", oldCgpa);
            putSafe(prev, "backlogs", oldBacklogs);
            putSafe(prev, "subjectsCleared", oldCleared);
            putSafe(prev, "updatedAt", oldUpdatedAt);
            putSafe(result, "previous", prev);
        }

        putSafe(result, "updatedAt", timestampMillis);
        if (pageUrl != null && !pageUrl.trim().isEmpty()) putSafe(result, "portalUrl", pageUrl.trim());
        return result;
    }

    private static List<String> cleanLines(String rawText) {
        List<String> out = new ArrayList<>();
        for (String line : rawText.split("\\r?\\n")) {
            String trimmed = line.trim();
            if (!trimmed.isEmpty()) out.add(trimmed);
        }
        return out;
    }

    private static int indexOfIgnoreCase(List<String> lines, String needle) {
        for (int i = 0; i < lines.size(); i++) if (needle.equalsIgnoreCase(lines.get(i))) return i;
        return -1;
    }

    private static boolean isNumber(String value) {
        return value != null && NUMBER_PATTERN.matcher(value.trim()).matches();
    }

    private static boolean isInteger(String value) {
        if (value == null || value.trim().isEmpty()) return false;
        String s = value.trim();
        for (int i = 0; i < s.length(); i++) if (!Character.isDigit(s.charAt(i))) return false;
        return true;
    }

    private static void putSafe(JSONObject obj, String key, Object value) {
        try { obj.put(key, value); } catch (JSONException ignored) { }
    }
}
