package com.scrollguard.focus;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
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

/** Manual-only background WebView foreground service that syncs AITM results when explicitly clicked. */
public final class ResultSyncService extends Service {
    private static final String CHANNEL_SYNC = "results_sync_bg";
    private static final int FOREGROUND_ID = 8462;
    private static final long TIMEOUT_MS = 25_000L;
    private static volatile boolean syncing = false;

    static boolean isSyncing() { return syncing; }

    static boolean startNow(Context context) {
        if (syncing) return false;
        try {
            context.startForegroundService(new Intent(context, ResultSyncService.class));
            return true;
        } catch (Exception e) {
            ResultsPortal.setLastSyncStatus(context, "Sync unavailable (" + e.getClass().getSimpleName() + ")");
            return false;
        }
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private WebView webView;
    private boolean finished = false;
    private boolean expanding = false;
    private int loginPolls = 0;
    private final Runnable timeoutTask = () -> completeAndStop("Sync timed out — check network or Portal login");

    @Override public IBinder onBind(Intent intent) { return null; }

    @SuppressLint("SetJavaScriptEnabled")
    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        syncing = true;
        NotificationManager manager = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager != null) {
            NotificationChannel ch = new NotificationChannel(CHANNEL_SYNC, "Results sync", NotificationManager.IMPORTANCE_LOW);
            ch.setDescription("Manual background sync for college exam results.");
            manager.createNotificationChannel(ch);
        }

        Notification ongoing = new Notification.Builder(this, CHANNEL_SYNC)
                .setSmallIcon(R.drawable.ic_scrollguard)
                .setContentTitle("Semestra")
                .setContentText("Syncing exam results…")
                .setOngoing(true)
                .build();

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(FOREGROUND_ID, ongoing, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC);
            } else {
                startForeground(FOREGROUND_ID, ongoing);
            }
        } catch (Exception e) {
            ResultsPortal.setLastSyncStatus(this, "Cannot start sync (" + e.getClass().getSimpleName() + ")");
            syncing = false;
            stopSelf();
            return START_NOT_STICKY;
        }

        String targetUrl = ResultsPortal.portalUrl(this);
        String savedLast = Prefs.get(this).getString("official_results_last_url_" + StudyCatalog.selectionKey(this), "");
        if (MiniBrowserActivity.isSameHttpsHost(targetUrl, savedLast) && !savedLast.endsWith("/login")) {
            targetUrl = savedLast;
        }

        if (!MiniBrowserActivity.isHttpsUrl(targetUrl)) {
            completeAndStop("Invalid results URL");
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
                Log.d("ResultSync", "onPageFinished: " + url);
            }

            @Override public void onReceivedError(WebView view, WebResourceRequest request, WebResourceError error) {
                if (request != null && request.isForMainFrame() && error != null) {
                    completeAndStop("Network error: " + error.getDescription());
                }
            }
        });
        webView.loadUrl(targetUrl);
        handler.postDelayed(() -> pollDom(0), 1500L);
        return START_NOT_STICKY;
    }

    private void pollDom(int attempt) {
        if (finished || expanding || webView == null) return;
        String currentUrl = webView.getUrl();
        webView.evaluateJavascript("(function(){return document.body ? document.body.innerText : '';})()", raw -> {
            if (finished || expanding || webView == null) return;
            String text = decodeJsString(raw);
            String lower = text.toLowerCase(Locale.ROOT);
            boolean ready = lower.contains("cgpa") && (lower.contains("semester results") || lower.contains("sgpa"));
            if (ready) {
                expanding = true;
                webView.evaluateJavascript(ResultsPortal.EXPAND_SEMESTERS_JS, expanded -> {
                    if (finished || webView == null) return;
                    handler.postDelayed(() -> extractAndSave(currentUrl), 700L);
                });
                return;
            }
            if (looksLikeLoginScreen(text)) {
                loginPolls++;
                if (loginPolls >= 3) {
                    completeAndStop("Sign in once via Portal ↗ to sync results");
                    return;
                }
            }
            if (attempt < 14) {
                handler.postDelayed(() -> pollDom(attempt + 1), 1200L);
            }
        });
    }

    private void extractAndSave(String currentUrl) {
        if (finished || webView == null) return;
        webView.evaluateJavascript(ResultsPortal.EXTRACT_PAYLOAD_JS, raw -> {
            String json = decodeJsString(raw);
            boolean saved = ResultsPortal.parseAndSavePayload(this, json, currentUrl);
            if (!saved) {
                completeAndStop("No result tables found on page");
                return;
            }
            JSONObject snap = ResultsPortal.snapshot(this);
            double cgpa = snap.optDouble("cgpa", -1);
            int sems = snap.optJSONArray("semesters") == null ? 0 : snap.optJSONArray("semesters").length();
            String msg = cgpa >= 0
                    ? String.format(Locale.US, "Synced CGPA %.2f · %d semesters", cgpa, sems)
                    : "Synced " + sems + " semesters";
            completeAndStop(msg);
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

    private void completeAndStop(String status) {
        if (finished) return;
        finished = true;
        syncing = false;
        handler.removeCallbacksAndMessages(null);
        ResultsPortal.setLastSyncStatus(this, status);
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
        boolean hasAuth = lower.contains("sign in") || lower.contains("username") || lower.contains("password");
        boolean hasResults = lower.contains("semester results") || lower.contains("cgpa");
        return hasAuth && !hasResults;
    }
}
