package com.scrollguard.focus;

import android.Manifest;
import android.app.AlertDialog;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.media.MediaPlayer;
import android.media.MediaRecorder;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

/**
 * WhatsApp & Instagram student-focused UI components for Semestra Community:
 * - 24h Study Stories Strip + Creator + Viewer
 * - Instagram-style Study Feed (Posts, Subject Tags, Likes, Comments, Bookmarks)
 * - WhatsApp Starred Messages Tab
 * - Photo / View-Once Photo & Voice Note (.m4a) Recorder + Inline Bubble Players
 */
final class CommunitySocialWidgets {
    private static final int INK = 0xff0f172a, MUTED = 0xff64748b, ACCENT = 0xff4f46e5, SOFT = 0xffeef2ff;
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static MediaPlayer activePlayer;

    interface ProfileOpener { void open(String userId, String label); }
    interface VoiceRecordedCallback { void onRecorded(File file, int durationSec); }

    private CommunitySocialWidgets() { }

    // -------------------------------------------------------------------------
    // 1. 24-Hour Study Stories (WhatsApp Status / Instagram Stories)
    // -------------------------------------------------------------------------

    static void renderStoriesStrip(MainActivity a, LinearLayout parent, ProfileOpener openProfile) {
        LinearLayout host = new LinearLayout(a);
        host.setOrientation(LinearLayout.VERTICAL);
        parent.addView(host);

        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        hs.addView(row);
        host.addView(hs);

        Button addBtn = a.button("+ Your Story", 0xff16a34a, Color.WHITE);
        addBtn.setTextSize(11);
        addBtn.setPadding(a.dp(12), 0, a.dp(12), 0);
        LinearLayout.LayoutParams addLp = new LinearLayout.LayoutParams(-2, a.dp(38));
        addLp.setMargins(0, 0, a.dp(8), 0);
        addBtn.setOnClickListener(v -> showCreateStoryDialog(a, () -> renderStoriesStripReload(a, row, addBtn, addLp, openProfile)));
        row.addView(addBtn, addLp);

        renderStoriesStripReload(a, row, addBtn, addLp, openProfile);
    }

    private static void renderStoriesStripReload(MainActivity a, LinearLayout row, Button addBtn,
                                                 LinearLayout.LayoutParams addLp, ProfileOpener openProfile) {
        CommunityClient.fetchActiveStories(a, (ok, msg, stories) -> {
            if (a.isFinishing() || a.isDestroyed()) return;
            row.removeAllViews();
            row.addView(addBtn, addLp);
            if (!ok || stories == null) return;
            String myUid = SupabaseClient.userId(a);
            for (int i = 0; i < stories.length(); i++) {
                JSONObject st = stories.optJSONObject(i);
                if (st == null) continue;
                String uname = st.optString("username", "student");
                String tag = st.optString("subject_tag", "General");
                JSONArray views = st.optJSONArray("views_json");
                boolean seen = false;
                if (views != null) {
                    for (int j = 0; j < views.length(); j++) {
                        if (myUid.equals(views.optString(j))) seen = true;
                    }
                }
                int bg = seen ? 0xffe2e8f0 : SOFT;
                int fg = seen ? MUTED : ACCENT;
                Button ring = a.button("@" + uname + " · " + tag, bg, fg);
                ring.setTextSize(11);
                ring.setPadding(a.dp(12), 0, a.dp(12), 0);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, a.dp(38));
                lp.setMargins(0, 0, a.dp(6), 0);
                ring.setOnClickListener(v -> showStoryViewer(a, st, openProfile));
                row.addView(ring, lp);
            }
        });
    }

    static void openCreateStory(MainActivity a, Runnable onPosted) {
        showCreateStoryDialog(a, onPosted);
    }

    static void openCreatePost(MainActivity a, Runnable onPosted) {
        showCreatePostDialog(a, onPosted);
    }

    private static void showCreateStoryDialog(MainActivity a, Runnable onPosted) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(18), a.dp(12), a.dp(18), a.dp(12));
        EditText txtIn = a.field("What are you studying right now?");
        EditText tagIn = a.field("Subject tag (e.g. OS, DSA, Java)");
        tagIn.setText("General");
        final String[] uploadedPhotoUrl = {""};
        Button photoBtn = a.button("📷 Add Whiteboard / Notes Photo (Optional)", SOFT, ACCENT);
        photoBtn.setTextSize(12);
        photoBtn.setOnClickListener(v -> a.launchChatImagePicker((uri, name) -> {
            photoBtn.setText("Uploading photo…");
            photoBtn.setEnabled(false);
            ChatMediaClient.uploadImage(a, uri, (ok, msg, url) -> {
                photoBtn.setEnabled(true);
                if (ok) {
                    uploadedPhotoUrl[0] = url;
                    photoBtn.setText("✓ Photo attached");
                } else {
                    photoBtn.setText("📷 Retry Photo");
                    Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
                }
            });
        }));
        box.addView(txtIn);
        a.spacer(box, 8);
        box.addView(tagIn);
        a.spacer(box, 8);
        box.addView(photoBtn);

        new AlertDialog.Builder(a)
                .setTitle("Post 24h Study Story")
                .setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Share Story", (d, w) -> {
                    String t = txtIn.getText().toString().trim();
                    if (t.isEmpty() && uploadedPhotoUrl[0].isEmpty()) {
                        Toast.makeText(a, "Write a note or attach a photo", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    CommunityClient.createStory(a, t, uploadedPhotoUrl[0], "#4f46e5",
                            tagIn.getText().toString().trim(), (ok, msg) -> {
                                Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
                                if (ok && onPosted != null) onPosted.run();
                            });
                }).show();
    }

    private static void showStoryViewer(MainActivity a, JSONObject st, ProfileOpener openProfile) {
        CommunityClient.markStoryViewed(a, st.optString("id"), st.optJSONArray("views_json"));
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(18), a.dp(14), a.dp(18), a.dp(14));
        box.setBackground(a.gradientRounded(0xff0f172a, 0xff312e81, 18));

        String uname = st.optString("username", "student");
        String tag = st.optString("subject_tag", "General");
        box.addView(a.text("@" + uname + "  ·  #" + tag, 12, 0xffbceb78, true));
        a.spacer(box, 8);

        String mediaUrl = st.optString("media_url", "");
        if (!mediaUrl.isEmpty()) {
            ImageView iv = new ImageView(a);
            iv.setAdjustViewBounds(true);
            iv.setMaxHeight(a.dp(280));
            box.addView(iv, new LinearLayout.LayoutParams(-1, -2));
            ChatMediaClient.loadImage(a, mediaUrl, bmp -> iv.setImageBitmap(bmp));
            a.spacer(box, 8);
        }

        String text = st.optString("text_content", "");
        if (!text.isEmpty()) box.addView(a.text(text, 17, Color.WHITE, true));

        JSONArray views = st.optJSONArray("views_json");
        int vc = views == null ? 1 : Math.max(1, views.length());
        a.spacer(box, 10);
        box.addView(a.text("👁️ " + vc + (vc == 1 ? " view" : " views") + " · Disappears in 24h", 11, 0xffcbd5e1, false));

        new AlertDialog.Builder(a)
                .setView(box)
                .setPositiveButton("Close", null)
                .setNeutralButton("View @" + uname, (d, w) -> openProfile.open(st.optString("user_id"), "@" + uname))
                .show();
    }

    // -------------------------------------------------------------------------
    // 2. Instagram-Style Study Feed (Posts, Likes, Comments, Bookmarks)
    // -------------------------------------------------------------------------

    static void renderStudyFeedTab(MainActivity a, LinearLayout p, ProfileOpener openProfile) {
        LinearLayout top = a.card(p);
        top.addView(a.text("📸 Study Feed", 17, INK, true));
        a.spacer(top, 4);
        top.addView(a.text("Share handwritten notes, whiteboard photos, code tips & exam resources.", 12, MUTED, false));
        a.spacer(top, 8);
        Button postBtn = a.button("+ New Study Post", ACCENT, Color.WHITE);
        postBtn.setTextSize(12);
        top.addView(postBtn);

        a.spacer(p, 8);
        HorizontalScrollView tagScroll = new HorizontalScrollView(a);
        tagScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout tagRow = new LinearLayout(a);
        String[] tags = {"All", "General", "OS", "DSA", "Java", "DDCO", "Maths"};
        final String[] selectedTag = {"All"};

        LinearLayout feedHost = new LinearLayout(a);
        feedHost.setOrientation(LinearLayout.VERTICAL);
        feedHost.addView(a.text("Loading study feed…", 12, MUTED, false));

        final JSONArray[] allPosts = {new JSONArray()};
        Runnable[] rebuildRef = {null};
        Runnable[] loadPostsRef = {null};

        rebuildRef[0] = () -> {
            feedHost.removeAllViews();
            String myUid = SupabaseClient.userId(a);
            int shown = 0;
            for (int i = 0; i < allPosts[0].length(); i++) {
                JSONObject post = allPosts[0].optJSONObject(i);
                if (post == null) continue;
                String tag = post.optString("subject_tag", "General");
                if (!"All".equals(selectedTag[0]) && !tag.equalsIgnoreCase(selectedTag[0])) continue;
                shown++;
                renderFeedCard(a, feedHost, post, myUid, openProfile, () -> loadPostsRef[0].run());
            }
            if (shown == 0) {
                LinearLayout empty = a.card(feedHost);
                empty.addView(a.text("No study posts for #" + selectedTag[0] + " yet. Be the first to share!", 13, MUTED, false));
            }
        };

        for (String t : tags) {
            Button tb = a.button("All".equals(t) ? "All" : "#" + t, SOFT, ACCENT);
            tb.setTextSize(11);
            tb.setPadding(a.dp(12), 0, a.dp(12), 0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, a.dp(34));
            lp.setMargins(0, 0, a.dp(6), 0);
            tb.setOnClickListener(v -> {
                selectedTag[0] = t;
                rebuildRef[0].run();
            });
            tagRow.addView(tb, lp);
        }
        tagScroll.addView(tagRow);
        p.addView(tagScroll);
        a.spacer(p, 10);
        p.addView(feedHost);

        loadPostsRef[0] = () -> CommunityClient.fetchStudyPosts(a, (ok, msg, items) -> {
            if (a.isFinishing() || a.isDestroyed()) return;
            if (!ok) {
                feedHost.removeAllViews();
                feedHost.addView(a.text(msg, 12, 0xffb91c1c, false));
                return;
            }
            allPosts[0] = items;
            rebuildRef[0].run();
        });

        postBtn.setOnClickListener(v -> showCreatePostDialog(a, () -> loadPostsRef[0].run()));
        loadPostsRef[0].run();
    }

    private static void renderFeedCard(MainActivity a, LinearLayout host, JSONObject post, String myUid,
                                       ProfileOpener openProfile, Runnable onRefresh) {
        LinearLayout card = a.card(host);
        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        String uname = post.optString("username", "student");
        TextView uTv = a.text("@" + uname, 14, ACCENT, true);
        uTv.setOnClickListener(v -> openProfile.open(post.optString("user_id"), "@" + uname));
        head.addView(uTv, new LinearLayout.LayoutParams(0, -2, 1));
        head.addView(a.pill("#" + post.optString("subject_tag", "General"), SOFT, ACCENT));
        card.addView(head);

        String mediaUrl = post.optString("media_url", "");
        if (!mediaUrl.isEmpty()) {
            a.spacer(card, 8);
            ImageView iv = new ImageView(a);
            iv.setAdjustViewBounds(true);
            iv.setMaxHeight(a.dp(240));
            iv.setOnClickListener(v -> showFullscreenImage(a, mediaUrl, "@" + uname));
            card.addView(iv, new LinearLayout.LayoutParams(-1, -2));
            ChatMediaClient.loadImage(a, mediaUrl, bmp -> iv.setImageBitmap(bmp));
        }

        String cap = post.optString("caption", "");
        if (!cap.isEmpty()) {
            a.spacer(card, 8);
            card.addView(a.text(cap, 14, INK, false));
        }

        String docId = post.optString("attachment_doc_id", "");
        String docTitle = post.optString("attachment_title", "Open PDF");
        if (!docId.isEmpty()) {
            a.spacer(card, 8);
            Button pdf = a.button("📄 " + docTitle, SOFT, ACCENT);
            pdf.setTextSize(12);
            pdf.setOnClickListener(v -> a.openCloudDocumentById(docId, docTitle, "Study Feed"));
            card.addView(pdf);
        }

        JSONArray likes = post.optJSONArray("likes_json");
        JSONArray saves = post.optJSONArray("saves_json");
        boolean liked = containsUid(likes, myUid);
        boolean saved = containsUid(saves, myUid);
        int likeCount = likes == null ? 0 : likes.length();

        a.spacer(card, 10);
        LinearLayout bar = new LinearLayout(a);
        Button likeBtn = a.button((liked ? "❤️ " : "🤍 ") + likeCount, liked ? 0xffffebee : SOFT, liked ? 0xffdc2626 : INK);
        likeBtn.setTextSize(12);
        likeBtn.setOnClickListener(v -> CommunityClient.togglePostReaction(a, post.optString("id"), "likes_json", likes,
                (ok, msg) -> { if (ok) onRefresh.run(); }));
        bar.addView(likeBtn, new LinearLayout.LayoutParams(0, a.dp(36), 1));
        bar.addView(new View(a), new LinearLayout.LayoutParams(a.dp(6), 1));

        Button commBtn = a.button("💬 Comments", SOFT, ACCENT);
        commBtn.setTextSize(12);
        commBtn.setOnClickListener(v -> showCommentsDialog(a, post.optString("id"), "@" + uname));
        bar.addView(commBtn, new LinearLayout.LayoutParams(0, a.dp(36), 1.3f));
        bar.addView(new View(a), new LinearLayout.LayoutParams(a.dp(6), 1));

        Button saveBtn = a.button(saved ? "🔖 Saved" : "Save", saved ? 0xffdcfce7 : SOFT, saved ? 0xff16a34a : MUTED);
        saveBtn.setTextSize(12);
        saveBtn.setOnClickListener(v -> CommunityClient.togglePostReaction(a, post.optString("id"), "saves_json", saves,
                (ok, msg) -> { if (ok) onRefresh.run(); }));
        bar.addView(saveBtn, new LinearLayout.LayoutParams(0, a.dp(36), 0.9f));
        card.addView(bar);
        a.spacer(host, 10);
    }

    private static void showCreatePostDialog(MainActivity a, Runnable onPosted) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(18), a.dp(12), a.dp(18), a.dp(12));
        EditText capIn = a.field("Write a study tip, question, or summary… *");
        EditText tagIn = a.field("Subject tag (OS, DSA, Java, DDCO, Maths)");
        tagIn.setText("General");

        final String[] photoUrl = {""};
        final String[] docId = {""};
        final String[] docTitle = {""};

        Button imgBtn = a.button("📷 Add Photo / Notes", SOFT, ACCENT);
        imgBtn.setTextSize(12);
        imgBtn.setOnClickListener(v -> a.launchChatImagePicker((uri, name) -> {
            imgBtn.setText("Uploading photo…");
            imgBtn.setEnabled(false);
            ChatMediaClient.uploadImage(a, uri, (ok, msg, url) -> {
                imgBtn.setEnabled(true);
                if (ok) { photoUrl[0] = url; imgBtn.setText("✓ Photo ready"); }
                else { imgBtn.setText("📷 Retry Photo"); Toast.makeText(a, msg, Toast.LENGTH_SHORT).show(); }
            });
        }));

        Button pdfBtn = a.button("📄 Attach PDF (Optional)", SOFT, ACCENT);
        pdfBtn.setTextSize(12);
        pdfBtn.setOnClickListener(v -> a.launchTigrisPdfPicker((uri, name) -> {
            pdfBtn.setText("Uploading PDF…");
            pdfBtn.setEnabled(false);
            DocumentStorageClient.uploadPdf(a, uri, name, name, "Study Feed", "Feed", false,
                    new DocumentStorageClient.UploadListener() {
                        @Override public void onProgress(int pct, String st) { pdfBtn.setText(pct + "%…"); }
                        @Override public void onComplete(boolean ok, String msg, JSONObject doc) {
                            pdfBtn.setEnabled(true);
                            if (ok && doc != null) {
                                docId[0] = doc.optString("id");
                                docTitle[0] = doc.optString("title", name);
                                pdfBtn.setText("✓ " + docTitle[0]);
                            } else {
                                pdfBtn.setText("📄 Retry PDF");
                                Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
                            }
                        }
                    });
        }));

        box.addView(capIn); a.spacer(box, 8);
        box.addView(tagIn); a.spacer(box, 8);
        box.addView(imgBtn); a.spacer(box, 6);
        box.addView(pdfBtn);

        new AlertDialog.Builder(a)
                .setTitle("Create Study Post")
                .setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Publish", (d, w) -> {
                    String c = capIn.getText().toString().trim();
                    if (c.isEmpty() && photoUrl[0].isEmpty() && docId[0].isEmpty()) {
                        Toast.makeText(a, "Add a caption, photo, or PDF", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    CommunityClient.createStudyPost(a, c, tagIn.getText().toString().trim(),
                            photoUrl[0], docId[0], docTitle[0], (ok, msg) -> {
                                Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
                                if (ok && onPosted != null) onPosted.run();
                            });
                }).show();
    }

    private static void showCommentsDialog(MainActivity a, String postId, String authorLabel) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(16), a.dp(10), a.dp(16), a.dp(10));
        LinearLayout list = new LinearLayout(a);
        list.setOrientation(LinearLayout.VERTICAL);
        list.addView(a.text("Loading comments…", 12, MUTED, false));
        ScrollView sc = new ScrollView(a);
        sc.addView(list);
        box.addView(sc, new LinearLayout.LayoutParams(-1, a.dp(220)));
        a.spacer(box, 8);

        LinearLayout row = new LinearLayout(a);
        EditText cIn = a.field("Write a comment…");
        row.addView(cIn, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(new View(a), new LinearLayout.LayoutParams(a.dp(6), 1));
        Button send = a.button("Post", ACCENT, Color.WHITE);
        send.setTextSize(12);
        row.addView(send, new LinearLayout.LayoutParams(-2, a.dp(40)));
        box.addView(row);

        AlertDialog dlg = new AlertDialog.Builder(a)
                .setTitle("Comments · " + authorLabel)
                .setView(box)
                .setPositiveButton("Close", null)
                .show();

        Runnable load = () -> CommunityClient.fetchPostComments(a, postId, (ok, msg, items) -> {
            if (!dlg.isShowing() || a.isFinishing() || a.isDestroyed()) return;
            list.removeAllViews();
            if (!ok) { list.addView(a.text(msg, 12, 0xffb91c1c, false)); return; }
            if (items.length() == 0) { list.addView(a.text("No comments yet.", 12, MUTED, false)); return; }
            for (int i = 0; i < items.length(); i++) {
                JSONObject c = items.optJSONObject(i);
                if (c == null) continue;
                list.addView(a.text("@" + c.optString("username") + ": " + c.optString("body"), 13, INK, false));
                a.spacer(list, 6);
            }
        });

        send.setOnClickListener(v -> {
            String txt = cIn.getText().toString().trim();
            if (txt.isEmpty()) return;
            send.setEnabled(false);
            CommunityClient.addPostComment(a, postId, txt, (ok, msg) -> {
                send.setEnabled(true);
                if (ok) { cIn.setText(""); load.run(); }
                else Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
            });
        });
        load.run();
    }

    // -------------------------------------------------------------------------
    // 3. WhatsApp Starred Messages Tab
    // -------------------------------------------------------------------------

    static void renderStarredTab(MainActivity a, LinearLayout p) {
        LinearLayout top = a.card(p);
        top.addView(a.text("⭐ Starred Messages", 17, INK, true));
        a.spacer(top, 4);
        top.addView(a.text("Important formulas, links, photos & PDFs you starred in chats.", 12, MUTED, false));
        a.spacer(p, 10);

        LinearLayout host = new LinearLayout(a);
        host.setOrientation(LinearLayout.VERTICAL);
        host.addView(a.text("Loading starred messages…", 12, MUTED, false));
        p.addView(host);

        CommunityClient.fetchStarredMessages(a, (ok, msg, items) -> {
            if (a.isFinishing() || a.isDestroyed()) return;
            host.removeAllViews();
            if (!ok) { host.addView(a.text(msg, 12, 0xffb91c1c, false)); return; }
            if (items.length() == 0) {
                LinearLayout empty = a.card(host);
                empty.addView(a.text("No starred messages yet. Tap any chat message and pick \"Star message ⭐\"!", 13, MUTED, false));
                return;
            }
            for (int i = 0; i < items.length(); i++) {
                JSONObject s = items.optJSONObject(i);
                if (s == null) continue;
                LinearLayout card = a.card(host);
                String src = s.optString("source_label", "");
                if (!src.isEmpty()) { card.addView(a.text("From: " + src, 10, ACCENT, true)); a.spacer(card, 3); }
                String body = s.optString("body", "");
                if (!body.isEmpty()) card.addView(a.text(body, 14, INK, false));
                String docId = s.optString("attachment_doc_id", "");
                String docTitle = s.optString("attachment_title", "Open PDF");
                if (!docId.isEmpty()) {
                    a.spacer(card, 6);
                    Button b = a.button("📄 " + docTitle, SOFT, ACCENT);
                    b.setTextSize(12);
                    b.setOnClickListener(v -> a.openCloudDocumentById(docId, docTitle, "Starred"));
                    card.addView(b);
                }
                String mUrl = s.optString("media_url", "");
                if (!mUrl.isEmpty() && "image".equals(s.optString("media_type"))) {
                    a.spacer(card, 6);
                    ImageView iv = new ImageView(a);
                    iv.setAdjustViewBounds(true);
                    iv.setMaxHeight(a.dp(180));
                    iv.setOnClickListener(v -> showFullscreenImage(a, mUrl, src));
                    card.addView(iv, new LinearLayout.LayoutParams(-1, -2));
                    ChatMediaClient.loadImage(a, mUrl, bmp -> iv.setImageBitmap(bmp));
                }
                a.spacer(card, 6);
                Button unstar = a.button("Remove Star", 0xffffebee, 0xffb91c1c);
                unstar.setTextSize(11);
                unstar.setOnClickListener(v -> CommunityClient.unstarMessage(a, s.optString("id"), (uOk, uMsg) -> {
                    Toast.makeText(a, uMsg, Toast.LENGTH_SHORT).show();
                    if (uOk) a.openWorkspace("Community");
                }));
                card.addView(unstar);
                a.spacer(host, 8);
            }
        });
    }

    // -------------------------------------------------------------------------
    // 4. Chat Media Helpers (Attach Chooser, Voice Recorder, Bubble Media)
    // -------------------------------------------------------------------------

    static void showAttachChooser(MainActivity a, Runnable onPdf, Runnable onPhoto, Runnable onViewOnce) {
        String[] items = {"📄 Attach PDF Document", "📷 Send Photo / Whiteboard", "👁️ Send View-Once Photo"};
        new AlertDialog.Builder(a)
                .setTitle("Share in Chat")
                .setItems(items, (d, which) -> {
                    if (which == 0) onPdf.run();
                    else if (which == 1) onPhoto.run();
                    else onViewOnce.run();
                }).show();
    }

    static Button createVoiceRecordButton(MainActivity a, VoiceRecordedCallback cb) {
        Button mic = a.button("🎤", SOFT, ACCENT);
        mic.setTextSize(14);
        mic.setPadding(0, 0, 0, 0);

        final MediaRecorder[] rec = {null};
        final File[] outFile = {null};
        final long[] startMs = {0};
        final boolean[] recording = {false};

        mic.setOnClickListener(v -> {
            if (!recording[0]) {
                if (a.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
                    a.requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 9123);
                    Toast.makeText(a, "Allow Microphone permission, then tap 🎤 again", Toast.LENGTH_SHORT).show();
                    return;
                }
                try {
                    File f = new File(a.getCacheDir(), "voice_note_" + System.currentTimeMillis() + ".m4a");
                    MediaRecorder mr = new MediaRecorder();
                    mr.setAudioSource(MediaRecorder.AudioSource.MIC);
                    mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4);
                    mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC);
                    mr.setAudioEncodingBitRate(48000);
                    mr.setAudioSamplingRate(22050);
                    mr.setOutputFile(f.getAbsolutePath());
                    mr.prepare();
                    mr.start();
                    rec[0] = mr;
                    outFile[0] = f;
                    startMs[0] = System.currentTimeMillis();
                    recording[0] = true;
                    mic.setText("⏹");
                    mic.setBackgroundColor(0xffdc2626);
                    mic.setTextColor(Color.WHITE);
                    Toast.makeText(a, "Recording voice note… tap ⏹ to send", Toast.LENGTH_SHORT).show();
                } catch (Exception e) {
                    Toast.makeText(a, "Mic error: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                }
            } else {
                recording[0] = false;
                mic.setText("🎤");
                mic.setBackgroundColor(SOFT);
                mic.setTextColor(ACCENT);
                int sec = Math.max(1, (int) ((System.currentTimeMillis() - startMs[0]) / 1000L));
                try {
                    if (rec[0] != null) {
                        rec[0].stop();
                        rec[0].release();
                        rec[0] = null;
                    }
                    if (outFile[0] != null && outFile[0].exists() && outFile[0].length() > 0) {
                        cb.onRecorded(outFile[0], sec);
                    }
                } catch (Exception e) {
                    Toast.makeText(a, "Recording too short", Toast.LENGTH_SHORT).show();
                }
            }
        });
        return mic;
    }

    static void renderMediaInBubble(MainActivity a, LinearLayout bubble, JSONObject m, String myUid,
                                    boolean isMine, boolean isDm, Runnable onRefresh) {
        String mediaUrl = m.optString("media_url", "").trim();
        String mediaType = m.optString("media_type", "").trim();
        if (mediaUrl.isEmpty() || mediaType.isEmpty()) return;

        a.spacer(bubble, 6);
        if ("image".equals(mediaType)) {
            ImageView iv = new ImageView(a);
            iv.setAdjustViewBounds(true);
            iv.setMaxHeight(a.dp(200));
            iv.setOnClickListener(v -> showFullscreenImage(a, mediaUrl, m.optString("sender_name", "Photo")));
            bubble.addView(iv, new LinearLayout.LayoutParams(-1, -2));
            ChatMediaClient.loadImage(a, mediaUrl, bmp -> iv.setImageBitmap(bmp));
        } else if ("view_once".equals(mediaType)) {
            JSONArray viewedBy = m.optJSONArray("viewed_by");
            boolean opened = containsUid(viewedBy, myUid);
            Button vo = a.button(opened ? "👁️ Opened" : "👁️ View-Once Photo (Tap)",
                    opened ? 0x22000000 : (isMine ? 0x28ffffff : SOFT),
                    opened ? MUTED : (isMine ? Color.WHITE : ACCENT));
            vo.setTextSize(12);
            vo.setEnabled(!opened);
            vo.setOnClickListener(v -> {
                showFullscreenImage(a, mediaUrl, "View-Once Photo");
                CommunityClient.markViewOnceOpened(a, isDm, m.optString("id"), viewedBy, (ok, msg) -> {
                    if (ok && onRefresh != null) onRefresh.run();
                });
            });
            bubble.addView(vo);
        } else if ("voice".equals(mediaType)) {
            int dur = m.optInt("media_duration_sec", 0);
            Button play = a.button("▶ Voice Note (" + dur + "s)",
                    isMine ? 0x28ffffff : SOFT, isMine ? Color.WHITE : ACCENT);
            play.setTextSize(12);
            play.setOnClickListener(v -> {
                play.setText("⏳ Loading…");
                ChatMediaClient.loadAudioFile(a, mediaUrl, (ok, file) -> {
                    if (!ok || file == null) {
                        play.setText("▶ Retry Voice (" + dur + "s)");
                        Toast.makeText(a, "Could not load voice note", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    try {
                        if (activePlayer != null) {
                            activePlayer.release();
                            activePlayer = null;
                        }
                        MediaPlayer mp = new MediaPlayer();
                        mp.setDataSource(file.getAbsolutePath());
                        mp.prepare();
                        mp.start();
                        activePlayer = mp;
                        play.setText("🔊 Playing (" + dur + "s)…");
                        mp.setOnCompletionListener(p1 -> MAIN.post(() -> {
                            play.setText("▶ Voice Note (" + dur + "s)");
                            p1.release();
                            if (activePlayer == p1) activePlayer = null;
                        }));
                    } catch (Exception e) {
                        play.setText("▶ Voice Note (" + dur + "s)");
                        Toast.makeText(a, "Playback error", Toast.LENGTH_SHORT).show();
                    }
                });
            });
            bubble.addView(play);
        }
    }

    static void showFullscreenImage(MainActivity a, String imageUrl, String title) {
        ImageView iv = new ImageView(a);
        iv.setAdjustViewBounds(true);
        iv.setPadding(a.dp(8), a.dp(8), a.dp(8), a.dp(8));
        ChatMediaClient.loadImage(a, imageUrl, bmp -> iv.setImageBitmap(bmp));
        new AlertDialog.Builder(a)
                .setTitle(title == null || title.isEmpty() ? "Photo" : title)
                .setView(iv)
                .setPositiveButton("Close", null)
                .show();
    }

    static boolean isMessageExpired(JSONObject m) {
        String exp = m.optString("expires_at", "");
        if (exp.isEmpty() || "null".equals(exp)) return false;
        try {
            String clean = exp.replace("Z", "+00:00");
            int dot = clean.indexOf('.');
            if (dot > 0) {
                int plus = clean.indexOf('+', dot);
                clean = clean.substring(0, dot) + (plus > 0 ? clean.substring(plus) : "+00:00");
            }
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US);
            sdf.setTimeZone(TimeZone.getTimeZone("UTC"));
            Date d = sdf.parse(clean);
            return d != null && d.getTime() <= System.currentTimeMillis();
        } catch (Exception ignored) {
            return false;
        }
    }

    private static boolean containsUid(JSONArray arr, String uid) {
        if (arr == null || uid == null || uid.isEmpty()) return false;
        for (int i = 0; i < arr.length(); i++) {
            if (uid.equals(arr.optString(i))) return true;
        }
        return false;
    }
}
