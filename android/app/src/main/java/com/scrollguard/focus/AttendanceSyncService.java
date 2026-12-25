package com.scrollguard.focus;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.net.ConnectivityManager;
import android.net.Network;
import android.net.NetworkCapabilities;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.WebResourceError;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;

import org.json.JSONObject;
import org.json.JSONTokener;

import java.util.Locale;

/** Short-lived headless WebView foreground service that refreshes attendance data without opening UI. */
public final class AttendanceSyncService extends Service {
    private static final String CHANNEL_SYNC = "attendance_sync_bg";
    private static final int FOREGROUND_ID = 8452;
    private static final int RESULT_NOTIFICATION_ID = 8453;
    private static final long TIMEOUT_MS = 55_000L;
    private static volatile boolean syncing = false;
    private static volatile long lastTriggerAt = 0L;

    static boolean isSyncing() { return syncing; }
    static long lastTriggerAt() { return lastTriggerAt; }

    static boolean startNow(Context context) {
        if (syncing) return false;
        try {
            lastTriggerAt = System.currentTimeMillis();
            context.startForegroundService(new Intent(context, AttendanceSyncService.class));
            return true;
        } catch (Exception e) {
            AttendancePortal.setLastSyncStatus(context, "Sync unavailable (" + e.getClass().getSimpleName() + ")");
            return false;
        }
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private WebView webView;
    private boolean finished = false;
    private boolean subjectsAttempted = false;
    private int loginPolls = 0;
    private final Runnable timeoutTask = () -> completeAndStop("Sync timed out — check network or Portal login");

    @Override public IBinder onBind(Intent intent) { return null; }

    @SuppressLint("SetJavaScriptEnabled")
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        syncing = true;
        NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_SYNC, "Attendance auto-sync", NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("Daily background attendance refresh after classes.");
            manager.createNotificationChannel(ch);
        }

        Notification ongoing = new Notification.Builder(this, CHANNEL_SYNC)
                .setSmallIcon(R.drawable.ic_scrollguard)
                .setContentTitle("Semestra")
                .setContentText("Syncing today's attendance…")
                .setOngoing(true)
                .build();

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(FOREGROUND_ID, ongoing, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            } else {
                startForeground(FOREGROUND_ID, ongoing);
            }
        } catch (Exception e) {
            AttendancePortal.setLastSyncStatus(this, "Cannot start background sync (" + e.getClass().getSimpleName() + ")");
            stopSelf();
            return START_NOT_STICKY;
        }

        String targetUrl = AttendancePortal.portalUrl(this);
        String savedLast = Prefs.get(this).getString("official_attendance_last_url_" + StudyCatalog.selectionKey(this), "");
        if (MiniBrowserActivity.isSameHttpsHost(targetUrl, savedLast) && !savedLast.endsWith("/auth")) {
            targetUrl = savedLast;
        }

        if (!MiniBrowserActivity.isHttpsUrl(targetUrl)) {
            completeAndStop("Invalid attendance URL");
            return START_NOT_STICKY;
        }
        if (!isNetworkAvailable()) {
            completeAndStop("No internet connection");
            return START_NOT_STICKY;
        }

        handler.postDelayed(timeoutTask, TIMEOUT_MS);
        loginPolls = 0;

        webView = new WebView(this);
        int wSpec = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY);
        int hSpec = View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY);
        webView.measure(wSpec, hSpec);
        webView.layout(0, 0, 1080, 1920);
        webView.onResume();
        webView.resumeTimers();

        CookieManager cookies = CookieManager.getInstance();
        cookies.setAcceptCookie(true);
        cookies.setAcceptThirdPartyCookies(webView, true);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);

        webView.setWebViewClient(new WebViewClient() {
            @Override public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                CookieManager.getInstance().flush();
                Log.d("AttendanceSync", "onPageFinished: " + url);
            }

            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request != null && request.isForMainFrame() && error != null) {
                    Log.w("AttendanceSync", "WebView error: " + error.getDescription());
                    completeAndStop("Network error: " + error.getDescription());
                }
            }
        });
        Log.d("AttendanceSync", "Loading " + targetUrl);
        webView.loadUrl(targetUrl);
        handler.postDelayed(() -> pollDom(0), 1500L);
        return START_NOT_STICKY;
    }

    private void pollDom(int attempt) {
        if (finished || subjectsAttempted || webView == null) return;
        String currentUrl = webView.getUrl();
        webView.evaluateJavascript("(function(){return document.body ? document.body.innerText : '';})()", raw -> {
            if (finished || subjectsAttempted || webView == null) return;
            String text = decodeJsString(raw);
            if (AttendancePortal.parseAndSaveText(this, text, currentUrl)) {
                Log.d("AttendanceSync", "Captured initial portal data on attempt " + attempt);
                subjectsAttempted = true;
                webView.evaluateJavascript(
                        "(function(){var els=document.querySelectorAll('[role=\"tab\"],a,button,div,span');for(var i=0;i<els.length;i++){var t=(els[i].innerText||'').trim();if(t==='Subjects'){els[i].click();return 'clicked';}}return 'none';})()",
                        clicked -> {
                            if (finished) return;
                            if (clicked != null && clicked.contains("clicked")) {
                                handler.postDelayed(() -> readSubjectsAndFinish(currentUrl, true), 1800L);
                            } else {
                                finishWithResult(true);
                            }
                        });
                return;
            }
            if (looksLikeLoginScreen(text)) {
                loginPolls++;
                if (loginPolls >= 3) {
                    completeAndStop("Sign in once inside Portal ↗ to enable auto-sync");
                    return;
                }
            }
            if (attempt < 14) {
                handler.postDelayed(() -> pollDom(attempt + 1), 1200L);
            }
        });
    }

    private boolean isNetworkAvailable() {
        ConnectivityManager cm = (ConnectivityManager) getSystemService(Context.CONNECTIVITY_SERVICE);
        if (cm == null) return true;
        Network active = cm.getActiveNetwork();
        if (active == null) return false;
        NetworkCapabilities caps = cm.getNetworkCapabilities(active);
        return caps != null && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET);
    }

    private void readSubjectsAndFinish(String pageUrl, boolean homeSaved) {
        if (finished || webView == null) return;
        webView.evaluateJavascript("(function(){return document.body ? document.body.innerText : '';})()", raw -> {
            boolean subSaved = AttendancePortal.parseAndSaveText(this, decodeJsString(raw), pageUrl);
            org.json.JSONArray subjects = AttendancePortal.snapshot(this).optJSONArray("subjects");
            if (subjects == null || subjects.length() == 0) {
                finishWithResult(homeSaved || subSaved);
                return;
            }
            java.util.List<String> codes = new java.util.ArrayList<>();
            for (int i = 0; i < subjects.length(); i++) {
                org.json.JSONObject s = subjects.optJSONObject(i);
                if (s != null && !s.optString("code").isEmpty()) codes.add(s.optString("code"));
            }
            syncNextSubjectDetail(codes, 0, pageUrl, homeSaved || subSaved);
        });
    }

    private void syncNextSubjectDetail(java.util.List<String> codes, int index, String pageUrl, boolean anySaved) {
        if (finished || webView == null) return;
        if (index >= codes.size()) {
            finishWithResult(anySaved);
            return;
        }
        String code = codes.get(index).replace("'", "\\'");
        String clickJs = "(function(){var els=document.querySelectorAll('a,button,div,span');for(var i=0;i<els.length;i++){var t=(els[i].innerText||'').trim();if(t==='" + code + "' || (t.indexOf('" + code + "')>=0 && t.length<120)){els[i].click();return 'clicked';}}return 'none';})()";
        webView.evaluateJavascript(clickJs, clicked -> {
            if (finished || webView == null) return;
            if (clicked != null && clicked.contains("clicked")) {
                handler.postDelayed(() -> {
                    if (finished || webView == null) return;
                    webView.evaluateJavascript("(function(){return document.body ? document.body.innerText : '';})()", raw -> {
                        boolean detailSaved = AttendancePortal.parseAndSaveText(this, decodeJsString(raw), webView.getUrl());
                        webView.evaluateJavascript("(function(){window.history.back();return 'back';})()", backRes -> {
                            handler.postDelayed(() -> syncNextSubjectDetail(codes, index + 1, pageUrl, anySaved || detailSaved), 850L);
                        });
                    });
                }, 1150L);
            } else {
                syncNextSubjectDetail(codes, index + 1, pageUrl, anySaved);
            }
        });
    }

    private void finishWithResult(boolean anySaved) {
        if (!anySaved) {
            completeAndStop("No attendance data found on page");
            return;
        }
        JSONObject snap = AttendancePortal.snapshot(this);
        int pct = snap.optInt("overallPercent", -1);
        int att = snap.optInt("attended", 0);
        int tot = snap.optInt("total", 0);
        int subCount = snap.optJSONArray("subjects") == null ? 0 : snap.optJSONArray("subjects").length();
        String summary = pct >= 0
                ? "Synced " + pct + "% (" + att + "/" + tot + ")" + (subCount > 0 ? " · " + subCount + " subjects" : "")
                : "Synced " + subCount + " subjects";
        postSyncNotification(summary);
        completeAndStop(summary);
    }

    private void postSyncNotification(String summary) {
        if (EngineeringReminderAlarm.permissionNeeded(this)) return;
        NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;
        PendingIntent openDetails = PendingIntent.getActivity(this, RESULT_NOTIFICATION_ID,
                new Intent(this, MainActivity.class)
                        .putExtra("open_attendance_details", true)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        Notification notice = new Notification.Builder(this, CHANNEL_SYNC)
                .setSmallIcon(R.drawable.ic_scrollguard)
                .setContentTitle("Attendance updated")
                .setContentText(summary)
                .setContentIntent(openDetails)
                .setAutoCancel(true)
                .build();
        manager.notify(RESULT_NOTIFICATION_ID, notice);
    }

    private void completeAndStop(String status) {
        if (finished) return;
        finished = true;
        syncing = false;
        handler.removeCallbacksAndMessages(null);
        AttendancePortal.setLastSyncStatus(this, status);
        CookieManager.getInstance().flush();
        if (webView != null) {
            webView.destroy();
            webView = null;
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
    }

    @Override public void onDestroy() {
        syncing = false;
        handler.removeCallbacksAndMessages(null);
        if (webView != null) {
            webView.destroy();
            webView = null;
        }
        super.onDestroy();
    }

    private static String decodeJsString(String raw) {
        if (raw == null || "null".equals(raw)) return "";
        try {
            Object v = new JSONTokener(raw).nextValue();
            return v == null ? "" : v.toString();
        } catch (Exception ignored) {
            return raw;
        }
    }

    private static boolean looksLikeLoginScreen(String text) {
        if (text == null || text.trim().isEmpty()) return true;
        String lower = text.toLowerCase(Locale.ROOT);
        boolean hasAuthWords = lower.contains("sign in") || lower.contains("password") || lower.contains("log in");
        boolean hasAttendanceWords = lower.contains("classes attended") || lower.contains("recent classes") || lower.contains("subjects");
        return hasAuthWords && !hasAttendanceWords;
    }
}
