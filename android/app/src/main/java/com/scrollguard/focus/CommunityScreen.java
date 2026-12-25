package com.scrollguard.focus;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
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

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.TimeZone;

/**
 * Telegram-style Community, Broadcast Channels, Polls/Quizzes, Saved Messages,
 * Realtime WebSocket Chat, Read Receipts, PDF Sharing, and @Username DMs.
 */
final class CommunityScreen {
    private static final int INK = 0xff0f172a, MUTED = 0xff64748b, ACCENT = 0xff4f46e5, SOFT = 0xffeef2ff;
    private static final Handler POLL = new Handler(Looper.getMainLooper());
    private static Runnable activePollTask;
    private static SupabaseRealtime activeRealtime;
    private static JSONObject activeRoom;
    private static JSONObject activeDmThread;
    private static String activeTab = "All"; // All | Channels | Groups | DMs | Saved | Unread | Discover
    private static String pendingJoinCode = "";
    private static boolean usernameSynced = false;

    private final MainActivity a;

    CommunityScreen(MainActivity activity) {
        this.a = activity;
    }

    static void setPendingJoinCode(String codeOrLink) {
        pendingJoinCode = CommunityClient.extractInviteCode(codeOrLink);
    }

    static boolean isInHub(Context c) {
        return SupabaseClient.isSignedIn(c)
                && !CommunityClient.cachedUsername(c).isEmpty()
                && activeRoom == null && activeDmThread == null;
    }

    void showWhatsAppFabMenu() {
        String[] options = {
                "New Group, Community or Channel",
                "Join by Invite Code or Link",
                "Find Classmate (@username) & DM",
                "New 24h Study Story",
                "New Study Feed Post",
                "New Campus Club or Event"
        };
        new AlertDialog.Builder(a)
                .setTitle("Start in Community")
                .setItems(options, (d, which) -> {
                    if (which == 0) showCreateDialog(null);
                    else if (which == 1) showJoinCodeDialog();
                    else if (which == 2) {
                        activeTab = "DMs";
                        a.openWorkspace("Community");
                    } else if (which == 3) {
                        CommunitySocialWidgets.openCreateStory(a, () -> a.openWorkspace("Community"));
                    } else if (which == 4) {
                        CommunitySocialWidgets.openCreatePost(a, () -> {
                            activeTab = "Feed";
                            a.openWorkspace("Community");
                        });
                    } else if (which == 5) {
                        CampusLifeScreen.openCreateClubEvent(a, () -> {
                            activeTab = "Campus";
                            a.openWorkspace("Community");
                        });
                    }
                }).show();
    }

    static void openTabFromShortcut(String tab) {
        stopPolling();
        activeRoom = null;
        activeDmThread = null;
        activeTab = tab;
    }

    static void stopPolling() {
        if (activePollTask != null) {
            POLL.removeCallbacks(activePollTask);
            activePollTask = null;
        }
        if (activeRealtime != null) {
            activeRealtime.close();
            activeRealtime = null;
        }
    }

    void render(LinearLayout p) {
        stopPolling();
        if (!SupabaseClient.isSignedIn(a)) {
            LinearLayout hero = a.card(p);
            hero.setBackground(a.gradientRounded(0xff0f172a, 0xff1e1b4b, 24));
            hero.addView(a.text("SEMESTRA COMMUNITY", 10, 0xffbceb78, true));
            a.spacer(hero, 8);
            hero.addView(a.text("Connect, chat & study together", 23, Color.WHITE, true));
            a.spacer(hero, 6);
            hero.addView(a.text(
                    "Claim your unique @username, join broadcast channels & study groups, share PDFs & quizzes, and message classmates privately in real time.",
                    13, 0xffcbd5e1, false));
            a.spacer(hero, 14);
            Button signIn = a.button("Sign in to join Community", 0xffbceb78, 0xff0f172a);
            signIn.setOnClickListener(v -> a.openWorkspace("Cloud account"));
            hero.addView(signIn);
            return;
        }

        String myUsername = CommunityClient.cachedUsername(a);
        if (myUsername.isEmpty() && !usernameSynced) {
            usernameSynced = true;
            CommunityClient.syncMyUsername(a, (ok, uname) -> {
                if (ok && !uname.isEmpty() && !a.isFinishing() && !a.isDestroyed()) {
                    a.openWorkspace("Community");
                }
            });
        }
        if (myUsername.isEmpty()) {
            renderUsernameOnboarding(p);
            return;
        }

        if (!pendingJoinCode.isEmpty()) {
            String code = pendingJoinCode;
            pendingJoinCode = "";
            CommunityClient.joinByCode(a, code, (ok, msg, item) -> {
                Toast.makeText(a, msg, Toast.LENGTH_LONG).show();
                if (ok && item != null) {
                    activeDmThread = null;
                    activeRoom = item;
                }
                a.openWorkspace("Community");
            });
        }

        if (activeDmThread != null) {
            renderDmChatRoom(p, activeDmThread);
        } else if (activeRoom != null) {
            renderChatRoom(p, activeRoom);
        } else {
            renderHub(p, myUsername);
        }
    }

    // -------------------------------------------------------------------------
    // 0. Unique @Username Onboarding
    // -------------------------------------------------------------------------

    private void renderUsernameOnboarding(LinearLayout p) {
        LinearLayout card = a.card(p);
        card.setBackground(a.gradientRounded(0xff0f172a, 0xff1e293b, 24));
        card.addView(a.text("STEP 1 · UNIQUE HANDLE", 10, 0xffbceb78, true));
        a.spacer(card, 6);
        card.addView(a.text("Choose your @username", 22, Color.WHITE, true));
        a.spacer(card, 6);
        card.addView(a.text(
                "Your unique nickname is shown whenever you join a community, chat in groups, or let friends find you for private DMs.",
                13, 0xffcbd5e1, false));
        a.spacer(p, 12);

        LinearLayout form = a.card(p);
        EditText uInput = a.field("e.g. siddiq_aiml (3-24 chars: a-z, 0-9, _)");
        form.addView(uInput);
        a.spacer(form, 10);
        Button claim = a.button("Claim @username & Enter", ACCENT, Color.WHITE);
        claim.setOnClickListener(v -> {
            claim.setEnabled(false);
            CommunityClient.claimUsername(a, uInput.getText().toString(), (ok, msg) -> {
                claim.setEnabled(true);
                Toast.makeText(a, msg, Toast.LENGTH_LONG).show();
                if (ok) a.openWorkspace("Community");
            });
        });
        form.addView(claim);
    }

    // -------------------------------------------------------------------------
    // 1. Hub (Folder Tabs, Unread Badges, Last Message Previews, Saved Messages)
    // -------------------------------------------------------------------------

    private void renderHub(LinearLayout p, String myUsername) {
        CommunityClient.updateBioAndSeen(a, null);

        LinearLayout hero = a.card(p);
        hero.setBackground(a.gradientRounded(0xff0f172a, 0xff1e293b, 24));
        LinearLayout top = new LinearLayout(a);
        top.setGravity(Gravity.CENTER_VERTICAL);
        top.addView(a.text("SEMESTRA COMMUNITY", 10, 0xffbceb78, true), new LinearLayout.LayoutParams(0, -2, 1));
        TextView handlePill = a.pill("@" + myUsername + " · Bio", 0x2fbceb78, 0xffefffd8);
        handlePill.setOnClickListener(v -> showChangeUsernameDialog(myUsername));
        top.addView(handlePill);
        hero.addView(top);
        a.spacer(hero, 6);
        hero.addView(a.text("Chats, Channels & DMs", 22, Color.WHITE, true));
        a.spacer(hero, 4);
        hero.addView(a.text("Tap + below to create a group/channel, join by code, or find @users.", 12, 0xffcbd5e1, false));

        // 24h Study Stories Strip (WhatsApp Status / Instagram Stories)
        a.spacer(p, 10);
        CommunitySocialWidgets.renderStoriesStrip(a, p, this::showProfileCardDialog);

        // Telegram / WhatsApp / Instagram Folder Tabs
        a.spacer(p, 10);
        HorizontalScrollView tabScroll = new HorizontalScrollView(a);
        tabScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout tabRow = new LinearLayout(a);
        tabRow.setPadding(a.dp(4), a.dp(4), a.dp(4), a.dp(4));
        tabRow.setBackground(a.rounded(0xffe9edf6, 0xffe2e8f0, 16));
        String[] tabNames = {"All", "Campus", "Feed", "Channels", "Groups", "DMs", "Starred", "Saved", "Unread", "Discover"};
        for (String tName : tabNames) {
            boolean sel = tName.equals(activeTab);
            String label = tName;
            Button tb = a.button(label, sel ? Color.WHITE : Color.TRANSPARENT, sel ? INK : MUTED);
            tb.setTextSize(12);
            tb.setPadding(a.dp(14), 0, a.dp(14), 0);
            if (sel) {
                tb.setBackground(a.rounded(Color.WHITE, 0xffe2e8f0, 12));
                tb.setElevation(a.dp(2));
            }
            tb.setOnClickListener(v -> {
                activeTab = tName;
                a.openWorkspace("Community");
            });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, a.dp(38));
            lp.setMargins(0, 0, a.dp(4), 0);
            tabRow.addView(tb, lp);
        }
        tabScroll.addView(tabRow);
        p.addView(tabScroll);
        a.spacer(p, 12);

        if ("DMs".equals(activeTab)) {
            renderDmsTab(p);
            return;
        }
        if ("Saved".equals(activeTab)) {
            renderSavedMessagesTab(p);
            return;
        }
        if ("Feed".equals(activeTab)) {
            CommunitySocialWidgets.renderStudyFeedTab(a, p, this::showProfileCardDialog);
            return;
        }
        if ("Starred".equals(activeTab)) {
            CommunitySocialWidgets.renderStarredTab(a, p);
            return;
        }
        if ("Campus".equals(activeTab)) {
            CampusLifeScreen.render(a, p, this::showProfileCardDialog);
            return;
        }

        LinearLayout searchCard = a.card(p);
        EditText searchInput = a.field("Search communities, groups or codes…");
        searchInput.setSingleLine(true);
        searchCard.addView(searchInput);
        a.spacer(searchCard, 6);
        TextView statusLine = a.text("Loading…", 12, MUTED, false);
        searchCard.addView(statusLine);

        a.spacer(p, 12);
        LinearLayout listHost = new LinearLayout(a);
        listHost.setOrientation(LinearLayout.VERTICAL);
        p.addView(listHost);

        final JSONArray[] allRooms = {new JSONArray()};
        Runnable rebuild = () -> {
            listHost.removeAllViews();
            String q = searchInput.getText().toString().trim().toLowerCase(Locale.ROOT);
            boolean discoverOnly = "Discover".equals(activeTab);
            int shown = 0;
            for (int i = 0; i < allRooms[0].length(); i++) {
                JSONObject c = allRooms[0].optJSONObject(i);
                if (c == null) continue;
                boolean joined = c.optBoolean("_joined");
                boolean isBroadcast = c.optBoolean("is_broadcast");
                boolean isGroup = "group".equals(c.optString("kind"));
                int unread = c.optInt("_unread_count", 0);

                if (discoverOnly) {
                    if (joined || !c.optBoolean("is_public", true)) continue;
                } else {
                    if (!joined) continue;
                    if ("Channels".equals(activeTab) && !isBroadcast) continue;
                    if ("Groups".equals(activeTab) && (!isGroup || isBroadcast)) continue;
                    if ("Unread".equals(activeTab) && unread <= 0) continue;
                }

                String name = c.optString("name", "");
                String desc = c.optString("description", "");
                String code = c.optString("invite_code", "");
                if (!q.isEmpty() && !name.toLowerCase(Locale.ROOT).contains(q)
                        && !desc.toLowerCase(Locale.ROOT).contains(q)
                        && !code.toLowerCase(Locale.ROOT).contains(q)) continue;
                shown++;
                renderCommunityRow(listHost, c, joined);
            }
            if (shown == 0) {
                LinearLayout empty = a.card(listHost);
                empty.addView(a.text(discoverOnly
                        ? "No other public communities to discover right now. Tap + Create to start one!"
                        : "Unread".equals(activeTab)
                        ? "All caught up! No unread messages."
                        : "No chats in this folder yet. Check Discover or tap Join Code/Link (try VTUHUB25)!", 13, MUTED, false));
            }
        };

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) { rebuild.run(); }
            @Override public void afterTextChanged(Editable s) { }
        });

        CommunityClient.listCommunities(a, (ok, msg, items) -> {
            if (a.isFinishing() || a.isDestroyed()) return;
            allRooms[0] = items;
            statusLine.setText(ok ? items.length() + " communities, channels & groups" : msg);
            rebuild.run();
        });
    }

    // -------------------------------------------------------------------------
    // 1b. Saved Messages (Personal Bookmark Chat)
    // -------------------------------------------------------------------------

    private void renderSavedMessagesTab(LinearLayout p) {
        LinearLayout card = a.card(p);
        card.addView(a.text("🔖 Saved Messages", 17, INK, true));
        a.spacer(card, 4);
        card.addView(a.text("Your private cloud space for notes, forwarded messages, and PDFs.", 12, MUTED, false));
        a.spacer(card, 8);
        LinearLayout row = new LinearLayout(a);
        EditText noteIn = a.field("Save a quick note or reminder…");
        row.addView(noteIn, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(new View(a), new LinearLayout.LayoutParams(a.dp(6), 1));
        Button saveBtn = a.button("Save", ACCENT, Color.WHITE);
        saveBtn.setTextSize(12);
        row.addView(saveBtn, new LinearLayout.LayoutParams(-2, a.dp(42)));
        card.addView(row);

        a.spacer(p, 10);
        LinearLayout listHost = new LinearLayout(a);
        listHost.setOrientation(LinearLayout.VERTICAL);
        listHost.addView(a.text("Loading saved messages…", 12, MUTED, false));
        p.addView(listHost);

        Runnable loadSaved = () -> CommunityClient.fetchSavedMessages(a, (ok, msg, items) -> {
            if (a.isFinishing() || a.isDestroyed()) return;
            listHost.removeAllViews();
            if (!ok) { listHost.addView(a.text(msg, 12, 0xffb91c1c, false)); return; }
            if (items.length() == 0) {
                LinearLayout empty = a.card(listHost);
                empty.addView(a.text("Nothing saved yet. Tap any chat message and pick \"Save to Saved Messages\"!", 13, MUTED, false));
                return;
            }
            for (int i = 0; i < items.length(); i++) {
                JSONObject s = items.optJSONObject(i);
                if (s == null) continue;
                LinearLayout item = a.card(listHost);
                String src = s.optString("source_label", "");
                if (!src.isEmpty()) {
                    item.addView(a.text("From: " + src, 10, ACCENT, true));
                    a.spacer(item, 3);
                }
                String body = s.optString("body", "");
                if (!body.isEmpty()) item.addView(a.text(body, 14, INK, false));
                String docId = s.optString("attachment_doc_id", "");
                String docTitle = s.optString("attachment_title", "Attached PDF");
                if (!docId.isEmpty()) {
                    a.spacer(item, 6);
                    Button openPdf = a.button("📄 Open " + docTitle, SOFT, ACCENT);
                    openPdf.setTextSize(12);
                    openPdf.setOnClickListener(v -> a.openCloudDocumentById(docId, docTitle, "Saved Messages"));
                    item.addView(openPdf);
                }
                a.spacer(item, 6);
                LinearLayout foot = new LinearLayout(a);
                foot.setGravity(Gravity.CENTER_VERTICAL);
                foot.addView(a.text(formatShortTime(s.optString("created_at")), 10, MUTED, false),
                        new LinearLayout.LayoutParams(0, -2, 1));
                Button del = a.button("Delete", 0xffffebee, 0xffb91c1c);
                del.setTextSize(10);
                del.setOnClickListener(v -> CommunityClient.deleteSavedMessage(a, s.optString("id"), (dOk, dMsg) -> {
                    Toast.makeText(a, dMsg, Toast.LENGTH_SHORT).show();
                    if (dOk) a.openWorkspace("Community");
                }));
                foot.addView(del, new LinearLayout.LayoutParams(-2, a.dp(30)));
                item.addView(foot);
                a.spacer(listHost, 8);
            }
        });

        saveBtn.setOnClickListener(v -> {
            String txt = noteIn.getText().toString().trim();
            if (txt.isEmpty()) return;
            saveBtn.setEnabled(false);
            CommunityClient.saveToSavedMessages(a, txt, "", "", "Self note", (ok, msg) -> {
                saveBtn.setEnabled(true);
                if (ok) {
                    noteIn.setText("");
                    loadSaved.run();
                } else Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
            });
        });

        loadSaved.run();
    }

    // -------------------------------------------------------------------------
    // 2. Direct DMs Tab
    // -------------------------------------------------------------------------

    private void renderDmsTab(LinearLayout p) {
        LinearLayout searchCard = a.card(p);
        searchCard.addView(a.text("Find classmates by @username", 16, INK, true));
        a.spacer(searchCard, 6);
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER_VERTICAL);
        EditText uSearch = a.field("Search @username…");
        row.addView(uSearch, new LinearLayout.LayoutParams(0, -2, 1));
        row.addView(new View(a), new LinearLayout.LayoutParams(a.dp(8), 1));
        Button findBtn = a.button("Search", ACCENT, Color.WHITE);
        findBtn.setTextSize(12);
        row.addView(findBtn, new LinearLayout.LayoutParams(-2, a.dp(42)));
        searchCard.addView(row);

        LinearLayout searchResults = new LinearLayout(a);
        searchResults.setOrientation(LinearLayout.VERTICAL);
        searchCard.addView(searchResults);

        findBtn.setOnClickListener(v -> {
            String q = uSearch.getText().toString().trim();
            if (q.isEmpty()) { Toast.makeText(a, "Enter a @username to search", Toast.LENGTH_SHORT).show(); return; }
            findBtn.setEnabled(false);
            CommunityClient.searchUsers(a, q, (ok, msg, users) -> {
                findBtn.setEnabled(true);
                searchResults.removeAllViews();
                if (!ok) {
                    a.spacer(searchResults, 8);
                    searchResults.addView(a.text(msg, 12, 0xffb91c1c, false));
                    return;
                }
                if (users.length() == 0) {
                    a.spacer(searchResults, 8);
                    searchResults.addView(a.text("No user found matching @" + q.replace("@", ""), 12, MUTED, false));
                    return;
                }
                for (int i = 0; i < users.length(); i++) {
                    JSONObject u = users.optJSONObject(i);
                    if (u == null) continue;
                    String targetId = u.optString("id");
                    String uname = u.optString("username");
                    String full = u.optString("full_name", "");
                    String col = u.optString("college", "");
                    a.spacer(searchResults, 8);
                    LinearLayout uRow = new LinearLayout(a);
                    uRow.setGravity(Gravity.CENTER_VERTICAL);
                    uRow.setPadding(a.dp(10), a.dp(8), a.dp(10), a.dp(8));
                    uRow.setBackground(a.rounded(SOFT, 0xffc7d2fe, 12));
                    LinearLayout info = new LinearLayout(a);
                    info.setOrientation(LinearLayout.VERTICAL);
                    info.addView(a.text("@" + uname, 14, INK, true));
                    if (!full.isEmpty() || !col.isEmpty()) {
                        info.addView(a.text((full.isEmpty() ? "" : full) + (col.isEmpty() ? "" : " · " + col), 11, MUTED, false));
                    }
                    info.setOnClickListener(iv -> showProfileCardDialog(targetId, "@" + uname));
                    uRow.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
                    Button reqBtn = a.button("Request Chat", ACCENT, Color.WHITE);
                    reqBtn.setTextSize(11);
                    reqBtn.setOnClickListener(rv -> {
                        reqBtn.setEnabled(false);
                        CommunityClient.sendDmRequest(a, targetId, uname, (sOk, sMsg) -> {
                            Toast.makeText(a, sMsg, Toast.LENGTH_LONG).show();
                            if (sOk) a.openWorkspace("Community");
                            else reqBtn.setEnabled(true);
                        });
                    });
                    uRow.addView(reqBtn, new LinearLayout.LayoutParams(-2, a.dp(34)));
                    searchResults.addView(uRow);
                }
            });
        });

        a.spacer(p, 12);
        LinearLayout dmHost = new LinearLayout(a);
        dmHost.setOrientation(LinearLayout.VERTICAL);
        dmHost.addView(a.text("Loading private chats & requests…", 12, MUTED, false));
        p.addView(dmHost);

        String myUid = SupabaseClient.userId(a);
        CommunityClient.listDmThreads(a, (ok, msg, items) -> {
            if (a.isFinishing() || a.isDestroyed()) return;
            dmHost.removeAllViews();
            if (!ok) {
                dmHost.addView(a.text(msg, 12, 0xffb91c1c, false));
                return;
            }
            List<JSONObject> incoming = new ArrayList<>();
            List<JSONObject> outgoing = new ArrayList<>();
            List<JSONObject> accepted = new ArrayList<>();
            for (int i = 0; i < items.length(); i++) {
                JSONObject r = items.optJSONObject(i);
                if (r == null) continue;
                String st = r.optString("status");
                if ("accepted".equals(st)) accepted.add(r);
                else if ("pending".equals(st)) {
                    if (myUid.equals(r.optString("recipient_id"))) incoming.add(r);
                    else outgoing.add(r);
                }
            }

            if (!incoming.isEmpty()) {
                dmHost.addView(a.text("CHAT REQUESTS (" + incoming.size() + ")", 11, 0xffb45309, true));
                a.spacer(dmHost, 6);
                for (JSONObject r : incoming) {
                    LinearLayout card = a.card(dmHost);
                    String fromUser = r.optString("requester_username", "user");
                    card.addView(a.text("@" + fromUser + " wants to chat privately", 14, INK, true));
                    a.spacer(card, 8);
                    LinearLayout btns = new LinearLayout(a);
                    Button acc = a.button("✓ Accept", 0xff16a34a, Color.WHITE);
                    acc.setTextSize(12);
                    acc.setOnClickListener(v -> CommunityClient.respondDmRequest(a, r.optString("id"), true, (aOk, aMsg) -> {
                        Toast.makeText(a, aMsg, Toast.LENGTH_SHORT).show();
                        a.openWorkspace("Community");
                    }));
                    btns.addView(acc, new LinearLayout.LayoutParams(0, a.dp(38), 1));
                    btns.addView(new View(a), new LinearLayout.LayoutParams(a.dp(8), 1));
                    Button dec = a.button("✕ Decline", 0xffffebee, 0xffb91c1c);
                    dec.setTextSize(12);
                    dec.setOnClickListener(v -> CommunityClient.respondDmRequest(a, r.optString("id"), false, (dOk, dMsg) -> {
                        Toast.makeText(a, dMsg, Toast.LENGTH_SHORT).show();
                        a.openWorkspace("Community");
                    }));
                    btns.addView(dec, new LinearLayout.LayoutParams(0, a.dp(38), 1));
                    card.addView(btns);
                    a.spacer(dmHost, 8);
                }
            }

            if (!accepted.isEmpty()) {
                dmHost.addView(a.text("PRIVATE CHATS (" + accepted.size() + ")", 11, MUTED, true));
                a.spacer(dmHost, 6);
                for (JSONObject r : accepted) {
                    boolean iAmReq = myUid.equals(r.optString("requester_id"));
                    String peer = iAmReq ? r.optString("recipient_username") : r.optString("requester_username");
                    String peerId = iAmReq ? r.optString("recipient_id") : r.optString("requester_id");
                    LinearLayout card = a.card(dmHost);
                    LinearLayout cRow = new LinearLayout(a);
                    cRow.setGravity(Gravity.CENTER_VERTICAL);
                    TextView peerTv = a.text("@" + peer, 15, INK, true);
                    peerTv.setOnClickListener(pv -> showProfileCardDialog(peerId, "@" + peer));
                    cRow.addView(peerTv, new LinearLayout.LayoutParams(0, -2, 1));
                    Button open = a.button("Chat  ›", ACCENT, Color.WHITE);
                    open.setTextSize(12);
                    open.setOnClickListener(v -> {
                        activeRoom = null;
                        activeDmThread = r;
                        a.openWorkspace("Community");
                    });
                    cRow.addView(open, new LinearLayout.LayoutParams(-2, a.dp(36)));
                    card.addView(cRow);
                    a.spacer(dmHost, 8);
                }
            }

            if (!outgoing.isEmpty()) {
                dmHost.addView(a.text("SENT REQUESTS (" + outgoing.size() + ")", 11, MUTED, true));
                a.spacer(dmHost, 6);
                for (JSONObject r : outgoing) {
                    LinearLayout card = a.card(dmHost);
                    card.addView(a.text("Waiting for @" + r.optString("recipient_username") + " to accept", 13, MUTED, false));
                    a.spacer(dmHost, 6);
                }
            }

            if (incoming.isEmpty() && accepted.isEmpty() && outgoing.isEmpty()) {
                LinearLayout empty = a.card(dmHost);
                empty.addView(a.text("No private chats yet. Search a classmate's @username above to send a chat request!", 13, MUTED, false));
            }
        });
    }

    private void renderCommunityRow(LinearLayout parent, JSONObject c, boolean joined) {
        LinearLayout card = a.card(parent);
        LinearLayout head = new LinearLayout(a);
        head.setGravity(Gravity.CENTER_VERTICAL);
        String name = c.optString("name", "Community");
        boolean isBroadcast = c.optBoolean("is_broadcast");
        boolean isGroup = "group".equals(c.optString("kind"));
        boolean isMuted = c.optBoolean("_muted");
        int unread = c.optInt("_unread_count", 0);

        head.addView(a.text((isMuted ? "🔕 " : "") + name, 16, INK, true), new LinearLayout.LayoutParams(0, -2, 1));
        if (unread > 0) {
            TextView badge = a.pill(String.valueOf(unread), 0xff16a34a, Color.WHITE);
            head.addView(badge);
            head.addView(new View(a), new LinearLayout.LayoutParams(a.dp(6), 1));
        }
        String badgeLabel = isBroadcast ? "📢 CHANNEL" : (isGroup ? "GROUP" : "COMMUNITY");
        int badgeBg = isBroadcast ? 0xfffef3c7 : (isGroup ? 0xffe0f2fe : SOFT);
        int badgeFg = isBroadcast ? 0xffb45309 : (isGroup ? 0xff0369a1 : ACCENT);
        head.addView(a.pill(badgeLabel, badgeBg, badgeFg));
        card.addView(head);

        String lastMsg = c.optString("_last_msg", "").trim();
        String desc = c.optString("description", "").trim();
        if (!lastMsg.isEmpty()) {
            a.spacer(card, 4);
            card.addView(a.text(lastMsg, 12, INK, false));
        } else if (!desc.isEmpty()) {
            a.spacer(card, 4);
            card.addView(a.text(desc, 12, MUTED, false));
        }
        a.spacer(card, 6);
        int members = c.optInt("_member_count", 0);
        String code = c.optString("invite_code", "");
        String meta = (members > 0 ? members + (members == 1 ? " member" : " members") + " · " : "")
                + "Code: " + code + (c.optBoolean("is_public", true) ? " · Public" : " · Private");
        card.addView(a.text(meta, 11, MUTED, false));

        a.spacer(card, 10);
        if (joined) {
            Button open = a.button("Open Chat  ›", ACCENT, Color.WHITE);
            open.setTextSize(13);
            open.setOnClickListener(v -> {
                activeDmThread = null;
                activeRoom = c;
                a.openWorkspace("Community");
            });
            card.addView(open);
        } else {
            Button join = a.button("Join as @" + CommunityClient.cachedUsername(a), 0xff16a34a, Color.WHITE);
            join.setTextSize(13);
            join.setOnClickListener(v -> {
                join.setEnabled(false);
                CommunityClient.joinPublic(a, c.optString("id"), (ok, msg) -> {
                    Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
                    if (ok) {
                        try { c.put("_joined", true); } catch (Exception ignored) { }
                        activeDmThread = null;
                        activeRoom = c;
                    }
                    a.openWorkspace("Community");
                });
            });
            card.addView(join);
        }
        a.spacer(parent, 10);
    }

    // -------------------------------------------------------------------------
    // 3. Live Community / Channel / Group Chat Room
    // -------------------------------------------------------------------------

    private void renderChatRoom(LinearLayout p, JSONObject room) {
        String roomId = room.optString("id");
        String roomName = room.optString("name", "Chat");
        String inviteCode = room.optString("invite_code", "");
        String myRole = room.optString("_my_role", "member");
        boolean isRoomAdmin = "owner".equals(myRole) || "admin".equals(myRole);
        boolean isCommunity = !"group".equals(room.optString("kind"));
        boolean isBroadcast = room.optBoolean("is_broadcast");
        int slowModeSecs = room.optInt("slow_mode_seconds", 0);
        String baseSubtitle = (isBroadcast ? "📢 Channel · " : "")
                + room.optInt("_member_count", 1) + " members"
                + (slowModeSecs > 0 ? " · ⏱ " + slowModeSecs + "s" : "")
                + " · " + inviteCode;

        LinearLayout topCard = a.card(p);
        topCard.setBackground(a.gradientRounded(0xff0f172a, 0xff1e293b, 20));
        LinearLayout bar = new LinearLayout(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        Button back = a.button("←", 0x28ffffff, Color.WHITE);
        back.setPadding(0, 0, 0, 0);
        back.setOnClickListener(v -> {
            stopPolling();
            activeRoom = null;
            a.openWorkspace("Community");
        });
        bar.addView(back, new LinearLayout.LayoutParams(a.dp(38), a.dp(38)));
        bar.addView(new View(a), new LinearLayout.LayoutParams(a.dp(10), 1));

        LinearLayout titleCol = new LinearLayout(a);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        titleCol.addView(a.text(roomName, 17, Color.WHITE, true));
        TextView subTitleTv = a.text(baseSubtitle, 11, 0xffbceb78, false);
        titleCol.addView(subTitleTv);
        bar.addView(titleCol, new LinearLayout.LayoutParams(0, -2, 1));

        Button membersBtn = a.button("Members", 0x28ffffff, Color.WHITE);
        membersBtn.setTextSize(11);
        membersBtn.setPadding(a.dp(8), 0, a.dp(8), 0);
        membersBtn.setOnClickListener(v -> showMembersDialog(roomId, roomName));
        bar.addView(membersBtn, new LinearLayout.LayoutParams(-2, a.dp(34)));
        bar.addView(new View(a), new LinearLayout.LayoutParams(a.dp(6), 1));

        Button shareBtn = a.button("Invite", 0xffbceb78, 0xff0f172a);
        shareBtn.setTextSize(11);
        shareBtn.setPadding(a.dp(10), 0, a.dp(10), 0);
        shareBtn.setOnClickListener(v -> showShareInviteDialog(roomName, inviteCode));
        bar.addView(shareBtn, new LinearLayout.LayoutParams(-2, a.dp(34)));
        topCard.addView(bar);

        // Room tools row (scrollable so nothing clips)
        a.spacer(topCard, 8);
        HorizontalScrollView toolsScroll = new HorizontalScrollView(a);
        toolsScroll.setHorizontalScrollBarEnabled(false);
        LinearLayout subActions = new LinearLayout(a);
        subActions.setGravity(Gravity.CENTER_VERTICAL);
        Button searchToggle = a.button("🔍 Search", 0x28ffffff, Color.WHITE);
        searchToggle.setTextSize(11);
        searchToggle.setPadding(a.dp(12), 0, a.dp(12), 0);
        subActions.addView(searchToggle, new LinearLayout.LayoutParams(-2, a.dp(34)));
        subActions.addView(new View(a), new LinearLayout.LayoutParams(a.dp(6), 1));

        Button filesToggle = a.button("📁 Files", 0x28ffffff, Color.WHITE);
        filesToggle.setTextSize(11);
        filesToggle.setPadding(a.dp(12), 0, a.dp(12), 0);
        subActions.addView(filesToggle, new LinearLayout.LayoutParams(-2, a.dp(34)));
        subActions.addView(new View(a), new LinearLayout.LayoutParams(a.dp(6), 1));

        Button settingsBtn = a.button("⚙️ Settings", 0x28ffffff, Color.WHITE);
        settingsBtn.setTextSize(11);
        settingsBtn.setPadding(a.dp(12), 0, a.dp(12), 0);
        settingsBtn.setOnClickListener(v -> showRoomSettingsDialog(room, isRoomAdmin));
        subActions.addView(settingsBtn, new LinearLayout.LayoutParams(-2, a.dp(34)));
        subActions.addView(new View(a), new LinearLayout.LayoutParams(a.dp(6), 1));

        if (isCommunity) {
            Button newGroup = a.button("+ Group", 0x28ffffff, Color.WHITE);
            newGroup.setTextSize(11);
            newGroup.setPadding(a.dp(12), 0, a.dp(12), 0);
            newGroup.setOnClickListener(v -> showCreateDialog(roomId));
            subActions.addView(newGroup, new LinearLayout.LayoutParams(-2, a.dp(34)));
            subActions.addView(new View(a), new LinearLayout.LayoutParams(a.dp(6), 1));
        }

        Button leaveBtn = a.button("Leave", 0x33ef4444, 0xfffecaca);
        leaveBtn.setTextSize(11);
        leaveBtn.setPadding(a.dp(12), 0, a.dp(12), 0);
        leaveBtn.setOnClickListener(v -> new AlertDialog.Builder(a)
                .setTitle("Leave \"" + roomName + "\"?")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Leave", (d, w) -> CommunityClient.leaveCommunity(a, roomId, (ok, msg) -> {
                    Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
                    stopPolling();
                    activeRoom = null;
                    a.openWorkspace("Community");
                })).show());
        subActions.addView(leaveBtn, new LinearLayout.LayoutParams(-2, a.dp(34)));
        toolsScroll.addView(subActions);
        topCard.addView(toolsScroll);

        // Collapsible Search Bar
        LinearLayout searchBox = a.card(p);
        searchBox.setVisibility(View.GONE);
        EditText roomSearchIn = a.field("Search messages in " + roomName + "…");
        searchBox.addView(roomSearchIn);

        final boolean[] filesOnly = {false};
        final String[] searchQuery = {""};

        // Sub-groups strip
        LinearLayout subGroupHost = new LinearLayout(a);
        subGroupHost.setOrientation(LinearLayout.VERTICAL);
        p.addView(subGroupHost);
        if (isCommunity) {
            CommunityClient.listCommunities(a, (ok, msg, all) -> {
                if (!ok || a.isFinishing() || a.isDestroyed()) return;
                List<JSONObject> kids = new ArrayList<>();
                for (int i = 0; i < all.length(); i++) {
                    JSONObject item = all.optJSONObject(i);
                    if (item != null && roomId.equals(item.optString("parent_id"))) kids.add(item);
                }
                if (!kids.isEmpty()) {
                    subGroupHost.removeAllViews();
                    a.spacer(subGroupHost, 8);
                    HorizontalScrollView hs = new HorizontalScrollView(a);
                    hs.setHorizontalScrollBarEnabled(false);
                    LinearLayout row = new LinearLayout(a);
                    for (JSONObject k : kids) {
                        Button gBtn = a.button("# " + k.optString("name"), SOFT, ACCENT);
                        gBtn.setTextSize(11);
                        gBtn.setPadding(a.dp(12), a.dp(4), a.dp(12), a.dp(4));
                        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-2, a.dp(34));
                        lp.setMargins(0, 0, a.dp(6), 0);
                        gBtn.setOnClickListener(v -> {
                            stopPolling();
                            activeRoom = k;
                            a.openWorkspace("Community");
                        });
                        row.addView(gBtn, lp);
                    }
                    hs.addView(row);
                    subGroupHost.addView(hs);
                }
            });
        }

        String rulesText = room.optString("rules_text", "").trim();
        int disappearHrs = room.optInt("disappear_hours", 0);
        if (!rulesText.isEmpty() || disappearHrs > 0) {
            a.spacer(p, 6);
            LinearLayout infoBanner = a.card(p);
            if (disappearHrs > 0) {
                infoBanner.addView(a.text("⏳ Disappearing messages: " + (disappearHrs >= 168 ? "7 days" : disappearHrs + "h"),
                        11, ACCENT, true));
            }
            if (!rulesText.isEmpty()) {
                infoBanner.addView(a.text("📜 Rules: " + rulesText, 12, MUTED, false));
            }
        }

        a.spacer(p, 8);
        LinearLayout pinBanner = new LinearLayout(a);
        pinBanner.setOrientation(LinearLayout.VERTICAL);
        pinBanner.setBackground(a.rounded(0xfffef3c7, 0xfffde68a, 12));
        pinBanner.setPadding(a.dp(12), a.dp(8), a.dp(12), a.dp(8));
        pinBanner.setVisibility(View.GONE);
        TextView pinText = a.text("", 12, 0xff92400e, false);
        pinBanner.addView(a.text("PINNED MESSAGE", 10, 0xffb45309, true));
        pinBanner.addView(pinText);
        p.addView(pinBanner);

        a.spacer(p, 8);
        LinearLayout feed = new LinearLayout(a);
        feed.setOrientation(LinearLayout.VERTICAL);
        feed.setPadding(a.dp(10), a.dp(12), a.dp(10), a.dp(12));
        feed.setBackground(a.rounded(0xffeef2f7, 0xffcbd5e1, 20));
        p.addView(feed, new LinearLayout.LayoutParams(-1, -2));

        final String[] replyId = {""};
        final String[] replyPreview = {""};
        LinearLayout replyBar = new LinearLayout(a);
        replyBar.setGravity(Gravity.CENTER_VERTICAL);
        replyBar.setBackground(a.rounded(SOFT, 0xffc7d2fe, 10));
        replyBar.setPadding(a.dp(10), a.dp(6), a.dp(10), a.dp(6));
        replyBar.setVisibility(View.GONE);
        TextView replyLabel = a.text("", 11, ACCENT, false);
        replyBar.addView(replyLabel, new LinearLayout.LayoutParams(0, -2, 1));
        Button clearReply = a.button("✕", Color.TRANSPARENT, MUTED);
        clearReply.setOnClickListener(v -> {
            replyId[0] = "";
            replyPreview[0] = "";
            replyBar.setVisibility(View.GONE);
        });
        replyBar.addView(clearReply, new LinearLayout.LayoutParams(a.dp(32), a.dp(28)));
        a.spacer(p, 8);
        p.addView(replyBar);

        a.spacer(p, 6);
        final EditText[] msgInputRef = {null};
        final Button[] sendBtnRef = {null};
        if (isBroadcast && !isRoomAdmin) {
            LinearLayout ro = a.card(p);
            ro.addView(a.text("📢 Broadcast channel — only admins can post updates here.", 12, MUTED, true));
        } else {
            LinearLayout composerWrap = a.card(p);
            composerWrap.setPadding(a.dp(10), a.dp(8), a.dp(10), a.dp(8));

            LinearLayout quickTools = new LinearLayout(a);
            quickTools.setGravity(Gravity.CENTER_VERTICAL);
            Button pollBtn = a.button("📊 Poll / Quiz", SOFT, ACCENT);
            pollBtn.setTextSize(11);
            pollBtn.setPadding(a.dp(10), 0, a.dp(10), 0);
            quickTools.addView(pollBtn, new LinearLayout.LayoutParams(-2, a.dp(30)));
            quickTools.addView(new View(a), new LinearLayout.LayoutParams(a.dp(6), 1));

            Button mentionBtn = a.button("@ Mention", SOFT, ACCENT);
            mentionBtn.setTextSize(11);
            mentionBtn.setPadding(a.dp(10), 0, a.dp(10), 0);
            quickTools.addView(mentionBtn, new LinearLayout.LayoutParams(-2, a.dp(30)));
            composerWrap.addView(quickTools);
            a.spacer(composerWrap, 6);

            LinearLayout composer = new LinearLayout(a);
            composer.setOrientation(LinearLayout.HORIZONTAL);
            composer.setGravity(Gravity.CENTER_VERTICAL);

            Button attachBtn = a.button("+", SOFT, ACCENT);
            attachBtn.setTextSize(16);
            attachBtn.setPadding(0, 0, 0, 0);
            composer.addView(attachBtn, new LinearLayout.LayoutParams(a.dp(38), a.dp(42)));
            composer.addView(new View(a), new LinearLayout.LayoutParams(a.dp(6), 1));

            EditText msgInput = a.field("Message @" + CommunityClient.cachedUsername(a) + "…");
            msgInput.setMinWidth(0);
            msgInputRef[0] = msgInput;
            composer.addView(msgInput, new LinearLayout.LayoutParams(0, -2, 1));
            composer.addView(new View(a), new LinearLayout.LayoutParams(a.dp(6), 1));

            Button micBtn = CommunitySocialWidgets.createVoiceRecordButton(a, (audioFile, durSec) -> {
                Toast.makeText(a, "Sending voice note (" + durSec + "s)…", Toast.LENGTH_SHORT).show();
                ChatMediaClient.uploadVoiceNote(a, audioFile, (ok, msg, url) -> {
                    if (!ok) { Toast.makeText(a, msg, Toast.LENGTH_SHORT).show(); return; }
                    CommunityClient.sendMessageMedia(a, roomId, "", url, "voice", durSec,
                            room.optInt("disappear_hours", 0), (sOk, sMsg, item) -> {
                                if (!sOk) Toast.makeText(a, sMsg, Toast.LENGTH_SHORT).show();
                            });
                });
            });
            composer.addView(micBtn, new LinearLayout.LayoutParams(a.dp(38), a.dp(42)));
            composer.addView(new View(a), new LinearLayout.LayoutParams(a.dp(6), 1));

            Button sendBtn = a.button("Send", ACCENT, Color.WHITE);
            sendBtn.setTextSize(12);
            sendBtn.setPadding(a.dp(12), 0, a.dp(12), 0);
            sendBtnRef[0] = sendBtn;
            composer.addView(sendBtn, new LinearLayout.LayoutParams(-2, a.dp(42)));
            composerWrap.addView(composer);

            attachBtn.setOnClickListener(v -> CommunitySocialWidgets.showAttachChooser(a,
                    () -> a.launchTigrisPdfPicker((uri, fileName) -> {
                        AlertDialog prog = new AlertDialog.Builder(a)
                                .setTitle("Uploading PDF to chat…")
                                .setMessage("Preparing " + fileName)
                                .setCancelable(false).show();
                        DocumentStorageClient.uploadPdf(a, uri, fileName, fileName, "Shared in " + roomName,
                                "Community", false, new DocumentStorageClient.UploadListener() {
                                    @Override public void onProgress(int percent, String stage) {
                                        if (prog.isShowing()) prog.setMessage(percent + "% · " + stage);
                                    }
                                    @Override public void onComplete(boolean ok, String message, JSONObject doc) {
                                        if (prog.isShowing()) prog.dismiss();
                                        if (!ok || doc == null) {
                                            Toast.makeText(a, message, Toast.LENGTH_LONG).show();
                                            return;
                                        }
                                        String docId = doc.optString("id");
                                        String title = doc.optString("title", fileName);
                                        CommunityClient.sendMessageRich(a, roomId, "📄 Shared a PDF: " + title,
                                                replyId[0], replyPreview[0], docId, title, null, "", (sOk, sMsg, item) -> {
                                                    if (!sOk) Toast.makeText(a, sMsg, Toast.LENGTH_SHORT).show();
                                                });
                                    }
                                });
                    }),
                    () -> a.launchChatImagePicker((uri, name) -> {
                        Toast.makeText(a, "Uploading photo…", Toast.LENGTH_SHORT).show();
                        ChatMediaClient.uploadImage(a, uri, (ok, msg, url) -> {
                            if (!ok) { Toast.makeText(a, msg, Toast.LENGTH_SHORT).show(); return; }
                            CommunityClient.sendMessageMedia(a, roomId, "", url, "image", 0,
                                    room.optInt("disappear_hours", 0), (sOk, sMsg, item) -> {
                                        if (!sOk) Toast.makeText(a, sMsg, Toast.LENGTH_SHORT).show();
                                    });
                        });
                    }),
                    () -> a.launchChatImagePicker((uri, name) -> {
                        Toast.makeText(a, "Uploading view-once photo…", Toast.LENGTH_SHORT).show();
                        ChatMediaClient.uploadImage(a, uri, (ok, msg, url) -> {
                            if (!ok) { Toast.makeText(a, msg, Toast.LENGTH_SHORT).show(); return; }
                            CommunityClient.sendMessageMedia(a, roomId, "", url, "view_once", 0,
                                    room.optInt("disappear_hours", 0), (sOk, sMsg, item) -> {
                                        if (!sOk) Toast.makeText(a, sMsg, Toast.LENGTH_SHORT).show();
                                    });
                        });
                    })));

            pollBtn.setOnClickListener(v -> showCreatePollDialog(roomId));
            mentionBtn.setOnClickListener(v -> CommunityClient.fetchMembers(a, roomId, (mOk, mMsg, members) -> {
                if (!mOk || members == null || members.length() == 0) {
                    Toast.makeText(a, "No members loaded yet", Toast.LENGTH_SHORT).show();
                    return;
                }
                List<String> names = new ArrayList<>();
                for (int i = 0; i < members.length(); i++) {
                    JSONObject mm = members.optJSONObject(i);
                    if (mm != null && !mm.optString("username").isEmpty()) {
                        names.add("@" + mm.optString("username"));
                    }
                }
                if (names.isEmpty()) return;
                new AlertDialog.Builder(a)
                        .setTitle("Mention member")
                        .setItems(names.toArray(new String[0]), (d, which) -> {
                            String cur = msgInput.getText().toString();
                            String add = (cur.isEmpty() || cur.endsWith(" ") ? "" : " ") + names.get(which) + " ";
                            msgInput.append(add);
                        }).show();
            }));
        }

        String myUid = SupabaseClient.userId(a);
        final JSONArray[] latestItems = {new JSONArray()};
        final String[] lastSig = {""};
        final long[] lastSentAt = {0};

        Runnable[] renderFeedRef = {null};
        Runnable[] loadRef = {null};

        renderFeedRef[0] = () -> {
            feed.removeAllViews();
            String q = searchQuery[0].toLowerCase(Locale.ROOT);
            String latestPin = "";
            int count = 0;
            for (int i = 0; i < latestItems[0].length(); i++) {
                JSONObject m = latestItems[0].optJSONObject(i);
                if (m == null || CommunitySocialWidgets.isMessageExpired(m)) continue;
                if (m.optBoolean("is_pinned")) latestPin = m.optString("sender_name") + ": " + m.optString("body");
                if (filesOnly[0] && m.optString("attachment_doc_id", "").isEmpty()) continue;
                if (!q.isEmpty() && !m.optString("body", "").toLowerCase(Locale.ROOT).contains(q)
                        && !m.optString("attachment_title", "").toLowerCase(Locale.ROOT).contains(q)) continue;
                count++;
                renderBubble(feed, m, myUid, isRoomAdmin, (id, preview) -> {
                    replyId[0] = id;
                    replyPreview[0] = preview;
                    replyLabel.setText("Replying to: " + preview);
                    replyBar.setVisibility(View.VISIBLE);
                }, () -> {
                    lastSig[0] = "";
                    if (loadRef[0] != null) loadRef[0].run();
                });
            }
            if (!latestPin.isEmpty()) {
                pinText.setText(latestPin);
                pinBanner.setVisibility(View.VISIBLE);
            } else {
                pinBanner.setVisibility(View.GONE);
            }
            if (count == 0) {
                LinearLayout empty = a.card(feed);
                empty.addView(a.text(filesOnly[0] ? "No PDFs shared in this room yet."
                        : (!q.isEmpty() ? "No messages match \"" + q + "\"."
                        : "No messages yet. Say hello to start the conversation!"), 13, MUTED, false));
            }
        };

        loadRef[0] = () -> CommunityClient.fetchMessages(a, roomId, (ok, msg, items) -> {
            if (!ok || a.isFinishing() || a.isDestroyed() || activeRoom == null || !roomId.equals(activeRoom.optString("id"))) return;
            CommunityClient.markCommunityRead(a, roomId);
            String sig = items.length() + ":" + items.toString().hashCode();
            if (sig.equals(lastSig[0])) return;
            lastSig[0] = sig;
            latestItems[0] = items;
            renderFeedRef[0].run();
        });

        searchToggle.setOnClickListener(v -> {
            boolean show = searchBox.getVisibility() != View.VISIBLE;
            searchBox.setVisibility(show ? View.VISIBLE : View.GONE);
            if (!show) {
                roomSearchIn.setText("");
                searchQuery[0] = "";
                renderFeedRef[0].run();
            }
        });
        roomSearchIn.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {
                searchQuery[0] = s.toString().trim();
                renderFeedRef[0].run();
            }
            @Override public void afterTextChanged(Editable s) { }
        });
        filesToggle.setOnClickListener(v -> {
            filesOnly[0] = !filesOnly[0];
            filesToggle.setText(filesOnly[0] ? "💬 All" : "📁 Files");
            renderFeedRef[0].run();
        });

        if (sendBtnRef[0] != null && msgInputRef[0] != null) {
            final long[] lastTypingBroadcast = {0};
            msgInputRef[0].addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
                @Override public void onTextChanged(CharSequence s, int st, int b, int c) {
                    long now = System.currentTimeMillis();
                    if (s.length() > 0 && activeRealtime != null && now - lastTypingBroadcast[0] > 2000) {
                        lastTypingBroadcast[0] = now;
                        activeRealtime.sendTyping(CommunityClient.cachedUsername(a));
                    }
                }
                @Override public void afterTextChanged(Editable s) { }
            });

            sendBtnRef[0].setOnClickListener(v -> {
                String txt = msgInputRef[0].getText().toString().trim();
                if (txt.isEmpty()) return;
                if (slowModeSecs > 0 && !isRoomAdmin) {
                    long wait = (slowModeSecs * 1000L) - (System.currentTimeMillis() - lastSentAt[0]);
                    if (wait > 0) {
                        Toast.makeText(a, "⏱ Slow mode: wait " + ((wait + 999) / 1000) + "s", Toast.LENGTH_SHORT).show();
                        return;
                    }
                }
                sendBtnRef[0].setEnabled(false);
                CommunityClient.sendMessageRich(a, roomId, txt, replyId[0], replyPreview[0], "", "", null, "",
                        (ok, msg, item) -> {
                            sendBtnRef[0].setEnabled(true);
                            if (ok) {
                                lastSentAt[0] = System.currentTimeMillis();
                                msgInputRef[0].setText("");
                                replyId[0] = "";
                                replyPreview[0] = "";
                                replyBar.setVisibility(View.GONE);
                                lastSig[0] = "";
                                loadRef[0].run();
                            } else {
                                Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
                            }
                        });
            });
        }

        // Instant WebSocket delivery + typing indicators
        final Runnable revertSub = () -> subTitleTv.setText(baseSubtitle);
        activeRealtime = SupabaseRealtime.connect(a, "room-" + roomId, "community_messages",
                "community_id=eq." + roomId, new SupabaseRealtime.Listener() {
                    @Override public void onDatabaseChange() {
                        POLL.post(() -> {
                            lastSig[0] = "";
                            if (loadRef[0] != null) loadRef[0].run();
                        });
                    }
                    @Override public void onTyping(String username) {
                        if (username == null || username.equals(CommunityClient.cachedUsername(a))) return;
                        POLL.post(() -> {
                            subTitleTv.setText("@" + username + " is typing…");
                            POLL.removeCallbacks(revertSub);
                            POLL.postDelayed(revertSub, 3000);
                        });
                    }
                    @Override public void onDisconnected() { }
                });

        loadRef[0].run();
        activePollTask = new Runnable() {
            @Override public void run() {
                if (a.isFinishing() || a.isDestroyed() || activeRoom == null || !roomId.equals(activeRoom.optString("id"))) {
                    stopPolling();
                    return;
                }
                loadRef[0].run();
                POLL.postDelayed(this, 20000); // Safety net behind instant WebSocket
            }
        };
        POLL.postDelayed(activePollTask, 20000);
    }

    // -------------------------------------------------------------------------
    // 4. Private 1-on-1 DM Room (WebSockets, Typing, Read Receipts, PDFs, Block)
    // -------------------------------------------------------------------------

    private void renderDmChatRoom(LinearLayout p, JSONObject thread) {
        String threadId = thread.optString("id");
        String myUid = SupabaseClient.userId(a);
        boolean iAmReq = myUid.equals(thread.optString("requester_id"));
        String peerRaw = iAmReq ? thread.optString("recipient_username") : thread.optString("requester_username");
        String peerId = iAmReq ? thread.optString("recipient_id") : thread.optString("requester_id");
        String peer = "@" + peerRaw;
        String baseDmSub = "Private 1-on-1 · Tap name for profile";

        LinearLayout topCard = a.card(p);
        topCard.setBackground(a.gradientRounded(0xff0f172a, 0xff1e293b, 20));
        LinearLayout bar = new LinearLayout(a);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        Button back = a.button("←", 0x28ffffff, Color.WHITE);
        back.setPadding(0, 0, 0, 0);
        back.setOnClickListener(v -> {
            stopPolling();
            activeDmThread = null;
            activeTab = "DMs";
            a.openWorkspace("Community");
        });
        bar.addView(back, new LinearLayout.LayoutParams(a.dp(38), a.dp(38)));
        bar.addView(new View(a), new LinearLayout.LayoutParams(a.dp(10), 1));
        LinearLayout col = new LinearLayout(a);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(a.text(peer, 18, Color.WHITE, true));
        TextView dmSubTv = a.text(baseDmSub, 11, 0xffbceb78, false);
        col.addView(dmSubTv);
        col.setOnClickListener(v -> showProfileCardDialog(peerId, peer));
        bar.addView(col, new LinearLayout.LayoutParams(0, -2, 1));

        Button dmSearchBtn = a.button("🔍", 0x28ffffff, Color.WHITE);
        dmSearchBtn.setTextSize(12);
        bar.addView(dmSearchBtn, new LinearLayout.LayoutParams(a.dp(36), a.dp(34)));
        bar.addView(new View(a), new LinearLayout.LayoutParams(a.dp(4), 1));
        Button dmFilesBtn = a.button("📁", 0x28ffffff, Color.WHITE);
        dmFilesBtn.setTextSize(12);
        bar.addView(dmFilesBtn, new LinearLayout.LayoutParams(a.dp(36), a.dp(34)));
        bar.addView(new View(a), new LinearLayout.LayoutParams(a.dp(4), 1));
        Button blockBtn = a.button("🚫", 0x33ef4444, 0xfffecaca);
        blockBtn.setTextSize(12);
        blockBtn.setOnClickListener(v -> new AlertDialog.Builder(a)
                .setTitle("Block " + peer + "?")
                .setMessage("They will no longer be able to send you DM requests.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Block", (d, w) -> CommunityClient.blockUser(a, peerId, (ok, msg) -> {
                    Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
                    if (ok) {
                        stopPolling();
                        activeDmThread = null;
                        activeTab = "DMs";
                        a.openWorkspace("Community");
                    }
                })).show());
        bar.addView(blockBtn, new LinearLayout.LayoutParams(a.dp(36), a.dp(34)));
        topCard.addView(bar);

        LinearLayout dmSearchBox = a.card(p);
        dmSearchBox.setVisibility(View.GONE);
        EditText dmSearchIn = a.field("Search messages with " + peer + "…");
        dmSearchBox.addView(dmSearchIn);

        a.spacer(p, 10);
        LinearLayout feed = new LinearLayout(a);
        feed.setOrientation(LinearLayout.VERTICAL);
        feed.setPadding(a.dp(10), a.dp(12), a.dp(10), a.dp(12));
        feed.setBackground(a.rounded(0xffeef2f7, 0xffcbd5e1, 20));
        p.addView(feed, new LinearLayout.LayoutParams(-1, -2));

        a.spacer(p, 8);
        LinearLayout composer = a.card(p);
        composer.setOrientation(LinearLayout.HORIZONTAL);
        composer.setGravity(Gravity.CENTER_VERTICAL);
        composer.setPadding(a.dp(8), a.dp(8), a.dp(8), a.dp(8));

        Button attachBtn = a.button("+", SOFT, ACCENT);
        attachBtn.setTextSize(16);
        attachBtn.setPadding(0, 0, 0, 0);
        composer.addView(attachBtn, new LinearLayout.LayoutParams(a.dp(36), a.dp(40)));
        composer.addView(new View(a), new LinearLayout.LayoutParams(a.dp(6), 1));

        EditText msgIn = a.field("Message " + peer + "…");
        msgIn.setMinWidth(0);
        composer.addView(msgIn, new LinearLayout.LayoutParams(0, -2, 1));
        composer.addView(new View(a), new LinearLayout.LayoutParams(a.dp(6), 1));
        Button sendBtn = a.button("Send", ACCENT, Color.WHITE);
        sendBtn.setTextSize(12);
        composer.addView(sendBtn, new LinearLayout.LayoutParams(-2, a.dp(42)));
        composer.addView(new View(a), new LinearLayout.LayoutParams(a.dp(4), 1));
        Button dmMicBtn = CommunitySocialWidgets.createVoiceRecordButton(a, (audioFile, durSec) -> {
            Toast.makeText(a, "Sending voice note (" + durSec + "s)…", Toast.LENGTH_SHORT).show();
            ChatMediaClient.uploadVoiceNote(a, audioFile, (ok, msg, url) -> {
                if (!ok) { Toast.makeText(a, msg, Toast.LENGTH_SHORT).show(); return; }
                CommunityClient.sendDmMessageMedia(a, threadId, "", url, "voice", durSec,
                        (sOk, sMsg, item) -> { if (!sOk) Toast.makeText(a, sMsg, Toast.LENGTH_SHORT).show(); });
            });
        });
        composer.addView(dmMicBtn, new LinearLayout.LayoutParams(a.dp(36), a.dp(40)));

        final JSONArray[] latestDm = {new JSONArray()};
        final String[] lastSig = {""};
        final boolean[] dmFilesOnly = {false};
        final String[] dmQuery = {""};

        final Runnable[] loadDmRef = {null};
        Runnable renderDmFeed = () -> {
            feed.removeAllViews();
            String q = dmQuery[0].toLowerCase(Locale.ROOT);
            int shown = 0;
            for (int i = 0; i < latestDm[0].length(); i++) {
                JSONObject m = latestDm[0].optJSONObject(i);
                if (m == null) continue;
                if (dmFilesOnly[0] && m.optString("attachment_doc_id", "").isEmpty()) continue;
                String body = m.optString("body", "");
                String attTitle = m.optString("attachment_title", "");
                if (!q.isEmpty() && !body.toLowerCase(Locale.ROOT).contains(q)
                        && !attTitle.toLowerCase(Locale.ROOT).contains(q)) continue;
                shown++;

                boolean mine = myUid.equals(m.optString("sender_id"));
                String created = m.optString("created_at", "");
                String timeStr = created.length() >= 16 ? created.substring(11, 16) : "";
                boolean seen = !m.optString("read_at", "").isEmpty() && !"null".equals(m.optString("read_at"));

                LinearLayout wrap = new LinearLayout(a);
                wrap.setGravity(mine ? Gravity.END : Gravity.START);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                lp.setMargins(mine ? a.dp(46) : 0, 0, mine ? 0 : a.dp(46), a.dp(8));
                LinearLayout b = new LinearLayout(a);
                b.setOrientation(LinearLayout.VERTICAL);
                b.setMinimumWidth(a.dp(76));
                b.setPadding(a.dp(13), a.dp(9), a.dp(13), a.dp(9));
                b.setBackground(bubbleBg(mine));
                b.setElevation(a.dp(2));

                String fwd = m.optString("forwarded_from", "");
                if (!fwd.isEmpty()) {
                    TextView fwdTv = a.text("↪ Forwarded from " + fwd, 10, mine ? 0xffe0e7ff : ACCENT, true);
                    fwdTv.setMaxWidth(a.dp(255));
                    b.addView(fwdTv, new LinearLayout.LayoutParams(-2, -2));
                    a.spacer(b, 2);
                }
                if (!body.isEmpty()) {
                    TextView bodyTv = a.text(body, 14, mine ? Color.WHITE : INK, false);
                    bodyTv.setMaxWidth(a.dp(255));
                    b.addView(bodyTv, new LinearLayout.LayoutParams(-2, -2));
                }

                CommunitySocialWidgets.renderMediaInBubble(a, b, m, myUid, mine, true, () -> {
                    lastSig[0] = "";
                    if (loadDmRef[0] != null) loadDmRef[0].run();
                });

                String docId = m.optString("attachment_doc_id", "");
                if (!docId.isEmpty()) {
                    a.spacer(b, 6);
                    Button openPdf = a.button("📄 " + (attTitle.isEmpty() ? "Open PDF" : attTitle),
                            mine ? 0x28ffffff : SOFT, mine ? Color.WHITE : ACCENT);
                    openPdf.setTextSize(12);
                    openPdf.setOnClickListener(v -> a.openCloudDocumentById(docId, attTitle, "Direct DM"));
                    b.addView(openPdf, new LinearLayout.LayoutParams(-2, -2));
                }

                String receipt = mine ? (seen ? " · ✓✓" : " · ✓") : "";
                if (!timeStr.isEmpty() || !receipt.isEmpty()) {
                    TextView tv = a.text(timeStr + receipt, 10, mine ? 0xffc7d2fe : MUTED, false);
                    tv.setGravity(Gravity.END);
                    b.addView(tv, new LinearLayout.LayoutParams(-2, -2));
                }

                b.setOnLongClickListener(v -> {
                    String[] opts = {"Star message ⭐", "Forward to…", "Save to Saved Messages", "Copy text"};
                    new AlertDialog.Builder(a).setItems(opts, (d, which) -> {
                        if (which == 0) CommunityClient.starMessage(a, peer, body, m.optString("media_url"),
                                m.optString("media_type"), docId, attTitle,
                                (ok, msg) -> Toast.makeText(a, msg, Toast.LENGTH_SHORT).show());
                        else if (which == 1) showForwardDialog(body, docId, attTitle, peer);
                        else if (which == 2) CommunityClient.saveToSavedMessages(a, body, docId, attTitle, peer,
                                (ok, msg) -> Toast.makeText(a, msg, Toast.LENGTH_SHORT).show());
                        else {
                            ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
                            if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Message", body));
                            Toast.makeText(a, "Copied", Toast.LENGTH_SHORT).show();
                        }
                    }).show();
                    return true;
                });

                wrap.addView(b, new LinearLayout.LayoutParams(-2, -2));
                feed.addView(wrap, lp);
            }
            if (shown == 0) {
                LinearLayout empty = a.card(feed);
                empty.addView(a.text(dmFilesOnly[0] ? "No PDFs shared in this DM yet."
                        : "Chat request accepted! Say hi to " + peer + ".", 13, MUTED, false));
            }
        };

        Runnable loadDm = () -> CommunityClient.fetchDmMessages(a, threadId, (ok, msg, items) -> {
            if (!ok || a.isFinishing() || a.isDestroyed() || activeDmThread == null || !threadId.equals(activeDmThread.optString("id"))) return;
            CommunityClient.markDmRead(a, threadId);
            String sig = items.length() + ":" + items.toString().hashCode();
            if (sig.equals(lastSig[0])) return;
            lastSig[0] = sig;
            latestDm[0] = items;
            renderDmFeed.run();
        });
        loadDmRef[0] = loadDm;

        dmSearchBtn.setOnClickListener(v -> {
            boolean show = dmSearchBox.getVisibility() != View.VISIBLE;
            dmSearchBox.setVisibility(show ? View.VISIBLE : View.GONE);
            if (!show) { dmSearchIn.setText(""); dmQuery[0] = ""; renderDmFeed.run(); }
        });
        dmSearchIn.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {
                dmQuery[0] = s.toString().trim();
                renderDmFeed.run();
            }
            @Override public void afterTextChanged(Editable s) { }
        });
        dmFilesBtn.setOnClickListener(v -> {
            dmFilesOnly[0] = !dmFilesOnly[0];
            dmFilesBtn.setText(dmFilesOnly[0] ? "💬" : "📁");
            renderDmFeed.run();
        });

        attachBtn.setOnClickListener(v -> CommunitySocialWidgets.showAttachChooser(a,
                () -> a.launchTigrisPdfPicker((uri, fileName) -> {
                    AlertDialog prog = new AlertDialog.Builder(a)
                            .setTitle("Uploading PDF…").setMessage("Preparing " + fileName).setCancelable(false).show();
                    DocumentStorageClient.uploadPdf(a, uri, fileName, fileName, "Shared in DM", "DM", false,
                            new DocumentStorageClient.UploadListener() {
                                @Override public void onProgress(int percent, String stage) {
                                    if (prog.isShowing()) prog.setMessage(percent + "% · " + stage);
                                }
                                @Override public void onComplete(boolean ok, String message, JSONObject doc) {
                                    if (prog.isShowing()) prog.dismiss();
                                    if (!ok || doc == null) { Toast.makeText(a, message, Toast.LENGTH_LONG).show(); return; }
                                    String docId = doc.optString("id");
                                    String title = doc.optString("title", fileName);
                                    CommunityClient.sendDmMessageRich(a, threadId, "📄 Shared a PDF: " + title, docId, title, "",
                                            (sOk, sMsg, item) -> { if (!sOk) Toast.makeText(a, sMsg, Toast.LENGTH_SHORT).show(); });
                                }
                            });
                }),
                () -> a.launchChatImagePicker((uri, name) -> {
                    Toast.makeText(a, "Uploading photo…", Toast.LENGTH_SHORT).show();
                    ChatMediaClient.uploadImage(a, uri, (ok, msg, url) -> {
                        if (!ok) { Toast.makeText(a, msg, Toast.LENGTH_SHORT).show(); return; }
                        CommunityClient.sendDmMessageMedia(a, threadId, "", url, "image", 0,
                                (sOk, sMsg, item) -> { if (!sOk) Toast.makeText(a, sMsg, Toast.LENGTH_SHORT).show(); });
                    });
                }),
                () -> a.launchChatImagePicker((uri, name) -> {
                    Toast.makeText(a, "Uploading view-once photo…", Toast.LENGTH_SHORT).show();
                    ChatMediaClient.uploadImage(a, uri, (ok, msg, url) -> {
                        if (!ok) { Toast.makeText(a, msg, Toast.LENGTH_SHORT).show(); return; }
                        CommunityClient.sendDmMessageMedia(a, threadId, "", url, "view_once", 0,
                                (sOk, sMsg, item) -> { if (!sOk) Toast.makeText(a, sMsg, Toast.LENGTH_SHORT).show(); });
                    });
                })));

        final long[] lastTypingBroadcast = {0};
        msgIn.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int st, int c, int af) { }
            @Override public void onTextChanged(CharSequence s, int st, int b, int c) {
                long now = System.currentTimeMillis();
                if (s.length() > 0 && activeRealtime != null && now - lastTypingBroadcast[0] > 2000) {
                    lastTypingBroadcast[0] = now;
                    activeRealtime.sendTyping(CommunityClient.cachedUsername(a));
                }
            }
            @Override public void afterTextChanged(Editable s) { }
        });

        sendBtn.setOnClickListener(v -> {
            String txt = msgIn.getText().toString().trim();
            if (txt.isEmpty()) return;
            sendBtn.setEnabled(false);
            CommunityClient.sendDmMessageRich(a, threadId, txt, "", "", "", (ok, msg, item) -> {
                sendBtn.setEnabled(true);
                if (ok) {
                    msgIn.setText("");
                    lastSig[0] = "";
                    loadDm.run();
                } else {
                    Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
                }
            });
        });

        final Runnable revertDmSub = () -> dmSubTv.setText(baseDmSub);
        activeRealtime = SupabaseRealtime.connect(a, "dm-" + threadId, "dm_messages",
                "thread_id=eq." + threadId, new SupabaseRealtime.Listener() {
                    @Override public void onDatabaseChange() {
                        POLL.post(() -> {
                            lastSig[0] = "";
                            loadDm.run();
                        });
                    }
                    @Override public void onTyping(String username) {
                        if (username == null || username.equals(CommunityClient.cachedUsername(a))) return;
                        POLL.post(() -> {
                            dmSubTv.setText("@" + username + " is typing…");
                            POLL.removeCallbacks(revertDmSub);
                            POLL.postDelayed(revertDmSub, 3000);
                        });
                    }
                    @Override public void onDisconnected() { }
                });

        loadDm.run();
        activePollTask = new Runnable() {
            @Override public void run() {
                if (a.isFinishing() || a.isDestroyed() || activeDmThread == null || !threadId.equals(activeDmThread.optString("id"))) {
                    stopPolling();
                    return;
                }
                loadDm.run();
                POLL.postDelayed(this, 20000);
            }
        };
        POLL.postDelayed(activePollTask, 20000);
    }

    // -------------------------------------------------------------------------
    // 4b. Message Bubble Renderer (PDF Card, Interactive Polls, Forward, Save)
    // -------------------------------------------------------------------------

    private interface ReplyHandler { void onReply(String messageId, String preview); }

    private void renderBubble(LinearLayout feed, JSONObject m, String myUid, boolean isRoomAdmin,
                              ReplyHandler onReply, Runnable onRefresh) {
        String msgType = m.optString("message_type", "text");
        String body = m.optString("body", "");
        if ("system".equals(msgType)) {
            LinearLayout sysWrap = new LinearLayout(a);
            sysWrap.setGravity(Gravity.CENTER);
            TextView sys = a.pill(body, 0xffe2e8f0, MUTED);
            sysWrap.addView(sys, new LinearLayout.LayoutParams(-2, -2));
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(-1, -2);
            slp.setMargins(0, a.dp(4), 0, a.dp(10));
            feed.addView(sysWrap, slp);
            return;
        }

        String senderId = m.optString("sender_id");
        boolean isMine = myUid.equals(senderId);
        String senderName = m.optString("sender_name", "Student");
        String replyPrev = m.optString("reply_preview", "").trim();
        String forwardedFrom = m.optString("forwarded_from", "").trim();
        String attDocId = m.optString("attachment_doc_id", "").trim();
        String attTitle = m.optString("attachment_title", "Open PDF").trim();
        JSONObject poll = m.optJSONObject("poll_json");
        String created = m.optString("created_at", "");
        String timeStr = created.length() >= 16 ? created.substring(11, 16) : "";
        JSONObject reactions = m.optJSONObject("reactions");

        LinearLayout wrap = new LinearLayout(a);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setGravity(isMine ? Gravity.END : Gravity.START);
        LinearLayout.LayoutParams wrapLp = new LinearLayout.LayoutParams(-1, -2);
        wrapLp.setMargins(isMine ? a.dp(42) : 0, 0, isMine ? 0 : a.dp(42), a.dp(8));

        LinearLayout bubble = new LinearLayout(a);
        bubble.setOrientation(LinearLayout.VERTICAL);
        bubble.setMinimumWidth(a.dp(76));
        bubble.setPadding(a.dp(13), a.dp(9), a.dp(13), a.dp(9));
        bubble.setBackground(bubbleBg(isMine));
        bubble.setElevation(a.dp(2));

        if (!isMine) {
            TextView senderTv = a.text(senderName, 11, ACCENT, true);
            senderTv.setMaxWidth(a.dp(255));
            senderTv.setOnClickListener(sv -> showProfileCardDialog(senderId, senderName));
            bubble.addView(senderTv, new LinearLayout.LayoutParams(-2, -2));
        }
        if (!forwardedFrom.isEmpty()) {
            TextView fwdTv = a.text("↪ Forwarded from " + forwardedFrom, 10, isMine ? 0xffe0e7ff : ACCENT, true);
            fwdTv.setMaxWidth(a.dp(255));
            bubble.addView(fwdTv, new LinearLayout.LayoutParams(-2, -2));
            a.spacer(bubble, 2);
        }
        if (!replyPrev.isEmpty()) {
            TextView repTv = a.text("↪ " + replyPrev, 11, isMine ? 0xffe0e7ff : MUTED, false);
            repTv.setMaxWidth(a.dp(255));
            bubble.addView(repTv, new LinearLayout.LayoutParams(-2, -2));
            a.spacer(bubble, 3);
        }
        if (!body.isEmpty()) {
            TextView bodyTv = a.text(body, 14, isMine ? Color.WHITE : INK, false);
            bodyTv.setMaxWidth(a.dp(255));
            if (body.contains("@")) {
                android.text.SpannableString sp = new android.text.SpannableString(body);
                java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("@[a-zA-Z0-9_]{2,24}").matcher(body);
                while (matcher.find()) {
                    sp.setSpan(new android.text.style.ForegroundColorSpan(isMine ? 0xffbceb78 : ACCENT),
                            matcher.start(), matcher.end(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    sp.setSpan(new android.text.style.StyleSpan(android.graphics.Typeface.BOLD),
                            matcher.start(), matcher.end(), android.text.Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                bodyTv.setText(sp);
            }
            bubble.addView(bodyTv, new LinearLayout.LayoutParams(-2, -2));
        }

        CommunitySocialWidgets.renderMediaInBubble(a, bubble, m, myUid, isMine, false, onRefresh);

        // Inline PDF Attachment Card
        if (!attDocId.isEmpty()) {
            a.spacer(bubble, 6);
            Button pdfBtn = a.button("📄 " + attTitle, isMine ? 0x28ffffff : SOFT, isMine ? Color.WHITE : ACCENT);
            pdfBtn.setTextSize(12);
            pdfBtn.setOnClickListener(v -> a.openCloudDocumentById(attDocId, attTitle, "Community"));
            bubble.addView(pdfBtn, new LinearLayout.LayoutParams(-2, -2));
        }

        // Interactive Poll / Quiz Card
        if (poll != null) {
            renderPollInBubble(bubble, m.optString("id"), poll, myUid, isMine, onRefresh);
        }

        if (!timeStr.isEmpty() || m.optBoolean("is_pinned")) {
            TextView meta = a.text((m.optBoolean("is_pinned") ? "📌 " : "") + timeStr,
                    10, isMine ? 0xffc7d2fe : MUTED, false);
            meta.setGravity(Gravity.END);
            bubble.addView(meta, new LinearLayout.LayoutParams(-2, -2));
        }

        if (reactions != null && reactions.length() > 0) {
            StringBuilder rx = new StringBuilder();
            Iterator<String> keys = reactions.keys();
            while (keys.hasNext()) {
                String k = keys.next();
                JSONArray arr = reactions.optJSONArray(k);
                if (arr != null && arr.length() > 0) {
                    if (rx.length() > 0) rx.append("  ");
                    rx.append(k).append(" ").append(arr.length());
                }
            }
            if (rx.length() > 0) {
                a.spacer(bubble, 4);
                TextView rxTv = a.text(rx.toString(), 11, isMine ? 0xffe0e7ff : INK, true);
                bubble.addView(rxTv, new LinearLayout.LayoutParams(-2, -2));
            }
        }

        // Tap -> Quick Reaction Emoji Bar ONLY
        bubble.setOnClickListener(v -> showReactionBarDialog(m.optString("id"), reactions, onRefresh));

        // Long Press -> Full Message Actions (Reply, Star, Forward, Save, Copy, Edit, Pin, Delete)
        bubble.setOnLongClickListener(v -> {
            List<String> opts = new ArrayList<>();
            opts.add("Reply");
            opts.add("Star message ⭐");
            opts.add("Forward to…");
            opts.add("Save to Saved Messages");
            opts.add("Copy text");
            if (isMine) opts.add("Edit message");
            if (isRoomAdmin) opts.add(m.optBoolean("is_pinned") ? "Unpin message" : "Pin message");
            if (isMine || isRoomAdmin) opts.add("Delete message");
            String[] arr = opts.toArray(new String[0]);
            new AlertDialog.Builder(a).setItems(arr, (d, which) -> {
                String choice = arr[which];
                if ("Reply".equals(choice)) {
                    String preview = senderName + ": " + (body.length() > 42 ? body.substring(0, 42) + "…" : body);
                    onReply.onReply(m.optString("id"), preview);
                } else if ("Star message ⭐".equals(choice)) {
                    CommunityClient.starMessage(a, senderName, body, m.optString("media_url"),
                            m.optString("media_type"), attDocId, attTitle,
                            (ok, msg) -> Toast.makeText(a, msg, Toast.LENGTH_SHORT).show());
                } else if ("Forward to…".equals(choice)) {
                    showForwardDialog(body, attDocId, attTitle, senderName);
                } else if ("Save to Saved Messages".equals(choice)) {
                    CommunityClient.saveToSavedMessages(a, body, attDocId, attTitle, senderName,
                            (ok, msg) -> Toast.makeText(a, msg, Toast.LENGTH_SHORT).show());
                } else if ("Copy text".equals(choice)) {
                    ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Message", body));
                    Toast.makeText(a, "Copied", Toast.LENGTH_SHORT).show();
                } else if ("Edit message".equals(choice)) {
                    EditText edit = a.field("Edit message");
                    edit.setText(body);
                    new AlertDialog.Builder(a).setTitle("Edit message").setView(edit)
                            .setNegativeButton("Cancel", null)
                            .setPositiveButton("Save", (ed, w) -> {
                                String nb = edit.getText().toString().trim();
                                if (!nb.isEmpty()) {
                                    CommunityClient.editMessage(a, m.optString("id"), nb, (ok, msg) -> {
                                        Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
                                        if (ok) onRefresh.run();
                                    });
                                }
                            }).show();
                } else if (choice.contains("Pin") || choice.contains("Unpin")) {
                    CommunityClient.togglePin(a, m.optString("id"), !m.optBoolean("is_pinned"), (ok, msg) -> {
                        Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
                        if (ok) onRefresh.run();
                    });
                } else if ("Delete message".equals(choice)) {
                    CommunityClient.deleteMessage(a, m.optString("id"), (ok, msg) -> {
                        Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
                        if (ok) onRefresh.run();
                    });
                }
            }).show();
            return true;
        });

        wrap.addView(bubble, new LinearLayout.LayoutParams(-2, -2));
        feed.addView(wrap, wrapLp);
    }

    private android.graphics.drawable.GradientDrawable bubbleBg(boolean isMine) {
        android.graphics.drawable.GradientDrawable d = isMine
                ? new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                        new int[]{0xff4f46e5, 0xff4338ca})
                : new android.graphics.drawable.GradientDrawable(
                        android.graphics.drawable.GradientDrawable.Orientation.TL_BR,
                        new int[]{Color.WHITE, 0xfff8fafc});
        float r = a.dp(18), tail = a.dp(4);
        d.setCornerRadii(isMine
                ? new float[]{r, r, r, r, tail, tail, r, r}
                : new float[]{r, r, r, r, r, r, tail, tail});
        if (!isMine) d.setStroke(a.dp(1), 0xffcbd5e1);
        return d;
    }

    private void showReactionBarDialog(String messageId, JSONObject reactions, Runnable onRefresh) {
        LinearLayout row = new LinearLayout(a);
        row.setGravity(Gravity.CENTER);
        row.setPadding(a.dp(10), a.dp(12), a.dp(10), a.dp(12));
        AlertDialog dlg = new AlertDialog.Builder(a).setView(row).create();
        String[] emojis = {"👍", "❤️", "🔥", "😂", "😮", "🙏"};
        for (String em : emojis) {
            Button b = a.button(em, SOFT, INK);
            b.setTextSize(20);
            b.setPadding(0, 0, 0, 0);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(a.dp(44), a.dp(44));
            lp.setMargins(a.dp(3), 0, a.dp(3), 0);
            b.setOnClickListener(v -> {
                dlg.dismiss();
                CommunityClient.toggleReaction(a, messageId, reactions, em, (ok, msg) -> {
                    if (ok && onRefresh != null) onRefresh.run();
                });
            });
            row.addView(b, lp);
        }
        dlg.show();
    }

    private void renderPollInBubble(LinearLayout bubble, String messageId, JSONObject poll,
                                    String myUid, boolean isMine, Runnable onRefresh) {
        JSONArray options = poll.optJSONArray("options");
        JSONObject votes = poll.optJSONObject("votes");
        boolean isQuiz = poll.optBoolean("is_quiz");
        int correctIdx = poll.optInt("correct_idx", -1);
        if (options == null || options.length() == 0) return;

        int totalVotes = 0;
        int myVote = -1;
        int[] counts = new int[options.length()];
        for (int i = 0; i < options.length(); i++) {
            JSONArray arr = votes == null ? null : votes.optJSONArray(String.valueOf(i));
            counts[i] = arr == null ? 0 : arr.length();
            totalVotes += counts[i];
            if (arr != null) {
                for (int j = 0; j < arr.length(); j++) {
                    if (myUid.equals(arr.optString(j))) myVote = i;
                }
            }
        }

        a.spacer(bubble, 6);
        bubble.addView(a.text(isQuiz ? "🧠 QUIZ" : "📊 POLL", 10, isMine ? 0xffbceb78 : ACCENT, true));
        for (int i = 0; i < options.length(); i++) {
            int idx = i;
            int pct = totalVotes == 0 ? 0 : Math.round((counts[i] * 100f) / totalVotes);
            boolean picked = (myVote == i);
            boolean showRight = isQuiz && myVote != -1 && i == correctIdx;
            String label = (showRight ? "✅ " : (picked ? "✓ " : ""))
                    + options.optString(i) + (totalVotes > 0 ? "  (" + pct + "%)" : "");

            a.spacer(bubble, 4);
            Button optBtn = a.button(label, picked ? 0xff16a34a : (isMine ? 0x28ffffff : SOFT),
                    picked ? Color.WHITE : (isMine ? Color.WHITE : INK));
            optBtn.setTextSize(12);
            optBtn.setOnClickListener(v -> CommunityClient.votePoll(a, messageId, poll, idx, (ok, msg) -> {
                if (ok) onRefresh.run();
                else Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
            }));
            bubble.addView(optBtn);

            ProgressBar bar = new ProgressBar(a, null, android.R.attr.progressBarStyleHorizontal);
            bar.setMax(100);
            bar.setProgress(pct);
            bubble.addView(bar, new LinearLayout.LayoutParams(-1, a.dp(6)));
        }
        a.spacer(bubble, 3);
        bubble.addView(a.text(totalVotes + (totalVotes == 1 ? " vote" : " votes"), 10, isMine ? 0xffc7d2fe : MUTED, false));
    }

    // -------------------------------------------------------------------------
    // 5. Dialogs (Profile Card, Forward, Poll/Quiz, Room Settings, Members, etc.)
    // -------------------------------------------------------------------------

    private void showProfileCardDialog(String userId, String fallbackName) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(18), a.dp(12), a.dp(18), a.dp(12));
        box.addView(a.text("Loading profile…", 13, MUTED, false));
        AlertDialog dlg = new AlertDialog.Builder(a)
                .setTitle(fallbackName)
                .setView(box)
                .setPositiveButton("Close", null)
                .show();

        String myUid = SupabaseClient.userId(a);
        CommunityClient.fetchProfileCard(a, userId, (ok, msg, u) -> {
            if (!dlg.isShowing() || a.isFinishing() || a.isDestroyed()) return;
            box.removeAllViews();
            if (!ok || u == null) {
                box.addView(a.text(msg, 12, 0xffb91c1c, false));
                return;
            }
            String uname = u.optString("username", "");
            String full = u.optString("full_name", "");
            String col = u.optString("college", "");
            String sem = u.optString("semester", "");
            String bio = u.optString("bio", "");
            int streak = u.optInt("study_streak", 0);
            String seen = formatSeen(u.optString("last_seen_at", ""));

            if (!uname.isEmpty()) dlg.setTitle("@" + uname);
            if (!full.isEmpty()) box.addView(a.text(full, 16, INK, true));
            if (!col.isEmpty() || !sem.isEmpty()) {
                box.addView(a.text((col.isEmpty() ? "" : col) + (sem.isEmpty() ? "" : " · Sem " + sem), 12, MUTED, false));
            }
            a.spacer(box, 6);
            box.addView(a.text("🔥 Study streak: " + streak + " days  ·  " + seen, 12, ACCENT, true));
            TextView followStatsTv = a.text("Loading followers…", 12, MUTED, false);
            box.addView(followStatsTv);
            if (!bio.isEmpty()) {
                a.spacer(box, 8);
                box.addView(a.text(bio, 13, INK, false));
            }
            if (!myUid.equals(userId) && !uname.isEmpty()) {
                a.spacer(box, 12);
                LinearLayout btns = new LinearLayout(a);
                Button followBtn = a.button("Follow", 0xff16a34a, Color.WHITE);
                followBtn.setTextSize(12);
                btns.addView(followBtn, new LinearLayout.LayoutParams(0, a.dp(38), 0.85f));
                btns.addView(new View(a), new LinearLayout.LayoutParams(a.dp(6), 1));

                Button dmBtn = a.button("DM Request", ACCENT, Color.WHITE);
                dmBtn.setTextSize(12);
                dmBtn.setOnClickListener(v -> {
                    dmBtn.setEnabled(false);
                    CommunityClient.sendDmRequest(a, userId, uname, (dOk, dMsg) ->
                            Toast.makeText(a, dMsg, Toast.LENGTH_LONG).show());
                });
                btns.addView(dmBtn, new LinearLayout.LayoutParams(0, a.dp(38), 1));
                btns.addView(new View(a), new LinearLayout.LayoutParams(a.dp(6), 1));
                Button blk = a.button("Block", 0xffffebee, 0xffb91c1c);
                blk.setTextSize(12);
                blk.setOnClickListener(v -> CommunityClient.blockUser(a, userId, (bOk, bMsg) -> {
                    Toast.makeText(a, bMsg, Toast.LENGTH_SHORT).show();
                    if (bOk) dlg.dismiss();
                }));
                btns.addView(blk, new LinearLayout.LayoutParams(-2, a.dp(38)));
                box.addView(btns);

                final boolean[] isFollowing = {false};
                CommunityClient.fetchFollowStats(a, userId, (fOk, fMsg, st) -> {
                    if (!dlg.isShowing() || !fOk || st == null) return;
                    isFollowing[0] = st.optBoolean("is_following");
                    followStatsTv.setText(st.optInt("followers") + " Followers · " + st.optInt("following") + " Following");
                    followBtn.setText(isFollowing[0] ? "Following ✓" : "+ Follow");
                    followBtn.setBackgroundColor(isFollowing[0] ? 0xffe2e8f0 : 0xff16a34a);
                    followBtn.setTextColor(isFollowing[0] ? INK : Color.WHITE);
                });
                followBtn.setOnClickListener(v -> {
                    boolean next = !isFollowing[0];
                    followBtn.setEnabled(false);
                    CommunityClient.toggleFollow(a, userId, next, (tOk, tMsg) -> {
                        followBtn.setEnabled(true);
                        if (tOk) {
                            isFollowing[0] = next;
                            followBtn.setText(next ? "Following ✓" : "+ Follow");
                            followBtn.setBackgroundColor(next ? 0xffe2e8f0 : 0xff16a34a);
                            followBtn.setTextColor(next ? INK : Color.WHITE);
                        } else Toast.makeText(a, tMsg, Toast.LENGTH_SHORT).show();
                    });
                });
            } else {
                CommunityClient.fetchFollowStats(a, userId, (fOk, fMsg, st) -> {
                    if (dlg.isShowing() && fOk && st != null) {
                        followStatsTv.setText(st.optInt("followers") + " Followers · " + st.optInt("following") + " Following");
                    }
                });
            }
        });
    }

    private void showForwardDialog(String body, String docId, String docTitle, String originName) {
        String fwdLabel = originName == null || originName.isEmpty() ? "Semestra" : originName;
        CommunityClient.listCommunities(a, (ok, msg, rooms) -> {
            List<String> labels = new ArrayList<>();
            List<String> targets = new ArrayList<>();
            labels.add("🔖 Saved Messages");
            targets.add("SAVED");
            if (ok && rooms != null) {
                for (int i = 0; i < rooms.length(); i++) {
                    JSONObject c = rooms.optJSONObject(i);
                    if (c != null && c.optBoolean("_joined")) {
                        labels.add("💬 " + c.optString("name"));
                        targets.add("ROOM:" + c.optString("id"));
                    }
                }
            }
            new AlertDialog.Builder(a)
                    .setTitle("Forward message to…")
                    .setItems(labels.toArray(new String[0]), (d, which) -> {
                        String t = targets.get(which);
                        if ("SAVED".equals(t)) {
                            CommunityClient.saveToSavedMessages(a, body, docId, docTitle, fwdLabel,
                                    (sOk, sMsg) -> Toast.makeText(a, sMsg, Toast.LENGTH_SHORT).show());
                        } else if (t.startsWith("ROOM:")) {
                            String targetRoomId = t.substring(5);
                            CommunityClient.sendMessageRich(a, targetRoomId, body, "", "", docId, docTitle, null, fwdLabel,
                                    (fOk, fMsg, item) -> Toast.makeText(a, fOk ? "Forwarded!" : fMsg, Toast.LENGTH_SHORT).show());
                        }
                    }).show();
        });
    }

    private void showCreatePollDialog(String roomId) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(16), a.dp(10), a.dp(16), a.dp(10));
        EditText qIn = a.field("Ask a question *");
        EditText o1 = a.field("Option 1 *");
        EditText o2 = a.field("Option 2 *");
        EditText o3 = a.field("Option 3 (optional)");
        EditText o4 = a.field("Option 4 (optional)");
        Switch quizSw = new Switch(a);
        quizSw.setText("Quiz mode (Option 1 is correct answer)");
        box.addView(qIn); a.spacer(box, 6);
        box.addView(o1); a.spacer(box, 6);
        box.addView(o2); a.spacer(box, 6);
        box.addView(o3); a.spacer(box, 6);
        box.addView(o4); a.spacer(box, 6);
        box.addView(quizSw);

        new AlertDialog.Builder(a)
                .setTitle("Create Poll or Quiz")
                .setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Post", (d, w) -> {
                    String q = qIn.getText().toString().trim();
                    String s1 = o1.getText().toString().trim();
                    String s2 = o2.getText().toString().trim();
                    if (q.isEmpty() || s1.isEmpty() || s2.isEmpty()) {
                        Toast.makeText(a, "Question and at least 2 options required", Toast.LENGTH_SHORT).show();
                        return;
                    }
                    try {
                        JSONArray opts = new JSONArray().put(s1).put(s2);
                        if (!o3.getText().toString().trim().isEmpty()) opts.put(o3.getText().toString().trim());
                        if (!o4.getText().toString().trim().isEmpty()) opts.put(o4.getText().toString().trim());
                        JSONObject pollJson = new JSONObject()
                                .put("question", q)
                                .put("options", opts)
                                .put("is_quiz", quizSw.isChecked())
                                .put("correct_idx", quizSw.isChecked() ? 0 : -1)
                                .put("votes", new JSONObject());
                        CommunityClient.sendMessageRich(a, roomId, q, "", "", "", "", pollJson, "",
                                (ok, msg, item) -> {
                                    if (!ok) Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
                                });
                    } catch (Exception e) {
                        Toast.makeText(a, "Error creating poll", Toast.LENGTH_SHORT).show();
                    }
                }).show();
    }

    private void showRoomSettingsDialog(JSONObject room, boolean isRoomAdmin) {
        String roomId = room.optString("id");
        boolean muted = room.optBoolean("_muted");
        boolean broadcast = room.optBoolean("is_broadcast");
        int slow = room.optInt("slow_mode_seconds", 0);

        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(18), a.dp(12), a.dp(18), a.dp(12));

        Switch muteSw = new Switch(a);
        muteSw.setText("Mute notifications for this chat");
        muteSw.setChecked(muted);
        box.addView(muteSw);

        Switch bcSw = new Switch(a);
        bcSw.setText("Read-only Announcement Channel (admins post)");
        bcSw.setChecked(broadcast);
        EditText slowIn = a.field("Slow mode seconds (0 = off, e.g. 10 or 30)");
        slowIn.setText(String.valueOf(slow));
        EditText disIn = a.field("Disappearing messages hours (0 = off, 24 = 24h, 168 = 7d)");
        disIn.setText(String.valueOf(room.optInt("disappear_hours", 0)));
        EditText rulesIn = a.field("Group Rules / Description");
        rulesIn.setText(room.optString("rules_text", ""));
        if (isRoomAdmin) {
            a.spacer(box, 8);
            box.addView(bcSw);
            a.spacer(box, 8);
            box.addView(slowIn);
            a.spacer(box, 8);
            box.addView(disIn);
            a.spacer(box, 8);
            box.addView(rulesIn);
        }

        new AlertDialog.Builder(a)
                .setTitle("Room Settings")
                .setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (d, w) -> {
                    boolean newMute = muteSw.isChecked();
                    if (newMute != muted) {
                        CommunityClient.toggleMuteCommunity(a, roomId, newMute, (ok, msg) -> {
                            try { room.put("_muted", newMute); } catch (Exception ignored) { }
                            Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
                        });
                    }
                    if (isRoomAdmin) {
                        int parsedSlow = 0;
                        try { parsedSlow = Math.max(0, Integer.parseInt(slowIn.getText().toString().trim())); }
                        catch (Exception ignored) { }
                        final int newSlow = parsedSlow;
                        int parsedDis = 0;
                        try { parsedDis = Math.max(0, Integer.parseInt(disIn.getText().toString().trim())); }
                        catch (Exception ignored) { }
                        final int newDis = parsedDis;
                        final String newRules = rulesIn.getText().toString().trim();
                        boolean newBc = bcSw.isChecked();
                        CommunityClient.updateRoomDisappearAndRules(a, roomId, newDis, newRules, (rOk, rMsg) -> { });
                        CommunityClient.updateRoomSettings(a, roomId, newBc, newSlow, (ok, msg) -> {
                            Toast.makeText(a, msg, Toast.LENGTH_SHORT).show();
                            if (ok) {
                                try {
                                    room.put("is_broadcast", newBc);
                                    room.put("slow_mode_seconds", newSlow);
                                    room.put("disappear_hours", newDis);
                                    room.put("rules_text", newRules);
                                } catch (Exception ignored) { }
                                a.openWorkspace("Community");
                            }
                        });
                    }
                }).show();
    }

    private void showMembersDialog(String roomId, String roomName) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(16), a.dp(10), a.dp(16), a.dp(10));
        box.addView(a.text("Loading members…", 13, MUTED, false));
        ScrollView sc = new ScrollView(a);
        sc.addView(box);
        AlertDialog dlg = new AlertDialog.Builder(a)
                .setTitle("Members · " + roomName)
                .setView(sc)
                .setPositiveButton("Close", null)
                .show();
        String myUid = SupabaseClient.userId(a);
        CommunityClient.fetchMembers(a, roomId, (ok, msg, members) -> {
            if (!dlg.isShowing() || a.isFinishing() || a.isDestroyed()) return;
            box.removeAllViews();
            if (!ok) { box.addView(a.text(msg, 12, 0xffb91c1c, false)); return; }
            for (int i = 0; i < members.length(); i++) {
                JSONObject m = members.optJSONObject(i);
                if (m == null) continue;
                String uid = m.optString("user_id");
                String uname = m.optString("username", "");
                String full = m.optString("full_name", "Member");
                String role = m.optString("role", "member").toUpperCase(Locale.ROOT);
                String label = uname.isEmpty() ? full : "@" + uname;
                LinearLayout row = new LinearLayout(a);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setPadding(a.dp(8), a.dp(8), a.dp(8), a.dp(8));
                row.setBackground(a.rounded(SOFT, 0xffc7d2fe, 10));
                LinearLayout info = new LinearLayout(a);
                info.setOrientation(LinearLayout.VERTICAL);
                info.addView(a.text(label + "  ·  " + role, 13, INK, true));
                if (!uname.isEmpty() && !full.isEmpty()) info.addView(a.text(full, 11, MUTED, false));
                info.setOnClickListener(iv -> showProfileCardDialog(uid, label));
                row.addView(info, new LinearLayout.LayoutParams(0, -2, 1));
                if (!myUid.equals(uid) && !uname.isEmpty()) {
                    Button dm = a.button("DM Request", ACCENT, Color.WHITE);
                    dm.setTextSize(10);
                    dm.setOnClickListener(v -> {
                        dm.setEnabled(false);
                        CommunityClient.sendDmRequest(a, uid, uname, (dOk, dMsg) ->
                                Toast.makeText(a, dMsg, Toast.LENGTH_LONG).show());
                    });
                    row.addView(dm, new LinearLayout.LayoutParams(-2, a.dp(32)));
                }
                box.addView(row);
                a.spacer(box, 6);
            }
        });
    }

    private void showChangeUsernameDialog(String current) {
        EditText uIn = a.field("New @username (a-z, 0-9, _)");
        uIn.setText(current);
        EditText bioIn = a.field("Bio (e.g. 3rd Sem AIML · Learning DSA)");
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(18), a.dp(10), a.dp(18), a.dp(10));
        box.addView(uIn);
        a.spacer(box, 8);
        box.addView(bioIn);
        new AlertDialog.Builder(a)
                .setTitle("Your @username & Bio")
                .setMessage("Others can find you using @" + current)
                .setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (d, w) -> {
                    String bio = bioIn.getText().toString().trim();
                    if (!bio.isEmpty()) CommunityClient.updateBioAndSeen(a, bio);
                    String nu = uIn.getText().toString().trim();
                    if (!nu.equals(current)) {
                        CommunityClient.claimUsername(a, nu, (ok, msg) -> {
                            Toast.makeText(a, msg, Toast.LENGTH_LONG).show();
                            if (ok) a.openWorkspace("Community");
                        });
                    } else {
                        Toast.makeText(a, "Profile updated!", Toast.LENGTH_SHORT).show();
                    }
                }).show();
    }

    private void showCreateDialog(String parentCommunityId) {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(18), a.dp(10), a.dp(18), a.dp(10));
        EditText nameIn = a.field(parentCommunityId == null ? "Community, Channel or Group name *" : "Sub-group name *");
        box.addView(nameIn);
        a.spacer(box, 8);
        EditText descIn = a.field("Description (optional)");
        box.addView(descIn);
        a.spacer(box, 8);

        Switch isGroupSwitch = new Switch(a);
        isGroupSwitch.setText("Create as Group (unchecked = Community)");
        isGroupSwitch.setChecked(parentCommunityId != null);
        if (parentCommunityId == null) {
            box.addView(isGroupSwitch);
            a.spacer(box, 6);
        }

        Switch broadcastSwitch = new Switch(a);
        broadcastSwitch.setText("Broadcast Channel (only admins can post)");
        box.addView(broadcastSwitch);
        a.spacer(box, 6);

        Switch publicSwitch = new Switch(a);
        publicSwitch.setText("Public (visible in Discover; off = invite code only)");
        publicSwitch.setChecked(true);
        box.addView(publicSwitch);

        new AlertDialog.Builder(a)
                .setTitle(parentCommunityId == null ? "Create Community, Channel or Group" : "New Sub-Group")
                .setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Create", (d, w) -> {
                    String n = nameIn.getText().toString().trim();
                    if (n.isEmpty()) { Toast.makeText(a, "Name is required", Toast.LENGTH_SHORT).show(); return; }
                    String kind = (parentCommunityId != null || isGroupSwitch.isChecked()) ? "group" : "community";
                    CommunityClient.createCommunity(a, n, descIn.getText().toString().trim(), kind,
                            parentCommunityId, publicSwitch.isChecked(), broadcastSwitch.isChecked(),
                            StudyCatalog.institutionName(a), (ok, msg, item) -> {
                                Toast.makeText(a, msg, Toast.LENGTH_LONG).show();
                                if (ok && item != null) {
                                    activeDmThread = null;
                                    activeRoom = item;
                                }
                                a.openWorkspace("Community");
                            });
                }).show();
    }

    private void showJoinCodeDialog() {
        LinearLayout box = new LinearLayout(a);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(a.dp(18), a.dp(10), a.dp(18), a.dp(10));
        EditText codeIn = a.field("Enter invite code (e.g. VTUHUB25) or semestra://join link");
        box.addView(codeIn);
        new AlertDialog.Builder(a)
                .setTitle("Join by Code or Invite Link")
                .setView(box)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Join", (d, w) -> {
                    String raw = codeIn.getText().toString().trim();
                    CommunityClient.joinByCode(a, raw, (ok, msg, item) -> {
                        Toast.makeText(a, msg, Toast.LENGTH_LONG).show();
                        if (ok && item != null) {
                            activeDmThread = null;
                            activeRoom = item;
                        }
                        a.openWorkspace("Community");
                    });
                }).show();
    }

    private void showShareInviteDialog(String roomName, String code) {
        String link = CommunityClient.inviteLink(code);
        String shareText = "Join \"" + roomName + "\" on Semestra!\nInvite Code: " + code + "\nInvite Link: " + link;
        new AlertDialog.Builder(a)
                .setTitle("Invite to " + roomName)
                .setMessage("Share this code or link with classmates:\n\nCode: " + code + "\nLink: " + link)
                .setPositiveButton("Share…", (d, w) -> {
                    Intent send = new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, shareText);
                    a.startActivity(Intent.createChooser(send, "Share invite"));
                })
                .setNeutralButton("Copy", (d, w) -> {
                    ClipboardManager cm = (ClipboardManager) a.getSystemService(Context.CLIPBOARD_SERVICE);
                    if (cm != null) cm.setPrimaryClip(ClipData.newPlainText("Semestra Invite", shareText));
                    Toast.makeText(a, "Invite copied!", Toast.LENGTH_SHORT).show();
                })
                .setNegativeButton("Close", null)
                .show();
    }

    private static String formatShortTime(String iso) {
        if (iso == null || iso.length() < 16) return "";
        return iso.substring(0, 10) + " " + iso.substring(11, 16);
    }

    private static String formatSeen(String iso) {
        if (iso == null || iso.isEmpty() || "null".equals(iso)) return "last seen recently";
        try {
            String clean = iso.replace("Z", "+00:00");
            int dot = clean.indexOf('.');
            if (dot > 0) {
                int plus = clean.indexOf('+', dot);
                clean = clean.substring(0, dot) + (plus > 0 ? clean.substring(plus) : "+00:00");
            }
            SimpleDateFormat sdf = new SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US);
            sdf.setTimeZone(TimeZone.getTimeZone("UTC"));
            Date d = sdf.parse(clean);
            if (d != null) {
                long diffMin = (System.currentTimeMillis() - d.getTime()) / 60000L;
                if (diffMin < 5) return "Online now";
                if (diffMin < 60) return "last seen " + diffMin + "m ago";
                if (diffMin < 1440) return "last seen " + (diffMin / 60) + "h ago";
            }
        } catch (Exception ignored) { }
        return "last seen recently";
    }
}
