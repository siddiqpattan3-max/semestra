package com.scrollguard.focus;

import android.app.AlertDialog;
import android.graphics.Color;
import android.text.InputType;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.io.FileInputStream;
import java.text.DateFormat;
import java.util.Date;
import java.util.Locale;

/** UI screen for Supabase Auth (Register/Login/Logout), Profile, Cloud Sync, and private File/Image Storage. */
final class CloudAccountScreen {
    private static final int INK = 0xff0f172a, MUTED = 0xff64748b, ACCENT = 0xff4f46e5, SOFT = 0xffeef2ff;

    private final MainActivity a;

    CloudAccountScreen(MainActivity activity) {
        this.a = activity;
    }

    void render(LinearLayout p) {
        boolean configured = SupabaseClient.isConfigured(a);
        boolean signedIn = SupabaseClient.isSignedIn(a);

        // 1. Hero status card
        LinearLayout hero = a.card(p);
        hero.setBackground(a.gradientRounded(0xff111827, 0xff1f2a44, 24));
        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(a.text("SUPABASE CLOUD BACKEND", 10, 0xffbceb78, true), new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(a.pill(
                !configured ? "NEEDS KEY" : signedIn ? "SIGNED IN" : "READY",
                !configured ? 0x3fffb4a3 : signedIn ? 0x2fbceb78 : 0x33ffffff,
                !configured ? 0xffffe5de : signedIn ? 0xffefffd8 : Color.WHITE));
        hero.addView(top);
        a.spacer(hero, 10);

        if (signedIn) {
            String display = SupabaseClient.userName(a).isEmpty() ? SupabaseClient.userEmail(a) : SupabaseClient.userName(a);
            hero.addView(a.text(display, 24, Color.WHITE, true));
            a.spacer(hero, 4);
            hero.addView(a.text(SupabaseClient.userEmail(a), 13, 0xffdedcf6, false));
            long lastSync = SupabaseClient.lastSyncAt(a);
            if (lastSync > 0) {
                a.spacer(hero, 4);
                String when = DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(new Date(lastSync));
                hero.addView(a.text("Last cloud sync: " + when, 12, 0xffbceb78, false));
            }
        } else {
            hero.addView(a.text("Sign in to sync Semestra", 22, Color.WHITE, true));
            a.spacer(hero, 4);
            hero.addView(a.text(
                    "Register or sign in with email & password to back up tasks, flashcards, alarms, and study files.",
                    13, 0xffdedcf6, false));
        }

        if (!configured) {
            a.spacer(p, 12);
            LinearLayout guide = a.card(p);
            guide.addView(a.text("One-time setup checklist", 17, INK, true));
            a.spacer(guide, 6);
            guide.addView(a.text(
                    "1. Open Supabase Dashboard -> SQL Editor -> New query.\n"
                    + "2. Run supabase/migrations/001_semestra_schema.sql (creates profiles, workspace_snapshots, study_files, RLS policies, and private semestra-files bucket).\n"
                    + "3. Open Project Settings -> API -> copy the anon (public) key.\n"
                    + "4. Tap 'Set Supabase anon public key' above and paste it.\n"
                    + "   (Never paste the service_role secret key into the app.)",
                    13, MUTED, false));
            return;
        }

        // 2. Auth actions (when signed out) — uses the exact same inline Sign in / Register card as the entry screen
        if (!signedIn) {
            a.spacer(p, 12);
            a.renderAuthCard(p, () -> {
                SupabaseClient.syncAfterSignIn(a, null);
                a.openWorkspace("Cloud account");
            });
            return;
        }

        // 3. Profile card (signed in)
        a.spacer(p, 12);
        LinearLayout profileCard = a.card(p);
        profileCard.addView(a.text("Your Supabase profile", 18, INK, true));
        a.spacer(profileCard, 4);
        TextView profileStatus = a.text("Linked to auth.users with RLS enabled.", 12, MUTED, false);
        profileCard.addView(profileStatus);
        a.spacer(profileCard, 10);

        LinearLayout pRow = new LinearLayout(a);
        Button editProfileBtn = a.button("Edit profile", SOFT, INK);
        LinearLayout.LayoutParams epLp = new LinearLayout.LayoutParams(0, -2, 1);
        epLp.setMargins(0, 0, a.dp(6), 0);
        editProfileBtn.setOnClickListener(v -> editProfileDialog(profileStatus));
        pRow.addView(editProfileBtn, epLp);

        Button signOutBtn = a.button("Sign out", 0xffffebee, 0xffb71c1c);
        signOutBtn.setOnClickListener(v -> {
            signOutBtn.setEnabled(false);
            profileStatus.setText("Signing out…");
            SupabaseClient.signOut(a, (ok, msg, data) -> {
                Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
                a.openWorkspace("Cloud account");
            });
        });
        pRow.addView(signOutBtn, new LinearLayout.LayoutParams(0, -2, 0.8f));
        profileCard.addView(pRow);

        // 4. Cloud Workspace Sync card
        a.spacer(p, 12);
        LinearLayout syncCard = a.card(p);
        syncCard.addView(a.text("Cloud workspace sync", 18, INK, true));
        a.spacer(syncCard, 4);
        TextView syncStatus = a.text("Syncs tasks, flashcards, alarms, habits, GPA, attendance, results, schedules & holidays.", 12, MUTED, false);
        syncCard.addView(syncStatus);
        a.spacer(syncCard, 10);

        LinearLayout sRow = new LinearLayout(a);
        Button pushBtn = a.button("↑ Sync to cloud", 0xff111827, 0xffbceb78);
        LinearLayout.LayoutParams pushLp = new LinearLayout.LayoutParams(0, -2, 1);
        pushLp.setMargins(0, 0, a.dp(6), 0);
        sRow.addView(pushBtn, pushLp);

        Button pullBtn = a.button("↓ Restore from cloud", SOFT, INK);
        sRow.addView(pullBtn, new LinearLayout.LayoutParams(0, -2, 1));
        syncCard.addView(sRow);

        pushBtn.setOnClickListener(v -> {
            pushBtn.setEnabled(false);
            pullBtn.setEnabled(false);
            syncStatus.setText("Uploading workspace snapshot…");
            SupabaseClient.pushWorkspaceSnapshot(a, (ok, msg, data) -> {
                pushBtn.setEnabled(true);
                pullBtn.setEnabled(true);
                syncStatus.setText(msg);
                Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
                if (ok) a.openWorkspace("Cloud account");
            });
        });
        pullBtn.setOnClickListener(v -> {
            pushBtn.setEnabled(false);
            pullBtn.setEnabled(false);
            syncStatus.setText("Downloading workspace snapshot…");
            SupabaseClient.pullWorkspaceSnapshot(a, (ok, msg, data) -> {
                pushBtn.setEnabled(true);
                pullBtn.setEnabled(true);
                syncStatus.setText(msg);
                Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
                if (ok) a.openWorkspace("Cloud account");
            });
        });

        // 4b. Classmates & University Study Progress Comparison
        a.spacer(p, 12);
        LinearLayout matesCard = a.card(p);
        matesCard.addView(a.text("Classmates & university compare", 18, INK, true));
        a.spacer(matesCard, 4);
        TextView matesStatus = a.text("Compare weekly focus, readiness, streak, attendance & SGPA with students in your class or college.", 12, MUTED, false);
        matesCard.addView(matesStatus);
        a.spacer(matesCard, 10);

        final boolean[] sameClassOnly = {true};
        LinearLayout scopeRow = new LinearLayout(a);
        Button classBtn = a.button("Same class", ACCENT, Color.WHITE);
        classBtn.setTextSize(12);
        Button uniBtn = a.button("Whole university", SOFT, INK);
        uniBtn.setTextSize(12);
        LinearLayout.LayoutParams cLp = new LinearLayout.LayoutParams(0, a.dp(38), 1);
        cLp.setMargins(0, 0, a.dp(6), 0);
        scopeRow.addView(classBtn, cLp);
        scopeRow.addView(uniBtn, new LinearLayout.LayoutParams(0, a.dp(38), 1));
        matesCard.addView(scopeRow);
        a.spacer(matesCard, 8);

        Button syncCompareBtn = a.button("↻ Sync my progress & compare", 0xff111827, 0xffbceb78);
        matesCard.addView(syncCompareBtn);
        a.spacer(matesCard, 10);

        LinearLayout matesList = new LinearLayout(a);
        matesList.setOrientation(LinearLayout.VERTICAL);
        matesCard.addView(matesList);

        Runnable loadLeaderboard = () -> {
            matesStatus.setText("Loading " + (sameClassOnly[0] ? "classmates" : "university students") + "…");
            SupabaseClient.fetchClassmateLeaderboard(a, sameClassOnly[0], (ok, msg, items) -> {
                matesStatus.setText(msg);
                matesList.removeAllViews();
                if (!ok) return;
                if (items.length() == 0) {
                    matesList.addView(a.text("No classmates synced yet. Share Semestra with your class or tap Sync above!", 13, MUTED, false));
                    return;
                }
                String myUid = SupabaseClient.userId(a);
                for (int i = 0; i < items.length(); i++) {
                    JSONObject rowObj = items.optJSONObject(i);
                    if (rowObj == null) continue;
                    boolean isMe = myUid.equals(rowObj.optString("user_id"));
                    LinearLayout row = new LinearLayout(a);
                    row.setOrientation(LinearLayout.VERTICAL);
                    row.setPadding(a.dp(12), a.dp(10), a.dp(12), a.dp(10));
                    row.setBackground(a.rounded(isMe ? 0xffeef7e8 : 0xfff7f8fc, isMe ? 0xff4f8a36 : Color.TRANSPARENT, 14));

                    LinearLayout topLine = new LinearLayout(a);
                    topLine.setGravity(Gravity.CENTER_VERTICAL);
                    String sec = rowObj.optString("section", "");
                    String clsInfo = rowObj.optString("stream", "")
                            + (rowObj.optInt("semester", 0) > 0 ? " S" + rowObj.optInt("semester") : "")
                            + (sec.isEmpty() ? "" : "-" + sec);
                    String titleTxt = "#" + (i + 1) + "  " + rowObj.optString("display_name", "Student")
                            + (isMe ? " (You)" : "");
                    topLine.addView(a.text(titleTxt, 14, INK, true), new LinearLayout.LayoutParams(0, -2, 1));
                    topLine.addView(a.pill(rowObj.optInt("focus_week") + "m / wk",
                            isMe ? 0xffd7f0c8 : SOFT, isMe ? 0xff2b5b1e : ACCENT));
                    row.addView(topLine);
                    a.spacer(row, 4);

                    String statsTxt = String.format(Locale.US,
                            "Today %dm · Streak %dd · Score %d/100 · Att %d%% · SGPA %.2f%s",
                            rowObj.optInt("focus_today"),
                            rowObj.optInt("streak_days"),
                            rowObj.optInt("readiness_score"),
                            rowObj.optInt("attendance_pct"),
                            rowObj.optDouble("sgpa", 0.0),
                            clsInfo.trim().isEmpty() ? "" : " · " + clsInfo.trim());
                    row.addView(a.text(statsTxt, 11, MUTED, false));
                    matesList.addView(row);
                    a.spacer(matesList, 6);
                }
            });
        };

        classBtn.setOnClickListener(v -> {
            sameClassOnly[0] = true;
            classBtn.setBackground(a.rounded(ACCENT, Color.TRANSPARENT, 12));
            classBtn.setTextColor(Color.WHITE);
            uniBtn.setBackground(a.rounded(SOFT, Color.TRANSPARENT, 12));
            uniBtn.setTextColor(INK);
            loadLeaderboard.run();
        });
        uniBtn.setOnClickListener(v -> {
            sameClassOnly[0] = false;
            uniBtn.setBackground(a.rounded(ACCENT, Color.TRANSPARENT, 12));
            uniBtn.setTextColor(Color.WHITE);
            classBtn.setBackground(a.rounded(SOFT, Color.TRANSPARENT, 12));
            classBtn.setTextColor(INK);
            loadLeaderboard.run();
        });
        syncCompareBtn.setOnClickListener(v -> {
            syncCompareBtn.setEnabled(false);
            matesStatus.setText("Sharing your progress & loading classmates…");
            SupabaseClient.syncStudyStatsToLeaderboard(a, (ok, msg, data) -> {
                syncCompareBtn.setEnabled(true);
                if (!ok) {
                    matesStatus.setText(msg);
                    Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
                } else {
                    loadLeaderboard.run();
                }
            });
        });
        loadLeaderboard.run();

        // 5. Private Cloud Files & Images Storage card
        a.spacer(p, 12);
        LinearLayout filesCard = a.card(p);
        filesCard.addView(a.text("Cloud files & images", 18, INK, true));
        a.spacer(filesCard, 4);
        TextView filesStatus = a.text("Private bucket 'semestra-files' (only accessible by your account).", 12, MUTED, false);
        filesCard.addView(filesStatus);
        a.spacer(filesCard, 10);

        Button uploadBtn = a.button("↑ Upload study file or image", ACCENT, Color.WHITE);
        uploadBtn.setOnClickListener(v -> a.launchCloudUploadPicker());
        filesCard.addView(uploadBtn);

        if (AlarmPhotoMatcher.hasReference(a)) {
            a.spacer(filesCard, 6);
            Button uploadRefBtn = a.button("↑ Backup alarm reference photo", SOFT, INK);
            uploadRefBtn.setTextSize(12);
            uploadRefBtn.setOnClickListener(v -> {
                uploadRefBtn.setEnabled(false);
                filesStatus.setText("Uploading alarm reference photo…");
                try {
                    File ref = AlarmPhotoMatcher.referenceFile(a);
                    byte[] bytes = readAllBytes(ref);
                    SupabaseClient.uploadFile(a, "alarm_ref_photo.jpg", "image/jpeg", bytes, "Alarm", (ok, msg, data) -> {
                        uploadRefBtn.setEnabled(true);
                        filesStatus.setText(msg);
                        Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
                        if (ok) a.openWorkspace("Cloud account");
                    });
                } catch (Exception e) {
                    uploadRefBtn.setEnabled(true);
                    filesStatus.setText("Could not read reference photo.");
                }
            });
            filesCard.addView(uploadRefBtn);
        }

        a.spacer(filesCard, 10);
        LinearLayout filesList = new LinearLayout(a);
        filesList.setOrientation(LinearLayout.VERTICAL);
        filesCard.addView(filesList);

        Button loadFilesBtn = a.button("↻ Refresh cloud file list", 0xfff5f6fa, INK);
        loadFilesBtn.setTextSize(12);
        filesCard.addView(loadFilesBtn);
        Runnable loadFiles = () -> {
            loadFilesBtn.setEnabled(false);
            filesStatus.setText("Loading cloud files…");
            SupabaseClient.listUserFiles(a, (ok, msg, items) -> {
                loadFilesBtn.setEnabled(true);
                filesStatus.setText(msg);
                filesList.removeAllViews();
                if (!ok) return;
                if (items.length() == 0) {
                    filesList.addView(a.text("No files uploaded yet.", 13, MUTED, false));
                    a.spacer(filesList, 8);
                    return;
                }
                for (int i = 0; i < items.length(); i++) {
                    JSONObject f = items.optJSONObject(i);
                    if (f == null) continue;
                    String rowId = f.optString("id");
                    String fname = f.optString("file_name", "file");
                    String path = f.optString("storage_path");
                    long size = f.optLong("size_bytes", 0);
                    String sizeKb = size >= 1024 * 1024
                            ? String.format(Locale.US, "%.1f MB", size / (1024.0 * 1024.0))
                            : Math.max(1, size / 1024) + " KB";

                    LinearLayout row = new LinearLayout(a);
                    row.setGravity(Gravity.CENTER_VERTICAL);
                    row.setPadding(a.dp(10), a.dp(8), a.dp(10), a.dp(8));
                    row.setBackground(a.rounded(0xfff7f8fc, Color.TRANSPARENT, 12));
                    LinearLayout txt = new LinearLayout(a);
                    txt.setOrientation(LinearLayout.VERTICAL);
                    txt.addView(a.text(fname, 13, INK, true));
                    txt.addView(a.text(sizeKb + (f.optString("subject").isEmpty() ? "" : " · " + f.optString("subject")), 11, MUTED, false));
                    row.addView(txt, new LinearLayout.LayoutParams(0, -2, 1));
                    row.setOnClickListener(v -> showCloudFileActions(rowId, fname, path, filesStatus, () -> a.openWorkspace("Cloud account")));
                    filesList.addView(row);
                    a.spacer(filesList, 6);
                }
            });
        };
        loadFilesBtn.setOnClickListener(v -> loadFiles.run());
        loadFiles.run();
    }

    private void showCloudFileActions(String rowId, String fileName, String storagePath,
                                      TextView statusView, Runnable onDeleted) {
        new AlertDialog.Builder(a)
                .setTitle(fileName)
                .setItems(new String[]{"Download to app storage", "Delete from cloud"}, (d, which) -> {
                    if (which == 0) {
                        statusView.setText("Downloading " + fileName + "…");
                        File dest = new File(a.getFilesDir(), "cloud_" + SupabaseClient.safeStorageName(fileName));
                        SupabaseClient.downloadFile(a, storagePath, dest, (ok, msg, data) -> {
                            statusView.setText(msg);
                            Toast.makeText(a, msg, Toast.LENGTH_LONG).show();
                        });
                    } else {
                        statusView.setText("Deleting " + fileName + "…");
                        SupabaseClient.deleteUserFile(a, rowId, storagePath, (ok, msg, data) -> {
                            statusView.setText(msg);
                            Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
                            if (ok && onDeleted != null) onDeleted.run();
                        });
                    }
                })
                .setNegativeButton("Cancel", null)
                .show();
    }

    private void showPasswordLoginDialog(TextView statusView) {
        LinearLayout f = form();
        EditText emailInput = a.field("Email address");
        emailInput.setInputType(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        f.addView(emailInput);
        a.spacer(f, 8);
        EditText passInput = a.field("Password");
        passInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        f.addView(passInput);
        a.spacer(f, 8);
        TextView inlineErr = a.text("", 12, 0xffb91c1c, false);
        f.addView(inlineErr);

        Button recoverBtn = a.button("Verify / Resend email OTP", SOFT, INK);
        recoverBtn.setTextSize(12);
        recoverBtn.setVisibility(View.GONE);
        f.addView(recoverBtn);

        AlertDialog dialog = new AlertDialog.Builder(a)
                .setTitle("Sign in to Semestra")
                .setView(f)
                .setNegativeButton("Cancel", null)
                .setNeutralButton("Forgot password?", null)
                .setPositiveButton("Sign in", null)
                .create();

        dialog.setOnShowListener(s -> {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                String email = emailInput.getText().toString().trim();
                if (!email.contains("@") || !email.contains(".")) {
                    emailInput.setError("Enter your email first");
                    return;
                }
                inlineErr.setTextColor(MUTED);
                inlineErr.setText("Sending password reset email…");
                SupabaseClient.sendPasswordReset(a, email, (ok, msg, data) -> {
                    inlineErr.setTextColor(ok ? 0xff2b5b1e : 0xffb91c1c);
                    inlineErr.setText(msg);
                });
            });
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String email = emailInput.getText().toString().trim();
                String pass = passInput.getText().toString();
                if (!email.contains("@") || !email.contains(".")) {
                    emailInput.setError("Enter a valid email");
                    return;
                }
                if (pass.length() < 6) {
                    passInput.setError("At least 6 characters");
                    return;
                }
                Button okBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
                okBtn.setEnabled(false);
                inlineErr.setTextColor(MUTED);
                inlineErr.setText("Signing in…");
                SupabaseClient.signIn(a, email, pass, (ok, msg, data) -> {
                    okBtn.setEnabled(true);
                    statusView.setText(msg);
                    if (ok) {
                        Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
                        dialog.dismiss();
                        a.openWorkspace("Cloud account");
                    } else {
                        inlineErr.setTextColor(0xffb91c1c);
                        inlineErr.setText(msg);
                        if (msg.toLowerCase(Locale.ROOT).contains("confirm")) {
                            recoverBtn.setVisibility(View.VISIBLE);
                            recoverBtn.setOnClickListener(rv -> {
                                dialog.dismiss();
                                showVerifyOtpDialog(email, "signup", statusView);
                            });
                        }
                    }
                });
            });
        });
        dialog.show();
    }

    private void showDetailedRegisterDialog(TextView statusView) {
        LinearLayout f = form();
        EditText nameInput = a.field("Full name *");
        f.addView(nameInput);
        a.spacer(f, 8);
        EditText emailInput = a.field("Email address *");
        emailInput.setInputType(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        f.addView(emailInput);
        a.spacer(f, 8);
        EditText passInput = a.field("Password (min 6 chars) *");
        passInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        f.addView(passInput);
        a.spacer(f, 8);
        EditText confirmInput = a.field("Confirm password *");
        confirmInput.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        f.addView(confirmInput);
        a.spacer(f, 8);
        EditText phoneInput = a.field("Phone number");
        phoneInput.setInputType(InputType.TYPE_CLASS_PHONE);
        f.addView(phoneInput);
        a.spacer(f, 8);
        EditText usnInput = a.field("USN / Roll No (e.g. 2AB25CI008)");
        f.addView(usnInput);
        a.spacer(f, 8);
        EditText collegeInput = a.field("College / University");
        collegeInput.setText(StudyCatalog.institutionName(a));
        f.addView(collegeInput);
        a.spacer(f, 8);
        EditText streamInput = a.field("Stream / Branch (e.g. CSE / AIML)");
        streamInput.setText(Prefs.get(a).getString("study_stream", ""));
        f.addView(streamInput);
        a.spacer(f, 8);
        EditText semInput = a.field("Semester (1–8)");
        semInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        semInput.setText(String.valueOf(Prefs.get(a).getInt("study_semester", 3)));
        f.addView(semInput);
        a.spacer(f, 8);
        EditText secInput = a.field("Class section (e.g. B)");
        f.addView(secInput);
        a.spacer(f, 8);
        Switch shareToggle = new Switch(a);
        shareToggle.setText("Compare study progress with classmates");
        shareToggle.setChecked(true);
        f.addView(shareToggle);
        a.spacer(f, 8);
        TextView inlineErr = a.text("", 12, 0xffb91c1c, false);
        f.addView(inlineErr);

        ScrollView scroll = new ScrollView(a);
        scroll.addView(f);
        AlertDialog dialog = new AlertDialog.Builder(a)
                .setTitle("Detailed student registration")
                .setView(scroll)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Create account", null)
                .create();
        dialog.setOnShowListener(s -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String fullName = nameInput.getText().toString().trim();
            String email = emailInput.getText().toString().trim();
            String pass = passInput.getText().toString();
            String conf = confirmInput.getText().toString();
            if (fullName.isEmpty()) { nameInput.setError("Enter your name"); return; }
            if (!email.contains("@") || !email.contains(".")) { emailInput.setError("Enter a valid email"); return; }
            if (pass.length() < 6) { passInput.setError("At least 6 characters"); return; }
            if (!pass.equals(conf)) { confirmInput.setError("Passwords do not match"); return; }

            int sem = 3;
            try { sem = Integer.parseInt(semInput.getText().toString().trim()); } catch (Exception ignored) { }

            SupabaseClient.savePendingRegistrationProfile(a, fullName, phoneInput.getText().toString(),
                    usnInput.getText().toString(), collegeInput.getText().toString(),
                    streamInput.getText().toString(), sem, secInput.getText().toString(),
                    shareToggle.isChecked());

            Button okBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            okBtn.setEnabled(false);
            inlineErr.setTextColor(MUTED);
            inlineErr.setText("Creating your Semestra account…");
            SupabaseClient.signUp(a, email, pass, fullName, (ok, msg, data) -> {
                okBtn.setEnabled(true);
                statusView.setText(msg);
                if (!ok) {
                    inlineErr.setTextColor(0xffb91c1c);
                    inlineErr.setText(msg);
                    return;
                }
                dialog.dismiss();
                if (SupabaseClient.isSignedIn(a)) {
                    Toast.makeText(a, msg, Toast.LENGTH_LONG).show();
                    a.openWorkspace("Cloud account");
                } else {
                    showVerifyOtpDialog(email, "signup", statusView);
                }
            });
        }));
        dialog.show();
    }

    private void showEmailOtpLoginDialog(TextView statusView) {
        LinearLayout f = form();
        EditText emailInput = a.field("Registered email address");
        emailInput.setInputType(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        f.addView(emailInput);
        a.spacer(f, 8);
        TextView inlineErr = a.text("We'll send an OTP verification code or sign-in link to your email.", 12, MUTED, false);
        f.addView(inlineErr);

        AlertDialog dialog = new AlertDialog.Builder(a)
                .setTitle("Sign in with Email OTP")
                .setView(f)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Send OTP", null)
                .create();
        dialog.setOnShowListener(s -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String email = emailInput.getText().toString().trim();
            if (!email.contains("@") || !email.contains(".")) {
                emailInput.setError("Enter a valid email");
                return;
            }
            Button okBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            okBtn.setEnabled(false);
            inlineErr.setTextColor(MUTED);
            inlineErr.setText("Sending OTP to " + email + "…");
            SupabaseClient.sendEmailOtp(a, email, true, (ok, msg, data) -> {
                okBtn.setEnabled(true);
                statusView.setText(msg);
                if (ok) {
                    dialog.dismiss();
                    showVerifyOtpDialog(email, "email", statusView);
                } else {
                    inlineErr.setTextColor(0xffb91c1c);
                    inlineErr.setText(msg);
                }
            });
        }));
        dialog.show();
    }

    private void showVerifyOtpDialog(String prefillEmail, String otpType, TextView statusView) {
        LinearLayout f = form();
        EditText emailInput = a.field("Email address");
        emailInput.setInputType(InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS);
        emailInput.setText(prefillEmail == null ? "" : prefillEmail);
        f.addView(emailInput);
        a.spacer(f, 8);
        EditText codeInput = a.field("OTP code from email (6–8 digits)");
        codeInput.setInputType(InputType.TYPE_CLASS_NUMBER);
        f.addView(codeInput);
        a.spacer(f, 8);
        TextView info = a.text("Enter the verification OTP from your email (6–8 digits). If your email had a confirmation link instead, click the link and then tap Sign in.", 12, MUTED, false);
        f.addView(info);

        AlertDialog dialog = new AlertDialog.Builder(a)
                .setTitle("Verify email & OTP")
                .setView(f)
                .setNegativeButton("Close", null)
                .setNeutralButton("Resend email", null)
                .setPositiveButton("Verify OTP", null)
                .create();
        dialog.setOnShowListener(s -> {
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(v -> {
                String email = emailInput.getText().toString().trim();
                if (!email.contains("@")) { emailInput.setError("Enter email"); return; }
                info.setTextColor(MUTED);
                info.setText("Resending verification…");
                SupabaseClient.Callback cb = (ok, msg, data) -> {
                    info.setTextColor(ok ? 0xff2b5b1e : 0xffb91c1c);
                    info.setText(msg);
                };
                if ("signup".equals(otpType)) SupabaseClient.resendVerification(a, email, cb);
                else SupabaseClient.sendEmailOtp(a, email, true, cb);
            });
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
                String email = emailInput.getText().toString().trim();
                String code = codeInput.getText().toString().trim();
                if (!email.contains("@")) { emailInput.setError("Enter email"); return; }
                if (code.length() < 4) { codeInput.setError("Enter OTP code"); return; }
                Button okBtn = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
                okBtn.setEnabled(false);
                info.setTextColor(MUTED);
                info.setText("Verifying code…");
                SupabaseClient.verifyEmailOtp(a, email, code, otpType, (ok, msg, data) -> {
                    okBtn.setEnabled(true);
                    statusView.setText(msg);
                    if (ok) {
                        Toast.makeText(a, msg, Toast.LENGTH_LONG).show();
                        dialog.dismiss();
                        a.openWorkspace("Cloud account");
                    } else {
                        info.setTextColor(0xffb91c1c);
                        info.setText(msg);
                    }
                });
            });
        });
        dialog.show();
    }

    private void editProfileDialog(TextView statusView) {
        statusView.setText("Loading profile…");
        SupabaseClient.fetchProfile(a, (ok, msg, existing) -> {
            statusView.setText(ok ? "Profile loaded." : msg);
            JSONObject row = existing != null ? existing : new JSONObject();
            LinearLayout f = form();
            EditText name = a.field("Full name");
            name.setText(row.optString("full_name", SupabaseClient.userName(a)));
            f.addView(name);
            a.spacer(f, 8);
            EditText phone = a.field("Phone number (optional)");
            phone.setInputType(InputType.TYPE_CLASS_PHONE);
            phone.setText(row.optString("phone", SupabaseClient.userPhone(a)));
            f.addView(phone);
            a.spacer(f, 8);
            EditText usn = a.field("USN (e.g. 2AB25CI008)");
            usn.setText(row.optString("usn", ""));
            f.addView(usn);
            a.spacer(f, 8);
            EditText college = a.field("College");
            college.setText(row.optString("college", StudyCatalog.institutionName(a)));
            f.addView(college);
            a.spacer(f, 8);
            EditText stream = a.field("Stream / Branch");
            stream.setText(row.optString("stream", Prefs.get(a).getString("study_stream", "")));
            f.addView(stream);
            a.spacer(f, 8);
            EditText sem = a.field("Semester (1–8)");
            sem.setInputType(InputType.TYPE_CLASS_NUMBER);
            sem.setText(String.valueOf(row.optInt("semester", Prefs.get(a).getInt("study_semester", 3))));
            f.addView(sem);
            a.spacer(f, 8);
            EditText section = a.field("Class section (e.g. B)");
            section.setText(row.optString("section", SupabaseClient.userSection(a)));
            f.addView(section);
            a.spacer(f, 8);
            EditText goal = a.field("Daily focus goal (minutes)");
            goal.setInputType(InputType.TYPE_CLASS_NUMBER);
            goal.setText(String.valueOf(row.optInt("daily_focus_goal", Prefs.get(a).getInt("daily_focus_goal", 180))));
            f.addView(goal);
            a.spacer(f, 8);
            Switch shareToggle = new Switch(a);
            shareToggle.setText("Share study progress with classmates");
            shareToggle.setChecked(row.optBoolean("share_progress", SupabaseClient.shareProgress(a)));
            f.addView(shareToggle);

            ScrollView scroll = new ScrollView(a);
            scroll.addView(f);
            new AlertDialog.Builder(a)
                    .setTitle("Edit cloud profile")
                    .setView(scroll)
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Save", (d, w) -> {
                        int sVal = 3, gVal = 180;
                        try { sVal = Integer.parseInt(sem.getText().toString().trim()); } catch (Exception ignored) { }
                        try { gVal = Integer.parseInt(goal.getText().toString().trim()); } catch (Exception ignored) { }
                        statusView.setText("Saving profile…");
                        PortalCredentials.save(a, name.getText().toString(), usn.getText().toString(),
                                college.getText().toString(), "", "");
                        SupabaseClient.upsertProfile(a,
                                name.getText().toString(),
                                phone.getText().toString(),
                                usn.getText().toString(),
                                college.getText().toString(),
                                stream.getText().toString(),
                                sVal,
                                section.getText().toString(),
                                gVal,
                                shareToggle.isChecked(),
                                (saveOk, saveMsg, data) -> {
                                    statusView.setText(saveMsg);
                                    Toast.makeText(a, saveMsg, Toast.LENGTH_SHORT).show();
                                    if (saveOk) a.openWorkspace("Cloud account");
                                });
                    })
                    .show();
        });
    }

    private void editConfigDialog() {
        LinearLayout f = form();
        EditText url = a.field("Supabase Project URL");
        url.setText(SupabaseClient.projectUrl(a));
        f.addView(url);
        a.spacer(f, 8);
        EditText anon = a.field("Anon (publishable) public key");
        anon.setText(SupabaseClient.anonKey(a));
        anon.setMinLines(3);
        f.addView(anon);
        a.spacer(f, 6);
        f.addView(a.text("Use ONLY the anon/publishable key from Project Settings -> API. Never enter service_role.", 12, MUTED, false));

        new AlertDialog.Builder(a)
                .setTitle("Supabase connection")
                .setView(f)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (d, w) -> {
                    String u = SupabaseClient.normalizeUrl(url.getText().toString());
                    if (!u.startsWith("https://")) {
                        Toast.makeText(a, "URL must start with https://", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    SupabaseClient.setProjectConfig(a, u, anon.getText().toString());
                    Toast.makeText(a, "Supabase config saved!", Toast.LENGTH_SHORT).show();
                    a.openWorkspace("Cloud account");
                })
                .show();
    }

    private LinearLayout form() {
        LinearLayout f = new LinearLayout(a);
        f.setOrientation(LinearLayout.VERTICAL);
        f.setPadding(a.dp(18), a.dp(10), a.dp(18), a.dp(10));
        return f;
    }

    private static byte[] readAllBytes(File file) throws Exception {
        byte[] buf = new byte[(int) file.length()];
        try (FileInputStream in = new FileInputStream(file)) {
            int offset = 0, read;
            while (offset < buf.length && (read = in.read(buf, offset, buf.length - offset)) != -1) {
                offset += read;
            }
        }
        return buf;
    }
}
