package com.scrollguard.focus;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONObject;

import java.util.Locale;

/**
 * Stores optional student college/USN/portal details from Registration and derives
 * auto-login credentials for Attendance (attendancex.expo.app) and Results (results.aitm.edu.in).
 */
final class PortalCredentials {
    private static final String KEY_FULL_NAME = "portal_full_name_v1";
    private static final String KEY_USN = "portal_usn_v1";
    private static final String KEY_COLLEGE = "portal_college_v1";
    private static final String KEY_ATT_EMAIL = "portal_att_email_v1";
    private static final String KEY_ATT_PASS = "portal_att_pass_v1";

    private PortalCredentials() { }

    static void save(Context context, String fullName, String usn, String college,
                     String attendanceEmail, String attendancePass) {
        SharedPreferences.Editor ed = Prefs.get(context).edit();
        if (fullName != null && !fullName.trim().isEmpty()) {
            ed.putString(KEY_FULL_NAME, fullName.trim());
        }
        if (usn != null && !usn.trim().isEmpty()) {
            ed.putString(KEY_USN, usn.trim().toUpperCase(Locale.ROOT));
        }
        if (college != null && !college.trim().isEmpty()) {
            ed.putString(KEY_COLLEGE, college.trim());
        }
        if (attendanceEmail != null && !attendanceEmail.trim().isEmpty()) {
            ed.putString(KEY_ATT_EMAIL, attendanceEmail.trim());
        }
        if (attendancePass != null && !attendancePass.isEmpty()) {
            ed.putString(KEY_ATT_PASS, attendancePass);
        }
        ed.apply();
    }

    static String fullName(Context context) {
        String s = Prefs.get(context).getString(KEY_FULL_NAME, "");
        return s.isEmpty() ? SupabaseClient.userName(context) : s;
    }

    static String usn(Context context) {
        return Prefs.get(context).getString(KEY_USN, "");
    }

    static String attendanceEmail(Context context) {
        return deriveAttendanceEmail(usn(context), Prefs.get(context).getString(KEY_ATT_EMAIL, ""));
    }

    static String attendancePassword(Context context) {
        return Prefs.get(context).getString(KEY_ATT_PASS, "");
    }

    /** Derives results.aitm.edu.in username: USN in lowercase (e.g. 2ab25ci008). */
    static String deriveResultsUsername(String usn) {
        return usn == null ? "" : usn.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * Derives results.aitm.edu.in password: first 2 letters of name in UPPERCASE
     * followed by last 3 characters of USN (e.g. Abubacker + 2AB25CI008 -> AB008).
     */
    static String deriveResultsPassword(String fullName, String usn) {
        String letters = fullName == null ? "" : fullName.replaceAll("[^A-Za-z]", "").toUpperCase(Locale.ROOT);
        String cleanUsn = usn == null ? "" : usn.trim().toUpperCase(Locale.ROOT);
        if (letters.length() < 2 || cleanUsn.length() < 3) return "";
        return letters.substring(0, 2) + cleanUsn.substring(cleanUsn.length() - 3);
    }

    /** Derives college attendance email if not explicitly provided (e.g. 2ab25ci008@anjuman.edu.in). */
    static String deriveAttendanceEmail(String usn, String explicitEmail) {
        if (explicitEmail != null && !explicitEmail.trim().isEmpty()) return explicitEmail.trim();
        String lower = deriveResultsUsername(usn);
        if (lower.startsWith("2ab") && lower.length() >= 8) {
            return lower + "@anjuman.edu.in";
        }
        return "";
    }

    /** Returns JS snippet to auto-fill login forms once per page load, or empty if no credentials saved. */
    static String buildAutoFillScript(Context context, String portalMode) {
        String user = "";
        String pass = "";
        if (MiniBrowserActivity.MODE_RESULTS.equals(portalMode)) {
            String u = usn(context);
            user = deriveResultsUsername(u);
            pass = deriveResultsPassword(fullName(context), u);
        } else if (MiniBrowserActivity.MODE_ATTENDANCE.equals(portalMode)) {
            user = attendanceEmail(context);
            pass = attendancePassword(context);
        }
        if (user.isEmpty() || pass.isEmpty()) return "";

        String uJson = JSONObject.quote(user);
        String pJson = JSONObject.quote(pass);
        return "(function(){"
                + "if(window.__semestraAutoFilled) return;"
                + "var pw=document.querySelector('input[type=\"password\"]');"
                + "if(!pw) return;"
                + "var inputs=Array.from(document.querySelectorAll('input'));"
                + "var usr=inputs.find(function(i){"
                + "  var t=(i.type||'text').toLowerCase();"
                + "  return t==='email'||t==='text'||t==='tel';"
                + "});"
                + "if(!usr) return;"
                + "window.__semestraAutoFilled=true;"
                + "var setter=Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype,'value').set;"
                + "function fill(el,val){"
                + "  setter.call(el,val);"
                + "  el.dispatchEvent(new Event('input',{bubbles:true}));"
                + "  el.dispatchEvent(new Event('change',{bubbles:true}));"
                + "}"
                + "fill(usr," + uJson + ");"
                + "fill(pw," + pJson + ");"
                + "setTimeout(function(){"
                + "  var btn=document.querySelector('button[type=\"submit\"],input[type=\"submit\"],button');"
                + "  if(btn && !btn.disabled) btn.click();"
                + "}, 350);"
                + "})();";
    }
}
