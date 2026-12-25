package com.scrollguard.focus;

import org.json.JSONArray;
import org.json.JSONObject;
import java.util.Locale;

final class TimetableImport {
    private TimetableImport() { }
    static JSONArray parse(String raw) throws Exception {
        String value = raw == null ? "" : raw.trim();
        JSONArray source;
        if (value.startsWith("[")) source = new JSONArray(value);
        else if (value.startsWith("{")) source = new JSONObject(value).getJSONArray("timetable");
        else source = csv(value);
        if (source.length() == 0 || source.length() > 250) throw new IllegalArgumentException("Timetable must contain 1–250 classes");
        JSONArray result = new JSONArray();
        for (int i = 0; i < source.length(); i++) {
            JSONObject input = source.optJSONObject(i); if (input == null) throw new IllegalArgumentException("Invalid row " + (i + 1));
            int day = day(input.opt("day")); int start = minute(input.opt("start")), end = minute(input.opt("end"));
            String title = input.optString("title").trim();
            if (day < 1 || day > 7 || start < 0 || end <= start || end > 1440 || title.isEmpty() || title.length() > 120)
                throw new IllegalArgumentException("Invalid class at row " + (i + 1));
            result.put(new JSONObject().put("day", day).put("start", start).put("end", end).put("title", title)
                    .put("lab", input.optBoolean("lab") || title.toLowerCase(Locale.ROOT).contains("lab")));
        }
        return result;
    }
    private static JSONArray csv(String raw) throws Exception {
        JSONArray result = new JSONArray(); String[] lines = raw.split("\\r?\\n");
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].trim().isEmpty()) continue; String[] cells = lines[i].split(",", -1);
            if (i == 0 && cells[0].trim().equalsIgnoreCase("day")) continue;
            if (cells.length < 4) throw new IllegalArgumentException("CSV needs day,title,start,end,lab");
            result.put(new JSONObject().put("day", cells[0].trim()).put("title", cells[1].trim())
                    .put("start", cells[2].trim()).put("end", cells[3].trim())
                    .put("lab", cells.length > 4 && (cells[4].trim().equalsIgnoreCase("true") || cells[4].trim().equalsIgnoreCase("lab"))));
        }
        return result;
    }
    private static int day(Object value) {
        if (value instanceof Number) return ((Number) value).intValue();
        String s = String.valueOf(value).trim().toLowerCase(Locale.ROOT);
        String[] names = {"mon", "tue", "wed", "thu", "fri", "sat", "sun"};
        for (int i = 0; i < names.length; i++) if (s.startsWith(names[i])) return i + 1;
        try { return Integer.parseInt(s); } catch (Exception e) { return -1; }
    }
    private static int minute(Object value) {
        if (value instanceof Number) return ((Number) value).intValue();
        String[] parts = String.valueOf(value).trim().split(":");
        try { return Integer.parseInt(parts[0]) * 60 + Integer.parseInt(parts[1]); } catch (Exception e) { return -1; }
    }
}
