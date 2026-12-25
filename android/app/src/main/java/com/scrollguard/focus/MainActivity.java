package com.scrollguard.focus;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.DatePickerDialog;
import android.app.TimePickerDialog;
import android.Manifest;
import android.content.ComponentName;
import android.content.SharedPreferences;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.content.res.ColorStateList;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.NumberPicker;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.DateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.time.DayOfWeek;

/** Main slide-based UI for Semestra with local offline tools and Supabase cloud sync. */
public final class MainActivity extends Activity {
    private static final String[] APP_NAMES = {"Instagram", "YouTube", "Snapchat"};
    private static final String[] APP_KEYS = {"instagram", "youtube", "snapchat"};
    private static final String[] APP_PACKAGES = {Prefs.INSTAGRAM, Prefs.YOUTUBE, Prefs.SNAPCHAT};
    private static final int PAGE_STUDY = 0;
    private static final int PAGE_TODAY = 1;
    private static final int PAGE_TASKS = 2;
    private static final int PAGE_SETTINGS = 3;
    private static final int PAGE_BLOCKING = 4;
    private static final int PAGE_PLAN = 5;
    private static final int PAGE_AI = 6;
    private static final int PAGE_COUNTER = 7;
    private static final int PAGE_WORKSPACE = 8;
    private String workspaceScreen = "Planner";
    private static final int PAGE_COUNT = 4;
    private static final int PICK_STUDY_FILE = 601;
    private static final int PICK_TIMETABLE_FILE = 713;
    static final int PICK_SYSTEM_RINGTONE = 8451;
    static final int PICK_AUDIO_FILE = 8452;
    static final int PICK_REF_PHOTO = 8453;
    static final int PICK_CLOUD_UPLOAD = 8454;
    static final int PICK_TIGRIS_PDF = 8455;
    static final int PICK_CHAT_IMAGE = 8456;
    private java.util.function.BiConsumer<String, String> pendingRingtoneListener;
    private java.util.function.Consumer<android.graphics.Bitmap> pendingPhotoListener;
    private java.util.function.BiConsumer<Uri, String> pendingTigrisPdfListener;
    private java.util.function.BiConsumer<Uri, String> pendingChatImageListener;
    private static final int WIFI_PERMISSION = 614;
    private static final String[] STREAM_NAMES = {
            "Computer Science & Engineering", "Information Science & Engineering",
            "Artificial Intelligence & Machine Learning", "Artificial Intelligence & Data Science",
            "Electronics & Communication", "Electrical & Electronics",
            "Mechanical Engineering", "Civil Engineering", "Biotechnology", "Chemical Engineering"
    };
    private static final String[] STREAM_CODES = {"CSE", "ISE", "AIML", "AIDS", "ECE", "EEE", "ME", "CV", "BT", "CH"};

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final int ink = 0xff0f172a;
    private final int muted = 0xff64748b;
    private final int green = 0xffbceb78;
    private final int canvas = 0xfff4f6fb;
    private final int border = 0xffe2e8f0;
    private final int accent = 0xff4f46e5;
    private LinearLayout pageBody;
    private TextView title, pageCounter, focusTimer, focusStatus;
    private Button focusAction, focusBreakButton, focusTimerPause, pauseButton;
    private FocusRingView focusRing;
    private AlertDialog activeDocumentDialog;
    private AlertDialog activeSubjectDialog;
    private AlertDialog activeTimetableDialog;
    private int page = PAGE_TODAY;
    private boolean focusPage = false;
    private boolean academicEditMode = false;
    private String libraryCategory = "All";
    private String librarySearch = "";
    private String studySection = "Today";
    private String pendingFileCategory = "Notes";
    private String pendingFileSubject = "";
    private String aiDraft = "";
    String plannerFilter = "All";
    String plannerSearchQuery = "";
    String habitCueFilter = "All";
    int calendarDays = 7;
    boolean cardsDueOnly = true;
    String cardsSubjectFilter = "All";
    boolean cardsReverseMode = false;
    private float swipeStartX, swipeStartY;
    private final SharedPreferences.OnSharedPreferenceChangeListener guardConnection = (prefs,key) -> {
        if (("guard_connected_at".equals(key) || "guard_disconnected_at".equals(key))
                && !focusPage && prefs.getBoolean("entry_complete",false)) showSlides(page);
        if ("study_university".equals(key) || "study_state".equals(key)
                || "study_institution_name".equals(key) || "study_stream".equals(key)
                || "study_semester".equals(key) || "study_scheme".equals(key)
                || (key != null && key.startsWith("class_timetable_v1_"))) {
            TodayClassesWidget.updateAll(this);
            TodayTasksWidget.updateAll(this);
        }
        if (AttendancePortal.SYNC_STATUS_KEY.equals(key)
                || ResultsPortal.SYNC_STATUS_KEY.equals(key)
                || (!AttendanceSyncService.isSyncing() && !ResultSyncService.isSyncing()
                && key != null && (key.startsWith("official_attendance_snapshot_v1_")
                || key.startsWith("official_results_snapshot_v1_")))) {
            if (!focusPage && prefs.getBoolean("entry_complete", false)
                    && ((page == PAGE_WORKSPACE && ("Attendance".equals(workspaceScreen) || "Results".equals(workspaceScreen)))
                    || page == PAGE_STUDY)) {
                handler.post(() -> {
                    if (page == PAGE_WORKSPACE) refreshWorkspaceKeepingScroll();
                    else showSlides(page);
                });
            }
        }
    };

    @Override protected void onStart() {
        super.onStart();
        Prefs.get(this).registerOnSharedPreferenceChangeListener(guardConnection);
    }
    @Override protected void onStop() { Prefs.get(this).unregisterOnSharedPreferenceChangeListener(guardConnection); super.onStop(); }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (FocusEngine.activeFocus(MainActivity.this) || !"idle".equals(FocusEngine.mode(MainActivity.this))) {
                if (!focusPage) showFocusPage(); else refreshFocusPage();
                handler.postDelayed(this, 1000);
            } else if (focusPage) showSlides(PAGE_TODAY);
        }
    };

    private final Runnable liveCloudSyncTick = new Runnable() {
        @Override public void run() {
            if (Prefs.get(MainActivity.this).getBoolean("entry_complete", false) && SupabaseClient.isSignedIn(MainActivity.this)) {
                SupabaseClient.syncPullIfNewerSilent(MainActivity.this, () -> {
                    if (!isFinishing() && !isDestroyed()) {
                        if (page == PAGE_WORKSPACE) refreshWorkspaceKeepingScroll();
                        else if (!focusPage) showSlides(page);
                    }
                });
            }
            handler.postDelayed(this, 5000);
        }
    };

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        CommunityNotificationScheduler.schedule(this);
        FocusDnd.recover(this);
        DetectorRules.configure(this);
        AcademicExams.ensureImported(this);
        StudyAlarms.syncAll(this);
        AttendanceSyncScheduler.schedule(this);
        if (!Prefs.get(this).getBoolean("entry_complete", false)) showEntry();
        else if (!"idle".equals(FocusEngine.mode(this))) showFocusPage();
        else if (getIntent().getBooleanExtra("open_alarms", false)) openWorkspace("Alarms");
        else if (getIntent().getBooleanExtra("open_habits", false)) openWorkspace("Habits");
        else if (getIntent().getBooleanExtra("open_reliability", false)) openWorkspace("Alarm & reliability");
        else if (getIntent().getBooleanExtra("open_attendance_details", false)
                || getIntent().getBooleanExtra("open_attendance", false)) openWorkspace("Attendance");
        else if (getIntent().getBooleanExtra("open_results", false) && ResultsPortal.isEnabled(this)) openWorkspace("Results");
        else if (getIntent().getBooleanExtra("open_planner", false)) {
            openWorkspace("Planner");
            if (getIntent().getBooleanExtra("quick_add_task", false))
                handler.post(() -> new WorkspaceScreens(this).editTask(null, null, () -> openWorkspace("Planner")));
        }
        else if (getIntent().getBooleanExtra("engineering_today", false)) showSlides(PAGE_STUDY);
        else if (getIntent().getBooleanExtra("open_focus", false)) showSlides(PAGE_TODAY);
        else showSlides(PAGE_STUDY);
        maybeOpenCollegeSetup(getIntent());
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent); setIntent(intent);
        if (intent.getBooleanExtra("engineering_today", false) && "idle".equals(FocusEngine.mode(this))) {
            studySection = "Today"; showSlides(PAGE_STUDY);
        }
        else if (intent.getBooleanExtra("open_alarms", false) && "idle".equals(FocusEngine.mode(this))) openWorkspace("Alarms");
        else if (intent.getBooleanExtra("open_habits", false) && "idle".equals(FocusEngine.mode(this))) openWorkspace("Habits");
        else if (intent.getBooleanExtra("open_reliability", false) && "idle".equals(FocusEngine.mode(this))) openWorkspace("Alarm & reliability");
        else if ((intent.getBooleanExtra("open_attendance_details", false)
                || intent.getBooleanExtra("open_attendance", false)) && "idle".equals(FocusEngine.mode(this))) openWorkspace("Attendance");
        else if (intent.getBooleanExtra("open_results", false) && ResultsPortal.isEnabled(this) && "idle".equals(FocusEngine.mode(this))) openWorkspace("Results");
        else if (intent.getBooleanExtra("open_planner", false) && "idle".equals(FocusEngine.mode(this))) {
            openWorkspace("Planner");
            if (intent.getBooleanExtra("quick_add_task", false))
                handler.post(() -> new WorkspaceScreens(this).editTask(null, null, () -> openWorkspace("Planner")));
        }
        else if (intent.getBooleanExtra("open_focus", false) && "idle".equals(FocusEngine.mode(this))) showSlides(PAGE_TODAY);
        maybeOpenCollegeSetup(intent);
    }

    @Override public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == EngineeringReminderAlarm.PERMISSION_REQUEST) {
            EngineeringReminderAlarm.schedule(this);
            if (page == PAGE_STUDY && !focusPage) showSlides(PAGE_STUDY);
        }
        if (requestCode == WIFI_PERMISSION && page == PAGE_WORKSPACE && "Schedules".equals(workspaceScreen)) openWorkspace("Schedules");
        if (requestCode == PICK_AUDIO_FILE && grantResults.length > 0
                && grantResults[0] == PackageManager.PERMISSION_GRANTED && pendingRingtoneListener != null) {
            showBuiltInAudioTrackPicker(pendingRingtoneListener);
        }
    }

    @Override protected void onResume() {
        super.onResume();
        if (!Prefs.get(this).getBoolean("entry_complete", false)) return;
        // Also repair a stale launcher card immediately after the user opens Engineerly.
        TodayClassesWidget.updateAll(this);
        TodayTasksWidget.updateAll(this);
        StudyAlarmsWidget.updateAll(this);
        StudyRoutineWidget.updateAll(this);
        ScheduleWallpaper.refreshIfStaleAsync(this, 15 * 60_000L);
        SupabaseClient.syncPullIfNewerSilent(this, () -> {
            if (!isFinishing() && !isDestroyed()) {
                if (!"idle".equals(FocusEngine.mode(this))) showFocusPage();
                else showSlides(page);
            }
        });
        if (!"idle".equals(FocusEngine.mode(this))) showFocusPage();
        else if (focusPage) showSlides(PAGE_TODAY);
        else showSlides(page);
        handler.removeCallbacks(tick);
        handler.post(tick);
        handler.removeCallbacks(liveCloudSyncTick);
        handler.postDelayed(liveCloudSyncTick, 5000);
    }

    @Override protected void onPause() {
        super.onPause();
        handler.removeCallbacks(tick);
        handler.removeCallbacks(liveCloudSyncTick);
        CommunityScreen.stopPolling();
    }

    private boolean swipeFromHorizontalScroll = false;

    @Override public boolean dispatchTouchEvent(MotionEvent event) {
        if (!focusPage && (page < PAGE_COUNT || (page == PAGE_WORKSPACE && "Insights".equals(workspaceScreen))) && Prefs.get(this).getBoolean("entry_complete", false)) {
            if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
                swipeStartX = event.getX(); swipeStartY = event.getY();
                swipeFromHorizontalScroll = isInsideHorizontalScroll(getWindow().getDecorView(), event.getRawX(), event.getRawY());
            } else if (event.getActionMasked() == MotionEvent.ACTION_UP && !swipeFromHorizontalScroll) {
                float horizontal = event.getX() - swipeStartX;
                float vertical = event.getY() - swipeStartY;
                if (Math.abs(horizontal) > dp(120) && Math.abs(horizontal) > Math.abs(vertical) * 2.0f) {
                    int[] navigation = {PAGE_STUDY, PAGE_TODAY, PAGE_WORKSPACE};
                    for (int index = 0; index < navigation.length; index++) if (page == navigation[index]) {
                        int destination = index + (horizontal > 0 ? -1 : 1);
                        if (destination >= 0 && destination < navigation.length) { if (navigation[destination] == PAGE_WORKSPACE) openWorkspace("Insights"); else showSlides(navigation[destination]); return true; }
                        break;
                    }
                }
            }
        }
        return super.dispatchTouchEvent(event);
    }

    private boolean isInsideHorizontalScroll(View view, float rawX, float rawY) {
        if (view == null || view.getVisibility() != View.VISIBLE) return false;
        int[] loc = new int[2];
        view.getLocationOnScreen(loc);
        if (rawX < loc[0] || rawX > loc[0] + view.getWidth() || rawY < loc[1] || rawY > loc[1] + view.getHeight()) {
            return false;
        }
        if (view instanceof android.widget.HorizontalScrollView) {
            return true;
        }
        if (view instanceof android.view.ViewGroup) {
            android.view.ViewGroup group = (android.view.ViewGroup) view;
            for (int i = group.getChildCount() - 1; i >= 0; i--) {
                if (isInsideHorizontalScroll(group.getChildAt(i), rawX, rawY)) return true;
            }
        }
        return false;
    }

    @Override public void onBackPressed() {
        if (focusPage && !"idle".equals(FocusEngine.mode(this))) return;
        if (page >= PAGE_COUNT) { showSlides(parentPage()); return; }
        if (page != PAGE_STUDY && StudyCatalog.configured(this)) { showSlides(PAGE_STUDY); return; }
        super.onBackPressed();
    }

    private void showEntry() {
        focusPage = false;
        LinearLayout root = screen();
        root.setGravity(Gravity.CENTER_HORIZONTAL);

        // Flagship dark-indigo hero card with animated vector showcase
        LinearLayout hero = new LinearLayout(this);
        hero.setOrientation(LinearLayout.VERTICAL);
        hero.setPadding(dp(18), dp(18), dp(18), dp(18));
        hero.setBackground(gradientRounded(0xff0f172a, 0xff1e1b4b, 26));
        hero.setElevation(dp(8));

        LinearLayout heroBar = new LinearLayout(this);
        heroBar.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout welcomeMark = iconTile("logo", 0xff1e293b, green, 42, 14);
        welcomeMark.setBackground(rounded(0xff1e293b, 0x33bceb78, 14));
        heroBar.addView(welcomeMark);
        LinearLayout brandStack = new LinearLayout(this);
        brandStack.setOrientation(LinearLayout.VERTICAL);
        brandStack.setPadding(dp(12), 0, 0, 0);
        brandStack.addView(text("Semestra", 20, Color.WHITE, true));
        TextView eyebrow = text("ENGINEERING SEMESTER COMPANION", 9, green, true);
        eyebrow.setLetterSpacing(0.12f);
        brandStack.addView(eyebrow);
        heroBar.addView(brandStack, new LinearLayout.LayoutParams(0, -2, 1));
        heroBar.addView(pill("v" + BuildConfig.VERSION_NAME, 0x22bceb78, green));
        hero.addView(heroBar);
        spacer(hero, 14);

        IntroShowcaseView showcase = new IntroShowcaseView(this);
        hero.addView(showcase, new LinearLayout.LayoutParams(-1, dp(152)));
        spacer(hero, 12);

        TextView slideTitle = text("", 17, Color.WHITE, true);
        slideTitle.setGravity(Gravity.CENTER);
        hero.addView(slideTitle, new LinearLayout.LayoutParams(-1, -2));
        spacer(hero, 4);
        TextView slideSub = text("", 12, 0xffcbd5e1, false);
        slideSub.setGravity(Gravity.CENTER);
        hero.addView(slideSub, new LinearLayout.LayoutParams(-1, -2));

        showcase.setOnSlideChangeListener((idx, sTitle, sSub) -> {
            slideTitle.setText(sTitle);
            slideSub.setText(sSub);
        });

        root.addView(hero, new LinearLayout.LayoutParams(-1, -2));
        hero.setAlpha(0f);
        hero.setTranslationY(dp(10));
        hero.animate().alpha(1f).translationY(0f).setDuration(260).start();
        spacer(root, 14);

        Runnable enterApp = () -> {
            Prefs.get(this).edit().putBoolean("entry_complete", true).putBoolean("profile_guest", false).apply();
            SupabaseClient.syncAfterSignIn(this, () -> {
                if (!isFinishing() && !isDestroyed() && page == PAGE_STUDY) showSlides(PAGE_STUDY);
            });
            showSlides(PAGE_STUDY);
            handler.removeCallbacks(tick);
            handler.post(tick);
        };
        renderAuthCard(root, enterApp);

        spacer(root, 12);
        Button skip = button("Skip for now (Use offline)", 0xffeef2ff, ink);
        root.addView(skip, new LinearLayout.LayoutParams(-1, dp(46)));
        skip.setOnClickListener(v -> {
            Prefs.get(this).edit().putBoolean("entry_complete", true).putBoolean("profile_guest", true).apply();
            showSlides(PAGE_STUDY);
            handler.removeCallbacks(tick);
            handler.post(tick);
        });
    }

    /** Shared inline Sign in / Register card used on both the initial entry screen and Settings -> Cloud account. */
    void renderAuthCard(LinearLayout root, Runnable enterApp) {
        LinearLayout card = card(root);
        card.setAlpha(0f);
        card.setTranslationY(dp(14));
        card.animate().alpha(1f).translationY(0f).setStartDelay(90).setDuration(280).start();
        // Mode tabs: Sign in | Register
        final boolean[] isRegisterTab = {false};
        LinearLayout tabRow = new LinearLayout(this);
        tabRow.setPadding(dp(4), dp(4), dp(4), dp(4));
        tabRow.setBackground(rounded(0xfff1f5f9, border, 14));
        Button signInTab = button("Sign in", accent, Color.WHITE);
        signInTab.setTextSize(13);
        Button registerTab = button("Register", Color.TRANSPARENT, muted);
        registerTab.setTextSize(13);
        tabRow.addView(signInTab, new LinearLayout.LayoutParams(0, dp(42), 1));
        tabRow.addView(registerTab, new LinearLayout.LayoutParams(0, dp(42), 1));
        card.addView(tabRow);
        spacer(card, 14);

        // --- SIGN IN PANEL ---
        LinearLayout signInPanel = new LinearLayout(this);
        signInPanel.setOrientation(LinearLayout.VERTICAL);
        EditText loginId = field("Email or phone number");
        loginId.setInputType(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        signInPanel.addView(loginId);
        spacer(signInPanel, 8);
        EditText loginPass = field("Password (leave blank for Email OTP)");
        loginPass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        signInPanel.addView(loginPass);
        spacer(signInPanel, 8);
        TextView loginMsg = text("", 12, 0xffb91c1c, false);
        loginMsg.setVisibility(View.GONE);
        signInPanel.addView(loginMsg);

        Button verifyRecoverBtn = button("Verify / Resend email OTP", 0xffeef2ff, accent);
        verifyRecoverBtn.setTextSize(12);
        verifyRecoverBtn.setVisibility(View.GONE);
        signInPanel.addView(verifyRecoverBtn);
        spacer(signInPanel, 6);

        Button signInBtn = button("Sign in", accent, Color.WHITE);
        signInPanel.addView(signInBtn);
        spacer(signInPanel, 8);

        LinearLayout loginAltRow = new LinearLayout(this);
        Button otpLoginBtn = button("Email OTP", 0xff0f172a, green);
        otpLoginBtn.setTextSize(12);
        Button forgotBtn = button("Forgot password?", 0xffeef2ff, ink);
        forgotBtn.setTextSize(12);
        LinearLayout.LayoutParams a1 = new LinearLayout.LayoutParams(0, dp(42), 1);
        a1.setMargins(0, 0, dp(6), 0);
        loginAltRow.addView(otpLoginBtn, a1);
        loginAltRow.addView(forgotBtn, new LinearLayout.LayoutParams(0, dp(42), 1));
        signInPanel.addView(loginAltRow);
        card.addView(signInPanel);

        // --- REGISTER PANEL ---
        LinearLayout regPanel = new LinearLayout(this);
        regPanel.setOrientation(LinearLayout.VERTICAL);
        regPanel.setVisibility(View.GONE);
        EditText regName = field("Full name *");
        regPanel.addView(regName);
        spacer(regPanel, 8);
        EditText regEmail = field("Email address *");
        regEmail.setInputType(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        regPanel.addView(regEmail);
        spacer(regPanel, 8);
        EditText regPhone = field("Phone number (optional)");
        regPhone.setInputType(InputType.TYPE_CLASS_PHONE);
        regPanel.addView(regPhone);
        spacer(regPanel, 8);
        EditText regPass = field("Password (min 6 chars) *");
        regPass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        regPanel.addView(regPass);
        spacer(regPanel, 8);
        EditText regConfirm = field("Confirm password *");
        regConfirm.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        regPanel.addView(regConfirm);
        spacer(regPanel, 10);

        Button extraToggle = button("▸ Extra college & portal details (Optional)", 0xffeef2ff, accent);
        extraToggle.setTextSize(12);
        regPanel.addView(extraToggle);

        LinearLayout extraBox = new LinearLayout(this);
        extraBox.setOrientation(LinearLayout.VERTICAL);
        extraBox.setVisibility(View.GONE);
        extraBox.setPadding(dp(12), dp(12), dp(12), dp(12));
        extraBox.setBackground(rounded(0xfff8fafc, border, 14));
        spacer(extraBox, 2);
        extraBox.addView(text("Used to auto-login to Attendance & Exam Results without re-typing:", 11, muted, false));
        spacer(extraBox, 8);
        EditText regCollege = field("College / University (e.g. AITM)");
        regCollege.setText(StudyCatalog.institutionName(this));
        extraBox.addView(regCollege);
        spacer(extraBox, 8);
        EditText regUsn = field("USN / Roll No (e.g. 2AB25CI008)");
        extraBox.addView(regUsn);
        spacer(extraBox, 8);
        EditText regStream = field("Stream / Branch (e.g. AIML / CSE)");
        regStream.setText(Prefs.get(this).getString("study_stream", ""));
        extraBox.addView(regStream);
        spacer(extraBox, 8);
        EditText regSem = field("Semester (1–8)");
        regSem.setInputType(InputType.TYPE_CLASS_NUMBER);
        regSem.setText(String.valueOf(Prefs.get(this).getInt("study_semester", 3)));
        extraBox.addView(regSem);
        spacer(extraBox, 8);
        EditText regSection = field("Class section (e.g. B)");
        extraBox.addView(regSection);
        spacer(extraBox, 8);
        EditText regAttEmail = field("Attendance portal email (auto if blank)");
        regAttEmail.setInputType(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        extraBox.addView(regAttEmail);
        spacer(extraBox, 8);
        EditText regAttPass = field("Attendance portal password (optional)");
        regAttPass.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        extraBox.addView(regAttPass);
        spacer(extraBox, 6);
        Switch regShare = new Switch(this);
        regShare.setText("Compare study progress with classmates");
        regShare.setChecked(true);
        extraBox.addView(regShare);

        spacer(regPanel, 8);
        regPanel.addView(extraBox);

        extraToggle.setOnClickListener(v -> {
            boolean show = extraBox.getVisibility() != View.VISIBLE;
            extraBox.setVisibility(show ? View.VISIBLE : View.GONE);
            extraToggle.setText(show ? "▾ Hide extra college & portal details" : "▸ Extra college & portal details (Optional)");
        });

        spacer(regPanel, 8);
        TextView regMsg = text("", 12, 0xffb91c1c, false);
        regMsg.setVisibility(View.GONE);
        regPanel.addView(regMsg);

        Button regSubmitBtn = button("Create account & continue", accent, Color.WHITE);
        regPanel.addView(regSubmitBtn);
        card.addView(regPanel);

        Runnable syncTabs = () -> {
            boolean reg = isRegisterTab[0];
            signInPanel.setVisibility(reg ? View.GONE : View.VISIBLE);
            regPanel.setVisibility(reg ? View.VISIBLE : View.GONE);
            signInTab.setBackground(rounded(reg ? Color.TRANSPARENT : accent, Color.TRANSPARENT, 12));
            signInTab.setTextColor(reg ? muted : Color.WHITE);
            registerTab.setBackground(rounded(reg ? accent : Color.TRANSPARENT, Color.TRANSPARENT, 12));
            registerTab.setTextColor(reg ? Color.WHITE : muted);
        };
        signInTab.setOnClickListener(v -> { isRegisterTab[0] = false; syncTabs.run(); });
        registerTab.setOnClickListener(v -> { isRegisterTab[0] = true; syncTabs.run(); });

        // enterApp is passed in by caller (initial entry or CloudAccountScreen)

        signInBtn.setOnClickListener(v -> {
            String idVal = loginId.getText().toString().trim();
            String pwVal = loginPass.getText().toString();
            if (idVal.isEmpty()) { loginId.setError("Enter email or phone"); return; }
            if (!idVal.contains("@")) {
                loginMsg.setVisibility(View.VISIBLE);
                loginMsg.setTextColor(0xffb91c1c);
                loginMsg.setText("Cloud sign-in uses your registered email (e.g. name@gmail.com). Enter your email above or tap Skip for offline.");
                return;
            }
            if (pwVal.length() < 6) { loginPass.setError("Enter password (min 6 chars) or tap Email OTP"); return; }
            signInBtn.setEnabled(false);
            loginMsg.setVisibility(View.VISIBLE);
            loginMsg.setTextColor(muted);
            loginMsg.setText("Signing in…");
            SupabaseClient.signIn(this, idVal, pwVal, (ok, msg, data) -> {
                signInBtn.setEnabled(true);
                if (ok) {
                    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                    enterApp.run();
                } else {
                    loginMsg.setTextColor(0xffb91c1c);
                    loginMsg.setText(msg);
                    if (msg.toLowerCase(Locale.ROOT).contains("confirm")) {
                        verifyRecoverBtn.setVisibility(View.VISIBLE);
                        verifyRecoverBtn.setOnClickListener(rv -> showEntryOtpVerifyDialog(idVal, "signup", enterApp));
                    }
                }
            });
        });

        otpLoginBtn.setOnClickListener(v -> {
            String idVal = loginId.getText().toString().trim();
            if (!idVal.contains("@") || !idVal.contains(".")) {
                loginId.setError("Enter your email for OTP login");
                return;
            }
            otpLoginBtn.setEnabled(false);
            loginMsg.setVisibility(View.VISIBLE);
            loginMsg.setTextColor(muted);
            loginMsg.setText("Sending OTP to " + idVal + "…");
            SupabaseClient.sendEmailOtp(this, idVal, true, (ok, msg, data) -> {
                otpLoginBtn.setEnabled(true);
                loginMsg.setTextColor(ok ? 0xff2b5b1e : 0xffb91c1c);
                loginMsg.setText(msg);
                if (ok) showEntryOtpVerifyDialog(idVal, "email", enterApp);
            });
        });

        forgotBtn.setOnClickListener(v -> {
            String idVal = loginId.getText().toString().trim();
            if (!idVal.contains("@") || !idVal.contains(".")) {
                loginId.setError("Enter your email first");
                return;
            }
            loginMsg.setVisibility(View.VISIBLE);
            loginMsg.setTextColor(muted);
            loginMsg.setText("Sending reset email…");
            SupabaseClient.sendPasswordReset(this, idVal, (ok, msg, data) -> {
                loginMsg.setTextColor(ok ? 0xff2b5b1e : 0xffb91c1c);
                loginMsg.setText(msg);
            });
        });

        regSubmitBtn.setOnClickListener(v -> {
            String fullName = regName.getText().toString().trim();
            String email = regEmail.getText().toString().trim();
            String phoneVal = regPhone.getText().toString().trim();
            String pass = regPass.getText().toString();
            String conf = regConfirm.getText().toString();
            if (fullName.isEmpty()) { regName.setError("Enter full name"); return; }
            if (!email.contains("@") || !email.contains(".")) { regEmail.setError("Enter a valid email"); return; }
            if (pass.length() < 6) { regPass.setError("At least 6 characters"); return; }
            if (!pass.equals(conf)) { regConfirm.setError("Passwords do not match"); return; }

            int sem = 3;
            try { sem = Integer.parseInt(regSem.getText().toString().trim()); } catch (Exception ignored) { }
            String collegeVal = regCollege.getText().toString().trim();
            String usnVal = regUsn.getText().toString().trim().toUpperCase(Locale.ROOT);
            String streamVal = regStream.getText().toString().trim();
            String secVal = regSection.getText().toString().trim().toUpperCase(Locale.ROOT);
            String attEmail = regAttEmail.getText().toString().trim();
            String attPass = regAttPass.getText().toString();

            PortalCredentials.save(this, fullName, usnVal, collegeVal, attEmail, attPass);
            SupabaseClient.savePendingRegistrationProfile(this, fullName, phoneVal, usnVal,
                    collegeVal, streamVal, sem, secVal, regShare.isChecked());

            regSubmitBtn.setEnabled(false);
            regMsg.setVisibility(View.VISIBLE);
            regMsg.setTextColor(muted);
            regMsg.setText("Creating account…");
            SupabaseClient.signUp(this, email, pass, fullName, (ok, msg, data) -> {
                regSubmitBtn.setEnabled(true);
                if (!ok) {
                    regMsg.setTextColor(0xffb91c1c);
                    regMsg.setText(msg);
                    return;
                }
                if (SupabaseClient.isSignedIn(this)) {
                    Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                    enterApp.run();
                } else {
                    regMsg.setTextColor(0xff2b5b1e);
                    regMsg.setText(msg);
                    showEntryOtpVerifyDialog(email, "signup", enterApp);
                }
            });
        });
    }

    private void showEntryOtpVerifyDialog(String prefillEmail, String otpType, Runnable onVerified) {
        LinearLayout f = new LinearLayout(this);
        f.setOrientation(LinearLayout.VERTICAL);
        f.setPadding(dp(18), dp(10), dp(18), dp(10));
        EditText emailInput = field("Email address");
        emailInput.setInputType(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        emailInput.setText(prefillEmail == null ? "" : prefillEmail);
        f.addView(emailInput);
        spacer(f, 8);
        EditText codeInput = field("OTP code from email (6–8 digits)");
        codeInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        f.addView(codeInput);
        spacer(f, 8);
        TextView info = text("Enter the verification OTP sent to your email (6–8 digits). If your email had a confirmation link instead, click the link and tap Sign in.", 12, muted, false);
        f.addView(info);

        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Verify account & OTP")
                .setView(f)
                .setNegativeButton("Later", null)
                .setNeutralButton("Resend", null)
                .setPositiveButton("Verify OTP", null)
                .create();
        dialog.setOnShowListener(s -> {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                String em = emailInput.getText().toString().trim();
                if (!em.contains("@")) { emailInput.setError("Enter email"); return; }
                info.setTextColor(muted);
                info.setText("Resending…");
                SupabaseClient.Callback cb = (ok, msg, data) -> {
                    info.setTextColor(ok ? 0xff2b5b1e : 0xffb91c1c);
                    info.setText(msg);
                };
                if ("signup".equals(otpType)) SupabaseClient.resendVerification(this, em, cb);
                else SupabaseClient.sendEmailOtp(this, em, true, cb);
            });
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String em = emailInput.getText().toString().trim();
                String code = codeInput.getText().toString().trim();
                if (!em.contains("@")) { emailInput.setError("Enter email"); return; }
                if (code.length() < 4) { codeInput.setError("Enter OTP code"); return; }
                Button okBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
                okBtn.setEnabled(false);
                info.setTextColor(muted);
                info.setText("Verifying…");
                SupabaseClient.verifyEmailOtp(this, em, code, otpType, (ok, msg, data) -> {
                    okBtn.setEnabled(true);
                    if (ok) {
                        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                        dialog.dismiss();
                        if (onVerified != null) onVerified.run();
                    } else {
                        info.setTextColor(0xffb91c1c);
                        info.setText(msg);
                    }
                });
            });
        });
        dialog.show();
    }

    private void showSlides(int requestedPage) {
        focusPage = false;
        page = Math.max(PAGE_STUDY, Math.min(PAGE_WORKSPACE, requestedPage));
        if (page != PAGE_STUDY && StudyCatalog.configured(this)) academicEditMode = false;
        LinearLayout root = slideScreen();
        boolean focusDashboard = false;
        if (focusDashboard) {
            root.setBackgroundColor(0xff0d100e);
            getWindow().setStatusBarColor(0xff0d100e);
            getWindow().setNavigationBarColor(0xff0d100e);
            getWindow().getDecorView().setSystemUiVisibility(0);
        }
        LinearLayout brandRow = new LinearLayout(this); brandRow.setGravity(Gravity.CENTER_VERTICAL);
        android.widget.ImageView mark = new android.widget.ImageView(this);
        mark.setImageResource(R.drawable.semestra_brand_mark);
        mark.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        mark.setBackground(rounded(0xff0f172a, 0xff334155, 14));
        mark.setClipToOutline(true);
        mark.setElevation(dp(3));
        brandRow.addView(mark, new LinearLayout.LayoutParams(dp(42), dp(42)));
        LinearLayout identity = new LinearLayout(this); identity.setOrientation(LinearLayout.VERTICAL);
        identity.setPadding(dp(11), 0, 0, 0);
        identity.addView(text("Semestra", 20, focusDashboard ? Color.WHITE : ink, true));
        TextView descriptor = text("SEMESTER · FOCUS", 8, focusDashboard ? 0xffa8b6a7 : muted, true);
        descriptor.setLetterSpacing(0.11f);
        descriptor.setSingleLine(true);
        descriptor.setEllipsize(TextUtils.TruncateAt.END);
        identity.addView(descriptor);
        brandRow.addView(identity, new LinearLayout.LayoutParams(0, -2, 1));
        boolean accessibilityEnabled = serviceEnabled();
        boolean protectionReady = accessibilityEnabled && GuardService.isConnected();
        String protectionLabel = protectionReady ? "● SHIELD ON" : accessibilityEnabled ? "● RECONNECT" : "○ SHIELD OFF";
        TextView status = pill(protectionLabel, protectionReady ? 0xffe9f5dc : 0xfffff1e3,
                protectionReady ? 0xff2f6627 : 0xff9a571f);
        status.setTextSize(9);
        status.setPadding(dp(9), dp(5), dp(9), dp(5));
        status.setBackground(rounded(protectionReady ? 0xffe9f5dc : 0xfffff1e3,
                protectionReady ? 0xffbde09f : 0xfff3d0a8, 20));
        status.setContentDescription(protectionReady ? "Protection connected"
                : accessibilityEnabled ? "Protection enabled but needs to reconnect" : "Protection setup needed");
        status.setFocusable(true); status.setOnClickListener(v -> {
            if (protectionReady || accessibilityEnabled) openWorkspace("Protection health"); else openAccessibilitySetup();
        });
        brandRow.addView(status); View brandGap = new View(this); brandRow.addView(brandGap, new LinearLayout.LayoutParams(dp(6), 1));
        View quickJumpBtn = iconButton("search", "Quick Jump");
        quickJumpBtn.setOnClickListener(v -> showGlobalQuickJump());
        brandRow.addView(quickJumpBtn, new LinearLayout.LayoutParams(dp(40), dp(40))); View searchGap = new View(this); brandRow.addView(searchGap, new LinearLayout.LayoutParams(dp(6), 1));
        View account = iconButton(page >= PAGE_COUNT ? "back" : "user", page >= PAGE_COUNT ? "Back" : "Profile & settings");
        brandRow.addView(account, new LinearLayout.LayoutParams(dp(40), dp(40)));
        account.setOnClickListener(v -> showSlides(page >= PAGE_COUNT ? parentPage() : PAGE_SETTINGS));
        root.addView(brandRow); spacer(root, 10);
        TextView eyebrow = text(pageEyebrow(), 9, accent, true); eyebrow.setLetterSpacing(0.15f); root.addView(eyebrow); spacer(root, 4);
        LinearLayout header = new LinearLayout(this); header.setGravity(Gravity.CENTER_VERTICAL);
        title = text(pageTitle(), 24, focusDashboard ? Color.WHITE : ink, true); title.setLetterSpacing(-0.03f); header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        root.addView(header); spacer(root, 3);
        pageCounter = text("", 12, focusDashboard ? 0xffa8b6a7 : muted, false); root.addView(pageCounter);
        spacer(root, 10);
        ScrollView scroll = new ScrollView(this); scroll.setFillViewport(true); scroll.setClipToPadding(false);
        activeScrollView = scroll;
        scroll.setVerticalScrollBarEnabled(false);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        pageBody = new LinearLayout(this); pageBody.setOrientation(LinearLayout.VERTICAL); scroll.addView(pageBody);
        renderPage();
        pageBody.setAlpha(0f);
        pageBody.setTranslationY(dp(6));
        pageBody.animate().alpha(1f).translationY(0f).setDuration(160).start();
        LinearLayout nav = new LinearLayout(this); nav.setGravity(Gravity.CENTER_VERTICAL);
        nav.setPadding(dp(7), dp(7), dp(7), dp(7));
        android.graphics.drawable.GradientDrawable navBg = gradientRounded(0xff0f172a, 0xff1e293b, 26);
        navBg.setStroke(dp(1), 0xff334155);
        nav.setBackground(navBg);
        nav.setElevation(dp(16));
        spacer(root, 10); root.addView(nav);
        String[] tabs = {"Engineering", "Study Focus", "Progress", "Community"};
        String[] icons = {"study", "shield", "clock", "community"};
        int[] destinations = {PAGE_STUDY, PAGE_TODAY, PAGE_WORKSPACE, PAGE_WORKSPACE};
        for (int index = 0; index < tabs.length; index++) {
            final int tabIdx = index;
            int destination = destinations[index];
            boolean selected = (tabIdx == 2 && page == PAGE_WORKSPACE && "Insights".equals(workspaceScreen))
                    || (tabIdx == 3 && page == PAGE_WORKSPACE && "Community".equals(workspaceScreen))
                    || (tabIdx == 0 && (page == PAGE_STUDY || page == PAGE_AI || page == PAGE_TASKS))
                    || (tabIdx == 1 && (page == PAGE_TODAY || page == PAGE_BLOCKING || page == PAGE_PLAN || page == PAGE_COUNTER));
            LinearLayout tab = new LinearLayout(this); tab.setOrientation(LinearLayout.VERTICAL); tab.setGravity(Gravity.CENTER);
            tab.setBackground(new RippleDrawable(ColorStateList.valueOf(0x33bceb78),
                    rounded(selected ? 0xff243047 : Color.TRANSPARENT, selected ? 0x33bceb78 : Color.TRANSPARENT, 20), null));
            tab.addView(new BrandIcon(this, icons[index], selected ? green : 0xff94a3b8), new LinearLayout.LayoutParams(dp(20), dp(20)));
            spacer(tab, 4); TextView tabLabel=text(tabs[index], 10, selected ? green : 0xff94a3b8, selected); tabLabel.setGravity(Gravity.CENTER); tab.addView(tabLabel);
            tab.setContentDescription(tabs[index]); tab.setSelected(selected); tab.setFocusable(true);
            LinearLayout.LayoutParams tabSpace = new LinearLayout.LayoutParams(0, dp(56), 1);
            tabSpace.setMargins(dp(2), 0, dp(2), 0);
            nav.addView(tab, tabSpace);
            tab.setOnClickListener(v -> {
                if (tabIdx == 2) openWorkspace("Insights");
                else if (tabIdx == 3) openWorkspace("Community");
                else showSlides(destination);
            });
        }
        attachFloatingActionButtons();
    }

    private void attachFloatingActionButtons() {
        if (activeShell == null) return;
        boolean isCommunity = (page == PAGE_WORKSPACE && "Community".equals(workspaceScreen));
        if (isCommunity) {
            if (!CommunityScreen.isInHub(this)) return;
            LinearLayout fab = new LinearLayout(this);
            fab.setGravity(Gravity.CENTER);
            fab.setBackground(gradientRounded(0xff16a34a, 0xff15803d, 20));
            fab.setElevation(dp(8));
            fab.addView(new BrandIcon(this, "plus", Color.WHITE), new LinearLayout.LayoutParams(dp(24), dp(24)));
            fab.setContentDescription("New chat, group, channel or post");
            fab.setOnClickListener(v -> new CommunityScreen(this).showWhatsAppFabMenu());
            android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(dp(56), dp(56));
            lp.gravity = Gravity.BOTTOM | Gravity.END;
            lp.setMargins(0, 0, dp(22), dp(84));
            activeShell.addView(fab, lp);
        } else if (page != PAGE_AI) {
            LinearLayout aiFab = new LinearLayout(this);
            aiFab.setGravity(Gravity.CENTER);
            aiFab.setBackground(gradientRounded(0xff4f46e5, 0xff312e81, 20));
            aiFab.setElevation(dp(8));
            aiFab.addView(new BrandIcon(this, "spark", green), new LinearLayout.LayoutParams(dp(24), dp(24)));
            aiFab.setContentDescription("Ask Study AI");
            aiFab.setOnClickListener(v -> showSlides(PAGE_AI));
            android.widget.FrameLayout.LayoutParams lp = new android.widget.FrameLayout.LayoutParams(dp(54), dp(54));
            lp.gravity = Gravity.BOTTOM | Gravity.END;
            lp.setMargins(0, 0, dp(22), dp(84));
            activeShell.addView(aiFab, lp);
        }
    }

    private String pageTitle() {
        if (page == PAGE_WORKSPACE) {
            if ("Attendance".equals(workspaceScreen)) return "Official attendance";
            if ("Insights".equals(workspaceScreen)) return "Semester progress";
            if ("Habits".equals(workspaceScreen)) return "Study routine";
            return workspaceScreen;
        }
        if (page == PAGE_STUDY && StudyCatalog.configured(this) && "Today".equals(studySection)) {
            int hour = LocalTime.now().getHour();
            return hour < 12 ? "Good morning" : hour < 17 ? "Good afternoon" : "Good evening";
        }
        String[] headings = {"Engineering Hub", "Study Focus", "Study Tasks", "Settings", "Focus Shield & Limits", "Study Schedule", "Study Assistant", "Short-Video Budget"};
        return headings[page];
    }

    private String pageEyebrow() {
        if (page == PAGE_SETTINGS) return "WORKSPACE & SETTINGS";
        if (page == PAGE_STUDY || page == PAGE_AI) return "SEMESTRA ENGINEERING HUB";
        if (page == PAGE_BLOCKING || page == PAGE_COUNTER) return "FOCUS SHIELD & LIMITS";
        if (page == PAGE_WORKSPACE) {
            if ("Community".equals(workspaceScreen)) return "SEMESTRA SOCIAL & CAMPUS";
            if ("Documents".equals(workspaceScreen)) return "CLOUD PDF LIBRARY";
            if ("Cloud account".equals(workspaceScreen)) return "SEMESTRA CLOUD SYNC";
            if ("Attendance".equals(workspaceScreen)) return "LIVE PORTAL SYNC";
            if ("Results".equals(workspaceScreen)) return "EXAM RESULTS";
            if ("Alarms".equals(workspaceScreen)) return "WAKE-UP & STUDY ALARMS";
            if ("GPA & CIE".equals(workspaceScreen)) return "ACADEMIC CALCULATOR";
            if ("Review cards".equals(workspaceScreen)) return "SPACED REPETITION";
            if ("Planner".equals(workspaceScreen)) return "EXAMS & DEADLINES";
            if ("Habits".equals(workspaceScreen)) return "DAILY ROUTINE";
            if ("Auto Wallpaper".equals(workspaceScreen)) return "LIVE WALLPAPER ENGINE";
            if ("Insights".equals(workspaceScreen)) return "SEMESTER PROGRESS";
            return "SEMESTRA WORKSPACE";
        }
        if (page == PAGE_PLAN || page == PAGE_TASKS) return "SEMESTER PLAN & PROGRESS";
        return "DISTRACTION-FREE STUDY";
    }

    private int parentPage() {
        if (page == PAGE_COUNTER) return PAGE_BLOCKING;
        if (page == PAGE_BLOCKING || page == PAGE_PLAN) return PAGE_TODAY;
        return PAGE_STUDY;
    }

    private void renderPage() {
        if (page == PAGE_WORKSPACE) {
            String sub = "Your engineering semester workspace";
            if ("Community".equals(workspaceScreen)) sub = "Chats, Channels, Study Feed, Clubs & DMs";
            else if ("Documents".equals(workspaceScreen)) sub = "185+ VTU materials, private uploads & offline reader";
            else if ("Cloud account".equals(workspaceScreen)) sub = "Account, profile, backup & portal credentials";
            else if ("Attendance".equals(workspaceScreen)) sub = "Subject-wise attendance & safe-bunk calculator";
            else if ("Results".equals(workspaceScreen)) sub = "Semester marks, SGPA & portal sync";
            else if ("Alarms".equals(workspaceScreen)) sub = "Strict photo-puzzle alarms & custom ringtones";
            else if ("GPA & CIE".equals(workspaceScreen)) sub = "CIE internals, SGPA & target CGPA planner";
            else if ("Review cards".equals(workspaceScreen)) sub = "Quick active-recall flashcards by subject";
            else if ("Planner".equals(workspaceScreen)) sub = "Upcoming tests, assignments & study goals";
            else if ("Habits".equals(workspaceScreen)) sub = "Consistent daily engineering study habits";
            else if ("Auto Wallpaper".equals(workspaceScreen)) sub = "Auto-apply tasks, exams & timetable to your screen";
            else if ("Insights".equals(workspaceScreen)) sub = "Readiness score, 12-week heatmap & focus stats";
            pageCounter.setText(sub);
            new WorkspaceScreens(this).render(workspaceScreen, pageBody);
            return;
        }
        String[] captions = {
                "Classes, subjects, GPA and resources in one trusted workspace.",
                "Deep study timer, app allowlist and short-video shield for your courses.",
                "One task at a time is still moving forward.",
                "Manage your academic profile, shield, backups and connections.",
                "Keep useful tools accessible and block short-video distractions.",
                "Schedule study windows and daily app limits",
                "Ask a question about your course",
                "Manage your daily short-video allowance and counter."
        };
        if (page == PAGE_STUDY && StudyCatalog.configured(this) && "Today".equals(studySection)) {
            pageCounter.setText(LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault()))
                    + "  ·  Your study day, ready at a glance.");
        } else pageCounter.setText(captions[page]);
        if (page == PAGE_STUDY) renderStudy();
        else if (page == PAGE_TODAY) renderToday();
        else if (page == PAGE_BLOCKING) renderBlocking();
        else if (page == PAGE_PLAN) renderPlan();
        else if (page == PAGE_TASKS) renderTasks();
        else if (page == PAGE_SETTINGS) renderSettings();
        else if (page == PAGE_AI) renderAi();
        else renderScrollAwareness();
    }

    private void renderStudy() {
        if (!StudyCatalog.configured(this) || academicEditMode) {
            pageBody.addView(text("Set up your engineering workspace.", 27, ink, true));
            spacer(pageBody, 8);
            pageBody.addView(text("Choose your state, university or college, B.E./B.Tech. stream, and semester. Your choices stay saved until you change them in Settings.", 15, muted, false));
            spacer(pageBody, 18);
            LinearLayout setup = card(pageBody);
            setup.addView(text("Academic profile", 19, ink, true));
            spacer(setup, 12);
            String state = Prefs.get(this).getString("study_state", "");
            Button stateButton = button(state.isEmpty() ? "1  Select your state / UT" : "1  " + state, Color.rgb(224, 240, 246), ink);
            setup.addView(stateButton);
            stateButton.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("Where is your campus?")
                    .setItems(EngineeringInstitutions.STATES, (dialog, selected) -> {
                        String chosen = EngineeringInstitutions.STATES[selected];
                        SharedPreferences.Editor edit = Prefs.get(this).edit().putString("study_state", chosen);
                        if (!chosen.equals(Prefs.get(this).getString("study_state", ""))) {
                            if ("Karnataka".equals(chosen) && StudyCatalog.isVtu(this)) {
                                edit.putString("study_institution_name", "Visvesvaraya Technological University (VTU)");
                            } else {
                                edit.remove("study_university").remove("study_institution_name");
                            }
                        } else if ("Karnataka".equals(chosen) && StudyCatalog.isVtu(this)
                                && StudyCatalog.institutionName(this).isEmpty()) {
                            edit.putString("study_institution_name", "Visvesvaraya Technological University (VTU)");
                        }
                        edit.apply(); showSlides(PAGE_STUDY);
                    }).show());
            spacer(setup, 9);
            String university = Prefs.get(this).getString("study_university", "");
            String institution = StudyCatalog.institutionName(this);
            Button universityButton = button(institution.isEmpty() ? "2  Select university / college" : "2  " + institution, Color.rgb(224, 240, 246), ink);
            setup.addView(universityButton);
            universityButton.setEnabled(!state.isEmpty());
            universityButton.setOnClickListener(v -> {
                String[] suggestions = EngineeringInstitutions.forState(state);
                String[] allSearchable = EngineeringInstitutions.allSearchableForState(state);
                LinearLayout pickerBox = new LinearLayout(this);
                pickerBox.setOrientation(LinearLayout.VERTICAL);
                pickerBox.setPadding(dp(16), dp(10), dp(16), dp(6));
                EditText searchIn = field("Search university or college (e.g. VTU, AITM, Anna)...");
                pickerBox.addView(searchIn);
                spacer(pickerBox, 8);
                android.widget.ListView lv = new android.widget.ListView(this);
                List<String> filtered = new ArrayList<>();
                java.util.Collections.addAll(filtered, suggestions);
                filtered.add("My university / college isn't listed");
                android.widget.ArrayAdapter<String> adapter = new android.widget.ArrayAdapter<>(
                        this, android.R.layout.simple_list_item_1, filtered);
                lv.setAdapter(adapter);
                pickerBox.addView(lv, new LinearLayout.LayoutParams(-1, dp(340)));

                AlertDialog picker = new AlertDialog.Builder(this)
                        .setTitle("University / college in " + state)
                        .setView(pickerBox)
                        .setNegativeButton("Cancel", null)
                        .create();
                searchIn.addTextChangedListener(new android.text.TextWatcher() {
                    @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
                    @Override public void onTextChanged(CharSequence s, int st, int b, int c) {
                        String q = s.toString().trim().toLowerCase(Locale.ROOT);
                        filtered.clear();
                        String[] src = q.isEmpty() ? suggestions : allSearchable;
                        for (String item : src) {
                            if (q.isEmpty() || item.toLowerCase(Locale.ROOT).contains(q)) filtered.add(item);
                        }
                        filtered.add("My university / college isn't listed");
                        adapter.notifyDataSetChanged();
                    }
                    @Override public void afterTextChanged(android.text.Editable s) { }
                });
                lv.setOnItemClickListener((parent, view, pos, id) -> {
                    String name = filtered.get(pos);
                    picker.dismiss();
                    if ("My university / college isn't listed".equals(name)) {
                        askCustomInstitution();
                        return;
                    }
                    String[] affiliated = EngineeringInstitutions.collegesUnder(name);
                    if (affiliated.length > 0) {
                        showAffiliatedCollegesPicker(name, affiliated);
                        return;
                    }
                    Prefs.get(this).edit().putString("study_institution_name", name)
                            .putString("study_university", name.contains("(VTU)") ? "vtu" : "local").apply();
                    showSlides(PAGE_STUDY);
                });
                picker.show();
            });
            spacer(setup, 9);
            String stream = Prefs.get(this).getString("study_stream", "");
            Button streamButton = button(stream.isEmpty() ? "3  Select course / stream" : "3  " + streamName(stream), Color.rgb(224, 240, 246), ink);
            setup.addView(streamButton); streamButton.setEnabled(!institution.isEmpty());
            streamButton.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("B.E. / B.Tech. stream")
                    .setItems(STREAM_NAMES, (dialog, selected) -> {
                        Prefs.get(this).edit().putString("study_stream", STREAM_CODES[selected]).apply(); showSlides(PAGE_STUDY);
                    }).show());
            spacer(setup, 9);
            int semester = Prefs.get(this).getInt("study_semester", 0);
            Button semesterButton = button(semester == 0 ? "4  Select year / semester" : "4  Year " + ((semester + 1) / 2) + " · Semester " + semester, Color.rgb(224, 240, 246), ink);
            setup.addView(semesterButton); semesterButton.setEnabled(!stream.isEmpty());
            semesterButton.setOnClickListener(v -> {
                String[] choices = new String[8];
                for (int index = 0; index < choices.length; index++) choices[index] = "Year " + ((index + 2) / 2) + " · Semester " + (index + 1);
                new AlertDialog.Builder(this).setTitle("Year / semester").setItems(choices, (dialog, selected) -> {
                    Prefs.get(this).edit().putInt("study_semester", selected + 1).apply(); showSlides(PAGE_STUDY);
                }).show();
            });
            spacer(setup, 9);
            String scheme = Prefs.get(this).getString("study_scheme", "2025");
            Button schemeButton = button("Syllabus scheme: " + scheme, Color.rgb(224, 240, 246), ink);
            if ("vtu".equals(university)) setup.addView(schemeButton);
            schemeButton.setEnabled(semester > 0);
            schemeButton.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("VTU syllabus scheme")
                    .setItems(new String[]{"2025 scheme", "2022 scheme"}, (dialog, selected) -> {
                        Prefs.get(this).edit().putString("study_scheme", selected == 0 ? "2025" : "2022").apply(); showSlides(PAGE_STUDY);
                    }).show());
            spacer(setup, 15);
            Button done = button("Show my study material", ink, Color.WHITE); setup.addView(done);
            done.setEnabled(StudyCatalog.configured(this));
            done.setOnClickListener(v -> { academicEditMode = false; showSlides(PAGE_STUDY); });
            spacer(pageBody, 12);
            pageBody.addView(text("VTU AIML has a guided cloud course pack. For other institutions, your timetable, subjects, notes and reminders work locally; add institution-specific materials to your library.", 13, muted, false));
            return;
        }

        String stream = Prefs.get(this).getString("study_stream", "");
        int semester = Prefs.get(this).getInt("study_semester", 1);
        String scheme = Prefs.get(this).getString("study_scheme", "2025");
        LinearLayout course = card(pageBody);
        course.setPadding(dp(20), dp(18), dp(20), dp(18));
        course.setBackground(gradientRounded(0xff171a38, 0xff574bc4, 28)); course.setElevation(dp(3));
        LinearLayout courseTop = new LinearLayout(this); courseTop.setGravity(Gravity.CENTER_VERTICAL);
        TextView semesterPill = pill("SEMESTER " + semester + (StudyCatalog.isVtu(this) ? "  ·  " + scheme : ""), 0x2fbceb78, 0xffefffd8);
        courseTop.addView(semesterPill);
        int todayFocus = FocusEngine.dailyMinutes(this);
        int streak = FocusEngine.streakDays(this);
        TextView focusPill = pill(todayFocus + "m · " + streak + "d streak", 0x24ffffff, Color.WHITE);
        LinearLayout.LayoutParams fpLp = new LinearLayout.LayoutParams(-2, -2);
        fpLp.setMargins(dp(6), 0, 0, 0);
        courseTop.addView(focusPill, fpLp);
        courseTop.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
        View editProfile = iconTile("settings", 0x22ffffff, Color.WHITE, 36, 11);
        editProfile.setContentDescription("Change academic profile"); editProfile.setFocusable(true);
        editProfile.setOnClickListener(v -> { academicEditMode = true; showSlides(PAGE_STUDY); });
        courseTop.addView(editProfile); course.addView(courseTop); spacer(course, 12);
        course.addView(text(streamName(stream), 21, Color.WHITE, true)); spacer(course, 4);
        TextView institutionName = text(StudyCatalog.institutionName(this), 12, 0xffdedcf6, false);
        institutionName.setSingleLine(true); institutionName.setEllipsize(TextUtils.TruncateAt.END); course.addView(institutionName);
        spacer(course, 14);
        LinearLayout metrics = new LinearLayout(this); metrics.setGravity(Gravity.CENTER_VERTICAL); course.addView(metrics);
        homeMetric(metrics, String.valueOf(EngineeringPlanner.today(this, LocalDate.now()).length()), "classes today", () -> openWorkspace("Calendar"));
        homeMetric(metrics, String.valueOf(WorkspaceData.sortedTasks(this, false).size()), "open tasks", () -> openWorkspace("Planner"));
        homeMetric(metrics, String.valueOf(BundledCatalog.fileCount(this) + StudyLibrary.current(this).length()), "cloud & files", () -> openWorkspace("Documents"));
        spacer(course, 12);
        LinearLayout heroBtns = new LinearLayout(this); heroBtns.setGravity(Gravity.CENTER_VERTICAL);
        Button pdfQuickBtn = button("Cloud PDFs", 0xffbceb78, 0xff0f172a);
        pdfQuickBtn.setTextSize(12);
        pdfQuickBtn.setOnClickListener(v -> openWorkspace("Documents"));
        heroBtns.addView(pdfQuickBtn, new LinearLayout.LayoutParams(0, dp(38), 1));
        heroBtns.addView(new View(this), new LinearLayout.LayoutParams(dp(8), 1));
        Button attQuickBtn = button("Attendance", 0x28ffffff, Color.WHITE);
        attQuickBtn.setTextSize(12);
        attQuickBtn.setOnClickListener(v -> openWorkspace("Attendance"));
        heroBtns.addView(attQuickBtn, new LinearLayout.LayoutParams(0, dp(38), 1));
        course.addView(heroBtns);
        spacer(pageBody, 16);
        sectionTitle(pageBody, "YOUR WORKSPACE");
        LinearLayout sections = new LinearLayout(this); sections.setGravity(Gravity.CENTER_VERTICAL);
        sections.setPadding(dp(4), dp(4), dp(4), dp(4)); sections.setBackground(rounded(0xffe9edf6, border, 17));
        pageBody.addView(sections, new LinearLayout.LayoutParams(-1, dp(48)));
        String[] names = {"Today", "Subjects", "Library", "Syllabus", "Links"};
        for (String name : names) {
            boolean selectedSection = name.equals(studySection);
            Button section = button(name, selectedSection ? Color.WHITE : Color.TRANSPARENT,
                    selectedSection ? ink : muted);
            section.setTextSize(11);
            if (selectedSection) {
                section.setBackground(rounded(Color.WHITE, border, 13));
                section.setElevation(dp(2));
            }
            section.setMinWidth(0);
            section.setMinimumWidth(0);
            section.setPadding(dp(2), 0, dp(2), 0);
            LinearLayout.LayoutParams sectionSpace = new LinearLayout.LayoutParams(0, dp(40), 1);
            sectionSpace.setMargins(dp(1), 0, dp(1), 0);
            sections.addView(section, sectionSpace);
            section.setOnClickListener(v -> { studySection = name; showSlides(PAGE_STUDY); });
        }
        spacer(pageBody, 15);
        if ("Today".equals(studySection)) renderEngineeringToday();
        else if ("Subjects".equals(studySection)) renderEngineeringSubjects();
        else if ("Syllabus".equals(studySection)) renderStudySyllabus();
        else if ("Links".equals(studySection)) renderStudyLinks();
        else renderStudyLibrarySection();
    }

    private LinearLayout hubToolTile(String icon, String label, String detail, int fg, int bg, Runnable action) {
        LinearLayout tile = new LinearLayout(this);
        tile.setOrientation(LinearLayout.VERTICAL);
        tile.setPadding(dp(14), dp(14), dp(14), dp(14));
        tile.setBackground(new RippleDrawable(ColorStateList.valueOf(Color.argb(30, 91, 91, 214)), rounded(Color.WHITE, border, 18), null));
        tile.setElevation(dp(2));
        tile.addView(iconTile(icon, bg, fg, 36, 11));
        spacer(tile, 10);
        tile.addView(text(label, 14, ink, true));
        spacer(tile, 2);
        tile.addView(text(detail, 11, muted, false));
        tile.setOnClickListener(v -> action.run());
        return tile;
    }

    private void showAffiliatedCollegesPicker(String universityName, String[] colleges) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(10), dp(16), dp(6));
        EditText searchIn = field("Search college under " + universityName + "...");
        box.addView(searchIn);
        spacer(box, 8);
        android.widget.ListView lv = new android.widget.ListView(this);
        String directOpt = "Use " + universityName + " directly";
        List<String> filtered = new ArrayList<>();
        java.util.Collections.addAll(filtered, colleges);
        filtered.add(directOpt);
        filtered.add("My college isn't listed");
        android.widget.ArrayAdapter<String> adapter = new android.widget.ArrayAdapter<>(
                this, android.R.layout.simple_list_item_1, filtered);
        lv.setAdapter(adapter);
        box.addView(lv, new LinearLayout.LayoutParams(-1, dp(360)));

        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("Colleges under " + universityName)
                .setView(box)
                .setNegativeButton("Back", null)
                .create();
        searchIn.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {
                String q = s.toString().trim().toLowerCase(Locale.ROOT);
                filtered.clear();
                for (String item : colleges) {
                    if (q.isEmpty() || item.toLowerCase(Locale.ROOT).contains(q)) filtered.add(item);
                }
                filtered.add(directOpt);
                filtered.add("My college isn't listed");
                adapter.notifyDataSetChanged();
            }
            @Override public void afterTextChanged(android.text.Editable s) { }
        });
        lv.setOnItemClickListener((parent, view, pos, id) -> {
            String chosen = filtered.get(pos);
            dlg.dismiss();
            if ("My college isn't listed".equals(chosen)) {
                askCustomInstitution();
                return;
            }
            String finalName = directOpt.equals(chosen) ? universityName : chosen;
            boolean isVtu = universityName.contains("(VTU)") || finalName.contains("(VTU)");
            Prefs.get(this).edit()
                    .putString("study_institution_name", finalName)
                    .putString("study_university", isVtu ? "vtu" : "local")
                    .apply();
            showSlides(PAGE_STUDY);
        });
        dlg.show();
    }

    private void askCustomInstitution() {
        EditText input = field("University or college name");
        input.setSingleLine(true);
        LinearLayout container = new LinearLayout(this);
        container.setPadding(dp(22), dp(8), dp(22), 0);
        container.addView(input, new LinearLayout.LayoutParams(-1, -2));
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Add your institution")
                .setMessage("You can use your timetable, subjects, notes and reminders now. The online syllabus catalog currently covers VTU only.")
                .setView(container)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", null).create();
        dialog.setOnShowListener(ignored -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String name = input.getText().toString().trim();
            if (name.length() < 3) { input.setError("Enter a name"); return; }
            Prefs.get(this).edit().putString("study_university", "local")
                    .putString("study_institution_name", name).apply();
            dialog.dismiss(); showSlides(PAGE_STUDY);
        }));
        dialog.show();
    }

    private void renderStudyLibrarySection() {
        LinearLayout materials = card(pageBody);
        materials.addView(text("My library", 20, ink, true)); spacer(materials, 6);
        materials.addView(text("Keep your own files and text notes by category and subject. Imported files stay on this device.", 14, muted, false)); spacer(materials, 9);
        renderPersonalLibrary(materials);
        spacer(materials, 8);
        Button tigrisDocsBtn = button("Open Shared & Cloud PDFs (Tigris)", 0xff0f172a, green);
        tigrisDocsBtn.setTextSize(13);
        materials.addView(tigrisDocsBtn);
        tigrisDocsBtn.setOnClickListener(v -> openWorkspace("Documents"));
        if (SupabaseClient.isSignedIn(this)) {
            spacer(materials, 8);
            Button cloudUpload = button("↑ Upload study file / image to Supabase cloud", 0xffeef2ff, accent);
            cloudUpload.setTextSize(13);
            materials.addView(cloudUpload);
            cloudUpload.setOnClickListener(v -> launchCloudUploadPicker());
        }
        spacer(pageBody, 13);
        sectionTitle(pageBody, "STUDY TOOLS");
        LinearLayout row1 = new LinearLayout(this);
        row1.addView(hubToolTile("spark", "Review cards", "Spaced repetition", 0xff4f46e5, 0xffeef2ff, () -> openWorkspace("Review cards")), new LinearLayout.LayoutParams(0, -2, 1));
        row1.addView(new View(this), new LinearLayout.LayoutParams(dp(10), 1));
        row1.addView(hubToolTile("study", "SGPA & CIE", "Grades & SEE target", 0xff059669, 0xffecfdf5, () -> openWorkspace("GPA & CIE")), new LinearLayout.LayoutParams(0, -2, 1));
        pageBody.addView(row1);
        spacer(pageBody, 10);

        LinearLayout row2 = new LinearLayout(this);
        row2.addView(hubToolTile("calendar", "Attendance", "Live % & What-If", 0xff0284c7, 0xfff0f9ff, () -> openWorkspace("Attendance")), new LinearLayout.LayoutParams(0, -2, 1));
        row2.addView(new View(this), new LinearLayout.LayoutParams(dp(10), 1));
        if (ResultsPortal.isEnabled(this)) {
            row2.addView(hubToolTile("check", "Exam results", "SGPA & backlogs", 0xffd97706, 0xfffffbeb, () -> openWorkspace("Results")), new LinearLayout.LayoutParams(0, -2, 1));
        } else {
            row2.addView(hubToolTile("clock", "Alarms", "Wake-up & quick timer", 0xffd97706, 0xfffffbeb, () -> openWorkspace("Alarms")), new LinearLayout.LayoutParams(0, -2, 1));
        }
        pageBody.addView(row2);
        spacer(pageBody, 10);

        LinearLayout row3 = new LinearLayout(this);
        if (ResultsPortal.isEnabled(this)) {
            row3.addView(hubToolTile("clock", "Alarms", "Wake-up & quick timer", 0xff7c3aed, 0xfff5f3ff, () -> openWorkspace("Alarms")), new LinearLayout.LayoutParams(0, -2, 1));
            row3.addView(new View(this), new LinearLayout.LayoutParams(dp(10), 1));
        }
        row3.addView(hubToolTile("book", "Import timetable", "CSV or JSON file", 0xff0d9488, 0xfff0fdfa, this::startTimetableImport), new LinearLayout.LayoutParams(0, -2, 1));
        if (!ResultsPortal.isEnabled(this)) {
            row3.addView(new View(this), new LinearLayout.LayoutParams(dp(10), 1));
            row3.addView(hubToolTile("spark", "Auto Wallpaper", "Live tasks & timetable", 0xff4f46e5, 0xffeef2ff, () -> openWorkspace("Auto Wallpaper")), new LinearLayout.LayoutParams(0, -2, 1));
        }
        pageBody.addView(row3);
        if (ResultsPortal.isEnabled(this)) {
            spacer(pageBody, 10);
            LinearLayout row4 = new LinearLayout(this);
            row4.addView(hubToolTile("spark", "Auto Wallpaper", "Live tasks & timetable", 0xff4f46e5, 0xffeef2ff, () -> openWorkspace("Auto Wallpaper")), new LinearLayout.LayoutParams(0, -2, 1));
            row4.addView(new View(this), new LinearLayout.LayoutParams(dp(10), 1));
            row4.addView(new View(this), new LinearLayout.LayoutParams(0, 1, 1));
            pageBody.addView(row4);
        }
        spacer(pageBody, 13);
        LinearLayout assistant = card(pageBody);
        assistant.addView(text("AI study assistant", 20, ink, true)); spacer(assistant, 6);
        assistant.addView(text("Work through a question, understand a concept or revise a note. Connect your assistant in Settings to begin.", 14, muted, false)); spacer(assistant, 9);
        Button askAi = button("Ask AI", ink, Color.WHITE); assistant.addView(askAi);
        askAi.setOnClickListener(v -> showSlides(PAGE_AI));
    }

    private void renderEngineeringToday() {
        AcademicExams.ensureImported(this);
        LocalDate today = LocalDate.now(), tomorrow = today.plusDays(1);
        LinearLayout quick = new LinearLayout(this); quick.setGravity(Gravity.CENTER_VERTICAL); pageBody.addView(quick);
        shortcut(quick, "focus", "Study focus", "Block distractions & lock in", PAGE_TODAY);
        LinearLayout plannerShortcut = shortcut(quick, "tasks", "My planner", "Tasks, exams and goals", PAGE_TASKS);
        plannerShortcut.setOnClickListener(v -> openWorkspace("Planner"));
        spacer(pageBody, 12);
        renderEngineeringQuickStrip();
        renderNextExamBanner(today);
        spacer(pageBody, 14);
        sectionTitle(pageBody, "ENGINEERING TOOLS");
        LinearLayout tRow1 = new LinearLayout(this);
        tRow1.addView(hubToolTile("calendar", "Attendance", "Live % & safe-bunk", 0xff0284c7, 0xfff0f9ff, () -> openWorkspace("Attendance")), new LinearLayout.LayoutParams(0, -2, 1));
        tRow1.addView(new View(this), new LinearLayout.LayoutParams(dp(10), 1));
        tRow1.addView(hubToolTile("study", "SGPA & CIE", "Grades & SEE target", 0xff059669, 0xffecfdf5, () -> openWorkspace("GPA & CIE")), new LinearLayout.LayoutParams(0, -2, 1));
        pageBody.addView(tRow1);
        spacer(pageBody, 10);
        LinearLayout tRow2 = new LinearLayout(this);
        tRow2.addView(hubToolTile("book", "Cloud PDFs", "185+ VTU materials", 0xff4f46e5, 0xffeef2ff, () -> openWorkspace("Documents")), new LinearLayout.LayoutParams(0, -2, 1));
        tRow2.addView(new View(this), new LinearLayout.LayoutParams(dp(10), 1));
        if (ResultsPortal.isEnabled(this)) {
            tRow2.addView(hubToolTile("check", "Exam results", "Marks & backlogs", 0xffd97706, 0xfffffbeb, () -> openWorkspace("Results")), new LinearLayout.LayoutParams(0, -2, 1));
        } else {
            tRow2.addView(hubToolTile("spark", "Review cards", "Spaced repetition", 0xffd97706, 0xfffffbeb, () -> openWorkspace("Review cards")), new LinearLayout.LayoutParams(0, -2, 1));
        }
        pageBody.addView(tRow2);
        spacer(pageBody, 10);
        LinearLayout tRow3 = new LinearLayout(this);
        tRow3.addView(hubToolTile("spark", "Auto Wallpaper", "Live tasks & schedule", 0xff7c3aed, 0xfff5f3ff, () -> openWorkspace("Auto Wallpaper")), new LinearLayout.LayoutParams(0, -2, 1));
        tRow3.addView(new View(this), new LinearLayout.LayoutParams(dp(10), 1));
        tRow3.addView(hubToolTile("clock", "Alarms & Sleep", "Wake-up & routine", 0xff0d9488, 0xfff0fdfa, () -> openWorkspace("Alarms")), new LinearLayout.LayoutParams(0, -2, 1));
        pageBody.addView(tRow3);
        spacer(pageBody, 14);

        LinearLayout classes = card(pageBody);
        JSONArray slots = EngineeringPlanner.today(this, today);
        LinearLayout classHeading = new LinearLayout(this); classHeading.setGravity(Gravity.CENTER_VERTICAL); classes.addView(classHeading);
        LinearLayout classWords = new LinearLayout(this); classWords.setOrientation(LinearLayout.VERTICAL);
        classWords.addView(text("Today's classes", 20, ink, true)); spacer(classWords, 4);
        classWords.addView(text(today.format(DateTimeFormatter.ofPattern("EEEE, d MMM", Locale.getDefault())), 12, muted, false));
        classHeading.addView(classWords, new LinearLayout.LayoutParams(0, -2, 1));
        classHeading.addView(pill(slots.length() == 0 ? "NO CLASSES" : slots.length() + (slots.length() == 1 ? " CLASS" : " CLASSES"),
                slots.length() == 0 ? 0xffeef1f7 : 0xffeeebfc, slots.length() == 0 ? muted : accent));
        if (slots.length() == 0) {
            spacer(classes, 18);
            LinearLayout empty = new LinearLayout(this); empty.setGravity(Gravity.CENTER_VERTICAL);
            empty.setPadding(dp(13), dp(13), dp(13), dp(13)); empty.setBackground(rounded(0xfff5f7fb, Color.TRANSPARENT, 16));
            empty.addView(iconTile("calendar", 0xffe9f5dc, 0xff4f7a3b, 40, 13));
            LinearLayout emptyWords = new LinearLayout(this); emptyWords.setOrientation(LinearLayout.VERTICAL); emptyWords.setPadding(dp(12), 0, 0, 0);
            emptyWords.addView(text(TodayClassesWidget.emptyDayText(this, today), 15, ink, true)); spacer(emptyWords, 4);
            emptyWords.addView(text(TodayClassesWidget.nextClassDayText(this, today), 12, muted, false)); empty.addView(emptyWords);
            classes.addView(empty);
        }
        else for (JSONObject slot : sortedSlots(slots)) addClassRow(classes, slot, false);
        spacer(classes, 15);
        LinearLayout classActions = new LinearLayout(this); classActions.setGravity(Gravity.CENTER_VERTICAL); classes.addView(classActions);
        Button edit = button("Timetable", 0xfff0eefb, ink); classActions.addView(edit, new LinearLayout.LayoutParams(0, dp(48), 1));
        edit.setOnClickListener(v -> chooseTimetableDay(AcademicHolidays.effectiveTimetableDay(this, today)));
        View actionGap = new View(this); classActions.addView(actionGap, new LinearLayout.LayoutParams(dp(8), 1));
        Button calendar = button("Calendar", accent, Color.WHITE); classActions.addView(calendar, new LinearLayout.LayoutParams(0, dp(48), 1));
        calendar.setOnClickListener(v -> openWorkspace("Calendar"));
        if (shouldShowClassesWidgetHint(this)) {
            spacer(classes, 10);
            LinearLayout widgetHint = new LinearLayout(this);
            widgetHint.setGravity(Gravity.CENTER_VERTICAL);
            widgetHint.setPadding(dp(11), dp(8), dp(8), dp(8));
            widgetHint.setBackground(rounded(0xfff7f8fc, Color.TRANSPARENT, 12));
            TextView hintText = text("Home screen widget", 12, muted, false);
            widgetHint.addView(hintText, new LinearLayout.LayoutParams(0, -2, 1));
            TextView addChip = pill("+ Add widget", 0xffeeebfc, accent);
            addChip.setOnClickListener(v -> pinTodayClassesWidget());
            widgetHint.addView(addChip);
            TextView dismissHint = text("  ✕", 13, muted, false);
            dismissHint.setPadding(dp(6), dp(2), dp(6), dp(2));
            dismissHint.setOnClickListener(v -> {
                Prefs.get(this).edit().putBoolean("hide_classes_widget_hint_v1", true).apply();
                showSlides(PAGE_STUDY);
            });
            widgetHint.addView(dismissHint);
            classes.addView(widgetHint);
        }

        JSONArray next = EngineeringPlanner.today(this, tomorrow);
        List<JSONObject> tomorrowLabs = new ArrayList<>();
        for (JSONObject slot : sortedSlots(next)) if (slot.optBoolean("lab")) tomorrowLabs.add(slot);
        String tomorrowHoliday = WorkspaceData.holidayName(this, tomorrow);
        if (!tomorrowLabs.isEmpty() || !tomorrowHoliday.isEmpty()) {
            spacer(pageBody, 12);
            LinearLayout labCard = card(pageBody); labCard.setBackground(rounded(0xfffff7e8, 0xffffe3ad, 20));
            labCard.addView(text(tomorrowHoliday.isEmpty() ? "Prepare for tomorrow" : "Tomorrow is a holiday", 18, ink, true)); spacer(labCard, 5);
            labCard.addView(text(tomorrow.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault())), 12, muted, false));
            if (!tomorrowHoliday.isEmpty()) {
                spacer(labCard, 10); labCard.addView(text(tomorrowHoliday + " · no timetable will be shown.", 14, ink, true));
            }
            for (JSONObject slot : tomorrowLabs) {
                spacer(labCard, 11);
                labCard.addView(text(slot.optString("title") + "  ·  " + classTime(slot), 15, ink, true));
                labCard.addView(text("Finish your record and check whether a signature is needed.", 12, muted, false));
                Button plan = button("Add lab reminder", Color.WHITE, ink); spacer(labCard, 7); labCard.addView(plan);
                JSONObject subject = subjectForSlot(slot);
                plan.setOnClickListener(v -> new WorkspaceScreens(this).editTask(null, subject, this::refreshActiveScreen));
            }
        }

        spacer(pageBody, 12);
        LinearLayout dueCard = card(pageBody);
        LinearLayout dueHeading = new LinearLayout(this); dueHeading.setGravity(Gravity.CENTER_VERTICAL); dueCard.addView(dueHeading);
        dueHeading.addView(text("Next tasks", 19, ink, true), new LinearLayout.LayoutParams(0, -2, 1));
        TextView plannerLink = pill("OPEN PLANNER", 0xffeeebfc, accent); plannerLink.setFocusable(true); plannerLink.setContentDescription("Open study planner");
        plannerLink.setOnClickListener(v -> openWorkspace("Planner")); dueHeading.addView(plannerLink);
        List<JSONObject> pending = WorkspaceData.sortedTasks(this, false);
        int visible = Math.min(3, pending.size());
        if (visible == 0) {
            spacer(dueCard, 14); dueCard.addView(text("You're clear. Add one small task for your next study session.", 14, muted, false));
            spacer(dueCard, 10); Button add = button("+ Add study task", 0xfff0eefb, ink); dueCard.addView(add);
            add.setOnClickListener(v -> new WorkspaceScreens(this).editTask(null, null, this::refreshActiveScreen));
        } else for (int i = 0; i < visible; i++) {
            JSONObject task = pending.get(i); LocalDate due = parseDue(task.optString("due"));
            String when = due == null ? "No date" : due.isBefore(today) ? "Overdue" : due.equals(today) ? "Today" : due.equals(tomorrow) ? "Tomorrow" : due.format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()));
            spacer(dueCard, 11);
            LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(dp(12), dp(10), dp(12), dp(10));
            row.setBackground(rounded(0xfff7f8fc, Color.TRANSPARENT, 14)); dueCard.addView(row);
            boolean overdue = "Overdue".equals(when);
            row.addView(pill(when.toUpperCase(Locale.getDefault()), overdue ? 0xffffe8e3 : 0xffe9f5dc, overdue ? 0xffa13e2d : 0xff47733c));
            TextView taskTitle = text(task.optString("title"), 14, ink, true); taskTitle.setPadding(dp(11), 0, 0, 0); row.addView(taskTitle, new LinearLayout.LayoutParams(0, -2, 1));
            row.addView(new BrandIcon(this, "arrow", muted), new LinearLayout.LayoutParams(dp(17), dp(17)));
            row.setOnClickListener(v -> new WorkspaceScreens(this).taskDetails(task, this::refreshActiveScreen)); row.setFocusable(true);
        }

        JSONObject attSnap = AttendancePortal.snapshot(this);
        if (attSnap.optLong("updatedAt", 0L) > 0) {
            spacer(pageBody, 12);
            LinearLayout attCard = card(pageBody);
            int pct = attSnap.optInt("overallPercent", 0);
            int att = attSnap.optInt("attended", 0);
            int tot = attSnap.optInt("total", 0);
            int need = AttendancePortal.classesNeededFor75(att, tot);
            int buf = AttendancePortal.safeBunkBuffer(att, tot);
            LinearLayout attHead = new LinearLayout(this); attHead.setGravity(Gravity.CENTER_VERTICAL);
            attHead.addView(text("ATTENDANCE", 10, accent, true), new LinearLayout.LayoutParams(0, -2, 1));
            attHead.addView(pill(pct + "% · " + att + "/" + tot,
                    need > 0 ? 0xffffe8e3 : buf == 0 ? 0xfffff3cd : 0xffe9f5dc,
                    need > 0 ? 0xffa13e2d : buf == 0 ? 0xff8a6100 : 0xff3f6d2b));
            attCard.addView(attHead);
            spacer(attCard, 6);
            String marginMsg = need > 0 ? "Below 75% — attend next " + need + " classes"
                    : buf == 0 ? "At 75% edge — 0 safe absences left"
                    : "Safe for 75% rule · +" + buf + " buffer";
            attCard.addView(text(marginMsg + "\nLast refreshed: " + AttendancePortal.formatTimestamp(attSnap.optLong("updatedAt", 0L)), 12, muted, false));
            spacer(attCard, 10);
            LinearLayout attBtns = new LinearLayout(this);
            Button openAtt = button("View & sync attendance", ink, Color.WHITE);
            attBtns.addView(openAtt, new LinearLayout.LayoutParams(0, dp(40), 1));
            openAtt.setOnClickListener(v -> openWorkspace("Attendance"));
            View gap = new View(this); attBtns.addView(gap, new LinearLayout.LayoutParams(dp(8), 1));
            Button portalBtn = button("Portal ↗", 0xfff0eefb, ink);
            attBtns.addView(portalBtn);
            portalBtn.setOnClickListener(v -> AttendancePortal.openDirect(this));
            attCard.addView(attBtns);
        }

        spacer(pageBody, 12);
        LinearLayout utilities = card(pageBody); utilities.setPadding(dp(16), dp(3), dp(16), dp(3));
        StudyAlarms.NextAlarm nextAlarm = StudyAlarms.nextScheduled(this, java.time.ZonedDateTime.now());
        String alarmDetail = nextAlarm == null
                ? "Off · tap to set wake-up or study alarms"
                : "Next: " + StudyAlarms.formatTime(nextAlarm.alarm.optInt("hour", 7), nextAlarm.alarm.optInt("minute", 0))
                + " · " + nextAlarm.alarm.optString("label", "Study alarm");
        settingsRow(utilities, "clock", "Wake-up & study alarms", alarmDetail, () -> openWorkspace("Alarms"));
        boolean remindersOn = Prefs.get(this).getBoolean("engineering_alerts_enabled", false);
        String reminderDetail = remindersOn ? "On · " + formatTime(Prefs.get(this).getInt("engineering_alert_minute", 1080)) : "Off · tap to configure";
        settingsRow(utilities, "clock", "Daily study reminders", reminderDetail, this::showEngineeringReminderSettings);
        settingsRow(utilities, "book", "Subjects and books", EngineeringPlanner.subjects(this).size() + " subjects in this semester", () -> { studySection = "Subjects"; showSlides(PAGE_STUDY); });
        settingsRow(utilities, "spark", "SGPA & CIE calculator", "Simulate grades, credits and target CGPA", () -> openWorkspace("GPA & CIE"));
        settingsRow(utilities, "check", "Daily study routine", DisciplineHabits.doneTodayCount(this, today) + " of " + DisciplineHabits.totalCount(this) + " completed today", () -> openWorkspace("Habits"));
        String attDetail = attSnap.optLong("updatedAt", 0) > 0
                ? attSnap.optInt("overallPercent", 0) + "% (" + attSnap.optInt("attended", 0) + "/" + attSnap.optInt("total", 0)
                + ") · Updated " + AttendancePortal.formatTimestamp(attSnap.optLong("updatedAt", 0))
                : "Auto-syncs when opened · tap to view";
        settingsRow(utilities, "calendar", "Attendance", attDetail, () -> openWorkspace("Attendance"));
        if (ResultsPortal.isEnabled(this)) {
            JSONObject resSnap = ResultsPortal.snapshot(this);
            String resDetail = resSnap.optLong("updatedAt", 0L) > 0
                    ? String.format(Locale.US, "CGPA %.2f · %d backlogs · Updated %s",
                    resSnap.optDouble("cgpa", 0), resSnap.optInt("backlogs", 0),
                    AttendancePortal.formatTimestamp(resSnap.optLong("updatedAt", 0L)))
                    : "Manual sync only · tap to view & sync";
            settingsRow(utilities, "spark", "Exam results", resDetail, () -> openWorkspace("Results"));
        }

        if (EngineeringPlanner.suppliedProfile(this)) {
            spacer(pageBody, 12); TextView source = text("Timetable imported from your supplied AIML Semester 3 schedule.", 11, muted, false); source.setGravity(Gravity.CENTER); pageBody.addView(source);
        }
    }

    private void renderEngineeringQuickStrip() {
        HorizontalScrollView stripScroll = new HorizontalScrollView(this);
        stripScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout strip = new LinearLayout(this);
        stripScroll.addView(strip);
        pageBody.addView(stripScroll);

        JSONArray gpaList = GpaCalculator.subjects(this);
        String gpaLabel = gpaList.length() > 0
                ? String.format(Locale.US, "SGPA %.2f", GpaCalculator.calculateSgpa(gpaList))
                : "SGPA & CIE";
        addQuickChip(strip, gpaLabel, () -> openWorkspace("GPA & CIE"));

        JSONArray allCards = WorkspaceData.read(this, "cards");
        int dueCards = 0;
        for (int i = 0; i < allCards.length(); i++) {
            JSONObject c = allCards.optJSONObject(i);
            if (c == null) continue;
            try { if (!LocalDate.parse(c.optString("due")).isAfter(LocalDate.now())) dueCards++; }
            catch (Exception ignored) { dueCards++; }
        }
        addQuickChip(strip, dueCards > 0 ? "Flashcards (" + dueCards + " due)" : "Flashcards", () -> openWorkspace("Review cards"));
        StudyAlarms.NextAlarm nextAlarm = StudyAlarms.nextScheduled(this, java.time.ZonedDateTime.now());
        String alarmChip = nextAlarm == null ? "Alarms" : "Alarm " + StudyAlarms.formatTime(nextAlarm.alarm.optInt("hour", 7), nextAlarm.alarm.optInt("minute", 0));
        addQuickChip(strip, alarmChip, () -> openWorkspace("Alarms"));
        JSONObject snap = AttendancePortal.snapshot(this);
        int snapPct = snap.optInt("overallPercent", -1);
        addQuickChip(strip, snapPct >= 0 ? "Attendance " + snapPct + "%" : "Attendance", () -> openWorkspace("Attendance"));
        if (ResultsPortal.isEnabled(this)) {
            JSONObject resSnapChip = ResultsPortal.snapshot(this);
            double resCgpa = resSnapChip.optDouble("cgpa", -1);
            addQuickChip(strip, resCgpa >= 0 ? String.format(Locale.US, "CGPA %.2f", resCgpa) : "Results", () -> openWorkspace("Results"));
        }
        addQuickChip(strip, "Study routine", () -> openWorkspace("Habits"));
        addQuickChip(strip, "Cloud PDFs", () -> openWorkspace("Documents"));
        addQuickChip(strip, SupabaseClient.isSignedIn(this) ? "Classmates" : "Cloud & Classmates", () -> openWorkspace("Cloud account"));
        addQuickChip(strip, "Ask AI", () -> showSlides(PAGE_AI));
    }

    private void addQuickChip(LinearLayout parent, String label, Runnable action) {
        Button chip = button(label, Color.WHITE, ink);
        chip.setTextSize(12);
        chip.setPadding(dp(15), dp(8), dp(15), dp(8));
        chip.setBackground(new RippleDrawable(ColorStateList.valueOf(Color.argb(30, 91, 91, 214)), rounded(Color.WHITE, border, 20), null));
        chip.setElevation(dp(1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, dp(40));
        lp.setMargins(0, 0, dp(8), 0);
        parent.addView(chip, lp);
        chip.setOnClickListener(v -> action.run());
    }

    private void renderNextExamBanner(LocalDate today) {
        JSONObject nextExam = null;
        long daysLeft = Long.MAX_VALUE;
        for (JSONObject task : WorkspaceData.sortedTasks(this, false)) {
            if (!"Exam".equals(task.optString("kind"))) continue;
            LocalDate due = parseDue(task.optString("due"));
            if (due == null || due.isBefore(today)) continue;
            long diff = java.time.temporal.ChronoUnit.DAYS.between(today, due);
            if (diff <= 14 && diff < daysLeft) {
                daysLeft = diff;
                nextExam = task;
            }
        }
        if (nextExam == null) return;
        spacer(pageBody, 12);
        LinearLayout examCard = card(pageBody);
        examCard.setBackground(rounded(0xffeeebfc, 0xffd5cefa, 18));
        examCard.setPadding(dp(15), dp(13), dp(15), dp(13));
        LinearLayout row = new LinearLayout(this);
        row.setGravity(Gravity.CENTER_VERTICAL);
        String badge = daysLeft == 0 ? "EXAM TODAY" : daysLeft == 1 ? "EXAM TOMORROW" : "EXAM IN " + daysLeft + "D";
        row.addView(pill(badge, accent, Color.WHITE));
        TextView title = text(nextExam.optString("title"), 14, ink, true);
        title.setPadding(dp(10), 0, 0, 0);
        row.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(new BrandIcon(this, "arrow", accent), new LinearLayout.LayoutParams(dp(16), dp(16)));
        examCard.addView(row);
        JSONObject examRef = nextExam;
        examCard.setFocusable(true);
        examCard.setOnClickListener(v -> new WorkspaceScreens(this).taskDetails(examRef, this::refreshActiveScreen));
    }

    private void showEngineeringReminderSettings() {
        LinearLayout form = new LinearLayout(this); form.setOrientation(LinearLayout.VERTICAL); form.setPadding(dp(20), dp(8), dp(20), dp(4));
        Switch notify = new Switch(this); notify.setText("Daily lab and deadline reminders"); notify.setTextColor(ink); notify.setTextSize(15);
        notify.setChecked(Prefs.get(this).getBoolean("engineering_alerts_enabled", false)); form.addView(notify); spacer(form, 12);
        int[] minute = {Prefs.get(this).getInt("engineering_alert_minute", 1080)};
        Button alertTime = button("Reminder time  ·  " + formatTime(minute[0]), 0xfff0eefb, ink); form.addView(alertTime);
        alertTime.setOnClickListener(v -> new TimePickerDialog(this, (picker, h, m) -> {
            minute[0] = h * 60 + m; alertTime.setText("Reminder time  ·  " + formatTime(minute[0]));
        }, minute[0] / 60, minute[0] % 60, false).show());
        spacer(form, 10); form.addView(text("Semestra reminds you about tomorrow's labs and nearby subject deadlines.", 12, muted, false));
        spacer(form, 8);
        Button fixAlarms = button("Alarm & battery settings (" + AlarmReliability.readyCoreChecks(this) + "/" + AlarmReliability.totalCoreChecks() + " ready)", 0xfff0eefb, ink);
        form.addView(fixAlarms);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Study reminders").setView(form).setNegativeButton("Cancel", null)
                .setNeutralButton("Wake-up alarms", (d, w) -> openWorkspace("Alarms"))
                .setPositiveButton("Save", (d, which) -> {
                    Prefs.get(this).edit().putBoolean("engineering_alerts_enabled", notify.isChecked())
                            .putInt("engineering_alert_minute", minute[0]).apply();
                    if (notify.isChecked()) {
                        if (EngineeringReminderAlarm.permissionNeeded(this)) EngineeringReminderAlarm.requestPermission(this);
                        EngineeringReminderAlarm.schedule(this);
                    } else EngineeringReminderAlarm.cancel(this);
                    showSlides(PAGE_STUDY);
                }).create();
        fixAlarms.setOnClickListener(v -> { dialog.dismiss(); openWorkspace("Alarm & reliability"); });
        dialog.show();
    }

    private void renderEngineeringSubjects() {
        LinearLayout hero = card(pageBody);
        hero.setBackground(rounded(0xff1b445c, Color.TRANSPARENT, 20));
        hero.addView(text("My Subjects & Books", 20, Color.WHITE, true)); spacer(hero, 5);
        hero.addView(text("Tap any subject card to open its syllabus, study notes, personal books, and deadline reminders.", 13, 0xffd5e6f2, false));
        spacer(hero, 12);
        Button add = button("+ Add custom subject", 0xff2b6e4f, Color.WHITE); hero.addView(add);
        add.setOnClickListener(v -> addPersonalSubject());
        spacer(pageBody, 12);
        List<JSONObject> subjects = EngineeringPlanner.subjects(this);
        if (subjects.isEmpty()) {
            LinearLayout empty = card(pageBody);
            empty.addView(text("No subjects yet. Add one above or connect your syllabus catalog.", 14, muted, false));
            return;
        }
        JSONArray files = StudyLibrary.current(this);
        for (int sIdx = 0; sIdx < subjects.size(); sIdx++) {
            JSONObject subject = subjects.get(sIdx);
            String code = subject.optString("code"), name = subject.optString("name");
            JSONArray materials = subject.optJSONArray("materials");
            int matCount = materials == null ? 0 : materials.length();
            int books = 0;
            for (int i = 0; i < files.length(); i++) {
                JSONObject file = files.optJSONObject(i);
                if (file != null && "Books".equals(file.optString("category")) && matchesSubject(file.optString("subject"), code, name)) books++;
            }
            int[] palette = subjectPalette(code, sIdx);
            LinearLayout cardView = new LinearLayout(this);
            cardView.setOrientation(LinearLayout.HORIZONTAL);
            cardView.setGravity(Gravity.CENTER_VERTICAL);
            cardView.setBackground(rounded(palette[1], palette[2], 18));
            cardView.setPadding(dp(12), dp(12), dp(14), dp(12));
            View bar = new View(this);
            bar.setBackground(rounded(palette[0], Color.TRANSPARENT, 6));
            cardView.addView(bar, new LinearLayout.LayoutParams(dp(4), dp(50)));
            LinearLayout body = new LinearLayout(this);
            body.setOrientation(LinearLayout.VERTICAL);
            body.setPadding(dp(12), 0, dp(8), 0);
            LinearLayout top = new LinearLayout(this);
            top.setGravity(Gravity.CENTER_VERTICAL);
            if (!code.isEmpty()) {
                top.addView(pill(code, palette[0], Color.WHITE));
                top.addView(new View(this), new LinearLayout.LayoutParams(dp(8), 1));
            }
            if (matCount > 0) top.addView(pill(matCount + " FILES", Color.WHITE, palette[0]));
            int modReady = ModuleProgress.completedCount(this, code.isEmpty() ? name : code);
            if (modReady > 0) {
                top.addView(new View(this), new LinearLayout.LayoutParams(dp(6), 1));
                top.addView(pill(modReady + "/5 READY", 0xffdeedce, 0xff2b5b49));
            }
            if (!code.isEmpty() || matCount > 0) {
                body.addView(top);
                spacer(body, 5);
            }
            body.addView(text(name, 15, ink, true));
            spacer(body, 3);
            String bookLabel = books == 0 ? "Tap for syllabus, notes & QPs" : books + (books == 1 ? " personal book" : " personal books") + " · Tap to open";
            body.addView(text(bookLabel, 12, muted, false));
            cardView.addView(body, new LinearLayout.LayoutParams(0, -2, 1));
            cardView.addView(text("›", 20, palette[0], true));
            cardView.setOnClickListener(v -> showSubjectDetails(subject));
            pageBody.addView(cardView, new LinearLayout.LayoutParams(-1, -2));
            spacer(pageBody, 10);
        }
    }

    private boolean matchesSubject(String assigned, String code, String name) {
        String value = assigned.trim();
        return !value.isEmpty() && ((!code.isEmpty() && value.equalsIgnoreCase(code)) || value.equalsIgnoreCase(name));
    }

    private void addPersonalSubject() {
        LinearLayout form = new LinearLayout(this); form.setOrientation(LinearLayout.VERTICAL); form.setPadding(dp(16), dp(8), dp(16), dp(8));
        EditText name = field("Subject name"); form.addView(name); spacer(form, 8);
        EditText code = field("Course code (optional)"); form.addView(code);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle("Add subject").setView(form).setNegativeButton("Cancel", null)
                .setPositiveButton("Add", null).create();
        dialog.setOnShowListener(shown -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                    String title = name.getText().toString().trim(), number = code.getText().toString().trim();
                    if (title.isEmpty() || title.length() > 100 || number.length() > 30) { Toast.makeText(this, "Enter a subject name up to 100 characters.", Toast.LENGTH_LONG).show(); return; }
                    JSONArray saved = EngineeringPlanner.personalSubjects(this);
                    if (saved.length() >= 100) { Toast.makeText(this, "Subject list is full.", Toast.LENGTH_LONG).show(); return; }
                    JSONObject item = new JSONObject();
                    try { item.put("name", title).put("code", number); saved.put(item); EngineeringPlanner.saveSubjects(this, saved); dialog.dismiss(); showSlides(PAGE_STUDY); }
                    catch (JSONException ignored) { }
                }));
        dialog.show();
    }

    private List<JSONObject> sortedSlots(JSONArray entries) {
        List<JSONObject> slots = new ArrayList<>();
        for (int i = 0; i < entries.length(); i++) {
            JSONObject item = entries.optJSONObject(i); if (item != null) slots.add(item);
        }
        slots.sort(Comparator.comparingInt(item -> item.optInt("start")));
        return slots;
    }
    private String classTime(JSONObject item) { return clockTime(item.optInt("start")) + " – " + clockTime(item.optInt("end")); }
    private String clockTime(int minutes) { return String.format(Locale.getDefault(), "%d:%02d %s", (minutes / 60 + 11) % 12 + 1, minutes % 60, minutes < 720 ? "AM" : "PM"); }
    private void addClassRow(LinearLayout parent, JSONObject slot, boolean editable) {
        LinearLayout line = new LinearLayout(this); line.setGravity(Gravity.CENTER_VERTICAL);
        spacer(parent, 10); parent.addView(line);
        int nowMin = LocalTime.now().getHour() * 60 + LocalTime.now().getMinute();
        int start = slot.optInt("start"), end = slot.optInt("end");
        boolean live = !editable && start <= nowMin && nowMin < end;
        boolean ended = !editable && end <= nowMin;
        if (live) {
            line.setPadding(dp(10), dp(8), dp(10), dp(8));
            line.setBackground(rounded(0xffedf5e7, 0xffcfe3be, 12));
        }
        String timeText = editable ? classTime(slot) : clockTime(start) + "\n" + clockTime(end);
        TextView time = text(timeText, 12, live ? 0xff3f6d2b : muted, true);
        line.addView(time, new LinearLayout.LayoutParams(dp(editable ? 112 : 76), -2));
        String title = slot.optString("title") + (slot.optBoolean("lab") ? " · LAB" : "");
        TextView subject = text(title, 14, ended ? muted : ink, !ended);
        line.addView(subject, new LinearLayout.LayoutParams(0, -2, 1));
        if (live) {
            line.addView(pill("NOW · " + (end - nowMin) + "m", 0xffdeedce, 0xff3f6d2b));
        }
        if (editable) {
            Button edit = button("Edit", 0xfff0eefb, ink); line.addView(edit);
            edit.setOnClickListener(v -> showTimetableClassEditor(slot.optInt("day"), slot));
        } else {
            line.setFocusable(true);
            line.setOnClickListener(v -> showClassQuickActions(slot));
        }
    }

    private void showClassQuickActions(JSONObject slot) {
        String title = slot.optString("title", "Class");
        JSONObject subject = subjectForSlot(slot);
        String[] actions = {
                "Focus on " + title,
                "Open subject files & notes",
                "Add assignment or lab task"
        };
        new AlertDialog.Builder(this).setTitle(title + " · " + classTime(slot))
                .setItems(actions, (d, which) -> {
                    if (which == 0) {
                        Prefs.get(this).edit()
                                .putString("focus_context_subject", subject.optString("name", title))
                                .putString("focus_context_profile", StudyCatalog.selectionKey(this))
                                .remove("focus_context_task")
                                .remove("focus_context_title").apply();
                        showSlides(PAGE_TODAY);
                    } else if (which == 1) {
                        showSubjectDetails(subject);
                    } else {
                        new WorkspaceScreens(this).editTask(null, subject, this::refreshActiveScreen);
                    }
                }).setNegativeButton("Close", null).show();
    }
    private void chooseTimetableDay(int selectedDay) {
        String[] days = {"Monday", "Tuesday", "Wednesday", "Thursday", "Friday", "Saturday", "Sunday"};
        new AlertDialog.Builder(this).setTitle("Weekly timetable").setSingleChoiceItems(days, selectedDay - 1, (dialog, which) -> {
            dialog.dismiss(); showTimetableDay(which + 1);
        }).setNegativeButton("Close", null).show();
    }
    private void showTimetableDay(int day) {
        if (activeTimetableDialog != null) { activeTimetableDialog.dismiss(); activeTimetableDialog = null; }
        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this); content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(10), dp(18), dp(10)); scroll.addView(content);
        JSONArray all = EngineeringPlanner.timetable(this), matching = new JSONArray();
        for (int i = 0; i < all.length(); i++) {
            JSONObject item = all.optJSONObject(i);
            if (item != null && item.optInt("day") == day) matching.put(item);
        }
        if (matching.length() == 0) content.addView(text("No classes saved for this day.", 14, muted, false));
        for (JSONObject slot : sortedSlots(matching)) addClassRow(content, slot, true);
        spacer(content, 15);
        Button add = button("+ Add class or lab", ink, Color.WHITE); content.addView(add);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(DayOfWeek.of(day).getDisplayName(java.time.format.TextStyle.FULL, Locale.getDefault()))
                .setView(scroll).setNegativeButton("Close", null).setNeutralButton("Choose another day", (d, w) -> chooseTimetableDay(day)).create();
        activeTimetableDialog = dialog;
        dialog.setOnDismissListener(ignored -> { if (activeTimetableDialog == dialog) activeTimetableDialog = null; });
        add.setOnClickListener(v -> { dialog.dismiss(); showTimetableClassEditor(day, null); });
        dialog.show();
    }
    private void showTimetableClassEditor(int day, JSONObject existing) {
        if (activeTimetableDialog != null) { activeTimetableDialog.dismiss(); activeTimetableDialog = null; }
        LinearLayout form = new LinearLayout(this); form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(16), dp(8), dp(16), dp(8));
        EditText name = field("Class name, e.g. DSA Lab"); name.setText(existing == null ? "" : existing.optString("title")); form.addView(name); spacer(form, 8);
        EditText code = field("Subject code (optional)"); code.setText(existing == null ? "" : existing.optString("code")); form.addView(code); spacer(form, 8);
        int[] start = {existing == null ? 540 : existing.optInt("start", 540)};
        int[] end = {existing == null ? 595 : existing.optInt("end", 595)};
        Button startButton = button("Starts " + clockTime(start[0]), 0xfff0eefb, ink); form.addView(startButton);
        startButton.setOnClickListener(v -> new TimePickerDialog(this, (view, hour, minute) -> {
            start[0] = hour * 60 + minute; startButton.setText("Starts " + clockTime(start[0]));
        }, start[0] / 60, start[0] % 60, false).show());
        spacer(form, 8);
        Button endButton = button("Ends " + clockTime(end[0]), 0xfff0eefb, ink); form.addView(endButton);
        endButton.setOnClickListener(v -> new TimePickerDialog(this, (view, hour, minute) -> {
            end[0] = hour * 60 + minute; endButton.setText("Ends " + clockTime(end[0]));
        }, end[0] / 60, end[0] % 60, false).show());
        Switch lab = new Switch(this); lab.setText("This is a lab"); lab.setChecked(existing != null && existing.optBoolean("lab")); form.addView(lab);
        Switch subject = new Switch(this); subject.setText("Show in Subjects"); subject.setChecked(existing == null || existing.optBoolean("subject", true)); form.addView(subject);
        AlertDialog.Builder builder = new AlertDialog.Builder(this).setTitle(existing == null ? "Add class" : "Edit class")
                .setView(form).setNegativeButton("Cancel", null)
                .setPositiveButton("Save", null);
        if (existing != null) builder.setNeutralButton("Delete", (d, w) -> new AlertDialog.Builder(this).setTitle("Delete this class?")
                .setNegativeButton("Cancel", null).setPositiveButton("Delete", (confirm, ignored) -> {
                    JSONArray all = EngineeringPlanner.timetable(this), saved = new JSONArray();
                    for (int i = 0; i < all.length(); i++) {
                        JSONObject item = all.optJSONObject(i);
                        if (item != null && !item.optString("id").equals(existing.optString("id"))) saved.put(item);
                    }
                    EngineeringPlanner.saveTimetable(this, saved); showSlides(PAGE_STUDY); showTimetableDay(day);
                }).show());
        AlertDialog dialog = builder.create();
        dialog.setOnShowListener(shown -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String title = name.getText().toString().trim(), number = code.getText().toString().trim();
            if (title.isEmpty() || title.length() > 100 || number.length() > 30 || end[0] <= start[0]) {
                Toast.makeText(this, "Enter a class name and an end time after the start time.", Toast.LENGTH_LONG).show(); return;
            }
            JSONArray all = EngineeringPlanner.timetable(this), saved = new JSONArray();
            if (all.length() >= 100 && existing == null) { Toast.makeText(this, "Timetable is full.", Toast.LENGTH_LONG).show(); return; }
            for (int i = 0; i < all.length(); i++) {
                JSONObject item = all.optJSONObject(i);
                if (item != null && (existing == null || !item.optString("id").equals(existing.optString("id")))) saved.put(item);
            }
            saved.put(EngineeringPlanner.newClass(day, start[0], end[0], title, number, lab.isChecked(), subject.isChecked()));
            EngineeringPlanner.saveTimetable(this, saved); dialog.dismiss(); showSlides(PAGE_STUDY); showTimetableDay(day);
        }));
        dialog.show();
    }
    private JSONObject subjectForSlot(JSONObject slot) {
        String code = slot.optString("code"), name = slot.optString("title");
        for (JSONObject item : EngineeringPlanner.subjects(this)) {
            if (matchesSubject(code, item.optString("code"), item.optString("name"))
                    || matchesSubject(name, item.optString("code"), item.optString("name"))) return item;
        }
        JSONObject result = new JSONObject();
        try { result.put("code", code).put("name", name); } catch (JSONException ignored) { }
        return result;
    }

    private void renderStudySyllabus() {
        if (!StudyCatalog.isVtu(this)) {
            LinearLayout local = card(pageBody);
            local.addView(text("Your institution's subjects", 20, ink, true)); spacer(local, 7);
            local.addView(text("The online syllabus pack is currently available for VTU. You can still add subjects, attach books and notes, and plan classes and deadlines for " + StudyCatalog.institutionName(this) + ".", 14, muted, false));
            spacer(local, 12);
            Button subjects = button("Open my subjects", ink, Color.WHITE); local.addView(subjects);
            subjects.setOnClickListener(v -> { studySection = "Subjects"; showSlides(PAGE_STUDY); });
            return;
        }
        JSONObject catalog = StudyCatalog.cached(this);
        JSONArray offline = BundledCatalog.subjects(this);
        if (SupabaseClient.isSignedIn(this) && DocumentStorageClient.cachedDocuments(this).length() == 0) {
            DocumentStorageClient.listDocuments(this, (ok, msg, items) -> { });
        }
        LinearLayout hero = card(pageBody);
        hero.setBackground(rounded(0xff1b445c, Color.TRANSPARENT, 20));
        hero.addView(text("Semester " + Prefs.get(this).getInt("study_semester", 1) + " · Course & Syllabus Hub", 20, Color.WHITE, true)); spacer(hero, 5);
        if (offline.length() > 0) {
            hero.addView(text("Guided study pack: tap any subject card to jump straight to its Syllabus, Lecture Notes, Model Papers, and Lab Manuals.", 13, 0xffd5e6f2, false));
            spacer(hero, 10);
            LinearLayout badges = new LinearLayout(this);
            badges.addView(pill(offline.length() + " SUBJECTS", 0xff2b6e4f, Color.WHITE));
            View g1 = new View(this); badges.addView(g1, new LinearLayout.LayoutParams(dp(6), 1));
            badges.addView(pill(BundledCatalog.fileCount(this) + " FILES", 0xff4f46e5, Color.WHITE));
            View g2 = new View(this); badges.addView(g2, new LinearLayout.LayoutParams(dp(6), 1));
            badges.addView(pill("CLOUD + OFFLINE", 0xff0891b2, Color.WHITE));
            hero.addView(badges);
            spacer(pageBody, 12);
            for (int index = 0; index < offline.length(); index++) {
                JSONObject subject = offline.optJSONObject(index);
                if (subject != null) renderSubject(pageBody, subject, index);
            }
        } else {
            hero.addView(text("The included VTU AIML pack covers semesters 1, 2, and 3. Add files for this semester in your library, or connect a syllabus catalog in Settings.", 13, 0xffd5e6f2, false));
            spacer(hero, 12); Button library=button("Open my library   →", 0xff2b6e4f, Color.WHITE); hero.addView(library);
            library.setOnClickListener(v -> { studySection="Library"; showSlides(PAGE_STUDY); });
        }
        JSONArray subjects = catalog.optJSONArray("subjects");
        if (subjects != null && subjects.length() > 0) {
            spacer(pageBody, 13);
            LinearLayout onlineCard = card(pageBody);
            onlineCard.addView(text("From your syllabus backend", 20, ink, true)); spacer(onlineCard, 5);
            for (int index = 0; index < Math.min(subjects.length(), 100); index++) {
                JSONObject subject = subjects.optJSONObject(index);
                if (subject != null) renderSubject(onlineCard, subject, index);
            }
        }
        spacer(pageBody, 13);
        LinearLayout sync = card(pageBody);
        sync.addView(text("Course files", 19, ink, true)); spacer(sync, 5);
        long lastSynced = StudyCatalog.lastSynced(this);
        sync.addView(text(lastSynced == 0 ? "Tap Refresh subject files to load the Semestra online library." : "Online catalog updated " + DateFormat.getDateTimeInstance().format(new Date(lastSynced)), 13, muted, false));
        spacer(sync, 9);
        Button refresh = button("Refresh subject files", ink, Color.WHITE); sync.addView(refresh);
        refresh.setOnClickListener(v -> {
            refresh.setEnabled(false);
            StudyCatalog.refresh(this, (success, message) -> {
                if (isFinishing() || isDestroyed()) return;
                if (success) { Toast.makeText(this, message, Toast.LENGTH_SHORT).show(); if (page == PAGE_STUDY && !focusPage) showSlides(PAGE_STUDY); }
                else { refresh.setEnabled(true); new AlertDialog.Builder(this).setMessage(message).setPositiveButton("OK", null).show(); }
            });
        });
    }

    private void renderStudyLinks() {
        if (!StudyCatalog.isVtu(this)) {
            LinearLayout local = card(pageBody);
            local.addView(text("University links", 20, ink, true)); spacer(local, 7);
            local.addView(text("Verified links for " + StudyCatalog.institutionName(this) + " are not connected yet. VTU links are shown only for VTU profiles.", 14, muted, false));
            return;
        }
        JSONObject catalog = StudyCatalog.cached(this);
        LinearLayout links = card(pageBody);
        links.addView(text("Useful VTU links", 20, ink, true)); spacer(links, 9);
        linkButton(links, "Official scheme & syllabus", StudyCatalog.SYLLABUS_URL);
        linkButton(links, "Model question papers", StudyCatalog.MODEL_PAPERS_URL);
        linkButton(links, "Exam results", StudyCatalog.RESULTS_URL);
        linkButton(links, "Exam notices", StudyCatalog.EXAMS_URL);
        spacer(links, 9);
        links.addView(text("Independent third-party resource", 13, muted, true));
        linkButton(links, "VTU Adda - notes and papers", StudyCatalog.VTU_ADDA_URL);
        JSONArray moreLinks = catalog.optJSONArray("links");
        if (moreLinks != null) for (int index = 0; index < Math.min(moreLinks.length(), 20); index++) {
            JSONObject item = moreLinks.optJSONObject(index);
            if (item != null) linkButton(links, item.optString("title"), item.optString("url"));
        }
    }
    private void renderPersonalLibrary(LinearLayout parent) {
        LinearLayout actions = new LinearLayout(this);
        actions.setGravity(Gravity.CENTER_VERTICAL);
        parent.addView(actions);
        Button importFile = button("+ Add book / file", ink, Color.WHITE);
        actions.addView(importFile, new LinearLayout.LayoutParams(0, dp(52), 1));
        View gap = new View(this); actions.addView(gap, new LinearLayout.LayoutParams(dp(7), 1));
        Button writeNote = button("+ Write note", Color.rgb(224, 240, 246), ink);
        actions.addView(writeNote, new LinearLayout.LayoutParams(0, dp(52), 1));
        importFile.setOnClickListener(v -> chooseImportCategory());
        writeNote.setOnClickListener(v -> showLibraryEditor(null, null));
        spacer(parent, 9);
        Button filter = button("Category: " + libraryCategory, Color.rgb(224, 240, 246), ink);
        parent.addView(filter);
        filter.setOnClickListener(v -> {
            String[] choices = {"All", "Favorites", "Recent", "Notes", "Books", "Question papers", "Other"};
            new AlertDialog.Builder(this).setTitle("Filter your library").setItems(choices, (dialog, which) -> {
                libraryCategory = choices[which]; showSlides(PAGE_STUDY);
            }).show();
        });
        spacer(parent, 7);
        Button search = button(librarySearch.isEmpty() ? "Search title or subject" : "Search: " + librarySearch, Color.rgb(224, 240, 246), ink);
        parent.addView(search);
        search.setOnClickListener(v -> {
            EditText input = field("Title or subject"); input.setText(librarySearch);
            new AlertDialog.Builder(this).setTitle("Search your library").setView(input)
                    .setNeutralButton("Clear", (dialog, which) -> { librarySearch = ""; showSlides(PAGE_STUDY); })
                    .setNegativeButton("Cancel", null).setPositiveButton("Search", (dialog, which) -> {
                        librarySearch = input.getText().toString().trim(); showSlides(PAGE_STUDY);
                    }).show();
        });
        JSONArray items = StudyLibrary.current(this);
        if ("Recent".equals(libraryCategory)) {
            List<JSONObject> ordered = new ArrayList<>();
            for (int i = 0; i < items.length(); i++) if (items.optJSONObject(i) != null && items.optJSONObject(i).optLong("lastOpened") > 0) ordered.add(items.optJSONObject(i));
            ordered.sort(Comparator.comparingLong(item -> item.optLong("lastOpened")));
            items = new JSONArray(ordered);
        }
        int visible = 0;
        for (int index = items.length() - 1; index >= 0; index--) {
            JSONObject item = items.optJSONObject(index);
            if (item == null || ("Favorites".equals(libraryCategory) && !item.optBoolean("favorite"))
                    || (!"All".equals(libraryCategory) && !"Recent".equals(libraryCategory) && !"Favorites".equals(libraryCategory) && !libraryCategory.equals(item.optString("category")))) continue;
            String title = item.optString("title", "Untitled");
            String subject = item.optString("subject", "");
            if (!librarySearch.isEmpty() && !(title + " " + subject + " " + item.optString("body") + " " + item.optString("tags")).toLowerCase(Locale.ROOT).contains(librarySearch.toLowerCase(Locale.ROOT))) continue;
            visible++;
            String category = item.optString("category", "Other") + (item.optBoolean("offline") ? " · Offline" : "file".equals(item.optString("type")) ? " · Linked file" : "")
                    + (item.optBoolean("favorite") ? " · Favorite" : "") + (item.optString("tags").isEmpty() ? "" : " · " + item.optString("tags"));
            spacer(parent, 8);
            Button open = button(title + "\n" + category + (subject.isEmpty() ? "" : "  /  " + subject), Color.rgb(241, 247, 250), ink);
            open.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            parent.addView(open);
            open.setOnClickListener(v -> openLibraryItem(item));
        }
        if (visible == 0) {
            spacer(parent, 12);
            parent.addView(text(items.length() == 0 ? "No files or notes yet. Add one to build your personal library." : "Nothing in this category yet.", 14, muted, false));
        }
    }

    private void chooseImportCategory() {
        pendingFileSubject = "";
        new AlertDialog.Builder(this).setTitle("Save as").setItems(StudyLibrary.CATEGORIES, (dialog, selected) -> {
            pendingFileCategory = StudyLibrary.CATEGORIES[selected];
            launchStudyPicker();
        }).show();
    }

    private void launchStudyPicker() {
            Intent request = new Intent(Intent.ACTION_OPEN_DOCUMENT);
            request.addCategory(Intent.CATEGORY_OPENABLE);
            request.setType("*/*");
            request.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
            Prefs.get(this).edit().putString("pending_file_category", pendingFileCategory).putString("pending_file_subject", pendingFileSubject).apply();
            try { startActivityForResult(request, PICK_STUDY_FILE); }
            catch (Exception error) { new AlertDialog.Builder(this).setMessage("No document picker is available.").setPositiveButton("OK", null).show(); }
    }

    void launchRingtonePicker(String currentUri, java.util.function.BiConsumer<String, String> onPicked) {
        pendingRingtoneListener = onPicked;
        Intent intent = new Intent(android.media.RingtoneManager.ACTION_RINGTONE_PICKER)
                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TYPE, android.media.RingtoneManager.TYPE_ALL)
                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_TITLE, "Choose alarm ringtone")
                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false)
                .putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_SHOW_DEFAULT, true);
        if (currentUri != null && !currentUri.isEmpty() && !currentUri.startsWith("builtin:")) {
            try { intent.putExtra(android.media.RingtoneManager.EXTRA_RINGTONE_EXISTING_URI, Uri.parse(currentUri)); } catch (Throwable ignored) { }
        }
        try {
            startActivityForResult(intent, PICK_SYSTEM_RINGTONE);
        } catch (Exception e) {
            pendingRingtoneListener = null;
            Toast.makeText(this, "System ringtone picker unavailable on this device", Toast.LENGTH_SHORT).show();
        }
    }

    void launchAudioFilePicker(java.util.function.BiConsumer<String, String> onPicked) {
        pendingRingtoneListener = onPicked;
        String perm = android.os.Build.VERSION.SDK_INT >= 33
                ? android.Manifest.permission.READ_MEDIA_AUDIO
                : android.Manifest.permission.READ_EXTERNAL_STORAGE;
        if (checkSelfPermission(perm) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{perm}, PICK_AUDIO_FILE);
            Toast.makeText(this, "Allow audio access, then tap Choose audio again", Toast.LENGTH_SHORT).show();
            return;
        }
        showBuiltInAudioTrackPicker(onPicked);
    }

    private void showBuiltInAudioTrackPicker(java.util.function.BiConsumer<String, String> onPicked) {
        List<String> titles = new ArrayList<>();
        List<String> uris = new ArrayList<>();
        try (android.database.Cursor cur = getContentResolver().query(
                android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI,
                new String[]{
                        android.provider.MediaStore.Audio.Media._ID,
                        android.provider.MediaStore.Audio.Media.TITLE,
                        android.provider.MediaStore.Audio.Media.DURATION
                },
                android.provider.MediaStore.Audio.Media.DURATION + " > 1000",
                null,
                android.provider.MediaStore.Audio.Media.TITLE + " ASC")) {
            if (cur != null) {
                while (cur.moveToNext()) {
                    long id = cur.getLong(0);
                    String t = cur.getString(1);
                    long durMs = cur.getLong(2);
                    long sec = Math.max(0, durMs / 1000L);
                    String time = String.format(Locale.US, "%d:%02d", sec / 60, sec % 60);
                    titles.add((t == null || t.isEmpty() ? "Audio track" : t) + "  (" + time + ")");
                    uris.add(android.content.ContentUris.withAppendedId(
                            android.provider.MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id).toString());
                }
            }
        } catch (Throwable ignored) { }

        if (titles.isEmpty()) {
            launchSystemAudioDocumentFallback();
            return;
        }

        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(10), dp(16), dp(6));
        EditText searchIn = field("Search audio / music on phone…");
        box.addView(searchIn);
        spacer(box, 8);
        android.widget.ListView lv = new android.widget.ListView(this);
        List<String> filteredNames = new ArrayList<>(titles);
        List<String> filteredUris = new ArrayList<>(uris);
        android.widget.ArrayAdapter<String> adapter = new android.widget.ArrayAdapter<>(
                this, android.R.layout.simple_list_item_1, filteredNames);
        lv.setAdapter(adapter);
        box.addView(lv, new LinearLayout.LayoutParams(-1, dp(340)));

        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("Audio on phone (" + titles.size() + ")")
                .setView(box)
                .setNeutralButton("Browse files…", (d, w) -> launchSystemAudioDocumentFallback())
                .setNegativeButton("Cancel", (d, w) -> pendingRingtoneListener = null)
                .create();

        searchIn.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {
                String q = s.toString().trim().toLowerCase(Locale.ROOT);
                filteredNames.clear();
                filteredUris.clear();
                for (int i = 0; i < titles.size(); i++) {
                    if (q.isEmpty() || titles.get(i).toLowerCase(Locale.ROOT).contains(q)) {
                        filteredNames.add(titles.get(i));
                        filteredUris.add(uris.get(i));
                    }
                }
                adapter.notifyDataSetChanged();
            }
            @Override public void afterTextChanged(android.text.Editable s) { }
        });
        lv.setOnItemClickListener((parent, view, pos, id) -> {
            String chosenUri = filteredUris.get(pos);
            String chosenName = filteredNames.get(pos).replaceAll("\\s+\\(\\d+:\\d+\\)$", "");
            dlg.dismiss();
            deliverPickedRingtone(chosenUri, chosenName);
        });
        dlg.show();
    }

    private void launchSystemAudioDocumentFallback() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("audio/*")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(intent, PICK_AUDIO_FILE);
        } catch (Throwable e) {
            pendingRingtoneListener = null;
            Toast.makeText(this, "No audio file picker available", Toast.LENGTH_SHORT).show();
        }
    }

    void openFocusTab() {
        showSlides(PAGE_TODAY);
    }

    private void showGlobalQuickJump() {
        String[][] targets = {
                {"📚 Engineering Hub", "STUDY"},
                {"🛡️ Study Focus & Pomodoro", "FOCUS"},
                {"📊 Progress & Insights", "WS:Insights"},
                {"💬 Community Chats & DMs", "WS:Community"},
                {"🎓 Campus.Life (Clubs & Events)", "COMM:Campus"},
                {"📸 Study Feed (Posts)", "COMM:Feed"},
                {"🔖 Saved Messages", "COMM:Saved"},
                {"⭐ Starred Messages", "COMM:Starred"},
                {"📄 Cloud PDFs & Materials", "WS:Documents"},
                {"📅 Attendance Portal", "WS:Attendance"},
                {"🎓 Results Portal", "WS:Results"},
                {"🧮 SGPA & CIE Calculator", "WS:GPA"},
                {"🃏 Review Flashcards", "WS:Review cards"},
                {"⏰ Study Alarms", "WS:Alarms"},
                {"🗓️ Exam & Study Planner", "WS:Planner"},
                {"☁️ Cloud Account", "WS:Cloud account"}
        };
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(10), dp(16), dp(10));
        android.widget.EditText qIn = field("Jump to any screen, tool, or chat…");
        box.addView(qIn);
        spacer(box, 8);
        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView sc = new ScrollView(this);
        sc.addView(list);
        box.addView(sc, new LinearLayout.LayoutParams(-1, dp(280)));

        AlertDialog dlg = new AlertDialog.Builder(this)
                .setTitle("Quick Jump")
                .setView(box)
                .setNegativeButton("Close", null)
                .show();

        Runnable rebuild = () -> {
            list.removeAllViews();
            String q = qIn.getText().toString().trim().toLowerCase(java.util.Locale.ROOT);
            for (String[] t : targets) {
                if (!q.isEmpty() && !t[0].toLowerCase(java.util.Locale.ROOT).contains(q)) continue;
                Button b = button(t[0], 0xffeef2ff, ink);
                b.setTextSize(13);
                b.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
                b.setOnClickListener(v -> {
                    dlg.dismiss();
                    String act = t[1];
                    if ("STUDY".equals(act)) showSlides(PAGE_STUDY);
                    else if ("FOCUS".equals(act)) showSlides(PAGE_TODAY);
                    else if (act.startsWith("WS:")) openWorkspace(act.substring(3));
                    else if (act.startsWith("COMM:")) {
                        CommunityScreen.openTabFromShortcut(act.substring(5));
                        openWorkspace("Community");
                    }
                });
                list.addView(b);
                spacer(list, 6);
            }
        };
        qIn.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) { rebuild.run(); }
            @Override public void afterTextChanged(android.text.Editable s) { }
        });
        rebuild.run();
    }

    void launchTigrisPdfPicker(java.util.function.BiConsumer<Uri, String> onPicked) {
        pendingTigrisPdfListener = onPicked;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("application/pdf");
        try {
            startActivityForResult(intent, PICK_TIGRIS_PDF);
        } catch (Exception e) {
            pendingTigrisPdfListener = null;
            Toast.makeText(this, "No PDF picker available", Toast.LENGTH_SHORT).show();
        }
    }

    void launchChatImagePicker(java.util.function.BiConsumer<Uri, String> onPicked) {
        pendingChatImageListener = onPicked;
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("image/*");
        try {
            startActivityForResult(intent, PICK_CHAT_IMAGE);
        } catch (Exception e) {
            pendingChatImageListener = null;
            Toast.makeText(this, "No image picker available", Toast.LENGTH_SHORT).show();
        }
    }

    void launchCloudUploadPicker() {
        Intent intent = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("*/*");
        try {
            startActivityForResult(intent, PICK_CLOUD_UPLOAD);
        } catch (Exception e) {
            Toast.makeText(this, "No file picker available", Toast.LENGTH_SHORT).show();
        }
    }

    void launchReferencePhotoCapture(java.util.function.Consumer<android.graphics.Bitmap> onCaptured) {
        pendingPhotoListener = onCaptured;
        Intent intent = new Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE);
        try {
            startActivityForResult(intent, PICK_REF_PHOTO);
        } catch (Exception e) {
            pendingPhotoListener = null;
            Toast.makeText(this, "No camera app available on this device", Toast.LENGTH_SHORT).show();
        }
    }

    private void deliverPickedRingtone(String uriStr, String title) {
        java.util.function.BiConsumer<String, String> listener = pendingRingtoneListener;
        pendingRingtoneListener = null;
        if (listener != null) {
            listener.accept(uriStr, title);
        } else {
            AlarmSettings.setRingtone(this, uriStr, title);
            if (page == PAGE_WORKSPACE && "Alarms".equals(workspaceScreen)) openWorkspace("Alarms");
        }
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == AlarmReliability.REQUEST_DEVICE_ADMIN) {
            if (page == PAGE_WORKSPACE && "Alarm & reliability".equals(workspaceScreen)) openWorkspace("Alarm & reliability");
            else refreshActiveScreen();
            return;
        }
        if (requestCode == PICK_SYSTEM_RINGTONE) {
            if (resultCode == RESULT_OK) {
                Uri picked = data != null ? data.getParcelableExtra(android.media.RingtoneManager.EXTRA_RINGTONE_PICKED_URI) : null;
                String uriStr = picked == null ? AlarmSettings.TONE_SYSTEM_DEFAULT : picked.toString();
                deliverPickedRingtone(uriStr, AlarmSettings.labelForUri(this, uriStr));
            } else {
                pendingRingtoneListener = null;
            }
            return;
        }
        if (requestCode == PICK_TIGRIS_PDF) {
            java.util.function.BiConsumer<Uri, String> listener = pendingTigrisPdfListener;
            pendingTigrisPdfListener = null;
            if (resultCode == RESULT_OK && data != null && data.getData() != null && listener != null) {
                Uri picked = data.getData();
                String name = picked.getLastPathSegment();
                try (android.database.Cursor cur = getContentResolver().query(picked,
                        new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                    if (cur != null && cur.moveToFirst()) name = cur.getString(0);
                } catch (Throwable ignored) { }
                listener.accept(picked, name == null ? "document.pdf" : name);
            }
            return;
        }
        if (requestCode == PICK_CHAT_IMAGE) {
            java.util.function.BiConsumer<Uri, String> listener = pendingChatImageListener;
            pendingChatImageListener = null;
            if (resultCode == RESULT_OK && data != null && data.getData() != null && listener != null) {
                Uri picked = data.getData();
                listener.accept(picked, "photo.jpg");
            }
            return;
        }
        if (requestCode == PICK_CLOUD_UPLOAD) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                Uri picked = data.getData();
                try {
                    String mime = getContentResolver().getType(picked);
                    String name = picked.getLastPathSegment();
                    try (android.database.Cursor cur = getContentResolver().query(picked,
                            new String[]{android.provider.OpenableColumns.DISPLAY_NAME}, null, null, null)) {
                        if (cur != null && cur.moveToFirst()) name = cur.getString(0);
                    }
                    java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
                    try (java.io.InputStream in = getContentResolver().openInputStream(picked)) {
                        if (in == null) throw new java.io.IOException("Cannot open file");
                        byte[] buf = new byte[16_384];
                        int n;
                        long total = 0;
                        while ((n = in.read(buf)) != -1) {
                            total += n;
                            if (total > 20L * 1024 * 1024) throw new java.io.IOException("Max 20 MB quick upload");
                            bos.write(buf, 0, n);
                        }
                    }
                    Toast.makeText(this, "Uploading " + name + "…", Toast.LENGTH_SHORT).show();
                    SupabaseClient.uploadFile(this, name, mime, bos.toByteArray(), "", (ok, msg, res) -> {
                        Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                        if (ok && page == PAGE_WORKSPACE && "Cloud account".equals(workspaceScreen)) {
                            openWorkspace("Cloud account");
                        }
                    });
                } catch (Exception e) {
                    Toast.makeText(this, "Upload failed: " + e.getMessage(), Toast.LENGTH_LONG).show();
                }
            }
            return;
        }
        if (requestCode == PICK_REF_PHOTO) {
            java.util.function.Consumer<android.graphics.Bitmap> listener = pendingPhotoListener;
            pendingPhotoListener = null;
            if (resultCode == RESULT_OK && data != null && data.getExtras() != null) {
                Object raw = data.getExtras().get("data");
                if (raw instanceof android.graphics.Bitmap) {
                    android.graphics.Bitmap bmp = (android.graphics.Bitmap) raw;
                    if (AlarmPhotoMatcher.saveReference(this, bmp)) {
                        Toast.makeText(this, "Reference photo saved for Photo Match alarms!", Toast.LENGTH_SHORT).show();
                        if (listener != null) listener.accept(bmp);
                    } else {
                        Toast.makeText(this, "Could not save reference photo", Toast.LENGTH_SHORT).show();
                    }
                }
            }
            return;
        }
        if (requestCode == PICK_AUDIO_FILE) {
            if (resultCode == RESULT_OK && data != null && data.getData() != null) {
                Uri picked = data.getData();
                try { getContentResolver().takePersistableUriPermission(picked, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Throwable ignored) { }
                String uriStr = picked.toString();
                deliverPickedRingtone(uriStr, AlarmSettings.labelForUri(this, uriStr));
            } else {
                pendingRingtoneListener = null;
            }
            return;
        }
        if (requestCode == PICK_TIMETABLE_FILE && resultCode == RESULT_OK && data != null && data.getData() != null) {
            importTimetable(data.getData()); return;
        }
        if ((requestCode == WorkspaceBackup.EXPORT || requestCode == WorkspaceBackup.IMPORT || requestCode == 712)
                && resultCode == RESULT_OK && data != null && data.getData() != null) {
            Uri uri = data.getData();
            runFileWork("Preparing your workspace…", () -> {
                if (requestCode == WorkspaceBackup.IMPORT) {
                    try (java.io.InputStream in = getContentResolver().openInputStream(uri)) { WorkspaceBackup.restore(this, in); }
                } else if (requestCode == 712) {
                    try (java.io.InputStream in = new java.io.FileInputStream(new java.io.File(getFilesDir(), "before-restore.zip")); java.io.OutputStream out = getContentResolver().openOutputStream(uri, "wt")) {
                        if (out == null) throw new java.io.IOException("Cannot open destination"); byte[] buffer = new byte[32768]; int count; while ((count = in.read(buffer)) != -1) out.write(buffer, 0, count);
                    }
                } else try (java.io.OutputStream out = getContentResolver().openOutputStream(uri, "wt")) { if (out == null) throw new java.io.IOException("Cannot open destination"); WorkspaceBackup.export(this, out); }
            }, () -> { TodayClassesWidget.updateAll(this); TodayTasksWidget.updateAll(this); StudyAlarms.syncAll(this); StudyAlarmsWidget.updateAll(this); StudyRoutineWidget.updateAll(this); EngineeringReminderAlarm.schedule(this); openWorkspace("Backup & restore"); Toast.makeText(this, requestCode == WorkspaceBackup.IMPORT ? "Workspace restored" : "Backup exported", Toast.LENGTH_LONG).show(); });
            return;
        }
        if (requestCode != PICK_STUDY_FILE || resultCode != RESULT_OK || data == null || data.getData() == null) return;
        Uri uri = data.getData();
        pendingFileCategory = Prefs.get(this).getString("pending_file_category", "Notes");
        pendingFileSubject = Prefs.get(this).getString("pending_file_subject", "");
        try {
            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
            showLibraryEditor(null, uri);
        } catch (SecurityException error) { showLibraryEditor(null, uri); }
    }

    void startTimetableImport() {
        Intent request = new Intent(Intent.ACTION_OPEN_DOCUMENT).setType("*/*").addCategory(Intent.CATEGORY_OPENABLE);
        try { startActivityForResult(request, PICK_TIMETABLE_FILE); }
        catch (Exception e) { new AlertDialog.Builder(this).setMessage("No document picker is available.").setPositiveButton("OK", null).show(); }
    }

    private void importTimetable(Uri uri) {
        new Thread(() -> {
            JSONArray parsed = null; String error = null;
            try (java.io.InputStream input = getContentResolver().openInputStream(uri); java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream()) {
                if (input == null) throw new java.io.IOException("Cannot open file"); byte[] buffer = new byte[8192]; int count;
                while ((count = input.read(buffer)) != -1) { if (out.size() + count > 512_000) throw new java.io.IOException("Timetable file is too large"); out.write(buffer, 0, count); }
                parsed = TimetableImport.parse(out.toString("UTF-8"));
            } catch (Exception e) { error = e.getMessage() == null ? "Could not read this timetable." : e.getMessage(); }
            JSONArray result = parsed; String problem = error;
            handler.post(() -> {
                if (result == null) { new AlertDialog.Builder(this).setTitle("Import failed").setMessage(problem).setPositiveButton("OK", null).show(); return; }
                new AlertDialog.Builder(this).setTitle("Replace this semester's timetable?")
                        .setMessage(result.length() + " class and lab entries were validated. Existing timetable entries for this academic profile will be replaced; tasks and books stay unchanged.")
                        .setNegativeButton("Cancel", null).setPositiveButton("Import", (d, w) -> {
                            EngineeringPlanner.saveTimetable(this, result); TodayClassesWidget.updateAll(this); EngineeringReminderAlarm.schedule(this); showSlides(PAGE_STUDY);
                            Toast.makeText(this, "Timetable imported", Toast.LENGTH_LONG).show();
                        }).show();
            });
        }, "timetable-import").start();
    }

    private void showLibraryEditor(JSONObject existing, Uri newUri) {
        boolean isFile = newUri != null || (existing != null && "file".equals(existing.optString("type")));
        LinearLayout form = new LinearLayout(this); form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(18), dp(8), dp(18), dp(8));
        EditText titleInput = field("Title");
        titleInput.setText(existing != null ? existing.optString("title") : newUri == null ? "" : StudyLibrary.displayName(this, newUri));
        form.addView(titleInput);
        String[] category = {existing != null ? existing.optString("category", "Notes") : newUri == null ? "Notes" : pendingFileCategory};
        Button categoryButton = button("Category: " + category[0], Color.rgb(224, 240, 246), ink);
        form.addView(categoryButton);
        categoryButton.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("Category")
                .setItems(StudyLibrary.CATEGORIES, (dialog, selected) -> {
                    category[0] = StudyLibrary.CATEGORIES[selected]; categoryButton.setText("Category: " + category[0]);
                }).show());
        EditText subjectInput = field("Subject or topic (optional)");
        subjectInput.setText(existing == null ? (newUri == null ? "" : pendingFileSubject) : existing.optString("subject"));
        form.addView(subjectInput);
        EditText tagsInput = field("Unit / chapter tags (optional)"); tagsInput.setText(existing == null ? "" : existing.optString("tags")); form.addView(tagsInput);
        EditText bodyInput = null;
        if (!isFile) {
            bodyInput = field("Write your notes here");
            bodyInput.setMinLines(6);
            bodyInput.setGravity(Gravity.TOP);
            bodyInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
            bodyInput.setText(existing == null ? "" : existing.optString("body"));
            form.addView(bodyInput);
        }
        EditText noteBody = bodyInput;
        ScrollView scroll = new ScrollView(this); scroll.addView(form);
        AlertDialog editor = new AlertDialog.Builder(this).setTitle(existing == null ? isFile ? "Add to library" : "New note" : "Edit library item")
                .setView(scroll).setNegativeButton("Cancel", (dialog, which) -> pendingFileSubject = "")
                .setPositiveButton("Save", null).create();
        editor.setOnShowListener(ignored -> editor.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(save -> {
                    String titleValue = titleInput.getText().toString().trim();
                    if (titleValue.isEmpty() || titleValue.length() > 160) { Toast.makeText(this, "Use a title up to 160 characters.", Toast.LENGTH_LONG).show(); return; }
                    String subject = subjectInput.getText().toString().trim();
                    if (subject.length() > 100) { Toast.makeText(this, "Subject is too long.", Toast.LENGTH_LONG).show(); return; }
                    String body = noteBody == null ? "" : noteBody.getText().toString();
                    String tags = tagsInput.getText().toString().trim();
                    if (tags.length() > 200) { Toast.makeText(this, "Keep tags under 200 characters.", Toast.LENGTH_SHORT).show(); return; }
                    if (body.length() > 10_000) { Toast.makeText(this, "Note is too long (10,000 characters maximum).", Toast.LENGTH_LONG).show(); return; }
                    if (newUri != null && existing == null) {
                        runFileWork("Saving an offline copy…", () -> {
                            Uri offline = LibraryFiles.copy(this, newUri);
                            if (!StudyLibrary.addFile(this, offline, titleValue, category[0], subject, tags)) {
                                if (!offline.equals(newUri) && LibraryFiles.own(this, offline))
                                    new java.io.File(LibraryFiles.directory(this), offline.getLastPathSegment()).delete();
                                throw new java.io.IOException("The library is full");
                            }
                        }, () -> { editor.dismiss(); pendingFileSubject = ""; studySection = "Library"; showSlides(PAGE_STUDY); });
                        return;
                    }
                    boolean saved = existing != null ? StudyLibrary.update(this, existing.optString("id"), titleValue, category[0], subject, body)
                            : newUri != null ? StudyLibrary.addFile(this, newUri, titleValue, category[0], subject)
                            : StudyLibrary.addNote(this, titleValue, category[0], subject, body, tags);
                    if (saved && existing != null) StudyLibrary.change(this, existing.optString("id"), "tags", tags);
                    if (!saved) Toast.makeText(this, "Could not save. The library may be full.", Toast.LENGTH_LONG).show();
                    else { editor.dismiss(); pendingFileSubject = ""; showSlides(PAGE_STUDY); }
                }));
        editor.show();
    }

    private void openLibraryItem(JSONObject item) {
        StudyLibrary.rememberOpened(this, item);
        if ("file".equals(item.optString("type"))) {
            boolean offline = LibraryFiles.own(this, Uri.parse(item.optString("uri")));
            String[] options = {"Open file", "Edit details / chapter tags", "Remove from library", offline ? "Check offline copy" : "Save an offline copy", item.optBoolean("favorite") ? "Remove favorite" : "Add to favorites"};
            new AlertDialog.Builder(this).setTitle(item.optString("title")).setItems(options, (dialog, which) -> {
                if (which == 0) {
                    try {
                        Uri uri = Uri.parse(item.optString("uri"));
                        String mime = getContentResolver().getType(uri);
                        if ("application/pdf".equals(mime) || item.optString("title").toLowerCase(Locale.ROOT).endsWith(".pdf")) {
                            activeDocumentDialog = BundledPdfReader.showUri(this, uri, item.optString("title"), item.optString("subject")); return;
                        }
                        Intent view = new Intent(Intent.ACTION_VIEW);
                        view.setDataAndType(uri, mime == null ? "*/*" : mime);
                        view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                        startActivity(view);
                    } catch (Exception error) { new AlertDialog.Builder(this).setMessage("This file is unavailable or no compatible reader is installed.").setPositiveButton("OK", null).show(); }
                } else if (which == 1) showLibraryEditor(item, null);
                else if (which == 2) confirmLibraryRemove(item);
                else if (which == 4) { StudyLibrary.change(this, item.optString("id"), "favorite", !item.optBoolean("favorite")); showSlides(PAGE_STUDY); }
                else runFileWork(offline ? "Checking file…" : "Saving offline copy…", () -> {
                    Uri source = Uri.parse(item.optString("uri"));
                    Uri saved = LibraryFiles.copy(this, source);
                    try (android.os.ParcelFileDescriptor descriptor = getContentResolver().openFileDescriptor(saved, "r")) {
                        if (descriptor == null || descriptor.getStatSize() == 0) throw new java.io.IOException("File is empty or unavailable");
                    }
                    StudyLibrary.change(this, item.optString("id"), "uri", saved.toString()); StudyLibrary.change(this, item.optString("id"), "offline", true);
                }, () -> { Toast.makeText(this, "Offline file is ready", Toast.LENGTH_SHORT).show(); showSlides(PAGE_STUDY); });
            }).show();
            return;
        }
        ScrollView scroll = new ScrollView(this);
        LinearLayout content = new LinearLayout(this); content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(18), dp(12), dp(18), dp(12)); scroll.addView(content);
        String bodyText = item.optString("body", "");
        int words = bodyText.trim().isEmpty() ? 0 : bodyText.trim().split("\\s+").length;
        content.addView(text(item.optString("category")
                + (item.optString("subject").isEmpty() ? "" : " / " + item.optString("subject"))
                + " · " + words + " words", 13, muted, false));
        spacer(content, 12);
        content.addView(text(bodyText, 16, ink, false));
        Button favorite = button(item.optBoolean("favorite") ? "Remove favorite" : "Add to favorites", 0xfff0eefb, ink); spacer(content, 10); content.addView(favorite);
        favorite.setOnClickListener(v -> { boolean on = !item.optBoolean("favorite"); StudyLibrary.change(this, item.optString("id"), "favorite", on); try { item.put("favorite", on); } catch (JSONException ignored) { } favorite.setText(on ? "Remove favorite" : "Add to favorites"); });
        spacer(content, 8);
        Button makeCard = button("Create review card from note", 0xfff0eefb, ink); content.addView(makeCard);
        spacer(content, 8);
        Button shareNote = button("Share note text", 0xfff0eefb, ink); content.addView(shareNote);
        spacer(content, 8);
        Button ask = button("Ask AI about this note", Color.rgb(224, 240, 246), ink); content.addView(ask);
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(item.optString("title")).setView(scroll)
                .setNegativeButton("Close", null).setNeutralButton("Edit", (d, which) -> showLibraryEditor(item, null))
                .setPositiveButton("Remove", (d, which) -> confirmLibraryRemove(item)).create();
        makeCard.setOnClickListener(v -> {
            dialog.dismiss();
            new WorkspaceScreens(this).createCardFromNote(item.optString("subject"), item.optString("title"), bodyText);
        });
        shareNote.setOnClickListener(v -> startActivity(Intent.createChooser(
                new Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_SUBJECT, item.optString("title"))
                        .putExtra(Intent.EXTRA_TEXT, item.optString("title") + "\n\n" + bodyText),
                "Share study note")));
        ask.setOnClickListener(v -> {
            aiDraft = "Help me study this note: " + item.optString("title") + "\n\n" + bodyText.substring(0, Math.min(5000, bodyText.length()));
            dialog.dismiss(); showSlides(PAGE_AI);
        });
        dialog.show();
    }

    private void confirmLibraryRemove(JSONObject item) {
        new AlertDialog.Builder(this).setTitle("Remove from library?")
                .setMessage("This removes the library entry, not the original file on your device.")
                .setNegativeButton("Cancel", null).setPositiveButton("Remove", (dialog, which) -> {
                    StudyLibrary.remove(this, item.optString("id")); showSlides(PAGE_STUDY);
                }).show();
    }

    private int[] subjectPalette(String code, int index) {
        String c = code == null ? "" : code.toUpperCase(Locale.US);
        if (c.contains("301") || index % 8 == 0) return new int[]{0xff4f46e5, 0xffeef2ff, 0xffc7d2fe};
        if (c.contains("302") || index % 8 == 1) return new int[]{0xff059669, 0xffecfdf5, 0xffa7f3d0};
        if (c.contains("303") || index % 8 == 2) return new int[]{0xffd97706, 0xfffffbeb, 0xfffde68a};
        if (c.contains("304") || index % 8 == 3) return new int[]{0xff0284c7, 0xfff0f9ff, 0xffbae6fd};
        if (c.contains("305") || index % 8 == 4) return new int[]{0xff7c3aed, 0xfff5f3ff, 0xffddd6fe};
        if (c.contains("306") || index % 8 == 5) return new int[]{0xff0d9488, 0xfff0fdfa, 0xff99f6e4};
        if (c.contains("307") || index % 8 == 6) return new int[]{0xffe11d48, 0xfffff1f2, 0xfffecdd3};
        return new int[]{0xff0891b2, 0xffecfeff, 0xffa5f3fc};
    }

    private void renderSubject(LinearLayout parent, JSONObject subject, int index) {
        String name = subject.optString("name", "").trim();
        if (name.isEmpty()) return;
        String code = subject.optString("code", "").trim();
        JSONArray files = subject.optJSONArray("materials");
        int count = files == null ? 0 : files.length();
        List<String> cats = new ArrayList<>();
        if (files != null) {
            for (int i = 0; i < files.length(); i++) {
                JSONObject f = files.optJSONObject(i);
                if (f == null) continue;
                String cat = f.optString("category", "").trim();
                if (!cat.isEmpty() && !cats.contains(cat)) cats.add(cat);
            }
        }
        int[] palette = subjectPalette(code, index);
        LinearLayout cardView = new LinearLayout(this);
        cardView.setOrientation(LinearLayout.HORIZONTAL);
        cardView.setGravity(Gravity.CENTER_VERTICAL);
        cardView.setBackground(rounded(palette[1], palette[2], 18));
        cardView.setPadding(dp(12), dp(12), dp(14), dp(12));
        View bar = new View(this);
        bar.setBackground(rounded(palette[0], Color.TRANSPARENT, 6));
        cardView.addView(bar, new LinearLayout.LayoutParams(dp(4), dp(54)));
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(12), 0, dp(8), 0);
        LinearLayout top = new LinearLayout(this);
        top.setGravity(Gravity.CENTER_VERTICAL);
        if (!code.isEmpty()) {
            top.addView(pill(code, palette[0], Color.WHITE));
            top.addView(new View(this), new LinearLayout.LayoutParams(dp(8), 1));
        }
        top.addView(pill(count == 1 ? "1 FILE" : count + " FILES", Color.WHITE, palette[0]));
        int modReady = ModuleProgress.completedCount(this, code.isEmpty() ? name : code);
        if (modReady > 0) {
            top.addView(new View(this), new LinearLayout.LayoutParams(dp(6), 1));
            top.addView(pill(modReady + "/5 READY", 0xffdeedce, 0xff2b5b49));
        }
        body.addView(top);
        spacer(body, 6);
        body.addView(text(name, 15, ink, true));
        spacer(body, 3);
        String summary = cats.isEmpty() ? "Tap to open course materials" : "Includes: " + TextUtils.join(" · ", cats);
        body.addView(text(summary, 12, muted, false));
        cardView.addView(body, new LinearLayout.LayoutParams(0, -2, 1));
        cardView.addView(text("›", 20, palette[0], true));
        cardView.setOnClickListener(v -> showSubjectDetails(subject));
        parent.addView(cardView, new LinearLayout.LayoutParams(-1, -2));
        spacer(parent, 10);
    }

    private void showSubjectDetails(JSONObject subject) {
        if (activeSubjectDialog != null) activeSubjectDialog.dismiss();
        String name = subject.optString("name", "Subject");
        String code = subject.optString("code", "").trim();
        int[] palette = subjectPalette(code, 0);
        ScrollView scroll = new ScrollView(this);
        LinearLayout details = new LinearLayout(this); details.setOrientation(LinearLayout.VERTICAL);
        details.setPadding(dp(14), dp(10), dp(14), dp(10)); scroll.addView(details);
        LinearLayout banner = new LinearLayout(this);
        banner.setOrientation(LinearLayout.VERTICAL);
        banner.setBackground(rounded(palette[0], Color.TRANSPARENT, 16));
        banner.setPadding(dp(14), dp(12), dp(14), dp(12));
        if (!code.isEmpty()) {
            banner.addView(pill(code, Color.WHITE, palette[0]));
            spacer(banner, 6);
        }
        banner.addView(text(name, 16, Color.WHITE, true));
        spacer(banner, 4);
        banner.addView(text("Guided path: check Syllabus first, study Notes/Modules, then solve Model Papers.", 12, 0xffeef6ff, false));
        details.addView(banner);
        spacer(details, 10);
        String subjectKey = code.isEmpty() ? name : code;
        TextView readyTitle = text("Module 1–5 readiness · " + ModuleProgress.completedCount(this, subjectKey) + "/5 ready", 13, ink, true);
        details.addView(readyTitle);
        spacer(details, 6);
        LinearLayout modRow = new LinearLayout(this);
        for (int m = 1; m <= 5; m++) {
            final int moduleNum = m;
            boolean done = ModuleProgress.isDone(this, subjectKey, moduleNum);
            Button mBtn = button("M" + moduleNum + (done ? " ✓" : ""), done ? 0xff2b6e4f : palette[1], done ? Color.WHITE : ink);
            mBtn.setTextSize(12);
            modRow.addView(mBtn, new LinearLayout.LayoutParams(0, dp(38), 1));
            if (m < 5) modRow.addView(new View(this), new LinearLayout.LayoutParams(dp(5), 1));
            mBtn.setOnClickListener(v -> {
                boolean nowDone = ModuleProgress.toggle(this, subjectKey, moduleNum);
                mBtn.setText("M" + moduleNum + (nowDone ? " ✓" : ""));
                mBtn.setBackground(rounded(nowDone ? 0xff2b6e4f : palette[1], Color.TRANSPARENT, 12));
                mBtn.setTextColor(nowDone ? Color.WHITE : ink);
                readyTitle.setText("Module 1–5 readiness · " + ModuleProgress.completedCount(this, subjectKey) + "/5 ready");
            });
        }
        details.addView(modRow);
        spacer(details, 8);
        String syllabusUrl = subject.optString("syllabusUrl", "");
        if (!syllabusUrl.isEmpty()) linkButton(details, "View subject syllabus", syllabusUrl);
        JSONArray files = subject.optJSONArray("materials");
        String previousCategory = "";
        if (files != null) for (int index = 0; index < Math.min(files.length(), 30); index++) {
            JSONObject file = files.optJSONObject(index);
            if (file == null) continue;
            String category = file.optString("category", "Online materials");
            if (!category.equals(previousCategory)) {
                spacer(details, 12);
                details.addView(pill(category.toUpperCase(Locale.US), palette[1], palette[0]));
                spacer(details, 4);
                previousCategory = category;
            }
            String asset = file.optString("asset", "");
            if (!asset.isEmpty()) {
                String label = file.optString("title", "Study file");
                String ext = asset.endsWith(".docx") ? "DOCX" : asset.endsWith(".pptx") ? "PPTX" : "PDF";
                String subKey = code.isEmpty() ? name : code;
                String fullTitle = code.isEmpty() ? label : code + " · " + label;
                String matchedId = DocumentStorageClient.cachedDocIdByMatch(this, asset, fullTitle, subKey);
                boolean isCached = !matchedId.isEmpty() && DocumentStorageClient.cachedPdf(this, matchedId, label) != null;
                addSubjectMaterialRow(details, palette, ext + "  ·  " + label,
                        isCached ? "Saved offline" : "Cloud PDF", isCached,
                        () -> {
                            if (activeSubjectDialog != null) { activeSubjectDialog.dismiss(); activeSubjectDialog = null; }
                            openBundledFile(asset, fullTitle, subKey);
                        },
                        () -> downloadSubjectPdfOnly(asset, fullTitle, subKey, subject),
                        () -> deleteSubjectMaterial(matchedId, label, subKey, subject));
            } else linkButton(details, file.optString("title", "Study file"), file.optString("url", ""));
        }
        if (syllabusUrl.isEmpty() && (files == null || files.length() == 0)) details.addView(text("Files for this subject have not been uploaded yet.", 14, muted, false));
        JSONArray cloudDocs = DocumentStorageClient.cachedDocuments(this);
        if (cloudDocs.length() > 0) {
            List<JSONObject> matchedCloud = new ArrayList<>();
            java.util.Set<String> seenStems = new java.util.HashSet<>();
            if (files != null) {
                for (int i = 0; i < files.length(); i++) {
                    JSONObject f = files.optJSONObject(i);
                    if (f == null) continue;
                    String a = f.optString("asset", "").toLowerCase(Locale.ROOT);
                    int sl = a.lastIndexOf('/');
                    String st = sl >= 0 ? a.substring(sl + 1) : a;
                    if (st.endsWith(".pdf")) st = st.substring(0, st.length() - 4);
                    if (!st.isEmpty()) seenStems.add(st);
                }
            }
            String normCode = code.toLowerCase(Locale.ROOT);
            String normName = name.toLowerCase(Locale.ROOT);
            for (int i = 0; i < cloudDocs.length(); i++) {
                JSONObject cd = cloudDocs.optJSONObject(i);
                if (cd == null) continue;
                if (!"shared".equals(cd.optString("visibility")) || !"published".equals(cd.optString("status"))) continue;
                String cdTitle = cd.optString("title", "");
                String cdSub = cd.optString("subject", "").toLowerCase(Locale.ROOT);
                String lowTitle = cdTitle.toLowerCase(Locale.ROOT);
                if (seenStems.contains(lowTitle)) continue;
                boolean matches = (!normCode.isEmpty() && (cdSub.contains(normCode) || lowTitle.contains(normCode)))
                        || matchesSubject(cd.optString("subject", ""), code, name);
                if (matches) matchedCloud.add(cd);
            }
            if (!matchedCloud.isEmpty()) {
                spacer(details, 14);
                details.addView(pill("MORE CLOUD NOTES & PAPERS (" + matchedCloud.size() + ")", 0xffeef2ff, accent));
                spacer(details, 6);
                for (int i = 0; i < Math.min(matchedCloud.size(), 40); i++) {
                    JSONObject cd = matchedCloud.get(i);
                    String cTitle = cd.optString("title", "PDF");
                    String cId = cd.optString("id");
                    String cSub = cd.optString("subject", code.isEmpty() ? name : code);
                    boolean cached = DocumentStorageClient.cachedPdf(this, cId, cTitle) != null;
                    addSubjectMaterialRow(details, palette, cTitle,
                            cached ? "Saved offline" : "Cloud PDF · " + DocumentStorageClient.formatBytes(cd.optLong("file_size", 0)),
                            cached,
                            () -> {
                                if (activeSubjectDialog != null) { activeSubjectDialog.dismiss(); activeSubjectDialog = null; }
                                openCloudDocumentById(cId, cTitle, cSub);
                            },
                            () -> downloadCloudDocOnly(cId, cTitle, subject),
                            () -> deleteSubjectMaterial(cId, cTitle, cSub, subject));
                }
            }
        }
        spacer(details, 18);
        details.addView(text("My books and notes", 17, ink, true));
        JSONArray ownFiles = StudyLibrary.current(this);
        int ownCount = 0;
        for (int index = 0; index < ownFiles.length(); index++) {
            JSONObject file = ownFiles.optJSONObject(index);
            if (file == null || !matchesSubject(file.optString("subject"), code, name)) continue;
            ownCount++;
            Button openFile = button(file.optString("title", "Untitled") + " · " + file.optString("category"), 0xfff0eefb, ink);
            spacer(details, 6); details.addView(openFile);
            openFile.setOnClickListener(v -> openLibraryItem(file));
        }
        if (ownCount == 0) { spacer(details, 6); details.addView(text("No personal books or notes for this subject yet.", 13, muted, false)); }
        spacer(details, 8);
        Button upload = button("+ Upload a book for this subject", ink, Color.WHITE); details.addView(upload);
        upload.setOnClickListener(v -> {
            pendingFileCategory = "Books"; pendingFileSubject = code.isEmpty() ? name : code;
            if (activeSubjectDialog != null) { activeSubjectDialog.dismiss(); activeSubjectDialog = null; }
            launchStudyPicker();
        });
        spacer(details, 18);
        details.addView(text("What I need to finish", 17, ink, true));
        JSONArray reminders = EngineeringPlanner.reminders(this);
        int reminderCount = 0;
        for (int index = 0; index < reminders.length(); index++) {
            JSONObject reminder = reminders.optJSONObject(index);
            if (reminder == null || !matchesSubject(reminder.optString("subjectCode"), code, name)
                    && !matchesSubject(reminder.optString("subjectName"), code, name)) continue;
            reminderCount++;
            String status = reminder.optBoolean("done") ? "Done" : "Due " + reminder.optString("due");
            Button reminderButton = button(reminder.optString("title") + "\n" + status, 0xfff0eefb, ink);
            reminderButton.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            spacer(details, 6); details.addView(reminderButton);
            reminderButton.setOnClickListener(v -> new WorkspaceScreens(this).taskDetails(reminder, () -> {
                refreshActiveScreen();
                showSubjectDetails(subject);
            }));
        }
        if (reminderCount == 0) { spacer(details, 6); details.addView(text("No deadlines for this subject yet.", 13, muted, false)); }
        spacer(details, 8);
        Button addReminder = button("+ Add subject reminder", ink, Color.WHITE); details.addView(addReminder);
        addReminder.setOnClickListener(v -> {
            if (activeSubjectDialog != null) activeSubjectDialog.dismiss();
            new WorkspaceScreens(this).editTask(null, subject, () -> {
                refreshActiveScreen();
                showSubjectDetails(subject);
            });
        });
        spacer(details, 9);
        Button task = button("+ Add to study tasks", Color.rgb(224, 240, 246), ink);
        details.addView(task);
        task.setOnClickListener(v -> {
            JSONArray all = tasks(); JSONObject item = new JSONObject();
            try {
                item.put("title", "Study " + (code.isEmpty() ? name : code + " " + name));
                item.put("id", java.util.UUID.randomUUID().toString()).put("subjectCode", code).put("subjectName", name);
                item.put("kind", "Task").put("priority", "Normal").put("due", LocalDate.now().toString());
                item.put("done", false); all.put(item); saveTasks(all);
                Toast.makeText(this, "Added to Tasks", Toast.LENGTH_SHORT).show();
                refreshActiveScreen();
                showSubjectDetails(subject);
            } catch (JSONException ignored) { }
        });
        spacer(details, 9);
        Button makeCard = button("+ Create review card", Color.rgb(224, 240, 246), ink);
        details.addView(makeCard);
        makeCard.setOnClickListener(v -> new WorkspaceScreens(this).createCardFromNote(code.isEmpty() ? name : code + " · " + name, "", ""));
        if ("1BCS302".equalsIgnoreCase(code)) {
            spacer(details, 9);
            int pendingCards = StarterFlashcards.pendingJavaCount(this);
            Button starterDeck = button(pendingCards > 0
                    ? "+ Load 1BCS302 Java starter cards (" + pendingCards + ")"
                    : "Java 1BCS302 starter cards loaded ✓", 0xfff0eefb, ink);
            details.addView(starterDeck);
            starterDeck.setOnClickListener(v -> {
                int added = StarterFlashcards.installJavaStarterDeck(this);
                Toast.makeText(this, added > 0
                        ? "Added " + added + " Java flashcards to Review cards"
                        : "1BCS302 starter flashcards are already in Review cards", Toast.LENGTH_SHORT).show();
                refreshActiveScreen();
                showSubjectDetails(subject);
            });
        }
        activeSubjectDialog = new AlertDialog.Builder(this).setTitle(code.isEmpty() ? name : code + " · " + name)
                .setView(scroll).setPositiveButton("Close", null).show();
    }

    private LocalDate parseDue(String value) {
        try { return LocalDate.parse(value); }
        catch (RuntimeException error) { return null; }
    }

    private void addSubjectMaterialRow(LinearLayout parent, int[] palette, String title, String subtitle,
                                       boolean cached, Runnable onOpen, Runnable onDownload, Runnable onDelete) {
        spacer(parent, 6);
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setBackground(rounded(cached ? 0xffecfdf5 : palette[1], cached ? 0xffa7f3d0 : palette[2], 14));
        row.setPadding(dp(12), dp(9), dp(8), dp(9));

        LinearLayout textCol = new LinearLayout(this);
        textCol.setOrientation(LinearLayout.VERTICAL);
        TextView t = text(title, 13, ink, true);
        t.setMaxLines(2);
        t.setEllipsize(TextUtils.TruncateAt.END);
        textCol.addView(t);
        textCol.addView(text(subtitle, 11, cached ? 0xff047857 : muted, false));
        textCol.setOnClickListener(v -> onOpen.run());
        row.addView(textCol, new LinearLayout.LayoutParams(0, -2, 1));

        LinearLayout.LayoutParams iconLp = new LinearLayout.LayoutParams(dp(34), dp(34));
        iconLp.setMargins(dp(4), 0, 0, 0);

        Button openBtn = button("↗", accent, Color.WHITE);
        openBtn.setTextSize(14);
        openBtn.setPadding(0, 0, 0, 0);
        openBtn.setContentDescription("Open PDF");
        openBtn.setOnClickListener(v -> onOpen.run());
        row.addView(openBtn, iconLp);

        Button dlBtn = button(cached ? "✓" : "↓", cached ? 0xff16a34a : 0xffe0e7ff, cached ? Color.WHITE : accent);
        dlBtn.setTextSize(14);
        dlBtn.setPadding(0, 0, 0, 0);
        dlBtn.setContentDescription(cached ? "Downloaded offline" : "Download PDF");
        dlBtn.setOnClickListener(v -> onDownload.run());
        row.addView(dlBtn, iconLp);

        Button delBtn = button("✕", 0xfffee2e2, 0xffb91c1c);
        delBtn.setTextSize(13);
        delBtn.setPadding(0, 0, 0, 0);
        delBtn.setContentDescription("Delete PDF");
        delBtn.setOnClickListener(v -> onDelete.run());
        row.addView(delBtn, iconLp);

        parent.addView(row);
    }

    private void downloadSubjectPdfOnly(String asset, String fullTitle, String subKey, JSONObject subject) {
        PdfProgressUi ui = showPdfDownloadDialog(fullTitle);
        DocumentStorageClient.downloadMatchingCloudPdf(this, asset, fullTitle, subKey,
                (pct, dl, tot) -> updatePdfDownloadDialog(ui, pct, dl, tot),
                (ok, msg, file) -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (ui.dialog != null && ui.dialog.isShowing()) ui.dialog.dismiss();
                    if (ok && file != null) {
                        Toast.makeText(this, "Downloaded offline: " + file.getName(), Toast.LENGTH_SHORT).show();
                        showSubjectDetails(subject);
                    } else {
                        handleCloudPdfResult(null, false, msg, null, fullTitle, subKey);
                    }
                });
    }

    private void downloadCloudDocOnly(String docId, String title, JSONObject subject) {
        if (DocumentStorageClient.cachedPdf(this, docId, title) != null) {
            Toast.makeText(this, "Already saved offline.", Toast.LENGTH_SHORT).show();
            return;
        }
        PdfProgressUi ui = showPdfDownloadDialog(title);
        DocumentStorageClient.downloadPdf(this, docId, title,
                (pct, dl, tot) -> updatePdfDownloadDialog(ui, pct, dl, tot),
                (ok, msg, file) -> {
                    if (isFinishing() || isDestroyed()) return;
                    if (ui.dialog != null && ui.dialog.isShowing()) ui.dialog.dismiss();
                    if (ok && file != null) {
                        Toast.makeText(this, "Downloaded offline: " + file.getName(), Toast.LENGTH_SHORT).show();
                        showSubjectDetails(subject);
                    } else {
                        handleCloudPdfResult(null, false, msg, null, title, subject.optString("code"));
                    }
                });
    }

    private void deleteSubjectMaterial(String docId, String title, String subKey, JSONObject subject) {
        boolean hasCached = !docId.isEmpty() && DocumentStorageClient.cachedPdf(this, docId, title) != null;
        boolean adminCloud = !docId.isEmpty() && DocumentStorageClient.isAdmin(this);
        if (!hasCached && !adminCloud) {
            Toast.makeText(this, "No offline copy downloaded on this phone.", Toast.LENGTH_SHORT).show();
            return;
        }
        AlertDialog.Builder b = new AlertDialog.Builder(this)
                .setTitle("Delete " + title + "?")
                .setNegativeButton("Cancel", null);
        if (hasCached) {
            b.setMessage("Remove the downloaded offline copy from this phone"
                    + (adminCloud ? ", or delete it from Semestra Cloud for everyone?" : "?"))
             .setPositiveButton("Remove offline copy", (d, w) -> {
                 DocumentStorageClient.deleteCachedPdf(this, docId, title);
                 Toast.makeText(this, "Removed offline copy.", Toast.LENGTH_SHORT).show();
                 showSubjectDetails(subject);
             });
        } else {
            b.setMessage("Delete this PDF from Semestra Cloud for all students?");
        }
        if (adminCloud) {
            b.setNeutralButton("Delete from Cloud", (d, w) -> DocumentStorageClient.deleteDocument(this, docId, (ok, msg) -> {
                Toast.makeText(this, msg, Toast.LENGTH_LONG).show();
                if (ok) {
                    DocumentStorageClient.deleteCachedPdf(this, docId, title);
                    DocumentStorageClient.listDocuments(this, (lOk, lMsg, items) -> showSubjectDetails(subject));
                }
            }));
        }
        b.show();
    }

    private void openBundledFile(String asset, String title, String subject) {
        if (!asset.endsWith(".pdf")) {
            try {
                Uri uri = BundledStudyFileProvider.uriFor(getPackageName(), asset);
                String type = getContentResolver().getType(uri);
                Intent open = new Intent(Intent.ACTION_VIEW).setDataAndType(uri, type)
                        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
                startActivity(open);
            } catch (Exception error) {
                new AlertDialog.Builder(this).setMessage("Install a document viewer to open this study file.")
                        .setPositiveButton("OK", null).show();
            }
            return;
        }
        if (activeDocumentDialog != null) { activeDocumentDialog.dismiss(); activeDocumentDialog = null; }
        try { activeDocumentDialog = BundledPdfReader.show(this, asset, title, subject); }
        catch (java.io.FileNotFoundException notBundled) {
            openCloudPdfDirect(asset, title, subject);
        }
        catch (Exception error) {
            new AlertDialog.Builder(this).setMessage("Could not open this PDF. " + error.getMessage())
                    .setPositiveButton("OK", null).show();
        }
    }

    private static final class PdfProgressUi {
        final AlertDialog dialog;
        final android.widget.ProgressBar bar;
        final TextView status;
        PdfProgressUi(AlertDialog dialog, android.widget.ProgressBar bar, TextView status) {
            this.dialog = dialog;
            this.bar = bar;
            this.status = status;
        }
    }

    private void openCloudPdfDirect(String asset, String title, String subject) {
        PdfProgressUi ui = showPdfDownloadDialog(title);
        DocumentStorageClient.downloadMatchingCloudPdf(this, asset, title, subject,
                (pct, dl, tot) -> updatePdfDownloadDialog(ui, pct, dl, tot),
                (ok, msg, file) -> handleCloudPdfResult(ui.dialog, ok, msg, file, title, subject));
    }

    void openCloudDocumentById(String docId, String title, String subject) {
        java.io.File cached = DocumentStorageClient.cachedPdf(this, docId, title);
        if (cached != null) {
            try {
                activeDocumentDialog = BundledPdfReader.showUri(this, Uri.fromFile(cached), title, subject);
            } catch (Exception e) {
                Toast.makeText(this, "Could not open PDF: " + e.getMessage(), Toast.LENGTH_LONG).show();
            }
            return;
        }
        PdfProgressUi ui = showPdfDownloadDialog(title);
        DocumentStorageClient.downloadPdf(this, docId, title,
                (pct, dl, tot) -> updatePdfDownloadDialog(ui, pct, dl, tot),
                (ok, msg, file) -> handleCloudPdfResult(ui.dialog, ok, msg, file, title, subject));
    }

    private PdfProgressUi showPdfDownloadDialog(String title) {
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(20), dp(16), dp(20), dp(16));
        box.addView(text(title == null || title.isEmpty() ? "Downloading PDF…" : title, 15, ink, true));
        spacer(box, 8);
        android.widget.ProgressBar bar = new android.widget.ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        bar.setIndeterminate(true);
        bar.setMax(100);
        box.addView(bar);
        spacer(box, 6);
        TextView status = text("Connecting to Semestra Cloud… 0%", 12, muted, false);
        box.addView(status);
        AlertDialog dlg = new AlertDialog.Builder(this).setView(box).setCancelable(false).show();
        return new PdfProgressUi(dlg, bar, status);
    }

    private void updatePdfDownloadDialog(PdfProgressUi ui, int pct, long downloaded, long total) {
        if (ui == null || isFinishing() || isDestroyed()) return;
        if (pct >= 0) {
            if (ui.bar.isIndeterminate()) ui.bar.setIndeterminate(false);
            ui.bar.setProgress(pct);
            String sizeInfo = total > 0
                    ? " (" + DocumentStorageClient.formatBytes(downloaded) + " / " + DocumentStorageClient.formatBytes(total) + ")"
                    : "";
            ui.status.setText("Downloading… " + pct + "%" + sizeInfo);
        } else {
            ui.status.setText("Downloading… " + DocumentStorageClient.formatBytes(downloaded));
        }
    }

    private void handleCloudPdfResult(AlertDialog progress, boolean ok, String msg, java.io.File file,
                                      String title, String subject) {
        if (isFinishing() || isDestroyed()) return;
        if (progress != null && progress.isShowing()) progress.dismiss();
        if (ok && file != null) {
            try {
                if (activeDocumentDialog != null) { activeDocumentDialog.dismiss(); activeDocumentDialog = null; }
                activeDocumentDialog = BundledPdfReader.showUri(this, Uri.fromFile(file), title, subject);
            } catch (Exception e) {
                new AlertDialog.Builder(this).setMessage("Could not open downloaded PDF: " + e.getMessage())
                        .setPositiveButton("OK", null).show();
            }
            return;
        }
        if ("SIGN_IN_REQUIRED".equals(msg) || (msg != null && msg.toLowerCase(Locale.ROOT).contains("sign in"))) {
            new AlertDialog.Builder(this)
                    .setTitle("Sign in to open cloud PDF")
                    .setMessage("Sign in with your Semestra account to download and read this PDF directly in the app.")
                    .setPositiveButton("Sign in", (d, w) -> openWorkspace("Cloud account"))
                    .setNegativeButton("Cancel", null)
                    .show();
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle(title == null || title.isEmpty() ? "PDF unavailable" : title)
                .setMessage(msg == null || msg.isEmpty() ? "Could not download this PDF right now." : msg)
                .setPositiveButton("Browse Cloud PDFs", (d, w) -> {
                    DocumentsScreen.setPendingSearch(title != null && !title.isEmpty() ? title : subject);
                    openWorkspace("Documents");
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void linkButton(LinearLayout parent, String label, String address) {
        if (label == null || label.trim().isEmpty() || address == null || !address.startsWith("https://")) return;
        Button open = button(label + "  ›", Color.rgb(224, 240, 246), ink);
        spacer(parent, 6); parent.addView(open);
        open.setOnClickListener(v -> MiniBrowserActivity.open(this, address, label, false));
    }

    private String streamName(String code) {
        for (int index = 0; index < STREAM_CODES.length; index++) if (STREAM_CODES[index].equals(code)) return STREAM_NAMES[index];
        return code;
    }

    private void renderToday() {
        showFocusReviewIfNeeded();
        LinearLayout study = card(pageBody);
        study.setBackground(gradientRounded(0xff111827, 0xff17251e, 26)); study.setElevation(dp(4));
        LinearLayout heroTop = new LinearLayout(this); heroTop.setGravity(Gravity.CENTER_VERTICAL);
        heroTop.addView(text("TIME TO FOCUS", 10, green, true), new LinearLayout.LayoutParams(0, -2, 1));
        int focusMinsToday = FocusEngine.dailyMinutes(this);
        int focusStreak = FocusEngine.streakDays(this);
        TextView focusHeroPill = pill(focusMinsToday + "M TODAY  ·  " + focusStreak + "D STREAK", 0xff29382c, green);
        focusHeroPill.setOnClickListener(v -> openWorkspace("Insights"));
        heroTop.addView(focusHeroPill); study.addView(heroTop);
        spacer(study, 12);
        int goal = Math.max(1, Prefs.get(this).getInt("daily_focus_goal", 180));
        int achieved = FocusEngine.dailyMinutes(this);
        FrameLayout dashboardRing = new FrameLayout(this); study.addView(dashboardRing, new LinearLayout.LayoutParams(-1, dp(120)));
        FocusRingView progressRing = new FocusRingView(this); progressRing.setProgress((float) achieved / goal);
        dashboardRing.addView(progressRing, new FrameLayout.LayoutParams(-1, -1));
        LinearLayout ringContent = new LinearLayout(this); ringContent.setOrientation(LinearLayout.VERTICAL); ringContent.setGravity(Gravity.CENTER);
        TextView achievedLabel = text(achieved + "m", 36, Color.WHITE, true); achievedLabel.setGravity(Gravity.CENTER); ringContent.addView(achievedLabel);
        spacer(ringContent, 5); TextView goalLabel = text("of " + goal + " min goal", 12, 0xffb7c0b8, false); goalLabel.setGravity(Gravity.CENTER); ringContent.addView(goalLabel);
        dashboardRing.addView(ringContent, new FrameLayout.LayoutParams(-1, -1));
        dashboardRing.setContentDescription(achieved + " minutes focused today of a " + goal + " minute goal. Tap to change goal.");
        dashboardRing.setOnClickListener(v -> chooseFocusGoal());
        spacer(study, 6); TextView nextSession = text("NEXT SESSION  ·  " + ("stopwatch".equals(selectedMode()) ? "Stopwatch" : selectedMinutes() + " minutes"), 12, 0xffb7c0b8, true);
        nextSession.setGravity(Gravity.CENTER); study.addView(nextSession);
        spacer(study, 14);
        LinearLayout presets = new LinearLayout(this);
        addFocusPreset(presets, "15m Quick", "timer", 15, 5);
        addFocusPreset(presets, "25m Pomo", "pomodoro", 25, 5);
        addFocusPreset(presets, "45m Deep", "timer", 45, 5);
        addFocusPreset(presets, "60m Lab", "timer", 60, 10);
        study.addView(presets);
        spacer(study, 12);
        LinearLayout choices = new LinearLayout(this);
        study.addView(choices);
        Button mode = button(modeLabel(selectedMode()) + "  ▾", 0xff30394d, Color.WHITE);
        mode.setTextSize(12); choices.addView(mode, new LinearLayout.LayoutParams(0, dp(44), 1));
        mode.setOnClickListener(v -> chooseMode());
        if (!"stopwatch".equals(selectedMode())) {
            View gap = new View(this); choices.addView(gap, new LinearLayout.LayoutParams(dp(8), 1));
            Button durationButton = button(selectedMinutes() + " minutes  ▾", 0xff30394d, Color.WHITE);
            durationButton.setTextSize(12); choices.addView(durationButton, new LinearLayout.LayoutParams(0, dp(44), 1));
            durationButton.setOnClickListener(v -> chooseDuration());
        }
        if ("pomodoro".equals(selectedMode())) {
            spacer(study, 8);
            Button settings = button("Break " + selectedBreak() + " min  ·  " + selectedCycles() + " rounds   ▾", 0xff30394d, Color.WHITE);
            study.addView(settings); settings.setOnClickListener(v -> configurePomodoro());
        }
        spacer(study, 10);
        String focusSubjectLabel = Prefs.get(this).getString("focus_context_subject", "General study");
        String focusTaskLabel = Prefs.get(this).getString("focus_context_title", "");
        Button intention = button("Studying: " + focusSubjectLabel + (focusTaskLabel.isEmpty() ? "" : " · " + focusTaskLabel), 0xff30394d, Color.WHITE);
        study.addView(intention); spacer(study, 8);
        intention.setOnClickListener(v -> chooseFocusContext());
        boolean strictSelected = Prefs.strict(this);
        LinearLayout strictRow = new LinearLayout(this);
        Button easyModeBtn = button(strictSelected ? "Easy mode (Pause/Stop)" : "✓ Easy mode (Pause/Stop)",
                strictSelected ? 0xff30394d : 0xff2b5b49, Color.WHITE);
        easyModeBtn.setTextSize(12);
        Button strictModeBtn = button(strictSelected ? "✓ Strict mode (Locked)" : "Strict mode (Locked)",
                strictSelected ? 0xff7a3340 : 0xff30394d, Color.WHITE);
        strictModeBtn.setTextSize(12);
        strictRow.addView(easyModeBtn, new LinearLayout.LayoutParams(0, dp(42), 1));
        strictRow.addView(new View(this), new LinearLayout.LayoutParams(dp(8), 1));
        strictRow.addView(strictModeBtn, new LinearLayout.LayoutParams(0, dp(42), 1));
        study.addView(strictRow); spacer(study, 8);
        easyModeBtn.setOnClickListener(v -> {
            Prefs.get(this).edit().putBoolean("strict", false).apply();
            showSlides(PAGE_TODAY);
        });
        strictModeBtn.setOnClickListener(v -> {
            if ("stopwatch".equals(selectedMode())) {
                Prefs.get(this).edit().putString("focus_mode", "timer").apply();
            }
            Prefs.get(this).edit().putBoolean("strict", true).apply();
            showSlides(PAGE_TODAY);
        });
        String soundKind = FocusSoundscapes.selected(this);
        Button soundBtn = button("Ambient sound: " + FocusSoundscapes.label(this, soundKind)
                + (FocusSoundscapes.SOUND_NONE.equals(soundKind) ? "  ▾" : " · " + FocusSoundscapes.volumePercent(this) + "%  ▾"),
                0xff30394d, Color.WHITE);
        soundBtn.setTextSize(12);
        study.addView(soundBtn);
        spacer(study, 8);
        soundBtn.setOnClickListener(v -> chooseAmbientSoundDialog(() -> showSlides(PAGE_TODAY)));

        Button start = button("Begin focus session   →", green, ink); study.addView(start, new LinearLayout.LayoutParams(-1, dp(50)));
        start.setOnClickListener(v -> {
            if (!serviceEnabled() || !GuardService.isConnected()) {
                new AlertDialog.Builder(this).setTitle("Turn on study shield")
                        .setMessage("To keep other apps closed during a study focus session, enable Semestra study shield in Android Accessibility settings, then return here to begin.")
                        .setNegativeButton("Not now", null)
                        .setPositiveButton("Open Accessibility", (dialog, which) ->
                                openAccessibilitySetup()).show();
                return;
            }
            if (Prefs.strict(this) && "stopwatch".equals(selectedMode())) {
                new AlertDialog.Builder(this).setMessage("Strict mode needs a timed session. Choose Timer or Pomodoro.").setPositiveButton("OK", null).show(); return;
            }
            String focusProfile = StudyCatalog.selectionKey(this);
            if (!focusProfile.equals(Prefs.get(this).getString("focus_context_profile", ""))) {
                Prefs.get(this).edit().putString("focus_context_profile", focusProfile)
                        .putString("focus_context_subject", "General study").remove("focus_context_task").remove("focus_context_title").apply();
            }
            if (Prefs.strict(this)) {
                new AlertDialog.Builder(this)
                        .setTitle("Start a locked study session?")
                        .setMessage("You cannot pause, take an app break, or end this session early. Only your chosen important apps, calls and essential Android safety screens remain available until the timer finishes.\n\nYou can still disable or uninstall Semestra from Android for your safety.")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Start locked session", (dialog, which) -> beginFocusSession())
                        .show();
            } else beginFocusSession();
        });
        spacer(study, 8);
        Button allowedApps = button("Choose apps allowed during focus", 0xff30394d, Color.WHITE);
        study.addView(allowedApps, new LinearLayout.LayoutParams(-1, dp(46)));
        allowedApps.setOnClickListener(v -> showSlides(PAGE_BLOCKING));

        spacer(pageBody, 16);
        DisciplineScore.Result score = DisciplineScore.compute(this, LocalDate.now());
        int habitsDone = DisciplineHabits.doneTodayCount(this, LocalDate.now());
        int habitsTotal = DisciplineHabits.totalCount(this);
        LinearLayout pulse = card(pageBody);
        LinearLayout pulseTop = new LinearLayout(this); pulseTop.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout pulseText = new LinearLayout(this); pulseText.setOrientation(LinearLayout.VERTICAL);
        pulseText.addView(text("Study readiness · " + score.score + "/100", 18, ink, true));
        spacer(pulseText, 3);
        pulseText.addView(text(score.tier + "  ·  " + (habitsTotal == 0 ? "Set up daily routine" : habitsDone + "/" + habitsTotal + " routine items today"), 12, muted, false));
        pulseTop.addView(pulseText, new LinearLayout.LayoutParams(0, -2, 1));
        pulseTop.addView(pill(FocusEngine.streakDays(this) + "D STREAK", 0xffe9f5dc, 0xff3f6d2b));
        pulse.addView(pulseTop);
        spacer(pulse, 12);
        LinearLayout pulseActions = new LinearLayout(this);
        Button habitsBtn = button(habitsTotal == 0 ? "Start study routine" : "Routine (" + habitsDone + "/" + habitsTotal + ")", 0xfff0eefb, ink);
        habitsBtn.setTextSize(12);
        pulseActions.addView(habitsBtn, new LinearLayout.LayoutParams(0, dp(42), 1));
        habitsBtn.setOnClickListener(v -> openWorkspace("Habits"));
        View pulseGap = new View(this); pulseActions.addView(pulseGap, new LinearLayout.LayoutParams(dp(8), 1));
        Button insightsBtn = button("View progress", accent, Color.WHITE);
        insightsBtn.setTextSize(12);
        pulseActions.addView(insightsBtn, new LinearLayout.LayoutParams(0, dp(42), 1));
        insightsBtn.setOnClickListener(v -> openWorkspace("Insights"));
        pulse.addView(pulseActions);

        spacer(pageBody, 16); new WorkspaceScreens(this).today(pageBody);
        if (!serviceEnabled() || !GuardService.isConnected()) { spacer(pageBody, 16); protectionCard(pageBody); }
        spacer(pageBody, 20); TextView toolsHeading = text("STUDY SHIELD & SCHEDULE", 11, muted, true); pageBody.addView(toolsHeading); spacer(pageBody, 8);
        LinearLayout toolRow = new LinearLayout(this); pageBody.addView(toolRow);
        shortcut(toolRow, "shield", "App shield", "Short videos & allowlist", PAGE_BLOCKING);
        shortcut(toolRow, "calendar", "Study schedule", "Timed study windows", PAGE_PLAN);
        spacer(pageBody, 12);
    }

    private void addFocusPreset(LinearLayout row, String label, String mode, int minutes, int rest) {
        boolean active = mode.equals(selectedMode()) && minutes == selectedMinutes();
        Button chip = button(label, active ? green : 0xff252f43, active ? ink : Color.WHITE);
        chip.setTextSize(11);
        chip.setPadding(dp(4), dp(6), dp(4), dp(6));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, dp(38), 1);
        lp.setMargins(dp(2), 0, dp(2), 0);
        row.addView(chip, lp);
        chip.setOnClickListener(v -> {
            Prefs.get(this).edit().putString("focus_ui_mode", mode)
                    .putInt("focus_ui_minutes", minutes)
                    .putInt("focus_ui_break", rest).apply();
            showSlides(PAGE_TODAY);
        });
    }

    private void beginFocusSession() {
        FocusEngine.start(this, selectedMode(), selectedMinutes(), selectedBreak(), selectedCycles());
        String soundKind = FocusSoundscapes.selected(this);
        if (!FocusSoundscapes.SOUND_NONE.equals(soundKind)) FocusSoundscapes.play(this, soundKind);
        showFocusPage();
        handler.removeCallbacks(tick);
        handler.post(tick);
    }

    private void chooseAmbientSoundDialog(Runnable onUpdated) {
        String[] labels = {
                "Off (Silent)",
                "Brown noise (deep room-chatter blocker)",
                "Steady rain (soft focus rain)",
                "40Hz focus hum (deep concentration)"
        };
        String customName = FocusSoundscapes.customLabel(this);
        java.util.List<String> labelList = new ArrayList<>();
        java.util.List<String> kindList = new ArrayList<>();
        labelList.add("Off"); kindList.add(FocusSoundscapes.SOUND_NONE);
        labelList.add("Brown noise (warm, deep)"); kindList.add(FocusSoundscapes.SOUND_BROWN);
        labelList.add("Steady rain (soft mask)"); kindList.add(FocusSoundscapes.SOUND_RAIN);
        labelList.add("40Hz focus hum (deep concentration)"); kindList.add(FocusSoundscapes.SOUND_GAMMA);
        if (!customName.isEmpty()) {
            labelList.add("Phone audio: " + customName);
            kindList.add(FocusSoundscapes.SOUND_CUSTOM);
        }
        labelList.add("Choose audio from phone storage…");
        kindList.add("PICK_CUSTOM");

        new AlertDialog.Builder(this)
                .setTitle("Ambient focus soundscape")
                .setItems(labelList.toArray(new String[0]), (d, which) -> {
                    String k = kindList.get(which);
                    if ("PICK_CUSTOM".equals(k)) {
                        launchAudioFilePicker((uriStr, title) -> {
                            FocusSoundscapes.setCustomSound(this, uriStr, title);
                            if (focusPage) FocusSoundscapes.play(this, FocusSoundscapes.SOUND_CUSTOM);
                            Toast.makeText(this, "Selected: " + title, Toast.LENGTH_SHORT).show();
                            if (onUpdated != null) onUpdated.run();
                        });
                        return;
                    }
                    FocusSoundscapes.setSelected(this, k);
                    if (focusPage) {
                        if (FocusSoundscapes.SOUND_NONE.equals(k)) FocusSoundscapes.stop();
                        else FocusSoundscapes.play(this, k);
                    }
                    if (onUpdated != null) onUpdated.run();
                })
                .setNeutralButton("Volume (" + FocusSoundscapes.volumePercent(this) + "%)", (d, w) -> {
                    String[] vols = {"30% (Soft)", "55% (Balanced)", "80% (Strong)"};
                    int[] vals = {30, 55, 80};
                    new AlertDialog.Builder(this).setTitle("Ambient sound volume")
                            .setItems(vols, (d2, i2) -> {
                                FocusSoundscapes.setVolumePercent(this, vals[i2]);
                                if (onUpdated != null) onUpdated.run();
                            }).show();
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void renderProtectionPause(LinearLayout parent) {
        spacer(parent, 14);
        long pauseEnd = Prefs.get(this).getLong("pause_end", 0);
        boolean activePause = pauseEnd > System.currentTimeMillis();
        int pausesToday = Prefs.pausesToday(this);
        pauseButton = button(activePause
                ? "End pause · " + formatDuration(pauseEnd - System.currentTimeMillis())
                : "Pause protection for 5 minutes" + (pausesToday > 0 ? " (" + pausesToday + " used today)" : ""),
                Color.WHITE, muted);
        parent.addView(pauseButton);
        pauseButton.setOnClickListener(v -> {
            long end = Prefs.get(this).getLong("pause_end", 0);
            if (end > System.currentTimeMillis()) {
                Prefs.get(this).edit().putLong("pause_end", 0).apply();
                showSlides(PAGE_BLOCKING);
                return;
            }
            if (Prefs.mindfulPause(this)) openMindfulPauseDialog();
            else {
                Prefs.recordPause(this, 5, "Quick pause");
                showSlides(PAGE_BLOCKING);
            }
        });
        spacer(parent, 12);
    }

    private void openMindfulPauseDialog() {
        LinearLayout box = new LinearLayout(this); box.setOrientation(LinearLayout.VERTICAL); box.setPadding(dp(20), dp(10), dp(20), dp(6));
        TextView countdown = text("Take a slow breath… Wait 10 seconds before pausing protection.", 14, ink, true);
        box.addView(countdown); spacer(box, 10);
        box.addView(text("Pauses used today: " + Prefs.pausesToday(this), 12, muted, false));
        spacer(box, 10);
        EditText reason = field("Why do you need a 5-minute pause? (optional)");
        box.addView(reason);
        AlertDialog dialog = new AlertDialog.Builder(this)
                .setTitle("Mindful pause check")
                .setView(box)
                .setNegativeButton("Stay protected", null)
                .setPositiveButton("Wait 10s", (d, w) -> {
                    Prefs.recordPause(this, 5, reason.getText().toString());
                    showSlides(PAGE_BLOCKING);
                }).create();
        int[] seconds = {10};
        Runnable[] timer = new Runnable[1];
        timer[0] = () -> {
            if (!dialog.isShowing() || isFinishing() || isDestroyed()) return;
            Button ok = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            if (seconds[0] <= 0) {
                countdown.setText("Still need 5 minutes without blocking?");
                ok.setText("Pause 5 minutes");
                ok.setEnabled(true);
            } else {
                ok.setText("Wait " + seconds[0] + "s");
                ok.setEnabled(false);
                seconds[0]--;
                handler.postDelayed(timer[0], 1000);
            }
        };
        dialog.setOnDismissListener(d -> handler.removeCallbacks(timer[0]));
        dialog.setOnShowListener(d -> timer[0].run());
        dialog.show();
    }

    private void addMetric(LinearLayout row, String value, String label) {
        LinearLayout item = new LinearLayout(this); item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER); item.setPadding(dp(3), dp(6), dp(3), dp(6));
        row.addView(item, new LinearLayout.LayoutParams(0, -2, 1));
        TextView number=text(value,25,ink,true); number.setGravity(Gravity.CENTER); item.addView(number); spacer(item,5);
        TextView caption=text(label,11,muted,false); caption.setGravity(Gravity.CENTER); item.addView(caption);
    }
    private void renderBlocking() {
        protectionCard(pageBody); spacer(pageBody, 24); sectionTitle(pageBody,"CHOOSE YOUR BOUNDARIES");
        renderProtectionPause(pageBody);
        Button health = button("Protection health & diagnostics", ink, Color.WHITE); pageBody.addView(health); spacer(pageBody, 12);
        health.setOnClickListener(v -> openWorkspace("Protection health"));
        LinearLayout explore = card(pageBody);
        Switch oneReel = new Switch(this); oneReel.setText("One Reel from Instagram Explore");
        oneReel.setTextColor(ink); oneReel.setTextSize(15); oneReel.setChecked(Prefs.get(this).getBoolean("explore_one_reel", true)); explore.addView(oneReel);
        spacer(explore, 7); explore.addView(text("Open one Reel from Search or Explore. When you swipe to another, Semestra returns you to Explore. Focus sessions keep full protection.", 12, muted, false));
        oneReel.setOnCheckedChangeListener((view, on) -> Prefs.get(this).edit().putBoolean("explore_one_reel", on).apply());
        spacer(explore, 12);
        Switch pauseFriction = new Switch(this); pauseFriction.setText("Mindful pause countdown (10s)");
        pauseFriction.setTextColor(ink); pauseFriction.setTextSize(15); pauseFriction.setChecked(Prefs.mindfulPause(this)); explore.addView(pauseFriction);
        spacer(explore, 5); explore.addView(text("Adds a 10-second breathing pause and tracks daily pauses before disabling blocking.", 12, muted, false));
        pauseFriction.setOnCheckedChangeListener((view, on) -> Prefs.get(this).edit().putBoolean("mindful_pause_friction", on).apply());
        spacer(pageBody, 12);
        LinearLayout scrollLink = card(pageBody); scrollLink.setPadding(dp(16),dp(6),dp(16),dp(6));
        int budget = Prefs.shortVideoBudget(this);
        settingsRow(scrollLink, "clock", "Scroll awareness & daily budget",
                Prefs.videosSeenToday(this) + (budget > 0 ? " / " + budget + " budget" : "") + " videos seen today",
                () -> showSlides(PAGE_COUNTER));
        spacer(pageBody, 12);
        LinearLayout important = card(pageBody);
        important.addView(text("Apps allowed during focus", 19, ink, true)); spacer(important, 6);
        important.addView(text("Choose the few apps you need before starting. Every other app returns to Home during your focus round. Phone and essential Android controls remain available.", 13, muted, false)); spacer(important, 9);
        Button choose = button("+ Choose an app", Color.rgb(224, 240, 246), ink); important.addView(choose);
        choose.setOnClickListener(v -> chooseSideApp());
        if (Prefs.get(this).getBoolean("focus_allow_youtube", false)) {
            LinearLayout ytRow = new LinearLayout(this); ytRow.setGravity(Gravity.CENTER_VERTICAL); spacer(important, 8); important.addView(ytRow);
            ytRow.addView(text("YouTube" + (YouTubeChannelGuard.isProductiveOnlyEnabled(this) ? " (Productive channels only)" : ""), 15, ink, false), new LinearLayout.LayoutParams(0, dp(45), 1));
            Button removeYt = button("Remove", Color.WHITE, muted); ytRow.addView(removeYt);
            removeYt.setOnClickListener(v -> { Prefs.get(this).edit().putBoolean("focus_allow_youtube", false).apply(); showSlides(PAGE_BLOCKING); });
        }
        JSONArray selected = sideApps();
        for (int index = 0; index < selected.length(); index++) {
            JSONObject item = selected.optJSONObject(index); if (item == null) continue;
            int selectedIndex = index;
            LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); spacer(important, 8); important.addView(row);
            row.addView(text(item.optString("label", item.optString("package")), 15, ink, false), new LinearLayout.LayoutParams(0, dp(45), 1));
            Button remove = button("Remove", Color.WHITE, muted); row.addView(remove);
            remove.setOnClickListener(v -> { JSONArray apps = sideApps(); apps.remove(selectedIndex); saveSideApps(apps); showSlides(PAGE_BLOCKING); });
        }
        spacer(important, 10);
        Switch ytProductiveOnly = new Switch(this);
        ytProductiveOnly.setText("YouTube: Only productive channels allowed");
        ytProductiveOnly.setTextColor(ink);
        ytProductiveOnly.setTextSize(14);
        ytProductiveOnly.setChecked(YouTubeChannelGuard.isProductiveOnlyEnabled(this));
        important.addView(ytProductiveOnly);
        spacer(important, 4);
        important.addView(text("Blocks YouTube Shorts and non-study video channels during Focus while keeping your selected study channels open.", 12, muted, false));
        ytProductiveOnly.setOnCheckedChangeListener((view, on) -> {
            YouTubeChannelGuard.setProductiveOnlyEnabled(this, on);
            if (on) Prefs.get(this).edit().putBoolean("focus_allow_youtube", true).apply();
            showSlides(PAGE_BLOCKING);
        });
        spacer(important, 8);
        Button manageChannels = button("Productive YouTube channels (" + YouTubeChannelGuard.allowedChannels(this).size() + ")", Color.rgb(224, 240, 246), ink);
        important.addView(manageChannels);
        manageChannels.setOnClickListener(v -> showProductiveChannelsDialog());
        spacer(pageBody, 12);
        for (int index = 0; index < APP_NAMES.length; index++) addAppControl(index);
        LinearLayout blocked = card(pageBody);
        blocked.addView(text("Apps blocked in scheduled study windows", 19, ink, true)); spacer(blocked, 6);
        blocked.addView(text("For daily scheduled windows, choose extra apps to block. Focus sessions are stricter: all apps are closed except the ones you allow below.", 13, muted, false)); spacer(blocked, 9);
        Button selectBlocked = button("Choose apps · " + Prefs.focusBlockedPackages(this).size() + " selected", Color.rgb(224, 240, 246), ink);
        blocked.addView(selectBlocked); selectBlocked.setOnClickListener(v -> chooseFocusBlockedApps());
    }

    private void renderScrollAwareness() {
        sectionTitle(pageBody, "YOUR SHORT-VIDEO VIEWING");
        LinearLayout awareness = card(pageBody);
        LinearLayout counterHeader = new LinearLayout(this); counterHeader.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout counterText = new LinearLayout(this); counterText.setOrientation(LinearLayout.VERTICAL);
        counterText.addView(text("Videos seen today", 19, ink, true)); spacer(counterText, 5);
        counterText.addView(text("Shown above Reels, Shorts and Spotlight while viewing", 12, muted, false));
        counterHeader.addView(counterText, new LinearLayout.LayoutParams(0, -2, 1));
        counterHeader.addView(pill(Prefs.videosSeenToday(this) + " TODAY", 0xfff0eefb, accent)); awareness.addView(counterHeader);
        spacer(awareness, 15);
        awareness.addView(text("Reels " + Prefs.videosSeenTodayFor(this, Prefs.INSTAGRAM)
                + "   ·   Shorts " + Prefs.videosSeenTodayFor(this, Prefs.YOUTUBE)
                + "   ·   Spotlight " + Prefs.videosSeenTodayFor(this, Prefs.SNAPCHAT), 13, muted, false));
        spacer(awareness, 7);
        awareness.addView(text(Prefs.scrollToday(this) + " swipes detected today · " + Prefs.scrollTotal(this) + " all time. Viewing counts estimate videos opened, not videos finished.", 12, muted, false));
        spacer(awareness, 15);
        int budget = Prefs.shortVideoBudget(this);
        Button budgetButton = button("Daily short-video budget: " + (budget == 0 ? "Off (block all)" : budget + " videos / day"), Color.rgb(224, 240, 246), ink);
        awareness.addView(budgetButton);
        spacer(awareness, 6);
        awareness.addView(text("Optional daily allowance across Reels, Shorts and Spotlight. Once reached, short videos automatically block while feeds stay usable. Focus sessions always block.", 12, muted, false));
        budgetButton.setOnClickListener(v -> {
            int[] values = {0, 5, 10, 15, 20, 30};
            String[] labels = {"Off — block short videos immediately", "5 videos per day", "10 videos per day", "15 videos per day", "20 videos per day", "30 videos per day"};
            new AlertDialog.Builder(this).setTitle("Daily short-video budget")
                    .setItems(labels, (d, which) -> {
                        Prefs.get(this).edit().putInt("short_video_daily_budget", values[which]).apply();
                        showSlides(PAGE_COUNTER);
                    }).show();
        });
        spacer(awareness, 15);
        Switch countUnblocked = new Switch(this); countUnblocked.setText("Count while unblocked"); countUnblocked.setTextSize(14); countUnblocked.setTextColor(ink);
        countUnblocked.setChecked(Prefs.countUnblocked(this)); awareness.addView(countUnblocked);
        spacer(awareness, 6); awareness.addView(text("Counts opened videos and swipes in unblocked apps and during pauses. Counts are estimates and stay on this device.", 12, muted, false));
        spacer(awareness, 12);
        Switch countMode = new Switch(this); countMode.setText("Count instead of blocking"); countMode.setTextSize(14); countMode.setTextColor(ink);
        countMode.setChecked(Prefs.get(this).getBoolean("scroll_count_only", false)); awareness.addView(countMode);
        spacer(awareness, 6); awareness.addView(text("Allow short videos while counting. App limits, entire-app rules and focus sessions still apply.", 12, muted, false));
        spacer(awareness, 12);
        Switch showCounter = new Switch(this); showCounter.setText("Show videos seen at the top"); showCounter.setTextSize(14); showCounter.setTextColor(ink);
        showCounter.setChecked(Prefs.showScrollOverlay(this)); awareness.addView(showCounter);
        spacer(awareness, 6); awareness.addView(text("Displays today's estimated Reels, Shorts or Spotlight count above the video without blocking your taps.", 12, muted, false));
        countUnblocked.setOnCheckedChangeListener((view, on) -> {
            Prefs.get(this).edit().putBoolean("scroll_count_unblocked", on).putBoolean("scroll_count_only", on && countMode.isChecked()).apply();
            if (!on && countMode.isChecked()) countMode.setChecked(false);
        });
        countMode.setOnCheckedChangeListener((view, on) -> {
            if (on && !countUnblocked.isChecked()) countUnblocked.setChecked(true);
            Prefs.get(this).edit().putBoolean("scroll_count_only", on).apply(); showSlides(PAGE_COUNTER);
        });
        showCounter.setOnCheckedChangeListener((view, on) -> Prefs.get(this).edit().putBoolean("scroll_counter_overlay", on).apply());
        spacer(awareness, 12);
        Button resetCount = button("Reset viewing counts", Color.WHITE, muted); awareness.addView(resetCount);
        resetCount.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("Reset viewing counts?")
                .setMessage("This clears the saved video and swipe counts on this device.")
                .setNegativeButton("Cancel", null).setPositiveButton("Reset", (dialog, selected) -> { Prefs.resetScrollCounts(this); showSlides(PAGE_COUNTER); }).show());
    }

    private void addAppControl(int index) {
        String appName = APP_NAMES[index], key = APP_KEYS[index];
        LinearLayout card = card(pageBody);
        LinearLayout top = new LinearLayout(this); top.setGravity(Gravity.CENTER_VERTICAL);
        TextView mark=text(appName.substring(0,1),17,accent,true); mark.setGravity(Gravity.CENTER); mark.setBackground(rounded(0xfff0eefb,Color.TRANSPARENT,12));
        top.addView(mark,new LinearLayout.LayoutParams(dp(36),dp(36)));
        TextView appLabel=text(appName,17,ink,true); appLabel.setPadding(dp(11),0,0,0); top.addView(appLabel, new LinearLayout.LayoutParams(0, -2, 1));
        Switch enabled = new Switch(this); enabled.setChecked(Prefs.get(this).getBoolean(key, true)); top.addView(enabled); card.addView(top);
        enabled.setContentDescription(appName + " protection");
        spacer(card, 4); card.addView(text("" + (index == 0 ? "Reels" : index == 1 ? "Shorts" : "Spotlight") + " are detected from tabs and home-feed viewers.", 13, muted, false));
        Button scope = button(scopeLabel(key), Color.rgb(224, 240, 246), ink); spacer(card, 9); card.addView(scope);
        TextView effective = text("Now: " + Prefs.effectiveRule(this, APP_PACKAGES[index]), 12, muted, false); spacer(card, 8); card.addView(effective);
        scope.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle(appName + " blocking")
                .setItems(new String[]{"Short videos only", "Entire app"}, (dialog, which) -> {
                    Prefs.get(this).edit().putString("mode_" + key, which == 0 ? "shorts" : "app").apply();
                    scope.setText(scopeLabel(key));
                    effective.setText("Now: " + Prefs.effectiveRule(this, APP_PACKAGES[index]));
                }).show());
        Switch focusAccess = new Switch(this); focusAccess.setText("Available during focus"); focusAccess.setTextSize(13); focusAccess.setTextColor(muted);
        focusAccess.setChecked(Prefs.get(this).getBoolean("focus_allow_" + key, false)); spacer(card, 7); card.addView(focusAccess);
        focusAccess.setOnCheckedChangeListener((view, on) -> Prefs.get(this).edit().putBoolean("focus_allow_" + key, on).apply());
        enabled.setOnCheckedChangeListener((view, on) -> { Prefs.get(this).edit().putBoolean(key, on).apply(); effective.setText("Now: " + Prefs.effectiveRule(this, APP_PACKAGES[index])); });
        spacer(pageBody, 10);
    }

    private void renderPlan() {
        sectionTitle(pageBody,"MAKE ROOM FOR STUDY");
        LinearLayout schedule = card(pageBody);
        schedule.addView(text("Named study schedules", 19, ink, true)); spacer(schedule, 5);
        schedule.addView(text(StudySchedules.active(this) ? "Active: " + StudySchedules.activeNames(this) : "Create separate windows for college, evenings and weekends.", 14, muted, false));
        Button manage = button("Manage schedules", ink, Color.WHITE); spacer(schedule, 10); schedule.addView(manage);
        manage.setOnClickListener(v -> openWorkspace("Schedules"));
        spacer(pageBody, 14);
        LinearLayout limits = card(pageBody); limits.addView(text("Daily app limits", 19, ink, true)); spacer(limits, 5);
        limits.addView(text("These limits stop the entire app when its daily time is used. Short-video rules work separately.", 13, muted, false)); spacer(limits, 9);
        Button usage = button(UsageTracker.hasAccess(this) ? "Usage Access enabled" : "Allow Usage Access", ink, Color.WHITE); limits.addView(usage);
        usage.setEnabled(!UsageTracker.hasAccess(this)); usage.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));
        Map<String, Long> usageData = UsageTracker.hasAccess(this) ? UsageTracker.today(this) : null;
        for (int index = 0; index < APP_NAMES.length; index++) addLimitRow(limits, index, usageData);
        if (usageData != null) {
            long weekly = 0; for (long value : UsageTracker.weekTotals(this)) weekly += value;
            spacer(limits, 8); limits.addView(text("Last 7 days across these apps: " + weekly / 3_600_000L + " h " + (weekly / 60_000L) % 60 + " min", 13, muted, false));
        }
    }

    private void addLimitRow(LinearLayout parent, int index, Map<String, Long> usage) {
        String key = APP_KEYS[index]; int limit = Prefs.get(this).getInt("limit_" + key, 0);
        LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); spacer(parent, 10); parent.addView(row);
        long minutes = usage == null || !usage.containsKey(APP_PACKAGES[index]) ? 0 : usage.get(APP_PACKAGES[index]) / 60_000L;
        row.addView(text(APP_NAMES[index] + " · " + minutes + " min", 15, ink, true), new LinearLayout.LayoutParams(0, dp(52), 1));
        Button choose = button(limit == 0 ? "No limit" : limit + " min", Color.rgb(224, 240, 246), ink); row.addView(choose);
        int[] values = {0, 5, 10, 15, 20, 30, 45, 60, 90, 120}; String[] labels = new String[values.length];
        for (int number = 0; number < values.length; number++) labels[number] = values[number] == 0 ? "No limit" : values[number] + " minutes";
        choose.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle(APP_NAMES[index] + " daily limit").setItems(labels, (dialog, selected) -> {
            Prefs.get(this).edit().putInt("limit_" + key, values[selected]).apply(); showSlides(PAGE_PLAN);
        }).show());
        int launchLimit = Prefs.get(this).getInt("launch_limit_" + key, 0);
        Button launches = button(launchLimit == 0 ? "No open limit" : launchLimit + " opens", Color.rgb(224, 240, 246), ink);
        spacer(parent, 6); parent.addView(launches);
        int[] launchValues = {0, 1, 2, 3, 5, 10, 15, 20}; String[] launchLabels = new String[launchValues.length];
        for (int n = 0; n < launchValues.length; n++) launchLabels[n] = launchValues[n] == 0 ? "No daily open limit" : launchValues[n] + " opens per day";
        launches.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle(APP_NAMES[index] + " daily opens")
                .setMessage("Requires Usage Access. Internal screens inside the same app do not count as another open.")
                .setItems(launchLabels, (dialog, selected) -> { Prefs.get(this).edit().putInt("launch_limit_" + key, launchValues[selected]).apply(); showSlides(PAGE_PLAN); }).show());
    }

    private void renderTasks() {
        new WorkspaceScreens(this).planner(pageBody, false);
    }

    private void renderAi() {
        pageBody.addView(text("Built-in Semestra Study AI — ask about your subjects, SGPA, today's plan, tasks, or notes anytime. No API key needed.", 13, muted, false));
        spacer(pageBody, 10);
        HorizontalScrollView chipsScroll = new HorizontalScrollView(this);
        chipsScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout chipsRow = new LinearLayout(this);
        chipsScroll.addView(chipsRow);
        pageBody.addView(chipsScroll);
        spacer(pageBody, 12);
        LinearLayout chat = card(pageBody);
        chat.addView(text("Your question", 19, ink, true)); spacer(chat, 6);
        EditText question = field("Ask about OS, DSA, SGPA, today's plan, or notes...");
        question.setMinLines(3);
        question.setGravity(Gravity.TOP);
        question.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        question.setText(aiDraft);
        chat.addView(question);
        spacer(chat, 9);
        Button send = button("Ask AI", accent, Color.WHITE); chat.addView(send);
        spacer(pageBody, 13);
        LinearLayout answerCard = card(pageBody);
        answerCard.addView(text("Latest answer", 19, ink, true)); spacer(answerCard, 8);
        String previousQuestion = Prefs.get(this).getString("study_ai_last_question", "");
        String previousAnswer = Prefs.get(this).getString("study_ai_last_answer", "");
        if (!previousQuestion.isEmpty()) {
            answerCard.addView(text("You asked: " + previousQuestion, 13, muted, false)); spacer(answerCard, 8);
        }
        TextView answer = text(previousAnswer.isEmpty() ? "Tap a quick prompt above or ask any study question!" : previousAnswer, 15, ink, false);
        answerCard.addView(answer);
        String[] quickPrompts = {"Plan my study today", "How is my SGPA?", "Check my notes", "Exam revision tips"};
        for (String qp : quickPrompts) {
            Button qb = button(qp, 0xffeef2ff, accent);
            qb.setTextSize(11);
            qb.setPadding(dp(12), dp(6), dp(12), dp(6));
            LinearLayout.LayoutParams qLp = new LinearLayout.LayoutParams(-2, dp(34));
            qLp.setMargins(0, 0, dp(6), 0);
            qb.setOnClickListener(v -> {
                question.setText(qp);
                send.performClick();
            });
            chipsRow.addView(qb, qLp);
        }
        send.setOnClickListener(v -> {
            String prompt = question.getText().toString().trim();
            if (prompt.isEmpty()) { question.setError("Enter a question"); return; }
            if (prompt.length() > 6000) { question.setError("Keep questions under 6,000 characters"); return; }
            aiDraft = prompt;
            send.setEnabled(false); answer.setText("Waiting for your AI backend...");
            StudyAssistant.ask(this, prompt, (reply, error) -> {
                if (isFinishing() || isDestroyed()) return;
                send.setEnabled(true);
                if (error != null) { answer.setText(error); return; }
                Prefs.get(this).edit().putString("study_ai_last_question", prompt)
                        .putString("study_ai_last_answer", reply).apply();
                answer.setText(reply);
            });
        });
        spacer(answerCard, 10);
        Button clear = button("Clear latest answer", Color.rgb(224, 240, 246), ink); answerCard.addView(clear);
        clear.setOnClickListener(v -> {
            Prefs.get(this).edit().remove("study_ai_last_question").remove("study_ai_last_answer").apply();
            aiDraft = ""; showSlides(PAGE_AI);
        });
    }

    private void renderSettings() {
        LinearLayout profile = card(pageBody); profile.setOrientation(LinearLayout.HORIZONTAL); profile.setGravity(Gravity.CENTER_VERTICAL);
        profile.setBackground(rounded(0xffeeebfc,Color.TRANSPARENT,22));
        profile.addView(iconTile("user",accent,Color.WHITE,48,16));
        boolean guest = Prefs.get(this).getBoolean("profile_guest", true);
        boolean cloudIn = SupabaseClient.isSignedIn(this);
        LinearLayout profileText = new LinearLayout(this); profileText.setOrientation(LinearLayout.VERTICAL); profileText.setPadding(dp(14),0,0,0);
        profileText.addView(text(cloudIn ? (SupabaseClient.userName(this).isEmpty() ? SupabaseClient.userEmail(this) : SupabaseClient.userName(this)) : (guest ? "Your workspace" : Prefs.get(this).getString("profile_phone", "Your profile")),19,ink,true)); spacer(profileText,5);
        profileText.addView(text(cloudIn ? "Supabase cloud · " + SupabaseClient.userEmail(this) : "Tap to sign in & sync with Supabase cloud",12,muted,false));
        profile.addView(profileText,new LinearLayout.LayoutParams(0,-2,1));
        profile.setOnClickListener(v -> openWorkspace("Cloud account"));
        spacer(pageBody,24); sectionTitle(pageBody,"YOUR WORKSPACE");
        LinearLayout academic=card(pageBody); academic.setPadding(dp(16),dp(5),dp(16),dp(5));
        settingsRow(academic,"user","Cloud account & Supabase sync",cloudIn ? "Signed in · " + SupabaseClient.userEmail(this) : "Sign in, sync workspace & upload files",() -> openWorkspace("Cloud account"));
        settingsRow(academic,"spark","Auto schedule wallpaper",ScheduleWallpaper.isEnabled(this) ? "Enabled · Live tasks & timetable" : "Put pending tasks & schedule on your screen",() -> openWorkspace("Auto Wallpaper"));
        String courseLabel=StudyCatalog.configured(this) ? StudyCatalog.institutionName(this) + " · " + Prefs.get(this).getString("study_stream","") + " · Semester " + Prefs.get(this).getInt("study_semester",1) : "Choose state, institution, stream & semester";
        settingsRow(academic,"book","Academic profile",courseLabel,() -> { academicEditMode=true; showSlides(PAGE_STUDY); });
        settingsRow(academic,"spark","AI study assistant",Prefs.get(this).getString("study_ai_url","").isEmpty() ? "Connect your study assistant" : "Connected to your server",this::editAiUrl);
        String catalogEndpoint = Prefs.get(this).getString("study_backend_url", StudyCatalog.DEFAULT_BACKEND_URL);
        settingsRow(academic,"upload","Syllabus connection",!StudyCatalog.isVtu(this) && catalogEndpoint.equals(StudyCatalog.DEFAULT_BACKEND_URL) ? "VTU catalog only · connect your institution's server" : catalogEndpoint.isEmpty() ? "Offline course pack available" : catalogEndpoint.equals(StudyCatalog.DEFAULT_BACKEND_URL) ? "Semestra library connected" : "Catalog server connected",this::editCatalogUrl);
        settingsRow(academic,"book","Backup & restore","Books, notes, tasks, rules and progress",() -> openWorkspace("Backup & restore"));
        settingsRow(academic,"calendar","Official attendance link",AttendancePortal.portalUrl(this),() -> AttendancePortal.editLinkDialog(this, () -> showSlides(PAGE_SETTINGS)));
        Switch resultsToggle = new Switch(this);
        resultsToggle.setText("Show Exam results");
        resultsToggle.setTextSize(15);
        resultsToggle.setTextColor(ink);
        resultsToggle.setChecked(ResultsPortal.isEnabled(this));
        resultsToggle.setPadding(0, dp(12), 0, dp(12));
        academic.addView(resultsToggle);
        resultsToggle.setOnCheckedChangeListener((btn, checked) -> {
            ResultsPortal.setEnabled(this, checked);
            showSlides(PAGE_SETTINGS);
        });
        if (ResultsPortal.isEnabled(this)) {
            settingsRow(academic,"spark","Exam results link",ResultsPortal.portalUrl(this),() -> ResultsPortal.editLinkDialog(this, () -> showSlides(PAGE_SETTINGS)));
        }
        settingsRow(academic,"clock","Wake-up & study alarms","Alarms, quick presets and 3rd widget sync",() -> openWorkspace("Alarms"));
        settingsRow(academic,"check","Daily study routine",DisciplineHabits.doneTodayCount(this, LocalDate.now()) + " of " + DisciplineHabits.totalCount(this) + " completed today",() -> openWorkspace("Habits"));
        settingsRow(academic,"spark","SGPA & CIE calculator","Track grades, credits and target CGPA",() -> openWorkspace("GPA & CIE"));
        settingsRow(academic,"calendar","Study schedules & app limits","Choose your study windows",() -> showSlides(PAGE_PLAN));
        settingsRow(academic,"upload","College setup code","Apply a reviewed profile, timetable and holidays",() -> new WorkspaceScreens(this).collegeSetupDialog(""));
        settingsRow(academic,"book","Setup & help","Permissions, privacy, imports and support",() -> openWorkspace("Setup & help"));
        spacer(pageBody,24); sectionTitle(pageBody,"PROTECTION & FOCUS");
        LinearLayout access=card(pageBody); access.setPadding(dp(16),dp(5),dp(16),dp(5));
        boolean accessibilityEnabled = serviceEnabled();
        String accessibilityStatus = accessibilityEnabled && GuardService.isConnected() ? "Connected · ready to block"
                : accessibilityEnabled ? "Enabled · service needs reconnect" : "Off · tap to enable protection";
        settingsRow(access,"shield","Accessibility",accessibilityStatus,this::openAccessibilitySetup);
        settingsRow(access,"clock","Usage access",UsageTracker.hasAccess(this) ? "Enabled for daily app limits" : "Optional · enables app time limits",() -> startActivity(new Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)));
        settingsRow(access,"shield","Protection health","Rules, detector decisions and troubleshooting",() -> openWorkspace("Protection health"));
        settingsRow(access,"clock","Alarm & battery reliability",AlarmReliability.summaryLine(this),() -> openWorkspace("Alarm & reliability"));
        settingsRow(access,"shield","Device Administrator",AlarmReliability.isDeviceAdminActive(this) ? "Active · blocks casual uninstall (like Find My Device)" : "Off · tap to enable casual-uninstall protection",() -> openWorkspace("Alarm & reliability"));
        spacer(pageBody,14);
        LinearLayout strict = card(pageBody);
        Switch strictMode = new Switch(this); strictMode.setText("Strict focus sessions"); strictMode.setTextSize(15); strictMode.setTextColor(ink); strictMode.setChecked(Prefs.strict(this)); strict.addView(strictMode);
        strictMode.setOnCheckedChangeListener((view, on) -> {
            if (on && "stopwatch".equals(selectedMode())) {
                strictMode.setChecked(false);
                new AlertDialog.Builder(this).setMessage("Choose Timer or Pomodoro before enabling strict mode.").setPositiveButton("OK", null).show();
                return;
            }
            Prefs.get(this).edit().putBoolean("strict", on).apply();
        });
        spacer(strict, 6); strict.addView(text("Locks Stop, Pause and app breaks for the whole timed session. Important apps and emergency calls stay available. Android still lets the phone owner disable or uninstall the app.", 12, muted, false));
        spacer(pageBody,14);
        LinearLayout quiet = card(pageBody);
        Switch dnd = new Switch(this); dnd.setText("Do Not Disturb during focus"); dnd.setTextSize(15); dnd.setTextColor(ink); dnd.setChecked(Prefs.get(this).getBoolean("focus_dnd", false)); quiet.addView(dnd);
        spacer(quiet,6); quiet.addView(text(FocusDnd.hasAccess(this) ? "Priority calls and alarms follow your Android Do Not Disturb policy; the previous mode is restored after focus." : "Optional Android permission required. The previous interruption mode is restored after focus, including if the app process stops.",12,muted,false));
        dnd.setOnCheckedChangeListener((v, on) -> {
            Prefs.get(this).edit().putBoolean("focus_dnd", on).apply();
            if (on && !FocusDnd.hasAccess(this)) startActivity(new Intent(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS));
        });
        spacer(quiet, 12);
        Switch phaseAlerts = new Switch(this); phaseAlerts.setText("Focus & break completion alerts"); phaseAlerts.setTextSize(15); phaseAlerts.setTextColor(ink);
        phaseAlerts.setChecked(Prefs.get(this).getBoolean("focus_phase_alerts", true)); quiet.addView(phaseAlerts);
        spacer(quiet, 5); quiet.addView(text("Notify when a focus timer, Pomodoro round, or break finishes while you study.", 12, muted, false));
        phaseAlerts.setOnCheckedChangeListener((v, on) -> {
            Prefs.get(this).edit().putBoolean("focus_phase_alerts", on).apply();
            if (on && EngineeringReminderAlarm.permissionNeeded(this)) EngineeringReminderAlarm.requestPermission(this);
            FocusReminderAlarm.sync(this);
        });
        spacer(quiet, 12);
        Switch mindfulToggle = new Switch(this); mindfulToggle.setText("Mindful pause countdown (10s)"); mindfulToggle.setTextSize(15); mindfulToggle.setTextColor(ink);
        mindfulToggle.setChecked(Prefs.mindfulPause(this)); quiet.addView(mindfulToggle);
        mindfulToggle.setOnCheckedChangeListener((v, on) -> Prefs.get(this).edit().putBoolean("mindful_pause_friction", on).apply());
        Button tile = button("Add the Focus Quick Settings tile", Color.rgb(224,240,246), ink); spacer(quiet,9); quiet.addView(tile);
        tile.setOnClickListener(v -> new AlertDialog.Builder(this).setTitle("Quick focus tile")
                .setMessage("Swipe down twice, tap Edit or the pencil, then drag Semestra · Start study focus into your active tiles. The tile opens the focus controls; strict confirmation remains inside Semestra.")
                .setPositiveButton("OK", null).show());
        spacer(pageBody,22);
        TextView footer=text("SEMESTRA  /  " + BuildConfig.VERSION_NAME + "\nEngineering Semester Companion  ·  Privacy first",11,muted,false); footer.setGravity(Gravity.CENTER); pageBody.addView(footer); spacer(pageBody,12);
    }

    private void showFocusPage() {
        if (activeSubjectDialog != null) { activeSubjectDialog.dismiss(); activeSubjectDialog = null; }
        if (activeDocumentDialog != null) { activeDocumentDialog.dismiss(); activeDocumentDialog = null; }
        focusPage = true;
        LinearLayout root = screen(); root.setBackgroundColor(ink); root.setGravity(Gravity.CENTER_HORIZONTAL);
        getWindow().setStatusBarColor(ink);
        getWindow().setNavigationBarColor(ink);
        getWindow().getDecorView().setSystemUiVisibility(0);
        spacer(root, 20);
        TextView focusBadge=pill("SEMESTRA  /  STUDY FOCUS",0xff30394d,green); focusBadge.setGravity(Gravity.CENTER);
        root.addView(focusBadge,new LinearLayout.LayoutParams(-2,-2)); spacer(root,18);
        String activeSubject = Prefs.get(this).getString("focus_session_subject", "General study");
        String activeTaskTitle = Prefs.get(this).getString("focus_session_title", "");
        TextView heading=text(activeTaskTitle.isEmpty() ? activeSubject : activeTaskTitle,23,Color.WHITE,true); heading.setGravity(Gravity.CENTER); root.addView(heading);
        if (!activeTaskTitle.isEmpty()) {
            spacer(root, 4);
            TextView subCaption = text(activeSubject, 13, green, true);
            subCaption.setGravity(Gravity.CENTER);
            root.addView(subCaption);
        }
        spacer(root,16);
        FrameLayout clock = new FrameLayout(this); root.addView(clock,new LinearLayout.LayoutParams(-1,dp(265)));
        focusRing=new FocusRingView(this); clock.addView(focusRing,new FrameLayout.LayoutParams(-1,-1));
        LinearLayout center=new LinearLayout(this); center.setOrientation(LinearLayout.VERTICAL); center.setGravity(Gravity.CENTER);
        clock.addView(center,new FrameLayout.LayoutParams(-1,-1));
        focusTimer = text("", 54, Color.WHITE, false); focusTimer.setTypeface(Typeface.create("sans-serif-light",Typeface.NORMAL)); focusTimer.setGravity(Gravity.CENTER); center.addView(focusTimer);
        spacer(center,10); TextView clockCaption=text("ONE THING AT A TIME",10,0xffa2aec3,true); clockCaption.setGravity(Gravity.CENTER); center.addView(clockCaption);
        spacer(root, 10);
        focusStatus = text("", 14, 0xffb7c0d2, false); focusStatus.setGravity(Gravity.CENTER); root.addView(focusStatus);
        spacer(root, 24);
        LinearLayout guard = new LinearLayout(this); guard.setOrientation(LinearLayout.HORIZONTAL); guard.setGravity(Gravity.CENTER_VERTICAL);
        guard.setPadding(dp(16), dp(14), dp(16), dp(14)); guard.setBackground(rounded(0xff252f43, Color.TRANSPARENT, 18)); root.addView(guard, new LinearLayout.LayoutParams(-1, -2));
        guard.addView(new BrandIcon(this,"shield",green),new LinearLayout.LayoutParams(dp(24),dp(24)));
        TextView protectedLabel=text(serviceEnabled() && GuardService.isConnected() ? "Focus app lock is connected" : "App lock is off · enable it in Android Settings",13,Color.WHITE,true);
        protectedLabel.setPadding(dp(12),0,0,0); guard.addView(protectedLabel,new LinearLayout.LayoutParams(0,-2,1));
        spacer(root, 18);
        Button sideApps = button("Open important apps   →", green, ink); root.addView(sideApps, new LinearLayout.LayoutParams(-1, dp(52))); sideApps.setOnClickListener(v -> showSideApps());
        spacer(root, 10);
        LinearLayout focusToolsRow = new LinearLayout(this);
        Button parkThought = button("Park a distraction", 0xff252f43, Color.WHITE);
        parkThought.setTextSize(12);
        focusToolsRow.addView(parkThought, new LinearLayout.LayoutParams(0, dp(46), 1));
        parkThought.setOnClickListener(v -> parkDistractionDialog());
        focusToolsRow.addView(new View(this), new LinearLayout.LayoutParams(dp(6), 1));
        Button ambientBtn = button("Sound: " + FocusSoundscapes.label(this, FocusSoundscapes.activeKind()), 0xff252f43, Color.WHITE);
        ambientBtn.setTextSize(12);
        focusToolsRow.addView(ambientBtn, new LinearLayout.LayoutParams(0, dp(46), 1));
        ambientBtn.setOnClickListener(v -> chooseAmbientSoundDialog(this::showFocusPage));
        JSONObject linkedTask = activeLinkedTask();
        if (linkedTask != null && !linkedTask.optString("steps").trim().isEmpty()) {
            View toolGap = new View(this); focusToolsRow.addView(toolGap, new LinearLayout.LayoutParams(dp(6), 1));
            Button checklistBtn = button("Checklist", 0xff252f43, Color.WHITE);
            checklistBtn.setTextSize(12);
            focusToolsRow.addView(checklistBtn, new LinearLayout.LayoutParams(0, dp(46), 0.9f));
            checklistBtn.setOnClickListener(v -> openActiveTaskChecklist(linkedTask));
        }
        root.addView(focusToolsRow, new LinearLayout.LayoutParams(-1, -2));
        spacer(root, 10);
        focusBreakButton = button("Take a 5-minute app break", 0xff30394d, Color.WHITE); root.addView(focusBreakButton, new LinearLayout.LayoutParams(-1, dp(50)));
        focusBreakButton.setOnClickListener(v -> { if (Prefs.get(this).getLong("break_end", 0) > System.currentTimeMillis()) Prefs.endBreak(this); else Prefs.startBreak(this); refreshFocusPage(); });
        spacer(root, 10);
        focusTimerPause = button("Pause timer", 0xff30394d, Color.WHITE); root.addView(focusTimerPause, new LinearLayout.LayoutParams(-1, dp(50)));
        focusTimerPause.setOnClickListener(v -> { FocusEngine.togglePause(this); refreshFocusPage(); });
        spacer(root, 10);
        focusAction = button("", Color.rgb(27, 68, 92), Color.WHITE); root.addView(focusAction, new LinearLayout.LayoutParams(-1, dp(54)));
        focusAction.setOnClickListener(v -> { if (!FocusEngine.strictSession(this)) { FocusSoundscapes.stop(); FocusEngine.stop(this); showSlides(PAGE_TODAY); } });
        spacer(root, 15);
        TextView note=text("Navigation stays locked until your session ends.\nThe apps you selected are always within reach.",12,0xffa2aec3,false); note.setGravity(Gravity.CENTER); root.addView(note);
        refreshFocusPage();
    }

    private void refreshFocusPage() {
        if (!focusPage || focusTimer == null) return;
        String phase = FocusEngine.phase(this), mode = FocusEngine.mode(this);
        if ("idle".equals(mode)) { FocusSoundscapes.stop(); showSlides(PAGE_TODAY); return; }
        if ("break".equals(phase)) {
            focusTimer.setText(formatDuration(FocusEngine.remainingMillis(this)));
            focusStatus.setText("Pomodoro break · focus resumes after this break");
        } else if ("stopwatch".equals(mode)) {
            focusTimer.setText(formatDuration(FocusEngine.elapsedMillis(this)));
            focusStatus.setText("Stopwatch · short videos protected");
        } else {
            focusTimer.setText(formatDuration(FocusEngine.remainingMillis(this)));
            focusStatus.setText("pomodoro".equals(mode) ? "Focus round " + FocusEngine.cycle(this) + " of " + FocusEngine.targetCycles(this) : "Focus session active");
        }
        boolean strict = FocusEngine.strictSession(this);
        if (FocusEngine.isPaused(this)) focusStatus.setText("Easy mode · Paused (blocking rules still active)");
        else if ("focus".equals(phase)) focusStatus.setText((strict ? "Strict mode · " : "Easy mode · ") + focusStatus.getText());
        focusTimerPause.setText(strict ? "Pause locked (Strict)" : (FocusEngine.isPaused(this) ? "Resume timer" : "Pause timer"));
        focusTimerPause.setEnabled(!strict);
        long breakLeft = Prefs.get(this).getLong("break_end", 0) - System.currentTimeMillis();
        boolean manualBreak = "focus".equals(phase) && breakLeft > 0 && !strict;
        if (manualBreak) focusStatus.setText("App break: " + formatDuration(breakLeft) + " · focus timer continues");
        long remaining=FocusEngine.remainingMillis(this), elapsed=FocusEngine.elapsedMillis(this);
        if (focusRing != null) focusRing.setProgress("stopwatch".equals(mode) ? 1f : (float)Math.max(0,remaining)/Math.max(1,Math.max(0,remaining)+elapsed));
        focusBreakButton.setText(manualBreak ? "End app break" : "Take a 5-minute app break");
        focusBreakButton.setEnabled(manualBreak || ("focus".equals(phase) && !strict && Prefs.breaksUsed(this) < 2));
        focusAction.setText(strict ? "Strict mode: session locked" : "Stop focus session");
        focusAction.setEnabled(!strict);
    }

    private void showSideApps() {
        LinearLayout list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL); list.setPadding(dp(10), dp(4), dp(10), dp(4));
        ScrollView scroll = new ScrollView(this); scroll.addView(list);
        boolean any = false;
        for (int index = 0; index < APP_NAMES.length; index++) if (Prefs.get(this).getBoolean("focus_allow_" + APP_KEYS[index], false)) {
            any = true; int appIndex = index; Button launch = button(APP_NAMES[index], Color.rgb(224, 240, 246), ink); list.addView(launch);
            launch.setOnClickListener(v -> { launchPackage(APP_PACKAGES[appIndex]); }); spacer(list, 7);
        }
        JSONArray extraApps = sideApps();
        for (int index = 0; index < extraApps.length(); index++) {
            JSONObject item = extraApps.optJSONObject(index);
            if (item == null || item.optString("package").isEmpty()) continue;
            any = true;
            String packageName = item.optString("package");
            Button launch = button(item.optString("label", packageName), Color.rgb(224, 240, 246), ink);
            list.addView(launch); launch.setOnClickListener(v -> launchPackage(packageName)); spacer(list, 7);
        }
        if (Prefs.get(this).getBoolean("focus_allow_youtube", false) && YouTubeChannelGuard.isProductiveOnlyEnabled(this)) {
            any = true;
            Button studyYt = button("Open productive YouTube channels", 0xff1b445c, Color.WHITE);
            list.addView(studyYt);
            studyYt.setOnClickListener(v -> showStudyYouTubePicker());
            spacer(list, 7);
        }
        if (!any) list.addView(text("No apps selected. All nonessential apps will stay closed until this focus round ends.", 15, muted, false));
        new AlertDialog.Builder(this).setTitle("Side apps").setView(scroll).setPositiveButton("Close", null).show();
    }

    private void chooseSideApp() {
        Intent request = new Intent(Intent.ACTION_MAIN); request.addCategory(Intent.CATEGORY_LAUNCHER);
        PackageManager manager = getPackageManager();
        List<ResolveInfo> available = manager.queryIntentActivities(request, 0);
        List<ResolveInfo> choices = new ArrayList<>(); Set<String> seen = new HashSet<>();
        for (ResolveInfo candidate : available) {
            String packageName = candidate.activityInfo.packageName;
            if (packageName.equals(getPackageName()) || !seen.add(packageName)) continue;
            if (!Prefs.key(packageName).isEmpty() && !Prefs.isYoutube(packageName)) continue;
            choices.add(candidate);
        }
        choices.sort(Comparator.comparing(candidate -> candidate.loadLabel(manager).toString().toLowerCase(Locale.getDefault())));
        if (choices.isEmpty()) { new AlertDialog.Builder(this).setMessage("No other launchable apps were found.").setPositiveButton("OK", null).show(); return; }
        String[] labels = new String[choices.size()];
        for (int index = 0; index < choices.size(); index++) labels[index] = choices.get(index).loadLabel(manager).toString();
        new AlertDialog.Builder(this).setTitle("Allow a Side app").setItems(labels, (dialog, selected) -> {
            String packageName = choices.get(selected).activityInfo.packageName;
            if (Prefs.isYoutube(packageName)) {
                Prefs.get(this).edit().putBoolean("focus_allow_youtube", true).apply();
                showSlides(PAGE_BLOCKING);
                return;
            }
            JSONArray saved = sideApps();
            for (int index = 0; index < saved.length(); index++) {
                JSONObject item = saved.optJSONObject(index);
                if (item != null && packageName.equals(item.optString("package"))) return;
            }
            JSONObject item = new JSONObject();
            try {
                item.put("package", packageName); item.put("label", labels[selected]);
                saved.put(item); saveSideApps(saved); showSlides(PAGE_BLOCKING);
            } catch (JSONException ignored) { }
        }).show();
    }

    private void showProductiveChannelsDialog() {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(dp(16), dp(8), dp(16), dp(8));

        LinearLayout addRow = new LinearLayout(this);
        addRow.setGravity(Gravity.CENTER_VERTICAL);
        EditText input = new EditText(this);
        input.setHint("Add channel name or @handle");
        input.setSingleLine(true);
        addRow.addView(input, new LinearLayout.LayoutParams(0, -2, 1));
        Button addBtn = button("Add", Color.rgb(27, 68, 92), Color.WHITE);
        addRow.addView(addBtn, new LinearLayout.LayoutParams(-2, dp(42)));
        body.addView(addRow);
        spacer(body, 10);

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        ScrollView scroll = new ScrollView(this);
        scroll.addView(list);
        body.addView(scroll, new LinearLayout.LayoutParams(-1, dp(260)));

        Runnable reload = new Runnable() {
            @Override public void run() {
                list.removeAllViews();
                List<String> channels = YouTubeChannelGuard.allowedChannels(MainActivity.this);
                if (channels.isEmpty()) {
                    list.addView(text("No channels added yet. Add a study channel above.", 13, muted, false));
                    return;
                }
                for (String channel : channels) {
                    LinearLayout row = new LinearLayout(MainActivity.this);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.addView(text(channel, 14, ink, false), new LinearLayout.LayoutParams(0, dp(40), 1));
                    Button remove = button("Remove", Color.WHITE, muted);
                    remove.setOnClickListener(v -> {
                        YouTubeChannelGuard.removeChannel(MainActivity.this, channel);
                        run();
                        if (page == PAGE_BLOCKING) showSlides(PAGE_BLOCKING);
                    });
                    row.addView(remove);
                    list.addView(row);
                    spacer(list, 6);
                }
            }
        };
        reload.run();

        addBtn.setOnClickListener(v -> {
            String value = input.getText().toString().trim();
            if (YouTubeChannelGuard.addChannel(this, value)) {
                input.setText("");
                reload.run();
                if (page == PAGE_BLOCKING) showSlides(PAGE_BLOCKING);
            }
        });

        new AlertDialog.Builder(this)
                .setTitle("Productive YouTube channels")
                .setView(body)
                .setNeutralButton("Reset defaults", (d, w) -> {
                    YouTubeChannelGuard.resetDefaults(this);
                    if (page == PAGE_BLOCKING) showSlides(PAGE_BLOCKING);
                })
                .setPositiveButton("Done", null)
                .show();
    }

    private void showStudyYouTubePicker() {
        List<String> channels = YouTubeChannelGuard.allowedChannels(this);
        if (channels.isEmpty()) {
            new AlertDialog.Builder(this)
                    .setMessage("Add at least one productive YouTube channel in Allowed apps first.")
                    .setPositiveButton("OK", null).show();
            return;
        }
        String[] names = channels.toArray(new String[0]);
        new AlertDialog.Builder(this)
                .setTitle("Study on YouTube")
                .setItems(names, (d, which) -> {
                    String query = android.net.Uri.encode(names[which]);
                    startActivity(new Intent(Intent.ACTION_VIEW, android.net.Uri.parse("https://www.youtube.com/results?search_query=" + query)));
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private void chooseFocusBlockedApps() {
        Intent request = new Intent(Intent.ACTION_MAIN); request.addCategory(Intent.CATEGORY_LAUNCHER);
        PackageManager manager = getPackageManager();
        List<ResolveInfo> choices = new ArrayList<>(); Set<String> seen = new HashSet<>();
        for (ResolveInfo candidate : manager.queryIntentActivities(request, 0)) {
            String pkg = candidate.activityInfo.packageName;
            if (pkg.equals(getPackageName()) || !Prefs.key(pkg).isEmpty() || !seen.add(pkg)) continue;
            choices.add(candidate);
        }
        choices.sort(Comparator.comparing(candidate -> candidate.loadLabel(manager).toString().toLowerCase(Locale.getDefault())));
        if (choices.isEmpty()) { new AlertDialog.Builder(this).setMessage("No other launchable apps were found.").setPositiveButton("OK", null).show(); return; }
        String[] labels = new String[choices.size()]; boolean[] checked = new boolean[choices.size()];
        Set<String> selected = Prefs.focusBlockedPackages(this);
        for (int i = 0; i < choices.size(); i++) {
            String pkg = choices.get(i).activityInfo.packageName;
            labels[i] = choices.get(i).loadLabel(manager).toString(); checked[i] = selected.contains(pkg);
        }
        new AlertDialog.Builder(this).setTitle("Block during study")
                .setMultiChoiceItems(labels, checked, (dialog, which, on) -> {
                    String pkg = choices.get(which).activityInfo.packageName;
                    if (on) selected.add(pkg); else selected.remove(pkg);
                }).setNegativeButton("Cancel", null).setPositiveButton("Save", (dialog, which) -> {
                    Prefs.get(this).edit().putStringSet("focus_blocked_packages", new HashSet<>(selected)).apply(); showSlides(PAGE_BLOCKING);
                }).show();
    }

    private JSONArray sideApps() {
        try { return new JSONArray(Prefs.get(this).getString("focus_side_apps", "[]")); }
        catch (JSONException error) { return new JSONArray(); }
    }

    private void saveSideApps(JSONArray apps) { Prefs.get(this).edit().putString("focus_side_apps", apps.toString()).apply(); }

    private void editCatalogUrl() {
        EditText input = field("https://your-domain.example/api/catalog");
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setText(Prefs.get(this).getString("study_backend_url", StudyCatalog.DEFAULT_BACKEND_URL));
        new AlertDialog.Builder(this).setTitle("Syllabus catalog endpoint")
                .setMessage("Enter the HTTPS URL that returns your course catalog JSON. Leave it empty to disconnect.")
                .setView(input).setNegativeButton("Cancel", null).setPositiveButton("Save", (dialog, selected) -> {
                    String address = input.getText().toString().trim();
                    if (!address.isEmpty() && !address.startsWith("https://")) {
                        new AlertDialog.Builder(this).setMessage("Use an HTTPS URL for the catalog.").setPositiveButton("OK", null).show(); return;
                    }
                    Prefs.get(this).edit().putString("study_backend_url", address).apply(); showSlides(PAGE_SETTINGS);
                }).show();
    }

    private void editAiUrl() {
        EditText input = field("https://your-domain.example/api/ask");
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        input.setText(Prefs.get(this).getString("study_ai_url", ""));
        new AlertDialog.Builder(this).setTitle("AI assistant endpoint")
                .setMessage("Use your own HTTPS backend. The app sends a JSON question and expects an answer field. Leave blank to disconnect.")
                .setView(input).setNegativeButton("Cancel", null).setPositiveButton("Save", (dialog, selected) -> {
                    String address = input.getText().toString().trim();
                    if (!address.isEmpty() && !address.startsWith("https://")) {
                        new AlertDialog.Builder(this).setMessage("Use an HTTPS URL for AI.").setPositiveButton("OK", null).show(); return;
                    }
                    Prefs.get(this).edit().putString("study_ai_url", address).apply();
                    showSlides(page == PAGE_AI ? PAGE_AI : PAGE_SETTINGS);
                }).show();
    }

    private void launchPackage(String packageName) {
        PackageManager manager = getPackageManager(); Intent launch = manager.getLaunchIntentForPackage(packageName);
        if (launch == null) { new AlertDialog.Builder(this).setMessage("This app is not installed on this phone.").setPositiveButton("OK", null).show(); return; }
        startActivity(launch);
    }

    private void chooseMode() {
        new AlertDialog.Builder(this).setTitle("Focus mode").setItems(new String[]{"Timer", "Stopwatch", "Pomodoro"}, (dialog, selected) -> {
            if (selected == 1 && Prefs.strict(this)) { new AlertDialog.Builder(this).setMessage("Turn off strict mode in Settings before choosing Stopwatch.").setPositiveButton("OK", null).show(); return; }
            Prefs.get(this).edit().putString("focus_ui_mode", new String[]{"timer", "stopwatch", "pomodoro"}[selected]).apply(); showSlides(PAGE_TODAY);
        }).show();
    }

    private void chooseDuration() {
        NumberPicker picker = numberPicker(1, 240, selectedMinutes());
        new AlertDialog.Builder(this).setTitle("Focus length · minutes").setView(picker).setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (dialog, selected) -> { picker.clearFocus(); Prefs.get(this).edit().putInt("focus_ui_minutes", picker.getValue()).apply(); showSlides(PAGE_TODAY); }).show();
    }

    private void chooseFocusGoal() {
        NumberPicker picker = numberPicker(5, 600, Prefs.get(this).getInt("daily_focus_goal", 180));
        new AlertDialog.Builder(this).setTitle("Daily focus goal · minutes").setView(picker).setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (d, w) -> { picker.clearFocus(); Prefs.get(this).edit().putInt("daily_focus_goal", picker.getValue()).apply(); showSlides(PAGE_TODAY); }).show();
    }

    private NumberPicker numberPicker(int min, int max, int value) {
        NumberPicker picker = new NumberPicker(this); picker.setMinValue(min); picker.setMaxValue(max);
        picker.setWrapSelectorWheel(false); picker.setValue(Math.max(min, Math.min(max, value))); return picker;
    }

    private void configurePomodoro() {
        LinearLayout choices = new LinearLayout(this); choices.setOrientation(LinearLayout.HORIZONTAL); choices.setGravity(Gravity.CENTER);
        LinearLayout rest = new LinearLayout(this); rest.setOrientation(LinearLayout.VERTICAL); rest.setGravity(Gravity.CENTER);
        rest.addView(text("Break minutes", 14, ink, true)); NumberPicker breakPicker = numberPicker(1, 60, selectedBreak()); rest.addView(breakPicker);
        LinearLayout rounds = new LinearLayout(this); rounds.setOrientation(LinearLayout.VERTICAL); rounds.setGravity(Gravity.CENTER);
        rounds.addView(text("Focus rounds", 14, ink, true)); NumberPicker cyclePicker = numberPicker(1, 8, selectedCycles()); rounds.addView(cyclePicker);
        choices.addView(rest, new LinearLayout.LayoutParams(0, -2, 1)); choices.addView(rounds, new LinearLayout.LayoutParams(0, -2, 1));
        new AlertDialog.Builder(this).setTitle("Customize Pomodoro").setView(choices).setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (d, w) -> { breakPicker.clearFocus(); cyclePicker.clearFocus(); Prefs.get(this).edit()
                        .putInt("focus_ui_break", breakPicker.getValue()).putInt("focus_ui_cycles", cyclePicker.getValue()).apply(); showSlides(PAGE_TODAY); }).show();
    }

    private void pickTime(String key, int fallback) {
        int current = Prefs.get(this).getInt(key, fallback);
        new TimePickerDialog(this, (view, hour, minute) -> { Prefs.get(this).edit().putInt(key, hour * 60 + minute).apply(); showSlides(PAGE_PLAN); }, current / 60, current % 60, false).show();
    }

    private JSONArray tasks() { return WorkspaceData.tasks(this); }
    private void saveTasks(JSONArray tasks) {
        EngineeringPlanner.saveReminders(this, tasks);
        EngineeringReminderAlarm.schedule(this);
    }
    private String selectedMode() { return Prefs.get(this).getString("focus_ui_mode", "timer"); }
    private int selectedMinutes() { return Prefs.get(this).getInt("focus_ui_minutes", 25); }
    private int selectedBreak() { return Prefs.get(this).getInt("focus_ui_break", 5); }
    private int selectedCycles() { return Prefs.get(this).getInt("focus_ui_cycles", 4); }
    private String modeLabel(String mode) { return "pomodoro".equals(mode) ? "Pomodoro" : "stopwatch".equals(mode) ? "Stopwatch" : "Timer"; }
    private String scopeLabel(String key) { return "app".equals(Prefs.get(this).getString("mode_" + key, "shorts")) ? "Entire app   ▾" : "Short videos only   ▾"; }
    private String formatTime(int minutes) { return String.format(Locale.getDefault(), "%02d:%02d", minutes / 60, minutes % 60); }
    private String formatDuration(long millis) { long seconds = Math.max(0, (millis + 999) / 1000); return seconds >= 3600 ? String.format(Locale.getDefault(), "%d:%02d:%02d", seconds / 3600, (seconds / 60) % 60, seconds % 60) : String.format(Locale.getDefault(), "%02d:%02d", seconds / 60, seconds % 60); }

    boolean serviceEnabled() {
        if (GuardService.isConnected()) return true;
        ComponentName cn = new ComponentName(this, GuardService.class);
        String full = cn.flattenToString();
        String shortName = cn.flattenToShortString();
        String enabled = Settings.Secure.getString(getContentResolver(), Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES);
        if (enabled != null) {
            TextUtils.SimpleStringSplitter splitter = new TextUtils.SimpleStringSplitter(':');
            splitter.setString(enabled);
            for (String entry : splitter) {
                if (entry.equalsIgnoreCase(full) || entry.equalsIgnoreCase(shortName)) return true;
            }
        }
        try {
            android.view.accessibility.AccessibilityManager am =
                    (android.view.accessibility.AccessibilityManager) getSystemService(ACCESSIBILITY_SERVICE);
            if (am != null) {
                for (android.accessibilityservice.AccessibilityServiceInfo info
                        : am.getEnabledAccessibilityServiceList(android.accessibilityservice.AccessibilityServiceInfo.FEEDBACK_ALL_MASK)) {
                    if (info.getResolveInfo() != null && info.getResolveInfo().serviceInfo != null) {
                        android.content.pm.ServiceInfo si = info.getResolveInfo().serviceInfo;
                        if (getPackageName().equals(si.packageName) && GuardService.class.getName().equals(si.name)) {
                            return true;
                        }
                    }
                }
            }
        } catch (Throwable ignored) { }
        return false;
    }

    String blockingStatus() {
        if (!serviceEnabled()) return "Accessibility is off. Enable Semestra study shield in Android Settings.";
        if (!GuardService.isConnected()) return "Accessibility is enabled, but Android has not connected the service. Turn Semestra study shield off and on in Android Settings.";
        long seen = Prefs.get(this).getLong("guard_last_seen", 0);
        if (seen == 0) return "Service enabled, but no supported app has been observed yet. Open Instagram, YouTube, or Snapchat, then return here.";
        String app = Prefs.get(this).getString("guard_last_seen_pkg", "");
        long blocked = Prefs.get(this).getLong("guard_last_block", 0);
        String status = "Last detected: " + app + " at " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(new Date(seen)) + ".";
        if (blocked > 0) status += " Last blocked: " + DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(new Date(blocked))
                + " (" + Prefs.get(this).getString("guard_last_block_action", "video") + ").";
        return status;
    }

    void showBackgroundReliabilityHelp() {
        openWorkspace("Alarm & reliability");
    }

    private LinearLayout screen() {
        lightSystemBars();
        ScrollView scroll = new ScrollView(this); scroll.setFillViewport(true); scroll.setBackgroundColor(canvas);
        scroll.setVerticalScrollBarEnabled(false);
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL); root.setPadding(dp(24), dp(22), dp(24), dp(24)); scroll.addView(root); setContentView(scroll); return root;
    }
    private android.widget.FrameLayout activeShell;

    private LinearLayout slideScreen() {
        lightSystemBars();
        activeShell = new android.widget.FrameLayout(this);
        LinearLayout root = new LinearLayout(this); root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(15), dp(20), dp(10)); root.setBackgroundColor(canvas);
        activeShell.addView(root, new android.widget.FrameLayout.LayoutParams(-1, -1));
        setContentView(activeShell); return root;
    }
    private void lightSystemBars() {
        getWindow().setStatusBarColor(canvas);
        getWindow().setNavigationBarColor(canvas);
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    }
    GradientDrawable rounded(int fill, int line, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(fill); shape.setCornerRadius(dp(radius));
        if (line != Color.TRANSPARENT) shape.setStroke(dp(1), line);
        return shape;
    }
    GradientDrawable gradientRounded(int start, int end, int radius) {
        GradientDrawable shape = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{start, end});
        shape.setCornerRadius(dp(radius)); return shape;
    }
    LinearLayout card(LinearLayout parent) {
        LinearLayout layout = new LinearLayout(this); layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(18), dp(18), dp(18), dp(18));
        layout.setBackground(rounded(Color.WHITE, border, 22)); layout.setElevation(dp(4));
        parent.addView(layout, new LinearLayout.LayoutParams(-1, -2)); return layout;
    }
    EditText field(String hint) {
        EditText field = new EditText(this); field.setHint(hint); field.setTextSize(14);
        field.setTextColor(ink); field.setHintTextColor(muted);
        field.setMinHeight(dp(46));
        field.setPadding(dp(14), dp(12), dp(14), dp(12));
        field.setBackground(rounded(0xfff8fafc, 0xffcbd5e1, 14)); return field;
    }
    TextView text(String value, int size, int color, boolean bold) {
        TextView view = new TextView(this); view.setText(value); view.setTextSize(size); view.setTextColor(color);
        view.setIncludeFontPadding(false); view.setLineSpacing(dp(2), 1.05f);
        view.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        if (size >= 24) view.setLetterSpacing(-0.025f);
        return view;
    }
    Button button(String value, int background, int color) {
        if (background == Color.rgb(224, 240, 246) || background == Color.rgb(232, 239, 249)) background = 0xffeef2ff;
        if (background == ink && color == Color.WHITE) background = accent;
        if (background == Color.rgb(34, 69, 101) || background == Color.rgb(27, 68, 92)) background = 0xff1e293b;
        Button view = new Button(this); view.setText(value); view.setTextSize(14); view.setAllCaps(false); view.setLetterSpacing(0.005f);
        view.setTextColor(color); view.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        view.setMinHeight(dp(38)); view.setMinWidth(0); view.setMinimumWidth(0); view.setStateListAnimator(null);
        view.setPadding(dp(12), dp(6), dp(12), dp(6));
        boolean lightBg = (background == Color.WHITE || background == 0xfff5f6fa || background == 0xfff0eefb || background == 0xffeef2ff || background == 0xfff8fafc);
        int outline = lightBg ? border : Color.TRANSPARENT;
        if (!lightBg && background != Color.TRANSPARENT) view.setElevation(dp(2));
        view.setBackground(new RippleDrawable(ColorStateList.valueOf(Color.argb(38, 79, 70, 229)), rounded(background, outline, 14), null));
        return view;
    }

    private LinearLayout iconTile(String icon, int background, int color, int size, int radius) {
        LinearLayout tile = new LinearLayout(this); tile.setGravity(Gravity.CENTER);
        tile.setBackground(rounded(background, Color.TRANSPARENT, radius));
        int inner = size >= 38 ? 23 : 20;
        tile.addView(new BrandIcon(this, icon, color), new LinearLayout.LayoutParams(dp(inner), dp(inner)));
        tile.setLayoutParams(new LinearLayout.LayoutParams(dp(size), dp(size))); return tile;
    }

    private View iconButton(String icon, String description) {
        LinearLayout tile = iconTile(icon, 0xffffffff, ink, 42, 14);
        tile.setBackground(new RippleDrawable(ColorStateList.valueOf(Color.argb(30, 91, 91, 214)), rounded(Color.WHITE, border, 14), null));
        tile.setElevation(dp(1));
        tile.setContentDescription(description); tile.setFocusable(true); return tile;
    }

    TextView pill(String label, int fill, int color) {
        TextView pill = text(label, 10, color, true); pill.setPadding(dp(10), dp(6), dp(10), dp(6));
        pill.setBackground(rounded(fill, Color.TRANSPARENT, 20)); return pill;
    }

    private View settingsRow(LinearLayout parent, String icon, String label, String detail, Runnable action) {
        if (parent.getChildCount() > 0) {
            View divider = new View(this);
            divider.setBackgroundColor(0xffedf0f7);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(1)));
            dlp.setMargins(dp(52), 0, 0, 0);
            parent.addView(divider, dlp);
        }
        LinearLayout row = new LinearLayout(this); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(dp(6), dp(12), dp(6), dp(12));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(Color.argb(24, 91, 91, 214)), rounded(Color.TRANSPARENT, Color.TRANSPARENT, 14), null));
        row.addView(iconTile(icon, 0xfff1effb, accent, 38, 12));
        LinearLayout words = new LinearLayout(this); words.setOrientation(LinearLayout.VERTICAL); words.setPadding(dp(12), 0, dp(8), 0);
        words.addView(text(label, 15, ink, true));
        if (!detail.isEmpty()) { spacer(words, 4); words.addView(text(detail, 12, muted, false)); }
        row.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(new BrandIcon(this, "arrow", muted), new LinearLayout.LayoutParams(dp(18), dp(18)));
        row.setContentDescription(label + ". " + detail); row.setFocusable(true); row.setOnClickListener(v -> action.run());
        parent.addView(row, new LinearLayout.LayoutParams(-1, -2)); return row;
    }

    void sectionTitle(LinearLayout parent, String title) {
        TextView label = text(title, 10, accent, true); label.setLetterSpacing(0.13f);
        parent.addView(label); spacer(parent, 12);
    }

    private void protectionCard(LinearLayout parent) {
        boolean enabled = serviceEnabled(), running = enabled && GuardService.isConnected(), paused = Prefs.paused(this), countOnly = Prefs.countOnly(this);
        int appCount=0;
        for (String pkg : APP_PACKAGES) if (Prefs.protectedShorts(this,pkg) || Prefs.limit(this,pkg)>0) appCount++;
        boolean protecting=running && !paused && !countOnly && appCount>0;
        LinearLayout row = card(parent); row.setOrientation(LinearLayout.HORIZONTAL); row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(14), dp(14), dp(14));
        row.setBackground(rounded(protecting ? 0xffedf5e7 : 0xfffff2e8, Color.TRANSPARENT, 18));
        row.addView(iconTile("shield", protecting ? 0xffdeedce : 0xffffe0c7, protecting ? 0xff47733c : 0xffa65d24, 38, 12));
        LinearLayout words = new LinearLayout(this); words.setOrientation(LinearLayout.VERTICAL); words.setPadding(dp(11), 0, dp(8), 0);
        String label = !enabled ? "Protection is off" : !running ? "Service needs to reconnect" : paused ? "Protection is paused" : countOnly ? "Counting instead of blocking" : appCount==0 ? "Choose apps to protect" : "Your distractions are covered";
        words.addView(text(label, 13, ink, true)); spacer(words, 4);
        String detail = !enabled ? "Tap to turn on Semestra study shield in Accessibility"
                : !running ? "Tap to reconnect the Android service"
                : countOnly ? "Scrolls are counted; blocking is switched off"
                : paused ? "Resume protection to stop short videos"
                : protecting ? appCount + " social apps protected" : "Choose apps to protect";
        words.addView(text(detail, 11, muted, false));
        row.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(new BrandIcon(this, "arrow", muted), new LinearLayout.LayoutParams(dp(18), dp(18)));
        row.setContentDescription(label); row.setFocusable(true);
        row.setOnClickListener(v -> { if (!enabled || !running) openAccessibilitySetup(); else openWorkspace("Protection health"); });
    }

    private LinearLayout shortcut(LinearLayout row, String icon, String label, String detail, int destination) {
        boolean primary = "focus".equals(icon);
        boolean study = "tasks".equals(icon) || "calendar".equals(icon);
        int fill = primary ? accent : study ? 0xfff1f7ec : Color.WHITE;
        int outline = primary ? Color.TRANSPARENT : study ? 0xffdcebd2 : border;
        int labelColor = primary ? Color.WHITE : ink;
        int detailColor = primary ? 0xffe4e3ff : muted;
        LinearLayout tile = new LinearLayout(this); tile.setOrientation(LinearLayout.VERTICAL); tile.setPadding(dp(16), dp(15), dp(16), dp(15));
        tile.setMinimumHeight(dp(116)); tile.setBackground(rounded(fill, outline, 22));
        tile.addView(iconTile(icon, primary ? 0x33ffffff : study ? 0xffdff0d4 : 0xfff1effb,
                primary ? green : study ? 0xff47733c : accent, 38, 12)); spacer(tile, 11);
        tile.addView(text(label, 16, labelColor, true)); spacer(tile, 4); tile.addView(text(detail, 11, detailColor, false));
        LinearLayout.LayoutParams space = new LinearLayout.LayoutParams(0, -2, 1); space.setMargins(dp(3), 0, dp(3), 0);
        row.addView(tile, space); tile.setContentDescription(label); tile.setFocusable(true); tile.setOnClickListener(v -> showSlides(destination)); return tile;
    }
    private void homeMetric(LinearLayout row, String value, String label) {
        homeMetric(row, value, label, null);
    }

    private void homeMetric(LinearLayout row, String value, String label, Runnable onClick) {
        LinearLayout metric = new LinearLayout(this); metric.setOrientation(LinearLayout.VERTICAL);
        metric.setPadding(dp(11), dp(10), dp(11), dp(10)); metric.setBackground(rounded(0x1fffffff, Color.TRANSPARENT, 14));
        metric.addView(text(value, 18, Color.WHITE, true)); spacer(metric, 3);
        TextView caption = text(label, 10, 0xffdedcf6, false); caption.setSingleLine(true); metric.addView(caption);
        if (onClick != null) metric.setOnClickListener(v -> onClick.run());
        LinearLayout.LayoutParams space = new LinearLayout.LayoutParams(0, -2, 1);
        space.setMargins(dp(3), 0, dp(3), 0); row.addView(metric, space);
    }
    void spacer(LinearLayout parent, int height) { View view = new View(this); parent.addView(view, new LinearLayout.LayoutParams(1, dp(height))); }
    int dp(int value) { return (int) (value * getResources().getDisplayMetrics().density + 0.5f); }

    private ScrollView activeScrollView;
    void openWorkspace(String screen) { workspaceScreen = screen; showSlides(PAGE_WORKSPACE); }
    void refreshWorkspaceKeepingScroll() {
        int savedY = activeScrollView != null ? activeScrollView.getScrollY() : 0;
        openWorkspace(workspaceScreen);
        if (savedY > 0 && activeScrollView != null) {
            ScrollView target = activeScrollView;
            target.post(() -> target.scrollTo(0, savedY));
        }
    }

    static boolean shouldShowClassesWidgetHint(android.content.Context context) {
        if (Prefs.get(context).getBoolean("hide_classes_widget_hint_v1", false)) return false;
        android.appwidget.AppWidgetManager manager = android.appwidget.AppWidgetManager.getInstance(context);
        if (manager == null) return false;
        int[] ids = manager.getAppWidgetIds(new ComponentName(context, TodayClassesWidget.class));
        return ids == null || ids.length == 0;
    }

    private void pinTodayClassesWidget() {
        android.appwidget.AppWidgetManager manager = android.appwidget.AppWidgetManager.getInstance(this);
        ComponentName provider = new ComponentName(this, TodayClassesWidget.class);
        if (manager != null && manager.isRequestPinAppWidgetSupported()) {
            manager.requestPinAppWidget(provider, null, null);
        } else {
            Toast.makeText(this, "Long-press home screen -> Widgets -> Semestra -> Today's classes", Toast.LENGTH_LONG).show();
        }
    }

    void startFocusFromHabit(String subjectTitle, int minutes) {
        int focusMins = Math.max(5, Math.min(180, minutes));
        Prefs.get(this).edit().putString("focus_session_subject", subjectTitle == null || subjectTitle.trim().isEmpty() ? "Study routine" : subjectTitle.trim()).apply();
        FocusEngine.start(this, "timer", focusMins, 5);
        FocusReminderAlarm.sync(this);
        showFocusPage();
    }
    String workspaceScreen() { return workspaceScreen; }
    void refreshActiveScreen() { showSlides(page); }

    private JSONObject activeLinkedTask() {
        String taskId = Prefs.get(this).getString("focus_session_task", "");
        if (taskId.isEmpty() || !StudyCatalog.selectionKey(this).equals(Prefs.get(this).getString("focus_session_profile", ""))) return null;
        for (JSONObject task : WorkspaceData.sortedTasks(this, false)) {
            if (taskId.equals(task.optString("id"))) return task;
        }
        return null;
    }

    private void openActiveTaskChecklist(JSONObject task) {
        LinearLayout list = new LinearLayout(this); list.setOrientation(LinearLayout.VERTICAL); list.setPadding(dp(18), dp(10), dp(18), dp(10));
        Set<String> checked = new HashSet<>(java.util.Arrays.asList(task.optString("stepsDone").split(",")));
        String[] steps = task.optString("steps").split("\n");
        for (int i = 0; i < steps.length; i++) {
            if (steps[i].trim().isEmpty()) continue;
            String stepId = String.valueOf(i);
            CheckBox box = new CheckBox(this); box.setText(steps[i]); box.setTextColor(ink);
            box.setChecked(checked.contains(stepId)); list.addView(box);
            box.setOnCheckedChangeListener((v, on) -> {
                if (on) checked.add(stepId); else checked.remove(stepId);
                try { task.put("stepsDone", String.join(",", checked)); WorkspaceData.putTask(this, task); } catch (Exception ignored) { }
            });
        }
        ScrollView scroll = new ScrollView(this); scroll.addView(list);
        new AlertDialog.Builder(this).setTitle(task.optString("title")).setView(scroll).setPositiveButton("Back to focus", null).show();
    }

    private void parkDistractionDialog() {
        EditText note = field("Jot a thought or urge to handle after focus...");
        LinearLayout box = new LinearLayout(this); box.setPadding(dp(20), dp(8), dp(20), 0); box.addView(note, new LinearLayout.LayoutParams(-1, -2));
        new AlertDialog.Builder(this).setTitle("Distraction parking lot")
                .setMessage("Save it for later without leaving your focus session.")
                .setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Park thought", (d, w) -> {
                    String value = note.getText().toString().trim();
                    if (!value.isEmpty()) {
                        FocusEngine.parkThought(this, value);
                        Toast.makeText(this, "Parked for after your session", Toast.LENGTH_SHORT).show();
                    }
                }).show();
    }

    void openAccessibilitySetup() {
        if (Prefs.studying(this) && serviceEnabled() && GuardService.isConnected()) {
            new AlertDialog.Builder(this)
                    .setTitle("Locked during Focus mode")
                    .setMessage("Accessibility and uninstall settings stay locked while a Study Focus session is active.")
                    .setPositiveButton("OK", null).show();
            return;
        }
        if (Prefs.get(this).getBoolean("guard_disclosure_accepted", false)) { startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); return; }
        new AlertDialog.Builder(this).setTitle("How study shield uses Accessibility")
                .setMessage("Semestra reads visible app interface labels to recognize Reels, Shorts and Spotlight, and uses Back to exit a detected viewer. During study focus it detects app switches and returns Home from apps outside your allowed list. The optional count appears above a recognized video. Screen content is processed on your phone and is not uploaded or saved. You control this permission in Android settings.")
                .setNegativeButton("Not now", null).setPositiveButton("Agree & open settings", (d, w) -> { Prefs.get(this).edit().putBoolean("guard_disclosure_accepted", true).apply(); startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)); }).show();
    }

    void selectFocusTask(JSONObject task) {
        Prefs.get(this).edit().putString("focus_context_subject", task.optString("subjectName").isEmpty() ? "General study" : task.optString("subjectName"))
                .putString("focus_context_profile", StudyCatalog.selectionKey(this)).putString("focus_context_task", task.optString("id"))
                .putString("focus_context_title", task.optString("title")).apply(); showSlides(PAGE_TODAY);
    }
    private void chooseFocusContext() {
        List<JSONObject> subjects = EngineeringPlanner.subjects(this); List<JSONObject> pending = WorkspaceData.sortedTasks(this, false);
        String[] options = new String[1 + subjects.size() + pending.size()]; options[0] = "General study";
        for (int i = 0; i < subjects.size(); i++) options[i + 1] = "Subject: " + subjects.get(i).optString("name");
        for (int i = 0; i < pending.size(); i++) options[i + 1 + subjects.size()] = "Task: " + pending.get(i).optString("title");
        new AlertDialog.Builder(this).setTitle("What will you work on?").setItems(options, (d, n) -> {
            if (n > subjects.size()) { selectFocusTask(pending.get(n - subjects.size() - 1)); return; }
            Prefs.get(this).edit().putString("focus_context_subject", n == 0 ? "General study" : subjects.get(n - 1).optString("name"))
                    .putString("focus_context_profile", StudyCatalog.selectionKey(this)).remove("focus_context_task").remove("focus_context_title").apply(); showSlides(PAGE_TODAY);
        }).show();
    }
    private void showFocusReviewIfNeeded() {
        if (!"idle".equals(FocusEngine.mode(this)) || !Prefs.get(this).getBoolean("focus_review_pending", false)) return;
        Prefs.get(this).edit().putBoolean("focus_review_pending", false).apply();
        JSONArray parked = FocusEngine.parkingLot(this);
        String taskId = Prefs.get(this).getString("focus_session_task", "");
        JSONObject matchedTask = null;
        if (!taskId.isEmpty() && StudyCatalog.selectionKey(this).equals(Prefs.get(this).getString("focus_session_profile", ""))) {
            for (JSONObject task : WorkspaceData.sortedTasks(this, false)) {
                if (taskId.equals(task.optString("id"))) { matchedTask = task; break; }
            }
        }
        if (matchedTask == null && parked.length() == 0) return;
        JSONObject taskRef = matchedTask;
        handler.post(() -> {
            if (isFinishing() || isDestroyed()) return;
            StringBuilder msg = new StringBuilder();
            if (taskRef != null) msg.append(taskRef.optString("title"));
            if (parked.length() > 0) {
                if (msg.length() > 0) msg.append("\n\n");
                msg.append("You parked ").append(parked.length())
                        .append(parked.length() == 1 ? " distraction" : " distractions")
                        .append(" during focus. Review them in Insights.");
            }
            AlertDialog.Builder b = new AlertDialog.Builder(this).setTitle("Focus session complete").setMessage(msg.toString());
            if (taskRef != null) {
                b.setNegativeButton("Keep working later", null)
                        .setPositiveButton("Task completed", (d, w) -> { WorkspaceData.complete(this, taskRef); showSlides(PAGE_TODAY); });
                if (parked.length() > 0) b.setNeutralButton("View parked", (d, w) -> openWorkspace("Insights"));
            } else {
                b.setNegativeButton("Later", null).setPositiveButton("Open Insights", (d, w) -> openWorkspace("Insights"));
            }
            b.show();
        });
    }
    void requestWifiPermission() {
        if (checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.ACCESS_FINE_LOCATION}, WIFI_PERMISSION);
    }
    void showEngineeringAfterSetup() { academicEditMode = false; studySection = "Today"; showSlides(PAGE_STUDY); }
    private void maybeOpenCollegeSetup(Intent intent) {
        Uri data = intent == null ? null : intent.getData();
        if (data != null && ("semestra".equalsIgnoreCase(data.getScheme()) || "engineerly".equalsIgnoreCase(data.getScheme()) || "discipline".equalsIgnoreCase(data.getScheme()))) {
            if ("setup".equalsIgnoreCase(data.getHost())) {
                handler.post(() -> new WorkspaceScreens(this).collegeSetupDialog(data.toString()));
            } else if ("join".equalsIgnoreCase(data.getHost())) {
                CommunityScreen.setPendingJoinCode(data.toString());
                handler.post(() -> openWorkspace("Community"));
            }
        }
    }
    void editDetectorRulesUrl() { editHttpsSetting("Detector-rule update server", "detector_rules_url", "https://your-domain.example/api/detector-rules", "Returns version and viewerIds JSON. Leave empty to use only built-in rules."); }
    void editCollegeSetupUrl() { editHttpsSetting("College setup server", "college_setup_url", "https://your-domain.example/api/setup", "Short invitation codes are sent to this HTTPS endpoint as ?code=. Full setup links and JSON work without it."); }
    private void editHttpsSetting(String titleText, String key, String hint, String explanation) {
        EditText input = field(hint); input.setText(Prefs.get(this).getString(key, ""));
        LinearLayout box = new LinearLayout(this); box.setPadding(dp(20), dp(8), dp(20), 0); box.addView(input, new LinearLayout.LayoutParams(-1, -2));
        AlertDialog dialog = new AlertDialog.Builder(this).setTitle(titleText).setMessage(explanation).setView(box)
                .setNegativeButton("Cancel", null).setPositiveButton("Save", null).create();
        dialog.setOnShowListener(d -> dialog.getButton(-1).setOnClickListener(v -> {
            String value = input.getText().toString().trim();
            if (!value.isEmpty() && !value.startsWith("https://")) { input.setError("Use HTTPS or leave empty"); return; }
            Prefs.get(this).edit().putString(key, value).apply(); dialog.dismiss();
            if (page == PAGE_WORKSPACE) openWorkspace(workspaceScreen); else showSlides(PAGE_SETTINGS);
        })); dialog.show();
    }
    private interface FileWork { void run() throws Exception; }
    private void runFileWork(String label, FileWork work, Runnable success) {
        AlertDialog busy = new AlertDialog.Builder(this).setMessage(label).setCancelable(false).show();
        new Thread(() -> {
            String error = null; try { work.run(); } catch (Exception failure) { error = failure.getMessage() == null ? "Could not finish file operation" : failure.getMessage(); }
            String result = error; handler.post(() -> {
                if (isFinishing() || isDestroyed()) return; busy.dismiss();
                if (result == null) success.run(); else new AlertDialog.Builder(this).setMessage(result).setPositiveButton("OK", null).show();
            });
        }, "study-file-work").start();
    }
}
