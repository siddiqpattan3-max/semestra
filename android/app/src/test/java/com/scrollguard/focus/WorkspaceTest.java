package com.scrollguard.focus;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.net.Uri;
import android.view.View;
import android.widget.LinearLayout;
import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import java.io.*;
import java.time.*;
import java.util.List;
import java.util.zip.*;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class WorkspaceTest {
    Context c;
    @Before public void setup() {
        c = RuntimeEnvironment.getApplication(); Prefs.get(c).edit().clear().commit();
        Prefs.get(c).edit().putString("study_university", "vtu").putString("study_stream", "AIML").putString("study_scheme", "2025").putInt("study_semester", 3).commit();
    }
    @Test public void overnightUsesStartingDayAndEndIsExclusive() {
        assertTrue(ScheduleWindow.active(16, 22 * 60, 2 * 60, LocalDateTime.of(2026, 11, 20, 23, 0)));
        assertTrue(ScheduleWindow.active(16, 22 * 60, 2 * 60, LocalDateTime.of(2026, 11, 21, 1, 59)));
        assertFalse(ScheduleWindow.active(16, 22 * 60, 2 * 60, LocalDateTime.of(2026, 11, 21, 2, 0)));
        assertFalse(ScheduleWindow.active(16, 22 * 60, 2 * 60, LocalDateTime.of(2026, 11, 22, 1, 0)));
        assertFalse(ScheduleWindow.active(127, 600, 600, LocalDateTime.now()));
    }
    @Test public void schedulesMigrateOnceAndCanBeDeleted() {
        Prefs.get(c).edit().putBoolean("schedule_enabled", true).putInt("schedule_start", 540).putInt("schedule_end", 660).putBoolean("schedule_weekdays", true).commit();
        assertEquals(1, StudySchedules.all(c).length()); assertEquals(31, StudySchedules.all(c).optJSONObject(0).optInt("days"));
        StudySchedules.save(c, new JSONArray()); assertEquals(0, StudySchedules.all(c).length());
        assertFalse(StudySchedules.hasEnabled(c));
    }
    @Test public void overlappingSchedulesKeepProtectionActive() throws Exception {
        int now = LocalTime.now().getHour() * 60 + LocalTime.now().getMinute();
        JSONArray schedules = new JSONArray().put(StudySchedules.make("First", now, (now + 10) % 1440, 127)).put(StudySchedules.make("Second", now, (now + 20) % 1440, 127));
        StudySchedules.save(c, schedules); assertTrue(Prefs.scheduled(c));
        schedules.getJSONObject(0).put("enabled", false); StudySchedules.save(c, schedules); assertTrue(Prefs.scheduled(c));
        assertTrue(StudySchedules.nextBoundary(c) > System.currentTimeMillis());
    }
    @Test public void ordinaryRuleDoesNotBecomeWholeAppAndFocusOverridesCountOnly() {
        Prefs.get(c).edit().putBoolean("instagram", true).putBoolean("scroll_count_only", true).commit();
        assertFalse(Prefs.wholeApp(c, Prefs.INSTAGRAM)); assertTrue(Prefs.countOnly(c));
        FocusEngine.start(c, "timer", 25, 5); assertFalse(Prefs.countOnly(c)); assertFalse(Prefs.allowExploreOne(c));
        assertTrue(Prefs.effectiveRule(c, Prefs.INSTAGRAM).contains("focus allowlist"));
    }
    @Test public void strictSessionCannotBeWeakenedAfterItStarts() {
        Prefs.get(c).edit().putBoolean("strict", true).commit();
        FocusEngine.start(c, "timer", 25, 5);
        assertTrue(FocusEngine.strictSession(c));
        Prefs.get(c).edit().putBoolean("strict", false).commit();
        FocusEngine.togglePause(c);
        FocusEngine.stop(c);
        assertFalse(FocusEngine.isPaused(c));
        assertEquals("timer", FocusEngine.mode(c));
        assertTrue(FocusEngine.strictSession(c));
        assertFalse(Prefs.startBreak(c));
        Prefs.get(c).edit().putLong("focus_engine_phase_end", System.currentTimeMillis() - 1).commit();
        assertEquals("idle", FocusEngine.mode(c));
        assertFalse(FocusEngine.strictSession(c));
        FocusEngine.start(c, "timer", 25, 5);
        FocusEngine.stop(c);
        assertEquals("idle", FocusEngine.mode(c));
    }
    @Test public void strictPomodoroKeepsProtectionDuringAutomaticBreak() {
        Prefs.get(c).edit().putBoolean("strict", true).commit();
        FocusEngine.start(c, "pomodoro", 1, 5, 2);
        Prefs.get(c).edit().putLong("focus_engine_phase_end", System.currentTimeMillis() - 1).commit();
        assertEquals("break", FocusEngine.phase(c));
        assertTrue(FocusEngine.strictSession(c));
        assertTrue(Prefs.studying(c));
    }
    @Test public void oldTasksMigrateWithoutDuplicationAndStayInTheirSemester() throws Exception {
        Prefs.get(c).edit().putString("tasks", "[{\"title\":\"Old task\",\"done\":false}]").commit();
        assertEquals(1, WorkspaceData.tasks(c).length()); assertEquals(1, WorkspaceData.tasks(c).length());
        assertFalse(WorkspaceData.tasks(c).getJSONObject(0).optString("id").isEmpty());
        Prefs.get(c).edit().putInt("study_semester", 4).commit(); assertEquals(0, WorkspaceData.tasks(c).length());
    }
    @Test public void repeatedTaskGeneratesOnlyOneSuccessor() throws Exception {
        JSONObject task = new JSONObject().put("id", "repeat").put("title", "Lab record").put("due", LocalDate.now().minusDays(9)).put("repeatDays", 7);
        WorkspaceData.putTask(c, task); WorkspaceData.complete(c, task); assertEquals(2, WorkspaceData.tasks(c).length());
        WorkspaceData.complete(c, task); WorkspaceData.complete(c, task); assertEquals(2, WorkspaceData.tasks(c).length());
        assertTrue(LocalDate.parse(WorkspaceData.sortedTasks(c, false).get(0).getString("due")).isAfter(LocalDate.now()));
    }
    @Test public void holidayHidesClassesWithoutDeletingWeeklyTimetable() throws Exception {
        int count = EngineeringPlanner.timetable(c).length(); LocalDate monday = LocalDate.of(2026, 11, 23);
        assertTrue(EngineeringPlanner.today(c, monday).length() > 0);
        WorkspaceData.save(c, "holidays", new JSONArray().put(new JSONObject().put("start", monday).put("end", monday)));
        assertEquals(0, EngineeringPlanner.today(c, monday).length()); assertEquals(count, EngineeringPlanner.timetable(c).length());
    }
    @Test public void photographedCalendarOnlyHidesHolidayDatesWithinItsTerm() {
        String[] holidays = {"2026-09-11", "2026-09-14", "2026-09-19", "2026-10-02", "2026-10-03", "2026-10-10", "2026-10-17", "2026-10-20", "2026-10-21", "2026-10-25", "2026-11-01", "2026-11-07", "2026-11-08", "2026-11-10", "2026-11-20", "2026-11-21", "2026-12-05", "2026-12-19", "2026-12-25"};
        for (String day : holidays) {
            assertTrue(day, WorkspaceData.holiday(c, LocalDate.parse(day)));
            assertEquals(day, 0, EngineeringPlanner.today(c, LocalDate.parse(day)).length());
        }
        String[] working = {"2026-09-04", "2026-10-05", "2026-10-27", "2026-10-28", "2026-10-29", "2026-10-31", "2026-11-11", "2026-11-15", "2026-11-22", "2026-12-14", "2026-12-15", "2026-12-21", "2026-12-22", "2026-12-23", "2027-01-01"};
        for (String day : working) {
            assertFalse(day, WorkspaceData.holiday(c, LocalDate.parse(day)));
            assertTrue(day, EngineeringPlanner.today(c, LocalDate.parse(day)).length() > 0);
        }
        Prefs.get(c).edit().putInt("study_semester", 4).commit();
        assertEquals(0, WorkspaceData.read(c, "holidays").length());
        assertFalse(Prefs.get(c).getBoolean(AcademicHolidays.marker(c), false));
    }
    @Test public void holidayImportPreservesManualDatesAndHonoursRemoval() throws Exception {
        LocalDate date = LocalDate.of(2026, 11, 20);
        WorkspaceData.save(c, "holidays", new JSONArray().put(new JSONObject().put("start", date).put("end", date).put("name", "My college holiday")));
        JSONArray holidays = WorkspaceData.read(c, "holidays"); int count = holidays.length();
        assertEquals("My college holiday", WorkspaceData.holidayName(c, date));
        assertEquals(count, WorkspaceData.read(c, "holidays").length());
        for (int i = holidays.length() - 1; i >= 0; i--) if (holidays.getJSONObject(i).getString("start").equals(date.toString())) holidays.remove(i);
        WorkspaceData.save(c, "holidays", holidays);
        assertFalse(WorkspaceData.holiday(c, date));
        assertEquals(count - 1, WorkspaceData.read(c, "holidays").length());
        assertTrue(EngineeringPlanner.today(c, date).length() > 0);
    }
    @Test public void holidayWidgetStaysOnTodayAndFindsNextWorkingSunday() {
        LocalDate friday = LocalDate.of(2026, 11, 20);
        assertEquals(friday, TodayClassesWidget.displayDate(c, friday, 0));
        assertEquals(friday, TodayClassesWidget.displayDate(c, friday, 1439));
        assertTrue(TodayClassesWidget.emptyDayText(c, friday).contains("Friday holiday"));
        assertTrue(TodayClassesWidget.nextClassDayText(c, friday).contains("22"));
        assertEquals(0, EngineeringPlanner.today(c, friday.plusDays(1)).length());
        assertTrue(EngineeringPlanner.today(c, friday.plusDays(2)).length() > 0);
    }
    @Test public void holidaySuppressesLabPreparationButKeepsDeadlines() throws Exception {
        LocalDate beforeHolidayLab = LocalDate.of(2026, 10, 20);
        assertEquals("", TodayClassesWidget.reminderText(c, beforeHolidayLab));
        EngineeringPlanner.saveReminders(c, new JSONArray().put(new JSONObject().put("id", "holiday-deadline").put("title", "Submit assignment").put("due", beforeHolidayLab.toString())));
        assertTrue(TodayClassesWidget.reminderText(c, beforeHolidayLab).contains("Due today: Submit assignment"));
        assertFalse(TodayClassesWidget.reminderText(c, beforeHolidayLab).contains("prepare your record"));
        assertTrue(TodayClassesWidget.reminderText(c, LocalDate.of(2026, 11, 24)).contains("prepare your record"));
    }
    @Test public void taskWidgetShowsOnlyUnfinishedTodayAndOverdueWork() throws Exception {
        LocalDate today = LocalDate.of(2026, 11, 21);
        JSONArray tasks = new JSONArray()
                .put(new JSONObject().put("id", "overdue").put("title", "Finish OS notes").put("due", today.minusDays(1)).put("priority", "Normal"))
                .put(new JSONObject().put("id", "today").put("title", "Submit Java record").put("due", today).put("priority", "High"))
                .put(new JSONObject().put("id", "tomorrow").put("title", "Read DSA chapter").put("due", today.plusDays(1)))
                .put(new JSONObject().put("id", "done").put("title", "Completed work").put("due", today).put("done", true));
        EngineeringPlanner.saveReminders(c, tasks);
        List<JSONObject> visible = TodayTasksWidget.visibleTasks(c, today);
        assertEquals(2, visible.size());
        assertEquals("Finish OS notes", visible.get(0).optString("title"));
        assertEquals("Submit Java record", visible.get(1).optString("title"));
    }
    @Test public void widgetChangesAfterLastClassAndHidesCompletedDeadlines() throws Exception {
        LocalDate thursday = LocalDate.of(2026, 11, 19);
        JSONArray classes = EngineeringPlanner.today(c, thursday); int last = 0;
        for (int i = 0; i < classes.length(); i++) last = Math.max(last, classes.getJSONObject(i).getInt("end"));
        assertEquals(thursday, TodayClassesWidget.displayDate(c, thursday, last - 1));
        assertEquals(thursday.plusDays(1), TodayClassesWidget.displayDate(c, thursday, last));
        JSONObject task = new JSONObject().put("id", "widget-test").put("title", "Finish OS assignment").put("due", thursday.toString());
        EngineeringPlanner.saveReminders(c, new JSONArray().put(task));
        assertTrue(TodayClassesWidget.reminderText(c, thursday).contains("Due today: Finish OS assignment"));
        task.put("done", true); EngineeringPlanner.saveReminders(c, new JSONArray().put(task));
        assertFalse(TodayClassesWidget.reminderText(c, thursday).contains("Finish OS assignment"));
    }
    @Test public void reviewIntervalsAndAgain() throws Exception {
        JSONObject card = new JSONObject().put("id", "card").put("question", "Stack?").put("answer", "LIFO"); WorkspaceData.save(c, "cards", new JSONArray().put(card));
        WorkspaceData.rateCard(c, card, true); assertEquals(1, card.getInt("interval"));
        WorkspaceData.rateCard(c, card, true); assertEquals(2, card.getInt("interval"));
        WorkspaceData.rateCard(c, card, false); assertEquals(LocalDate.now().toString(), card.getString("due"));
    }
    @Test public void focusCreditsChosenSubjectOnce() {
        Prefs.get(c).edit().putString("focus_context_subject", "OS").putString("focus_context_profile", "vtu_AIML_3_2025").commit();
        FocusEngine.start(c, "timer", 1, 1); Prefs.get(c).edit().putLong("focus_engine_phase_end", System.currentTimeMillis() - 1).commit();
        assertEquals("idle", FocusEngine.phase(c)); assertEquals(1, Prefs.get(c).getInt("focus_subject_vtu_AIML_3_2025_OS", 0));
        FocusEngine.phase(c); assertEquals(1, Prefs.get(c).getInt("focus_subject_vtu_AIML_3_2025_OS", 0));
    }
    @Test public void timetableImportValidatesCsvAndJson() throws Exception {
        JSONArray csv = TimetableImport.parse("day,title,start,end,lab\nMon,Operating Systems,09:00,09:55,false\nTuesday,Java Lab,11:05,12:55,true");
        assertEquals(2, csv.length()); assertEquals(1, csv.getJSONObject(0).getInt("day")); assertTrue(csv.getJSONObject(1).getBoolean("lab"));
        JSONArray json = TimetableImport.parse(new JSONObject().put("timetable", csv).toString()); assertEquals(csv.toString(), json.toString());
        try { TimetableImport.parse("Mon,Broken,12:00,11:00,false"); fail("Invalid time accepted"); } catch (IllegalArgumentException expected) { }
    }
    @Test public void collegeSetupAppliesOnlyReviewedAcademicConfiguration() throws Exception {
        JSONObject setup = new JSONObject().put("institution", new JSONObject().put("state", "Karnataka").put("code", "local")
                .put("name", "Example Engineering College").put("stream", "CSE").put("scheme", "2025").put("semester", 4))
                .put("timetable", new JSONArray().put(new JSONObject().put("day", "Mon").put("title", "Algorithms").put("start", "09:00").put("end", "09:55")))
                .put("holidays", new JSONArray().put(new JSONObject().put("name", "College day").put("start", "2026-12-01").put("end", "2026-12-01")));
        JSONObject parsed = CollegeSetup.parse(setup.toString()); CollegeSetup.apply(c, parsed);
        assertEquals("Example Engineering College", StudyCatalog.institutionName(c)); assertEquals(4, Prefs.get(c).getInt("study_semester", 0));
        assertEquals(1, EngineeringPlanner.timetable(c).length()); assertTrue(WorkspaceData.holiday(c, LocalDate.of(2026, 12, 1)));
    }
    @Test public void engineerlyAndLegacySetupLinksRemainCompatible() throws Exception {
        JSONObject setup = new JSONObject().put("institution", new JSONObject()
                .put("name", "Link College").put("stream", "CSE").put("semester", 3));
        String payload = android.util.Base64.encodeToString(setup.toString().getBytes("UTF-8"),
                android.util.Base64.URL_SAFE | android.util.Base64.NO_WRAP | android.util.Base64.NO_PADDING);
        assertEquals("Link College", CollegeSetup.parse("semestra://setup?payload=" + payload)
                .getJSONObject("institution").getString("name"));
        assertEquals("Link College", CollegeSetup.parse("engineerly://setup?payload=" + payload)
                .getJSONObject("institution").getString("name"));
        assertEquals("Link College", CollegeSetup.parse("discipline://setup?payload=" + payload)
                .getJSONObject("institution").getString("name"));
        try { CollegeSetup.parse("engineerly://other?payload=" + payload); fail("Wrong setup host accepted"); }
        catch (Exception expected) { }
    }
    @Test public void backupRoundTripIncludesOfflineBooksAndExcludesSecrets() throws Exception {
        File file = new File(LibraryFiles.directory(c), "12345678-1234-1234-1234-123456789abc.txt");
        try (FileOutputStream out = new FileOutputStream(file)) { out.write("study content".getBytes("UTF-8")); }
        StudyLibrary.addFile(c, LibraryFiles.uri(c, file.getName()), "Book", "Books", "OS");
        String readerKey = BundledPdfReader.preferenceKey(LibraryFiles.uri(c, file.getName()).toString());
        Prefs.get(c).edit().putInt(readerKey + "_page", 3).putStringSet(readerKey + "_marks", new java.util.HashSet<>(java.util.Arrays.asList("2", "4"))).commit();
        StudyLibrary.addNote(c, "My note", "Notes", "OS", "Revision");
        Prefs.get(c).edit().putString("profile_phone", "private").putString("study_ai_url", "https://secret.example")
                .putString("official_attendance_url_profile", "https://college.example/attendance").commit();
        ByteArrayOutputStream out = new ByteArrayOutputStream(); WorkspaceBackup.export(c, out);
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(out.toByteArray()))) {
            assertEquals("workspace.json", zip.getNextEntry().getName()); String data = new String(zip.readAllBytes(), "UTF-8");
            assertFalse(data.contains("profile_phone")); assertFalse(data.contains("study_ai_url"));
            assertTrue(data.contains("official_attendance_url_profile"));
        }
        Prefs.get(c).edit().remove("personal_library_v1").commit(); WorkspaceBackup.restore(c, new ByteArrayInputStream(out.toByteArray()));
        assertEquals(2, StudyLibrary.all(c).length()); Uri restored = Uri.parse(StudyLibrary.all(c).getJSONObject(0).getString("uri"));
        assertTrue(new File(LibraryFiles.directory(c), restored.getLastPathSegment()).isFile()); assertNotEquals(file.getName(), restored.getLastPathSegment());
        String restoredKey = BundledPdfReader.preferenceKey(restored.toString());
        assertEquals(3, Prefs.get(c).getInt(restoredKey + "_page", -1));
        assertEquals(new java.util.HashSet<>(java.util.Arrays.asList("2", "4")), Prefs.get(c).getStringSet(restoredKey + "_marks", java.util.Collections.emptySet()));
    }
    @Test public void invalidArchiveDoesNotModifyData() throws Exception {
        Prefs.get(c).edit().putInt("daily_focus_goal", 120).commit(); ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ZipOutputStream zip = new ZipOutputStream(out)) { zip.putNextEntry(new ZipEntry("../outside.txt")); zip.write(1); zip.closeEntry(); }
        try { WorkspaceBackup.restore(c, new ByteArrayInputStream(out.toByteArray())); fail("Unsafe path accepted"); } catch (IOException expected) { }
        assertEquals(120, Prefs.get(c).getInt("daily_focus_goal", 0));
    }
    @Test public void removingAnOfflineBookDeletesOnlyItsPrivateCopy() throws Exception {
        File file = new File(LibraryFiles.directory(c), "12345678-1234-1234-1234-123456789abd.txt");
        try (FileOutputStream out = new FileOutputStream(file)) { out.write(1); }
        Uri uri = LibraryFiles.uri(c, file.getName());
        assertTrue(StudyLibrary.addFile(c, uri, "One", "Books", "OS"));
        assertTrue(StudyLibrary.addFile(c, uri, "Two", "Books", "OS"));
        StudyLibrary.remove(c, StudyLibrary.all(c).getJSONObject(0).getString("id")); assertTrue(file.isFile());
        StudyLibrary.remove(c, StudyLibrary.all(c).getJSONObject(0).getString("id")); assertFalse(file.exists());
    }
    @Test public void backupRejectsOldLinkedFileInsteadOfSilentlyOmittingIt() throws Exception {
        StudyLibrary.addFile(c, Uri.parse("content://other.provider/old-book.pdf"), "Old book", "Books", "OS");
        try { WorkspaceBackup.export(c, new ByteArrayOutputStream()); fail("Linked file silently omitted"); }
        catch (IOException expected) { assertTrue(expected.getMessage().contains("offline")); }
    }
    @Test public void libraryEditorKeepsInvalidDraftAndSavesAfterCorrection() throws Exception {
        Prefs.get(c).edit().putBoolean("entry_complete", true).commit();
        try (org.robolectric.android.controller.ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = controller.get();
            java.lang.reflect.Method open = MainActivity.class.getDeclaredMethod("showLibraryEditor", JSONObject.class, Uri.class);
            open.setAccessible(true); open.invoke(activity, null, null);
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            android.app.AlertDialog dialog = org.robolectric.shadows.ShadowAlertDialog.getLatestAlertDialog();
            android.widget.EditText title = firstEditText(dialog.getWindow().getDecorView());
            assertNotNull(title); title.setText("");
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick();
            assertTrue(dialog.isShowing()); assertEquals(0, StudyLibrary.current(c).length());
            title.setText("OS revision");
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).performClick();
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            assertFalse(dialog.isShowing()); assertEquals("OS revision", StudyLibrary.current(c).getJSONObject(0).getString("title"));
        }
    }
    private static android.widget.EditText firstEditText(android.view.View view) {
        if (view instanceof android.widget.EditText) return (android.widget.EditText) view;
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = 0; i < group.getChildCount(); i++) {
                android.widget.EditText found = firstEditText(group.getChildAt(i));
                if (found != null) return found;
            }
        }
        return null;
    }
    @Test public void bundledFilesExistAndProviderReportsTheirActualTypes() throws Exception {
        BundledStudyFileProvider provider = new BundledStudyFileProvider();
        int checked = 0;
        for (int semester = 1; semester <= 3; semester++) {
            Prefs.get(c).edit().putInt("study_semester", semester).commit();
            JSONArray subjects = BundledCatalog.subjects(c);
            for (int i = 0; i < subjects.length(); i++) {
                JSONArray files = subjects.getJSONObject(i).getJSONArray("materials");
                for (int j = 0; j < files.length(); j++) {
                    String asset = files.getJSONObject(j).getString("asset");
                    Uri uri = BundledStudyFileProvider.uriFor(c.getPackageName(), asset);
                    if (asset.endsWith(".pdf")) {
                        assertEquals("application/pdf", provider.getType(uri));
                    } else {
                        assertTrue(provider.getType(uri).contains(asset.endsWith(".docx") ? "wordprocessingml" : "presentationml"));
                    }
                    checked++;
                }
            }
        }
        assertEquals(111, checked);
    }
    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void engineeringHomeRendersAtPhoneWidth() throws Exception {
        Prefs.get(c).edit().putBoolean("entry_complete", true).commit();
        try (org.robolectric.android.controller.ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            View root = controller.get().getWindow().getDecorView();
            int width = 420, height = 900;
            root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
            root.layout(0, 0, width, height);
            Bitmap preview = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            root.draw(new Canvas(preview));
            File working = new File(System.getProperty("user.dir"));
            File app = "app".equals(working.getName()) ? working : new File(working, "app");
            File report = new File(app, "build/reports/home-preview.png");
            assertTrue(report.getParentFile().isDirectory() || report.getParentFile().mkdirs());
            try (FileOutputStream out = new FileOutputStream(report)) { assertTrue(preview.compress(Bitmap.CompressFormat.PNG, 100, out)); }
            assertTrue(report.length() > 1000);
        }
    }
    @Test public void allWorkspaceScreensInflateAndNavigate() {
        Prefs.get(c).edit().putBoolean("entry_complete", true).commit();
        try (org.robolectric.android.controller.ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = controller.get();
            for (String screen : new String[]{"Planner", "Calendar", "Schedules", "Insights", "Habits", "GPA & CIE", "Alarms", "Alarm & reliability", "Review cards", "Protection health", "Backup & restore", "Attendance", "Results", "Setup & help"}) {
                activity.openWorkspace(screen); assertNotNull(activity.findViewById(android.R.id.content));
            }
        }
    }
    @Test public void shortVideoBudgetAllowsUpToLimitThenBlocksAndFocusOverrides() {
        Prefs.get(c).edit().putBoolean("instagram", true).putInt("short_video_daily_budget", 2).commit();
        assertTrue(Prefs.budgetAllows(c, false));
        Prefs.recordVideoSeen(c, Prefs.INSTAGRAM);
        assertTrue(Prefs.budgetAllows(c, true));
        assertTrue(Prefs.budgetAllows(c, false));
        Prefs.recordVideoSeen(c, Prefs.YOUTUBE);
        assertTrue(Prefs.budgetAllows(c, true));   // current 2nd video remains open
        assertFalse(Prefs.budgetAllows(c, false)); // opening a new 3rd video is blocked
        assertTrue(Prefs.effectiveRule(c, Prefs.INSTAGRAM).contains("budget reached"));
        FocusEngine.start(c, "timer", 25, 5);
        assertFalse(Prefs.budgetAllows(c, true));
        assertFalse(Prefs.budgetAllows(c, false));
    }
    @Test public void mindfulPauseTracksDailyPausesAndReasons() {
        assertEquals(0, Prefs.pausesToday(c));
        Prefs.recordPause(c, 5, "Urgent message");
        assertEquals(1, Prefs.pausesToday(c));
        assertTrue(Prefs.paused(c));
        assertEquals("Urgent message", Prefs.get(c).getString("last_pause_reason", ""));
    }
    @Test public void focusHistoryParkingLotAndLongestStreakTrackCorrectly() throws Exception {
        Prefs.get(c).edit().putString("focus_context_subject", "Operating Systems")
                .putString("focus_context_title", "Revise deadlocks")
                .putString("focus_context_profile", "vtu_AIML_3_2025").commit();
        FocusEngine.start(c, "timer", 25, 5);
        FocusEngine.parkThought(c, "Check Java lab manual");
        assertEquals(1, FocusEngine.parkingLot(c).length());
        Prefs.get(c).edit().putLong("focus_engine_phase_end", System.currentTimeMillis() - 1).commit();
        assertEquals("idle", FocusEngine.phase(c));
        JSONArray history = FocusEngine.history(c);
        assertEquals(1, history.length());
        assertEquals(25, history.getJSONObject(0).getInt("minutes"));
        assertEquals("Operating Systems", history.getJSONObject(0).getString("subject"));
        assertEquals("Revise deadlocks", history.getJSONObject(0).getString("task"));
        assertTrue(FocusEngine.longestStreakDays(c) >= 1);
        FocusEngine.removeParkedThought(c, FocusEngine.parkingLot(c).getJSONObject(0).getString("id"));
        assertEquals(0, FocusEngine.parkingLot(c).length());
    }
    @Test public void habitsTrackCheckInsAndStreaks() throws Exception {
        assertTrue(DisciplineHabits.saveHabit(c, "", "Read 10 pages", "Evening"));
        assertEquals(1, DisciplineHabits.totalCount(c));
        String id = DisciplineHabits.all(c).getJSONObject(0).getString("id");
        LocalDate today = LocalDate.now();
        assertTrue(DisciplineHabits.toggle(c, id, today.minusDays(2)));
        assertTrue(DisciplineHabits.toggle(c, id, today.minusDays(1)));
        assertTrue(DisciplineHabits.toggle(c, id, today));
        JSONObject habit = DisciplineHabits.all(c).getJSONObject(0);
        assertEquals(3, DisciplineHabits.streak(habit, today));
        assertEquals(3, DisciplineHabits.bestStreak(habit));
        assertEquals(1, DisciplineHabits.doneTodayCount(c, today));
        DisciplineHabits.remove(c, id);
        assertEquals(0, DisciplineHabits.totalCount(c));
    }
    @Test public void gpaCalculatorComputesSgpaCgpaAndTargetSolver() {
        assertTrue(GpaCalculator.saveSubject(c, "", "1BCS301", "Maths III", 4.0, "O", 45));
        assertTrue(GpaCalculator.saveSubject(c, "", "1BCSL306", "DSA Lab", 1.0, "A", 40));
        JSONArray list = GpaCalculator.subjects(c);
        assertEquals(5.0, GpaCalculator.totalCredits(list), 0.001);
        assertEquals((4.0 * 10 + 1.0 * 8) / 5.0, GpaCalculator.calculateSgpa(list), 0.001);
        assertEquals((20.0 * 8.0 + 48.0) / 25.0, GpaCalculator.calculateCgpa(20.0, 8.0, list), 0.001);
        assertEquals((8.5 * 25.0 - 20.0 * 8.0) / 5.0, GpaCalculator.requiredSgpaForTarget(20.0, 8.0, 5.0, 8.5), 0.001);
        assertTrue(GpaCalculator.importFromSemester(c) > 0);
    }
    @Test public void disciplineScoreRespondsToFocusHabitsAndPauses() {
        LocalDate today = LocalDate.now();
        Prefs.get(c).edit().putInt("daily_focus_goal", 100).putInt("focus_engine_daily_" + today, 100).commit();
        DisciplineScore.Result clean = DisciplineScore.compute(c, today);
        assertEquals(100, clean.score);
        Prefs.recordPause(c, 5, "Test");
        DisciplineScore.Result afterPause = DisciplineScore.compute(c, today);
        assertTrue(afterPause.score < clean.score);
    }
    @Test public void backupIncludesHabitsGpaBudgetAndFocusHistory() throws Exception {
        assertTrue(DisciplineHabits.saveHabit(c, "", "Morning walk", "Morning"));
        assertTrue(GpaCalculator.saveSubject(c, "", "1BCS304", "OS", 4.0, "A+", 42));
        GpaCalculator.savePrior(c, 40.0, 8.4, 8.8);
        Prefs.get(c).edit().putInt("short_video_daily_budget", 10).putBoolean("mindful_pause_friction", false).commit();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        WorkspaceBackup.export(c, out);
        Prefs.get(c).edit().clear().commit();
        WorkspaceBackup.restore(c, new ByteArrayInputStream(out.toByteArray()));
        assertEquals(1, DisciplineHabits.totalCount(c));
        assertEquals(1, GpaCalculator.subjects(c).length());
        assertEquals(8.4, GpaCalculator.prior(c).optDouble("priorCgpa"), 0.001);
        assertEquals(10, Prefs.shortVideoBudget(c));
        assertFalse(Prefs.mindfulPause(c));
    }
    @Test @org.robolectric.annotation.GraphicsMode(org.robolectric.annotation.GraphicsMode.Mode.NATIVE)
    public void newScreensRenderCleanlyAtPhoneWidth() throws Exception {
        LocalDate today = LocalDate.now();
        Prefs.get(c).edit().putBoolean("entry_complete", true)
                .putInt("daily_focus_goal", 120)
                .putInt("focus_engine_daily_" + today.minusDays(2), 90)
                .putInt("focus_engine_daily_" + today.minusDays(1), 135)
                .putInt("focus_engine_daily_" + today, 75)
                .putInt("focus_subject_vtu_AIML_3_2025_Operating Systems", 45)
                .putInt("focus_subject_vtu_AIML_3_2025_Mathematics III", 30)
                .commit();
        DisciplineHabits.addStarterPack(c);
        String firstHabitId = DisciplineHabits.all(c).getJSONObject(0).getString("id");
        DisciplineHabits.toggle(c, firstHabitId, today.minusDays(1));
        DisciplineHabits.toggle(c, firstHabitId, today);
        GpaCalculator.importFromSemester(c);
        GpaCalculator.savePrior(c, 40.0, 8.4, 8.75);
        try (org.robolectric.android.controller.ActivityController<MainActivity> controller = Robolectric.buildActivity(MainActivity.class).setup()) {
            MainActivity activity = controller.get();
            File working = new File(System.getProperty("user.dir"));
            File app = "app".equals(working.getName()) ? working : new File(working, "app");
            String[][] screens = {{"Insights", "insights-preview.png"}, {"Habits", "habits-preview.png"}, {"GPA & CIE", "gpa-preview.png"}};
            for (String[] entry : screens) {
                activity.openWorkspace(entry[0]);
                org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
                View root = activity.getWindow().getDecorView();
                int width = 420, height = 900;
                root.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                        View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY));
                root.layout(0, 0, width, height);
                Bitmap preview = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
                root.draw(new Canvas(preview));
                File report = new File(app, "build/reports/" + entry[1]);
                assertTrue(report.getParentFile().isDirectory() || report.getParentFile().mkdirs());
                try (FileOutputStream out = new FileOutputStream(report)) { assertTrue(preview.compress(Bitmap.CompressFormat.PNG, 100, out)); }
                assertTrue(report.length() > 1000);
            }
            // Also verify Focus tab renders cleanly
            java.lang.reflect.Method showSlides = MainActivity.class.getDeclaredMethod("showSlides", int.class);
            showSlides.setAccessible(true);
            showSlides.invoke(activity, 1);
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idle();
            View focusRoot = activity.getWindow().getDecorView();
            focusRoot.measure(View.MeasureSpec.makeMeasureSpec(420, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY));
            focusRoot.layout(0, 0, 420, 900);
            Bitmap focusBmp = Bitmap.createBitmap(420, 900, Bitmap.Config.ARGB_8888);
            focusRoot.draw(new Canvas(focusBmp));
            File focusReport = new File(app, "build/reports/focus-preview.png");
            try (FileOutputStream out = new FileOutputStream(focusReport)) { assertTrue(focusBmp.compress(Bitmap.CompressFormat.PNG, 100, out)); }
            assertTrue(focusReport.length() > 1000);
        }
    }

    @Test public void semester3CatalogIncludesJavaAndAllSyllabi() {
        Prefs.get(c).edit()
                .putString("study_university", "vtu")
                .putString("study_stream", "AIML")
                .putString("study_scheme", "2025")
                .putInt("study_semester", 3)
                .commit();
        JSONArray subjects = BundledCatalog.subjects(c);
        assertEquals(8, subjects.length());
        assertEquals(81, BundledCatalog.fileCount(c));
        int javaMaterials = 0;
        for (int i = 0; i < subjects.length(); i++) {
            JSONObject subject = subjects.optJSONObject(i);
            if ("1BCS302".equals(subject.optString("code"))) {
                javaMaterials = subject.optJSONArray("materials").length();
            }
        }
        assertEquals(22, javaMaterials);
    }

    @Test public void semester3CreditDefaultsAndJavaStarterCardsAreAccurate() throws Exception {
        assertEquals(4.0, GpaCalculator.defaultCreditsFor("1BCS301", "Maths III"), 0.001);
        assertEquals(4.0, GpaCalculator.defaultCreditsFor("1BCS302", "OOP with Java"), 0.001);
        assertEquals(4.0, GpaCalculator.defaultCreditsFor("1BCS303", "DD&CO"), 0.001);
        assertEquals(3.0, GpaCalculator.defaultCreditsFor("1BCS304", "Operating Systems"), 0.001);
        assertEquals(3.0, GpaCalculator.defaultCreditsFor("1BCS305", "Data Structures"), 0.001);
        assertEquals(1.0, GpaCalculator.defaultCreditsFor("1BCSL306", "DSA Lab"), 0.001);
        assertEquals(1.0, GpaCalculator.defaultCreditsFor("1BCSL307A", "Git Lab"), 0.001);
        assertEquals(1.0, GpaCalculator.defaultCreditsFor("1BCP308", "Community Project"), 0.001);

        JSONArray existing = new JSONArray().put(new JSONObject()
                .put("id", "custom-1")
                .put("question", "Custom card")
                .put("answer", "Custom answer"));
        WorkspaceData.save(c, "cards", existing);
        assertEquals(12, StarterFlashcards.pendingJavaCount(c));
        assertEquals(12, StarterFlashcards.installJavaStarterDeck(c));
        assertEquals(0, StarterFlashcards.pendingJavaCount(c));
        assertEquals(0, StarterFlashcards.installJavaStarterDeck(c));
        assertEquals(13, WorkspaceData.read(c, "cards").length());
    }

    @Test public void studyAlarmsScheduleSkipHolidaysToggleAndBackup() throws Exception {
        java.time.ZonedDateTime base = LocalDate.now().atTime(6, 0).atZone(java.time.ZoneId.systemDefault());
        LocalDate tomorrow = base.toLocalDate().plusDays(1);
        WorkspaceData.save(c, "holidays", new JSONArray().put(new JSONObject()
                .put("name", "Exam holiday")
                .put("start", tomorrow.toString())
                .put("end", tomorrow.toString())));

        assertTrue(StudyAlarms.save(c, "daily-holiday-skip", 5, 30, "Morning Java", 0b1111111, true, true, true));
        JSONObject savedDaily = StudyAlarms.list(c).get(0);
        java.time.ZonedDateTime trigger = StudyAlarms.nextTriggerTime(c, savedDaily, base);
        assertNotNull(trigger);
        assertTrue(trigger.toLocalDate().isAfter(tomorrow));
        assertFalse(WorkspaceData.holiday(c, trigger.toLocalDate()));

        assertTrue(StudyAlarms.save(c, "one-shot", 23, 55, "Night revision", 0, true, false, false));
        assertEquals(2, StudyAlarms.list(c).size());
        StudyAlarms.markFired(c, "one-shot");
        boolean oneShotStillEnabled = false;
        for (JSONObject item : StudyAlarms.list(c)) {
            if ("one-shot".equals(item.optString("id"))) oneShotStillEnabled = item.optBoolean("enabled");
        }
        assertFalse(oneShotStillEnabled);

        assertFalse(StudyAlarms.toggleNext(c));
        assertNull(StudyAlarms.nextScheduled(c, base));
        assertTrue(StudyAlarms.toggleNext(c));
        assertNotNull(StudyAlarms.nextScheduled(c, base));

        StudyAlarmsWidget.updateAll(c);
        java.io.ByteArrayOutputStream exported = new java.io.ByteArrayOutputStream();
        WorkspaceBackup.export(c, exported);
        Prefs.get(c).edit().remove(StudyAlarms.KEY).commit();
        assertEquals(0, StudyAlarms.list(c).size());
        WorkspaceBackup.restore(c, new java.io.ByteArrayInputStream(exported.toByteArray()));
        assertEquals(2, StudyAlarms.list(c).size());
    }

    @Test public void reliabilityChecksAdminComponentAndMiniBrowserHttpsValidation() {
        assertEquals(SemestraDeviceAdminReceiver.class.getName(),
                AlarmReliability.adminComponent(c).getClassName());
        assertEquals(4, AlarmReliability.totalCoreChecks());
        assertFalse(AlarmReliability.oemGuidance().trim().isEmpty());
        assertFalse(AlarmReliability.summaryLine(c).trim().isEmpty());

        assertTrue(MiniBrowserActivity.isHttpsUrl("https://aitm.edu.in/student/attendance"));
        assertFalse(MiniBrowserActivity.isHttpsUrl("http://aitm.edu.in/student/attendance"));
        assertFalse(MiniBrowserActivity.isHttpsUrl("javascript:alert(1)"));
        assertFalse(MiniBrowserActivity.isHttpsUrl("file:///etc/passwd"));
        assertTrue(MiniBrowserActivity.isSameHttpsHost(
                "https://portal.college.edu/login",
                "https://portal.college.edu/dashboard/attendance"));
        assertFalse(MiniBrowserActivity.isSameHttpsHost(
                "https://portal.college.edu/login",
                "https://other.example/login"));
    }

    @Test public void semester3VtuExamsImportOnceWithoutDuplication() throws Exception {
        AcademicExams.ensureImported(c);
        JSONArray tasks = WorkspaceData.tasks(c);
        assertEquals(5, tasks.length());
        assertEquals("2027-01-18", tasks.getJSONObject(0).getString("due"));
        assertEquals("2027-02-03", tasks.getJSONObject(4).getString("due"));
        assertEquals("Exam", tasks.getJSONObject(1).getString("kind"));
        AcademicExams.ensureImported(c);
        assertEquals(5, WorkspaceData.tasks(c).length());
    }

    @Test public void quickHoursAlarmComputesExactFutureTimeAndRejectsOutOfRange() {
        java.time.ZonedDateTime base = LocalDate.of(2026, 12, 6).atTime(19, 44).atZone(java.time.ZoneId.systemDefault());
        java.time.ZonedDateTime sixHours = StudyAlarms.targetTimeAfterHours(base, 6.0);
        assertNotNull(sixHours);
        assertEquals(1, sixHours.getHour());
        assertEquals(44, sixHours.getMinute());
        assertNull(StudyAlarms.targetTimeAfterHours(base, 0));
        assertNull(StudyAlarms.targetTimeAfterHours(base, 25));
        assertTrue(StudyAlarms.saveAfterHours(c, 6.0, ""));
        assertEquals(1, StudyAlarms.list(c).size());
        assertEquals("Quick alarm (+6h)", StudyAlarms.list(c).get(0).optString("label"));
    }

    @Test public void studyRoutineTargetsWeeklyRateMarkAllDoneAndWidgetWork() throws Exception {
        LocalDate today = LocalDate.now();
        assertEquals(4, DisciplineHabits.missingStarterCount(c));
        assertTrue(DisciplineHabits.saveHabit(c, "", "Java coding practice", "Study", 45));
        assertTrue(DisciplineHabits.saveHabit(c, "", "Revise OS notes", "Evening", 0));
        assertEquals(4, DisciplineHabits.missingStarterCount(c));
        assertEquals(45, DisciplineHabits.all(c).getJSONObject(0).getInt("targetMinutes"));
        assertEquals(0, DisciplineHabits.weeklyRatePercent(c, today));

        assertEquals(2, DisciplineHabits.markAllDone(c, today));
        assertEquals(0, DisciplineHabits.markAllDone(c, today));
        assertEquals(2, DisciplineHabits.doneTodayCount(c, today));
        assertTrue(DisciplineHabits.weeklyRatePercent(c, today) > 0);

        String firstId = DisciplineHabits.all(c).getJSONObject(0).getString("id");
        StudyRoutineWidget widget = new StudyRoutineWidget();
        widget.onReceive(c, new android.content.Intent(c, StudyRoutineWidget.class)
                .setAction(StudyRoutineWidget.ACTION_TOGGLE_HABIT)
                .putExtra(StudyRoutineWidget.EXTRA_HABIT_ID, firstId));
        assertEquals(1, DisciplineHabits.doneTodayCount(c, today));
        StudyRoutineWidget.updateAll(c);
    }

    @Test public void attendancePortalDefaultParsingMergePreviousAnd75PercentMath() throws Exception {
        assertEquals("https://attendancex.expo.app/auth", AttendancePortal.portalUrl(c));
        assertEquals(7, AttendancePortal.safeBunkBuffer(50, 59));
        assertEquals(0, AttendancePortal.safeBunkBuffer(22, 29));
        assertEquals(0, AttendancePortal.classesNeededFor75(22, 29));
        assertEquals(3, AttendancePortal.classesNeededFor75(0, 1));

        String homeText = "USN 2AB25CI008\nGood evening, ABUBACKER\nAttendance\n85%\n50 of 59 classes\n"
                + "25 classes in a row\n9 of 9 this week\nPresent\n50\nclasses attended\n"
                + "Absent\n9\nclasses missed\nOD and leave\n0\n0 on duty, 0 leave\n"
                + "Recent classes\nDigital Design and Computer Organization\n1BCS303, Tue 8 Dec\nPresent\n";
        assertTrue(AttendancePortal.parseAndSaveText(c, homeText, "https://attendancex.expo.app/"));

        String subjectsText = "8 subjects\n"
                + "—\nCommunity Project\n1BCP308\nno classes yet\n"
                + "0%\nObject Oriented Programming with Java\n1BCS302\n0 of 1 classes\n"
                + "76%\nDigital Design and Computer Organization\n1BCS303\n22 of 29 classes\n"
                + "100%\nOperating Systems\n1BCS304\n9 of 9 classes\n";
        assertTrue(AttendancePortal.parseAndSaveText(c, subjectsText, "https://attendancex.expo.app/"));

        JSONObject snap = AttendancePortal.snapshot(c);
        assertEquals(85, snap.getInt("overallPercent"));
        assertEquals(50, snap.getInt("attended"));
        assertEquals(59, snap.getInt("total"));
        assertEquals(4, snap.getJSONArray("subjects").length());
        assertEquals(1, snap.getJSONArray("recentClasses").length());

        // Refreshing with updated overall counts preserves previous snapshot
        String updatedHome = "Attendance\n86%\n51 of 59 classes\nPresent\n51\nclasses attended\n";
        assertTrue(AttendancePortal.parseAndSaveText(c, updatedHome, "https://attendancex.expo.app/"));
        JSONObject updated = AttendancePortal.snapshot(c);
        assertEquals(86, updated.getInt("overallPercent"));
        assertEquals(4, updated.getJSONArray("subjects").length());
        assertEquals(85, updated.getJSONObject("previous").getInt("overallPercent"));
        assertEquals(50, updated.getJSONObject("previous").getInt("attended"));
    }

    @Test public void attendanceAutoSyncSchedulesAfterLastClassAndFallsBackOnHolidays() {
        assertTrue(AttendancePortal.isAutoSyncEnabled(c));
        // Monday 2026-12-07: last class ends 16:45 (1005) -> sync at 17:00 (1020)
        assertEquals(17 * 60, AttendanceSyncScheduler.syncMinuteForDate(c, LocalDate.of(2026, 12, 7)));
        // Wednesday 2026-12-09: last class ends 12:55 (775) -> sync at 13:10 (790)
        assertEquals(13 * 60 + 10, AttendanceSyncScheduler.syncMinuteForDate(c, LocalDate.of(2026, 12, 9)));
        // Friday 2026-12-11 (AcademicHolidays Friday holiday): no classes -> fallback 17:15
        assertEquals(17 * 60 + 15, AttendanceSyncScheduler.syncMinuteForDate(c, LocalDate.of(2026, 12, 11)));

        java.time.ZonedDateTime morning = LocalDate.of(2026, 12, 9).atTime(9, 0).atZone(java.time.ZoneId.systemDefault());
        java.time.ZonedDateTime next = AttendanceSyncScheduler.nextSyncTime(c, morning);
        assertNotNull(next);
        assertEquals(13, next.getHour());
        assertEquals(10, next.getMinute());

        AttendancePortal.setAutoSyncEnabled(c, false);
        assertFalse(AttendancePortal.isAutoSyncEnabled(c));
        assertTrue(AttendanceSyncScheduler.nextSummary(c).contains("Paused"));
    }

    @Test public void classesWidgetHintHidesWhenAddedOrDismissed() {
        assertTrue(MainActivity.shouldShowClassesWidgetHint(c));
        org.robolectric.Shadows.shadowOf(android.appwidget.AppWidgetManager.getInstance(c))
                .createWidget(TodayClassesWidget.class, R.layout.widget_today_classes);
        assertFalse(MainActivity.shouldShowClassesWidgetHint(c));

        Prefs.get(c).edit().putBoolean("hide_classes_widget_hint_v1", true).apply();
        assertFalse(MainActivity.shouldShowClassesWidgetHint(c));
    }

    @Test public void resultsPortalParsesAitmTablesAndDoesNotAutoSyncOnOpen() throws Exception {
        assertEquals("https://results.aitm.edu.in/", ResultsPortal.portalUrl(c));
        assertFalse(ResultSyncService.isSyncing());

        String bodyText = "Student\n3.52\nCGPA\n3\nBacklogs\n28\nCredits Earned\n14\nSubjects Cleared\n3\nSubjects Failed\n3.95\nBest SGPA\n"
                + "Active Backlogs\n1BMATS201\nNumerical Methods\nSem 2 · Attempt 1\n"
                + "Semester Results\nSemester 2\n9 subj · 8 cleared · 1 failed\n3.95\nSGPA\n"
                + "Semester 1\n8 subj · 6 cleared · 2 failed\n2.95\nSGPA\n";
        JSONArray tables = new JSONArray()
                .put(new JSONArray()
                        .put(new JSONArray(new String[]{"Code", "Subject", "Int", "Ext", "Total", "Grade", "GP", "Result", "Session"}))
                        .put(new JSONArray(new String[]{"1BEIT205", "Programming in C", "33", "18", "51", "C", "5.00", "Pass", "Summer/Makeup 26"})))
                .put(new JSONArray()
                        .put(new JSONArray(new String[]{"1BAIA103", "Introduction to AI", "28", "18", "46", "P", "4.00", "Pass", "Dec 25/Jan 26"})));
        String payload = new JSONObject().put("bodyText", bodyText).put("tables", tables).toString();

        assertTrue(ResultsPortal.parseAndSavePayload(c, payload, "https://results.aitm.edu.in/portal"));
        JSONObject snap = ResultsPortal.snapshot(c);
        assertEquals(3.52, snap.getDouble("cgpa"), 0.001);
        assertEquals(3, snap.getInt("backlogs"));
        assertEquals(28.0, snap.getDouble("creditsEarned"), 0.001);
        assertEquals(3.95, snap.getDouble("bestSgpa"), 0.001);
        assertEquals(1, snap.getJSONArray("activeBacklogs").length());
        assertEquals(2, snap.getJSONArray("semesters").length());
        assertEquals("1BEIT205", snap.getJSONArray("semesters").getJSONObject(0).getJSONArray("subjects").getJSONObject(0).getString("code"));

        // Updated CGPA saves previous snapshot
        String payload2 = new JSONObject()
                .put("bodyText", "4.10\nCGPA\n2\nBacklogs\nSemester Results\nSemester 2\n9 subj\n4.10\nSGPA\n")
                .put("tables", new JSONArray())
                .toString();
        assertTrue(ResultsPortal.parseAndSavePayload(c, payload2, "https://results.aitm.edu.in/portal"));
        JSONObject updated = ResultsPortal.snapshot(c);
        assertEquals(4.10, updated.getDouble("cgpa"), 0.001);
        assertEquals(3.52, updated.getJSONObject("previous").getDouble("cgpa"), 0.001);

        assertTrue(ResultsPortal.isEnabled(c));
        ResultsPortal.setEnabled(c, false);
        assertFalse(ResultsPortal.isEnabled(c));
    }

    @Test public void youtubeProductiveChannelGuardAndEasyVsStrictFocusMode() {
        assertFalse(YouTubeChannelGuard.isProductiveOnlyEnabled(c));
        YouTubeChannelGuard.setProductiveOnlyEnabled(c, true);
        assertTrue(YouTubeChannelGuard.isProductiveOnlyEnabled(c));

        assertTrue(YouTubeChannelGuard.addChannel(c, "@AITMBhatkal"));
        assertTrue(YouTubeChannelGuard.isChannelAllowed("Binary Search Trees - Abdul Bari", YouTubeChannelGuard.allowedChannels(c)));
        assertTrue(YouTubeChannelGuard.isChannelAllowed("AITM Bhatkal Java Lab", YouTubeChannelGuard.allowedChannels(c)));
        assertFalse(YouTubeChannelGuard.isChannelAllowed("Funny Gaming Highlights", YouTubeChannelGuard.allowedChannels(c)));
        YouTubeChannelGuard.removeChannel(c, "@AITMBhatkal");
        assertFalse(YouTubeChannelGuard.isChannelAllowed("AITM Bhatkal Java Lab", YouTubeChannelGuard.allowedChannels(c)));
        assertTrue(Prefs.isYoutube("com.google.android.youtube"));
        assertTrue(Prefs.isYoutube("app.revanced.android.youtube"));
        assertTrue(Prefs.isYoutube("app.rvx.android.youtube"));
        assertTrue(YouTubeChannelGuard.addBlockedChannel(c, "Gaming Channel"));
        assertTrue(YouTubeChannelGuard.isChannelBlocked("Gaming Channel Stream", YouTubeChannelGuard.blockedChannels(c)));
        YouTubeChannelGuard.clearBlockedChannels(c);
        assertFalse(YouTubeChannelGuard.isChannelBlocked("Gaming Channel Stream", YouTubeChannelGuard.blockedChannels(c)));

        // Easy mode allows pause and stop
        Prefs.get(c).edit().putBoolean("strict", false).commit();
        FocusEngine.start(c, "timer", 25, 5);
        assertFalse(FocusEngine.strictSession(c));
        FocusEngine.togglePause(c);
        assertTrue(FocusEngine.isPaused(c));
        FocusEngine.stop(c);
        assertEquals("idle", FocusEngine.mode(c));

        // Strict mode locks pause and stop
        Prefs.get(c).edit().putBoolean("strict", true).commit();
        FocusEngine.start(c, "timer", 25, 5);
        assertTrue(FocusEngine.strictSession(c));
        FocusEngine.togglePause(c);
        assertFalse(FocusEngine.isPaused(c));
        FocusEngine.stop(c);
        assertEquals("timer", FocusEngine.mode(c));
        Prefs.get(c).edit().clear().commit();
    }

    @Test public void fridaySundayHolidaySwapUsesSundayTimetableOnFriday() {
        Prefs.get(c).edit()
                .putString("study_university", "vtu")
                .putString("study_stream", "AIML")
                .putString("study_scheme", "2025")
                .putInt("study_semester", 3)
                .commit();
        AcademicHolidays.ensureImported(c);

        // With Sunday holiday mode active: Friday 2026-12-11 is working (Sunday timetable), Sunday 2026-12-13 is holiday
        AcademicHolidays.setWeeklyHolidaySwapActive(c, true);
        LocalDate friday = LocalDate.of(2026, 12, 11);
        LocalDate sunday = LocalDate.of(2026, 12, 13);
        LocalDate christmas = LocalDate.of(2026, 12, 25);
        assertFalse(WorkspaceData.holiday(c, friday));
        assertTrue(EngineeringPlanner.today(c, friday).length() > 0);
        assertEquals(7, AcademicHolidays.effectiveTimetableDay(c, friday));
        assertTrue(WorkspaceData.holiday(c, sunday));
        assertEquals("Sunday holiday", WorkspaceData.holidayName(c, sunday));
        assertEquals(0, EngineeringPlanner.today(c, sunday).length());
        assertTrue(WorkspaceData.holiday(c, christmas));

        // Switching back restores normal Friday holiday and Sunday classes
        AcademicHolidays.setWeeklyHolidaySwapActive(c, false);
        assertTrue(WorkspaceData.holiday(c, friday));
        assertEquals(0, EngineeringPlanner.today(c, friday).length());
        assertFalse(WorkspaceData.holiday(c, sunday));
        assertTrue(EngineeringPlanner.today(c, sunday).length() > 0);
        Prefs.get(c).edit().clear().commit();
    }

    @Test public void focusModeLocksAccessibilityAndUninstallSettings() {
        assertTrue(GuardService.isProtectedSettingsPackage("com.android.settings"));
        assertTrue(GuardService.isProtectedSettingsPackage("com.google.android.packageinstaller"));
        assertFalse(GuardService.isProtectedSettingsPackage("com.google.android.youtube"));

        assertTrue(GuardService.isLockedSettingsText("Accessibility Installed services Semestra study shield"));
        assertTrue(GuardService.isLockedSettingsText("App info Semestra Uninstall Force stop"));
        assertTrue(GuardService.isLockedSettingsText("Device admin apps Deactivate Semestra"));
        assertFalse(GuardService.isLockedSettingsText("Wi-Fi & network Internet SIM cards"));
        assertFalse(GuardService.isLockedSettingsText("Display & brightness Dark theme"));
    }

    @Test public void attendanceDetailPageOverridesStaleSubjectSummaryPercent() throws Exception {
        String listText = "77%\nDigital Design & Computer Organization\n1BCS303\n27 of 35 classes\n"
                + "80%\nOperating Systems\n1BCS304\n24 of 30 classes\n";
        assertTrue(AttendancePortal.parseAndSaveText(c, listText, "https://attendancex.expo.app/subjects"));

        String detailText = "1BCS303\nDigital Design & Computer Organization\nOverview\nSELECT PERIOD\n"
                + "Attendance\n100%\n35 of 35 classes\nPresent\n35\nclasses attended\nAbsent\n0\nclasses missed\n";
        assertTrue(AttendancePortal.parseAndSaveText(c, detailText, "https://attendancex.expo.app/subject/1BCS303"));

        JSONObject snap = AttendancePortal.snapshot(c);
        JSONObject ddco = snap.getJSONArray("subjects").getJSONObject(0);
        assertEquals("1BCS303", ddco.getString("code"));
        assertEquals(100, ddco.getInt("percent"));
        assertEquals(35, ddco.getInt("attended"));
        assertEquals(35, ddco.getInt("total"));
        assertEquals(59, snap.getInt("attended"));
        assertEquals(65, snap.getInt("total"));
        assertEquals(91, snap.getInt("overallPercent"));
        Prefs.get(c).edit().clear().commit();
    }

    @Test public void moduleProgressSem3CoreDeckAndSeeTargetWork() {
        assertEquals(0, ModuleProgress.completedCount(c, "1BCS302"));
        assertTrue(ModuleProgress.toggle(c, "1BCS302", 1));
        assertTrue(ModuleProgress.toggle(c, "1BCS302", 3));
        assertEquals(2, ModuleProgress.completedCount(c, "1BCS302"));
        assertTrue(ModuleProgress.isDone(c, "1BCS302", 1));
        assertFalse(ModuleProgress.isDone(c, "1BCS302", 2));

        assertEquals(12, StarterFlashcards.pendingSem3CoreCount(c));
        assertEquals(12, StarterFlashcards.installSem3CoreDeck(c));
        assertEquals(0, StarterFlashcards.pendingSem3CoreCount(c));

        String seeSummary = GpaCalculator.seeTargetSummary(45);
        assertTrue(seeSummary.contains("CIE: 45/50"));
        assertTrue(seeSummary.contains("O (10): 90/100 in SEE"));
        Prefs.get(c).edit().clear().commit();
    }

    @Test public void alarmSettingsBuiltInTonesAndPerAlarmRingtoneWork() {
        assertEquals(AlarmSettings.TONE_BUILTIN_SIREN, AlarmSettings.ringtoneUri(c));
        assertEquals(100, AlarmSettings.volumePercent(c));
        assertTrue(AlarmSettings.forceVolumeBoost(c));
        assertEquals(5, AlarmSettings.ringDurationMinutes(c));
        assertTrue(AlarmSettings.autoSnoozeEnabled(c));
        assertEquals(5, AlarmSettings.snoozeMinutes(c));
        assertEquals(5, AlarmSettings.maxAutoSnoozes(c));
        assertEquals(AlarmSettings.CHALLENGE_MATH, AlarmSettings.wakeChallenge(c));
        assertEquals(AlarmSettings.VOL_BTN_SNOOZE, AlarmSettings.volumeButtonAction(c));

        AlarmSettings.setVolumePercent(c, 5);
        assertEquals(20, AlarmSettings.volumePercent(c));
        AlarmSettings.setRingDurationMinutes(c, 10);
        assertEquals(10, AlarmSettings.ringDurationMinutes(c));
        AlarmSettings.setRingDurationMinutes(c, 0);
        assertEquals(0, AlarmSettings.ringDurationMinutes(c));
        AlarmSettings.setSnoozeMinutes(c, 10);
        assertEquals(10, AlarmSettings.snoozeMinutes(c));
        AlarmSettings.setMaxAutoSnoozes(c, 0);
        assertEquals(0, AlarmSettings.maxAutoSnoozes(c));
        AlarmSettings.setWakeChallenge(c, AlarmSettings.CHALLENGE_MATH);
        assertEquals(AlarmSettings.CHALLENGE_MATH, AlarmSettings.wakeChallenge(c));
        AlarmSettings.setVolumeButtonAction(c, AlarmSettings.VOL_BTN_IGNORE);
        assertEquals(AlarmSettings.VOL_BTN_IGNORE, AlarmSettings.volumeButtonAction(c));

        android.net.Uri siren = AlarmSettings.ensureBuiltInToneFile(c, AlarmSettings.TONE_BUILTIN_SIREN);
        android.net.Uri radar = AlarmSettings.ensureBuiltInToneFile(c, AlarmSettings.TONE_BUILTIN_RADAR);
        assertNotNull(siren);
        assertNotNull(radar);
        assertTrue(new java.io.File(siren.getPath()).length() > 1024);
        assertTrue(new java.io.File(radar.getPath()).length() > 1024);

        AlarmSettings.setRingtone(c, AlarmSettings.TONE_BUILTIN_RADAR, "Urgent Radar (Built-in)");
        assertEquals(AlarmSettings.TONE_BUILTIN_RADAR, AlarmSettings.resolveEffectiveUri(c, ""));
        assertEquals("content://media/external/audio/media/99",
                AlarmSettings.resolveEffectiveUri(c, "content://media/external/audio/media/99"));

        assertTrue(StudyAlarms.save(c, "custom-tone", 6, 15, "OS Viva", 0b0011111, true, false, true,
                "builtin:siren", "High-Alert Siren (Built-in)"));
        JSONObject saved = StudyAlarms.list(c).get(0);
        assertEquals("builtin:siren", saved.optString("ringtoneUri"));
        assertEquals("High-Alert Siren (Built-in)", saved.optString("ringtoneTitle"));
        Prefs.get(c).edit().clear().commit();
    }

    @Test public void flashcardThreeTierRatingUpdatesIntervalsCleanly() throws Exception {
        JSONObject card = new JSONObject().put("id", "fc-1").put("subject", "OS")
                .put("question", "What is a semaphore?").put("answer", "Synchronization primitive")
                .put("due", LocalDate.now().toString()).put("interval", 0).put("reviews", 0);
        WorkspaceData.save(c, "cards", new JSONArray().put(card));

        WorkspaceData.rateCard(c, card, 2); // Easy: min 4 days
        assertEquals(4, WorkspaceData.read(c, "cards").getJSONObject(0).getInt("interval"));
        WorkspaceData.rateCard(c, card, 1); // Good: 4 * 2 = 8 days
        assertEquals(8, WorkspaceData.read(c, "cards").getJSONObject(0).getInt("interval"));
        WorkspaceData.rateCard(c, card, 0); // Again: reset to 0
        assertEquals(0, WorkspaceData.read(c, "cards").getJSONObject(0).getInt("interval"));
        Prefs.get(c).edit().clear().commit();
    }

    @Test public void focusSoundscapesGenerateWavFilesAndPersistSelection() {
        assertEquals(FocusSoundscapes.SOUND_NONE, FocusSoundscapes.selected(c));
        assertEquals(55, FocusSoundscapes.volumePercent(c));
        FocusSoundscapes.setSelected(c, FocusSoundscapes.SOUND_BROWN);
        assertEquals(FocusSoundscapes.SOUND_BROWN, FocusSoundscapes.selected(c));
        FocusSoundscapes.setVolumePercent(c, 80);
        assertEquals(80, FocusSoundscapes.volumePercent(c));

        android.net.Uri brown = FocusSoundscapes.ensureSoundFile(c, FocusSoundscapes.SOUND_BROWN);
        android.net.Uri rain = FocusSoundscapes.ensureSoundFile(c, FocusSoundscapes.SOUND_RAIN);
        android.net.Uri gamma = FocusSoundscapes.ensureSoundFile(c, FocusSoundscapes.SOUND_GAMMA);
        assertNotNull(brown);
        assertNotNull(rain);
        assertNotNull(gamma);
        assertTrue(new java.io.File(brown.getPath()).length() > 4096);
        assertTrue(new java.io.File(rain.getPath()).length() > 4096);
        assertTrue(new java.io.File(gamma.getPath()).length() > 4096);
        Prefs.get(c).edit().clear().commit();
    }

    @Test public void strictAlarmPuzzlePhotoMatcherAndCountdownWork() {
        int[] ref = new int[256];
        int[] same = new int[256];
        int[] similar = new int[256];
        int[] different = new int[256];
        int[] flatWall = new int[256];
        for (int i = 0; i < 256; i++) {
            int x = i % 16;
            int y = i / 16;
            int r = ((x / 4 + y / 4) % 2 == 0) ? 200 : 45;
            int g = (x * 14) % 256;
            int b = (y * 14) % 256;
            ref[i] = android.graphics.Color.rgb(r, g, b);
            same[i] = ref[i];
            similar[i] = android.graphics.Color.rgb(Math.min(255, r + 12), Math.min(255, g + 8), Math.max(0, b - 8));
            different[i] = android.graphics.Color.rgb(255 - r, 255 - g, 255 - b);
            flatWall[i] = android.graphics.Color.rgb(180, 175, 165);
        }
        AlarmPhotoMatcher.MatchResult sameRes = AlarmPhotoMatcher.compare(ref, same, 16);
        AlarmPhotoMatcher.MatchResult simRes = AlarmPhotoMatcher.compare(ref, similar, 16);
        AlarmPhotoMatcher.MatchResult diffRes = AlarmPhotoMatcher.compare(ref, different, 16);
        AlarmPhotoMatcher.MatchResult flatRes = AlarmPhotoMatcher.compare(ref, flatWall, 16);
        assertTrue(sameRes.passed);
        assertEquals(100, sameRes.score);
        assertTrue(simRes.passed);
        assertFalse(diffRes.passed);
        assertFalse(flatRes.passed);

        assertTrue(AlarmSettings.wakeCheckEnabled(c));
        AlarmSettings.setWakeCheckEnabled(c, false);
        assertFalse(AlarmSettings.wakeCheckEnabled(c));
        assertEquals("Photo match", AlarmSettings.challengeLabel(AlarmSettings.CHALLENGE_PHOTO));
        assertEquals("Shake 20×", AlarmSettings.challengeLabel(AlarmSettings.CHALLENGE_SHAKE));
        assertEquals("Type phrase", AlarmSettings.challengeLabel(AlarmSettings.CHALLENGE_TYPE));
        assertTrue(AlarmSettings.formatCountdown(System.currentTimeMillis() + 3_900_000L).startsWith("Rings in 1h"));

        assertTrue(StudyAlarms.save(c, "strict-1", 5, 45, "Wake up for lab", 0b0011111, true, false, true,
                "builtin:siren", "High-Alert Siren (Built-in)", true, AlarmSettings.CHALLENGE_PHOTO));
        JSONObject a = StudyAlarms.list(c).get(0);
        assertTrue(a.optBoolean("strict", false));
        assertEquals(AlarmSettings.CHALLENGE_PHOTO, a.optString("puzzle"));
        Prefs.get(c).edit().clear().commit();
    }

    @Test public void supabaseClientConfigUrlAndSnapshotPayloadWork() {
        assertEquals(SupabaseClient.DEFAULT_URL, SupabaseClient.projectUrl(c));
        assertTrue(SupabaseClient.isConfigured(c));
        assertFalse(SupabaseClient.isSignedIn(c));
        assertEquals("https://mhoevzdipytoclepbiss.supabase.co",
                SupabaseClient.normalizeUrl("  https://mhoevzdipytoclepbiss.supabase.co///  "));
        assertEquals("java_module_1_notes.pdf",
                SupabaseClient.safeStorageName("Java Module 1 Notes.PDF"));

        SupabaseClient.setProjectConfig(c, "https://mhoevzdipytoclepbiss.supabase.co/", "anon-test-key");
        assertTrue(SupabaseClient.isConfigured(c));
        assertEquals("anon-test-key", SupabaseClient.anonKey(c));

        JSONObject snap = SupabaseClient.buildSnapshotPayload(c);
        assertTrue(snap.has("tasks_json"));
        assertTrue(snap.has("cards_json"));
        assertTrue(snap.has("alarms_json"));
        assertTrue(snap.has("habits_json"));
        assertTrue(snap.has("gpa_subjects_json"));
        assertTrue(snap.has("attendance_json"));
        assertTrue(snap.has("results_json"));
        assertTrue(snap.has("focus_stats_json"));
        assertTrue(snap.has("profile_prefs_json"));

        JSONObject lb = SupabaseClient.buildLeaderboardPayload(c);
        assertTrue(lb.has("focus_today"));
        assertTrue(lb.has("focus_week"));
        assertTrue(lb.has("readiness_score"));
        assertTrue(lb.has("attendance_pct"));
        assertTrue(lb.has("sgpa"));
        assertTrue(lb.optBoolean("share_enabled", false));

        SupabaseClient.savePendingRegistrationProfile(c, "Abubacker Siddik", "9876543210",
                "2ab25ci008", "AITM", "AIML", 3, "b", true);
        JSONObject pending = SupabaseClient.pendingRegistrationProfile(c);
        assertNotNull(pending);
        assertEquals("2AB25CI008", pending.optString("usn"));
        assertEquals("B", pending.optString("section"));
        assertEquals("9876543210", pending.optString("phone"));
        Prefs.get(c).edit().clear().commit();
    }

    @Test public void portalCredentialsDeriveResultsAndAttendanceAutoLoginCleanly() {
        assertEquals("2ab25ci008", PortalCredentials.deriveResultsUsername("2AB25CI008"));
        assertEquals("AB008", PortalCredentials.deriveResultsPassword("Abubacker Siddik", "2AB25CI008"));
        assertEquals("2ab25ci008@anjuman.edu.in", PortalCredentials.deriveAttendanceEmail("2AB25CI008", ""));

        PortalCredentials.save(c, "Abubacker", "2AB25CI008", "AITM", "", "Aa@916233090");
        String resJs = PortalCredentials.buildAutoFillScript(c, MiniBrowserActivity.MODE_RESULTS);
        String attJs = PortalCredentials.buildAutoFillScript(c, MiniBrowserActivity.MODE_ATTENDANCE);
        assertTrue(resJs.contains("2ab25ci008"));
        assertTrue(resJs.contains("AB008"));
        assertTrue(attJs.contains("2ab25ci008@anjuman.edu.in"));
        Prefs.get(c).edit().clear().commit();
    }

    @Test public void documentStorageClientValidatesPdfHeaderAndSizes() {
        assertEquals(10L * 1024L * 1024L, DocumentStorageClient.MAX_PDF_BYTES);
        assertFalse(DocumentStorageClient.isAdmin(c));
        assertTrue(DocumentStorageClient.hasPdfMagicHeader(new byte[]{'%', 'P', 'D', 'F', '-', '1', '.', '7'}));
        assertFalse(DocumentStorageClient.hasPdfMagicHeader(new byte[]{'P', 'K', 3, 4, 0}));
        assertFalse(DocumentStorageClient.hasPdfMagicHeader(new byte[]{'%', 'P', 'D'}));
        assertEquals("2.00 MB", DocumentStorageClient.formatBytes(2L * 1024L * 1024L));
        assertEquals("512 KB", DocumentStorageClient.formatBytes(512L * 1024L));
    }

    @Test public void focusDailyHistoryMapRoundTripsWithCloudStats() throws Exception {
        String today = LocalDate.now().toString();
        Prefs.get(c).edit().putInt("focus_engine_daily_" + today, 45).commit();
        JSONObject payload = SupabaseClient.buildSnapshotPayload(c);
        JSONObject fs = payload.getJSONObject("focus_stats_json");
        JSONObject hist = fs.getJSONObject("history");
        assertEquals(45, hist.getInt(today));

        Prefs.get(c).edit().putInt("focus_engine_daily_" + today, 0).commit();
        FocusEngine.restoreCloudStats(c, fs);
        assertEquals(45, Prefs.get(c).getInt("focus_engine_daily_" + today, 0));
    }

    @Test public void todayTasksWidgetFiltersFutureAndIncludesDueTodayOrNoLimit() throws Exception {
        LocalDate today = LocalDate.now();
        WorkspaceData.putTask(c, new JSONObject().put("id", "t-late").put("title", "Late").put("due", today.minusDays(1).toString()).put("done", false));
        WorkspaceData.putTask(c, new JSONObject().put("id", "t-today").put("title", "Today").put("due", today.toString()).put("done", false));
        WorkspaceData.putTask(c, new JSONObject().put("id", "t-nolimit").put("title", "Personal").put("kind", "Personal").put("due", "").put("done", false));
        WorkspaceData.putTask(c, new JSONObject().put("id", "t-future").put("title", "Future").put("due", today.plusDays(2).toString()).put("done", false));

        List<JSONObject> visible = TodayTasksWidget.visibleTasks(c, today);
        assertEquals(3, visible.size());
    }

    @Test public void studyAlarmsSaveAndScheduleNextAlarm() {
        assertTrue(StudyAlarms.save(c, "", 6, 30, "Morning Java", 0, true, false, true));
        assertNotNull(StudyAlarms.nextScheduled(c, ZonedDateTime.now()));
        String id = StudyAlarms.list(c).get(0).optString("id");
        StudyAlarms.markFired(c, id);
        assertFalse(StudyAlarms.list(c).get(0).optBoolean("enabled", true));
    }

    @Test public void alarmAndHabitDeletesRecordTombstones() throws Exception {
        assertTrue(StudyAlarms.save(c, "alarm-del-1", 7, 0, "Wake", 0, true, false, true));
        StudyAlarms.delete(c, "alarm-del-1");
        assertTrue(Prefs.get(c).getString("sync_deleted_ids_v1", "[]").contains("alarm-del-1"));

        JSONArray h = new JSONArray().put(new JSONObject().put("id", "habit-del-1").put("title", "Read"));
        DisciplineHabits.save(c, h);
        DisciplineHabits.remove(c, "habit-del-1");
        assertTrue(Prefs.get(c).getString("sync_deleted_ids_v1", "[]").contains("habit-del-1"));
    }

    @Test public void mergeArraysByIdRespectsTombstonesAndPreservesLocalNoId() throws Exception {
        JSONArray cloud = new JSONArray()
                .put(new JSONObject().put("id", "keep").put("title", "Cloud Keep"))
                .put(new JSONObject().put("id", "dead").put("title", "Dead"))
                .put(new JSONObject().put("title", "NoId Shared"));
        JSONArray local = new JSONArray()
                .put(new JSONObject().put("id", "keep").put("title", "Local Keep"))
                .put(new JSONObject().put("id", "dead").put("title", "Dead"))
                .put(new JSONObject().put("title", "NoId Shared"))
                .put(new JSONObject().put("title", "NoId Local Only"));
        java.util.Set<String> dead = new java.util.HashSet<>(java.util.Collections.singletonList("dead"));
        JSONArray merged = SupabaseClient.mergeArraysById(local, cloud, dead);
        assertEquals(3, merged.length());
        assertEquals("Local Keep", merged.getJSONObject(0).getString("title"));
    }
}
