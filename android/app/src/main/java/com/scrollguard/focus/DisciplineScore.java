package com.scrollguard.focus;

import android.content.Context;
import org.json.JSONArray;
import org.json.JSONObject;
import java.time.LocalDate;

/** Transparent 0-100 daily discipline score across focus, habits, deadlines, and restraint. */
final class DisciplineScore {
    static final class Result {
        final int score;
        final int focusPts, focusMax;
        final int habitPts, habitMax;
        final int taskPts, taskMax;
        final int restraintPts, restraintMax;
        final String tier;

        Result(int score, int focusPts, int focusMax, int habitPts, int habitMax,
               int taskPts, int taskMax, int restraintPts, int restraintMax) {
            this.score = score;
            this.focusPts = focusPts;
            this.focusMax = focusMax;
            this.habitPts = habitPts;
            this.habitMax = habitMax;
            this.taskPts = taskPts;
            this.taskMax = taskMax;
            this.restraintPts = restraintPts;
            this.restraintMax = restraintMax;
            this.tier = score >= 85 ? "Exam ready"
                    : score >= 65 ? "Strong momentum"
                    : score >= 40 ? "Steady study"
                    : "Getting started";
        }
    }

    private DisciplineScore() { }

    static Result compute(Context c, LocalDate today) {
        int goal = Math.max(1, Prefs.get(c).getInt("daily_focus_goal", 180));
        int achieved = FocusEngine.dailyMinutes(c);
        int focusMax = 40;
        int focusPts = Math.min(focusMax, (int) Math.round(40.0 * achieved / goal));

        int totalHabits = DisciplineHabits.totalCount(c);
        int habitMax = totalHabits > 0 ? 20 : 0;
        int habitPts = totalHabits > 0 ? (int) Math.round(20.0 * DisciplineHabits.doneTodayCount(c, today) / totalHabits) : 0;

        int relevantTasks = 0, completedRelevant = 0;
        JSONArray tasks = WorkspaceData.tasks(c);
        for (int i = 0; i < tasks.length(); i++) {
            JSONObject t = tasks.optJSONObject(i);
            if (t == null) continue;
            try {
                LocalDate due = LocalDate.parse(t.optString("due"));
                if (!due.isAfter(today)) {
                    relevantTasks++;
                    if (t.optBoolean("done")) completedRelevant++;
                }
            } catch (Exception ignored) { }
        }
        int taskMax = relevantTasks > 0 ? 25 : 0;
        int taskPts = relevantTasks > 0 ? (int) Math.round(25.0 * completedRelevant / relevantTasks) : 0;

        int restraintMax = 15;
        int pauses = Prefs.pausesToday(c);
        long videos = Prefs.videosSeenToday(c);
        int penalty = pauses * 3 + (int) (videos / 5);
        int restraintPts = Math.max(0, restraintMax - penalty);

        int earned = focusPts + habitPts + taskPts + restraintPts;
        int possible = Math.max(1, focusMax + habitMax + taskMax + restraintMax);
        int score = Math.max(0, Math.min(100, (int) Math.round(100.0 * earned / possible)));
        return new Result(score, focusPts, focusMax, habitPts, habitMax, taskPts, taskMax, restraintPts, restraintMax);
    }
}
