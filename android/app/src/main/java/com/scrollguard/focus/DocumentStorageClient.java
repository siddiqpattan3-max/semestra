package com.scrollguard.focus;

import android.content.Context;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Android client for Supabase + Tigris PDF Storage.
 * Uploads and downloads stream directly to/from Tigris using short-lived presigned URLs
 * issued by Supabase Edge Functions.
 */
final class DocumentStorageClient {
    static final long MAX_PDF_BYTES = 10L * 1024L * 1024L;

    private static final String KEY_IS_ADMIN = "supabase_is_admin_v1";
    private static final int CONNECT_TIMEOUT_MS = 15_000;
    private static final int READ_TIMEOUT_MS = 45_000;
    private static final ExecutorService IO = Executors.newSingleThreadExecutor();
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    interface UploadListener {
        void onProgress(int percent, String stage);
        void onComplete(boolean ok, String message, JSONObject document);
    }

    interface ListCallback {
        void onResult(boolean ok, String message, JSONArray documents);
    }

    interface DownloadCallback {
        void onResult(boolean ok, String message, File localPdf);
    }

    interface DownloadProgressListener {
        void onProgress(int percent, long downloadedBytes, long totalBytes);
    }

    interface ActionCallback {
        void onResult(boolean ok, String message);
    }

    private DocumentStorageClient() { }

    static boolean isAdmin(Context context) {
        return Prefs.get(context).getBoolean(KEY_IS_ADMIN, false);
    }

    static void refreshRole(Context context, ActionCallback cb) {
        if (!SupabaseClient.isSignedIn(context)) {
            Prefs.get(context).edit().putBoolean(KEY_IS_ADMIN, false).apply();
            if (cb != null) MAIN.post(() -> cb.onResult(false, "Not signed in"));
            return;
        }
        SupabaseClient.fetchProfile(context, (ok, msg, row) -> {
            boolean admin = ok && row != null && "admin".equalsIgnoreCase(row.optString("role"));
            Prefs.get(context).edit().putBoolean(KEY_IS_ADMIN, admin).apply();
            if (cb != null) cb.onResult(ok, admin ? "admin" : "student");
        });
    }

    static boolean hasPdfMagicHeader(byte[] bytes) {
        return bytes != null && bytes.length >= 5
                && bytes[0] == '%' && bytes[1] == 'P' && bytes[2] == 'D'
                && bytes[3] == 'F' && bytes[4] == '-';
    }

    static String formatBytes(long bytes) {
        if (bytes >= 1024L * 1024L) return String.format(Locale.US, "%.2f MB", bytes / (1024.0 * 1024.0));
        return Math.max(1L, bytes / 1024L) + " KB";
    }

    private static final String KEY_DOCS_CACHE = "cloud_docs_cache_json";

    static JSONArray cachedDocuments(Context context) {
        String raw = Prefs.get(context.getApplicationContext()).getString(KEY_DOCS_CACHE, "");
        if (raw.isEmpty()) return new JSONArray();
        try { return new JSONArray(raw); } catch (Exception ignored) { return new JSONArray(); }
    }

    static void listDocuments(Context context, ListCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            if (token.isEmpty()) {
                postList(cb, false, "Sign in to view cloud PDFs.", new JSONArray());
                return;
            }
            try {
                HttpResult res = restGet(app, "/rest/v1/documents?select=*&order=created_at.desc&limit=500", token);
                if (res.code >= 200 && res.code < 300) {
                    JSONArray arr = new JSONArray(res.body.isEmpty() ? "[]" : res.body);
                    Prefs.get(app).edit().putString(KEY_DOCS_CACHE, arr.toString()).apply();
                    postList(cb, true, "Loaded " + arr.length() + (arr.length() == 1 ? " PDF." : " PDFs."), arr);
                } else {
                    postList(cb, false, parseErr(res), new JSONArray());
                }
            } catch (Exception e) {
                postList(cb, false, "Network error: " + e.getMessage(), new JSONArray());
            }
        });
    }

    /** Finds a matching published/shared cloud PDF by asset filename or title/subject and downloads it directly. */
    static void downloadMatchingCloudPdf(Context context, String asset, String title, String subject,
                                         DownloadCallback cb) {
        downloadMatchingCloudPdf(context, asset, title, subject, null, cb);
    }

    static void downloadMatchingCloudPdf(Context context, String asset, String title, String subject,
                                         DownloadProgressListener progress, DownloadCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            if (token.isEmpty()) {
                postDownload(cb, false, "SIGN_IN_REQUIRED", null);
                return;
            }
            try {
                JSONArray docs = cachedDocuments(app);
                if (docs.length() == 0) {
                    HttpResult res = restGet(app,
                            "/rest/v1/documents?select=id,title,subject,file_key,file_size&visibility=eq.shared&status=eq.published&limit=500",
                            token);
                    if (res.code >= 200 && res.code < 300) {
                        docs = new JSONArray(res.body.isEmpty() ? "[]" : res.body);
                        Prefs.get(app).edit().putString(KEY_DOCS_CACHE, docs.toString()).apply();
                    }
                }
                int idx = findBestMatchIndex(docs, asset, title, subject);
                if (idx < 0) {
                    // Refresh cache once in case new docs were uploaded after last fetch
                    HttpResult res = restGet(app,
                            "/rest/v1/documents?select=id,title,subject,file_key,file_size&visibility=eq.shared&status=eq.published&limit=500",
                            token);
                    if (res.code >= 200 && res.code < 300) {
                        docs = new JSONArray(res.body.isEmpty() ? "[]" : res.body);
                        Prefs.get(app).edit().putString(KEY_DOCS_CACHE, docs.toString()).apply();
                        idx = findBestMatchIndex(docs, asset, title, subject);
                    }
                }
                if (idx < 0) {
                    postDownload(cb, false, "This PDF is not in Cloud PDFs yet.", null);
                    return;
                }
                JSONObject doc = docs.optJSONObject(idx);
                String docId = doc.optString("id");
                String docTitle = doc.optString("title", title);
                File cached = cachedPdf(app, docId, docTitle);
                if (cached != null) {
                    postDownload(cb, true, "Opened offline copy", cached);
                    return;
                }
                downloadPdf(app, docId, docTitle, progress, cb);
            } catch (Exception e) {
                postDownload(cb, false, "Could not open cloud PDF: " + e.getMessage(), null);
            }
        });
    }

    static int findBestMatchIndex(JSONArray docs, String asset, String title, String subject) {
        if (docs == null || docs.length() == 0) return -1;
        String stem = "";
        if (asset != null && !asset.isEmpty()) {
            int slash = asset.lastIndexOf('/');
            stem = (slash >= 0 ? asset.substring(slash + 1) : asset).toLowerCase(Locale.ROOT);
            if (stem.endsWith(".pdf")) stem = stem.substring(0, stem.length() - 4);
        }
        String normTitle = normalizeMatchText(title);
        String normSub = normalizeMatchText(subject);
        int bestIdx = -1;
        int bestScore = 0;
        for (int i = 0; i < docs.length(); i++) {
            JSONObject d = docs.optJSONObject(i);
            if (d == null) continue;
            String dTitle = d.optString("title", "").toLowerCase(Locale.ROOT);
            String dKey = d.optString("file_key", "").toLowerCase(Locale.ROOT);
            String dSub = normalizeMatchText(d.optString("subject", ""));
            if (!stem.isEmpty() && (dTitle.equals(stem) || dKey.endsWith("_" + stem + ".pdf") || dKey.endsWith("/" + stem + ".pdf"))) {
                return i;
            }
            int score = 0;
            String dNormTitle = normalizeMatchText(dTitle);
            if (!stem.isEmpty() && (dNormTitle.contains(normalizeMatchText(stem)) || dKey.contains(stem))) score += 80;
            if (!normTitle.isEmpty() && dNormTitle.equals(normTitle)) score += 90;
            if (!normSub.isEmpty() && (dSub.contains(normSub) || dNormTitle.contains(normSub))) score += 25;
            if (!normTitle.isEmpty()) {
                for (String tok : normTitle.split(" ")) {
                    if (tok.length() >= 3 && dNormTitle.contains(tok)) score += 10;
                }
            }
            if (score > bestScore) {
                bestScore = score;
                bestIdx = i;
            }
        }
        return bestScore >= 25 ? bestIdx : -1;
    }

    private static String normalizeMatchText(String s) {
        if (s == null) return "";
        return s.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+", " ").trim();
    }

    static void uploadPdf(Context context, Uri uri, String fileName, String title,
                          String description, String subject, boolean sharedAsAdmin,
                          UploadListener listener) {
        uploadPdf(context, uri, fileName, title, description, subject, sharedAsAdmin, false, listener);
    }

    static void uploadPdf(Context context, Uri uri, String fileName, String title,
                          String description, String subject, boolean sharedAsAdmin,
                          boolean contributeForApproval, UploadListener listener) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            if (token.isEmpty()) {
                postComplete(listener, false, "Sign in first.", null);
                return;
            }
            try {
                postProgress(listener, 5, "Validating PDF…");
                byte[] pdfBytes = readAndValidatePdf(app, uri);
                String visibility = (sharedAsAdmin && isAdmin(app)) ? "shared" : "private";

                postProgress(listener, 15, "Requesting Tigris upload URL…");
                JSONObject createReq = new JSONObject()
                        .put("file_name", fileName == null ? "document.pdf" : fileName)
                        .put("content_type", "application/pdf")
                        .put("file_size", pdfBytes.length)
                        .put("visibility", visibility);
                HttpResult createRes = callFunction(app, "create-upload", token, createReq);
                JSONObject createJson = parseObj(createRes.body);
                if (createRes.code < 200 || createRes.code >= 300) {
                    postComplete(listener, false, parseErr(createRes), null);
                    return;
                }
                String uploadUrl = createJson.optString("upload_url");
                String fileKey = createJson.optString("file_key");
                if (uploadUrl.isEmpty() || fileKey.isEmpty()) {
                    postComplete(listener, false, "Invalid upload URL returned by server.", null);
                    return;
                }

                postProgress(listener, 25, "Uploading to Tigris…");
                HttpResult putRes = putDirectToTigris(uploadUrl, pdfBytes, pct -> {
                    int scaled = 25 + Math.round(pct * 0.60f); // 25..85%
                    postProgress(listener, scaled, "Uploading to Tigris (" + pct + "%)…");
                });
                if (putRes.code < 200 || putRes.code >= 300) {
                    postComplete(listener, false, "Tigris upload failed (HTTP " + putRes.code + ").", null);
                    return;
                }

                postProgress(listener, 90, "Verifying PDF & saving metadata…");
                JSONObject completeReq = new JSONObject()
                        .put("file_key", fileKey)
                        .put("title", title)
                        .put("description", description == null ? "" : description)
                        .put("subject", subject == null ? "" : subject)
                        .put("visibility", visibility)
                        .put("contribute", contributeForApproval && "private".equals(visibility));
                HttpResult compRes = callFunction(app, "complete-upload", token, completeReq);
                JSONObject compJson = parseObj(compRes.body);
                if (compRes.code >= 200 && compRes.code < 300) {
                    postProgress(listener, 100, "Complete");
                    postComplete(listener, true, "Uploaded \"" + title + "\"!", compJson.optJSONObject("document"));
                } else {
                    postComplete(listener, false, parseErr(compRes), null);
                }
            } catch (Exception e) {
                postComplete(listener, false, e.getMessage() != null ? e.getMessage() : "Upload failed.", null);
            }
        });
    }

    static File localPdfFile(Context context, String documentId, String fileNameHint) {
        File dir = new File(context.getApplicationContext().getFilesDir(), "tigris_docs");
        String safe = SupabaseClient.safeStorageName(fileNameHint == null ? documentId : fileNameHint);
        if (!safe.endsWith(".pdf")) safe += ".pdf";
        return new File(dir, (documentId == null ? "doc" : documentId.replaceAll("[^a-zA-Z0-9_-]", "")) + "_" + safe);
    }

    static File cachedPdf(Context context, String documentId, String fileNameHint) {
        File f = localPdfFile(context, documentId, fileNameHint);
        return (f.exists() && f.isFile() && f.length() > 4) ? f : null;
    }

    static boolean deleteCachedPdf(Context context, String documentId, String fileNameHint) {
        File f = localPdfFile(context, documentId, fileNameHint);
        return f.exists() && f.delete();
    }

    static String cachedDocIdByMatch(Context context, String asset, String title, String subject) {
        JSONArray docs = cachedDocuments(context);
        int idx = findBestMatchIndex(docs, asset, title, subject);
        if (idx < 0) return "";
        JSONObject d = docs.optJSONObject(idx);
        return d == null ? "" : d.optString("id", "");
    }

    static void downloadPdf(Context context, String documentId, String fileNameHint, DownloadCallback cb) {
        downloadPdf(context, documentId, fileNameHint, null, cb);
    }

    static void downloadPdf(Context context, String documentId, String fileNameHint,
                            DownloadProgressListener progress, DownloadCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            if (token.isEmpty()) {
                postDownload(cb, false, "Sign in first.", null);
                return;
            }
            try {
                HttpResult res = callFunction(app, "download-document", token,
                        new JSONObject().put("document_id", documentId));
                JSONObject json = parseObj(res.body);
                if (res.code < 200 || res.code >= 300) {
                    postDownload(cb, false, parseErr(res), null);
                    return;
                }
                String url = json.optString("download_url");
                if (url.isEmpty()) {
                    postDownload(cb, false, "No download link returned.", null);
                    return;
                }

                File dest = localPdfFile(app, documentId, fileNameHint);
                File dir = dest.getParentFile();
                if (dir != null && !dir.exists()) dir.mkdirs();

                HttpURLConnection conn = DohHttps.open(new URL(url));
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
                conn.setReadTimeout(READ_TIMEOUT_MS);
                try {
                    int code = conn.getResponseCode();
                    if (code < 200 || code >= 300) {
                        postDownload(cb, false, "Tigris download failed (HTTP " + code + ").", null);
                        return;
                    }
                    long totalBytes = conn.getContentLengthLong();
                    if (totalBytes <= 0) totalBytes = json.optLong("file_size", -1L);
                    final long finalTotal = totalBytes;
                    try (InputStream in = conn.getInputStream(); FileOutputStream out = new FileOutputStream(dest)) {
                        byte[] buf = new byte[16_384];
                        int n;
                        long downloaded = 0;
                        int lastPct = -1;
                        while ((n = in.read(buf)) != -1) {
                            out.write(buf, 0, n);
                            downloaded += n;
                            if (progress != null) {
                                int pct = finalTotal > 0 ? Math.min(100, Math.round((downloaded * 100f) / finalTotal)) : -1;
                                if (pct != lastPct || finalTotal <= 0) {
                                    lastPct = pct;
                                    final long dl = downloaded;
                                    MAIN.post(() -> progress.onProgress(pct, dl, finalTotal));
                                }
                            }
                        }
                        out.flush();
                    }
                } finally {
                    conn.disconnect();
                }
                postDownload(cb, true, "Downloaded " + dest.getName(), dest);
            } catch (Exception e) {
                postDownload(cb, false, "Download error: " + e.getMessage(), null);
            }
        });
    }

    static void reviewContribution(Context context, String documentId, boolean approve, ActionCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            if (token.isEmpty()) { postAction(cb, false, "Sign in first."); return; }
            if (!isAdmin(app)) { postAction(cb, false, "Only admins can approve or reject contributions."); return; }
            try {
                JSONObject patch = new JSONObject()
                        .put("visibility", approve ? "shared" : "private")
                        .put("status", approve ? "published" : "rejected");
                String path = "/rest/v1/documents?id=eq." + URLEncoder.encode(documentId, "UTF-8");
                HttpResult res = restJson(app, "PATCH", path, token, patch.toString());
                if (res.code >= 200 && res.code < 300) {
                    postAction(cb, true, approve ? "Approved and published for all students!" : "Contribution rejected.");
                } else {
                    postAction(cb, false, parseErr(res));
                }
            } catch (Exception e) {
                postAction(cb, false, "Review failed: " + e.getMessage());
            }
        });
    }

    static void updateDocumentMetadata(Context context, String documentId, String title,
                                       String description, String subject, boolean published,
                                       ActionCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            if (token.isEmpty()) { postAction(cb, false, "Sign in first."); return; }
            try {
                JSONObject patch = new JSONObject()
                        .put("title", title.trim())
                        .put("description", description == null ? "" : description.trim())
                        .put("subject", subject == null ? "" : subject.trim());
                if (isAdmin(app)) {
                    patch.put("visibility", published ? "shared" : "private")
                         .put("status", published ? "published" : "private");
                }
                String path = "/rest/v1/documents?id=eq." + URLEncoder.encode(documentId, "UTF-8");
                HttpResult res = restJson(app, "PATCH", path, token, patch.toString());
                if (res.code >= 200 && res.code < 300) {
                    postAction(cb, true, "Document updated!");
                } else {
                    postAction(cb, false, parseErr(res));
                }
            } catch (Exception e) {
                postAction(cb, false, "Update failed: " + e.getMessage());
            }
        });
    }

    static void deleteDocument(Context context, String documentId, ActionCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            if (token.isEmpty()) { postAction(cb, false, "Sign in first."); return; }
            try {
                HttpResult res = callFunction(app, "delete-document", token,
                        new JSONObject().put("document_id", documentId));
                if (res.code >= 200 && res.code < 300) {
                    postAction(cb, true, "Document deleted.");
                } else {
                    postAction(cb, false, parseErr(res));
                }
            } catch (Exception e) {
                postAction(cb, false, "Delete error: " + e.getMessage());
            }
        });
    }

    // -------------------------------------------------------------------------
    // HTTP & Validation Helpers
    // -------------------------------------------------------------------------

    private static byte[] readAndValidatePdf(Context app, Uri uri) throws IOException {
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        try (InputStream in = app.getContentResolver().openInputStream(uri)) {
            if (in == null) throw new IOException("Cannot open selected PDF.");
            byte[] buf = new byte[16_384];
            int n;
            long total = 0;
            while ((n = in.read(buf)) != -1) {
                total += n;
                if (total > MAX_PDF_BYTES) throw new IOException("PDF exceeds the 10 MB maximum limit.");
                bos.write(buf, 0, n);
            }
        }
        byte[] bytes = bos.toByteArray();
        if (!hasPdfMagicHeader(bytes)) {
            throw new IOException("Selected file is not a valid PDF (%PDF- header missing).");
        }
        return bytes;
    }

    private interface ProgressSink {
        void accept(int percent);
    }

    private static HttpResult putDirectToTigris(String presignedUrl, byte[] data, ProgressSink progress)
            throws IOException {
        HttpURLConnection conn = DohHttps.open(new URL(presignedUrl));
        try {
            conn.setRequestMethod("PUT");
            conn.setDoOutput(true);
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("Content-Type", "application/pdf");
            conn.setFixedLengthStreamingMode(data.length);
            try (OutputStream out = conn.getOutputStream()) {
                int chunk = 32_768;
                int sent = 0;
                int lastPct = -1;
                while (sent < data.length) {
                    int len = Math.min(chunk, data.length - sent);
                    out.write(data, sent, len);
                    sent += len;
                    int pct = Math.min(100, Math.round((sent * 100f) / data.length));
                    if (pct != lastPct) {
                        lastPct = pct;
                        progress.accept(pct);
                    }
                }
                out.flush();
            }
            int code = conn.getResponseCode();
            return new HttpResult(code, readStream(code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream()));
        } finally {
            conn.disconnect();
        }
    }

    private static HttpResult callFunction(Context app, String fnName, String token, JSONObject body)
            throws IOException {
        return restJson(app, "POST", "/functions/v1/" + fnName, token, body.toString());
    }

    private static HttpResult restGet(Context app, String path, String token) throws IOException {
        HttpURLConnection conn = DohHttps.open(new URL(SupabaseClient.projectUrl(app) + path));
        try {
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("apikey", SupabaseClient.anonKey(app));
            conn.setRequestProperty("Authorization", "Bearer " + token);
            int code = conn.getResponseCode();
            return new HttpResult(code, readStream(code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream()));
        } finally {
            conn.disconnect();
        }
    }

    private static HttpResult restJson(Context app, String method, String path, String token, String jsonBody)
            throws IOException {
        byte[] bytes = jsonBody.getBytes(StandardCharsets.UTF_8);
        HttpURLConnection conn = DohHttps.open(new URL(SupabaseClient.projectUrl(app) + path));
        try {
            conn.setRequestMethod(method);
            conn.setDoOutput(true);
            conn.setConnectTimeout(CONNECT_TIMEOUT_MS);
            conn.setReadTimeout(READ_TIMEOUT_MS);
            conn.setRequestProperty("apikey", SupabaseClient.anonKey(app));
            conn.setRequestProperty("Authorization", "Bearer " + token);
            conn.setRequestProperty("Content-Type", "application/json");
            conn.setFixedLengthStreamingMode(bytes.length);
            try (OutputStream out = conn.getOutputStream()) {
                out.write(bytes);
                out.flush();
            }
            int code = conn.getResponseCode();
            return new HttpResult(code, readStream(code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream()));
        } finally {
            conn.disconnect();
        }
    }

    private static final class HttpResult {
        final int code;
        final String body;
        HttpResult(int code, String body) { this.code = code; this.body = body == null ? "" : body; }
    }

    private static String readStream(InputStream in) throws IOException {
        if (in == null) return "";
        try (ByteArrayOutputStream bos = new ByteArrayOutputStream()) {
            byte[] buf = new byte[8192];
            int n;
            while ((n = in.read(buf)) != -1) bos.write(buf, 0, n);
            return bos.toString("UTF-8");
        }
    }

    private static JSONObject parseObj(String s) {
        try { return s == null || s.trim().isEmpty() ? new JSONObject() : new JSONObject(s); }
        catch (Exception ignored) { return new JSONObject(); }
    }

    private static String parseErr(HttpResult res) {
        JSONObject j = parseObj(res.body);
        String msg = j.optString("error");
        if (msg.isEmpty()) msg = j.optString("message");
        if (msg.isEmpty()) msg = j.optString("msg");
        if (!msg.isEmpty()) return msg;
        if (res.code == 404) return "Edge Function or table not deployed yet (HTTP 404).";
        if (res.code == 503) return "Tigris storage secrets not configured yet (HTTP 503).";
        return "Request failed (HTTP " + res.code + ").";
    }

    private static void postProgress(UploadListener l, int pct, String stage) {
        if (l != null) MAIN.post(() -> l.onProgress(pct, stage));
    }

    private static void postComplete(UploadListener l, boolean ok, String msg, JSONObject doc) {
        if (l != null) MAIN.post(() -> l.onComplete(ok, msg, doc));
    }

    private static void postList(ListCallback cb, boolean ok, String msg, JSONArray arr) {
        if (cb != null) MAIN.post(() -> cb.onResult(ok, msg, arr));
    }

    private static void postDownload(DownloadCallback cb, boolean ok, String msg, File f) {
        if (cb != null) MAIN.post(() -> cb.onResult(ok, msg, f));
    }

    private static void postAction(ActionCallback cb, boolean ok, String msg) {
        if (cb != null) MAIN.post(() -> cb.onResult(ok, msg));
    }
}
