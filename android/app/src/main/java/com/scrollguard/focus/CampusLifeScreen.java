package com.scrollguard.focus;

import android.app.AlertDialog;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;

/**
 * Campus.Life inspired student hub inside Semestra:
 * - Member ID Card + Reward Points & Badges
 * - My Activities & Campus Activity Feed (+ Record Activity)
 * - Join Clubs, Events & Internships (+ Create Club/Event)
 * - Quick Help & App Guide
 */
final class CampusLifeScreen {
    private static final int INK = 0xff0f172a, MUTED = 0xff64748b, ACCENT = 0xff4f46e5, SOFT = 0xffeef2ff;
    private static String subSection = "Clubs"; // Clubs | Activities | Rewards | Help

    private CampusLifeScreen() { }

    static void render(MainActivity a, LinearLayout p, CommunitySocialWidgets.ProfileOpener openProfile) {
        String myUid = SupabaseClient.userId(a);
        String uname = CommunityClient.cachedUsername(a);
        String memberId = CampusLifeClient.memberIdForUser(a);
        String college = StudyCatalog.institutionName(a);

        // Member ID Card
        LinearLayout idCard = a.card(p);
        idCard.setBackground(a.gradientRounded(0xff312e81, 0xff4f46e5, 22));
        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(a.text("CAMPUS.LIFE · MEMBER CARD", 10, 0xffbceb78, true), new LinearLayout.LayoutParams(0, -2, 1));
        top.addView(a.pill(memberId, 0x28ffffff, Color.WHITE));
        idCard.addView(top);
        a.spacer(idCard, 6);
        idCard.addView(a.text("@" + (uname.isEmpty() ? "student" : uname), 20, Color.WHITE, true));
        idCard.addView(a.text(college, 12, 0xffe0e7ff, false));
        a.spacer(idCard, 10);

        LinearLayout quickRow = new LinearLayout(a);
        Button recordBtn = a.button("+ Record Activity", 0xffbceb78, 0xff0f172a);
        recordBtn.setTextSize(12);
        recordBtn.setOnClickListener(v -> showRecordActivityDialog(a, () -> a.openWorkspace("Community")));
        quickRow.addView(recordBtn, new LinearLayout.LayoutParams(0, a.dp(38), 1.1f));
        quickRow.addView(new View(a), new LinearLayout.LayoutParams(a.dp(6), 1));

        Button createClubBtn = a.button("+ Club / Event", 0x28ffffff, Color.WHITE);
        createClubBtn.setTextSize(12);
        createClubBtn.setOnClickListener(v -> showCreateClubEventDialog(a, () -> a.openWorkspace("Community")));
        quickRow.addView(createClubBtn, new LinearLayout.LayoutParams(0, a.dp(38), 1));
        idCard.addView(quickRow);

        // Sub-navigation Pills
        a.spacer(p, 10);
        HorizontalScrollView hs = new HorizontalScrollView(a);
        hs.setHorizontalScrollBarEnabled(false);
        LinearLayout pills = new LinearLayout(a);
        String[] secs = {"Clubs", "Activities", "Help"};
        String[] labels = {"Clubs & Events", "Activities", "Quick Help"};
        for (int i = 0; i < secs.length; i++) {
            String s = secs[i];
            boolean sel = s.equals(subSection);
            Button b = a.button(labels[i], sel ? ACCENT : SOFT, sel ? Color.WHITE : INK);
            b.setTextSize(12);
            b.setPadding(a.dp(12), 0, a.dp(12), 0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, a.dp(36));
            lp.setMargins(0, 0, a.dp(6), 0);
            b.setOnClickListener(v -> {
                subSection = s;
                a.openWorkspace("Community");
            });
            pills.addView(b, lp);
        }
        hs.addView(pills);
        p.addView(hs);
        a.spacer(p, 10);

        if ("Activities".equals(subSection)) {
            renderActivitiesSection(a, p, myUid, openProfile);
        } else if ("Help".equals(subSection)) {
            renderHelpSection(a, p);
        } else {
            subSection = "Clubs";
            renderClubsSection(a, p, myUid);
        }
    }

    private static void renderClubsSection(MainActivity a, LinearLayout p, String myUid) {
        LinearLayout searchCard = a.card(p);
        EditText searchIn = a.field("Search clubs, hackathons, workshops, internships…");
        searchCard.addView(searchIn);
        a.spacer(p, 8);

        LinearLayout host = new LinearLayout(a);
        host.setOrientation(LinearLayout.VERTICAL);
        host.addView(a.text("Loading campus clubs & events…", 12, MUTED, false));
        p.addView(host);

        final JSONArray[] all = {new JSONArray()};
        Runnable rebuild = () -> {
            host.removeAllViews();
            String q = searchIn.getText().toString().trim().toLowerCase(Locale.ROOT);
            int shown = 0;
            for (int i = 0; i < all[0].length(); i++) {
                JSONObject c = all[0].optJSONObject(i);
                if (c == null) continue;
                String title = c.optString("title", "");
                String desc = c.optString("description", "");
                String kind = c.optString("kind", "club");
                if (!q.isEmpty() && !title.toLowerCase(Locale.ROOT).contains(q)
                        && !desc.toLowerCase(Locale.ROOT).contains(q)
                        && !kind.toLowerCase(Locale.ROOT).contains(q)) continue;
                shown++;
                LinearLayout card = a.card(host);
                LinearLayout head = new LinearLayout(a);
                head.setGravity(Gravity.CENTER_VERTICAL);
                head.addView(a.text(title, 15, INK, true), new LinearLayout.LayoutParams(0, -2, 1));
                String badge = "event".equals(kind) ? "EVENT" : ("internship".equals(kind) ? "INTERNSHIP" : "CLUB");
                head.addView(a.pill(badge, SOFT, ACCENT));
                card.addView(head);
                if (!desc.isEmpty()) { a.spacer(card, 4); card.addView(a.text(desc, 12, MUTED, false)); }
                String meta = c.optString("college", "VTU")
                        + (c.optString("event_date").isEmpty() ? "" : " · " + c.optString("event_date"))
                        + (c.optString("location").isEmpty() ? "" : " · " + c.optString("location"));
                a.spacer(card, 6);
                card.addView(a.text(meta, 11, MUTED, false));

                JSONArray mems = c.optJSONArray("members_json");
                boolean joined = containsUid(mems, myUid);
                int count = mems == null ? 0 : mems.length();
                a.spacer(card, 8);
                Button joinBtn = a.button(joined ? "✓ Joined (" + count + ")" : "+ Join / RSVP (" + count + ")",
                        joined ? 0xffdcfce7 : ACCENT, joined ? 0xff16a34a : Color.WHITE);
                joinBtn.setTextSize(12);
                joinBtn.setOnClickListener(v -> CampusLifeClient.toggleJoinClubEvent(a, c.optString("id"), mems, (ok, msg) -> {
                    Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
                    if (ok) a.openWorkspace("Community");
                }));
                card.addView(joinBtn);
                a.spacer(host, 8);
            }
            if (shown == 0) {
                LinearLayout empty = a.card(host);
                empty.addView(a.text("No matching clubs or events. Tap + Club / Event to create one!", 13, MUTED, false));
            }
        };

        searchIn.addTextChangedListener(new android.text.TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) { rebuild.run(); }
            @Override public void afterTextChanged(android.text.Editable s) { }
        });

        CampusLifeClient.fetchClubsAndEvents(a, (ok, msg, items) -> {
            if (a.isFinishing() || a.isDestroyed()) return;
            if (!ok) { host.removeAllViews(); host.addView(a.text(msg, 12, 0xffb91c1c, false)); return; }
            all[0] = items;
            rebuild.run();
        });
    }

    private static void renderActivitiesSection(MainActivity a, LinearLayout p, String myUid,
                                                CommunitySocialWidgets.ProfileOpener openProfile) {
        LinearLayout host = new LinearLayout(a);
        host.setOrientation(LinearLayout.VERTICAL);
        host.addView(a.text("Loading campus activities…", 12, MUTED, false));
        p.addView(host);

        CampusLifeClient.fetchActivities(a, (ok, msg, items) -> {
            if (a.isFinishing() || a.isDestroyed()) return;
            host.removeAllViews();
            if (!ok) { host.addView(a.text(msg, 12, 0xffb91c1c, false)); return; }
            if (items.length() == 0) {
                LinearLayout empty = a.card(host);
                empty.addView(a.text("No activities logged yet. Tap + Record Activity to earn Campus Reward Points!", 13, MUTED, false));
                return;
            }
            for (int i = 0; i < items.length(); i++) {
                JSONObject act = items.optJSONObject(i);
                if (act == null) continue;
                LinearLayout card = a.card(host);
                LinearLayout head = new LinearLayout(a);
                head.setGravity(Gravity.CENTER_VERTICAL);
                String uname = act.optString("username", "student");
                TextView uTv = a.text("@" + uname, 13, ACCENT, true);
                uTv.setOnClickListener(v -> openProfile.open(act.optString("user_id"), "@" + uname));
                head.addView(uTv, new LinearLayout.LayoutParams(0, -2, 1));
                head.addView(a.pill("+" + act.optInt("points", 15) + " pts · " + act.optString("category"), SOFT, ACCENT));
                card.addView(head);
                a.spacer(card, 4);
                card.addView(a.text(act.optString("title"), 15, INK, true));
                String note = act.optString("note", "");
                if (!note.isEmpty()) { a.spacer(card, 3); card.addView(a.text(note, 12, MUTED, false)); }
                a.spacer(host, 8);
            }
        });
    }

    private static void renderHelpSection(MainActivity a, LinearLayout p) {
        LinearLayout helpCard = a.card(p);
        helpCard.addView(a.text("🆘 Request Quick Help", 17, INK, true));
        a.spacer(helpCard, 4);
        helpCard.addView(a.text("Need help with notes, attendance sync, clubs, or your account?", 12, MUTED, false));
        a.spacer(helpCard, 8);
        EditText subIn = a.field("Subject (e.g. Missing notes / Club query) *");
        EditText msgIn = a.field("Describe how we can help… *");
        helpCard.addView(subIn);
        a.spacer(helpCard, 6);
        helpCard.addView(msgIn);
        a.spacer(helpCard, 8);
        Button send = a.button("Submit Quick Help Request", ACCENT, Color.WHITE);
        send.setOnClickListener(v -> {
            String s = subIn.getText().toString().trim();
            String m = msgIn.getText().toString().trim();
            if (s.isEmpty() || m.isEmpty()) {
                Toast.makeText(a, "Enter subject and message", Toast.LENGTH_SHORT).show();
                return;
            }
            send.setEnabled(false);
            CampusLifeClient.submitHelpRequest(a, s, m, (ok, resp) -> {
                send.setEnabled(true);
                Toast.makeText(a, resp, Toast.LENGTH_LONG).show();
                if (ok) { subIn.setText(""); msgIn.setText(""); }
            });
        });
        helpCard.addView(send);

        a.spacer(p, 10);
        LinearLayout guide = a.card(p);
        guide.addView(a.text("❓ App Instructions & Tips", 15, INK, true));
        a.spacer(guide, 6);
        guide.addView(a.text("• Engineering Hub: Browse VTU subjects, open 185+ Cloud PDFs, check Attendance, Results & SGPA.\n"
                + "• Study Focus: Use Pomodoro & Shield to block distracting apps while studying.\n"
                + "• Community: Tap a message for quick emoji reactions; long-press for Reply, Star, Forward & Edit.\n"
                + "• Campus.Life: Record activities to earn Campus Points, join Clubs & Events, or request Quick Help.",
                12, MUTED, false));
    }

    private static void showRecordActivityDialog(MainActivity a, Runnable onDone) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(18), a.dp(12), a.dp(18), a.dp(12));
        EditText titleIn = a.field("Activity (e.g. Solved 10 DSA problems / Attended Lab) *");
        EditText catIn = a.field("Category (Study, Club, Event, Project, Sports)");
        catIn.setText("Study");
        EditText noteIn = a.field("Short reflection or takeaway (optional)");
        box.addView(titleIn); a.spacer(box, 8);
        box.addView(catIn); a.spacer(box, 8);
        box.addView(noteIn);

        new AlertDialog.Builder(a)
                .setTitle("Record Campus Activity (+20 pts)")
                .setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Record", (d, w) -> {
                    String t = titleIn.getText().toString().trim();
                    if (t.isEmpty()) { Toast.makeText(a, "Title is required", Toast.LENGTH_SHORT).show(); return; }
                    String cat = catIn.getText().toString().trim();
                    if (cat.isEmpty()) cat = "Study";
                    int pts = "Event".equalsIgnoreCase(cat) || "Project".equalsIgnoreCase(cat) ? 30 : 20;
                    CampusLifeClient.recordActivity(a, t, cat, pts, noteIn.getText().toString(), (ok, msg) -> {
                        Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
                        if (ok && onDone != null) onDone.run();
                    });
                }).show();
    }

    static void openCreateClubEvent(MainActivity a, Runnable onDone) {
        showCreateClubEventDialog(a, onDone);
    }

    private static void showCreateClubEventDialog(MainActivity a, Runnable onDone) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(18), a.dp(12), a.dp(18), a.dp(12));
        EditText titleIn = a.field("Club or Event Name *");
        EditText kindIn = a.field("Type: club, event, or internship");
        kindIn.setText("club");
        EditText dateIn = a.field("Date / Schedule (e.g. Sat 4 PM)");
        EditText locIn = a.field("Location (e.g. Seminar Hall / Online)");
        EditText descIn = a.field("Description");
        box.addView(titleIn); a.spacer(box, 6);
        box.addView(kindIn); a.spacer(box, 6);
        box.addView(dateIn); a.spacer(box, 6);
        box.addView(locIn); a.spacer(box, 6);
        box.addView(descIn);

        new AlertDialog.Builder(a)
                .setTitle("Create Club / Event")
                .setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Create", (d, w) -> {
                    String t = titleIn.getText().toString().trim();
                    if (t.isEmpty()) { Toast.makeText(a, "Name required", Toast.LENGTH_SHORT).show(); return; }
                    String k = kindIn.getText().toString().trim().toLowerCase(Locale.ROOT);
                    if (!"event".equals(k) && !"internship".equals(k)) k = "club";
                    CampusLifeClient.createClubOrEvent(a, t, k, StudyCatalog.institutionName(a),
                            dateIn.getText().toString(), locIn.getText().toString(), descIn.getText().toString(),
                            (ok, msg) -> {
                                Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
                                if (ok && onDone != null) onDone.run();
                            });
                }).show();
    }

    private static boolean containsUid(JSONArray arr, String uid) {
        if (arr == null || uid == null || uid.isEmpty()) return false;
        for (int i = 0; i < arr.length(); i++) {
            if (uid.equals(arr.optString(i))) return true;
        }
        return false;
    }
}
