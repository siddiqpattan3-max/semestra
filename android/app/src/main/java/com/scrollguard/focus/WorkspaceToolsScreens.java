package com.scrollguard.focus;

import android.app.AlertDialog;
import android.app.TimePickerDialog;
import android.appwidget.AppWidgetManager;
import android.content.ComponentName;
import android.content.Intent;
import android.graphics.Color;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.DateFormat;
import java.time.LocalDate;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Visual Insights, Daily Discipline Habits, and Engineering SGPA/CGPA/CIE tools. */
final class WorkspaceToolsScreens {
    private static final int INK = 0xff0f172a, MUTED = 0xff64748b, ACCENT = 0xff4f46e5, SOFT = 0xffeef2ff;
    private static final int GREEN_BG = 0xffe9f5dc, GREEN_INK = 0xff3f6d2b;
    private final MainActivity a;

    WorkspaceToolsScreens(MainActivity activity) { this.a = activity; }

    private Button softButton(LinearLayout p, String title, Runnable run) {
        a.spacer(p, 8);
        Button b = a.button(title, SOFT, INK);
        p.addView(b);
        b.setOnClickListener(v -> run.run());
        return b;
    }

    private LinearLayout form() {
        LinearLayout f = new LinearLayout(a);
        f.setOrientation(LinearLayout.VERTICAL);
        f.setPadding(a.dp(18), a.dp(10), a.dp(18), a.dp(10));
        return f;
    }

    private EditText input(LinearLayout p, String hint, String value) {
        EditText t = a.field(hint);
        t.setText(value);
        a.spacer(p, 8);
        p.addView(t);
        return t;
    }

    void insights(LinearLayout p) {
        LocalDate today = LocalDate.now();
        int goal = Math.max(1, Prefs.get(a).getInt("daily_focus_goal", 180));
        int daily = FocusEngine.dailyMinutes(a);
        int weekly = FocusEngine.weeklyMinutes(a);
        int totalMins = FocusEngine.totalMinutes(a);
        int streak = FocusEngine.streakDays(a);
        int bestStreak = FocusEngine.longestStreakDays(a);
        int sessions = FocusEngine.completedSessions(a);
        DisciplineScore.Result score = DisciplineScore.compute(a, today);

        // Hero Study Readiness card
        LinearLayout hero = a.card(p);
        hero.setBackground(a.gradientRounded(0xff171a38, 0xff574bc4, 26));
        hero.setElevation(a.dp(3));
        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(a.text("STUDY READINESS", 10, 0xffbceb78, true), new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(a.pill(score.tier.toUpperCase(Locale.ROOT), 0x2fbceb78, 0xffefffd8));
        hero.addView(top);
        a.spacer(hero, 10);
        LinearLayout scoreRow = new LinearLayout(a);
        scoreRow.setGravity(Gravity.BOTTOM);
        scoreRow.addView(a.text(String.valueOf(score.score), 44, Color.WHITE, true));
        TextView outOf = a.text(" / 100", 16, 0xffdedcf6, false);
        outOf.setPadding(a.dp(4), 0, 0, a.dp(8));
        scoreRow.addView(outOf);
        hero.addView(scoreRow);
        a.spacer(hero, 8);
        StringBuilder breakdown = new StringBuilder();
        breakdown.append("Focus ").append(score.focusPts).append("/").append(score.focusMax);
        if (score.habitMax > 0) breakdown.append("  ·  Routine ").append(score.habitPts).append("/").append(score.habitMax);
        if (score.taskMax > 0) breakdown.append("  ·  Tasks ").append(score.taskPts).append("/").append(score.taskMax);
        breakdown.append("  ·  Shield ").append(score.restraintPts).append("/").append(score.restraintMax);
        hero.addView(a.text(breakdown.toString(), 12, 0xffdedcf6, false));
        a.spacer(hero, 12);
        LinearLayout quickMetrics = new LinearLayout(a);
        heroStat(quickMetrics, daily + "m", "today");
        heroStat(quickMetrics, weekly + "m", "this week");
        heroStat(quickMetrics, streak + "d", "streak");
        heroStat(quickMetrics, Prefs.videosSeenToday(a) + "", "videos today");
        hero.addView(quickMetrics);
        a.spacer(hero, 10);
        Button shareStreakBtn = a.button("📣 Share Streak to Study Feed", 0x2fbceb78, Color.WHITE);
        shareStreakBtn.setTextSize(12);
        shareStreakBtn.setOnClickListener(v -> {
            if (!SupabaseClient.isSignedIn(a)) {
                Toast.makeText(a, "Sign in to Cloud Account first to share on Feed", Toast.LENGTH_SHORT).show();
                a.openWorkspace("Cloud account");
                return;
            }
            shareStreakBtn.setEnabled(false);
            String caption = "📊 Study Readiness: " + score.score + "/100 (" + score.tier + ") · 🔥 "
                    + streak + "-day streak · ⏱️ " + daily + " min focused today!";
            CommunityClient.createStudyPost(a, caption, "General", "", "", "", (ok, msg) -> {
                shareStreakBtn.setEnabled(true);
                Toast.makeText(a, ok ? "Shared to Study Feed!" : msg, Toast.LENGTH_SHORT).show();
                if (ok) {
                    CommunityScreen.openTabFromShortcut("Feed");
                    a.openWorkspace("Community");
                }
            });
        });
        hero.addView(shareStreakBtn);
        a.spacer(hero, 12);
        int goalPct = Math.min(100, Math.round((daily * 100f) / goal));
        LinearLayout goalRow = new LinearLayout(a);
        goalRow.addView(a.text("Daily goal: " + daily + " / " + goal + " min", 12, Color.WHITE, true),
                new LinearLayout.LayoutParams(0, -2, 1));
        goalRow.addView(a.text(goalPct + "%", 12, 0xffbceb78, true));
        hero.addView(goalRow);
        a.spacer(hero, 5);
        addProgressBar(hero, Math.min(1f, (float) daily / goal), 0xffbceb78);

        // Unified Academic & Semester Snapshot (Attendance + CGPA + Modules + Tasks)
        a.spacer(p, 12);
        LinearLayout acadCard = a.card(p);
        acadCard.addView(a.text("Academic snapshot", 19, INK, true));
        a.spacer(acadCard, 4);
        acadCard.addView(a.text("Live progress across your classes, exams, syllabus modules, and tasks.", 12, MUTED, false));
        a.spacer(acadCard, 10);
        int attPct = AttendancePortal.snapshot(a).optInt("overallPercent", -1);
        double cgpaVal = ResultsPortal.snapshot(a).optDouble("cgpa", -1);
        List<JSONObject> semSubjects = EngineeringPlanner.subjects(a);
        int totalMods = semSubjects.size() * 5;
        int readyMods = 0;
        for (JSONObject sub : semSubjects) {
            String key = sub.optString("code", "").trim();
            if (key.isEmpty()) key = sub.optString("name", "");
            readyMods += ModuleProgress.completedCount(a, key);
        }
        int openTasks = WorkspaceData.sortedTasks(a, false).size();
        int doneTasks = WorkspaceData.sortedTasks(a, true).size();
        LinearLayout acadRow = new LinearLayout(a);
        heroStatLight(acadRow, attPct >= 0 ? attPct + "%" : "--", "Attendance", () -> a.openWorkspace("Attendance"));
        heroStatLight(acadRow, cgpaVal >= 0 ? String.format(Locale.US, "%.2f", cgpaVal) : "--", "CGPA",
                () -> a.openWorkspace(ResultsPortal.isEnabled(a) ? "Results" : "GPA & CIE"));
        heroStatLight(acadRow, totalMods > 0 ? readyMods + "/" + totalMods : "0", "Modules", null);
        heroStatLight(acadRow, doneTasks + "/" + (doneTasks + openTasks), "Tasks done", () -> a.openWorkspace("Planner"));
        acadCard.addView(acadRow);

        // 84-Day (12-Week) Consistency Heatmap (GitHub / YPT style)
        a.spacer(p, 12);
        LinearLayout heatCard = a.card(p);
        int[] last84 = new int[84];
        int activeDays84 = 0;
        for (int i = 0; i < 84; i++) {
            LocalDate d = today.minusDays(83 - i);
            int m = Prefs.get(a).getInt("focus_engine_daily_" + d, 0);
            last84[i] = m;
            if (m > 0) activeDays84++;
        }
        LinearLayout heatHead = new LinearLayout(a);
        heatHead.setGravity(Gravity.CENTER_VERTICAL);
        heatHead.addView(a.text("12-week consistency", 19, INK, true), new LinearLayout.LayoutParams(0, -2, 1));
        heatHead.addView(a.pill(activeDays84 + " ACTIVE DAYS", GREEN_BG, GREEN_INK));
        heatCard.addView(heatHead);
        a.spacer(heatCard, 4);
        heatCard.addView(a.text("Each square is 1 day over the last 84 days. Darker green = closer to your " + goal + "m goal.", 12, MUTED, false));
        a.spacer(heatCard, 10);
        StudyHeatmapView heatmap = new StudyHeatmapView(a);
        heatmap.setData(last84, goal);
        heatCard.addView(heatmap, new LinearLayout.LayoutParams(-1, a.dp(116)));
        a.spacer(heatCard, 6);
        TextView legend = a.text("Less  □ ▢ ▤ ▦ ■  More", 10, MUTED, false);
        legend.setGravity(Gravity.END);
        heatCard.addView(legend);

        // Consistency, Week-over-Week & Achievement Badges
        a.spacer(p, 12);
        LinearLayout stats = a.card(p);
        stats.addView(a.text("Milestones & badges", 19, INK, true));
        a.spacer(stats, 8);
        int prevWeek = 0;
        for (int i = 7; i < 14; i++) {
            prevWeek += Prefs.get(a).getInt("focus_engine_daily_" + today.minusDays(i), 0);
        }
        String wowText;
        if (prevWeek > 0) {
            int diffPct = Math.round(((weekly - prevWeek) * 100f) / prevWeek);
            wowText = (diffPct >= 0 ? "↑ +" + diffPct : "↓ " + diffPct) + "% vs last week (" + prevWeek + "m)";
        } else {
            wowText = weekly > 0 ? "First tracked week: " + weekly + "m" : "Complete a focus session to start weekly tracking";
        }
        String totalLabel = totalMins >= 60 ? (totalMins / 60) + "h " + (totalMins % 60) + "m" : totalMins + " min";
        stats.addView(a.text("Total focus: " + totalLabel + "  ·  " + sessions + (sessions == 1 ? " session" : " sessions"), 14, INK, false));
        a.spacer(stats, 4);
        stats.addView(a.text(wowText + "  ·  Best streak: " + bestStreak + "d", 12, MUTED, false));
        a.spacer(stats, 10);
        LinearLayout badgeRow = new LinearLayout(a);
        addMilestoneBadge(badgeRow, "First Focus", sessions >= 1);
        addMilestoneBadge(badgeRow, "3d Streak", bestStreak >= 3);
        addMilestoneBadge(badgeRow, "10h Club", totalMins >= 600);
        addMilestoneBadge(badgeRow, "Goal Met", daily >= goal);
        stats.addView(badgeRow);
        softButton(stats, "Daily study routine (" + DisciplineHabits.doneTodayCount(a, today)
                + "/" + DisciplineHabits.totalCount(a) + ")", () -> a.openWorkspace("Habits"));
        softButton(stats, "Compare with classmates (Supabase)", () -> a.openWorkspace("Cloud account"));
        softButton(stats, "Copy weekly study report", () -> {
            String report = String.format(Locale.US,
                    "Semestra Study Report\nReadiness: %d/100 (%s)\nToday: %dm / %dm goal · This week: %dm\nStreak: %dd (Best: %dd) · Completed sessions: %d",
                    score.score, score.tier, daily, goal, weekly, streak, bestStreak, sessions);
            android.content.ClipboardManager cm = (android.content.ClipboardManager) a.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
            if (cm != null) {
                cm.setPrimaryClip(android.content.ClipData.newPlainText("Semestra Study Report", report));
                Toast.makeText(a, "Weekly study report copied", Toast.LENGTH_SHORT).show();
            }
        });

        // 7-day bar chart + aligned table
        a.spacer(p, 12);
        LinearLayout chartCard = a.card(p);
        LinearLayout chartHead = new LinearLayout(a);
        chartHead.setGravity(Gravity.CENTER_VERTICAL);
        chartHead.addView(a.text("Last 7 days", 19, INK, true), new LinearLayout.LayoutParams(0, -2, 1));
        Button goalBtn = a.button("Goal: " + goal + "m", SOFT, ACCENT);
        goalBtn.setTextSize(11);
        goalBtn.setOnClickListener(v -> {
            String[] opts = {"60 min (1h)", "120 min (2h)", "180 min (3h)", "240 min (4h)", "300 min (5h)"};
            int[] mins = {60, 120, 180, 240, 300};
            new AlertDialog.Builder(a).setTitle("Daily focus goal")
                    .setItems(opts, (d, which) -> {
                        Prefs.get(a).edit().putInt("daily_focus_goal", mins[which]).apply();
                        Toast.makeText(a, "Daily goal set to " + mins[which] + "m", Toast.LENGTH_SHORT).show();
                        a.openWorkspace("Insights");
                    }).show();
        });
        chartHead.addView(goalBtn);
        chartCard.addView(chartHead);
        a.spacer(chartCard, 4);
        chartCard.addView(a.text("Focus minutes against your " + goal + " min daily goal (green = goal met).", 12, MUTED, false));
        a.spacer(chartCard, 12);

        int[] chartVals = new int[7];
        String[] chartLabels = new String[7];
        DateTimeFormatter shortDay = DateTimeFormatter.ofPattern("EEE", Locale.getDefault());
        for (int i = 0; i < 7; i++) {
            LocalDate day = today.minusDays(6 - i);
            chartVals[i] = Prefs.get(a).getInt("focus_engine_daily_" + day, 0);
            chartLabels[i] = day.format(shortDay);
        }
        FocusChartView chart = new FocusChartView(a);
        chart.setData(chartVals, chartLabels, goal);
        chartCard.addView(chart, new LinearLayout.LayoutParams(-1, a.dp(150)));
        a.spacer(chartCard, 12);

        // Aligned column header + rows
        addInsightRow(chartCard, "Day", "Focus", "Videos", "Blocks", true);
        DateTimeFormatter rowFmt = DateTimeFormatter.ofPattern("EEE dd", Locale.getDefault());
        for (int i = 6; i >= 0; i--) {
            LocalDate day = today.minusDays(i);
            addInsightRow(chartCard,
                    day.format(rowFmt),
                    Prefs.get(a).getInt("focus_engine_daily_" + day, 0) + "m",
                    String.valueOf(Prefs.get(a).getLong("insights_videos_" + day, 0)),
                    String.valueOf(Prefs.get(a).getInt("insights_blocks_" + day, 0)),
                    false);
        }

        // Subject breakdown with proportional progress bars
        a.spacer(p, 12);
        LinearLayout subjects = a.card(p);
        subjects.addView(a.text("Focus by subject", 19, INK, true));
        a.spacer(subjects, 4);
        subjects.addView(a.text("Completed minutes linked to this semester.", 12, MUTED, false));
        String prefix = "focus_subject_" + StudyCatalog.selectionKey(a) + "_";
        List<Map.Entry<String, Integer>> subjectList = new ArrayList<>();
        int subjectSum = 0;
        for (Map.Entry<String, ?> e : Prefs.get(a).getAll().entrySet()) {
            if (e.getKey().startsWith(prefix) && e.getValue() instanceof Number) {
                int mins = ((Number) e.getValue()).intValue();
                if (mins > 0) {
                    subjectList.add(Map.entry(e.getKey().substring(prefix.length()), mins));
                    subjectSum += mins;
                }
            }
        }
        subjectList.sort((x, y) -> Integer.compare(y.getValue(), x.getValue()));
        if (subjectList.isEmpty()) {
            a.spacer(subjects, 10);
            subjects.addView(a.text("Choose a subject or task before your next focus session.", 13, MUTED, false));
        } else {
            int maxSub = Math.max(1, subjectList.get(0).getValue());
            for (Map.Entry<String, Integer> entry : subjectList) {
                a.spacer(subjects, 10);
                int pct = subjectSum > 0 ? (int) Math.round(100.0 * entry.getValue() / subjectSum) : 0;
                LinearLayout row = new LinearLayout(a);
                row.addView(a.text(entry.getKey(), 13, INK, true), new LinearLayout.LayoutParams(0, -2, 1));
                row.addView(a.text(entry.getValue() + "m · " + pct + "%", 12, MUTED, false));
                subjects.addView(row);
                a.spacer(subjects, 4);
                addProgressBar(subjects, (float) entry.getValue() / maxSub, ACCENT);
            }
        }

        // Parked distractions (from active focus sessions)
        JSONArray parked = FocusEngine.parkingLot(a);
        if (parked.length() > 0) {
            a.spacer(p, 12);
            LinearLayout parkCard = a.card(p);
            parkCard.addView(a.text("Parked distractions (" + parked.length() + ")", 19, INK, true));
            a.spacer(parkCard, 4);
            parkCard.addView(a.text("Thoughts saved during focus so you didn't break concentration. Convert useful ones to tasks or clear them.", 12, MUTED, false));
            for (int i = parked.length() - 1; i >= 0; i--) {
                JSONObject item = parked.optJSONObject(i);
                if (item == null) continue;
                softButton(parkCard, item.optString("text") + "\n" + item.optString("subject", "General study"), () ->
                        new AlertDialog.Builder(a).setTitle("Parked thought").setMessage(item.optString("text"))
                                .setNegativeButton("Dismiss", (d, w) -> {
                                    FocusEngine.removeParkedThought(a, item.optString("id"));
                                    a.openWorkspace("Insights");
                                })
                                .setPositiveButton("Make study task", (d, w) -> {
                                    try {
                                        JSONObject task = new JSONObject()
                                                .put("id", java.util.UUID.randomUUID().toString())
                                                .put("title", item.optString("text"))
                                                .put("kind", "Task").put("priority", "Normal")
                                                .put("subjectName", item.optString("subject", ""))
                                                .put("due", LocalDate.now().toString()).put("done", false);
                                        WorkspaceData.putTask(a, task);
                                        FocusEngine.removeParkedThought(a, item.optString("id"));
                                        Toast.makeText(a, "Added to study planner", Toast.LENGTH_SHORT).show();
                                        a.openWorkspace("Insights");
                                    } catch (Exception ignored) { }
                                }).setNeutralButton("Keep", null).show());
            }
        }

        // Peak Focus Time-of-Day Breakdown
        JSONArray history = FocusEngine.history(a);
        if (history.length() > 0) {
            int morning = 0, afternoon = 0, evening = 0, night = 0;
            for (int i = 0; i < history.length(); i++) {
                JSONObject s = history.optJSONObject(i);
                if (s == null) continue;
                int mins = Math.max(0, s.optInt("minutes", 0));
                int hr = 12;
                try { hr = java.time.Instant.ofEpochMilli(s.optLong("endedAt", 0)).atZone(java.time.ZoneId.systemDefault()).getHour(); }
                catch (Exception ignored) { }
                if (hr >= 5 && hr < 12) morning += mins;
                else if (hr >= 12 && hr < 17) afternoon += mins;
                else if (hr >= 17 && hr < 22) evening += mins;
                else night += mins;
            }
            int maxSlot = Math.max(1, Math.max(Math.max(morning, afternoon), Math.max(evening, night)));
            a.spacer(p, 12);
            LinearLayout peakCard = a.card(p);
            peakCard.addView(a.text("Peak focus hours", 19, INK, true));
            a.spacer(peakCard, 4);
            peakCard.addView(a.text("When you get the most deep study done.", 12, MUTED, false));
            addTimeSlotRow(peakCard, "Morning (5 AM – 12 PM)", morning, maxSlot, 0xff0891b2);
            addTimeSlotRow(peakCard, "Afternoon (12 PM – 5 PM)", afternoon, maxSlot, 0xff4f46e5);
            addTimeSlotRow(peakCard, "Evening (5 PM – 10 PM)", evening, maxSlot, 0xff16a34a);
            addTimeSlotRow(peakCard, "Night (10 PM – 5 AM)", night, maxSlot, 0xff7c3aed);
        }

        // Recent completed sessions
        a.spacer(p, 12);
        LinearLayout histCard = a.card(p);
        histCard.addView(a.text("Recent focus sessions", 19, INK, true));
        a.spacer(histCard, 4);
        if (history.length() == 0) {
            histCard.addView(a.text("Completed focus sessions will appear here.", 13, MUTED, false));
        } else {
            int shown = 0;
            for (int i = history.length() - 1; i >= 0 && shown < 8; i--, shown++) {
                JSONObject s = history.optJSONObject(i);
                if (s == null) continue;
                a.spacer(histCard, 8);
                LinearLayout row = new LinearLayout(a);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(a.dp(11), a.dp(9), a.dp(11), a.dp(9));
                row.setBackground(a.rounded(0xfff7f8fc, Color.TRANSPARENT, 12));
                LinearLayout words = new LinearLayout(a);
                words.setOrientation(LinearLayout.VERTICAL);
                String headline = s.optString("subject", "General study");
                if (!s.optString("task").isEmpty()) headline += " · " + s.optString("task");
                words.addView(a.text(headline, 13, INK, true));
                String when = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(new Date(s.optLong("at")));
                String mode = s.optString("mode", "timer") + (s.optBoolean("strict") ? " · Strict" : "");
                words.addView(a.text(when + " · " + mode, 11, MUTED, false));
                row.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
                row.addView(a.pill(s.optInt("minutes") + "m", GREEN_BG, GREEN_INK));
                histCard.addView(row);
            }
        }
    }

    private void heroStat(LinearLayout row, String value, String label) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(8), a.dp(8), a.dp(8), a.dp(8));
        box.setBackground(a.rounded(0x1fffffff, Color.TRANSPARENT, 12));
        box.addView(a.text(value, 16, Color.WHITE, true));
        a.spacer(box, 2);
        TextView cap = a.text(label, 10, 0xffdedcf6, false);
        cap.setSingleLine(true);
        box.addView(cap);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.setMargins(a.dp(2), 0, a.dp(2), 0);
        row.addView(box, lp);
    }

    private void heroStatLight(LinearLayout row, String value, String label, Runnable onTap) {
        LinearLayout cell = new LinearLayout(a);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setPadding(a.dp(6), a.dp(8), a.dp(6), a.dp(8));
        cell.setBackground(a.rounded(0xfff8fafc, 0xffe2e8f0, 12));
        cell.addView(a.text(value, 16, INK, true));
        TextView cap = a.text(label, 10, MUTED, false);
        cap.setSingleLine(true);
        cell.addView(cap);
        if (onTap != null) cell.setOnClickListener(v -> onTap.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.setMargins(a.dp(2), 0, a.dp(2), 0);
        row.addView(cell, lp);
    }

    private void addMilestoneBadge(LinearLayout row, String label, boolean unlocked) {
        TextView pill = a.pill((unlocked ? "✓ " : "○ ") + label,
                unlocked ? GREEN_BG : 0xfff1f5f9,
                unlocked ? GREEN_INK : MUTED);
        pill.setTextSize(10);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.setMargins(a.dp(2), 0, a.dp(2), 0);
        row.addView(pill, lp);
    }

    private void addTimeSlotRow(LinearLayout p, String label, int mins, int maxMins, int color) {
        a.spacer(p, 8);
        LinearLayout row = new LinearLayout(a);
        row.addView(a.text(label, 12, INK, true), new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(a.text(mins + "m", 12, MUTED, false));
        p.addView(row);
        a.spacer(p, 3);
        addProgressBar(p, (float) mins / maxMins, color);
    }

    private void addInsightRow(LinearLayout parent, String col1, String col2, String col3, String col4, boolean header) {
        a.spacer(parent, header ? 4 : 7);
        LinearLayout row = new LinearLayout(parent.getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        if (!header) {
            row.setPadding(a.dp(8), a.dp(6), a.dp(8), a.dp(6));
            row.setBackground(a.rounded(0xfff7f8fc, Color.TRANSPARENT, 10));
        } else {
            row.setPadding(a.dp(8), 0, a.dp(8), 0);
        }
        int color = header ? MUTED : INK;
        int size = header ? 11 : 13;
        row.addView(a.text(col1, size, color, header), new LinearLayout.LayoutParams(0, -2, 1.5f));
        TextView c2 = a.text(col2, size, color, header); c2.setGravity(Gravity.END);
        TextView c3 = a.text(col3, size, color, header); c3.setGravity(Gravity.END);
        TextView c4 = a.text(col4, size, color, header); c4.setGravity(Gravity.END);
        row.addView(c2, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(c3, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(c4, new LinearLayout.LayoutParams(0, -2, 1));
        parent.addView(row);
    }

    private void addProgressBar(LinearLayout parent, float fraction, int color) {
        LinearLayout track = new LinearLayout(a);
        track.setBackground(a.rounded(0xffeceff6, Color.TRANSPARENT, 6));
        View fill = new View(a);
        fill.setBackground(a.rounded(color, Color.TRANSPARENT, 6));
        float clamped = Math.max(0.05f, Math.min(1f, fraction));
        track.addView(fill, new LinearLayout.LayoutParams(0, a.dp(8), clamped));
        if (clamped < 1f) {
            track.addView(new View(a), new LinearLayout.LayoutParams(0, a.dp(8), 1f - clamped));
        }
        parent.addView(track, new LinearLayout.LayoutParams(-1, a.dp(8)));
    }

    void habits(LinearLayout p) {
        LocalDate today = LocalDate.now();
        JSONArray all = DisciplineHabits.all(a);
        int doneToday = DisciplineHabits.doneTodayCount(a, today);
        int weeklyPct = DisciplineHabits.weeklyRatePercent(a, today);

        // --- 1. Sleep & Wake Tracker Card (night sleep + daytime naps) ---
        boolean sleeping = SleepTracker.isSleeping(a);
        long activeStart = SleepTracker.activeStartMs(a);
        long todaySleepMin = SleepTracker.totalMinutesOn(a, today);
        long avgSleepMin = SleepTracker.weeklyAverageMinutes(a, today);
        List<JSONObject> todaySessions = SleepTracker.sessionsOn(a, today);

        LinearLayout sleepCard = a.card(p);
        sleepCard.setBackground(a.gradientRounded(0xff111827, 0xff1e293b, 22));
        LinearLayout sleepTop = new LinearLayout(a);
        sleepTop.setGravity(Gravity.CENTER_VERTICAL);
        sleepTop.addView(a.text("SLEEP & RECOVERY", 10, 0xffbceb78, true), new LinearLayout.LayoutParams(0, -2, 1));
        sleepTop.addView(a.pill(sleeping ? "SLEEPING" : "AWAKE",
                sleeping ? 0x3f818cf8 : 0x2fbceb78,
                sleeping ? 0xffe0e7ff : 0xffefffd8));
        sleepCard.addView(sleepTop);
        a.spacer(sleepCard, 8);
        sleepCard.addView(a.text(
                todaySleepMin > 0 ? SleepTracker.formatDuration(todaySleepMin) : (sleeping ? "0m" : "No sleep logged"),
                28, Color.WHITE, true));
        a.spacer(sleepCard, 3);
        String sleepSub = sleeping
                ? "Sleeping since " + SleepTracker.formatClock(activeStart) + " · tap Awake when you get up"
                : "Total today (night + naps)" + (avgSleepMin > 0 ? " · 7-day avg " + SleepTracker.formatDuration(avgSleepMin) : "");
        sleepCard.addView(a.text(sleepSub, 12, 0xffcbd5e1, false));

        a.spacer(sleepCard, 12);
        Button sleepToggle = a.button(
                sleeping ? "I'm Awake — stop & save sleep" : "Go to Sleep — start timer",
                sleeping ? 0xffbceb78 : ACCENT,
                sleeping ? 0xff111827 : Color.WHITE);
        sleepCard.addView(sleepToggle);
        sleepToggle.setOnClickListener(v -> {
            if (SleepTracker.isSleeping(a)) {
                long mins = SleepTracker.wakeUp(a);
                Toast.makeText(a, "Logged " + SleepTracker.formatDuration(mins) + " sleep", Toast.LENGTH_SHORT).show();
            } else {
                SleepTracker.startSleep(a);
                Toast.makeText(a, "Sleep started at " + SleepTracker.formatClock(System.currentTimeMillis()), Toast.LENGTH_SHORT).show();
            }
            a.openWorkspace("Habits");
        });

        a.spacer(sleepCard, 8);
        Button pinWidget = a.button("Pin Sleep & Routine Widget", 0xff263147, Color.WHITE);
        pinWidget.setTextSize(12);
        sleepCard.addView(pinWidget);
        pinWidget.setOnClickListener(v -> {
            try {
                AppWidgetManager awm = AppWidgetManager.getInstance(a);
                ComponentName cn = new ComponentName(a, StudyRoutineWidget.class);
                if (awm != null && awm.isRequestPinAppWidgetSupported()) {
                    awm.requestPinAppWidget(cn, null, null);
                } else {
                    Toast.makeText(a, "Long-press your home screen → Widgets → Semestra Routine", Toast.LENGTH_LONG).show();
                }
            } catch (Throwable ignored) {
                Toast.makeText(a, "Long-press your home screen → Widgets → Semestra Routine", Toast.LENGTH_LONG).show();
            }
        });

        if (!todaySessions.isEmpty()) {
            a.spacer(sleepCard, 10);
            sleepCard.addView(a.text("TODAY'S SESSIONS", 10, 0xff94a3b8, true));
            int limit = Math.min(todaySessions.size(), 6);
            for (int i = 0; i < limit; i++) {
                JSONObject s = todaySessions.get(i);
                long durMin = Math.max(0L, s.optLong("dur_ms", 0L)) / 60_000L;
                String kind = durMin < 180 ? "Nap" : "Sleep";
                String line = kind + " · " + SleepTracker.formatClock(s.optLong("start", 0L))
                        + " → " + SleepTracker.formatClock(s.optLong("end", 0L))
                        + " (" + SleepTracker.formatDuration(durMin) + ")";
                a.spacer(sleepCard, 4);
                sleepCard.addView(a.text(line, 12, 0xffe2e8f0, false));
            }
        }

        // --- 2. Daily Life Check-in (Mood & 1-line Journal) ---
        a.spacer(p, 12);
        LinearLayout checkInCard = a.card(p);
        checkInCard.addView(a.text("Daily life check-in", 17, INK, true));
        a.spacer(checkInCard, 3);
        checkInCard.addView(a.text("Log how today feels and a quick note for your everyday log.", 12, MUTED, false));
        JSONObject existingCheckIn = SleepTracker.dailyCheckIn(a, today);
        String savedMood = existingCheckIn == null ? "" : existingCheckIn.optString("mood", "");
        String savedNote = existingCheckIn == null ? "" : existingCheckIn.optString("note", "");
        final String[] selectedMood = { savedMood };
        final String[] moods = { "Energized", "Good", "Tired", "Stressed" };
        final Button[] moodBtns = new Button[moods.length];

        a.spacer(checkInCard, 8);
        LinearLayout moodRow = new LinearLayout(a);
        moodRow.setOrientation(LinearLayout.HORIZONTAL);
        for (int i = 0; i < moods.length; i++) {
            final int idx = i;
            final String m = moods[i];
            boolean active = m.equalsIgnoreCase(savedMood);
            Button mb = a.button(m, active ? ACCENT : SOFT, active ? Color.WHITE : INK);
            mb.setTextSize(11);
            mb.setPadding(a.dp(4), a.dp(6), a.dp(4), a.dp(6));
            LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(0, a.dp(36), 1);
            if (i < moods.length - 1) mlp.setMargins(0, 0, a.dp(4), 0);
            moodBtns[i] = mb;
            moodRow.addView(mb, mlp);
            mb.setOnClickListener(v -> {
                selectedMood[0] = m;
                for (int j = 0; j < moodBtns.length; j++) {
                    boolean sel = j == idx;
                    moodBtns[j].setBackground(a.rounded(sel ? ACCENT : SOFT, Color.TRANSPARENT, 12));
                    moodBtns[j].setTextColor(sel ? Color.WHITE : INK);
                }
            });
        }
        checkInCard.addView(moodRow);

        a.spacer(checkInCard, 8);
        EditText noteInput = a.field("One-line journal (wins, blockers, study energy…)");
        noteInput.setText(savedNote);
        checkInCard.addView(noteInput);

        a.spacer(checkInCard, 8);
        Button saveCheckIn = a.button("Save daily check-in", SOFT, INK);
        saveCheckIn.setTextSize(13);
        checkInCard.addView(saveCheckIn);
        saveCheckIn.setOnClickListener(v -> {
            SleepTracker.saveDailyCheckIn(a, today, selectedMood[0], noteInput.getText().toString());
            Toast.makeText(a, "Daily check-in saved", Toast.LENGTH_SHORT).show();
        });

        // --- 3. Daily Routine Checklist ---
        a.spacer(p, 12);
        LinearLayout hero = a.card(p);
        LinearLayout heroTop = new LinearLayout(a);
        heroTop.setGravity(Gravity.CENTER_VERTICAL);
        heroTop.addView(a.text("Daily study routine", 20, INK, true), new LinearLayout.LayoutParams(0, -2, 1));
        if (all.length() > 0) {
            heroTop.addView(a.pill(doneToday + "/" + all.length() + " TODAY",
                    doneToday == all.length() ? GREEN_BG : SOFT,
                    doneToday == all.length() ? GREEN_INK : ACCENT));
        }
        hero.addView(heroTop);
        a.spacer(hero, 5);
        hero.addView(a.text(all.length() == 0
                ? "Small daily engineering routines keep your semester on track. Add your own or use the large home-screen widget to tap Done directly."
                : doneToday + " of " + all.length() + " completed today · " + weeklyPct + "% this week · tap any 7-day dot to backfill.", 13, MUTED, false));
        if (all.length() > 0) {
            a.spacer(hero, 8);
            addProgressBar(hero, (float) doneToday / all.length(), doneToday == all.length() ? 0xff4f8a36 : ACCENT);
        }
        softButton(hero, "+ New routine item", () -> editHabit(null));
        int missingStarters = DisciplineHabits.missingStarterCount(a);
        if (missingStarters > 0) {
            a.spacer(hero, 8);
            Button starter = a.button(all.length() == 0
                    ? "Add engineering starter routine"
                    : "+ Add " + missingStarters + " starter routines", ACCENT, Color.WHITE);
            hero.addView(starter);
            starter.setOnClickListener(v -> {
                DisciplineHabits.addStarterPack(a);
                a.openWorkspace("Habits");
            });
        }
        int pendingHabits = Math.max(0, DisciplineHabits.totalCount(a) - DisciplineHabits.doneTodayCount(a, today));
        if (pendingHabits > 0) {
            a.spacer(hero, 8);
            Button markAll = a.button("✓ Mark all done today (" + pendingHabits + ")", 0xffbceb78, 0xff111827);
            hero.addView(markAll);
            markAll.setOnClickListener(v -> {
                int marked = DisciplineHabits.markAllDone(a, today);
                Toast.makeText(a, "Marked " + marked + " routines done today", Toast.LENGTH_SHORT).show();
                a.openWorkspace("Habits");
            });
        }

        if (all.length() > 0) {
            a.spacer(p, 10);
            LinearLayout filterRow = new LinearLayout(a);
            filterRow.setOrientation(LinearLayout.HORIZONTAL);
            String[] filters = {"All", "Morning", "Study", "Evening", "Anytime"};
            for (String f : filters) {
                boolean active = f.equals(a.habitCueFilter);
                Button chip = a.button(f, active ? INK : Color.WHITE, active ? Color.WHITE : INK);
                chip.setTextSize(11);
                chip.setPadding(a.dp(6), a.dp(4), a.dp(6), a.dp(4));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, a.dp(34), 1);
                lp.setMargins(0, 0, a.dp(4), 0);
                filterRow.addView(chip, lp);
                chip.setOnClickListener(v -> {
                    a.habitCueFilter = f;
                    a.openWorkspace("Habits");
                });
            }
            p.addView(filterRow);
        }

        int shown = 0;
        for (int i = 0; i < all.length(); i++) {
            JSONObject habit = all.optJSONObject(i);
            if (habit == null) continue;
            String cue = habit.optString("cue", "Anytime");
            if (!"All".equals(a.habitCueFilter) && !a.habitCueFilter.equalsIgnoreCase(cue)) continue;
            shown++;
            a.spacer(p, 10);
            LinearLayout card = a.card(p);
            boolean done = DisciplineHabits.isDoneOn(habit, today);
            int streak = DisciplineHabits.streak(habit, today);
            int best = DisciplineHabits.bestStreak(habit);
            int targetMins = habit.optInt("targetMinutes", 0);

            LinearLayout top = new LinearLayout(a);
            top.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout words = new LinearLayout(a);
            words.setOrientation(LinearLayout.VERTICAL);
            words.addView(a.text(habit.optString("title"), 16, INK, true));
            a.spacer(words, 4);
            String meta = cue
                    + (targetMins > 0 ? "  ·  " + targetMins + "m goal" : "")
                    + "  ·  " + streak + "d streak"
                    + (best > 0 ? "  ·  Best " + best + "d" : "");
            words.addView(a.text(meta, 12, MUTED, false));
            top.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
            TextView badge = a.pill(done ? "DONE" : "TODO", done ? GREEN_BG : SOFT, done ? GREEN_INK : ACCENT);
            top.addView(badge);
            card.addView(top);

            // Interactive 7-day dot strip (tap any day to check in / backfill)
            a.spacer(card, 12);
            LinearLayout dots = new LinearLayout(a);
            dots.setGravity(Gravity.CENTER_VERTICAL);
            DateTimeFormatter letter = DateTimeFormatter.ofPattern("EEEEE", Locale.getDefault());
            String habitId = habit.optString("id");
            for (int d = 6; d >= 0; d--) {
                LocalDate day = today.minusDays(d);
                boolean dayDone = DisciplineHabits.isDoneOn(habit, day);
                LinearLayout col = new LinearLayout(a);
                col.setOrientation(LinearLayout.VERTICAL);
                col.setGravity(Gravity.CENTER);
                View dot = new View(a);
                dot.setBackground(a.rounded(dayDone ? 0xff4f8a36 : 0xffe5e9f4, d == 0 ? ACCENT : Color.TRANSPARENT, 12));
                col.addView(dot, new LinearLayout.LayoutParams(a.dp(18), a.dp(18)));
                a.spacer(col, 3);
                TextView dayLbl = a.text(day.format(letter), 10, d == 0 ? ACCENT : MUTED, d == 0);
                dayLbl.setGravity(Gravity.CENTER);
                col.addView(dayLbl);
                col.setOnClickListener(v -> {
                    DisciplineHabits.toggle(a, habitId, day);
                    a.openWorkspace("Habits");
                });
                dots.addView(col, new LinearLayout.LayoutParams(0, -2, 1));
            }
            card.addView(dots);

            a.spacer(card, 12);
            LinearLayout actions = new LinearLayout(a);
            Button checkIn = a.button(done ? "✓ Completed today" : "Mark done today", done ? GREEN_BG : ACCENT, done ? GREEN_INK : Color.WHITE);
            actions.addView(checkIn, new LinearLayout.LayoutParams(0, a.dp(44), 1));
            checkIn.setOnClickListener(v -> {
                DisciplineHabits.toggle(a, habitId, today);
                a.openWorkspace("Habits");
            });
            if (targetMins > 0 && !done) {
                View gap0 = new View(a);
                actions.addView(gap0, new LinearLayout.LayoutParams(a.dp(6), 1));
                Button focusBtn = a.button("Focus " + targetMins + "m", 0xff111827, 0xffbceb78);
                focusBtn.setTextSize(12);
                actions.addView(focusBtn);
                focusBtn.setOnClickListener(v -> a.startFocusFromHabit(habit.optString("title"), targetMins));
            }
            View gap = new View(a);
            actions.addView(gap, new LinearLayout.LayoutParams(a.dp(6), 1));
            Button alarmBtn = a.button("Alarm", 0xfff5f6fa, INK);
            alarmBtn.setTextSize(12);
            actions.addView(alarmBtn);
            alarmBtn.setOnClickListener(v -> {
                String cueName = habit.optString("cue", "Anytime");
                int defaultHr = "Morning".equals(cueName) ? 6 : "Evening".equals(cueName) ? 18 : 20;
                new android.app.TimePickerDialog(a, (view, h, m) -> {
                    StudyAlarms.save(a, "", h, m, habit.optString("title", "Study routine"), 0b1111111, true, false, true);
                    Toast.makeText(a, "Daily alarm set for " + StudyAlarms.formatTime(h, m), Toast.LENGTH_SHORT).show();
                }, defaultHr, 0, false).show();
            });
            View gap2 = new View(a);
            actions.addView(gap2, new LinearLayout.LayoutParams(a.dp(6), 1));
            Button edit = a.button("Edit", SOFT, INK);
            actions.addView(edit);
            edit.setOnClickListener(v -> editHabit(habit));
            card.addView(actions);
        }

        if (all.length() > 0 && shown == 0) {
            a.spacer(p, 10);
            LinearLayout emptyFilter = a.card(p);
            emptyFilter.addView(a.text("No routines under " + a.habitCueFilter + ". Tap All above to view every routine.", 13, MUTED, false));
        }

        a.spacer(p, 12);
        LinearLayout widgetHint = a.card(p);
        widgetHint.addView(a.text("Home screen widget", 17, INK, true));
        a.spacer(widgetHint, 4);
        widgetHint.addView(a.text("Long-press your home screen -> Widgets -> Semestra -> Daily study routine to add the large checklist widget and tap Done directly from your launcher.", 12, MUTED, false));
    }

    private void editHabit(JSONObject existing) {
        LinearLayout f = form();
        EditText title = input(f, "e.g. Solve 3 DSA problems", existing == null ? "" : existing.optString("title"));
        int existingMins = existing == null ? 0 : existing.optInt("targetMinutes", 0);
        EditText targetMins = input(f, "Daily focus minutes (optional, e.g. 30)", existingMins > 0 ? String.valueOf(existingMins) : "");
        targetMins.setInputType(InputType.TYPE_CLASS_NUMBER);
        String[] cue = {existing == null ? "Anytime" : existing.optString("cue", "Anytime")};
        Button cueBtn = softButton(f, "Time of day: " + cue[0], () -> { });
        cueBtn.setOnClickListener(v -> new AlertDialog.Builder(a).setTitle("When will you do this?")
                .setItems(DisciplineHabits.CUES, (d, which) -> {
                    cue[0] = DisciplineHabits.CUES[which];
                    cueBtn.setText("Time of day: " + cue[0]);
                }).show());
        AlertDialog.Builder b = new AlertDialog.Builder(a)
                .setTitle(existing == null ? "New daily habit" : "Edit habit")
                .setView(f)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", null);
        if (existing != null) {
            b.setNeutralButton("Delete", (d, w) -> {
                DisciplineHabits.remove(a, existing.optString("id"));
                a.openWorkspace("Habits");
            });
        }
        AlertDialog dialog = b.create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            int mins = 0;
            String minsRaw = targetMins.getText().toString().trim();
            if (!minsRaw.isEmpty()) {
                try {
                    mins = Integer.parseInt(minsRaw);
                    if (mins < 0 || mins > 240) throw new NumberFormatException();
                } catch (NumberFormatException e) {
                    targetMins.setError("Enter 0 to 240 minutes");
                    return;
                }
            }
            if (!DisciplineHabits.saveHabit(a, existing == null ? "" : existing.optString("id"),
                    title.getText().toString(), cue[0], mins)) {
                title.setError("Enter a habit name up to 100 characters");
                return;
            }
            dialog.dismiss();
            a.openWorkspace("Habits");
        }));
        dialog.show();
    }

    void gpa(LinearLayout p) {
        JSONArray list = GpaCalculator.subjects(a);
        JSONObject prior = GpaCalculator.prior(a);
        double priorCredits = prior.optDouble("priorCredits", 0);
        double priorCgpa = prior.optDouble("priorCgpa", 0);
        double targetCgpa = prior.optDouble("targetCgpa", 0);
        double credits = GpaCalculator.totalCredits(list);
        double sgpa = GpaCalculator.calculateSgpa(list);
        double cgpa = GpaCalculator.calculateCgpa(priorCredits, priorCgpa, list);

        LinearLayout hero = a.card(p);
        hero.setBackground(a.gradientRounded(0xff171a38, 0xff574bc4, 26));
        hero.setElevation(a.dp(3));
        hero.addView(a.text("SGPA & CIE PLANNER", 10, 0xffbceb78, true));
        a.spacer(hero, 8);
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        heroStat(row, String.format(Locale.US, "%.2f", sgpa), "sem SGPA");
        heroStat(row, String.format(Locale.US, "%.1f", credits), "credits");
        if (priorCredits > 0) heroStat(row, String.format(Locale.US, "%.2f", cgpa), "est. CGPA");
        hero.addView(row);
        if (targetCgpa > 0 && credits > 0) {
            a.spacer(hero, 10);
            double needed = GpaCalculator.requiredSgpaForTarget(priorCredits, priorCgpa, credits, targetCgpa);
            String msg = needed <= 0 ? "Target " + String.format(Locale.US, "%.2f", targetCgpa) + " CGPA is already secured!"
                    : needed > 10.0 ? String.format(Locale.US, "Need %.2f SGPA for %.2f CGPA (exceeds 10.00 max — adjust target).", needed, targetCgpa)
                    : String.format(Locale.US, "Need %.2f SGPA this semester to hit %.2f CGPA.", needed, targetCgpa);
            hero.addView(a.text(msg, 12, 0xffefffd8, true));
        }

        a.spacer(p, 12);
        LinearLayout tools = a.card(p);
        tools.addView(a.text("Simulate grades & track CIE", 18, INK, true));
        a.spacer(tools, 4);
        tools.addView(a.text("10-point engineering scale (O=10, A+=9, A=8, B+=7, B=6, C=5, P=4). Tap any subject grade to test scenarios.", 12, MUTED, false));
        softButton(tools, "+ Add subject", () -> editGpaSubject(null));
        softButton(tools, "Import subjects from semester", () -> {
            int added = GpaCalculator.importFromSemester(a);
            Toast.makeText(a, added > 0 ? "Imported " + added + " subjects" : "All semester subjects are already listed", Toast.LENGTH_SHORT).show();
            a.openWorkspace("GPA & CIE");
        });
        softButton(tools, "Prior credits & target CGPA", this::editPriorGpa);
        softButton(tools, "CIE -> SEE grade target (out of 50)", () -> showSeeTargetDialog(40));
        if (list.length() > 0) {
            softButton(tools, "What-If: +1 grade across all subjects", () -> {
                for (int i = 0; i < list.length(); i++) {
                    JSONObject s = list.optJSONObject(i);
                    if (s == null) continue;
                    String g = s.optString("grade", "A");
                    int idx = 0;
                    for (int k = 0; k < GpaCalculator.GRADES.length; k++) {
                        if (GpaCalculator.GRADES[k].equals(g)) { idx = k; break; }
                    }
                    String nextGrade = GpaCalculator.GRADES[Math.max(0, idx - 1)];
                    GpaCalculator.saveSubject(a, s.optString("id"), s.optString("code"),
                            s.optString("name"), s.optDouble("credits", 4), nextGrade, s.optInt("cie", -1));
                }
                Toast.makeText(a, "Simulated +1 grade boost across subjects", Toast.LENGTH_SHORT).show();
                a.openWorkspace("GPA & CIE");
            });
            softButton(tools, "Copy SGPA & CIE summary", () -> {
                StringBuilder out = new StringBuilder();
                out.append(String.format(Locale.US, "Sem SGPA: %.2f (%.1f credits)", sgpa, credits));
                if (priorCredits > 0) out.append(String.format(Locale.US, " · Est. CGPA: %.2f", cgpa));
                for (int i = 0; i < list.length(); i++) {
                    JSONObject s = list.optJSONObject(i);
                    if (s == null) continue;
                    int sCie = s.optInt("cie", -1);
                    out.append("\n- ").append(s.optString("name"))
                            .append(": ").append(s.optString("grade", "A"))
                            .append(" (").append(s.optDouble("credits", 4)).append(" cr)");
                    if (sCie >= 0) out.append(", CIE ").append(sCie).append("/50");
                }
                android.content.ClipboardManager cm = (android.content.ClipboardManager) a.getSystemService(android.content.Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(android.content.ClipData.newPlainText("Semestra SGPA", out.toString()));
                    Toast.makeText(a, "SGPA & CIE summary copied", Toast.LENGTH_SHORT).show();
                }
            });
        }

        if (list.length() == 0) {
            a.spacer(p, 12);
            LinearLayout empty = a.card(p);
            empty.addView(a.text("No subjects added yet", 17, INK, true));
            a.spacer(empty, 4);
            empty.addView(a.text("Tap 'Import subjects from semester' to load your current courses with default credits, or add them manually.", 13, MUTED, false));
            return;
        }

        for (int i = 0; i < list.length(); i++) {
            JSONObject sub = list.optJSONObject(i);
            if (sub == null) continue;
            a.spacer(p, 10);
            LinearLayout card = a.card(p);
            String code = sub.optString("code"), name = sub.optString("name");
            double subCredits = sub.optDouble("credits", 4);
            String grade = sub.optString("grade", "A");
            int cie = sub.optInt("cie", -1);

            LinearLayout line = new LinearLayout(a);
            line.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout words = new LinearLayout(a);
            words.setOrientation(LinearLayout.VERTICAL);
            words.addView(a.text((code.isEmpty() ? "" : code + " · ") + name, 15, INK, true));
            a.spacer(words, 4);
            String cieText = cie < 0 ? "CIE not entered" : "CIE: " + cie + "/50" + (cie >= 20 ? " (Eligible)" : " (Below 20)");
            words.addView(a.text(String.format(Locale.US, "%.1f credits  ·  %s", subCredits, cieText), 12,
                    cie >= 0 && cie < 20 ? 0xffa13e2d : MUTED, false));
            line.addView(words, new LinearLayout.LayoutParams(0, -2, 1));

            Button gradeBtn = a.button(grade + " (" + (int) GpaCalculator.gradePoints(grade) + ")", SOFT, ACCENT);
            line.addView(gradeBtn);
            gradeBtn.setOnClickListener(v -> new AlertDialog.Builder(a)
                    .setTitle("Expected / earned grade")
                    .setItems(GpaCalculator.GRADE_DESCRIPTIONS, (d, which) -> {
                        GpaCalculator.saveSubject(a, sub.optString("id"), code, name, subCredits,
                                GpaCalculator.GRADES[which], cie);
                        a.openWorkspace("GPA & CIE");
                    }).show());
            card.addView(line);
            if (cie >= 0) {
                a.spacer(card, 8);
                addProgressBar(card, Math.min(1f, cie / 50f), cie >= 20 ? 0xff4f8a36 : 0xffd9483b);
            }
            a.spacer(card, 8);
            LinearLayout subActions = new LinearLayout(a);
            Button editBtn = a.button("Edit credits & CIE", SOFT, INK);
            editBtn.setTextSize(12);
            LinearLayout.LayoutParams eLp = new LinearLayout.LayoutParams(0, -2, 1);
            eLp.setMargins(0, 0, a.dp(6), 0);
            editBtn.setOnClickListener(v -> editGpaSubject(sub));
            subActions.addView(editBtn, eLp);

            Button seeBtn = a.button("SEE Target", 0xfff5f6fa, ACCENT);
            seeBtn.setTextSize(12);
            int prefillCie = cie >= 0 ? cie : 40;
            seeBtn.setOnClickListener(v -> showSeeTargetDialog(prefillCie));
            subActions.addView(seeBtn, new LinearLayout.LayoutParams(0, -2, 0.8f));
            card.addView(subActions);
        }
    }

    private void editGpaSubject(JSONObject existing) {
        LinearLayout f = form();
        EditText name = input(f, "Subject name", existing == null ? "" : existing.optString("name"));
        EditText code = input(f, "Subject code (optional)", existing == null ? "" : existing.optString("code"));
        EditText credits = input(f, "Credits (e.g. 4 or 3 or 1)", existing == null ? "4" : String.valueOf(existing.optDouble("credits", 4)));
        credits.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        int existingCie = existing == null ? -1 : existing.optInt("cie", -1);
        EditText cie = input(f, "CIE internal marks out of 50 (optional)", existingCie < 0 ? "" : String.valueOf(existingCie));
        cie.setInputType(InputType.TYPE_CLASS_NUMBER);
        String[] grade = {existing == null ? "A+" : existing.optString("grade", "A+")};
        Button gradeBtn = softButton(f, "Grade: " + grade[0], () -> { });
        gradeBtn.setOnClickListener(v -> new AlertDialog.Builder(a).setTitle("Grade")
                .setItems(GpaCalculator.GRADE_DESCRIPTIONS, (d, w) -> {
                    grade[0] = GpaCalculator.GRADES[w];
                    gradeBtn.setText("Grade: " + grade[0]);
                }).show());
        ScrollView scroll = new ScrollView(a);
        scroll.addView(f);
        AlertDialog.Builder b = new AlertDialog.Builder(a)
                .setTitle(existing == null ? "Add GPA subject" : "Edit subject")
                .setView(scroll)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", null);
        if (existing != null) {
            b.setNeutralButton("Delete", (d, w) -> {
                GpaCalculator.removeSubject(a, existing.optString("id"));
                a.openWorkspace("GPA & CIE");
            });
        }
        AlertDialog dialog = b.create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            double cr;
            try { cr = Double.parseDouble(credits.getText().toString().trim()); }
            catch (Exception e) { credits.setError("Enter credits (e.g. 4)"); return; }
            int cieVal = -1;
            String rawCie = cie.getText().toString().trim();
            if (!rawCie.isEmpty()) {
                try {
                    cieVal = Integer.parseInt(rawCie);
                    if (cieVal < 0 || cieVal > 50) throw new IllegalArgumentException();
                } catch (Exception e) { cie.setError("Enter CIE 0–50 or leave empty"); return; }
            }
            if (!GpaCalculator.saveSubject(a, existing == null ? "" : existing.optString("id"),
                    code.getText().toString(), name.getText().toString(), cr, grade[0], cieVal)) {
                name.setError("Enter a valid subject name and credits (0.5–20)");
                return;
            }
            dialog.dismiss();
            a.openWorkspace("GPA & CIE");
        }));
        dialog.show();
    }

    private void editPriorGpa() {
        JSONObject prior = GpaCalculator.prior(a);
        LinearLayout f = form();
        EditText credits = input(f, "Completed credits before this semester (e.g. 40)",
                prior.optDouble("priorCredits", 0) > 0 ? String.valueOf(prior.optDouble("priorCredits")) : "");
        credits.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText cgpa = input(f, "Current CGPA before this semester (e.g. 8.40)",
                prior.optDouble("priorCgpa", 0) > 0 ? String.valueOf(prior.optDouble("priorCgpa")) : "");
        cgpa.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText target = input(f, "Target overall CGPA (optional, e.g. 8.75)",
                prior.optDouble("targetCgpa", 0) > 0 ? String.valueOf(prior.optDouble("targetCgpa")) : "");
        target.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        AlertDialog dialog = new AlertDialog.Builder(a)
                .setTitle("Cumulative & target CGPA")
                .setView(f)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", null).create();
        dialog.setOnShowListener(d -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            double pCredits = 0, pCgpa = 0, tCgpa = 0;
            try {
                if (!credits.getText().toString().trim().isEmpty()) pCredits = Double.parseDouble(credits.getText().toString().trim());
                if (!cgpa.getText().toString().trim().isEmpty()) pCgpa = Double.parseDouble(cgpa.getText().toString().trim());
                if (!target.getText().toString().trim().isEmpty()) tCgpa = Double.parseDouble(target.getText().toString().trim());
                if (pCredits < 0 || pCgpa < 0 || pCgpa > 10 || tCgpa < 0 || tCgpa > 10) throw new IllegalArgumentException();
            } catch (Exception e) {
                cgpa.setError("Check values (CGPA must be 0–10)");
                return;
            }
            GpaCalculator.savePrior(a, pCredits, pCgpa, tCgpa);
            dialog.dismiss();
            a.openWorkspace("GPA & CIE");
        }));
        dialog.show();
    }

    private void showSeeTargetDialog(int initialCie) {
        int clamped = Math.max(0, Math.min(50, initialCie));
        LinearLayout f = new LinearLayout(a);
        f.setOrientation(LinearLayout.VERTICAL);
        int pad = a.dp(18);
        f.setPadding(pad, a.dp(8), pad, a.dp(8));
        EditText cieInput = a.field("Enter CIE marks (0 to 50)");
        cieInput.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        cieInput.setText(String.valueOf(clamped));
        f.addView(cieInput);
        a.spacer(f, 10);
        TextView preview = a.text(GpaCalculator.seeTargetSummary(clamped), 13, INK, false);
        f.addView(preview);
        cieInput.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) { }
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) { }
            @Override public void afterTextChanged(android.text.Editable s) {
                int cie = 0;
                try { cie = Integer.parseInt(s.toString().trim()); } catch (NumberFormatException ignored) { }
                preview.setText(GpaCalculator.seeTargetSummary(cie));
            }
        });
        new AlertDialog.Builder(a)
                .setTitle("CIE -> SEE marks needed")
                .setView(f)
                .setPositiveButton("Close", null)
                .show();
    }

    void alarms(LinearLayout p) {
        int ready = AlarmReliability.readyCoreChecks(a);
        boolean exactAndBatteryOk = AlarmReliability.isIgnoringBatteryOptimizations(a) && AlarmReliability.canScheduleExactAlarms(a);
        LinearLayout hero = a.card(p);
        hero.setBackground(a.gradientRounded(0xff111827, 0xff1e293b, 22));
        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(a.text("STUDY ALARMS & WIDGET", 10, 0xffbceb78, true), new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(a.pill(ready + "/" + AlarmReliability.totalCoreChecks() + " READY",
                exactAndBatteryOk ? 0x2fbceb78 : 0x3fffb4a3,
                exactAndBatteryOk ? 0xffefffd8 : 0xffffe5de));
        hero.addView(top);
        a.spacer(hero, 10);

        StudyAlarms.NextAlarm next = StudyAlarms.nextScheduled(a, ZonedDateTime.now());
        if (next != null) {
            hero.addView(a.text(StudyAlarms.formatTime(next.alarm.optInt("hour", 7), next.alarm.optInt("minute", 0)),
                    36, Color.WHITE, true));
            a.spacer(hero, 4);
            String modeTag = next.alarm.optBoolean("strict", false) ? " · STRICT" : " · EASY";
            hero.addView(a.text(AlarmSettings.formatCountdown(next.triggerAtMillis) + modeTag, 13, 0xffbceb78, true));
            a.spacer(hero, 2);
            hero.addView(a.text(next.alarm.optString("label", "Study alarm") + " · " + StudyAlarms.nextSummary(a, next),
                    13, 0xffdedcf6, false));
        } else {
            hero.addView(a.text("No active alarm", 26, Color.WHITE, true));
            a.spacer(hero, 4);
            hero.addView(a.text("Schedule wake-up, morning Java prep, or revision alarms right inside Semestra.",
                    13, 0xffdedcf6, false));
        }
        a.spacer(hero, 14);
        Button addAlarm = a.button("+ Add alarm", 0xffbceb78, 0xff111827);
        hero.addView(addAlarm);
        addAlarm.setOnClickListener(v -> editAlarmDialog(null));

        a.spacer(hero, 8);
        Button quickHours = a.button("Quick alarm (ring after X hours)", 0xff30394d, Color.WHITE);
        hero.addView(quickHours);
        quickHours.setOnClickListener(v -> quickHoursAlarmDialog());

        a.spacer(hero, 8);
        Button testRingBtn = a.button("Test ring (5s)", 0xff263147, 0xffbceb78);
        hero.addView(testRingBtn);
        testRingBtn.setOnClickListener(v -> {
            try {
                a.startForegroundService(new Intent(a, AlarmPlaybackService.class)
                        .setAction(AlarmPlaybackService.ACTION_PREVIEW)
                        .putExtra(StudyAlarmReceiver.EXTRA_RINGTONE_URI, AlarmSettings.ringtoneUri(a)));
                Toast.makeText(a, "Testing ringtone for 5s at " + AlarmSettings.volumePercent(a) + "% volume", Toast.LENGTH_SHORT).show();
            } catch (Throwable t) {
                Toast.makeText(a, "Could not start test ring", Toast.LENGTH_SHORT).show();
            }
        });

        a.spacer(hero, 8);
        Button reliabilityBtn = a.button(exactAndBatteryOk ? "Battery, exact alarms & Device Admin  ✓" : "Fix battery, exact alarms & Device Admin  ›",
                0xff263147, Color.WHITE);
        hero.addView(reliabilityBtn);
        reliabilityBtn.setOnClickListener(v -> a.openWorkspace("Alarm & reliability"));

        a.spacer(p, 12);
        LinearLayout presets = a.card(p);
        presets.addView(a.text("Quick presets", 18, INK, true));
        a.spacer(presets, 4);
        presets.addView(a.text("One tap adds an active engineering alarm.", 12, MUTED, false));
        a.spacer(presets, 10);
        LinearLayout presetRow = new LinearLayout(a);
        presetRow.setOrientation(LinearLayout.HORIZONTAL);
        addAlarmPreset(presetRow, "06:00\nRevision", 6, 0, "Morning revision", 0b0011111);
        addAlarmPreset(presetRow, "07:15\nClasses", 7, 15, "Get ready for classes", 0b0111111);
        addAlarmPreset(presetRow, "21:00\nNight Study", 21, 0, "Night study session", 0b1111111);
        presets.addView(presetRow);

        a.spacer(p, 12);
        LinearLayout soundCard = a.card(p);
        soundCard.addView(a.text("Sound, volume & auto-snooze", 18, INK, true));
        a.spacer(soundCard, 4);
        soundCard.addView(a.text(AlarmSettings.summaryLine(a), 12, MUTED, false));
        a.spacer(soundCard, 10);
        LinearLayout soundActions = new LinearLayout(a);
        soundActions.setOrientation(LinearLayout.HORIZONTAL);
        Button toneBtn = a.button("Choose ringtone", SOFT, INK);
        toneBtn.setTextSize(13);
        LinearLayout.LayoutParams tLp = new LinearLayout.LayoutParams(0, -2, 1);
        tLp.setMargins(0, 0, a.dp(6), 0);
        toneBtn.setOnClickListener(v -> chooseRingtoneDialog(AlarmSettings.ringtoneUri(a), false, (uri, title) -> {
            AlarmSettings.setRingtone(a, uri, title);
            Toast.makeText(a, "Default ringtone: " + title, Toast.LENGTH_SHORT).show();
            a.openWorkspace("Alarms");
        }));
        soundActions.addView(toneBtn, tLp);

        Button behaviorBtn = a.button("Volume & auto-snooze", ACCENT, Color.WHITE);
        behaviorBtn.setTextSize(13);
        behaviorBtn.setOnClickListener(v -> alarmBehaviorDialog());
        soundActions.addView(behaviorBtn, new LinearLayout.LayoutParams(0, -2, 1));
        soundCard.addView(soundActions);

        a.spacer(soundCard, 8);
        Button previewBtn = a.button("Preview ringtone (5s)", 0xfff5f6fa, INK);
        previewBtn.setTextSize(12);
        previewBtn.setOnClickListener(v -> {
            try {
                a.startForegroundService(new android.content.Intent(a, AlarmPlaybackService.class)
                        .setAction(AlarmPlaybackService.ACTION_PREVIEW)
                        .putExtra(StudyAlarmReceiver.EXTRA_RINGTONE_URI, AlarmSettings.ringtoneUri(a)));
                Toast.makeText(a, "Playing 5s preview at " + AlarmSettings.volumePercent(a) + "% volume", Toast.LENGTH_SHORT).show();
            } catch (Throwable t) {
                Toast.makeText(a, "Could not preview sound", Toast.LENGTH_SHORT).show();
            }
        });
        soundCard.addView(previewBtn);

        a.spacer(p, 12);
        LinearLayout historyCard = a.card(p);
        JSONArray history = AlarmHistory.recent(a, 12);
        LinearLayout histHeader = new LinearLayout(a);
        histHeader.setGravity(Gravity.CENTER_VERTICAL);
        histHeader.addView(a.text("Alarm history · Did it ring?", 18, INK, true), new LinearLayout.LayoutParams(0, -2, 1));
        if (history.length() > 0) {
            Button clearHist = a.button("Clear", 0xfffef2f2, 0xffb91c1c);
            clearHist.setTextSize(11);
            clearHist.setPadding(a.dp(10), a.dp(4), a.dp(10), a.dp(4));
            histHeader.addView(clearHist, new LinearLayout.LayoutParams(-2, a.dp(32)));
            clearHist.setOnClickListener(v -> {
                AlarmHistory.clear(a);
                a.openWorkspace("Alarms");
            });
        }
        historyCard.addView(histHeader);
        a.spacer(historyCard, 4);
        if (history.length() == 0) {
            historyCard.addView(a.text("No events logged yet. Every time an alarm rings, snoozes, is turned off (with puzzle status), or is missed, it is saved here.", 12, MUTED, false));
        } else {
            historyCard.addView(a.text("Exact log of when your alarms rang and how they stopped.", 12, MUTED, false));
            for (int i = 0; i < history.length(); i++) {
                JSONObject h = history.optJSONObject(i);
                if (h == null) continue;
                String status = h.optString("status", AlarmHistory.STATUS_RANG);
                int pillBg, pillInk;
                if (AlarmHistory.STATUS_DISMISSED.equals(status)) {
                    pillBg = GREEN_BG; pillInk = GREEN_INK;
                } else if (AlarmHistory.STATUS_MISSED.equals(status)) {
                    pillBg = 0xfffee2e2; pillInk = 0xffb91c1c;
                } else if (AlarmHistory.STATUS_SNOOZED.equals(status)) {
                    pillBg = 0xfffef3c7; pillInk = 0xff92400e;
                } else {
                    pillBg = SOFT; pillInk = ACCENT;
                }
                a.spacer(historyCard, 8);
                LinearLayout hRow = new LinearLayout(a);
                hRow.setOrientation(LinearLayout.VERTICAL);
                hRow.setPadding(a.dp(12), a.dp(10), a.dp(12), a.dp(10));
                hRow.setBackground(a.rounded(0xfff7f8fc, Color.TRANSPARENT, 12));

                LinearLayout hTop = new LinearLayout(a);
                hTop.setGravity(Gravity.CENTER_VERTICAL);
                String sched = h.optString("scheduled", "");
                String titleText = h.optString("label", "Study alarm") + (sched.isEmpty() ? "" : " (" + sched + ")");
                hTop.addView(a.text(titleText, 13, INK, true), new LinearLayout.LayoutParams(0, -2, 1));
                hTop.addView(a.pill(status, pillBg, pillInk));
                hRow.addView(hTop);

                String detail = h.optString("detail", "");
                String when = AlarmHistory.formatEventTime(h.optLong("at", 0L));
                String sub = when + (detail.isEmpty() ? "" : " · " + detail);
                a.spacer(hRow, 2);
                hRow.addView(a.text(sub, 11, MUTED, false));
                historyCard.addView(hRow);
            }
        }

        a.spacer(p, 12);
        LinearLayout listCard = a.card(p);
        listCard.addView(a.text("Your alarms", 19, INK, true));
        List<JSONObject> saved = StudyAlarms.list(a);
        if (saved.isEmpty()) {
            a.spacer(listCard, 8);
            listCard.addView(a.text("No alarms yet. Add one above or add the 'Study alarms & shortcuts' 3rd widget on your home screen.", 13, MUTED, false));
        } else {
            for (JSONObject alarm : saved) {
                a.spacer(listCard, 10);
                LinearLayout row = new LinearLayout(a);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(a.dp(12), a.dp(11), a.dp(12), a.dp(11));
                row.setBackground(a.rounded(0xfff7f8fc, Color.TRANSPARENT, 14));

                LinearLayout info = new LinearLayout(a);
                info.setOrientation(LinearLayout.VERTICAL);
                boolean enabled = alarm.optBoolean("enabled", false);
                String time = StudyAlarms.formatTime(alarm.optInt("hour", 7), alarm.optInt("minute", 0));
                info.addView(a.text(time + " · " + alarm.optString("label", "Study alarm"), 16, enabled ? INK : MUTED, true));
                String customTone = alarm.optString("ringtoneTitle", "");
                boolean isStrict = alarm.optBoolean("strict", false);
                String puzzleStr = alarm.optString("puzzle", "");
                String modeInfo = isStrict
                        ? "🔒 STRICT" + (puzzleStr.isEmpty() ? " · " + AlarmSettings.challengeLabel(AlarmSettings.wakeChallenge(a)) : " · " + AlarmSettings.challengeLabel(puzzleStr))
                        : "EASY";
                String meta = modeInfo + " · " + StudyAlarms.daysLabel(alarm.optInt("daysMask", 0))
                        + (alarm.optBoolean("skipHolidays") ? " · Skip holidays" : "")
                        + (alarm.optBoolean("vibrate", true) ? " · Vibrate" : "")
                        + (!customTone.isEmpty() ? " · " + customTone : "");
                info.addView(a.text(meta, 12, isStrict ? 0xffb91c1c : MUTED, isStrict));
                row.addView(info, new LinearLayout.LayoutParams(0, -2, 1));

                Switch toggle = new Switch(a);
                toggle.setChecked(enabled);
                toggle.setOnCheckedChangeListener((btn, checked) -> {
                    StudyAlarms.setEnabled(a, alarm.optString("id"), checked);
                    a.openWorkspace("Alarms");
                });
                row.addView(toggle);
                info.setOnClickListener(v -> editAlarmDialog(alarm));
                listCard.addView(row);
            }
        }

        a.spacer(p, 12);
        LinearLayout extra = a.card(p);
        extra.addView(a.text("Home screen widget & alerts", 18, INK, true));
        a.spacer(extra, 6);
        extra.addView(a.text("Long-press your home screen -> Widgets -> Semestra -> Study alarms & shortcuts (3rd widget) to keep alarms, Focus, and Attendance on one launcher card.", 13, MUTED, false));
    }

    private void addAlarmPreset(LinearLayout row, String label, int hour, int minute, String title, int daysMask) {
        Button b = a.button(label, SOFT, INK);
        b.setTextSize(12);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
        lp.setMargins(0, 0, a.dp(6), 0);
        row.addView(b, lp);
        b.setOnClickListener(v -> {
            StudyAlarms.save(a, "", hour, minute, title, daysMask, true, false, true);
            Toast.makeText(a, "Added " + StudyAlarms.formatTime(hour, minute) + " · " + title, Toast.LENGTH_SHORT).show();
            a.openWorkspace("Alarms");
        });
    }

    private void quickHoursAlarmDialog() {
        LinearLayout f = form();
        EditText hoursInput = input(f, "Ring after how many hours? (e.g. 6 or 1.5)", "6");
        hoursInput.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        EditText labelInput = input(f, "Label (optional, e.g. Wake up)", "");

        final String[] mode = {"strict"};
        final String[] puzzle = {AlarmSettings.CHALLENGE_MATH};
        a.spacer(f, 8);
        f.addView(a.text("Alarm mode (Strict locks volume & snooze)", 12, INK, true));
        a.spacer(f, 4);
        LinearLayout puzzleWrap = new LinearLayout(a);
        puzzleWrap.setOrientation(LinearLayout.VERTICAL);
        LinearLayout modeRow = choiceStringChipRow(
                new String[]{"Easy mode", "Strict (Puzzle)"},
                new String[]{"easy", "strict"},
                mode);
        f.addView(modeRow);
        a.spacer(puzzleWrap, 6);
        puzzleWrap.addView(a.text("Wake-up puzzle (for Strict mode)", 12, MUTED, true));
        a.spacer(puzzleWrap, 4);
        puzzleWrap.addView(choiceStringChipRow(
                new String[]{"Math 2×", "Photo", "Shake", "Type"},
                new String[]{AlarmSettings.CHALLENGE_MATH, AlarmSettings.CHALLENGE_PHOTO, AlarmSettings.CHALLENGE_SHAKE, AlarmSettings.CHALLENGE_TYPE},
                puzzle));
        f.addView(puzzleWrap);
        for (int i = 0; i < modeRow.getChildCount(); i++) {
            final int idx = i;
            modeRow.getChildAt(i).setOnClickListener(v -> {
                mode[0] = idx == 0 ? "easy" : "strict";
                puzzleWrap.setVisibility("strict".equals(mode[0]) ? View.VISIBLE : View.GONE);
                for (int j = 0; j < modeRow.getChildCount(); j++) {
                    Button btn = (Button) modeRow.getChildAt(j);
                    boolean sel = j == idx;
                    btn.setBackground(a.rounded(sel ? ACCENT : SOFT, Color.TRANSPARENT, 10));
                    btn.setTextColor(sel ? Color.WHITE : INK);
                }
            });
        }

        a.spacer(f, 6);
        f.addView(a.text("Sets a one-time alarm from the current time (up to 23.5 hours).", 12, MUTED, false));
        AlertDialog dialog = new AlertDialog.Builder(a)
                .setTitle("Quick alarm after X hours")
                .setView(f)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Set alarm", null)
                .create();
        dialog.setOnShowListener(shown -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            double hours;
            try {
                hours = Double.parseDouble(hoursInput.getText().toString().trim());
            } catch (Exception e) {
                hoursInput.setError("Enter hours between 0.1 and 23.5");
                return;
            }
            ZonedDateTime target = StudyAlarms.targetTimeAfterHours(ZonedDateTime.now(), hours);
            if (target == null) {
                hoursInput.setError("Enter hours between 0.1 and 23.5");
                return;
            }
            boolean isStrict = "strict".equals(mode[0]);
            if (isStrict && AlarmSettings.CHALLENGE_PHOTO.equals(puzzle[0]) && !AlarmPhotoMatcher.hasReference(a)) {
                Toast.makeText(a, "Set a reference photo in Volume & auto-snooze (or fallback math will be used)", Toast.LENGTH_LONG).show();
            }
            if (!StudyAlarms.saveAfterHours(a, hours, labelInput.getText().toString(), isStrict, isStrict ? puzzle[0] : "")) {
                hoursInput.setError("Alarm list is full (max 24)");
                return;
            }
            dialog.dismiss();
            Toast.makeText(a, (isStrict ? "Strict alarm" : "Easy alarm") + " set for " + StudyAlarms.formatTime(target.getHour(), target.getMinute()), Toast.LENGTH_LONG).show();
            a.openWorkspace("Alarms");
        }));
        dialog.show();
    }

    private void editAlarmDialog(JSONObject existing) {
        LinearLayout f = form();
        int[] time = {existing == null ? 6 : existing.optInt("hour", 6), existing == null ? 30 : existing.optInt("minute", 30)};
        Button pickTime = a.button("Alarm time  ·  " + StudyAlarms.formatTime(time[0], time[1]), SOFT, INK);
        f.addView(pickTime);
        pickTime.setOnClickListener(v -> new TimePickerDialog(a, (view, h, m) -> {
            time[0] = h;
            time[1] = m;
            pickTime.setText("Alarm time  ·  " + StudyAlarms.formatTime(h, m));
        }, time[0], time[1], false).show());
        a.spacer(f, 8);

        EditText label = input(f, "Label (e.g. Java lab wakeup)", existing == null ? "Study alarm" : existing.optString("label", "Study alarm"));

        a.spacer(f, 8);
        f.addView(a.text("Repeat days (leave unchecked for Once)", 12, MUTED, true));
        a.spacer(f, 4);
        String[] dayNames = {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"};
        int mask = existing == null ? 0b0011111 : existing.optInt("daysMask", 0);
        CheckBox[] dayBoxes = new CheckBox[7];
        LinearLayout daysRow1 = new LinearLayout(a);
        LinearLayout daysRow2 = new LinearLayout(a);
        for (int i = 0; i < 7; i++) {
            CheckBox cb = new CheckBox(a);
            cb.setText(dayNames[i]);
            cb.setTextSize(12);
            cb.setChecked((mask & (1 << i)) != 0);
            dayBoxes[i] = cb;
            (i < 4 ? daysRow1 : daysRow2).addView(cb);
        }
        f.addView(daysRow1);
        f.addView(daysRow2);

        Switch skipHolidays = new Switch(a);
        skipHolidays.setText("Skip saved college holidays");
        skipHolidays.setChecked(existing != null && existing.optBoolean("skipHolidays", false));
        f.addView(skipHolidays);

        Switch vibrate = new Switch(a);
        vibrate.setText("Vibrate while ringing");
        vibrate.setChecked(existing == null || existing.optBoolean("vibrate", true));
        f.addView(vibrate);

        final String[] mode = {existing != null && existing.optBoolean("strict", false) ? "strict" : "easy"};
        final String[] puzzle = {existing != null && !existing.optString("puzzle", "").isEmpty()
                ? existing.optString("puzzle") : AlarmSettings.CHALLENGE_MATH};

        a.spacer(f, 8);
        f.addView(a.text("Alarm mode (ask every time)", 12, INK, true));
        a.spacer(f, 4);
        LinearLayout modeRow = choiceStringChipRow(
                new String[]{"Easy mode", "Strict (Puzzle)"},
                new String[]{"easy", "strict"},
                mode);
        f.addView(modeRow);

        LinearLayout puzzleBox = new LinearLayout(a);
        puzzleBox.setOrientation(LinearLayout.VERTICAL);
        puzzleBox.setVisibility("strict".equals(mode[0]) ? View.VISIBLE : View.GONE);
        a.spacer(puzzleBox, 6);
        puzzleBox.addView(a.text("Strict puzzle (volume & snooze are locked until solved)", 11, 0xffb91c1c, true));
        a.spacer(puzzleBox, 4);
        puzzleBox.addView(choiceStringChipRow(
                new String[]{"Math 2×", "Photo", "Shake", "Type"},
                new String[]{AlarmSettings.CHALLENGE_MATH, AlarmSettings.CHALLENGE_PHOTO, AlarmSettings.CHALLENGE_SHAKE, AlarmSettings.CHALLENGE_TYPE},
                puzzle));
        a.spacer(puzzleBox, 6);
        Button refPhotoBtn = a.button(AlarmPhotoMatcher.hasReference(a)
                ? "📷 Update Photo Match reference image ✓"
                : "📷 Take Photo Match reference image", SOFT, INK);
        refPhotoBtn.setTextSize(12);
        refPhotoBtn.setOnClickListener(v -> a.launchReferencePhotoCapture(bmp ->
                refPhotoBtn.setText("📷 Update Photo Match reference image ✓")));
        puzzleBox.addView(refPhotoBtn);
        f.addView(puzzleBox);

        for (int i = 0; i < modeRow.getChildCount(); i++) {
            final int idx = i;
            modeRow.getChildAt(i).setOnClickListener(v -> {
                mode[0] = idx == 0 ? "easy" : "strict";
                puzzleBox.setVisibility("strict".equals(mode[0]) ? View.VISIBLE : View.GONE);
                for (int j = 0; j < modeRow.getChildCount(); j++) {
                    Button btn = (Button) modeRow.getChildAt(j);
                    boolean sel = j == idx;
                    btn.setBackground(a.rounded(sel ? ACCENT : SOFT, Color.TRANSPARENT, 10));
                    btn.setTextColor(sel ? Color.WHITE : INK);
                }
            });
        }

        final String[] pickedToneUri = {existing == null ? "" : existing.optString("ringtoneUri", "")};
        final String[] pickedToneTitle = {existing == null ? "" : existing.optString("ringtoneTitle", "")};
        String toneDisplay = pickedToneTitle[0].isEmpty()
                ? (pickedToneUri[0].isEmpty() ? "Global default (" + AlarmSettings.ringtoneTitle(a) + ")" : AlarmSettings.labelForUri(a, pickedToneUri[0]))
                : pickedToneTitle[0];
        a.spacer(f, 8);
        Button pickTone = a.button("Ringtone  ·  " + toneDisplay, SOFT, INK);
        pickTone.setTextSize(13);
        pickTone.setOnClickListener(v -> chooseRingtoneDialog(pickedToneUri[0], true, (uri, title) -> {
            pickedToneUri[0] = uri;
            pickedToneTitle[0] = uri.isEmpty() ? "" : title;
            String labelTxt = uri.isEmpty() ? "Global default (" + AlarmSettings.ringtoneTitle(a) + ")" : title;
            pickTone.setText("Ringtone  ·  " + labelTxt);
        }));
        f.addView(pickTone);

        ScrollView scrollForm = new ScrollView(a);
        scrollForm.addView(f);
        AlertDialog.Builder builder = new AlertDialog.Builder(a)
                .setTitle(existing == null ? "New study alarm" : "Edit study alarm")
                .setView(scrollForm)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", null);
        if (existing != null) {
            builder.setNeutralButton("Delete", (d, w) -> {
                StudyAlarms.delete(a, existing.optString("id"));
                a.openWorkspace("Alarms");
            });
        }
        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(shown -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            int newMask = 0;
            for (int i = 0; i < 7; i++) if (dayBoxes[i].isChecked()) newMask |= (1 << i);
            boolean isStrict = "strict".equals(mode[0]);
            StudyAlarms.save(a, existing == null ? "" : existing.optString("id"),
                    time[0], time[1], label.getText().toString(),
                    newMask, true, skipHolidays.isChecked(), vibrate.isChecked(),
                    pickedToneUri[0], pickedToneTitle[0], isStrict, isStrict ? puzzle[0] : "");
            dialog.dismiss();
            if (!AlarmReliability.isIgnoringBatteryOptimizations(a) || !AlarmReliability.canScheduleExactAlarms(a)) {
                Toast.makeText(a, "Alarm saved — check Battery/Exact Alarm in Alarm & reliability if delayed", Toast.LENGTH_LONG).show();
            }
            a.openWorkspace("Alarms");
        }));
        dialog.show();
    }

    private void chooseRingtoneDialog(String currentUri, boolean allowGlobalDefault,
                                      java.util.function.BiConsumer<String, String> onSelected) {
        List<String> labels = new ArrayList<>();
        List<String> uris = new ArrayList<>();
        if (allowGlobalDefault) {
            labels.add("Use global default (" + AlarmSettings.ringtoneTitle(a) + ")");
            uris.add("");
        }
        labels.add("High-Alert Siren (Built-in loud tone)");
        uris.add(AlarmSettings.TONE_BUILTIN_SIREN);
        labels.add("Urgent Radar (Built-in sharp pulse)");
        uris.add(AlarmSettings.TONE_BUILTIN_RADAR);
        if (!allowGlobalDefault) {
            labels.add("System default alarm");
            uris.add(AlarmSettings.TONE_SYSTEM_DEFAULT);
        }
        labels.add("Pick from phone ringtones…");
        uris.add("__SYSTEM_PICKER__");
        labels.add("Pick audio file (MP3 / WAV / M4A)…");
        uris.add("__FILE_PICKER__");

        new AlertDialog.Builder(a)
                .setTitle("Choose alarm ringtone")
                .setItems(labels.toArray(new String[0]), (d, which) -> {
                    String choice = uris.get(which);
                    if ("__SYSTEM_PICKER__".equals(choice)) {
                        a.launchRingtonePicker(currentUri, onSelected);
                    } else if ("__FILE_PICKER__".equals(choice)) {
                        a.launchAudioFilePicker(onSelected);
                    } else {
                        String title = choice.isEmpty() ? "" : AlarmSettings.labelForUri(a, choice);
                        onSelected.accept(choice, title);
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void alarmBehaviorDialog() {
        LinearLayout f = form();

        final int[] volPct = {AlarmSettings.volumePercent(a)};
        final int[] ringMins = {AlarmSettings.ringDurationMinutes(a)};
        final int[] snoozeMins = {AlarmSettings.snoozeMinutes(a)};
        final int[] maxSnoozes = {AlarmSettings.maxAutoSnoozes(a)};
        final String[] challenge = {AlarmSettings.wakeChallenge(a)};
        final String[] volBtn = {AlarmSettings.volumeButtonAction(a)};

        f.addView(a.text("Alarm volume level", 13, INK, true));
        a.spacer(f, 4);
        f.addView(choiceChipRow(
                new String[]{"70%", "85%", "100% Max"},
                new int[]{70, 85, 100},
                volPct));

        Switch boostVol = new Switch(a);
        boostVol.setText("Boost phone alarm volume when ringing");
        boostVol.setChecked(AlarmSettings.forceVolumeBoost(a));
        f.addView(boostVol);

        Switch fadeIn = new Switch(a);
        fadeIn.setText("Gradual volume ramp (15s fade-in)");
        fadeIn.setChecked(AlarmSettings.gradualFadeIn(a));
        f.addView(fadeIn);

        a.spacer(f, 10);
        f.addView(a.text("Ring duration before auto-snooze", 13, INK, true));
        a.spacer(f, 4);
        f.addView(choiceChipRow(
                new String[]{"1m", "2m", "5m", "10m", "Cont."},
                new int[]{1, 2, 5, 10, 0},
                ringMins));

        a.spacer(f, 8);
        Switch autoSnooze = new Switch(a);
        autoSnooze.setText("Auto-snooze if unanswered");
        autoSnooze.setChecked(AlarmSettings.autoSnoozeEnabled(a));
        f.addView(autoSnooze);

        a.spacer(f, 6);
        f.addView(a.text("Snooze interval", 13, INK, true));
        a.spacer(f, 4);
        f.addView(choiceChipRow(
                new String[]{"3m", "5m", "10m", "15m"},
                new int[]{3, 5, 10, 15},
                snoozeMins));

        a.spacer(f, 8);
        f.addView(a.text("Max auto-snoozes", 13, INK, true));
        a.spacer(f, 4);
        f.addView(choiceChipRow(
                new String[]{"3×", "5×", "10×", "Unlim."},
                new int[]{3, 5, 10, 0},
                maxSnoozes));

        a.spacer(f, 10);
        f.addView(a.text("Default wake-up puzzle", 13, INK, true));
        a.spacer(f, 4);
        f.addView(choiceStringChipRow(
                new String[]{"Off", "Math", "Photo", "Shake"},
                new String[]{AlarmSettings.CHALLENGE_NONE, AlarmSettings.CHALLENGE_MATH, AlarmSettings.CHALLENGE_PHOTO, AlarmSettings.CHALLENGE_SHAKE},
                challenge));
        a.spacer(f, 4);
        f.addView(choiceStringChipRow(
                new String[]{"Type phrase", "Hold 3s"},
                new String[]{AlarmSettings.CHALLENGE_TYPE, AlarmSettings.CHALLENGE_HOLD},
                challenge));

        a.spacer(f, 8);
        Button refPhoto = a.button(AlarmPhotoMatcher.hasReference(a)
                ? "📷 Update Photo Match reference image ✓"
                : "📷 Set Photo Match reference image", SOFT, INK);
        refPhoto.setTextSize(12);
        refPhoto.setOnClickListener(v -> a.launchReferencePhotoCapture(bmp ->
                refPhoto.setText("📷 Update Photo Match reference image ✓")));
        f.addView(refPhoto);

        a.spacer(f, 8);
        Switch wakeCheck = new Switch(a);
        wakeCheck.setText("Wake-up check 3m after strict alarm");
        wakeCheck.setChecked(AlarmSettings.wakeCheckEnabled(a));
        f.addView(wakeCheck);

        a.spacer(f, 10);
        f.addView(a.text("Volume buttons (Easy mode only)", 13, INK, true));
        a.spacer(f, 4);
        f.addView(choiceStringChipRow(
                new String[]{"Snooze", "Ignore"},
                new String[]{AlarmSettings.VOL_BTN_SNOOZE, AlarmSettings.VOL_BTN_IGNORE},
                volBtn));

        ScrollView scroll = new ScrollView(a);
        scroll.addView(f);
        new AlertDialog.Builder(a)
                .setTitle("Volume, duration & auto-snooze")
                .setView(scroll)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (d, w) -> {
                    AlarmSettings.setVolumePercent(a, volPct[0]);
                    AlarmSettings.setForceVolumeBoost(a, boostVol.isChecked());
                    AlarmSettings.setGradualFadeIn(a, fadeIn.isChecked());
                    AlarmSettings.setRingDurationMinutes(a, ringMins[0]);
                    AlarmSettings.setAutoSnoozeEnabled(a, autoSnooze.isChecked());
                    AlarmSettings.setSnoozeMinutes(a, snoozeMins[0]);
                    AlarmSettings.setMaxAutoSnoozes(a, maxSnoozes[0]);
                    AlarmSettings.setWakeChallenge(a, challenge[0]);
                    AlarmSettings.setWakeCheckEnabled(a, wakeCheck.isChecked());
                    AlarmSettings.setVolumeButtonAction(a, volBtn[0]);
                    Toast.makeText(a, "Alarm settings saved", Toast.LENGTH_SHORT).show();
                    a.openWorkspace("Alarms");
                })
                .show();
    }

    private LinearLayout choiceChipRow(String[] labels, int[] values, int[] holder) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button[] btns = new Button[labels.length];
        Runnable sync = () -> {
            for (int i = 0; i < btns.length; i++) {
                boolean sel = values[i] == holder[0];
                btns[i].setBackground(a.rounded(sel ? ACCENT : SOFT, Color.TRANSPARENT, 10));
                btns[i].setTextColor(sel ? Color.WHITE : INK);
            }
        };
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            Button b = a.button(labels[i], SOFT, INK);
            b.setTextSize(11);
            b.setPadding(a.dp(4), a.dp(6), a.dp(4), a.dp(6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            if (i < labels.length - 1) lp.setMargins(0, 0, a.dp(4), 0);
            b.setOnClickListener(v -> { holder[0] = values[idx]; sync.run(); });
            btns[i] = b;
            row.addView(b, lp);
        }
        sync.run();
        return row;
    }

    private LinearLayout choiceStringChipRow(String[] labels, String[] values, String[] holder) {
        LinearLayout row = new LinearLayout(a);
        row.setOrientation(LinearLayout.HORIZONTAL);
        Button[] btns = new Button[labels.length];
        Runnable sync = () -> {
            for (int i = 0; i < btns.length; i++) {
                boolean sel = values[i].equals(holder[0]);
                btns[i].setBackground(a.rounded(sel ? ACCENT : SOFT, Color.TRANSPARENT, 10));
                btns[i].setTextColor(sel ? Color.WHITE : INK);
            }
        };
        for (int i = 0; i < labels.length; i++) {
            final int idx = i;
            Button b = a.button(labels[i], SOFT, INK);
            b.setTextSize(11);
            b.setPadding(a.dp(4), a.dp(6), a.dp(4), a.dp(6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, 1);
            if (i < labels.length - 1) lp.setMargins(0, 0, a.dp(4), 0);
            b.setOnClickListener(v -> { holder[0] = values[idx]; sync.run(); });
            btns[i] = b;
            row.addView(b, lp);
        }
        sync.run();
        return row;
    }

    void alarmReliability(LinearLayout p) {
        int ready = AlarmReliability.readyCoreChecks(a);
        int total = AlarmReliability.totalCoreChecks();
        boolean allCoreOk = ready == total;

        LinearLayout hero = a.card(p);
        hero.setBackground(a.gradientRounded(0xff111827, 0xff1f2a44, 22));
        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(a.text("ALARM & APP RELIABILITY", 10, 0xffbceb78, true), new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(a.pill(ready + "/" + total + " CHECKS",
                allCoreOk ? 0x2fbceb78 : 0x3fffb4a3,
                allCoreOk ? 0xffefffd8 : 0xffffe5de));
        hero.addView(top);
        a.spacer(hero, 10);
        hero.addView(a.text(allCoreOk ? "Alarms & background checks ready" : "Prevent Android from stopping alarms", 21, Color.WHITE, true));
        a.spacer(hero, 6);
        hero.addView(a.text("Allowing Unrestricted battery, Exact alarms, and Notifications keeps Semestra study alarms, Pomodoro alerts, and your study shield working even when the screen is off.",
                13, 0xffdedcf6, false));

        a.spacer(p, 12);
        LinearLayout checks = a.card(p);
        checks.addView(a.text("Android system protections", 19, INK, true));
        a.spacer(checks, 4);
        checks.addView(a.text("Tap each item that says Action needed, then return here to re-check.", 12, MUTED, false));

        boolean batteryFree = AlarmReliability.isIgnoringBatteryOptimizations(a);
        reliabilityRow(checks, "Battery optimization",
                batteryFree ? "Unrestricted · OS will not Doze-kill Semestra alarms" : "Restricted/Optimized · may stop alarms after screen off",
                batteryFree, "Battery settings", () -> AlarmReliability.openBatteryOptimizationSettings(a));

        boolean exactAlarms = AlarmReliability.canScheduleExactAlarms(a);
        reliabilityRow(checks, "Exact alarms (Alarms & reminders)",
                exactAlarms ? "Allowed · alarms fire at exact minute" : "Needs permission · alarms can be delayed by minutes",
                exactAlarms, "Allow exact alarms", () -> AlarmReliability.openExactAlarmSettings(a));

        boolean notifyOk = AlarmReliability.notificationsEnabled(a);
        reliabilityRow(checks, "Alarm notifications & sound",
                notifyOk ? "Enabled · notifications can ring and alert" : "Blocked · alarm alerts cannot be displayed",
                notifyOk, "Notification settings", () -> AlarmReliability.openNotificationSettings(a));

        boolean fullScreenOk = AlarmReliability.canUseFullScreenIntent(a);
        reliabilityRow(checks, "Lock-screen full-screen alarms",
                fullScreenOk ? "Allowed · can wake screen when an alarm rings" : "Needs permission · alarm may only show as banner",
                fullScreenOk, "Full-screen alarms", () -> AlarmReliability.openFullScreenIntentSettings(a));

        boolean unusedOk = AlarmReliability.isUnusedAppWhitelisted(a);
        reliabilityRow(checks, "Pause app activity if unused",
                unusedOk ? "Kept active · permissions stay granted" : "Auto-revoke active · App info -> turn off Pause if unused",
                unusedOk, "Open App Info", () -> AlarmReliability.openAppInfoSettings(a));

        a.spacer(p, 12);
        LinearLayout adminCard = a.card(p);
        boolean adminActive = AlarmReliability.isDeviceAdminActive(a);
        adminCard.addView(a.text("Device Administrator (Find My Device style)", 18, INK, true));
        a.spacer(adminCard, 6);
        adminCard.addView(a.text(adminActive
                ? "Status: ACTIVE · Accidental casual uninstall is blocked until you turn off Semestra inside Settings -> Security -> Device admin apps.\n\nHonest note: Android and Vivo do not allow Device Admin to bypass Battery optimization by itself — also set Battery -> Unrestricted above."
                : "Status: OFF · Grants Semestra Android Device Administrator status (just like Find My Device) so casual uninstall is blocked until deactivated.\n\nHonest note: To stop Vivo/Android from sleeping alarms, you must ALSO enable Battery -> Unrestricted and Autostart above.",
                13, MUTED, false));
        a.spacer(adminCard, 10);
        Button adminBtn = a.button(adminActive ? "Deactivate Device Admin" : "Activate Device Admin",
                adminActive ? SOFT : ACCENT, adminActive ? INK : Color.WHITE);
        adminCard.addView(adminBtn);
        adminBtn.setOnClickListener(v -> {
            if (adminActive) {
                new AlertDialog.Builder(a)
                        .setTitle("Deactivate Device Admin?")
                        .setMessage("Turning off Device Admin removes uninstall protection. You can re-enable it anytime.")
                        .setNegativeButton("Keep active", null)
                        .setPositiveButton("Deactivate", (d, w) -> {
                            AlarmReliability.removeDeviceAdmin(a);
                            a.openWorkspace("Alarm & reliability");
                        }).show();
            } else {
                AlarmReliability.requestDeviceAdmin(a);
            }
        });

        a.spacer(p, 12);
        LinearLayout oem = a.card(p);
        oem.addView(a.text("Phone manufacturer keep-alive", 18, INK, true));
        a.spacer(oem, 6);
        oem.addView(a.text(AlarmReliability.oemGuidance(), 13, MUTED, false));
        a.spacer(oem, 10);
        Button oemBtn = a.button("Open phone battery / autostart settings", SOFT, INK);
        oem.addView(oemBtn);
        oemBtn.setOnClickListener(v -> AlarmReliability.openOemBackgroundSettings(a));
        a.spacer(oem, 8);
        Button appInfoBtn = a.button("Open Semestra App Info (Battery -> Unrestricted)", 0xffe9eff9, INK);
        oem.addView(appInfoBtn);
        appInfoBtn.setOnClickListener(v -> AlarmReliability.openAppInfoSettings(a));
    }

    private void reliabilityRow(LinearLayout parent, String title, String detail, boolean ok,
                                String buttonLabel, Runnable action) {
        a.spacer(parent, 10);
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(12), a.dp(11), a.dp(12), a.dp(11));
        box.setBackground(a.rounded(0xfff7f8fc, Color.TRANSPARENT, 14));

        LinearLayout header = new LinearLayout(a);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(a.text(title, 15, INK, true), new LinearLayout.LayoutParams(0, -2, 1));
        header.addView(a.pill(ok ? "READY" : "FIX", ok ? GREEN_BG : 0xffffe8e3, ok ? GREEN_INK : 0xffa13e2d));
        box.addView(header);
        a.spacer(box, 4);
        box.addView(a.text(detail, 12, MUTED, false));
        a.spacer(box, 8);
        Button btn = a.button(ok ? buttonLabel + " ✓" : buttonLabel + "  →", ok ? Color.WHITE : INK, ok ? INK : Color.WHITE);
        box.addView(btn);
        btn.setOnClickListener(v -> action.run());
        parent.addView(box);
    }

    void attendance(LinearLayout p) {
        JSONObject snap = AttendancePortal.snapshot(a);
        long updatedAt = snap.optLong("updatedAt", 0L);
        long now = System.currentTimeMillis();
        if (!AttendanceSyncService.isSyncing()
                && (now - updatedAt > 60_000L)
                && (now - AttendanceSyncService.lastTriggerAt() > 60_000L)) {
            AttendanceSyncService.startNow(a);
        }
        int pct = snap.optInt("overallPercent", -1);
        int attended = snap.optInt("attended", 0);
        int total = snap.optInt("total", 0);
        int absent = snap.optInt("absent", Math.max(0, total - attended));
        int need = total > 0 ? AttendancePortal.classesNeededFor75(attended, total) : 0;
        int buffer = total > 0 ? AttendancePortal.safeBunkBuffer(attended, total) : 0;

        // 1. Flagship Dark Gradient Hero Card
        LinearLayout hero = a.card(p);
        hero.setBackground(a.gradientRounded(0xff111827, 0xff1e293b, 24));
        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(a.text("ATTENDANCE OVERVIEW", 10, 0xffbceb78, true), new LinearLayout.LayoutParams(0, -2, 1));
        if (updatedAt > 0 && total > 0) {
            String badge = need > 0 ? "SHORTAGE" : buffer == 0 ? "ON 75% EDGE" : "SAFE >= 75%";
            int badgeBg = need > 0 ? 0x3fff8a80 : buffer == 0 ? 0x3fffd54f : 0x2fbceb78;
            int badgeFg = need > 0 ? 0xffffdad6 : buffer == 0 ? 0xffffecb3 : 0xffefffd8;
            top.addView(a.pill(badge, badgeBg, badgeFg));
        } else {
            top.addView(a.pill("PORTAL READY", 0x2fbceb78, 0xffefffd8));
        }
        hero.addView(top);
        a.spacer(hero, 10);

        if (updatedAt > 0) {
            LinearLayout scoreRow = new LinearLayout(a);
            scoreRow.setGravity(Gravity.BOTTOM);
            scoreRow.addView(a.text((pct >= 0 ? pct : (total > 0 ? Math.round(attended * 100f / total) : 0)) + "%", 44, Color.WHITE, true));
            TextView frac = a.text("  " + attended + " of " + total + " classes", 14, 0xffdedcf6, false);
            frac.setPadding(0, 0, 0, a.dp(8));
            scoreRow.addView(frac, new LinearLayout.LayoutParams(0, -2, 1));
            JSONObject prev = snap.optJSONObject("previous");
            if (prev != null && prev.optInt("overallPercent", -1) >= 0 && pct >= 0) {
                int diff = pct - prev.optInt("overallPercent", -1);
                if (diff != 0) {
                    scoreRow.addView(a.pill((diff > 0 ? "+" : "") + diff + "%",
                            diff > 0 ? 0x2fbceb78 : 0x3fff8a80,
                            diff > 0 ? 0xffefffd8 : 0xffffdad6));
                }
            }
            hero.addView(scoreRow);
            a.spacer(hero, 10);

            LinearLayout metrics = new LinearLayout(a);
            heroStat(metrics, String.valueOf(attended), "Attended");
            heroStat(metrics, String.valueOf(absent), "Absent");
            heroStat(metrics, total <= 0 ? "—" : need > 0 ? "Need " + need : "+" + buffer + " safe", "75% Margin");
            hero.addView(metrics);

            String streak = snap.optString("streakText");
            String week = snap.optString("weekSummary");
            String odLeave = snap.optString("odLeaveSummary");
            if (!streak.isEmpty() || !week.isEmpty() || !odLeave.isEmpty()) {
                a.spacer(hero, 10);
                StringBuilder meta = new StringBuilder();
                if (!streak.isEmpty()) meta.append(streak);
                if (!week.isEmpty()) {
                    if (meta.length() > 0) meta.append("  ·  ");
                    meta.append(week);
                }
                if (!odLeave.isEmpty()) {
                    if (meta.length() > 0) meta.append("\n");
                    meta.append(odLeave);
                }
                hero.addView(a.text(meta.toString(), 12, 0xffb7c4d6, false));
            }

            a.spacer(hero, 8);
            hero.addView(a.text("Last refreshed: " + AttendancePortal.formatTimestamp(updatedAt), 11, 0xffbceb78, false));
            String lastRun = AttendancePortal.lastSyncStatus(a);
            if (AttendanceSyncService.isSyncing()) {
                hero.addView(a.text("Syncing live attendance…", 11, 0xffffecb3, false));
            } else if (!lastRun.isEmpty() && !lastRun.startsWith("Synced")) {
                hero.addView(a.text("Sync note: " + lastRun, 11, 0xffffdad6, false));
            }
            if (prev != null && prev.optLong("updatedAt", 0L) > 0) {
                hero.addView(a.text("Previous: " + prev.optInt("overallPercent", 0) + "% ("
                        + prev.optInt("attended", 0) + "/" + prev.optInt("total", 0) + ") on "
                        + AttendancePortal.formatTimestamp(prev.optLong("updatedAt", 0L)), 11, 0xff9aa8bc, false));
            }
        } else {
            hero.addView(a.text("Sync your live attendance", 24, Color.WHITE, true));
            a.spacer(hero, 6);
            hero.addView(a.text("Open your college portal below, sign in once (cookies stay saved), then visit Home or Subjects and tap Sync to load detailed breakdowns.", 13, 0xffdedcf6, false));
        }

        a.spacer(hero, 14);
        boolean activeSync = AttendanceSyncService.isSyncing();
        LinearLayout heroActions = new LinearLayout(a);
        Button syncMain = a.button(activeSync ? "Syncing attendance…" : "↻ Sync attendance", 0xffbceb78, 0xff111827);
        syncMain.setEnabled(!activeSync);
        heroActions.addView(syncMain, new LinearLayout.LayoutParams(0, a.dp(44), 1));
        syncMain.setOnClickListener(v -> {
            if (AttendanceSyncService.startNow(a)) {
                Toast.makeText(a, "Syncing attendance in background…", Toast.LENGTH_SHORT).show();
                a.openWorkspace("Attendance");
            }
        });
        View gap = new View(a);
        heroActions.addView(gap, new LinearLayout.LayoutParams(a.dp(8), 1));
        Button portalSide = a.button("Portal ↗", 0xff263147, Color.WHITE);
        portalSide.setTextSize(12);
        heroActions.addView(portalSide);
        portalSide.setOnClickListener(v -> AttendancePortal.openDirect(a));
        hero.addView(heroActions);

        // 1b. Interactive What-If Attendance Simulator (does not alter synced data)
        if (total > 0) {
            a.spacer(p, 12);
            LinearLayout sim = a.card(p);
            sim.addView(a.text("What-if attendance simulator", 17, INK, true));
            a.spacer(sim, 4);
            TextView simSummary = a.text("", 13, MUTED, false);
            sim.addView(simSummary);
            int[] simState = {attended, total};
            Runnable updateSim = () -> {
                int sa = simState[0], st = simState[1];
                int spct = st > 0 ? Math.round(sa * 100f / st) : 0;
                int sneed = AttendancePortal.classesNeededFor75(sa, st);
                int sbuf = AttendancePortal.safeBunkBuffer(sa, st);
                String status = spct >= 75
                        ? "Safe to miss " + sbuf + (sbuf == 1 ? " class" : " classes") + " and stay >= 75%"
                        : "Need " + sneed + " consecutive " + (sneed == 1 ? "class" : "classes") + " for 75%";
                simSummary.setText("Simulated: " + spct + "% (" + sa + "/" + st + ") · " + status);
                simSummary.setTextColor(spct >= 75 ? 0xff2b6e4f : 0xffb33a2b);
            };
            updateSim.run();
            a.spacer(sim, 10);
            LinearLayout simRow = new LinearLayout(a);
            Button plusAtt = a.button("+1 Attend", 0xffdeedce, 0xff2b5b49);
            Button plusMiss = a.button("+1 Miss", 0xfffce8e6, 0xff9f2d22);
            Button resetSim = a.button("Reset", SOFT, INK);
            simRow.addView(plusAtt, new LinearLayout.LayoutParams(0, a.dp(40), 1));
            simRow.addView(new View(a), new LinearLayout.LayoutParams(a.dp(6), 1));
            simRow.addView(plusMiss, new LinearLayout.LayoutParams(0, a.dp(40), 1));
            simRow.addView(new View(a), new LinearLayout.LayoutParams(a.dp(6), 1));
            simRow.addView(resetSim, new LinearLayout.LayoutParams(0, a.dp(40), 0.75f));
            sim.addView(simRow);
            plusAtt.setOnClickListener(v -> { simState[0]++; simState[1]++; updateSim.run(); });
            plusMiss.setOnClickListener(v -> { simState[1]++; updateSim.run(); });
            resetSim.setOnClickListener(v -> { simState[0] = attended; simState[1] = total; updateSim.run(); });
        }

        // 2. Subject-wise Breakdown Cards
        JSONArray subjects = snap.optJSONArray("subjects");
        if (subjects != null && subjects.length() > 0) {
            a.spacer(p, 12);
            LinearLayout subCard = a.card(p);
            LinearLayout subHead = new LinearLayout(a);
            subHead.setGravity(Gravity.CENTER_VERTICAL);
            subHead.addView(a.text("Subject breakdown", 19, INK, true), new LinearLayout.LayoutParams(0, -2, 1));
            subHead.addView(a.pill(subjects.length() + " SUBJECTS", SOFT, ACCENT));
            subCard.addView(subHead);
            a.spacer(subCard, 4);
            subCard.addView(a.text("75% VTU eligibility margin per subject. Open Subjects tab in portal and tap Sync to update.", 12, MUTED, false));

            List<JSONObject> sortedSubjects = new ArrayList<>();
            for (int i = 0; i < subjects.length(); i++) {
                JSONObject s = subjects.optJSONObject(i);
                if (s != null) sortedSubjects.add(s);
            }
            sortedSubjects.sort((x, y) -> {
                int xt = x.optInt("total", 0), yt = y.optInt("total", 0);
                if (xt == 0 && yt > 0) return 1;
                if (yt == 0 && xt > 0) return -1;
                return Integer.compare(x.optInt("percent", 100), y.optInt("percent", 100));
            });

            for (JSONObject s : sortedSubjects) {
                int sAtt = s.optInt("attended", 0);
                int sTot = s.optInt("total", 0);
                int sAbs = Math.max(0, sTot - sAtt);
                int sPct = s.optInt("percent", -1);
                int sNeed = sTot > 0 ? AttendancePortal.classesNeededFor75(sAtt, sTot) : 0;
                int sBuf = sTot > 0 ? AttendancePortal.safeBunkBuffer(sAtt, sTot) : 0;

                a.spacer(subCard, 10);
                LinearLayout row = new LinearLayout(a);
                row.setOrientation(LinearLayout.VERTICAL);
                row.setPadding(a.dp(12), a.dp(11), a.dp(12), a.dp(11));
                row.setBackground(a.rounded(0xfff7f8fc, Color.TRANSPARENT, 14));

                LinearLayout rowTop = new LinearLayout(a);
                rowTop.setGravity(Gravity.CENTER_VERTICAL);
                LinearLayout titleCol = new LinearLayout(a);
                titleCol.setOrientation(LinearLayout.VERTICAL);
                String code = s.optString("code", "");
                if (!code.isEmpty()) titleCol.addView(a.text(code, 10, ACCENT, true));
                titleCol.addView(a.text(s.optString("name", "Subject"), 14, INK, true));
                rowTop.addView(titleCol, new LinearLayout.LayoutParams(0, -2, 1));

                int pctColor = sTot == 0 ? MUTED : sNeed > 0 ? 0xffb3261e : sBuf == 0 ? 0xff9a6700 : GREEN_INK;
                rowTop.addView(a.text(sPct >= 0 ? sPct + "%" : "—", 20, pctColor, true));
                row.addView(rowTop);

                if (sTot > 0) {
                    a.spacer(row, 8);
                    int barColor = sNeed > 0 ? 0xffd9534f : sBuf == 0 ? 0xffe09f3e : 0xff4f8a36;
                    addProgressBar(row, Math.max(0.03f, (float) sAtt / sTot), barColor);
                }

                a.spacer(row, 8);
                LinearLayout rowFoot = new LinearLayout(a);
                rowFoot.setGravity(Gravity.CENTER_VERTICAL);
                String countTxt = sTot == 0 ? "No classes recorded yet" : sAtt + " of " + sTot + " classes · " + sAbs + " absent";
                rowFoot.addView(a.text(countTxt, 12, MUTED, false), new LinearLayout.LayoutParams(0, -2, 1));

                String pillTxt = sTot == 0 ? "PENDING" : sNeed > 0 ? "NEED " + sNeed : sBuf == 0 ? "ON EDGE" : "SAFE +" + sBuf;
                int pillBg = sTot == 0 ? SOFT : sNeed > 0 ? 0xffffe8e3 : sBuf == 0 ? 0xfffff3cd : GREEN_BG;
                int pillFg = sTot == 0 ? MUTED : sNeed > 0 ? 0xffa13e2d : sBuf == 0 ? 0xff8a6100 : GREEN_INK;
                rowFoot.addView(a.pill(pillTxt, pillBg, pillFg));
                row.addView(rowFoot);
                subCard.addView(row);
            }
        }

        // 3. Recent Classes Timeline
        JSONArray recent = snap.optJSONArray("recentClasses");
        if (recent != null && recent.length() > 0) {
            a.spacer(p, 12);
            LinearLayout recentCard = a.card(p);
            recentCard.addView(a.text("Recent classes", 19, INK, true));
            a.spacer(recentCard, 4);
            recentCard.addView(a.text("Latest sessions captured from portal Home.", 12, MUTED, false));
            for (int i = 0; i < recent.length(); i++) {
                JSONObject r = recent.optJSONObject(i);
                if (r == null) continue;
                a.spacer(recentCard, 8);
                LinearLayout item = new LinearLayout(a);
                item.setGravity(Gravity.CENTER_VERTICAL);
                item.setPadding(a.dp(11), a.dp(9), a.dp(11), a.dp(9));
                item.setBackground(a.rounded(0xfff7f8fc, Color.TRANSPARENT, 12));
                LinearLayout left = new LinearLayout(a);
                left.setOrientation(LinearLayout.VERTICAL);
                left.addView(a.text(r.optString("subject"), 13, INK, true));
                left.addView(a.text(r.optString("code") + " · " + r.optString("date"), 11, MUTED, false));
                item.addView(left, new LinearLayout.LayoutParams(0, -2, 1));
                String status = r.optString("status", "Present");
                boolean present = "Present".equalsIgnoreCase(status);
                boolean absentSt = "Absent".equalsIgnoreCase(status);
                item.addView(a.pill(status.toUpperCase(Locale.ROOT),
                        present ? GREEN_BG : absentSt ? 0xffffe8e3 : SOFT,
                        present ? GREEN_INK : absentSt ? 0xffa13e2d : ACCENT));
                recentCard.addView(item);
            }
        }

        // 4. Daily Auto-Sync & Portal Configuration
        a.spacer(p, 12);
        LinearLayout config = a.card(p);
        config.addView(a.text("Daily auto-sync & portal", 18, INK, true));
        a.spacer(config, 8);
        Switch autoSync = new Switch(a);
        autoSync.setText("Auto-sync daily after classes");
        autoSync.setTextColor(INK);
        autoSync.setTextSize(15);
        autoSync.setChecked(AttendancePortal.isAutoSyncEnabled(a));
        autoSync.setOnCheckedChangeListener((btn, checked) -> {
            AttendancePortal.setAutoSyncEnabled(a, checked);
            a.openWorkspace("Attendance");
        });
        config.addView(autoSync);
        a.spacer(config, 6);
        String syncStatus = AttendancePortal.lastSyncStatus(a);
        config.addView(a.text("Next sync: " + AttendanceSyncScheduler.nextSummary(a)
                + (syncStatus.isEmpty() ? "" : "\nLast run: " + syncStatus)
                + "\nPortal URL: " + AttendancePortal.portalUrl(a), 12, MUTED, false));
        softButton(config, "Edit attendance link (" + AttendancePortal.portalUrl(a) + ")", () -> AttendancePortal.editLinkDialog(a, () -> a.openWorkspace("Attendance")));
        softButton(config, "Choose installed college app / custom link", () -> new WorkspaceScreens(a).configureAttendance());
    }

    void results(LinearLayout p) {
        JSONObject snap = ResultsPortal.snapshot(a);
        long updatedAt = snap.optLong("updatedAt", 0L);
        double cgpa = snap.optDouble("cgpa", -1);
        int backlogs = snap.optInt("backlogs", -1);
        double credits = snap.optDouble("creditsEarned", -1);
        int cleared = snap.optInt("subjectsCleared", -1);
        int failed = snap.optInt("subjectsFailed", -1);
        double bestSgpa = snap.optDouble("bestSgpa", -1);

        // 1. Flagship Dark Gradient Hero Card (Manual Sync ONLY)
        LinearLayout hero = a.card(p);
        hero.setBackground(a.gradientRounded(0xff111827, 0xff1e293b, 24));
        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(a.text("EXAM RESULTS", 10, 0xffbceb78, true), new LinearLayout.LayoutParams(0, -2, 1));
        if (updatedAt > 0 && backlogs >= 0) {
            top.addView(a.pill(backlogs == 0 ? "ALL CLEAR" : backlogs + (backlogs == 1 ? " BACKLOG" : " BACKLOGS"),
                    backlogs == 0 ? 0x2fbceb78 : 0x3fff8a80,
                    backlogs == 0 ? 0xffefffd8 : 0xffffdad6));
        } else {
            top.addView(a.pill("MANUAL SYNC", 0x2fbceb78, 0xffefffd8));
        }
        hero.addView(top);
        a.spacer(hero, 10);

        if (updatedAt > 0) {
            LinearLayout scoreRow = new LinearLayout(a);
            scoreRow.setGravity(Gravity.BOTTOM);
            scoreRow.addView(a.text(cgpa >= 0 ? String.format(Locale.US, "%.2f", cgpa) : "—", 44, Color.WHITE, true));
            TextView cgpaLabel = a.text("  CGPA", 14, 0xffdedcf6, false);
            cgpaLabel.setPadding(0, 0, 0, a.dp(8));
            scoreRow.addView(cgpaLabel, new LinearLayout.LayoutParams(0, -2, 1));
            JSONObject prev = snap.optJSONObject("previous");
            if (prev != null && prev.optDouble("cgpa", -1) >= 0 && cgpa >= 0) {
                double diff = cgpa - prev.optDouble("cgpa", -1);
                if (Math.abs(diff) >= 0.005) {
                    scoreRow.addView(a.pill(String.format(Locale.US, "%+.2f", diff),
                            diff > 0 ? 0x2fbceb78 : 0x3fff8a80,
                            diff > 0 ? 0xffefffd8 : 0xffffdad6));
                }
            }
            hero.addView(scoreRow);
            a.spacer(hero, 10);

            LinearLayout metrics = new LinearLayout(a);
            heroStat(metrics, backlogs >= 0 ? String.valueOf(backlogs) : "—", "Backlogs");
            heroStat(metrics, credits >= 0 ? (credits == Math.rint(credits) ? String.valueOf(Math.round(credits)) : String.format(Locale.US, "%.1f", credits)) : "—", "Credits");
            heroStat(metrics, bestSgpa >= 0 ? String.format(Locale.US, "%.2f", bestSgpa) : "—", "Best SGPA");
            hero.addView(metrics);

            if (cleared >= 0 || failed >= 0 || !snap.optString("studentMeta").isEmpty()) {
                a.spacer(hero, 10);
                StringBuilder meta = new StringBuilder();
                if (!snap.optString("studentMeta").isEmpty()) meta.append(snap.optString("studentMeta"));
                if (cleared >= 0) {
                    if (meta.length() > 0) meta.append("\n");
                    meta.append(cleared).append(" cleared");
                    if (failed >= 0) meta.append(" · ").append(failed).append(" failed");
                }
                hero.addView(a.text(meta.toString(), 12, 0xffb7c4d6, false));
            }

            a.spacer(hero, 8);
            hero.addView(a.text("Last refreshed: " + AttendancePortal.formatTimestamp(updatedAt), 11, 0xffbceb78, false));
            if (prev != null && prev.optLong("updatedAt", 0L) > 0) {
                hero.addView(a.text(String.format(Locale.US, "Previous: %.2f CGPA · %d backlogs on %s",
                        prev.optDouble("cgpa", 0), prev.optInt("backlogs", 0),
                        AttendancePortal.formatTimestamp(prev.optLong("updatedAt", 0L))), 11, 0xff9aa8bc, false));
            }
        } else {
            hero.addView(a.text("Sync your exam results", 24, Color.WHITE, true));
            a.spacer(hero, 6);
            hero.addView(a.text("Sign in once via Portal ↗ (USN in lowercase + portal password), then tap Sync results anytime. Syncs only when you click.", 13, 0xffdedcf6, false));
        }

        String syncNote = ResultsPortal.lastSyncStatus(a);
        if (ResultSyncService.isSyncing()) {
            a.spacer(hero, 4);
            hero.addView(a.text("Syncing exam results…", 11, 0xffffecb3, false));
        } else if (!syncNote.isEmpty() && !syncNote.startsWith("Synced")) {
            a.spacer(hero, 4);
            hero.addView(a.text("Sync note: " + syncNote, 11, 0xffffdad6, false));
        }

        a.spacer(hero, 14);
        boolean activeSync = ResultSyncService.isSyncing();
        LinearLayout heroActions = new LinearLayout(a);
        Button syncMain = a.button(activeSync ? "Syncing results…" : "↻ Sync results", 0xffbceb78, 0xff111827);
        syncMain.setEnabled(!activeSync);
        heroActions.addView(syncMain, new LinearLayout.LayoutParams(0, a.dp(44), 1));
        syncMain.setOnClickListener(v -> {
            if (ResultSyncService.startNow(a)) {
                Toast.makeText(a, "Syncing results in background…", Toast.LENGTH_SHORT).show();
                a.openWorkspace("Results");
            }
        });
        View gap = new View(a);
        heroActions.addView(gap, new LinearLayout.LayoutParams(a.dp(8), 1));
        Button portalSide = a.button("Portal ↗", 0xff263147, Color.WHITE);
        portalSide.setTextSize(12);
        heroActions.addView(portalSide);
        portalSide.setOnClickListener(v -> ResultsPortal.openPortal(a));
        hero.addView(heroActions);

        // 2. Active Backlogs Card
        JSONArray activeBacklogs = snap.optJSONArray("activeBacklogs");
        if (activeBacklogs != null && activeBacklogs.length() > 0) {
            a.spacer(p, 12);
            LinearLayout blCard = a.card(p);
            LinearLayout blHead = new LinearLayout(a);
            blHead.setGravity(Gravity.CENTER_VERTICAL);
            blHead.addView(a.text("Active backlogs", 18, INK, true), new LinearLayout.LayoutParams(0, -2, 1));
            blHead.addView(a.pill(activeBacklogs.length() + " PENDING", 0xffffe8e3, 0xffa13e2d));
            blCard.addView(blHead);
            for (int i = 0; i < activeBacklogs.length(); i++) {
                JSONObject b = activeBacklogs.optJSONObject(i);
                if (b == null) continue;
                a.spacer(blCard, 8);
                LinearLayout row = new LinearLayout(a);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(a.dp(11), a.dp(9), a.dp(11), a.dp(9));
                row.setBackground(a.rounded(0xfffff5f3, Color.TRANSPARENT, 12));
                LinearLayout left = new LinearLayout(a);
                left.setOrientation(LinearLayout.VERTICAL);
                left.addView(a.text(b.optString("code"), 10, 0xffa13e2d, true));
                left.addView(a.text(b.optString("subject"), 13, INK, true));
                row.addView(left, new LinearLayout.LayoutParams(0, -2, 1));
                row.addView(a.pill(b.optString("meta"), 0xffffe8e3, 0xffa13e2d));
                blCard.addView(row);
            }
        }

        // 3. Semester Results Cards
        JSONArray semesters = snap.optJSONArray("semesters");
        if (semesters != null && semesters.length() > 0) {
            for (int sIdx = 0; sIdx < semesters.length(); sIdx++) {
                JSONObject sem = semesters.optJSONObject(sIdx);
                if (sem == null) continue;
                a.spacer(p, 12);
                LinearLayout semCard = a.card(p);
                LinearLayout semHead = new LinearLayout(a);
                semHead.setGravity(Gravity.CENTER_VERTICAL);
                LinearLayout semTitle = new LinearLayout(a);
                semTitle.setOrientation(LinearLayout.VERTICAL);
                semTitle.addView(a.text("Semester " + sem.optInt("semester", sIdx + 1), 18, INK, true));
                if (!sem.optString("summary").isEmpty()) semTitle.addView(a.text(sem.optString("summary"), 12, MUTED, false));
                semHead.addView(semTitle, new LinearLayout.LayoutParams(0, -2, 1));
                double sgpa = sem.optDouble("sgpa", -1);
                if (sgpa >= 0) semHead.addView(a.pill(String.format(Locale.US, "%.2f SGPA", sgpa), SOFT, ACCENT));
                semCard.addView(semHead);

                JSONArray subs = sem.optJSONArray("subjects");
                if (subs != null) {
                    for (int r = 0; r < subs.length(); r++) {
                        JSONObject rowObj = subs.optJSONObject(r);
                        if (rowObj == null) continue;
                        a.spacer(semCard, 8);
                        LinearLayout row = new LinearLayout(a);
                        row.setOrientation(LinearLayout.VERTICAL);
                        row.setPadding(a.dp(11), a.dp(9), a.dp(11), a.dp(9));
                        row.setBackground(a.rounded(0xfff7f8fc, Color.TRANSPARENT, 12));

                        LinearLayout rTop = new LinearLayout(a);
                        rTop.setGravity(Gravity.CENTER_VERTICAL);
                        LinearLayout titleCol = new LinearLayout(a);
                        titleCol.setOrientation(LinearLayout.VERTICAL);
                        titleCol.addView(a.text(rowObj.optString("code"), 10, ACCENT, true));
                        titleCol.addView(a.text(rowObj.optString("subject"), 13, INK, true));
                        rTop.addView(titleCol, new LinearLayout.LayoutParams(0, -2, 1));

                        String res = rowObj.optString("result", "Pass");
                        boolean passed = "Pass".equalsIgnoreCase(res);
                        String grade = rowObj.optString("grade", "");
                        rTop.addView(a.pill((grade.isEmpty() ? "" : grade + " · ") + res.toUpperCase(Locale.ROOT),
                                passed ? GREEN_BG : 0xffffe8e3,
                                passed ? GREEN_INK : 0xffa13e2d));
                        row.addView(rTop);

                        a.spacer(row, 4);
                        String marks = "Int " + rowObj.optString("internal")
                                + " + Ext " + rowObj.optString("external")
                                + " = " + rowObj.optString("total")
                                + " · GP " + rowObj.optString("gp");
                        String session = rowObj.optString("session");
                        if (!session.isEmpty()) marks += " · " + session;
                        row.addView(a.text(marks, 11, MUTED, false));
                        semCard.addView(row);
                    }
                }
            }
        }

        // 4. Portal Configuration
        a.spacer(p, 12);
        LinearLayout config = a.card(p);
        config.addView(a.text("Results portal settings", 18, INK, true));
        a.spacer(config, 4);
        config.addView(a.text("Manual sync only (never syncs automatically in background).\nPortal URL: " + ResultsPortal.portalUrl(a), 12, MUTED, false));
        softButton(config, "Edit results link", () -> ResultsPortal.editLinkDialog(a, () -> a.openWorkspace("Results")));
    }
}
