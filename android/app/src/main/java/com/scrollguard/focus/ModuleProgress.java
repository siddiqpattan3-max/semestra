package com.scrollguard.focus;

import android.content.Context;
import java.util.Locale;

/** Tracks Module 1-5 exam preparation readiness per subject for the active semester profile. */
final class ModuleProgress {
    private ModuleProgress() { }

    private static String prefKey(Context c, String subjectKey) {
        String clean = (subjectKey == null ? "" : subjectKey.trim().toLowerCase(Locale.US))
                .replaceAll("[^a-z0-9]", "_");
        return "module_ready_" + StudyCatalog.selectionKey(c) + "_" + clean;
    }

    static boolean isDone(Context c, String subjectKey, int module) {
        if (module < 1 || module > 5) return false;
        int mask = Prefs.get(c).getInt(prefKey(c, subjectKey), 0);
        return (mask & (1 << (module - 1))) != 0;
    }

    static boolean toggle(Context c, String subjectKey, int module) {
        if (module < 1 || module > 5) return false;
        String key = prefKey(c, subjectKey);
        int mask = Prefs.get(c).getInt(key, 0);
        int bit = 1 << (module - 1);
        int next = mask ^ bit;
        Prefs.get(c).edit().putInt(key, next).apply();
        return (next & bit) != 0;
    }

    static int completedCount(Context c, String subjectKey) {
        int mask = Prefs.get(c).getInt(prefKey(c, subjectKey), 0);
        return Integer.bitCount(mask & 0x1F);
    }
}
