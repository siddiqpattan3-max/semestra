package com.scrollguard.focus;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.Map;
import java.util.TreeMap;

/** One-time, editable import of the student's photographed Sep-Dec 2026 college calendar.
 * This is not a statewide or VTU-wide holiday list. Exam/event colours are not holidays. */
final class AcademicHolidays {
    static final String PREF_WEEKLY_SWAP = "weekly_holiday_sunday_mode";
    static String marker(Context c) { return "academic_holidays_photo_v1_" + StudyCatalog.selectionKey(c); }
    static String dec2026SwapMarker(Context c) { return "academic_holidays_dec2026_swap_v1_" + StudyCatalog.selectionKey(c); }

    static boolean isWeeklyHolidaySwapActive(Context c) {
        return Prefs.get(c).getBoolean(PREF_WEEKLY_SWAP, false);
    }

    static void setWeeklyHolidaySwapActive(Context c, boolean sundayHoliday) {
        Prefs.get(c).edit().putBoolean(PREF_WEEKLY_SWAP, sundayHoliday).apply();
    }

    static boolean isAutoFridayHolidayEntry(String name) {
        return "Friday holiday".equalsIgnoreCase(name == null ? "" : name.trim());
    }

    static int effectiveTimetableDay(Context c, LocalDate date) {
        if (isWeeklyHolidaySwapActive(c) && date.getDayOfWeek() == DayOfWeek.FRIDAY) {
            return DayOfWeek.SUNDAY.getValue();
        }
        return date.getDayOfWeek().getValue();
    }

    static synchronized void ensureImported(Context c) {
        if (!EngineeringPlanner.suppliedProfile(c) || Prefs.get(c).getBoolean(marker(c), false)) return;
        String key = WorkspaceData.key(c, "holidays");
        try {
            JSONArray saved = new JSONArray(Prefs.get(c).getString(key, "[]"));
            Map<LocalDate, String> dates = new TreeMap<>();
            // Only the visible teaching-term range; no repeating rule beyond this calendar.
            for (LocalDate d = LocalDate.of(2026, 9, 7); !d.isAfter(LocalDate.of(2026, 12, 30)); d = d.plusDays(1)) {
                if (d.getDayOfWeek() == DayOfWeek.FRIDAY) dates.put(d, "Friday holiday");
                if (d.getDayOfWeek() == DayOfWeek.SATURDAY && (d.getDayOfMonth() <= 7 || d.getDayOfMonth() >= 15 && d.getDayOfMonth() <= 21))
                    dates.put(d, d.getDayOfMonth() <= 7 ? "First Saturday holiday" : "Third Saturday holiday");
            }
            dates.put(LocalDate.of(2026, 9, 14), "Ganesh Chaturthi");
            dates.put(LocalDate.of(2026, 10, 2), "Gandhi Jayanthi / Friday holiday");
            dates.put(LocalDate.of(2026, 10, 10), "Mahalaya Amavasye");
            dates.put(LocalDate.of(2026, 10, 20), "Mahanavami / Ayudha Pooja");
            dates.put(LocalDate.of(2026, 10, 21), "Vijayadashami");
            dates.put(LocalDate.of(2026, 10, 25), "Valmiki Jayanthi");
            dates.put(LocalDate.of(2026, 11, 1), "Kannada Rajyotsava");
            dates.put(LocalDate.of(2026, 11, 8), "Naraka Chaturdashi");
            dates.put(LocalDate.of(2026, 11, 10), "Balipadyami / Deepavali");
            dates.put(LocalDate.of(2026, 12, 25), "Christmas / Friday holiday");
            for (Map.Entry<LocalDate, String> date : dates.entrySet()) {
                boolean covered = false;
                for (int i = 0; i < saved.length(); i++) {
                    JSONObject h = saved.optJSONObject(i); if (h == null) continue;
                    try {
                        if (!date.getKey().isBefore(LocalDate.parse(h.optString("start"))) && !date.getKey().isAfter(LocalDate.parse(h.optString("end")))) { covered = true; break; }
                    } catch (RuntimeException ignored) { }
                }
                if (!covered) saved.put(new JSONObject().put("name", date.getValue()).put("start", date.getKey().toString())
                        .put("end", date.getKey().toString()).put("source", "College calendar photo: Sep-Dec 2026"));
            }
            Prefs.get(c).edit().putString(key, saved.toString()).putBoolean(marker(c), true).apply();
        } catch (Exception ignored) { /* Preserve unparseable existing data rather than overwrite it. */ }
    }
}
