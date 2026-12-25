package com.scrollguard.focus;

import android.app.AlertDialog;
import android.graphics.Color;
import android.net.Uri;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Student & Admin PDF storage screen backed by Supabase + Tigris Object Storage. */
final class DocumentsScreen {
    private static final int INK = 0xff0f172a, MUTED = 0xff64748b, ACCENT = 0xff4f46e5, SOFT = 0xffeef2ff;

    private static String pendingSearch = "";

    static void setPendingSearch(String query) {
        pendingSearch = query == null ? "" : query.trim();
    }

    private final MainActivity a;

    DocumentsScreen(MainActivity activity) {
        this.a = activity;
    }

    void render(LinearLayout p) {
        boolean signedIn = SupabaseClient.isSignedIn(a);
        boolean isAdmin = DocumentStorageClient.isAdmin(a);

        LinearLayout hero = a.card(p);
        hero.setBackground(a.gradientRounded(0xff0f172a, 0xff1e293b, 24));
        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(a.text("TIGRIS + SUPABASE PDF LIBRARY", 10, 0xffbceb78, true), new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(a.pill(isAdmin ? "ADMIN" : signedIn ? "STUDENT" : "SIGN IN",
                isAdmin ? 0x2fbceb78 : 0x33ffffff,
                isAdmin ? 0xffefffd8 : Color.WHITE));
        hero.addView(top);
        a.spacer(hero, 10);
        hero.addView(a.text("Study PDFs & Materials", 23, Color.WHITE, true));
        a.spacer(hero, 4);
        hero.addView(a.text(signedIn
                ? (isAdmin
                ? "Admin mode active: upload, publish shared subject PDFs for all students, edit metadata, or delete."
                : "Browse published subject PDFs, search by title, upload your own PDFs (up to 10 MB), and open offline.")
                : "Sign in with your Semestra account to upload, download, and read shared subject PDFs.",
                13, 0xffcbd5e1, false));

        if (!signedIn) {
            a.spacer(hero, 12);
            Button signInBtn = a.button("Sign in / Register", 0xffbceb78, 0xff0f172a);
            signInBtn.setOnClickListener(v -> a.openWorkspace("Cloud account"));
            hero.addView(signInBtn);
            return;
        }

        a.spacer(hero, 12);
        LinearLayout uploadProgressBox = new LinearLayout(a);
        uploadProgressBox.setOrientation(LinearLayout.VERTICAL);
        uploadProgressBox.setVisibility(View.GONE);
        TextView uploadStage = a.text("Preparing upload…", 12, 0xffbceb78, true);
        ProgressBar uploadBar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
        uploadBar.setMax(100);
        uploadProgressBox.addView(uploadStage);
        a.spacer(uploadProgressBox, 4);
        uploadProgressBox.addView(uploadBar, new LinearLayout.LayoutParams(-1, a.dp(10)));
        hero.addView(uploadProgressBox);

        Button uploadBtn = a.button(isAdmin ? "+ Upload PDF (Private or Shared)" : "+ Upload PDF (up to 10 MB)",
                0xffbceb78, 0xff0f172a);
        hero.addView(uploadBtn);

        a.spacer(p, 12);
        LinearLayout filterCard = a.card(p);
        EditText searchInput = a.field("Search PDFs by title…");
        if (!pendingSearch.isEmpty()) {
            searchInput.setText(pendingSearch);
            pendingSearch = "";
        }
        filterCard.addView(searchInput);
        a.spacer(filterCard, 8);

        HorizontalScrollView catScroll = new HorizontalScrollView(a);
        catScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout catRow = new LinearLayout(a);
        catScroll.addView(catRow);
        filterCard.addView(catScroll);
        a.spacer(filterCard, 6);

        HorizontalScrollView subScroll = new HorizontalScrollView(a);
        subScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout subRow = new LinearLayout(a);
        subScroll.addView(subRow);
        filterCard.addView(subScroll);
        a.spacer(filterCard, 6);
        TextView statusLine = a.text("Loading cloud PDFs…", 12, MUTED, false);
        filterCard.addView(statusLine);

        a.spacer(p, 12);
        LinearLayout listHost = new LinearLayout(a);
        listHost.setOrientation(LinearLayout.VERTICAL);
        p.addView(listHost);

        final JSONArray[] allDocs = {new JSONArray()};
        final String[] activeCategory = {"All"}; // All | My Uploads | Shared | Offline | Pending
        final String[] activeSubject = {"All"};

        Runnable rebuildList = () -> {
            listHost.removeAllViews();
            String q = searchInput.getText().toString().trim().toLowerCase(Locale.ROOT);
            String myUid = SupabaseClient.userId(a);
            int shown = 0;

            for (int i = 0; i < allDocs[0].length(); i++) {
                JSONObject doc = allDocs[0].optJSONObject(i);
                if (doc == null) continue;
                String title = doc.optString("title", "Untitled PDF");
                String subject = doc.optString("subject", "").trim();
                String statusVal = doc.optString("status", "private");
                boolean isSharedDoc = "shared".equals(doc.optString("visibility")) && "published".equals(statusVal);
                boolean isMine = myUid.equals(doc.optString("owner_id"));
                boolean isPendingDoc = "pending_review".equals(statusVal);
                boolean isCachedDoc = DocumentStorageClient.cachedPdf(a, doc.optString("id"), title) != null;

                if ("My Uploads".equals(activeCategory[0]) && !isMine) continue;
                if ("Shared".equals(activeCategory[0]) && !isSharedDoc) continue;
                if ("Offline".equals(activeCategory[0]) && !isCachedDoc) continue;
                if ("Pending".equals(activeCategory[0]) && !isPendingDoc) continue;

                if (!"All".equals(activeSubject[0]) && !activeSubject[0].equalsIgnoreCase(subject)) {
                    continue;
                }
                if (!q.isEmpty() && !title.toLowerCase(Locale.ROOT).contains(q)
                        && !doc.optString("description", "").toLowerCase(Locale.ROOT).contains(q)
                        && !subject.toLowerCase(Locale.ROOT).contains(q)) continue;

                shown++;
                LinearLayout row = a.card(listHost);
                LinearLayout head = new LinearLayout(a);
                head.setGravity(Gravity.CENTER_VERTICAL);
                head.addView(a.text(title, 15, INK, true), new LinearLayout.LayoutParams(0, -2, 1));
                boolean isShared = isSharedDoc;
                boolean isPending = isPendingDoc;
                boolean isRejected = "rejected".equals(statusVal);
                boolean isOtherStudentUpload = !isShared && isAdmin && !myUid.equals(doc.optString("owner_id"));
                String badgeText = isShared ? "SHARED"
                        : isPending ? (isOtherStudentUpload ? "PENDING CONTRIBUTION" : "PENDING APPROVAL")
                        : isRejected ? "REJECTED"
                        : isOtherStudentUpload ? "STUDENT UPLOAD" : "PRIVATE";
                int badgeBg = isShared ? 0xffdcfce7 : isPending ? 0xfffef3c7 : isRejected ? 0xffffebee : isOtherStudentUpload ? 0xfffef3c7 : SOFT;
                int badgeFg = isShared ? 0xff166534 : isPending ? 0xff92400e : isRejected ? 0xffb91c1c : isOtherStudentUpload ? 0xff92400e : ACCENT;
                head.addView(a.pill(badgeText, badgeBg, badgeFg));
                row.addView(head);

                String desc = doc.optString("description", "").trim();
                if (!desc.isEmpty()) {
                    a.spacer(row, 4);
                    row.addView(a.text(desc, 12, MUTED, false));
                }
                a.spacer(row, 4);
                String dateStr = doc.optString("created_at", "");
                if (dateStr.length() >= 10) dateStr = dateStr.substring(0, 10);
                String meta = (subject.isEmpty() ? "General" : subject)
                        + " · " + DocumentStorageClient.formatBytes(doc.optLong("file_size", 0))
                        + (dateStr.isEmpty() ? "" : " · " + dateStr);
                row.addView(a.text(meta, 11, MUTED, false));

                a.spacer(row, 10);
                LinearLayout actions = new LinearLayout(a);
                File cached = DocumentStorageClient.cachedPdf(a, doc.optString("id"), title);
                Button openBtn = a.button(cached != null ? "Open offline" : "Open / Download",
                        cached != null ? 0xff16a34a : ACCENT, Color.WHITE);
                openBtn.setTextSize(12);
                actions.addView(openBtn, new LinearLayout.LayoutParams(0, a.dp(40), 1));
                openBtn.setOnClickListener(v -> {
                    File local = DocumentStorageClient.cachedPdf(a, doc.optString("id"), title);
                    if (local != null) {
                        try {
                            BundledPdfReader.showUri(a, Uri.fromFile(local), title, subject);
                        } catch (Exception e) {
                            Toast.makeText(a, "Could not open PDF: " + e.getMessage(), Toast.LENGTH_LONG).show();
                        }
                        return;
                    }
                    openBtn.setEnabled(false);
                    openBtn.setText("Downloading… 0%");
                    DocumentStorageClient.downloadPdf(a, doc.optString("id"), title,
                            (pct, dl, tot) -> {
                                if (pct >= 0) openBtn.setText("Downloading… " + pct + "%");
                            },
                            (ok, msg, file) -> {
                        openBtn.setEnabled(true);
                        if (!ok || file == null) {
                            openBtn.setText("Open / Download");
                            Toast.makeText(a, msg, Toast.LENGTH_LONG).show();
                            return;
                        }
                        openBtn.setText("Open offline");
                        openBtn.setBackground(a.rounded(0xff16a34a, Color.TRANSPARENT, 14));
                        try {
                            BundledPdfReader.showUri(a, Uri.fromFile(file), title, subject);
                        } catch (Exception e) {
                            Toast.makeText(a, "Could not open PDF: " + e.getMessage(), Toast.LENGTH_LONG).show();
                        }
                    });
                });

                boolean canEdit = isAdmin || (myUid.equals(doc.optString("owner_id")) && !isShared);
                if (canEdit) {
                    actions.addView(new View(a), new LinearLayout.LayoutParams(a.dp(6), 1));
                    Button editBtn = a.button("Edit", SOFT, INK);
                    editBtn.setTextSize(12);
                    actions.addView(editBtn, new LinearLayout.LayoutParams(0, a.dp(40), 0.6f));
                    editBtn.setOnClickListener(v -> showEditDialog(doc, isAdmin, () -> a.openWorkspace("Documents")));
                }

                boolean canDelete = isAdmin || (myUid.equals(doc.optString("owner_id")) && !isShared);
                if (canDelete) {
                    actions.addView(new View(a), new LinearLayout.LayoutParams(a.dp(6), 1));
                    Button delBtn = a.button("Delete", 0xffffebee, 0xffb91c1c);
                    delBtn.setTextSize(12);
                    actions.addView(delBtn, new LinearLayout.LayoutParams(0, a.dp(40), 0.65f));
                    delBtn.setOnClickListener(v -> new AlertDialog.Builder(a)
                            .setTitle("Delete \"" + title + "\"?")
                            .setMessage("Removes the PDF from Tigris storage and Supabase.")
                            .setNegativeButton("Cancel", null)
                            .setPositiveButton("Delete", (d, w) -> {
                                delBtn.setEnabled(false);
                                DocumentStorageClient.deleteDocument(a, doc.optString("id"), (ok, msg) -> {
                                    Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
                                    if (ok) a.openWorkspace("Documents");
                                    else delBtn.setEnabled(true);
                                });
                            }).show());
                }
                row.addView(actions);
                if (isAdmin && isPending) {
                    a.spacer(row, 8);
                    LinearLayout reviewRow = new LinearLayout(a);
                    Button approveBtn = a.button("✓ Approve & Publish", 0xff16a34a, Color.WHITE);
                    approveBtn.setTextSize(12);
                    approveBtn.setOnClickListener(v -> {
                        approveBtn.setEnabled(false);
                        DocumentStorageClient.reviewContribution(a, doc.optString("id"), true, (ok, msg) -> {
                            Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
                            if (ok) a.openWorkspace("Documents");
                            else approveBtn.setEnabled(true);
                        });
                    });
                    reviewRow.addView(approveBtn, new LinearLayout.LayoutParams(0, a.dp(38), 1.3f));
                    reviewRow.addView(new View(a), new LinearLayout.LayoutParams(a.dp(6), 1));
                    Button rejectBtn = a.button("✕ Reject", 0xffffebee, 0xffb91c1c);
                    rejectBtn.setTextSize(12);
                    rejectBtn.setOnClickListener(v -> {
                        rejectBtn.setEnabled(false);
                        DocumentStorageClient.reviewContribution(a, doc.optString("id"), false, (ok, msg) -> {
                            Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
                            if (ok) a.openWorkspace("Documents");
                            else rejectBtn.setEnabled(true);
                        });
                    });
                    reviewRow.addView(rejectBtn, new LinearLayout.LayoutParams(0, a.dp(38), 0.7f));
                    row.addView(reviewRow);
                }
                a.spacer(listHost, 10);
            }
            if (shown == 0) {
                LinearLayout empty = a.card(listHost);
                empty.addView(a.text(allDocs[0].length() == 0
                        ? "No cloud PDFs yet. Tap Upload PDF above to store your first file on Tigris!"
                        : "No PDFs match your current search or subject filter.", 13, MUTED, false));
            }
        };

        final Runnable[] rebuildChipsRef = {null};
        rebuildChipsRef[0] = () -> {
            catRow.removeAllViews();
            subRow.removeAllViews();
            String myUid = SupabaseClient.userId(a);
            int total = allDocs[0].length(), myCount = 0, sharedCount = 0, offlineCount = 0, pendingCount = 0;
            java.util.LinkedHashMap<String, Integer> subjectCounts = new java.util.LinkedHashMap<>();
            for (int i = 0; i < total; i++) {
                JSONObject doc = allDocs[0].optJSONObject(i);
                if (doc == null) continue;
                String st = doc.optString("status", "private");
                boolean isSh = "shared".equals(doc.optString("visibility")) && "published".equals(st);
                if (myUid.equals(doc.optString("owner_id"))) myCount++;
                if (isSh) sharedCount++;
                if ("pending_review".equals(st)) pendingCount++;
                if (DocumentStorageClient.cachedPdf(a, doc.optString("id"), doc.optString("title", "")) != null) offlineCount++;
                String s = doc.optString("subject", "").trim();
                if (!s.isEmpty()) subjectCounts.put(s, subjectCounts.getOrDefault(s, 0) + 1);
            }

            List<String[]> cats = new ArrayList<>();
            cats.add(new String[]{"All", "All (" + total + ")"});
            cats.add(new String[]{"My Uploads", "My Uploads (" + myCount + ")"});
            cats.add(new String[]{"Shared", "Shared (" + sharedCount + ")"});
            cats.add(new String[]{"Offline", "Offline (" + offlineCount + ")"});
            if (pendingCount > 0) cats.add(new String[]{"Pending", "Pending (" + pendingCount + ")"});
            for (String[] c : cats) {
                boolean sel = c[0].equals(activeCategory[0]);
                Button chip = a.button(c[1], sel ? 0xff0f172a : 0xfff1f5f9, sel ? 0xffbceb78 : INK);
                chip.setTextSize(11);
                chip.setPadding(a.dp(10), a.dp(4), a.dp(10), a.dp(4));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, a.dp(34));
                lp.setMargins(0, 0, a.dp(6), 0);
                chip.setOnClickListener(v -> {
                    activeCategory[0] = c[0];
                    rebuildChipsRef[0].run();
                    rebuildList.run();
                });
                catRow.addView(chip, lp);
            }

            List<String[]> subs = new ArrayList<>();
            subs.add(new String[]{"All", "All Subjects"});
            for (java.util.Map.Entry<String, Integer> e : subjectCounts.entrySet()) {
                subs.add(new String[]{e.getKey(), e.getKey() + " (" + e.getValue() + ")"});
            }
            for (String[] s : subs) {
                boolean sel = s[0].equalsIgnoreCase(activeSubject[0]);
                Button chip = a.button(s[1], sel ? ACCENT : SOFT, sel ? Color.WHITE : INK);
                chip.setTextSize(11);
                chip.setPadding(a.dp(10), a.dp(4), a.dp(10), a.dp(4));
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, a.dp(34));
                lp.setMargins(0, 0, a.dp(6), 0);
                chip.setOnClickListener(v -> {
                    activeSubject[0] = s[0];
                    rebuildChipsRef[0].run();
                    rebuildList.run();
                });
                subRow.addView(chip, lp);
            }
        };

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) { }
            @Override public void afterTextChanged(Editable s) { rebuildList.run(); }
        });

        Runnable refreshDocs = () -> {
            statusLine.setText("Loading cloud PDFs…");
            DocumentStorageClient.refreshRole(a, (rOk, role) -> {
                DocumentStorageClient.listDocuments(a, (ok, msg, items) -> {
                    statusLine.setText(msg);
                    allDocs[0] = items;
                    rebuildChipsRef[0].run();
                    rebuildList.run();
                });
            });
        };
        refreshDocs.run();

        uploadBtn.setOnClickListener(v -> a.launchTigrisPdfPicker((uri, fileName) ->
                showUploadMetadataDialog(uri, fileName, isAdmin, uploadBtn, uploadProgressBox, uploadBar, uploadStage, refreshDocs)));
    }

    private void showUploadMetadataDialog(Uri uri, String fileName, boolean isAdmin,
                                          Button uploadBtn, LinearLayout progressBox,
                                          ProgressBar bar, TextView stageView, Runnable onSuccess) {
        LinearLayout f = form();
        EditText title = a.field("Document title *");
        String defaultTitle = fileName == null ? "Study PDF" : fileName.replaceFirst("\\.[Pp][Dd][Ff]$", "");
        title.setText(defaultTitle);
        f.addView(title);
        a.spacer(f, 8);
        EditText desc = a.field("Description (optional)");
        f.addView(desc);
        a.spacer(f, 8);

        List<JSONObject> subs = EngineeringPlanner.subjects(a);
        String[] subHolder = {subs.isEmpty() ? "" : subs.get(0).optString("name", "")};
        Button pickSub = a.button(subHolder[0].isEmpty() ? "Choose subject (optional)" : "Subject: " + subHolder[0], SOFT, INK);
        pickSub.setOnClickListener(v -> {
            String[] names = new String[subs.size() + 1];
            names[0] = "General";
            for (int i = 0; i < subs.size(); i++) names[i + 1] = subs.get(i).optString("name");
            new AlertDialog.Builder(a).setTitle("Select subject").setItems(names, (d, w) -> {
                subHolder[0] = w == 0 ? "" : names[w];
                pickSub.setText("Subject: " + names[w]);
            }).show();
        });
        f.addView(pickSub);
        a.spacer(f, 8);

        String[] catHolder = {"Notes"};
        Button pickCat = a.button("Category: Notes", SOFT, INK);
        pickCat.setOnClickListener(v -> {
            String[] cats = {"Notes", "Exam Prep", "Question Papers", "Syllabus", "Lab Manual", "My Uploads"};
            new AlertDialog.Builder(a).setTitle("Select category").setItems(cats, (d, w) -> {
                catHolder[0] = cats[w];
                pickCat.setText("Category: " + cats[w]);
            }).show();
        });
        f.addView(pickCat);

        Switch sharedSwitch = new Switch(a);
        Switch contributeSwitch = new Switch(a);
        if (isAdmin) {
            a.spacer(f, 8);
            sharedSwitch.setText("Publish as shared material for all students");
            sharedSwitch.setChecked(true);
            f.addView(sharedSwitch);
        } else {
            a.spacer(f, 8);
            contributeSwitch.setText("Contribute to public library (requires admin approval)");
            contributeSwitch.setChecked(true);
            f.addView(contributeSwitch);
        }

        ScrollView scroll = new ScrollView(a);
        scroll.addView(f);
        new AlertDialog.Builder(a)
                .setTitle("Upload PDF to Tigris")
                .setView(scroll)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Upload", (d, w) -> {
                    String t = title.getText().toString().trim();
                    if (t.isEmpty()) {
                        Toast.makeText(a, "Title is required", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    uploadBtn.setEnabled(false);
                    progressBox.setVisibility(View.VISIBLE);
                    bar.setProgress(5);
                    stageView.setText("5% · Starting upload…");

                    LinearLayout upBox = form();
                    upBox.addView(a.text(t, 15, INK, true));
                    a.spacer(upBox, 8);
                    ProgressBar modalBar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
                    modalBar.setMax(100);
                    modalBar.setProgress(5);
                    upBox.addView(modalBar);
                    a.spacer(upBox, 6);
                    TextView modalPct = a.text("5% · Preparing PDF…", 13, ACCENT, true);
                    upBox.addView(modalPct);
                    AlertDialog upDialog = new AlertDialog.Builder(a)
                            .setTitle("Uploading to Semestra Cloud")
                            .setView(upBox)
                            .setCancelable(false)
                            .show();

                    String rawDesc = desc.getText().toString().trim();
                    String fullDesc = "[" + catHolder[0] + "]" + (rawDesc.isEmpty() ? "" : " " + rawDesc);
                    DocumentStorageClient.uploadPdf(a, uri, fileName, t,
                            fullDesc, subHolder[0],
                            isAdmin && sharedSwitch.isChecked(),
                            !isAdmin && contributeSwitch.isChecked(),
                            new DocumentStorageClient.UploadListener() {
                                @Override public void onProgress(int percent, String stage) {
                                    bar.setProgress(percent);
                                    stageView.setText(percent + "% · " + stage);
                                    modalBar.setProgress(percent);
                                    modalPct.setText(percent + "% · " + stage);
                                }

                                @Override public void onComplete(boolean ok, String message, JSONObject document) {
                                    uploadBtn.setEnabled(true);
                                    progressBox.setVisibility(View.GONE);
                                    if (upDialog.isShowing()) upDialog.dismiss();
                                    if (ok) {
                                        Toast.makeText(a, message, Toast.LENGTH_LONG).show();
                                        if (onSuccess != null) onSuccess.run();
                                    } else {
                                        new AlertDialog.Builder(a)
                                                .setTitle("Upload failed")
                                                .setMessage(message)
                                                .setPositiveButton("OK", null)
                                                .show();
                                    }
                                }
                            });
                })
                .show();
    }

    private void showEditDialog(JSONObject doc, boolean isAdmin, Runnable onSaved) {
        LinearLayout f = form();
        EditText title = a.field("Document title *");
        title.setText(doc.optString("title"));
        f.addView(title);
        a.spacer(f, 8);
        EditText desc = a.field("Description");
        desc.setText(doc.optString("description"));
        f.addView(desc);
        a.spacer(f, 8);
        EditText sub = a.field("Subject");
        sub.setText(doc.optString("subject"));
        f.addView(sub);

        Switch pubSwitch = new Switch(a);
        if (isAdmin) {
            a.spacer(f, 8);
            pubSwitch.setText("Published (shared with all students)");
            pubSwitch.setChecked("shared".equals(doc.optString("visibility")) && "published".equals(doc.optString("status")));
            f.addView(pubSwitch);
        }

        new AlertDialog.Builder(a)
                .setTitle("Edit document")
                .setView(f)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (d, w) -> {
                    String t = title.getText().toString().trim();
                    if (t.isEmpty()) return;
                    DocumentStorageClient.updateDocumentMetadata(a, doc.optString("id"), t,
                            desc.getText().toString(), sub.getText().toString(),
                            isAdmin && pubSwitch.isChecked(), (ok, msg) -> {
                                Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
                                if (ok && onSaved != null) onSaved.run();
                            });
                })
                .show();
    }

    private LinearLayout form() {
        LinearLayout f = new LinearLayout(a);
        f.setOrientation(LinearLayout.VERTICAL);
        f.setPadding(a.dp(18), a.dp(10), a.dp(18), a.dp(10));
        return f;
    }
}
