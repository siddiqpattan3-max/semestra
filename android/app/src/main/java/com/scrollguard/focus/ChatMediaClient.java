package com.scrollguard.focus;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.util.LruCache;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Lightweight Supabase Storage (`chat-media` bucket) client for compressed study photos
 * (whiteboards, handwritten notes, view-once) and AAC voice notes (.m4a), with in-memory
 * and disk caching + DohHttps DNS fallback.
 */
final class ChatMediaClient {
    private static final ExecutorService IO = Executors.newFixedThreadPool(3);
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final LruCache<String, Bitmap> IMG_CACHE = new LruCache<>(32);

    interface UploadCallback {
        void onResult(boolean ok, String message, String publicUrl);
    }

    interface ImageCallback {
        void onLoaded(Bitmap bmp);
    }

    interface FileCallback {
        void onLoaded(boolean ok, File file);
    }

    private ChatMediaClient() { }

    static void uploadImage(Context context, Uri uri, UploadCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String uid = SupabaseClient.userId(app);
            if (token.isEmpty() || uid.isEmpty()) {
                postUpload(cb, false, "Sign in first.", "");
                return;
            }
            try {
                byte[] jpeg = compressImageToJpeg(app, uri, 1280, 82);
                if (jpeg == null || jpeg.length == 0) {
                    postUpload(cb, false, "Could not read selected image.", "");
                    return;
                }
                String path = uid + "/img_" + System.currentTimeMillis() + "_" + UUID.randomUUID().toString().substring(0, 6) + ".jpg";
                uploadBytes(app, token, path, "image/jpeg", jpeg, cb);
            } catch (Exception e) {
                postUpload(cb, false, "Image error: " + e.getMessage(), "");
            }
        });
    }

    static void uploadVoiceNote(Context context, File m4aFile, UploadCallback cb) {
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            String token = SupabaseClient.currentAccessToken(app);
            String uid = SupabaseClient.userId(app);
            if (token.isEmpty() || uid.isEmpty()) {
                postUpload(cb, false, "Sign in first.", "");
                return;
            }
            try (FileInputStream fis = new FileInputStream(m4aFile)) {
                ByteArrayOutputStream bos = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = fis.read(buf)) > 0) bos.write(buf, 0, n);
                String path = uid + "/voice_" + System.currentTimeMillis() + "_" + UUID.randomUUID().toString().substring(0, 6) + ".m4a";
                uploadBytes(app, token, path, "audio/mp4", bos.toByteArray(), cb);
            } catch (Exception e) {
                postUpload(cb, false, "Voice upload failed: " + e.getMessage(), "");
            }
        });
    }

    static void loadImage(Context context, String url, ImageCallback cb) {
        if (url == null || url.isEmpty()) return;
        Bitmap cached = IMG_CACHE.get(url);
        if (cached != null && !cached.isRecycled()) {
            MAIN.post(() -> cb.onLoaded(cached));
            return;
        }
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            try {
                File f = diskCacheFile(app, url, ".jpg");
                if (!f.exists() || f.length() == 0) {
                    if (!downloadToFile(url, f)) return;
                }
                Bitmap bmp = BitmapFactory.decodeFile(f.getAbsolutePath());
                if (bmp != null) {
                    IMG_CACHE.put(url, bmp);
                    MAIN.post(() -> cb.onLoaded(bmp));
                }
            } catch (Exception ignored) { }
        });
    }

    static void loadAudioFile(Context context, String url, FileCallback cb) {
        if (url == null || url.isEmpty()) {
            MAIN.post(() -> cb.onLoaded(false, null));
            return;
        }
        Context app = context.getApplicationContext();
        IO.execute(() -> {
            try {
                File f = diskCacheFile(app, url, ".m4a");
                if (f.exists() && f.length() > 0) {
                    MAIN.post(() -> cb.onLoaded(true, f));
                    return;
                }
                boolean ok = downloadToFile(url, f);
                MAIN.post(() -> cb.onLoaded(ok, ok ? f : null));
            } catch (Exception e) {
                MAIN.post(() -> cb.onLoaded(false, null));
            }
        });
    }

    private static void uploadBytes(Context app, String token, String objectPath, String mime, byte[] data, UploadCallback cb) throws Exception {
        String baseUrl = SupabaseClient.projectUrl(app);
        String key = SupabaseClient.anonKey(app);
        String endpoint = baseUrl + "/storage/v1/object/chat-media/" + objectPath;
        HttpURLConnection conn = DohHttps.open(new URL(endpoint));
        conn.setRequestMethod("POST");
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(25000);
        conn.setDoOutput(true);
        conn.setRequestProperty("apikey", key);
        conn.setRequestProperty("Authorization", "Bearer " + token);
        conn.setRequestProperty("Content-Type", mime);
        conn.setRequestProperty("x-upsert", "true");
        conn.setFixedLengthStreamingMode(data.length);
        try (OutputStream os = conn.getOutputStream()) {
            os.write(data);
        }
        int code = conn.getResponseCode();
        conn.disconnect();
        if (code >= 200 && code < 300) {
            String publicUrl = baseUrl + "/storage/v1/object/public/chat-media/" + objectPath;
            postUpload(cb, true, "Uploaded", publicUrl);
        } else {
            postUpload(cb, false, "Upload failed (HTTP " + code + ")", "");
        }
    }

    private static byte[] compressImageToJpeg(Context app, Uri uri, int maxDim, int quality) throws Exception {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        try (InputStream is = app.getContentResolver().openInputStream(uri)) {
            BitmapFactory.decodeStream(is, null, bounds);
        }
        int sample = 1;
        while (bounds.outWidth / sample > maxDim || bounds.outHeight / sample > maxDim) {
            sample *= 2;
        }
        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        Bitmap bmp;
        try (InputStream is = app.getContentResolver().openInputStream(uri)) {
            bmp = BitmapFactory.decodeStream(is, null, opts);
        }
        if (bmp == null) return null;
        int w = bmp.getWidth(), h = bmp.getHeight();
        if (w > maxDim || h > maxDim) {
            float scale = Math.min((float) maxDim / w, (float) maxDim / h);
            Bitmap scaled = Bitmap.createScaledBitmap(bmp, Math.round(w * scale), Math.round(h * scale), true);
            if (scaled != bmp) bmp.recycle();
            bmp = scaled;
        }
        ByteArrayOutputStream bos = new ByteArrayOutputStream();
        bmp.compress(Bitmap.CompressFormat.JPEG, quality, bos);
        bmp.recycle();
        return bos.toByteArray();
    }

    private static File diskCacheFile(Context app, String url, String ext) {
        File dir = new File(app.getCacheDir(), "chat_media");
        if (!dir.exists()) dir.mkdirs();
        String name = Integer.toHexString(url.hashCode()) + ext;
        return new File(dir, name);
    }

    private static boolean downloadToFile(String url, File dest) {
        HttpURLConnection conn = null;
        try {
            conn = DohHttps.open(new URL(url));
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(20000);
            if (conn.getResponseCode() != 200) return false;
            File tmp = new File(dest.getAbsolutePath() + ".tmp");
            try (InputStream is = conn.getInputStream(); FileOutputStream fos = new FileOutputStream(tmp)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = is.read(buf)) > 0) fos.write(buf, 0, n);
            }
            return tmp.renameTo(dest);
        } catch (Exception e) {
            return false;
        } finally {
            if (conn != null) conn.disconnect();
        }
    }

    private static void postUpload(UploadCallback cb, boolean ok, String msg, String url) {
        MAIN.post(() -> cb.onResult(ok, msg, url));
    }
}
