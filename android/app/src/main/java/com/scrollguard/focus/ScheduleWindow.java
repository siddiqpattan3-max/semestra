package com.scrollguard.focus;

import java.time.LocalDateTime;

/** Weekly windows use ISO weekday bits: Monday = 1, Sunday = 64. End is exclusive. */
final class ScheduleWindow {
    static boolean active(int days, int start, int end, LocalDateTime now) {
        if (start < 0 || end < 0 || start >= 1440 || end >= 1440 || start == end) return false;
        int minute = now.getHour() * 60 + now.getMinute();
        int weekday = now.getDayOfWeek().getValue();
        if (start < end) return selected(days, weekday) && minute >= start && minute < end;
        if (minute >= start) return selected(days, weekday);
        return minute < end && selected(days, weekday == 1 ? 7 : weekday - 1);
    }
    private static boolean selected(int days, int day) { return (days & (1 << (day - 1))) != 0; }
}
