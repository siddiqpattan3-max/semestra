package com.scrollguard.focus;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/** Profile-scoped SGPA, CGPA, and CIE internal marks tracker for engineering students. */
final class GpaCalculator {
    static final String[] GRADES = {"O", "A+", "A", "B+", "B", "C", "P", "F"};
    static final String[] GRADE_DESCRIPTIONS = {
            "O · 10 pts (90–100%)",
            "A+ · 9 pts (80–89%)",
            "A · 8 pts (70–79%)",
            "B+ · 7 pts (60–69%)",
            "B · 6 pts (55–59%)",
            "C · 5 pts (50–54%)",
            "P · 4 pts (40–49%)",
            "F · 0 pts (<40%)"
    };

    private GpaCalculator() { }

    static String subjectsKey(Context c) { return "gpa_subjects_v1_" + StudyCatalog.selectionKey(c); }
    static String priorKey(Context c) { return "gpa_prior_v1_" + StudyCatalog.selectionKey(c); }

    static JSONArray subjects(Context c) {
        try { return new JSONArray(Prefs.get(c).getString(subjectsKey(c), "[]")); }
        catch (Exception ignored) { return new JSONArray(); }
    }

    static void saveSubjects(Context c, JSONArray list) {
        Prefs.get(c).edit().putString(subjectsKey(c), list.toString()).apply();
        SupabaseClient.syncAllSilentIfSignedIn(c);
    }

    static JSONObject prior(Context c) {
        try { return new JSONObject(Prefs.get(c).getString(priorKey(c), "{}")); }
        catch (Exception ignored) { return new JSONObject(); }
    }

    /** Returns formatted VTU SEE marks (out of 100) needed per grade given CIE out of 50. */
    static String seeTargetSummary(int cieOutOf50) {
        int cie = Math.max(0, Math.min(50, cieOutOf50));
        int[] cutoffs = {90, 80, 70, 60, 55, 50, 40};
        String[] labels = {"O (10)", "A+ (9)", "A (8)", "B+ (7)", "B (6)", "C (5)", "P (4)"};
        StringBuilder sb = new StringBuilder();
        sb.append("CIE: ").append(cie).append("/50  (min 35/100 in SEE required)\n");
        for (int i = 0; i < cutoffs.length; i++) {
            int see50Needed = Math.max(18, cutoffs[i] - cie);
            int see100Needed = see50Needed * 2;
            if (see100Needed < 35) see100Needed = 35;
            sb.append(labels[i]).append(": ");
            if (see100Needed > 100) sb.append("Not reachable (needs ").append(see100Needed).append("/100)\n");
            else sb.append(see100Needed).append("/100 in SEE\n");
        }
        return sb.toString().trim();
    }

    static void savePrior(Context c, double priorCredits, double priorCgpa, double targetCgpa) {
        try {
            JSONObject obj = new JSONObject()
                    .put("priorCredits", Math.max(0, Math.min(300, priorCredits)))
                    .put("priorCgpa", Math.max(0, Math.min(10, priorCgpa)))
                    .put("targetCgpa", Math.max(0, Math.min(10, targetCgpa)));
            Prefs.get(c).edit().putString(priorKey(c), obj.toString()).apply();
        } catch (Exception ignored) { }
    }

    static boolean saveSubject(Context c, String id, String code, String name, double credits, String grade, int cie) {
        String cleanName = name == null ? "" : name.trim();
        if (cleanName.isEmpty() || cleanName.length() > 100 || credits <= 0 || credits > 20) return false;
        String cleanCode = code == null ? "" : code.trim();
        String cleanGrade = gradePoints(grade) >= 0 ? grade : "A";
        int boundedCie = cie < 0 ? -1 : Math.min(50, cie);
        JSONArray all = subjects(c);
        try {
            if (id != null && !id.isEmpty()) {
                for (int i = 0; i < all.length(); i++) {
                    JSONObject item = all.optJSONObject(i);
                    if (item != null && id.equals(item.optString("id"))) {
                        item.put("code", cleanCode).put("name", cleanName)
                                .put("credits", credits).put("grade", cleanGrade).put("cie", boundedCie);
                        saveSubjects(c, all);
                        return true;
                    }
                }
            }
            if (all.length() >= 30) return false;
            all.put(new JSONObject()
                    .put("id", UUID.randomUUID().toString())
                    .put("code", cleanCode)
                    .put("name", cleanName)
                    .put("credits", credits)
                    .put("grade", cleanGrade)
                    .put("cie", boundedCie));
            saveSubjects(c, all);
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    static void removeSubject(Context c, String id) {
        JSONArray all = subjects(c);
        for (int i = all.length() - 1; i >= 0; i--) {
            JSONObject item = all.optJSONObject(i);
            if (item != null && id.equals(item.optString("id"))) all.remove(i);
        }
        saveSubjects(c, all);
    }

    static int importFromSemester(Context c) {
        List<JSONObject> semesterSubjects = EngineeringPlanner.subjects(c);
        JSONArray existing = subjects(c);
        Set<String> seen = new HashSet<>();
        for (int i = 0; i < existing.length(); i++) {
            JSONObject item = existing.optJSONObject(i);
            if (item == null) continue;
            String code = item.optString("code").trim().toLowerCase(Locale.ROOT);
            String name = item.optString("name").trim().toLowerCase(Locale.ROOT);
            if (!code.isEmpty()) seen.add(code);
            if (!name.isEmpty()) seen.add(name);
        }
        int added = 0;
        for (JSONObject sub : semesterSubjects) {
            String code = sub.optString("code").trim();
            String name = sub.optString("name").trim();
            if (name.isEmpty()) continue;
            if ((!code.isEmpty() && seen.contains(code.toLowerCase(Locale.ROOT)))
                    || seen.contains(name.toLowerCase(Locale.ROOT))) continue;
            double defaultCredits = defaultCreditsFor(code, name);
            if (saveSubject(c, "", code, name, defaultCredits, "A+", -1)) {
                added++;
                if (!code.isEmpty()) seen.add(code.toLowerCase(Locale.ROOT));
                seen.add(name.toLowerCase(Locale.ROOT));
            }
        }
        return added;
    }

    /** Returns default VTU 2025 Semester 3 credits when known, else 1 for labs and 4 for theory. */
    static double defaultCreditsFor(String code, String name) {
        String normalizedCode = code == null ? "" : code.trim().toUpperCase(Locale.ROOT);
        String normalizedName = name == null ? "" : name.trim().toLowerCase(Locale.ROOT);
        switch (normalizedCode) {
            case "1BCS304":
            case "1BCS305":
                return 3.0;
            case "1BCP308":
            case "1BCSL306":
            case "1BCSL307A":
            case "1BAIL307A":
                return 1.0;
            case "1BCS301":
            case "1BMATCS301":
            case "1BCS302":
            case "1BCS303":
                return 4.0;
            default:
                boolean isLab = normalizedName.contains("lab") || normalizedCode.contains("L");
                return isLab ? 1.0 : 4.0;
        }
    }

    static double gradePoints(String grade) {
        if (grade == null) return -1;
        switch (grade.trim().toUpperCase(Locale.ROOT)) {
            case "O": return 10.0;
            case "A+": return 9.0;
            case "A": return 8.0;
            case "B+": return 7.0;
            case "B": return 6.0;
            case "C": return 5.0;
            case "P": return 4.0;
            case "F": return 0.0;
            default: return -1;
        }
    }

    static double totalCredits(JSONArray list) {
        if (list == null) return 0;
        double credits = 0;
        for (int i = 0; i < list.length(); i++) {
            JSONObject item = list.optJSONObject(i);
            if (item != null) credits += Math.max(0, item.optDouble("credits", 0));
        }
        return credits;
    }

    static double calculateSgpa(JSONArray list) {
        if (list == null) return 0;
        double weighted = 0, credits = 0;
        for (int i = 0; i < list.length(); i++) {
            JSONObject item = list.optJSONObject(i);
            if (item == null) continue;
            double c = Math.max(0, item.optDouble("credits", 0));
            double gp = Math.max(0, gradePoints(item.optString("grade", "F")));
            if (c > 0) {
                weighted += c * gp;
                credits += c;
            }
        }
        return credits <= 0 ? 0 : weighted / credits;
    }

    static double calculateCgpa(double priorCredits, double priorCgpa, JSONArray current) {
        double curCredits = totalCredits(current);
        double curSgpa = calculateSgpa(current);
        double pCredits = Math.max(0, priorCredits);
        double pCgpa = Math.max(0, Math.min(10, priorCgpa));
        double total = pCredits + curCredits;
        if (total <= 0) return 0;
        return (pCredits * pCgpa + curCredits * curSgpa) / total;
    }

    /** Returns required SGPA in the current semester to achieve targetCgpa, or -1 if invalid credits. */
    static double requiredSgpaForTarget(double priorCredits, double priorCgpa, double currentCredits, double targetCgpa) {
        if (currentCredits <= 0) return -1;
        double pCredits = Math.max(0, priorCredits);
        double pCgpa = Math.max(0, Math.min(10, priorCgpa));
        return (targetCgpa * (pCredits + currentCredits) - pCredits * pCgpa) / currentCredits;
    }
}
