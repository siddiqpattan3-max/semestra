package com.scrollguard.focus;

import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.net.Uri;
import android.provider.Settings;
import android.widget.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.*;

/** Small, focused workspace screens separate from the legacy activity. */
final class WorkspaceScreens {
    private final MainActivity a;
    private static final int INK = 0xff0f172a, MUTED = 0xff64748b, ACCENT = 0xff4f46e5, SOFT = 0xffeef2ff;
    WorkspaceScreens(MainActivity activity) { a = activity; }
    private TextView text(String s, int size, boolean bold) { return a.text(s, size, bold ? INK : MUTED, bold); }
    private Button action(LinearLayout p, String title, Runnable run) {
        a.spacer(p, 8); Button b = a.button(title, SOFT, INK); p.addView(b); b.setOnClickListener(v -> run.run()); return b;
    }
    private LinearLayout card(LinearLayout p, String title, String detail) {
        LinearLayout c = a.card(p); c.addView(text(title, 19, true));
        if (!detail.isEmpty()) { a.spacer(c, 6); c.addView(text(detail, 13, false)); }
        a.spacer(p, 12); return c;
    }
    private LinearLayout form() { LinearLayout p = new LinearLayout(a); p.setOrientation(LinearLayout.VERTICAL); p.setPadding(a.dp(18), a.dp(10), a.dp(18), a.dp(10)); return p; }
    private EditText input(LinearLayout p, String hint, String value) { EditText t = a.field(hint); t.setText(value); a.spacer(p, 8); p.addView(t); return t; }
    private void message(String value) { new AlertDialog.Builder(a).setMessage(value).setPositiveButton("OK", null).show(); }
    private void refresh(String screen) { a.openWorkspace(screen); }
    private String time(int value) { return String.format(Locale.getDefault(), "%02d:%02d", value / 60, value % 60); }
    private boolean isTaskOverdue(JSONObject t) {
        if (t == null || t.optBoolean("done", false)) return false;
        String due = t.optString("due", "").trim();
        if (due.isEmpty()) return false;
        try {
            LocalDate d = LocalDate.parse(due);
            LocalDate today = LocalDate.now();
            if (d.isBefore(today)) return true;
            if (d.equals(today)) {
                String dt = t.optString("dueTime", "").trim();
                if (dt.length() >= 5 && dt.charAt(2) == ':') {
                    return !LocalTime.now().isBefore(LocalTime.parse(dt.substring(0, 5)));
                }
            }
        } catch (Exception ignored) { }
        return false;
    }

    private String taskCaption(JSONObject t) {
        String due = t.optString("due", "").trim(), dueTime = t.optString("dueTime", "").trim(), when = "No due date";
        try {
            if (!due.isEmpty()) {
                long days = ChronoUnit.DAYS.between(LocalDate.now(), LocalDate.parse(due));
                if (days < 0) when = "Overdue by " + (-days) + "d (Mark done to clear)";
                else if (days == 0 && isTaskOverdue(t)) when = "Time ended (" + dueTime + ") · Mark done";
                else if (days == 0) when = dueTime.isEmpty() ? "Due today" : "Due today by " + dueTime;
                else if (days == 1) when = "Due tomorrow" + (dueTime.isEmpty() ? "" : " " + dueTime);
                else when = "Due in " + days + "d" + (dueTime.isEmpty() ? "" : " " + dueTime);
            }
        } catch (Exception ignored) { }
        return t.optString("kind", "Task") + " · " + when + " · " + t.optString("priority", "Normal")
                + (t.optString("subjectName").isEmpty() ? "" : "\n" + t.optString("subjectName"));
    }

    void today(LinearLayout p) {
        LocalDate today = LocalDate.now(); LinearLayout c = card(p, today.format(DateTimeFormatter.ofPattern("EEEE, d MMM", Locale.getDefault())), "Your next step, in one place.");
        JSONArray slots = EngineeringPlanner.today(a, today); JSONObject next = null; int minute = LocalTime.now().getHour() * 60 + LocalTime.now().getMinute();
        for (int i = 0; i < slots.length(); i++) { JSONObject s = slots.optJSONObject(i); if (s != null && s.optInt("end") > minute && (next == null || s.optInt("start") < next.optInt("start"))) next = s; }
        c.addView(text(next == null ? WorkspaceData.holiday(a, today) ? "Holiday · " + WorkspaceData.holidayName(a, today) + "\nNo classes today" : "Today's classes are finished or not scheduled" : (next.optInt("start") <= minute ? "Now: " : "Next: ") + next.optString("title") + " · " + time(next.optInt("start")), 14, true));
        List<JSONObject> tasks = WorkspaceData.sortedTasks(a, false);
        if (!tasks.isEmpty()) { JSONObject task = tasks.get(0); action(c, task.optString("title") + "\n" + taskCaption(task), () -> taskDetails(task, () -> a.refreshActiveScreen())); }
        JSONArray tomorrow = EngineeringPlanner.today(a, today.plusDays(1)); List<String> labs = new ArrayList<>();
        for (int i = 0; i < tomorrow.length(); i++) if (tomorrow.optJSONObject(i) != null && tomorrow.optJSONObject(i).optBoolean("lab")) labs.add(tomorrow.optJSONObject(i).optString("title"));
        if (!labs.isEmpty()) { a.spacer(c, 8); c.addView(text("Tomorrow: " + String.join(", ", labs) + ". Prepare records and signatures.", 13, false)); }
        action(c, "Open my planner", () -> refresh("Planner"));
    }

    void render(String screen, LinearLayout p) {
        switch (screen) {
            case "Planner": planner(p, false); break;
            case "Calendar": calendar(p); break;
            case "Schedules": schedules(p); break;
            case "Insights": new WorkspaceToolsScreens(a).insights(p); break;
            case "Habits": new WorkspaceToolsScreens(a).habits(p); break;
            case "GPA & CIE": new WorkspaceToolsScreens(a).gpa(p); break;
            case "Alarms": new WorkspaceToolsScreens(a).alarms(p); break;
            case "Alarm & reliability": new WorkspaceToolsScreens(a).alarmReliability(p); break;
            case "Review cards": cards(p); break;
            case "Protection health": health(p); break;
            case "Backup & restore": backup(p); break;
            case "Attendance": new WorkspaceToolsScreens(a).attendance(p); break;
            case "Results": new WorkspaceToolsScreens(a).results(p); break;
            case "Cloud account": new CloudAccountScreen(a).render(p); break;
            case "Documents": new DocumentsScreen(a).render(p); break;
            case "Community": new CommunityScreen(a).render(p); break;
            case "Auto Wallpaper": ScheduleWallpaper.renderScreen(a, p); break;
            case "Setup & help": help(p); break;
            default: planner(p, false);
        }
    }

    private void refreshCurrentView() {
        if ("Insights".equals(a.workspaceScreen()) || "Planner".equals(a.workspaceScreen())
                || "Calendar".equals(a.workspaceScreen())) {
            refresh(a.workspaceScreen());
        } else {
            a.refreshActiveScreen();
        }
    }

    void planner(LinearLayout p, boolean completed) {
        AcademicExams.ensureImported(a);
        List<JSONObject> pendingAll = WorkspaceData.sortedTasks(a, false);
        List<JSONObject> doneAll = WorkspaceData.sortedTasks(a, true);
        LocalDate todayDate = LocalDate.now();
        int overdueCount = 0, dueTodayCount = 0;
        for (JSONObject t : pendingAll) {
            try {
                LocalDate d = LocalDate.parse(t.optString("due"));
                if (d.isBefore(todayDate)) overdueCount++;
                else if (d.equals(todayDate)) dueTodayCount++;
            } catch (Exception ignored) { }
        }
        String plannerSummary = pendingAll.size() + " open"
                + (overdueCount > 0 ? " (" + overdueCount + " overdue)" : "")
                + (dueTodayCount > 0 ? " · " + dueTodayCount + " due today" : "")
                + " · " + doneAll.size() + " done";
        LinearLayout tools = card(p, "Tasks, labs and exams", plannerSummary);
        action(tools, "+ Add task or exam", () -> editTask(null, null, () -> a.refreshActiveScreen()));
        action(tools, a.plannerSearchQuery.isEmpty()
                ? "Search tasks, subjects or notes…"
                : "Search: \"" + a.plannerSearchQuery + "\" · tap to edit/clear", () -> {
            LinearLayout f = form();
            EditText q = input(f, "Keyword (title, subject, or note)", a.plannerSearchQuery);
            new AlertDialog.Builder(a)
                    .setTitle("Search planner")
                    .setView(f)
                    .setNeutralButton("Clear", (d, w) -> { a.plannerSearchQuery = ""; a.refreshActiveScreen(); })
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Search", (d, w) -> { a.plannerSearchQuery = q.getText().toString().trim(); a.refreshActiveScreen(); })
                    .show();
        });
        action(tools, "Calendar & holidays", () -> refresh("Calendar"));
        action(tools, "Daily study routine", () -> refresh("Habits"));
        action(tools, "Auto schedule wallpaper", () -> refresh("Auto Wallpaper"));
        action(tools, "Completed tasks (" + doneAll.size() + ")", () -> {
            LinearLayout list = form();
            if (doneAll.isEmpty()) list.addView(text("No completed tasks yet.", 14, false));
            for (JSONObject task : doneAll) action(list, task.optString("title"), () -> taskDetails(task, () -> a.refreshActiveScreen()));
            ScrollView scroll = new ScrollView(a); scroll.addView(list);
            new AlertDialog.Builder(a).setTitle("Completed").setView(scroll).setPositiveButton("Close", null).show();
        });

        a.spacer(tools, 10);
        HorizontalScrollView filterScroll = new HorizontalScrollView(a);
        filterScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout filterRow = new LinearLayout(a);
        filterScroll.addView(filterRow);
        tools.addView(filterScroll);
        String[] filters = {"All", "Personal", "Overdue", "Today", "Exams", "Labs", "Revisions"};
        for (String f : filters) {
            boolean selected = f.equals(a.plannerFilter);
            Button chip = a.button(f, selected ? ACCENT : SOFT, selected ? Color.WHITE : INK);
            chip.setTextSize(12);
            chip.setPadding(a.dp(12), a.dp(6), a.dp(12), a.dp(6));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, a.dp(38));
            lp.setMargins(0, 0, a.dp(6), 0);
            filterRow.addView(chip, lp);
            chip.setOnClickListener(v -> { a.plannerFilter = f; a.refreshActiveScreen(); });
        }

        String qLower = a.plannerSearchQuery.toLowerCase(Locale.ROOT);
        List<JSONObject> visible = new ArrayList<>();
        for (JSONObject task : pendingAll) {
            LocalDate dueDate = null;
            try { dueDate = LocalDate.parse(task.optString("due")); } catch (Exception ignored) { }
            String kind = task.optString("kind", "Task");
            boolean match = "All".equals(a.plannerFilter)
                    || ("Personal".equals(a.plannerFilter) && "Personal".equalsIgnoreCase(kind))
                    || ("Overdue".equals(a.plannerFilter) && dueDate != null && dueDate.isBefore(todayDate))
                    || ("Today".equals(a.plannerFilter) && dueDate != null && !dueDate.isAfter(todayDate))
                    || ("Exams".equals(a.plannerFilter) && "Exam".equals(kind))
                    || ("Labs".equals(a.plannerFilter) && "Lab record".equals(kind))
                    || ("Revisions".equals(a.plannerFilter) && "Revision".equals(kind));
            if (match && !qLower.isEmpty()) {
                String hay = (task.optString("title") + " " + task.optString("subjectName")
                        + " " + task.optString("notes")).toLowerCase(Locale.ROOT);
                match = hay.contains(qLower);
            }
            if (match) visible.add(task);
        }

        if (visible.isEmpty()) {
            card(p, pendingAll.isEmpty() ? "A clear list" : "No matching tasks",
                    pendingAll.isEmpty()
                            ? "Add an assignment, record submission or exam to plan what comes next."
                            : "Nothing matches the '" + a.plannerFilter + "' filter.");
            return;
        }
        visible.sort((x, y) -> Boolean.compare(isTaskOverdue(y), isTaskOverdue(x)));
        for (JSONObject task : visible) {
            boolean late = isTaskOverdue(task);
            String caption = taskCaption(task);
            String stepProgress = checklistSummary(task);
            if (!stepProgress.isEmpty()) caption += "  ·  " + stepProgress;
            LinearLayout c = card(p, task.optString("title"), caption);
            if (late) {
                android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable();
                bg.setColor(0xfffee2e2);
                bg.setCornerRadius(a.dp(18));
                bg.setStroke(a.dp(2), 0xffef4444);
                c.setBackground(bg);
                if (c.getChildCount() > 0 && c.getChildAt(0) instanceof TextView) {
                    ((TextView) c.getChildAt(0)).setTextColor(0xffdc2626);
                }
                if (c.getChildCount() > 2 && c.getChildAt(2) instanceof TextView) {
                    ((TextView) c.getChildAt(2)).setTextColor(0xffb91c1c);
                }
            }
            a.spacer(c, 10);
            LinearLayout row = new LinearLayout(a);
            Button doneBtn = a.button("✓ Done", 0xffe9f5dc, 0xff3f6d2b);
            doneBtn.setTextSize(12);
            row.addView(doneBtn, new LinearLayout.LayoutParams(0, a.dp(40), 1));
            doneBtn.setOnClickListener(v -> {
                WorkspaceData.complete(a, task);
                Toast.makeText(a, "Completed: " + task.optString("title"), Toast.LENGTH_SHORT).show();
                a.refreshActiveScreen();
            });
            a.spacer(row, 1);
            android.view.View gap1 = new android.view.View(a);
            row.addView(gap1, new LinearLayout.LayoutParams(a.dp(6), 1));
            Button focusBtn = a.button("Focus", SOFT, ACCENT);
            focusBtn.setTextSize(12);
            row.addView(focusBtn, new LinearLayout.LayoutParams(0, a.dp(40), 1));
            focusBtn.setOnClickListener(v -> a.selectFocusTask(task));
            android.view.View gap2 = new android.view.View(a);
            row.addView(gap2, new LinearLayout.LayoutParams(a.dp(6), 1));
            Button openBtn = a.button("Open", 0xfff5f7fb, INK);
            openBtn.setTextSize(12);
            row.addView(openBtn, new LinearLayout.LayoutParams(0, a.dp(40), 1));
            openBtn.setOnClickListener(v -> taskDetails(task, () -> a.refreshActiveScreen()));
            android.view.View gap3 = new android.view.View(a);
            row.addView(gap3, new LinearLayout.LayoutParams(a.dp(6), 1));
            Button plusDayBtn = a.button("+1d", 0xfffff4e5, 0xff8a4b08);
            plusDayBtn.setTextSize(12);
            row.addView(plusDayBtn, new LinearLayout.LayoutParams(0, a.dp(40), 0.7f));
            plusDayBtn.setOnClickListener(v -> {
                try {
                    LocalDate base = LocalDate.now();
                    try {
                        LocalDate parsed = LocalDate.parse(task.optString("due"));
                        if (parsed.isAfter(base)) base = parsed;
                    } catch (Exception ignored) { }
                    LocalDate nextDue = base.plusDays(1);
                    JSONObject updated = new JSONObject(task.toString()).put("due", nextDue.toString());
                    WorkspaceData.putTask(a, updated);
                    Toast.makeText(a, "Moved to " + nextDue, Toast.LENGTH_SHORT).show();
                    a.refreshActiveScreen();
                } catch (Exception ignored) { }
            });
            c.addView(row);
        }
    }

    private String checklistSummary(JSONObject task) {
        String raw = task.optString("steps").trim();
        if (raw.isEmpty()) return "";
        String[] lines = raw.split("\n");
        Set<String> checked = new HashSet<>(Arrays.asList(task.optString("stepsDone").split(",")));
        int total = 0, done = 0;
        for (int i = 0; i < lines.length; i++) {
            if (lines[i].trim().isEmpty()) continue;
            total++;
            if (checked.contains(String.valueOf(i))) done++;
        }
        return total > 0 ? "Checklist " + done + "/" + total : "";
    }

    void editTask(JSONObject existing, JSONObject subject) {
        editTask(existing, subject, () -> refresh("Planner"));
    }

    void editTask(JSONObject existing, JSONObject subject, Runnable onSaved) {
        LinearLayout f = form(); EditText title = input(f, "What needs to be done?", existing == null ? "" : existing.optString("title"));
        String[] kinds = {"Task", "Personal", "Assignment", "Lab record", "Exam", "Revision"};
        String[] kind = {existing == null ? "Task" : existing.optString("kind", "Task")};
        Button kindButton = action(f, "Type: " + kind[0], () -> {});
        kindButton.setOnClickListener(v -> new AlertDialog.Builder(a).setTitle("Type").setItems(kinds, (d, n) -> { kind[0] = kinds[n]; kindButton.setText("Type: " + kind[0]); }).show());
        List<JSONObject> subjects = EngineeringPlanner.subjects(a); String[] code = {subject == null ? existing == null ? "" : existing.optString("subjectCode") : subject.optString("code")};
        String[] name = {subject == null ? existing == null ? "" : existing.optString("subjectName") : subject.optString("name")};
        Button subjectButton = action(f, name[0].isEmpty() ? "Choose subject (optional)" : name[0], () -> {});
        subjectButton.setOnClickListener(v -> {
            String[] names = new String[subjects.size() + 1]; names[0] = "General study";
            for (int i = 0; i < subjects.size(); i++) names[i + 1] = subjects.get(i).optString("name");
            new AlertDialog.Builder(a).setTitle("Subject").setItems(names, (d, n) -> { code[0] = n == 0 ? "" : subjects.get(n - 1).optString("code"); name[0] = n == 0 ? "" : subjects.get(n - 1).optString("name"); subjectButton.setText(names[n]); }).show();
        });
        LocalDate[] due = {LocalDate.now().plusDays(1)};
        if (existing != null) {
            String rawDue = existing.optString("due", "").trim();
            if (rawDue.isEmpty()) due[0] = null;
            else try { due[0] = LocalDate.parse(rawDue); } catch (Exception ignored) { }
        }
        Button date = action(f, due[0] == null ? "Due: No Time Limit" : "Due " + due[0], () -> {});
        date.setOnClickListener(v -> {
            LocalDate base = due[0] != null ? due[0] : LocalDate.now();
            DatePickerDialog dp = new DatePickerDialog(a, (view, y, m, d) -> {
                due[0] = LocalDate.of(y, m + 1, d);
                date.setText("Due " + due[0]);
            }, base.getYear(), base.getMonthValue() - 1, base.getDayOfMonth());
            if (existing == null) dp.getDatePicker().setMinDate(System.currentTimeMillis() - 1000L);
            dp.show();
        });
        action(f, "No Date / No Time Limit", () -> { due[0] = null; date.setText("Due: No Time Limit"); });
        String[] dueTime = {existing == null ? "" : existing.optString("dueTime", "").trim()};
        Button timeBtn = action(f, dueTime[0].isEmpty() ? "End Time (optional)" : "End Time: " + dueTime[0], () -> {});
        timeBtn.setOnClickListener(v -> {
            LocalTime base = LocalTime.now();
            if (dueTime[0].length() >= 5 && dueTime[0].charAt(2) == ':') {
                try { base = LocalTime.parse(dueTime[0].substring(0, 5)); } catch (Exception ignored) { }
            }
            new android.app.TimePickerDialog(a, (view, hh, mm) -> {
                dueTime[0] = String.format(Locale.getDefault(), "%02d:%02d", hh, mm);
                timeBtn.setText("End Time: " + dueTime[0]);
            }, base.getHour(), base.getMinute(), true).show();
        });
        action(f, "Clear End Time", () -> { dueTime[0] = ""; timeBtn.setText("End Time (optional)"); });
        String[] priority = {existing == null ? "Normal" : existing.optString("priority", "Normal")};
        Button importance = action(f, "Priority: " + priority[0], () -> {});
        importance.setOnClickListener(v -> new AlertDialog.Builder(a).setTitle("Priority").setItems(new String[]{"Normal", "High"}, (d, n) -> { priority[0] = n == 0 ? "Normal" : "High"; importance.setText("Priority: " + priority[0]); }).show());
        int[] repeat = {existing == null ? 0 : existing.optInt("repeatDays")};
        Button repeating = action(f, "Repeat: " + (repeat[0] == 0 ? "Never" : "every " + repeat[0] + " days"), () -> {});
        repeating.setOnClickListener(v -> new AlertDialog.Builder(a).setTitle("Repeat after completing").setItems(new String[]{"Never", "Daily", "Weekly"}, (d, n) -> { repeat[0] = n == 0 ? 0 : n == 1 ? 1 : 7; repeating.setText("Repeat: " + (repeat[0] == 0 ? "Never" : "every " + repeat[0] + " days")); }).show());
        EditText steps = input(f, "Checklist — one step per line", existing == null ? "" : existing.optString("steps")); steps.setMinLines(3);
        EditText notes = input(f, "Notes / chapters to revise", existing == null ? "" : existing.optString("notes")); notes.setMinLines(2);
        ScrollView scroll = new ScrollView(a); scroll.addView(f);
        AlertDialog dialog = new AlertDialog.Builder(a).setTitle(existing == null ? "New study task" : "Edit task").setView(scroll).setNegativeButton("Cancel", null).setPositiveButton("Save", null).create();
        dialog.setOnShowListener(d -> dialog.getButton(-1).setOnClickListener(v -> {
            if (title.getText().toString().trim().isEmpty() || title.length() > 160 || notes.length() > 5000 || steps.length() > 3000) { title.setError("Add a title up to 160 characters; keep notes and steps short"); return; }
            try {
                JSONObject task = existing == null ? new JSONObject().put("id", UUID.randomUUID().toString()) : new JSONObject(existing.toString());
                if (existing != null && !existing.optString("steps").equals(steps.getText().toString())) task.remove("stepsDone");
                task.put("title", title.getText().toString().trim()).put("subjectCode", code[0]).put("subjectName", name[0])
                        .put("kind", kind[0]).put("priority", priority[0]).put("due", due[0] == null ? "" : due[0].toString())
                        .put("dueTime", due[0] == null ? "" : dueTime[0])
                        .put("repeatDays", repeat[0]).put("steps", steps.getText().toString()).put("notes", notes.getText().toString());
                WorkspaceData.putTask(a, task); dialog.dismiss();
                if (onSaved != null) onSaved.run();
            } catch (Exception e) { message("Could not save this task."); }
        })); dialog.show();
    }

    private void pickDate(LocalDate[] selected, Button label, String prefix) {
        new DatePickerDialog(a, (v, y, m, d) -> { selected[0] = LocalDate.of(y, m + 1, d); label.setText(prefix + selected[0]); }, selected[0].getYear(), selected[0].getMonthValue() - 1, selected[0].getDayOfMonth()).show();
    }
    void taskDetails(JSONObject task) {
        taskDetails(task, () -> refresh("Planner"));
    }
    void taskDetails(JSONObject task, Runnable onChanged) {
        LinearLayout f = form(); f.addView(text(taskCaption(task), 14, false));
        if (!task.optString("notes").isEmpty()) { a.spacer(f, 10); f.addView(text(task.optString("notes"), 15, false)); }
        Set<String> checked = new HashSet<>(Arrays.asList(task.optString("stepsDone").split(",")));
        String[] steps = task.optString("steps").split("\n");
        for (int i = 0; i < steps.length; i++) {
            if (steps[i].trim().isEmpty()) continue; String id = String.valueOf(i);
            CheckBox box = new CheckBox(a); box.setText(steps[i]); box.setTextColor(INK); box.setChecked(checked.contains(id)); f.addView(box);
            box.setOnCheckedChangeListener((v, on) -> { if (on) checked.add(id); else checked.remove(id); try { task.put("stepsDone", String.join(",", checked)); WorkspaceData.putTask(a, task); } catch (Exception ignored) { } });
        }
        ScrollView scroll = new ScrollView(a); scroll.addView(f);
        AlertDialog dialog = new AlertDialog.Builder(a).setTitle(task.optString("title")).setView(scroll).setNegativeButton("Close", null)
                .setNeutralButton("Edit", (d, w) -> editTask(task, null, onChanged)).setPositiveButton(task.optBoolean("done") ? "Reopen" : "Complete", (d, w) -> {
                    WorkspaceData.complete(a, task);
                    if (onChanged != null) onChanged.run();
                }).create();
        action(f, "Focus on this task", () -> { dialog.dismiss(); a.selectFocusTask(task); });
        if ("Exam".equals(task.optString("kind"))) action(f, "Plan chapters before this exam", () -> planExam(task, onChanged));
        action(f, "Delete task", () -> new AlertDialog.Builder(a).setTitle("Delete this task?").setNegativeButton("Cancel", null).setPositiveButton("Delete", (d, w) -> {
            String delId = task.optString("id");
            JSONArray all = WorkspaceData.tasks(a); for (int i = all.length() - 1; i >= 0; i--) if (all.optJSONObject(i) != null && all.optJSONObject(i).optString("id").equals(delId)) all.remove(i);
            SupabaseClient.recordDeletedId(a, delId);
            EngineeringPlanner.saveReminders(a, all); dialog.dismiss();
            if (onChanged != null) onChanged.run();
        }).show());
        dialog.show();
    }
    private void planExam(JSONObject exam, Runnable onChanged) {
        LinearLayout f = form(); EditText chapters = input(f, "One chapter or topic per line", ""); chapters.setMinLines(5);
        AlertDialog dialog = new AlertDialog.Builder(a).setTitle("Spread revision before the exam").setView(f).setNegativeButton("Cancel", null).setPositiveButton("Create plan", null).create();
        dialog.setOnShowListener(d -> dialog.getButton(-1).setOnClickListener(v -> {
            try {
                LocalDate end = LocalDate.parse(exam.optString("due")); long days = ChronoUnit.DAYS.between(LocalDate.now(), end);
                List<String> topics = new ArrayList<>(); for (String s : chapters.getText().toString().split("\n")) if (!s.trim().isEmpty()) topics.add(s.trim());
                if (days < 1 || topics.isEmpty() || topics.size() > 50) { chapters.setError("Add 1–50 topics and an exam date after today"); return; }
                for (int i = 0; i < topics.size(); i++) {
                    JSONObject task = new JSONObject().put("id", UUID.randomUUID().toString()).put("title", "Revise " + topics.get(i).substring(0, Math.min(150, topics.get(i).length())))
                            .put("kind", "Revision").put("priority", "Normal").put("subjectCode", exam.optString("subjectCode")).put("subjectName", exam.optString("subjectName"))
                            .put("due", LocalDate.now().plusDays(i * days / topics.size()).toString()); WorkspaceData.putTask(a, task);
                }
                dialog.dismiss(); if (onChanged != null) onChanged.run();
            } catch (Exception e) { chapters.setError("Set a valid future exam date first"); }
        })); dialog.show();
    }

    void schedules(LinearLayout p) {
        String activeWin = StudySchedules.activeNames(a);
        LinearLayout intro = card(p, "Study windows",
                (activeWin != null && !activeWin.isEmpty()
                        ? "ACTIVE NOW: " + activeWin + "\n"
                        : "No window active right now.\n")
                        + "Each window protects short videos and your selected scheduled apps on any network or chosen Wi-Fi.");
        action(intro, "+ New schedule", () -> editSchedule(null));
        action(intro, "Use a template", () -> new AlertDialog.Builder(a).setTitle("Choose a starting point").setItems(new String[]{"College · weekdays 09:00–16:00", "Evening study · daily 18:00–20:00", "Exam crunch · daily 21:00–23:30", "Weekend revision · 10:00–12:00"}, (d, n) -> {
            String tName = n == 0 ? "College" : n == 1 ? "Evening study" : n == 2 ? "Exam crunch" : "Weekend revision";
            int tStart = n == 0 ? 540 : n == 1 ? 1080 : n == 2 ? 1260 : 600;
            int tEnd = n == 0 ? 960 : n == 1 ? 1200 : n == 2 ? 1410 : 720;
            int tDays = n == 0 ? 31 : (n == 1 || n == 2) ? 127 : 96;
            JSONObject item = StudySchedules.make(tName, tStart, tEnd, tDays); editSchedule(item);
        }).show());
        JSONArray all = StudySchedules.all(a);
        for (int i = 0; i < all.length(); i++) {
            JSONObject item = all.optJSONObject(i); if (item == null) continue;
            String wifi = item.optString("wifi"); String networkLabel = wifi.isEmpty() ? "Any network" : "*".equals(wifi) ? "Any Wi-Fi" : "Wi-Fi: " + wifi;
            LinearLayout c = card(p, item.optString("name"), time(item.optInt("start")) + "–" + time(item.optInt("end")) + (item.optInt("end") < item.optInt("start") ? " next day" : "") + "\n" + daysLabel(item.optInt("days")) + " · " + networkLabel);
            Switch on = new Switch(a); on.setText("Enabled"); on.setTextColor(INK); on.setChecked(item.optBoolean("enabled")); c.addView(on);
            on.setOnCheckedChangeListener((v, enabled) -> { try { item.put("enabled", enabled); StudySchedules.save(a, all); } catch (Exception ignored) { } });
            action(c, "Edit schedule", () -> editSchedule(item));
        }
    }
    private String daysLabel(int bits) { String[] names = {"Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"}; List<String> selected = new ArrayList<>(); for (int i = 0; i < 7; i++) if ((bits & (1 << i)) != 0) selected.add(names[i]); return String.join(" · ", selected); }
    private void editSchedule(JSONObject existing) {
        LinearLayout f = form(); EditText name = input(f, "Schedule name", existing == null ? "" : existing.optString("name"));
        int[] start = {existing == null ? 1080 : existing.optInt("start")}, end = {existing == null ? 1200 : existing.optInt("end")}, days = {existing == null ? 31 : existing.optInt("days")};
        String[] wifi = {existing == null ? "" : existing.optString("wifi")};
        Button from = action(f, "From " + time(start[0]), () -> {}), until = action(f, "Until " + time(end[0]), () -> {});
        from.setOnClickListener(v -> new TimePickerDialog(a, (p, h, m) -> { start[0] = h * 60 + m; from.setText("From " + time(start[0])); }, start[0] / 60, start[0] % 60, false).show());
        until.setOnClickListener(v -> new TimePickerDialog(a, (p, h, m) -> { end[0] = h * 60 + m; until.setText("Until " + time(end[0])); }, end[0] / 60, end[0] % 60, false).show());
        Button repeat = action(f, daysLabel(days[0]), () -> {});
        repeat.setOnClickListener(v -> { boolean[] values = new boolean[7]; for (int i = 0; i < 7; i++) values[i] = (days[0] & (1 << i)) != 0;
            new AlertDialog.Builder(a).setTitle("Starting days").setMultiChoiceItems(new String[]{"Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"}, values, (d, n, on) -> values[n] = on)
                    .setPositiveButton("Done", (d, w) -> { days[0] = 0; for (int i = 0; i < 7; i++) if (values[i]) days[0] |= 1 << i; repeat.setText(daysLabel(days[0])); }).show(); });
        Button network = action(f, wifi[0].isEmpty() ? "Network: any" : "*".equals(wifi[0]) ? "Network: any Wi-Fi" : "Network: " + wifi[0], () -> {});
        network.setOnClickListener(v -> new AlertDialog.Builder(a).setTitle("Activate this schedule on")
                .setItems(new String[]{"Any network", "Any Wi-Fi", "Current Wi-Fi only"}, (d, n) -> {
                    if (n == 0) wifi[0] = "";
                    else if (n == 1) wifi[0] = "*";
                    else {
                        String current = NetworkConditions.wifiName(a);
                        if (current.isEmpty()) { a.requestWifiPermission(); message("Connect to the college Wi-Fi and allow location access, then choose Current Wi-Fi again. Semestra does not request GPS updates."); return; }
                        wifi[0] = current;
                    }
                    network.setText(wifi[0].isEmpty() ? "Network: any" : "*".equals(wifi[0]) ? "Network: any Wi-Fi" : "Network: " + wifi[0]);
                }).show());
        AlertDialog.Builder builder = new AlertDialog.Builder(a).setTitle("Study schedule").setView(f).setNegativeButton("Cancel", null).setPositiveButton("Save", null);
        if (existing != null) builder.setNeutralButton("Delete", (d, w) -> { JSONArray all = StudySchedules.all(a); for (int i = all.length() - 1; i >= 0; i--) if (all.optJSONObject(i) != null && all.optJSONObject(i).optString("id").equals(existing.optString("id"))) all.remove(i); StudySchedules.save(a, all); refresh("Schedules"); });
        AlertDialog dialog = builder.create(); dialog.setOnShowListener(d -> dialog.getButton(-1).setOnClickListener(v -> {
            if (name.getText().toString().trim().isEmpty() || name.length() > 60 || start[0] == end[0] || days[0] == 0) { name.setError("Name, at least one day and different start/end times are required"); return; }
            JSONObject item = StudySchedules.make(name.getText().toString().trim(), start[0], end[0], days[0]);
            JSONArray all = StudySchedules.all(a); boolean replaced = false;
            try {
                if (existing != null) { item.put("id", existing.optString("id")); item.put("enabled", existing.optBoolean("enabled", true));
                    for (int i = 0; i < all.length(); i++) if (all.optJSONObject(i) != null && all.optJSONObject(i).optString("id").equals(item.optString("id"))) { all.put(i, item); replaced = true; break; } }
                item.put("wifi", wifi[0]);
                if (!replaced) { if (all.length() >= 20) { name.setError("Up to 20 schedules"); return; } all.put(item); }
                StudySchedules.save(a, all); dialog.dismiss(); refresh("Schedules");
            } catch (Exception e) { message("Could not save schedule"); }
        })); dialog.show();
    }

    private void calendar(LinearLayout p) {
        LocalDate today = LocalDate.now();
        List<JSONObject> exams = new ArrayList<>();
        for (JSONObject t : WorkspaceData.sortedTasks(a, false)) {
            if ("Exam".equals(t.optString("kind"))) {
                try {
                    if (!LocalDate.parse(t.optString("due")).isBefore(today)) exams.add(t);
                } catch (Exception ignored) { }
            }
        }
        if (!exams.isEmpty()) {
            LinearLayout countdown = card(p, "Exam countdown", "Upcoming exams for your semester:");
            for (int i = 0; i < Math.min(4, exams.size()); i++) {
                JSONObject exam = exams.get(i);
                long days = ChronoUnit.DAYS.between(today, LocalDate.parse(exam.optString("due")));
                String label = days == 0 ? "TODAY" : days == 1 ? "TOMORROW" : "IN " + days + " DAYS";
                action(countdown, label + " · " + exam.optString("title")
                        + (exam.optString("subjectName").isEmpty() ? "" : "\n" + exam.optString("subjectName")),
                        () -> taskDetails(exam, () -> refresh("Calendar")));
            }
        }
        LinearLayout tools = card(p, "Your next " + a.calendarDays + " days", "Classes, deadlines and exams for this semester.");
        action(tools, a.calendarDays == 7 ? "View: 7 days · tap for 14 days" : a.calendarDays == 14 ? "View: 14 days · tap for 30 days" : "View: 30 days · tap for 7 days", () -> {
            a.calendarDays = a.calendarDays == 7 ? 14 : a.calendarDays == 14 ? 30 : 7;
            refresh("Calendar");
        });
        action(tools, "+ Add exam or deadline", () -> editTask(null, null, () -> refresh("Calendar")));
        action(tools, "+ Add holiday or term break", this::addHoliday);
        action(tools, "Manage saved holidays", this::manageHolidays);
        boolean sundayHoliday = AcademicHolidays.isWeeklyHolidaySwapActive(a);
        action(tools, sundayHoliday
                ? "Weekly holiday: Sunday (Friday working · tap to switch)"
                : "Weekly holiday: Friday (Normal · tap to switch to Sunday)", () -> {
            AcademicHolidays.setWeeklyHolidaySwapActive(a, !sundayHoliday);
            TodayClassesWidget.updateAll(a);
            EngineeringReminderAlarm.schedule(a);
            refresh("Calendar");
        });
        if (EngineeringPlanner.suppliedProfile(a)) tools.addView(text("Your Sep–Dec 2026 college calendar is included. Red Fridays, marked Saturdays and named holidays hide classes; exam and event days are not treated as holidays. You can remove any date if college announces a working day.", 13, false));
        for (int d = 0; d < a.calendarDays; d++) {
            LocalDate date = today.plusDays(d); LinearLayout c = card(p, date.format(DateTimeFormatter.ofPattern("EEE, d MMM")), WorkspaceData.holidayName(a, date));
            JSONArray slots = EngineeringPlanner.today(a, date); List<JSONObject> sorted = new ArrayList<>(); for (int i = 0; i < slots.length(); i++) if (slots.optJSONObject(i) != null) sorted.add(slots.optJSONObject(i)); sorted.sort(Comparator.comparingInt(o -> o.optInt("start")));
            for (JSONObject s : sorted) { a.spacer(c, 6); c.addView(text(time(s.optInt("start")) + "  " + s.optString("title"), 14, false)); }
            for (JSONObject t : WorkspaceData.sortedTasks(a, false)) if (date.toString().equals(t.optString("due"))) action(c, t.optString("kind", "Task") + ": " + t.optString("title"), () -> taskDetails(t, () -> refresh("Calendar")));
            if (sorted.isEmpty()) c.addView(text("No classes", 13, false));
        }
    }
    private void manageHolidays() {
        JSONArray all = WorkspaceData.read(a, "holidays"); List<JSONObject> holidays = new ArrayList<>();
        for (int i = 0; i < all.length(); i++) if (all.optJSONObject(i) != null) holidays.add(all.optJSONObject(i));
        holidays.sort(Comparator.comparing(h -> h.optString("start")));
        if (holidays.isEmpty()) { message("No holidays saved. Add a holiday or term break from Calendar."); return; }
        String[] labels = new String[holidays.size()];
        for (int i = 0; i < holidays.size(); i++) {
            JSONObject h = holidays.get(i);
            labels[i] = h.optString("start") + (h.optString("start").equals(h.optString("end")) ? "" : " to " + h.optString("end")) + " · " + h.optString("name", "Holiday");
        }
        new AlertDialog.Builder(a).setTitle("Saved holidays · tap to remove").setItems(labels, (dialog, which) -> {
            JSONObject chosen = holidays.get(which);
            new AlertDialog.Builder(a).setTitle("Remove holiday?").setMessage(labels[which] + "\nRegular classes will appear again unless another holiday covers this date.")
                    .setNegativeButton("Keep", null).setPositiveButton("Remove", (d, w) -> {
                        JSONArray current = WorkspaceData.read(a, "holidays");
                        for (int i = 0; i < current.length(); i++) {
                            JSONObject item = current.optJSONObject(i);
                            if (item != null && item.toString().equals(chosen.toString())) { current.remove(i); break; }
                        }
                        WorkspaceData.save(a, "holidays", current); TodayClassesWidget.updateAll(a); EngineeringReminderAlarm.schedule(a); refresh("Calendar");
                    }).show();
        }).setNegativeButton("Close", null).show();
    }
    private void addHoliday() {
        LinearLayout f = form(); EditText name = input(f, "Holiday or term break", ""); LocalDate[] start = {LocalDate.now()}, end = {LocalDate.now()};
        Button first = action(f, "From " + start[0], () -> {}), last = action(f, "Through " + end[0], () -> {});
        first.setOnClickListener(v -> pickDate(start, first, "From ")); last.setOnClickListener(v -> pickDate(end, last, "Through "));
        AlertDialog dialog = new AlertDialog.Builder(a).setTitle("Holiday").setView(f).setNegativeButton("Cancel", null).setPositiveButton("Save", null).create();
        dialog.setOnShowListener(d -> dialog.getButton(-1).setOnClickListener(v -> { if (name.length() == 0 || name.length() > 100 || end[0].isBefore(start[0])) { name.setError("Add a name and valid date range"); return; }
            try { JSONArray all = WorkspaceData.read(a, "holidays"); all.put(new JSONObject().put("name", name.getText().toString()).put("start", start[0]).put("end", end[0])); WorkspaceData.save(a, "holidays", all); TodayClassesWidget.updateAll(a); EngineeringReminderAlarm.schedule(a); dialog.dismiss(); refresh("Calendar"); } catch (Exception ignored) { }
        })); dialog.show();
    }

    private void cards(LinearLayout p) {
        JSONArray all = WorkspaceData.read(a, "cards");
        List<JSONObject> dueCards = new ArrayList<>();
        List<JSONObject> allCards = new ArrayList<>();
        List<String> subjects = new ArrayList<>();
        subjects.add("All");
        int mastered = 0;
        for (int i = 0; i < all.length(); i++) {
            JSONObject item = all.optJSONObject(i);
            if (item == null) continue;
            allCards.add(item);
            if (item.optInt("interval", 0) >= 7) mastered++;
            String sub = item.optString("subject", "").trim();
            if (!sub.isEmpty() && !subjects.contains(sub)) subjects.add(sub);
            boolean ready;
            try { ready = !LocalDate.parse(item.optString("due")).isAfter(LocalDate.now()); } catch (Exception e) { ready = true; }
            if (ready) dueCards.add(item);
        }
        if (!subjects.contains(a.cardsSubjectFilter)) a.cardsSubjectFilter = "All";

        List<JSONObject> filteredDue = new ArrayList<>();
        List<JSONObject> filteredAll = new ArrayList<>();
        for (JSONObject item : allCards) {
            String sub = item.optString("subject", "").trim();
            if (!"All".equals(a.cardsSubjectFilter) && !a.cardsSubjectFilter.equals(sub)) continue;
            filteredAll.add(item);
            boolean ready;
            try { ready = !LocalDate.parse(item.optString("due")).isAfter(LocalDate.now()); } catch (Exception e) { ready = true; }
            if (ready) filteredDue.add(item);
        }

        LinearLayout c = card(p, "Review what you learn",
                dueCards.size() + " due today · " + mastered + " mastered (7d+) · " + allCards.size() + " total. Good = 2× interval, Easy = 3× interval.");
        if (!filteredDue.isEmpty() || !filteredAll.isEmpty()) {
            a.spacer(c, 10);
            LinearLayout studyRow = new LinearLayout(a);
            if (!filteredDue.isEmpty()) {
                Button startDeck = a.button("Study due (" + filteredDue.size() + ")", ACCENT, Color.WHITE);
                startDeck.setTextSize(13);
                LinearLayout.LayoutParams lp1 = new LinearLayout.LayoutParams(0, -2, 1);
                lp1.setMargins(0, 0, a.dp(6), 0);
                startDeck.setOnClickListener(v -> startReviewSession(filteredDue, 0, 0));
                studyRow.addView(startDeck, lp1);
            }
            List<JSONObject> shuffleSource = !filteredDue.isEmpty() ? filteredDue : filteredAll;
            Button shuffleBtn = a.button("Shuffle & study", SOFT, INK);
            shuffleBtn.setTextSize(13);
            shuffleBtn.setOnClickListener(v -> {
                List<JSONObject> shuffled = new ArrayList<>(shuffleSource);
                Collections.shuffle(shuffled);
                startReviewSession(shuffled, 0, 0);
            });
            studyRow.addView(shuffleBtn, new LinearLayout.LayoutParams(0, -2, 1));
            c.addView(studyRow);
        }

        if (subjects.size() > 2) {
            a.spacer(c, 10);
            HorizontalScrollView subScroll = new HorizontalScrollView(a);
            subScroll.setHorizontalScrollBarEnabled(false);
            LinearLayout subRow = new LinearLayout(a);
            for (String sub : subjects) {
                boolean active = sub.equals(a.cardsSubjectFilter);
                Button chip = a.button(sub, active ? ACCENT : SOFT, active ? Color.WHITE : INK);
                chip.setTextSize(11);
                chip.setPadding(a.dp(10), a.dp(4), a.dp(10), a.dp(4));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, a.dp(34));
                lp.setMargins(0, 0, a.dp(6), 0);
                chip.setOnClickListener(v -> { a.cardsSubjectFilter = sub; refresh("Review cards"); });
                subRow.addView(chip, lp);
            }
            subScroll.addView(subRow);
            c.addView(subScroll);
        }

        action(c, "+ Create review card", () -> editCard(null));
        int pendingCore = StarterFlashcards.pendingSem3CoreCount(a);
        if (pendingCore > 0) {
            action(c, "+ Add Sem 3 Core Deck (" + pendingCore + " M3/DD&CO/OS/DSA cards)", () -> {
                int added = StarterFlashcards.installSem3CoreDeck(a);
                message(added > 0 ? "Added " + added + " Sem 3 core flashcards." : "Sem 3 core cards are already in your deck.");
                refresh("Review cards");
            });
        }
        action(c, "Quiz direction: " + (a.cardsReverseMode ? "Answer -> Question (Reverse)" : "Question -> Answer (Normal)"), () -> {
            a.cardsReverseMode = !a.cardsReverseMode;
            refresh("Review cards");
        });
        action(c, a.cardsDueOnly ? "Showing: Due now (" + filteredDue.size() + ") · tap for all" : "Showing: All (" + filteredAll.size() + ") · tap for due only", () -> {
            a.cardsDueOnly = !a.cardsDueOnly;
            refresh("Review cards");
        });
        List<JSONObject> visible = a.cardsDueOnly ? filteredDue : filteredAll;
        if (visible.isEmpty()) {
            a.spacer(c, 10);
            c.addView(text(allCards.isEmpty() ? "Create your first flashcard to start spaced repetition." : "All caught up for this filter! Switch to All to browse earlier cards.", 14, false));
        }
        for (JSONObject item : visible) {
            boolean ready; try { ready = !LocalDate.parse(item.optString("due")).isAfter(LocalDate.now()); } catch (Exception e) { ready = true; }
            int iv = item.optInt("interval", 0);
            String badge = ready ? "Due" : item.optString("due") + " (" + iv + "d)";
            action(c, badge + " · " + item.optString("subject") + "\n" + item.optString("question"), () -> reviewCard(item));
        }
    }

    private void startReviewSession(List<JSONObject> deck, int index, int rememberedCount) {
        if (index >= deck.size()) {
            new AlertDialog.Builder(a).setTitle("Review session complete")
                    .setMessage("Reviewed " + deck.size() + (deck.size() == 1 ? " card" : " cards") + " (" + rememberedCount + " remembered).")
                    .setPositiveButton("Done", (d, w) -> refresh("Review cards")).show();
            return;
        }
        JSONObject card = deck.get(index);
        boolean rev = a.cardsReverseMode;
        String front = rev ? card.optString("answer") : card.optString("question");
        String back = rev ? card.optString("question") : card.optString("answer");
        String header = "Card " + (index + 1) + " of " + deck.size()
                + (card.optString("subject").isEmpty() ? "" : " · " + card.optString("subject"));
        new AlertDialog.Builder(a).setTitle(header)
                .setMessage(front)
                .setNegativeButton("Stop", (d, w) -> refresh("Review cards"))
                .setPositiveButton("Show " + (rev ? "question" : "answer"), (d, w) ->
                        new AlertDialog.Builder(a).setTitle(front)
                                .setMessage(back)
                                .setNegativeButton("Again (today)", (x, y) -> {
                                    WorkspaceData.rateCard(a, card, 0);
                                    startReviewSession(deck, index + 1, rememberedCount);
                                })
                                .setNeutralButton("Good", (x, y) -> {
                                    WorkspaceData.rateCard(a, card, 1);
                                    startReviewSession(deck, index + 1, rememberedCount + 1);
                                })
                                .setPositiveButton("Easy (3×)", (x, y) -> {
                                    WorkspaceData.rateCard(a, card, 2);
                                    startReviewSession(deck, index + 1, rememberedCount + 1);
                                })
                                .show())
                .show();
    }

    void createCardFromNote(String subject, String questionText, String answerText) {
        try {
            JSONObject template = new JSONObject()
                    .put("subject", subject == null ? "" : subject)
                    .put("question", questionText == null ? "" : questionText)
                    .put("answer", answerText == null ? "" : answerText);
            editCardPrefilled(template);
        } catch (Exception ignored) { }
    }

    private void editCardPrefilled(JSONObject draft) {
        LinearLayout f = form(); EditText subject = input(f, "Subject / chapter", draft.optString("subject"));
        EditText q = input(f, "Question", draft.optString("question")), answer = input(f, "Answer", draft.optString("answer")); answer.setMinLines(4);
        ScrollView scroll = new ScrollView(a); scroll.addView(f);
        AlertDialog dialog = new AlertDialog.Builder(a).setTitle("Create review card").setView(scroll).setNegativeButton("Cancel", null).setPositiveButton("Save", null).create();
        dialog.setOnShowListener(d -> dialog.getButton(-1).setOnClickListener(v -> {
            if (q.getText().toString().trim().isEmpty() || answer.getText().toString().trim().isEmpty() || q.length() > 500 || answer.length() > 5000 || subject.length() > 100) { q.setError("Add a question (max 500) and answer (max 5,000)"); return; }
            try { JSONObject card = new JSONObject().put("id", UUID.randomUUID().toString()).put("due", LocalDate.now())
                    .put("subject", subject.getText().toString()).put("question", q.getText().toString()).put("answer", answer.getText().toString());
                JSONArray all = WorkspaceData.read(a, "cards");
                if (all.length() >= 500) { q.setError("Up to 500 cards per semester"); return; }
                all.put(card); WorkspaceData.save(a, "cards", all); dialog.dismiss();
                Toast.makeText(a, "Saved to Review cards", Toast.LENGTH_SHORT).show();
            } catch (Exception ignored) { }
        })); dialog.show();
    }
    private void editCard(JSONObject existing) {
        LinearLayout f = form(); EditText subject = input(f, "Subject / chapter", existing == null ? "" : existing.optString("subject"));
        EditText q = input(f, "Question", existing == null ? "" : existing.optString("question")), answer = input(f, "Answer", existing == null ? "" : existing.optString("answer")); answer.setMinLines(3);
        ScrollView scroll = new ScrollView(a); scroll.addView(f);
        AlertDialog dialog = new AlertDialog.Builder(a).setTitle("Review card").setView(scroll).setNegativeButton("Cancel", null).setPositiveButton("Save", null).create();
        dialog.setOnShowListener(d -> dialog.getButton(-1).setOnClickListener(v -> {
            if (q.getText().toString().trim().isEmpty() || answer.getText().toString().trim().isEmpty() || q.length() > 500 || answer.length() > 5000 || subject.length() > 100) { q.setError("Add a question (max 500) and answer (max 5,000)"); return; }
            try { JSONObject card = existing == null ? new JSONObject().put("id", UUID.randomUUID().toString()).put("due", LocalDate.now()) : new JSONObject(existing.toString());
                card.put("subject", subject.getText().toString()).put("question", q.getText().toString()).put("answer", answer.getText().toString());
                JSONArray all = WorkspaceData.read(a, "cards"); boolean replaced = false;
                for (int i = 0; i < all.length(); i++) if (all.optJSONObject(i) != null && all.optJSONObject(i).optString("id").equals(card.optString("id"))) { all.put(i, card); replaced = true; }
                if (!replaced) { if (all.length() >= 500) { q.setError("Up to 500 cards per semester"); return; } all.put(card); }
                WorkspaceData.save(a, "cards", all); dialog.dismiss(); refresh("Review cards");
            } catch (Exception ignored) { }
        })); dialog.show();
    }
    private void reviewCard(JSONObject card) {
        new AlertDialog.Builder(a).setTitle(card.optString("subject", "Review")).setMessage(card.optString("question"))
                .setNeutralButton("Edit", (d, w) -> editCard(card)).setNegativeButton("Close", null).setPositiveButton("Show answer", (d, w) ->
                    new AlertDialog.Builder(a).setTitle(card.optString("question")).setMessage(card.optString("answer"))
                        .setNegativeButton("Again", (dialog, which) -> { WorkspaceData.rateCard(a, card, false); refresh("Review cards"); })
                        .setPositiveButton("Remembered", (dialog, which) -> { WorkspaceData.rateCard(a, card, true); refresh("Review cards"); })
                        .setNeutralButton("Delete", (dialog, which) -> new AlertDialog.Builder(a).setTitle("Delete this card?").setNegativeButton("Keep", null).setPositiveButton("Delete", (x, y) -> {
                            JSONArray all = WorkspaceData.read(a, "cards"); for (int i = all.length() - 1; i >= 0; i--) if (all.optJSONObject(i) != null && all.optJSONObject(i).optString("id").equals(card.optString("id"))) all.remove(i); WorkspaceData.save(a, "cards", all); refresh("Review cards");
                        }).show()).show()).show();
    }

    private void health(LinearLayout p) {
        LinearLayout c = card(p, GuardService.isConnected() && a.serviceEnabled() ? "Service connected" : "Protection needs attention", a.blockingStatus());
        action(c, "Accessibility setup", a::openAccessibilitySetup);
        action(c, "Alarm, battery & Device Admin (" + AlarmReliability.readyCoreChecks(a) + "/" + AlarmReliability.totalCoreChecks() + ")", () -> refresh("Alarm & reliability"));
        if (!UsageTracker.hasAccess(a)) action(c, "Allow usage access for app limits", () -> a.startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));
        String last = Prefs.get(a).getString("guard_last_decision", "No recent detector decision");
        card(p, "Last detector decision", last);
        LinearLayout updates = card(p, "Detector compatibility", "Rules: " + DetectorRules.version(a) + ". Optional HTTPS updates can add viewer resource IDs after a social-app layout change; executable code is never downloaded.");
        action(updates, "Check detector-rule update", () -> DetectorRules.sync(a, (ok, result) -> { message(result); if (ok) refresh("Protection health"); }));
        action(updates, "Configure update server", a::editDetectorRulesUrl);
        for (String pkg : new String[]{Prefs.INSTAGRAM, Prefs.YOUTUBE, Prefs.SNAPCHAT}) {
            String version;
            try { version = a.getPackageManager().getPackageInfo(pkg, 0).versionName; } catch (Exception e) { version = "not installed"; }
            card(p, Prefs.key(pkg) + " · " + version, Prefs.effectiveRule(a, pkg));
        }
        LinearLayout tests = card(p, "Check your protection", "Try a home-feed video, a tab video and a search result in each app. In Instagram Explore, confirm that one Reel plays and the next swipe exits. Counts estimate openings, not completed watches.");
        action(tests, "Record a missed or incorrect block", () -> {
            String[] apps = {"Instagram", "YouTube", "Snapchat"};
            new AlertDialog.Builder(a).setTitle("Which app?").setItems(apps, (d, n) -> new AlertDialog.Builder(a).setTitle("What happened?").setItems(new String[]{"Short video was not blocked", "Ordinary screen was blocked", "Explore one-Reel rule failed", "Counter was wrong"}, (dialog, issue) -> {
                String[] issues = {"Missed short-video block", "False block", "Explore exception", "Count mismatch"};
                String report = apps[n] + ": " + issues[issue] + "\n" + LocalDateTime.now() + "\n" + a.blockingStatus() + "\n" + Prefs.get(a).getString("guard_last_decision", "");
                Prefs.get(a).edit().putString("guard_user_report", report).apply(); message("Saved on this phone. Use Share diagnostics to send it when you choose.");
            }).show()).show();
        });
        action(tests, "Share diagnostics", () -> {
            String report = "Semestra " + BuildConfig.VERSION_NAME + " · " + android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL + " · Android " + android.os.Build.VERSION.RELEASE + "\nDetector rules: " + DetectorRules.version(a) + "\n" + a.blockingStatus() + "\n" + Prefs.get(a).getString("guard_user_report", "No user report");
            a.startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report), "Share protection diagnostics"));
        });
    }

    private void backup(LinearLayout p) {
        int taskCount = WorkspaceData.tasks(a).length();
        int cardCount = WorkspaceData.read(a, "cards").length();
        int alarmCount = StudyAlarms.list(a).size();
        int habitCount = DisciplineHabits.totalCount(a);
        int gpaCount = GpaCalculator.subjects(a).length();
        card(p, "Workspace inventory",
                taskCount + " tasks/exams · " + cardCount + " flashcards · " + alarmCount + " alarms · " + habitCount + " routines · " + gpaCount + " GPA subjects");
        LinearLayout c = card(p, "Keep a copy of your workspace", "Exports your study profiles, timetable, tasks, notes, review cards, schedules, rules, progress and private offline books. Accounts, API addresses and active focus locks are excluded. Older linked files must be made available offline first. The ZIP is not encrypted; keep it somewhere private.");
        action(c, "Export backup", () -> a.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE, "Semestra-" + LocalDate.now() + ".zip"), WorkspaceBackup.EXPORT));
        action(c, "Restore backup", () -> new AlertDialog.Builder(a).setTitle("Restore saved workspace?").setMessage("Settings and lists present in the backup replace their current versions. A rollback archive is saved before import. Android permissions still need your approval on a new phone.").setNegativeButton("Cancel", null).setPositiveButton("Choose backup", (d, w) -> a.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE), WorkspaceBackup.IMPORT)).show());
        if (new java.io.File(a.getFilesDir(), "before-restore.zip").isFile()) action(c, "Export workspace from before last restore", () -> a.startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).setType("application/zip").addCategory(Intent.CATEGORY_OPENABLE).putExtra(Intent.EXTRA_TITLE, "Semestra-before-restore.zip"), 712));
    }

    private String attendanceKey(String part) { return "official_attendance_" + part + "_" + StudyCatalog.selectionKey(a); }
    private String installedAppLabel(String packageName) {
        try { return a.getPackageManager().getApplicationLabel(a.getPackageManager().getApplicationInfo(packageName, 0)).toString(); }
        catch (Exception ignored) { return ""; }
    }
    void configureAttendance() {
        LinearLayout f = form();
        String[] selectedPackage = {Prefs.get(a).getString(attendanceKey("app"), "")};
        Button app = action(f, selectedPackage[0].isEmpty() ? "Choose installed attendance app" : "App: " + installedAppLabel(selectedPackage[0]), () -> {});
        app.setOnClickListener(v -> chooseAttendanceApp(selectedPackage, app));
        EditText url = input(f, "Official HTTPS attendance login address (optional)", Prefs.get(a).getString(attendanceKey("url"), ""));
        f.addView(text("Choose the college app, website, or both. Sign-in stays inside the official service.", 12, false));
        AlertDialog dialog = new AlertDialog.Builder(a).setTitle("Official attendance source").setView(f)
                .setNegativeButton("Cancel", null).setPositiveButton("Save", null).create();
        dialog.setOnShowListener(d -> dialog.getButton(-1).setOnClickListener(v -> {
            String address = url.getText().toString().trim();
            if (!address.isEmpty()) {
                Uri parsed = Uri.parse(address);
                if (!"https".equalsIgnoreCase(parsed.getScheme()) || parsed.getHost() == null) { url.setError("Use a complete HTTPS address"); return; }
            }
            Prefs.get(a).edit().putString(attendanceKey("app"), selectedPackage[0])
                    .putString(attendanceKey("url"), address).apply();
            dialog.dismiss(); refresh("Attendance");
        })); dialog.show();
    }
    private void chooseAttendanceApp(String[] selectedPackage, Button label) {
        Intent launcher = new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> launchers = new ArrayList<>(a.getPackageManager().queryIntentActivities(launcher, 0));
        launchers.removeIf(info -> info.activityInfo == null || a.getPackageName().equals(info.activityInfo.packageName));
        launchers.sort(Comparator.comparing(info -> info.loadLabel(a.getPackageManager()).toString(), String.CASE_INSENSITIVE_ORDER));
        String[] names = new String[launchers.size() + 1]; names[0] = "Website only · no app";
        for (int i = 0; i < launchers.size(); i++) names[i + 1] = launchers.get(i).loadLabel(a.getPackageManager()).toString();
        new AlertDialog.Builder(a).setTitle("Choose your college attendance app").setItems(names, (d, which) -> {
            selectedPackage[0] = which == 0 ? "" : launchers.get(which - 1).activityInfo.packageName;
            label.setText(selectedPackage[0].isEmpty() ? "Choose installed attendance app" : "App: " + names[which]);
        }).show();
    }

    void collegeSetupDialog(String initial) {
        LinearLayout f = form(); EditText setupInput = input(f, "Setup code, semestra:// link, HTTPS link or JSON", initial == null ? "" : initial); setupInput.setMinLines(3);
        AlertDialog dialog = new AlertDialog.Builder(a).setTitle("Join your college workspace")
                .setMessage("Review the college, stream, semester, timetable and holidays before applying. Existing personal books and tasks are not deleted.")
                .setView(f).setNegativeButton("Cancel", null).setPositiveButton("Review", null).create();
        dialog.setOnShowListener(d -> dialog.getButton(-1).setOnClickListener(v -> {
            dialog.getButton(-1).setEnabled(false);
            CollegeSetup.resolve(a, setupInput.getText().toString(), (setup, error) -> {
                dialog.getButton(-1).setEnabled(true);
                if (setup == null) { setupInput.setError(error); return; }
                new AlertDialog.Builder(a).setTitle("Apply this college setup?").setMessage(CollegeSetup.summary(setup))
                        .setNegativeButton("Cancel", null).setPositiveButton("Apply", (x, y) -> {
                            try { CollegeSetup.apply(a, setup); dialog.dismiss(); a.showEngineeringAfterSetup(); }
                            catch (Exception e) { message("Could not apply this setup. No personal files were deleted."); }
                        }).show();
            });
        })); dialog.show();
    }

    private void help(LinearLayout p) {
        LinearLayout setup = card(p, "Setup checklist", "1. Choose your college profile\n2. Enable Accessibility\n3. Allow Usage Access for limits\n4. Allow notifications for reminders\n5. Optionally allow Do Not Disturb and Wi-Fi matching\n6. Test one normal and one short-video screen");
        action(setup, "Join with college setup code or QR link", () -> collegeSetupDialog(""));
        action(setup, "Import timetable CSV or JSON", a::startTimetableImport);
        action(setup, "Protection test & diagnostics", () -> refresh("Protection health"));
        action(setup, "Alarm, battery & Device Admin", () -> refresh("Alarm & reliability"));
        LinearLayout privacy = card(p, "Privacy and safety", "Timetables, your official attendance-source choice, tasks, counts and imported books stay on this phone unless you explicitly contact a server, ask AI, share diagnostics or export a backup. Accessibility screen data is processed locally. Emergency calls and essential Android safety screens stay available.");
        action(privacy, "Export or restore my data", () -> refresh("Backup & restore"));
        LinearLayout limits = card(p, "External services", "Short college codes need your college setup server. Grounded PDF AI needs an authenticated indexing/model backend. Photo timetable OCR needs an OCR service plus human correction. True uninstall prevention needs college-managed device-owner enrollment and is not available in this personal-phone edition.");
        action(limits, "Configure college setup server", a::editCollegeSetupUrl);
    }
}
