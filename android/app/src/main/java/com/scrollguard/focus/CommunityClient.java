package com.scrollguard.focus;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

/** Supabase-backed Community, @Username, Members, Reactions, and Private DM Chat client. */
final class CommunityClient {
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final int CONNECT_TIMEOUT_MS = 12_000;
    private static final int READ_TIMEOUT_MS = 20_000;
    private static final String CODE_CHARS = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789";
    private static final SecureRandom RNG = new SecureRandom();
    private static final String KEY_USERNAME = "community_username";
    private static final Pattern USERNAME_RE = Pattern.compile("^[a-z0-9_]{3,20}$");

    interface ListCallback { void onResult(boolean ok, String message, JSONArray items); }
    interface ItemCallback { void onResult(boolean ok, String message, JSONObject item); }
    interface ActionCallback { void onResult(boolean ok, String message); }

    private CommunityClient() { }

    // -------------------------------------------------------------------------
    // Unique @Username / Nickname
    // -------------------------------------------------------------------------

    static String cachedUsername(Context context) {
        return Prefs.get(context.getApplicationContext()).getString(KEY_USERNAME, "").trim();
    }

    static String normalizeUsername(String raw) {
        if (raw == null) return "";
        return raw.trim().replaceFirst("^@+", "").toLowerCase(Locale.ROOT);
    }

    static boolean isValidUsername(String normalized) {
        return normalized != null && USERNAME_RE.matcher(normalized).matches();
    }

    static void syncMyUsername(Context context, ActionCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String uid = SupabaseClient.userId(app);
            if (token.isEmpty() || uid.isEmpty()) { postAction(cb, false, ""); return; }
            try {
                HttpResult res = req(app, "GET",
                        "/rest/v1/profiles?id=eq." + URLEncoder.encode(uid, "UTF-8") + "&select=username",
                        token, null, null);
                if (res.code >= 200 && res.code < 300) {
                    JSONArray arr = new JSONArray(res.body.isEmpty() ? "[]" : res.body);
                    String u = arr.length() > 0 ? arr.optJSONObject(0).optString("username", "").trim() : "";
                    if (!u.isEmpty() && !"null".equals(u)) {
                        Prefs.get(app).edit().putString(KEY_USERNAME, u).apply();
                        postAction(cb, true, u);
                        return;
                    }
                }
                postAction(cb, false, "");
            } catch (Exception e) {
                postAction(cb, false, "");
            }
        });
    }

    static void claimUsername(Context context, String raw, ActionCallback cb) {
        Context app = context.getApplicationContext();
        String u = normalizeUsername(raw);
        if (!isValidUsername(u)) {
            postAction(cb, false, "Use 3–20 lowercase letters, numbers, or underscores (_).");
            return;
        }
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String uid = SupabaseClient.userId(app);
            if (token.isEmpty() || uid.isEmpty()) { postAction(cb, false, "Sign in first."); return; }
            try {
                JSONObject patch = new JSONObject().put("username", u);
                HttpResult res = req(app, "PATCH",
                        "/rest/v1/profiles?id=eq." + URLEncoder.encode(uid, "UTF-8"),
                        token, patch.toString(), "return=representation");
                if (res.code >= 200 && res.code < 300) {
                    Prefs.get(app).edit().putString(KEY_USERNAME, u).apply();
                    postAction(cb, true, "@" + u + " is yours!");
                } else {
                    String err = parseErr(res);
                    if (res.code == 409 || err.toLowerCase(Locale.ROOT).contains("unique")
                            || err.toLowerCase(Locale.ROOT).contains("duplicate")) {
                        err = "@" + u + " is already taken. Try another nickname!";
                    }
                    postAction(cb, false, err);
                }
            } catch (Exception e) {
                postAction(cb, false, "Network error: " + e.getMessage());
            }
        });
    }

    static String activeSenderLabel(Context app) {
        String u = cachedUsername(app);
        if (!u.isEmpty()) return "@" + u;
        String name = SupabaseClient.userName(app);
        if (!name.isEmpty()) return name;
        String email = SupabaseClient.userEmail(app);
        return email.isEmpty() ? "Student" : email;
    }

    // -------------------------------------------------------------------------
    // Communities & Sub-Groups
    // -------------------------------------------------------------------------

    static String extractInviteCode(String raw) {
        if (raw == null) return "";
        String s = raw.trim();
        if (s.isEmpty()) return "";
        if (s.contains("://") || s.contains("code=")) {
            try {
                Uri u = Uri.parse(s);
                String c = u.getQueryParameter("code");
                if (c != null && !c.trim().isEmpty()) return c.trim().toUpperCase(Locale.ROOT);
            } catch (Exception ignored) { }
        }
        return s.replaceAll("[^A-Za-z0-9_-]", "").toUpperCase(Locale.ROOT);
    }

    static String inviteLink(String code) {
        return "semestra://join?code=" + (code == null ? "" : code.trim().toUpperCase(Locale.ROOT));
    }

    private static String generateCode() {
        StringBuilder sb = new StringBuilder("SEM");
        for (int i = 0; i < 5; i++) sb.append(CODE_CHARS.charAt(RNG.nextInt(CODE_CHARS.length())));
        return sb.toString();
    }

    static void listCommunities(Context context, ListCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            if (token.isEmpty()) { postList(cb, false, "Sign in to join communities and chat.", new JSONArray()); return; }
            try {
                HttpResult commRes = req(app, "GET", "/rest/v1/communities?select=*&order=created_at.desc&limit=120", token, null, null);
                if (commRes.code < 200 || commRes.code >= 300) { postList(cb, false, parseErr(commRes), new JSONArray()); return; }
                HttpResult memRes = req(app, "GET", "/rest/v1/community_members?select=community_id,user_id,role,last_read_at,is_muted", token, null, null);
                HttpResult msgRes = req(app, "GET", "/rest/v1/community_messages?select=community_id,sender_name,body,created_at,attachment_title&order=created_at.desc&limit=300", token, null, null);
                JSONArray comms = new JSONArray(commRes.body.isEmpty() ? "[]" : commRes.body);
                JSONArray mems = (memRes.code >= 200 && memRes.code < 300 && !memRes.body.isEmpty()) ? new JSONArray(memRes.body) : new JSONArray();
                JSONArray recentMsgs = (msgRes.code >= 200 && msgRes.code < 300 && !msgRes.body.isEmpty()) ? new JSONArray(msgRes.body) : new JSONArray();
                String myUid = SupabaseClient.userId(app);
                Map<String, String> myRoles = new HashMap<>();
                Map<String, String> myLastRead = new HashMap<>();
                Map<String, Boolean> myMuted = new HashMap<>();
                Map<String, Integer> counts = new HashMap<>();
                for (int i = 0; i < mems.length(); i++) {
                    JSONObject m = mems.optJSONObject(i);
                    if (m == null) continue;
                    String cid = m.optString("community_id");
                    counts.put(cid, counts.getOrDefault(cid, 0) + 1);
                    if (myUid.equals(m.optString("user_id"))) {
                        myRoles.put(cid, m.optString("role", "member"));
                        myLastRead.put(cid, m.optString("last_read_at", ""));
                        myMuted.put(cid, m.optBoolean("is_muted", false));
                    }
                }
                Map<String, JSONObject> latestMsgByComm = new HashMap<>();
                Map<String, Integer> unreadByComm = new HashMap<>();
                for (int i = 0; i < recentMsgs.length(); i++) {
                    JSONObject rm = recentMsgs.optJSONObject(i);
                    if (rm == null) continue;
                    String cid = rm.optString("community_id");
                    if (!latestMsgByComm.containsKey(cid)) latestMsgByComm.put(cid, rm);
                    String lr = myLastRead.getOrDefault(cid, "");
                    String created = rm.optString("created_at", "");
                    if (!lr.isEmpty() && !created.isEmpty() && created.compareTo(lr) > 0) {
                        unreadByComm.put(cid, unreadByComm.getOrDefault(cid, 0) + 1);
                    }
                }
                for (int i = 0; i < comms.length(); i++) {
                    JSONObject c = comms.optJSONObject(i);
                    if (c == null) continue;
                    String cid = c.optString("id");
                    String role = myRoles.get(cid);
                    c.put("_joined", role != null);
                    c.put("_my_role", role == null ? "" : role);
                    c.put("_member_count", counts.getOrDefault(cid, 0));
                    c.put("_muted", Boolean.TRUE.equals(myMuted.get(cid)));
                    c.put("_unread_count", role != null ? unreadByComm.getOrDefault(cid, 0) : 0);
                    JSONObject lm = latestMsgByComm.get(cid);
                    if (lm != null) {
                        String preview = lm.optString("sender_name") + ": "
                                + (!lm.optString("attachment_title", "").isEmpty() ? "📄 " + lm.optString("attachment_title") : lm.optString("body"));
                        c.put("_last_msg", preview);
                        c.put("_last_at", lm.optString("created_at", ""));
                    }
                }
                postList(cb, true, "Loaded " + comms.length(), comms);
            } catch (Exception e) {
                postList(cb, false, "Network error: " + e.getMessage(), new JSONArray());
            }
        });
    }

    static void createCommunity(Context context, String name, String description, String kind,
                                String parentId, boolean isPublic, String college, ItemCallback cb) {
        createCommunity(context, name, description, kind, parentId, isPublic, false, college, cb);
    }

    static void createCommunity(Context context, String name, String description, String kind,
                                String parentId, boolean isPublic, boolean isBroadcast, String college, ItemCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String uid = SupabaseClient.userId(app);
            if (token.isEmpty() || uid.isEmpty()) { postItem(cb, false, "Sign in first.", null); return; }
            try {
                String code = generateCode();
                JSONObject body = new JSONObject()
                        .put("name", name.trim())
                        .put("description", description == null ? "" : description.trim())
                        .put("kind", "group".equals(kind) ? "group" : "community")
                        .put("invite_code", code)
                        .put("is_public", isPublic)
                        .put("is_broadcast", isBroadcast)
                        .put("college", college == null ? "" : college.trim())
                        .put("created_by", uid);
                if (parentId != null && !parentId.isEmpty()) body.put("parent_id", parentId);
                HttpResult res = req(app, "POST", "/rest/v1/communities", token, body.toString(), "return=representation");
                if (res.code < 200 || res.code >= 300) { postItem(cb, false, parseErr(res), null); return; }
                JSONArray arr = new JSONArray(res.body.isEmpty() ? "[]" : res.body);
                JSONObject created = arr.length() > 0 ? arr.optJSONObject(0) : null;
                if (created == null) { postItem(cb, false, "Could not create community.", null); return; }
                req(app, "POST", "/rest/v1/community_members", token,
                        new JSONObject().put("community_id", created.optString("id")).put("user_id", uid).put("role", "owner").toString(),
                        "return=minimal");
                created.put("_joined", true);
                created.put("_my_role", "owner");
                created.put("_member_count", 1);
                postItem(cb, true, "Created! Invite code: " + code, created);
            } catch (Exception e) {
                postItem(cb, false, "Create error: " + e.getMessage(), null);
            }
        });
    }

    static void joinByCode(Context context, String rawCodeOrLink, ItemCallback cb) {
        Context app = context.getApplicationContext();
        String code = extractInviteCode(rawCodeOrLink);
        if (code.length() < 4) { postItem(cb, false, "Enter a valid invite code or semestra://join link.", null); return; }
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            if (token.isEmpty()) { postItem(cb, false, "Sign in first to join.", null); return; }
            try {
                HttpResult res = req(app, "POST", "/rest/v1/rpc/join_community_by_code", token,
                        new JSONObject().put("p_code", code).toString(), null);
                if (res.code >= 200 && res.code < 300) {
                    JSONObject row = parseObj(res.body);
                    row.put("_joined", true);
                    row.put("_my_role", "member");
                    postJoinNotice(app, token, row.optString("id"));
                    postItem(cb, true, "Joined " + row.optString("name", "community") + " as " + activeSenderLabel(app) + "!", row);
                } else {
                    postItem(cb, false, parseErr(res), null);
                }
            } catch (Exception e) {
                postItem(cb, false, "Join error: " + e.getMessage(), null);
            }
        });
    }

    static void joinPublic(Context context, String communityId, ActionCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String uid = SupabaseClient.userId(app);
            if (token.isEmpty() || uid.isEmpty()) { postAction(cb, false, "Sign in first."); return; }
            try {
                JSONObject body = new JSONObject().put("community_id", communityId).put("user_id", uid).put("role", "member");
                HttpResult res = req(app, "POST", "/rest/v1/community_members?on_conflict=community_id,user_id",
                        token, body.toString(), "resolution=merge-duplicates,return=minimal");
                if (res.code >= 200 && res.code < 300) {
                    postJoinNotice(app, token, communityId);
                    postAction(cb, true, "Joined as " + activeSenderLabel(app) + "!");
                } else {
                    postAction(cb, false, parseErr(res));
                }
            } catch (Exception e) {
                postAction(cb, false, "Join failed: " + e.getMessage());
            }
        });
    }

    private static void postJoinNotice(Context app, String token, String communityId) {
        String uid = SupabaseClient.userId(app);
        if (uid.isEmpty() || communityId == null || communityId.isEmpty()) return;
        try {
            JSONObject msg = new JSONObject()
                    .put("community_id", communityId)
                    .put("sender_id", uid)
                    .put("sender_name", activeSenderLabel(app))
                    .put("body", activeSenderLabel(app) + " joined the community")
                    .put("message_type", "system");
            req(app, "POST", "/rest/v1/community_messages", token, msg.toString(), "return=minimal");
        } catch (Throwable ignored) { }
    }

    static void leaveCommunity(Context context, String communityId, ActionCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String uid = SupabaseClient.userId(app);
            if (token.isEmpty() || uid.isEmpty()) { postAction(cb, false, "Sign in first."); return; }
            try {
                String path = "/rest/v1/community_members?community_id=eq." + URLEncoder.encode(communityId, "UTF-8")
                        + "&user_id=eq." + URLEncoder.encode(uid, "UTF-8");
                HttpResult res = req(app, "DELETE", path, token, null, null);
                if (res.code >= 200 && res.code < 300) postAction(cb, true, "Left group.");
                else postAction(cb, false, parseErr(res));
            } catch (Exception e) {
                postAction(cb, false, "Leave failed: " + e.getMessage());
            }
        });
    }

    static void fetchMembers(Context context, String communityId, ListCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            if (token.isEmpty()) { postList(cb, false, "Sign in first.", new JSONArray()); return; }
            try {
                HttpResult res = req(app, "POST", "/rest/v1/rpc/get_community_members", token,
                        new JSONObject().put("p_community_id", communityId).toString(), null);
                if (res.code >= 200 && res.code < 300) postList(cb, true, "OK", new JSONArray(res.body.isEmpty() ? "[]" : res.body));
                else postList(cb, false, parseErr(res), new JSONArray());
            } catch (Exception e) {
                postList(cb, false, "Members error: " + e.getMessage(), new JSONArray());
            }
        });
    }

    static void fetchMessages(Context context, String communityId, ListCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            if (token.isEmpty()) { postList(cb, false, "Sign in first.", new JSONArray()); return; }
            try {
                String path = "/rest/v1/community_messages?community_id=eq." + URLEncoder.encode(communityId, "UTF-8")
                        + "&select=*&order=created_at.asc&limit=120";
                HttpResult res = req(app, "GET", path, token, null, null);
                if (res.code >= 200 && res.code < 300) postList(cb, true, "OK", new JSONArray(res.body.isEmpty() ? "[]" : res.body));
                else postList(cb, false, parseErr(res), new JSONArray());
            } catch (Exception e) {
                postList(cb, false, "Network error: " + e.getMessage(), new JSONArray());
            }
        });
    }

    static void sendMessage(Context context, String communityId, String bodyText,
                            String replyToId, String replyPreview, ItemCallback cb) {
        sendMessageRich(context, communityId, bodyText, replyToId, replyPreview, null, null, null, null, cb);
    }

    static void sendMessageRich(Context context, String communityId, String bodyText,
                                String replyToId, String replyPreview,
                                String attachmentDocId, String attachmentTitle,
                                JSONObject pollJson, String forwardedFrom, ItemCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String uid = SupabaseClient.userId(app);
            if (token.isEmpty() || uid.isEmpty()) { postItem(cb, false, "Sign in first.", null); return; }
            try {
                JSONObject body = new JSONObject()
                        .put("community_id", communityId)
                        .put("sender_id", uid)
                        .put("sender_name", activeSenderLabel(app))
                        .put("body", bodyText.trim())
                        .put("reply_preview", replyPreview == null ? "" : replyPreview);
                if (replyToId != null && !replyToId.isEmpty()) body.put("reply_to_id", replyToId);
                if (attachmentDocId != null && !attachmentDocId.isEmpty()) {
                    body.put("attachment_doc_id", attachmentDocId);
                    body.put("attachment_title", attachmentTitle == null ? "PDF" : attachmentTitle);
                }
                if (pollJson != null) {
                    body.put("poll_json", pollJson);
                    body.put("message_type", "poll");
                }
                if (forwardedFrom != null && !forwardedFrom.isEmpty()) {
                    body.put("forwarded_from", forwardedFrom);
                }
                HttpResult res = req(app, "POST", "/rest/v1/community_messages", token, body.toString(), "return=representation");
                if (res.code >= 200 && res.code < 300) {
                    JSONArray arr = new JSONArray(res.body.isEmpty() ? "[]" : res.body);
                    postItem(cb, true, "Sent", arr.length() > 0 ? arr.optJSONObject(0) : null);
                } else {
                    postItem(cb, false, parseErr(res), null);
                }
            } catch (Exception e) {
                postItem(cb, false, "Send failed: " + e.getMessage(), null);
            }
        });
    }

    static void votePoll(Context context, String messageId, JSONObject currentPoll, int optionIdx, ActionCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String uid = SupabaseClient.userId(app);
            if (token.isEmpty() || uid.isEmpty()) { postAction(cb, false, "Sign in first."); return; }
            try {
                JSONObject updated = new JSONObject(currentPoll.toString());
                JSONObject votes = updated.optJSONObject("votes");
                if (votes == null) votes = new JSONObject();
                votes.put(uid, optionIdx);
                updated.put("votes", votes);
                String path = "/rest/v1/community_messages?id=eq." + URLEncoder.encode(messageId, "UTF-8");
                HttpResult res = req(app, "PATCH", path, token,
                        new JSONObject().put("poll_json", updated).toString(), "return=minimal");
                if (res.code >= 200 && res.code < 300) postAction(cb, true, "Voted!");
                else postAction(cb, false, parseErr(res));
            } catch (Exception e) {
                postAction(cb, false, "Vote failed: " + e.getMessage());
            }
        });
    }

    static void markCommunityRead(Context context, String communityId) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String uid = SupabaseClient.userId(app);
            if (token.isEmpty() || uid.isEmpty()) return;
            try {
                String path = "/rest/v1/community_members?community_id=eq." + URLEncoder.encode(communityId, "UTF-8")
                        + "&user_id=eq." + URLEncoder.encode(uid, "UTF-8");
                req(app, "PATCH", path, token,
                        new JSONObject().put("last_read_at", java.time.Instant.now().toString()).toString(), "return=minimal");
            } catch (Throwable ignored) { }
        });
    }

    static void toggleMuteCommunity(Context context, String communityId, boolean mute, ActionCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String uid = SupabaseClient.userId(app);
            if (token.isEmpty() || uid.isEmpty()) { postAction(cb, false, "Sign in first."); return; }
            try {
                String path = "/rest/v1/community_members?community_id=eq." + URLEncoder.encode(communityId, "UTF-8")
                        + "&user_id=eq." + URLEncoder.encode(uid, "UTF-8");
                HttpResult res = req(app, "PATCH", path, token, new JSONObject().put("is_muted", mute).toString(), "return=minimal");
                if (res.code >= 200 && res.code < 300) postAction(cb, true, mute ? "Notifications muted" : "Notifications unmuted");
                else postAction(cb, false, parseErr(res));
            } catch (Exception e) {
                postAction(cb, false, "Failed: " + e.getMessage());
            }
        });
    }

    static void updateRoomSettings(Context context, String communityId, boolean isBroadcast, int slowModeSecs, ActionCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            if (token.isEmpty()) { postAction(cb, false, "Sign in first."); return; }
            try {
                String path = "/rest/v1/communities?id=eq." + URLEncoder.encode(communityId, "UTF-8");
                JSONObject patch = new JSONObject().put("is_broadcast", isBroadcast).put("slow_mode_seconds", slowModeSecs);
                HttpResult res = req(app, "PATCH", path, token, patch.toString(), "return=minimal");
                if (res.code >= 200 && res.code < 300) postAction(cb, true, "Channel settings updated.");
                else postAction(cb, false, parseErr(res));
            } catch (Exception e) {
                postAction(cb, false, "Update failed: " + e.getMessage());
            }
        });
    }

    static void fetchProfileCard(Context context, String userId, ItemCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            if (token.isEmpty()) { postItem(cb, false, "Sign in first.", null); return; }
            try {
                HttpResult res = req(app, "POST", "/rest/v1/rpc/get_user_profile_card", token,
                        new JSONObject().put("p_user_id", userId).toString(), null);
                if (res.code >= 200 && res.code < 300) {
                    JSONArray arr = new JSONArray(res.body.isEmpty() ? "[]" : res.body);
                    postItem(cb, arr.length() > 0, arr.length() > 0 ? "OK" : "Profile not found", arr.length() > 0 ? arr.optJSONObject(0) : null);
                } else {
                    postItem(cb, false, parseErr(res), null);
                }
            } catch (Exception e) {
                postItem(cb, false, "Error: " + e.getMessage(), null);
            }
        });
    }

    static void updateBioAndSeen(Context context, String bio) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String uid = SupabaseClient.userId(app);
            if (token.isEmpty() || uid.isEmpty()) return;
            try {
                JSONObject patch = new JSONObject().put("last_seen_at", java.time.Instant.now().toString());
                if (bio != null) patch.put("bio", bio.trim());
                req(app, "PATCH", "/rest/v1/profiles?id=eq." + URLEncoder.encode(uid, "UTF-8"),
                        token, patch.toString(), "return=minimal");
            } catch (Throwable ignored) { }
        });
    }

    static void saveToSavedMessages(Context context, String bodyText, String attachmentDocId,
                                    String attachmentTitle, String sourceLabel, ActionCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String uid = SupabaseClient.userId(app);
            if (token.isEmpty() || uid.isEmpty()) { postAction(cb, false, "Sign in first."); return; }
            try {
                JSONObject row = new JSONObject()
                        .put("user_id", uid)
                        .put("body", bodyText == null ? "" : bodyText.trim())
                        .put("attachment_title", attachmentTitle == null ? "" : attachmentTitle)
                        .put("source_label", sourceLabel == null ? "" : sourceLabel);
                if (attachmentDocId != null && !attachmentDocId.isEmpty()) row.put("attachment_doc_id", attachmentDocId);
                HttpResult res = req(app, "POST", "/rest/v1/saved_messages", token, row.toString(), "return=minimal");
                if (res.code >= 200 && res.code < 300) postAction(cb, true, "Saved to Saved Messages!");
                else postAction(cb, false, parseErr(res));
            } catch (Exception e) {
                postAction(cb, false, "Save failed: " + e.getMessage());
            }
        });
    }

    static void fetchSavedMessages(Context context, ListCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            if (token.isEmpty()) { postList(cb, false, "Sign in first.", new JSONArray()); return; }
            try {
                HttpResult res = req(app, "GET", "/rest/v1/saved_messages?select=*&order=created_at.asc&limit=150", token, null, null);
                if (res.code >= 200 && res.code < 300) postList(cb, true, "OK", new JSONArray(res.body.isEmpty() ? "[]" : res.body));
                else postList(cb, false, parseErr(res), new JSONArray());
            } catch (Exception e) {
                postList(cb, false, "Error: " + e.getMessage(), new JSONArray());
            }
        });
    }

    static void deleteSavedMessage(Context context, String id, ActionCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            if (token.isEmpty()) { postAction(cb, false, "Sign in first."); return; }
            try {
                HttpResult res = req(app, "DELETE", "/rest/v1/saved_messages?id=eq." + URLEncoder.encode(id, "UTF-8"), token, null, null);
                if (res.code >= 200 && res.code < 300) postAction(cb, true, "Removed.");
                else postAction(cb, false, parseErr(res));
            } catch (Exception e) {
                postAction(cb, false, "Delete failed: " + e.getMessage());
            }
        });
    }

    static void blockUser(Context context, String targetUserId, ActionCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String uid = SupabaseClient.userId(app);
            if (token.isEmpty() || uid.isEmpty()) { postAction(cb, false, "Sign in first."); return; }
            try {
                JSONObject row = new JSONObject().put("blocker_id", uid).put("blocked_id", targetUserId);
                HttpResult res = req(app, "POST", "/rest/v1/user_blocks?on_conflict=blocker_id,blocked_id",
                        token, row.toString(), "resolution=merge-duplicates,return=minimal");
                if (res.code >= 200 && res.code < 300) postAction(cb, true, "User blocked.");
                else postAction(cb, false, parseErr(res));
            } catch (Exception e) {
                postAction(cb, false, "Block failed: " + e.getMessage());
            }
        });
    }

    static void markDmRead(Context context, String threadId) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String uid = SupabaseClient.userId(app);
            if (token.isEmpty() || uid.isEmpty()) return;
            try {
                String path = "/rest/v1/dm_messages?thread_id=eq." + URLEncoder.encode(threadId, "UTF-8")
                        + "&sender_id=neq." + URLEncoder.encode(uid, "UTF-8")
                        + "&read_at=is.null";
                req(app, "PATCH", path, token,
                        new JSONObject().put("read_at", java.time.Instant.now().toString()).toString(), "return=minimal");
            } catch (Throwable ignored) { }
        });
    }

    static void sendDmMessageRich(Context context, String threadId, String bodyText,
                                  String attachmentDocId, String attachmentTitle,
                                  String forwardedFrom, ItemCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String uid = SupabaseClient.userId(app);
            if (token.isEmpty() || uid.isEmpty()) { postItem(cb, false, "Sign in first.", null); return; }
            try {
                JSONObject body = new JSONObject()
                        .put("thread_id", threadId)
                        .put("sender_id", uid)
                        .put("sender_username", activeSenderLabel(app))
                        .put("body", bodyText.trim());
                if (attachmentDocId != null && !attachmentDocId.isEmpty()) {
                    body.put("attachment_doc_id", attachmentDocId);
                    body.put("attachment_title", attachmentTitle == null ? "PDF" : attachmentTitle);
                }
                if (forwardedFrom != null && !forwardedFrom.isEmpty()) body.put("forwarded_from", forwardedFrom);
                HttpResult res = req(app, "POST", "/rest/v1/dm_messages", token, body.toString(), "return=representation");
                if (res.code >= 200 && res.code < 300) {
                    JSONArray arr = new JSONArray(res.body.isEmpty() ? "[]" : res.body);
                    postItem(cb, true, "Sent", arr.length() > 0 ? arr.optJSONObject(0) : null);
                } else {
                    postItem(cb, false, parseErr(res), null);
                }
            } catch (Exception e) {
                postItem(cb, false, "Send failed: " + e.getMessage(), null);
            }
        });
    }

    static void editMessage(Context context, String messageId, String newBody, ActionCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            if (token.isEmpty()) { postAction(cb, false, "Sign in first."); return; }
            try {
                String path = "/rest/v1/community_messages?id=eq." + URLEncoder.encode(messageId, "UTF-8");
                HttpResult res = req(app, "PATCH", path, token, new JSONObject().put("body", newBody.trim()).toString(), "return=minimal");
                if (res.code >= 200 && res.code < 300) postAction(cb, true, "Edited.");
                else postAction(cb, false, parseErr(res));
            } catch (Exception e) {
                postAction(cb, false, "Edit failed: " + e.getMessage());
            }
        });
    }

    static void toggleReaction(Context context, String messageId, JSONObject currentReactions,
                               String emoji, ActionCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String uid = SupabaseClient.userId(app);
            if (token.isEmpty() || uid.isEmpty()) { postAction(cb, false, "Sign in first."); return; }
            try {
                JSONObject updated = currentReactions == null ? new JSONObject() : new JSONObject(currentReactions.toString());
                JSONArray list = updated.optJSONArray(emoji);
                JSONArray next = new JSONArray();
                boolean removed = false;
                if (list != null) {
                    for (int i = 0; i < list.length(); i++) {
                        String u = list.optString(i);
                        if (uid.equals(u)) removed = true;
                        else next.put(u);
                    }
                }
                if (!removed) next.put(uid);
                if (next.length() == 0) updated.remove(emoji);
                else updated.put(emoji, next);

                String path = "/rest/v1/community_messages?id=eq." + URLEncoder.encode(messageId, "UTF-8");
                HttpResult res = req(app, "PATCH", path, token,
                        new JSONObject().put("reactions", updated).toString(), "return=minimal");
                if (res.code >= 200 && res.code < 300) postAction(cb, true, "Reacted");
                else postAction(cb, false, parseErr(res));
            } catch (Exception e) {
                postAction(cb, false, "Reaction failed: " + e.getMessage());
            }
        });
    }

    static void togglePin(Context context, String messageId, boolean pin, ActionCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            if (token.isEmpty()) { postAction(cb, false, "Sign in first."); return; }
            try {
                String path = "/rest/v1/community_messages?id=eq." + URLEncoder.encode(messageId, "UTF-8");
                HttpResult res = req(app, "PATCH", path, token, new JSONObject().put("is_pinned", pin).toString(), "return=minimal");
                if (res.code >= 200 && res.code < 300) postAction(cb, true, pin ? "Pinned!" : "Unpinned.");
                else postAction(cb, false, parseErr(res));
            } catch (Exception e) {
                postAction(cb, false, "Pin failed: " + e.getMessage());
            }
        });
    }

    static void deleteMessage(Context context, String messageId, ActionCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            if (token.isEmpty()) { postAction(cb, false, "Sign in first."); return; }
            try {
                String path = "/rest/v1/community_messages?id=eq." + URLEncoder.encode(messageId, "UTF-8");
                HttpResult res = req(app, "DELETE", path, token, null, null);
                if (res.code >= 200 && res.code < 300) postAction(cb, true, "Deleted message.");
                else postAction(cb, false, parseErr(res));
            } catch (Exception e) {
                postAction(cb, false, "Delete failed: " + e.getMessage());
            }
        });
    }

    // -------------------------------------------------------------------------
    // Direct Private Chats (Search @username -> Request -> Accept -> Chat)
    // -------------------------------------------------------------------------

    static void searchUsers(Context context, String query, ListCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            if (token.isEmpty()) { postList(cb, false, "Sign in first.", new JSONArray()); return; }
            try {
                HttpResult res = req(app, "POST", "/rest/v1/rpc/search_users_by_username", token,
                        new JSONObject().put("p_query", query == null ? "" : query.trim()).toString(), null);
                if (res.code >= 200 && res.code < 300) postList(cb, true, "OK", new JSONArray(res.body.isEmpty() ? "[]" : res.body));
                else postList(cb, false, parseErr(res), new JSONArray());
            } catch (Exception e) {
                postList(cb, false, "Search error: " + e.getMessage(), new JSONArray());
            }
        });
    }

    static void listDmThreads(Context context, ListCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            if (token.isEmpty()) { postList(cb, false, "Sign in first.", new JSONArray()); return; }
            try {
                HttpResult res = req(app, "GET", "/rest/v1/dm_requests?select=*&order=updated_at.desc&limit=80", token, null, null);
                if (res.code >= 200 && res.code < 300) postList(cb, true, "OK", new JSONArray(res.body.isEmpty() ? "[]" : res.body));
                else postList(cb, false, parseErr(res), new JSONArray());
            } catch (Exception e) {
                postList(cb, false, "DM load error: " + e.getMessage(), new JSONArray());
            }
        });
    }

    static void sendDmRequest(Context context, String recipientId, String recipientUsername, ActionCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String uid = SupabaseClient.userId(app);
            if (token.isEmpty() || uid.isEmpty()) { postAction(cb, false, "Sign in first."); return; }
            try {
                String myU = cachedUsername(app);
                if (myU.isEmpty()) myU = activeSenderLabel(app).replaceFirst("^@", "");
                JSONObject body = new JSONObject()
                        .put("requester_id", uid)
                        .put("recipient_id", recipientId)
                        .put("requester_username", myU)
                        .put("recipient_username", normalizeUsername(recipientUsername))
                        .put("status", "pending");
                HttpResult res = req(app, "POST", "/rest/v1/dm_requests", token, body.toString(), "return=representation");
                if (res.code >= 200 && res.code < 300) {
                    postAction(cb, true, "Chat request sent to @" + normalizeUsername(recipientUsername) + "!");
                } else {
                    String err = parseErr(res);
                    if (res.code == 409 || err.toLowerCase(Locale.ROOT).contains("duplicate")) {
                        err = "A chat request with @" + normalizeUsername(recipientUsername) + " already exists.";
                    }
                    postAction(cb, false, err);
                }
            } catch (Exception e) {
                postAction(cb, false, "Request failed: " + e.getMessage());
            }
        });
    }

    static void respondDmRequest(Context context, String requestId, boolean accept, ActionCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            if (token.isEmpty()) { postAction(cb, false, "Sign in first."); return; }
            try {
                String path = "/rest/v1/dm_requests?id=eq." + URLEncoder.encode(requestId, "UTF-8");
                JSONObject patch = new JSONObject().put("status", accept ? "accepted" : "declined");
                HttpResult res = req(app, "PATCH", path, token, patch.toString(), "return=minimal");
                if (res.code >= 200 && res.code < 300) {
                    postAction(cb, true, accept ? "Chat request accepted!" : "Request declined.");
                } else {
                    postAction(cb, false, parseErr(res));
                }
            } catch (Exception e) {
                postAction(cb, false, "Update failed: " + e.getMessage());
            }
        });
    }

    static void fetchDmMessages(Context context, String threadId, ListCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            if (token.isEmpty()) { postList(cb, false, "Sign in first.", new JSONArray()); return; }
            try {
                String path = "/rest/v1/dm_messages?thread_id=eq." + URLEncoder.encode(threadId, "UTF-8")
                        + "&select=*&order=created_at.asc&limit=120";
                HttpResult res = req(app, "GET", path, token, null, null);
                if (res.code >= 200 && res.code < 300) postList(cb, true, "OK", new JSONArray(res.body.isEmpty() ? "[]" : res.body));
                else postList(cb, false, parseErr(res), new JSONArray());
            } catch (Exception e) {
                postList(cb, false, "Network error: " + e.getMessage(), new JSONArray());
            }
        });
    }

    static void sendDmMessage(Context context, String threadId, String bodyText, ItemCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String uid = SupabaseClient.userId(app);
            if (token.isEmpty() || uid.isEmpty()) { postItem(cb, false, "Sign in first.", null); return; }
            try {
                JSONObject body = new JSONObject()
                        .put("thread_id", threadId)
                        .put("sender_id", uid)
                        .put("sender_username", activeSenderLabel(app))
                        .put("body", bodyText.trim());
                HttpResult res = req(app, "POST", "/rest/v1/dm_messages", token, body.toString(), "return=representation");
                if (res.code >= 200 && res.code < 300) {
                    JSONArray arr = new JSONArray(res.body.isEmpty() ? "[]" : res.body);
                    postItem(cb, true, "Sent", arr.length() > 0 ? arr.optJSONObject(0) : null);
                } else {
                    postItem(cb, false, parseErr(res), null);
                }
            } catch (Exception e) {
                postItem(cb, false, "Send failed: " + e.getMessage(), null);
            }
        });
    }

    // -------------------------------------------------------------------------
    // WhatsApp & Instagram Features (Media, View-Once, Starred, Stories, Feed, Follows)
    // -------------------------------------------------------------------------

    static void sendMessageMedia(Context context, String communityId, String bodyText,
                                 String mediaUrl, String mediaType, int durationSec,
                                 int disappearHours, ItemCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String uid = SupabaseClient.userId(app);
            if (token.isEmpty() || uid.isEmpty()) { postItem(cb, false, "Sign in first.", null); return; }
            try {
                JSONObject body = new JSONObject()
                        .put("community_id", communityId)
                        .put("sender_id", uid)
                        .put("sender_name", activeSenderLabel(app))
                        .put("message_type", "text")
                        .put("body", bodyText == null ? "" : bodyText.trim())
                        .put("media_url", mediaUrl == null ? "" : mediaUrl)
                        .put("media_type", mediaType == null ? "" : mediaType)
                        .put("media_duration_sec", Math.max(0, durationSec));
                if (disappearHours > 0) {
                    java.text.SimpleDateFormat iso = new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US);
                    iso.setTimeZone(java.util.TimeZone.getTimeZone("UTC"));
                    body.put("expires_at", iso.format(new java.util.Date(System.currentTimeMillis() + disappearHours * 3600_000L)));
                }
                HttpResult res = req(app, "POST", "/rest/v1/community_messages", token, body.toString(), "return=representation");
                if (res.code >= 200 && res.code < 300) {
                    JSONArray arr = new JSONArray(res.body.isEmpty() ? "[]" : res.body);
                    postItem(cb, true, "Sent", arr.length() > 0 ? arr.optJSONObject(0) : null);
                } else postItem(cb, false, parseErr(res), null);
            } catch (Exception e) {
                postItem(cb, false, "Send failed: " + e.getMessage(), null);
            }
        });
    }

    static void sendDmMessageMedia(Context context, String threadId, String bodyText,
                                   String mediaUrl, String mediaType, int durationSec, ItemCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String uid = SupabaseClient.userId(app);
            if (token.isEmpty() || uid.isEmpty()) { postItem(cb, false, "Sign in first.", null); return; }
            try {
                JSONObject body = new JSONObject()
                        .put("thread_id", threadId)
                        .put("sender_id", uid)
                        .put("sender_username", activeSenderLabel(app))
                        .put("body", bodyText == null ? "" : bodyText.trim())
                        .put("media_url", mediaUrl == null ? "" : mediaUrl)
                        .put("media_type", mediaType == null ? "" : mediaType)
                        .put("media_duration_sec", Math.max(0, durationSec));
                HttpResult res = req(app, "POST", "/rest/v1/dm_messages", token, body.toString(), "return=representation");
                if (res.code >= 200 && res.code < 300) {
                    JSONArray arr = new JSONArray(res.body.isEmpty() ? "[]" : res.body);
                    postItem(cb, true, "Sent", arr.length() > 0 ? arr.optJSONObject(0) : null);
                } else postItem(cb, false, parseErr(res), null);
            } catch (Exception e) {
                postItem(cb, false, "Send failed: " + e.getMessage(), null);
            }
        });
    }

    static void markViewOnceOpened(Context context, boolean isDm, String messageId, JSONArray currentViewedBy, ActionCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String uid = SupabaseClient.userId(app);
            if (token.isEmpty() || uid.isEmpty()) { postAction(cb, false, "Sign in first."); return; }
            try {
                JSONArray next = currentViewedBy == null ? new JSONArray() : new JSONArray(currentViewedBy.toString());
                boolean has = false;
                for (int i = 0; i < next.length(); i++) if (uid.equals(next.optString(i))) has = true;
                if (!has) next.put(uid);
                String table = isDm ? "dm_messages" : "community_messages";
                String path = "/rest/v1/" + table + "?id=eq." + URLEncoder.encode(messageId, "UTF-8");
                HttpResult res = req(app, "PATCH", path, token, new JSONObject().put("viewed_by", next).toString(), "return=minimal");
                postAction(cb, res.code >= 200 && res.code < 300, res.code >= 200 && res.code < 300 ? "Opened" : parseErr(res));
            } catch (Exception e) {
                postAction(cb, false, e.getMessage());
            }
        });
    }

    static void updateRoomDisappearAndRules(Context context, String communityId, int disappearHours, String rulesText, ActionCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            if (token.isEmpty()) { postAction(cb, false, "Sign in first."); return; }
            try {
                String path = "/rest/v1/communities?id=eq." + URLEncoder.encode(communityId, "UTF-8");
                JSONObject patch = new JSONObject()
                        .put("disappear_hours", Math.max(0, disappearHours))
                        .put("rules_text", rulesText == null ? "" : rulesText.trim());
                HttpResult res = req(app, "PATCH", path, token, patch.toString(), "return=minimal");
                postAction(cb, res.code >= 200 && res.code < 300, res.code >= 200 && res.code < 300 ? "Updated" : parseErr(res));
            } catch (Exception e) {
                postAction(cb, false, e.getMessage());
            }
        });
    }

    static void starMessage(Context context, String sourceLabel, String bodyText, String mediaUrl,
                            String mediaType, String docId, String docTitle, ActionCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String uid = SupabaseClient.userId(app);
            if (token.isEmpty() || uid.isEmpty()) { postAction(cb, false, "Sign in first."); return; }
            try {
                JSONObject row = new JSONObject()
                        .put("user_id", uid)
                        .put("source_label", sourceLabel == null ? "" : sourceLabel)
                        .put("body", bodyText == null ? "" : bodyText)
                        .put("media_url", mediaUrl == null ? "" : mediaUrl)
                        .put("media_type", mediaType == null ? "" : mediaType)
                        .put("attachment_doc_id", docId == null ? "" : docId)
                        .put("attachment_title", docTitle == null ? "" : docTitle);
                HttpResult res = req(app, "POST", "/rest/v1/starred_messages", token, row.toString(), "return=minimal");
                postAction(cb, res.code >= 200 && res.code < 300, res.code >= 200 && res.code < 300 ? "Starred ⭐" : parseErr(res));
            } catch (Exception e) {
                postAction(cb, false, e.getMessage());
            }
        });
    }

    static void fetchStarredMessages(Context context, ListCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            if (token.isEmpty()) { postList(cb, false, "Sign in first.", new JSONArray()); return; }
            try {
                HttpResult res = req(app, "GET", "/rest/v1/starred_messages?select=*&order=created_at.desc&limit=80", token, null, null);
                if (res.code >= 200 && res.code < 300) postList(cb, true, "OK", new JSONArray(res.body.isEmpty() ? "[]" : res.body));
                else postList(cb, false, parseErr(res), new JSONArray());
            } catch (Exception e) {
                postList(cb, false, e.getMessage(), new JSONArray());
            }
        });
    }

    static void unstarMessage(Context context, String id, ActionCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            if (token.isEmpty()) { postAction(cb, false, "Sign in first."); return; }
            try {
                HttpResult res = req(app, "DELETE", "/rest/v1/starred_messages?id=eq." + URLEncoder.encode(id, "UTF-8"), token, null, "return=minimal");
                postAction(cb, res.code >= 200 && res.code < 300, res.code >= 200 && res.code < 300 ? "Removed" : parseErr(res));
            } catch (Exception e) {
                postAction(cb, false, e.getMessage());
            }
        });
    }

    static void createStory(Context context, String textContent, String mediaUrl, String bgColor, String subjectTag, ActionCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String uid = SupabaseClient.userId(app);
            if (token.isEmpty() || uid.isEmpty()) { postAction(cb, false, "Sign in first."); return; }
            try {
                JSONObject row = new JSONObject()
                        .put("user_id", uid)
                        .put("username", activeSenderLabel(app).replaceFirst("^@", ""))
                        .put("text_content", textContent == null ? "" : textContent.trim())
                        .put("media_url", mediaUrl == null ? "" : mediaUrl)
                        .put("bg_color", bgColor == null || bgColor.isEmpty() ? "#4f46e5" : bgColor)
                        .put("subject_tag", subjectTag == null || subjectTag.isEmpty() ? "General" : subjectTag);
                HttpResult res = req(app, "POST", "/rest/v1/study_stories", token, row.toString(), "return=minimal");
                postAction(cb, res.code >= 200 && res.code < 300, res.code >= 200 && res.code < 300 ? "Story posted (24h)!" : parseErr(res));
            } catch (Exception e) {
                postAction(cb, false, e.getMessage());
            }
        });
    }

    static void fetchActiveStories(Context context, ListCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            if (token.isEmpty()) { postList(cb, false, "Sign in first.", new JSONArray()); return; }
            try {
                HttpResult res = req(app, "GET", "/rest/v1/study_stories?select=*&order=created_at.desc&limit=40", token, null, null);
                if (res.code >= 200 && res.code < 300) postList(cb, true, "OK", new JSONArray(res.body.isEmpty() ? "[]" : res.body));
                else postList(cb, false, parseErr(res), new JSONArray());
            } catch (Exception e) {
                postList(cb, false, e.getMessage(), new JSONArray());
            }
        });
    }

    static void markStoryViewed(Context context, String storyId, JSONArray viewsJson) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String uid = SupabaseClient.userId(app);
            if (token.isEmpty() || uid.isEmpty()) return;
            try {
                JSONArray next = viewsJson == null ? new JSONArray() : new JSONArray(viewsJson.toString());
                for (int i = 0; i < next.length(); i++) if (uid.equals(next.optString(i))) return;
                next.put(uid);
                req(app, "PATCH", "/rest/v1/study_stories?id=eq." + URLEncoder.encode(storyId, "UTF-8"),
                        token, new JSONObject().put("views_json", next).toString(), "return=minimal");
            } catch (Exception ignored) { }
        });
    }

    static void createStudyPost(Context context, String caption, String subjectTag, String mediaUrl,
                                String docId, String docTitle, ActionCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String uid = SupabaseClient.userId(app);
            if (token.isEmpty() || uid.isEmpty()) { postAction(cb, false, "Sign in first."); return; }
            try {
                JSONObject row = new JSONObject()
                        .put("user_id", uid)
                        .put("username", activeSenderLabel(app).replaceFirst("^@", ""))
                        .put("caption", caption == null ? "" : caption.trim())
                        .put("subject_tag", subjectTag == null || subjectTag.isEmpty() ? "General" : subjectTag)
                        .put("media_url", mediaUrl == null ? "" : mediaUrl)
                        .put("attachment_doc_id", docId == null ? "" : docId)
                        .put("attachment_title", docTitle == null ? "" : docTitle);
                HttpResult res = req(app, "POST", "/rest/v1/study_posts", token, row.toString(), "return=minimal");
                postAction(cb, res.code >= 200 && res.code < 300, res.code >= 200 && res.code < 300 ? "Posted to Study Feed!" : parseErr(res));
            } catch (Exception e) {
                postAction(cb, false, e.getMessage());
            }
        });
    }

    static void fetchStudyPosts(Context context, ListCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            if (token.isEmpty()) { postList(cb, false, "Sign in first.", new JSONArray()); return; }
            try {
                HttpResult res = req(app, "GET", "/rest/v1/study_posts?select=*&order=created_at.desc&limit=50", token, null, null);
                if (res.code >= 200 && res.code < 300) postList(cb, true, "OK", new JSONArray(res.body.isEmpty() ? "[]" : res.body));
                else postList(cb, false, parseErr(res), new JSONArray());
            } catch (Exception e) {
                postList(cb, false, e.getMessage(), new JSONArray());
            }
        });
    }

    static void togglePostReaction(Context context, String postId, String field, JSONArray currentArr, ActionCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String uid = SupabaseClient.userId(app);
            if (token.isEmpty() || uid.isEmpty()) { postAction(cb, false, "Sign in first."); return; }
            try {
                JSONArray next = new JSONArray();
                boolean existed = false;
                if (currentArr != null) {
                    for (int i = 0; i < currentArr.length(); i++) {
                        String id = currentArr.optString(i);
                        if (uid.equals(id)) existed = true;
                        else next.put(id);
                    }
                }
                if (!existed) next.put(uid);
                String path = "/rest/v1/study_posts?id=eq." + URLEncoder.encode(postId, "UTF-8");
                HttpResult res = req(app, "PATCH", path, token, new JSONObject().put(field, next).toString(), "return=minimal");
                postAction(cb, res.code >= 200 && res.code < 300, res.code >= 200 && res.code < 300 ? "OK" : parseErr(res));
            } catch (Exception e) {
                postAction(cb, false, e.getMessage());
            }
        });
    }

    static void fetchPostComments(Context context, String postId, ListCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            if (token.isEmpty()) { postList(cb, false, "Sign in first.", new JSONArray()); return; }
            try {
                String path = "/rest/v1/study_post_comments?post_id=eq." + URLEncoder.encode(postId, "UTF-8") + "&select=*&order=created_at.asc&limit=80";
                HttpResult res = req(app, "GET", path, token, null, null);
                if (res.code >= 200 && res.code < 300) postList(cb, true, "OK", new JSONArray(res.body.isEmpty() ? "[]" : res.body));
                else postList(cb, false, parseErr(res), new JSONArray());
            } catch (Exception e) {
                postList(cb, false, e.getMessage(), new JSONArray());
            }
        });
    }

    static void addPostComment(Context context, String postId, String bodyText, ActionCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String uid = SupabaseClient.userId(app);
            if (token.isEmpty() || uid.isEmpty()) { postAction(cb, false, "Sign in first."); return; }
            try {
                JSONObject row = new JSONObject()
                        .put("post_id", postId)
                        .put("user_id", uid)
                        .put("username", activeSenderLabel(app).replaceFirst("^@", ""))
                        .put("body", bodyText.trim());
                HttpResult res = req(app, "POST", "/rest/v1/study_post_comments", token, row.toString(), "return=minimal");
                postAction(cb, res.code >= 200 && res.code < 300, res.code >= 200 && res.code < 300 ? "Commented!" : parseErr(res));
            } catch (Exception e) {
                postAction(cb, false, e.getMessage());
            }
        });
    }

    static void fetchFollowStats(Context context, String targetUserId, ItemCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String myUid = SupabaseClient.userId(app);
            if (token.isEmpty()) { postItem(cb, false, "Sign in first.", null); return; }
            try {
                String q1 = "/rest/v1/user_follows?following_id=eq." + URLEncoder.encode(targetUserId, "UTF-8") + "&select=follower_id";
                String q2 = "/rest/v1/user_follows?follower_id=eq." + URLEncoder.encode(targetUserId, "UTF-8") + "&select=following_id";
                HttpResult r1 = req(app, "GET", q1, token, null, null);
                HttpResult r2 = req(app, "GET", q2, token, null, null);
                JSONArray followers = (r1.code >= 200 && r1.code < 300) ? new JSONArray(r1.body.isEmpty() ? "[]" : r1.body) : new JSONArray();
                JSONArray following = (r2.code >= 200 && r2.code < 300) ? new JSONArray(r2.body.isEmpty() ? "[]" : r2.body) : new JSONArray();
                boolean iFollow = false;
                for (int i = 0; i < followers.length(); i++) {
                    JSONObject o = followers.optJSONObject(i);
                    if (o != null && myUid.equals(o.optString("follower_id"))) iFollow = true;
                }
                JSONObject out = new JSONObject()
                        .put("followers", followers.length())
                        .put("following", following.length())
                        .put("is_following", iFollow);
                postItem(cb, true, "OK", out);
            } catch (Exception e) {
                postItem(cb, false, e.getMessage(), null);
            }
        });
    }

    static void toggleFollow(Context context, String targetUserId, boolean follow, ActionCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String myUid = SupabaseClient.userId(app);
            if (token.isEmpty() || myUid.isEmpty()) { postAction(cb, false, "Sign in first."); return; }
            try {
                if (follow) {
                    JSONObject row = new JSONObject().put("follower_id", myUid).put("following_id", targetUserId);
                    HttpResult res = req(app, "POST", "/rest/v1/user_follows", token, row.toString(), "resolution=merge-duplicates,return=minimal");
                    postAction(cb, res.code >= 200 && res.code < 300, res.code >= 200 && res.code < 300 ? "Following!" : parseErr(res));
                } else {
                    String path = "/rest/v1/user_follows?follower_id=eq." + URLEncoder.encode(myUid, "UTF-8")
                            + "&following_id=eq." + URLEncoder.encode(targetUserId, "UTF-8");
                    HttpResult res = req(app, "DELETE", path, token, null, "return=minimal");
                    postAction(cb, res.code >= 200 && res.code < 300, res.code >= 200 && res.code < 300 ? "Unfollowed" : parseErr(res));
                }
            } catch (Exception e) {
                postAction(cb, false, e.getMessage());
            }
        });
    }

    // -------------------------------------------------------------------------
    // HTTP Helpers
    // -------------------------------------------------------------------------

    private static final class HttpResult {
        final int code;
        final String body;
        HttpResult(int code, String body) { this.code = code; this.body = body == null ? "" : body; }
    }

    private static HttpResult req(Context app, String method, String path, String token,
                                  String jsonBody, String prefer) throws IOException {
        HttpURLConnection conn = DohHttps.open(new URL(SupabaseClient.projectUrl(app) + path));
        try {
            conn.setRequestMethod(method);
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("apikey", SupabaseClient.anonKey(app));
            conn.setRequestProperty("Authorization", "Bearer " + token);
            if (prefer != null && !prefer.isEmpty()) conn.setRequestProperty("Prefer", prefer);
            if (jsonBody != null) {
                byte[] bytes = jsonBody.getBytes(StandardCharsets.UTF_8);
                conn.setDoOutput(true);
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = conn.getOutputStream()) {
                    out.write(bytes);
                    out.flush();
                }
            }
            int code = conn.getResponseCode();
            InputStream s = (code >= 200 && code < 300) ? conn.getInputStream() : conn.getErrorStream();
            return new HttpResult(code, readUtf8(s));
        } finally {
            conn.disconnect();
        }
    }

    private static String readUtf8(InputStream in) throws IOException {
        if (in == null) return "";
        try (ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        }
    }

    private static JSONObject parseObj(String s) {
        try { return s == null || s.trim().isEmpty() ? new JSONObject() : new JSONObject(s); }
        catch (Exception ignored) { return new JSONObject(); }
    }

    private static String parseErr(HttpResult res) {
        JSONObject j = parseObj(res.body);
        String msg = j.optString("message");
        if (msg.isEmpty()) msg = j.optString("error_description");
        if (msg.isEmpty()) msg = j.optString("error");
        if (!msg.isEmpty()) return msg;
        return "Request failed (HTTP " + res.code + ").";
    }

    private static void postList(ListCallback cb, boolean ok, String msg, JSONArray items) {
        if (cb != null) MAIN.post(() -> cb.onResult(ok, msg, items));
    }

    private static void postItem(ItemCallback cb, boolean ok, String msg, JSONObject item) {
        if (cb != null) MAIN.post(() -> cb.onResult(ok, msg, item));
    }

    private static void postAction(ActionCallback cb, boolean ok, String msg) {
        if (cb != null) MAIN.post(() -> cb.onResult(ok, msg));
    }
}
