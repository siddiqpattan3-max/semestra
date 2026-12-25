package com.scrollguard.focus;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.WebChromeClient;
import android.webkit.WebResourceRequest;
import android.webkit.WebSettings;
import android.webkit.WebView;
import android.webkit.WebViewClient;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

/** In-app HTTPS mini browser with persistent cookies and Web Storage so college portals stay signed in. */
public final class MiniBrowserActivity extends Activity {
    static final String MODE_NONE = "";
    static final String MODE_ATTENDANCE = "attendance";
    static final String MODE_RESULTS = "results";

    private static final String EXTRA_URL = "browser_url";
    private static final String EXTRA_TITLE = "browser_title";
    private static final String EXTRA_ATTENDANCE = "browser_attendance";
    private static final String EXTRA_PORTAL_MODE = "browser_portal_mode";

    private WebView webView;
    private ProgressBar progressBar;
    private TextView subtitleView;
    private String startUrl;
    private String portalMode = MODE_NONE;
    private final Handler syncHandler = new Handler(Looper.getMainLooper());
    private final Runnable autoCapture = () -> captureAttendance(false);

    static void open(Context context, String url, String title, boolean isAttendance) {
        openPortal(context, url, title, isAttendance ? MODE_ATTENDANCE : MODE_NONE);
    }

    static void openPortal(Context context, String url, String title, String mode) {
        if (!isHttpsUrl(url)) {
            Toast.makeText(context, "Use a complete https:// address.", Toast.LENGTH_SHORT).show();
            return;
        }
        String cleanMode = mode == null ? MODE_NONE : mode;
        String targetUrl = url.trim();
        if (MODE_ATTENDANCE.equals(cleanMode)) {
            String savedLast = Prefs.get(context).getString(lastAttendanceUrlKey(context), "");
            if (isSameHttpsHost(targetUrl, savedLast)) targetUrl = savedLast;
        } else if (MODE_RESULTS.equals(cleanMode)) {
            String savedLast = Prefs.get(context).getString(lastResultsUrlKey(context), "");
            if (isSameHttpsHost(targetUrl, savedLast)) targetUrl = savedLast;
        }
        Intent intent = new Intent(context, MiniBrowserActivity.class)
                .putExtra(EXTRA_URL, targetUrl)
                .putExtra(EXTRA_TITLE, title == null || title.trim().isEmpty() ? "Semestra browser" : title.trim())
                .putExtra(EXTRA_PORTAL_MODE, cleanMode);
        if (!(context instanceof Activity)) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        context.startActivity(intent);
    }

    static boolean isHttpsUrl(String url) {
        if (url == null) return false;
        Uri parsed = Uri.parse(url.trim());
        return "https".equalsIgnoreCase(parsed.getScheme()) && parsed.getHost() != null && !parsed.getHost().isEmpty();
    }

    static boolean isSameHttpsHost(String first, String second) {
        if (!isHttpsUrl(first) || !isHttpsUrl(second)) return false;
        String h1 = Uri.parse(first.trim()).getHost();
        String h2 = Uri.parse(second.trim()).getHost();
        return h1 != null && h1.equalsIgnoreCase(h2);
    }

    private static String lastAttendanceUrlKey(Context context) {
        return "official_attendance_last_url_" + StudyCatalog.selectionKey(context);
    }

    private static String primaryAttendanceUrlKey(Context context) {
        return "official_attendance_url_" + StudyCatalog.selectionKey(context);
    }

    private static String lastResultsUrlKey(Context context) {
        return "official_results_last_url_" + StudyCatalog.selectionKey(context);
    }

    private static String primaryResultsUrlKey(Context context) {
        return "official_results_url_" + StudyCatalog.selectionKey(context);
    }

    @SuppressLint("SetJavaScriptEnabled")
    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        startUrl = getIntent().getStringExtra(EXTRA_URL);
        String pageTitle = getIntent().getStringExtra(EXTRA_TITLE);
        String modeExtra = getIntent().getStringExtra(EXTRA_PORTAL_MODE);
        portalMode = modeExtra != null ? modeExtra : (getIntent().getBooleanExtra(EXTRA_ATTENDANCE, false) ? MODE_ATTENDANCE : MODE_NONE);
        if (!isHttpsUrl(startUrl)) {
            Toast.makeText(this, "Only HTTPS links can open in the mini browser.", Toast.LENGTH_SHORT).show();
            finish();
            return;
        }

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(Color.WHITE);

        LinearLayout toolbar = new LinearLayout(this);
        toolbar.setOrientation(LinearLayout.HORIZONTAL);
        toolbar.setGravity(Gravity.CENTER_VERTICAL);
        toolbar.setBackgroundColor(0xff111827);
        toolbar.setPadding(dp(10), dp(10), dp(10), dp(10));

        Button back = topButton("←");
        Button refresh = topButton("↻");
        Button more = topButton("⋮");

        LinearLayout titleBox = new LinearLayout(this);
        titleBox.setOrientation(LinearLayout.VERTICAL);
        titleBox.setPadding(dp(8), 0, dp(8), 0);
        TextView titleView = new TextView(this);
        titleView.setText(pageTitle == null ? "Semestra browser" : pageTitle);
        titleView.setTextColor(Color.WHITE);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleView.setSingleLine(true);
        titleView.setEllipsize(TextUtils.TruncateAt.END);
        titleBox.addView(titleView);

        subtitleView = new TextView(this);
        subtitleView.setText(hostLabel(startUrl) + " · Session saved");
        subtitleView.setTextColor(0xffbceb78);
        subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        subtitleView.setSingleLine(true);
        subtitleView.setEllipsize(TextUtils.TruncateAt.END);
        titleBox.addView(subtitleView);

        toolbar.addView(back, new LinearLayout.LayoutParams(dp(40), dp(36)));
        toolbar.addView(titleBox, new LinearLayout.LayoutParams(0, -2, 1));
        if (MODE_ATTENDANCE.equals(portalMode) || MODE_RESULTS.equals(portalMode)) {
            Button syncBtn = topButton("Sync");
            syncBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            syncBtn.setTextColor(0xff111827);
            syncBtn.setTypeface(Typeface.DEFAULT_BOLD);
            android.graphics.drawable.GradientDrawable pill = new android.graphics.drawable.GradientDrawable();
            pill.setColor(0xffbceb78);
            pill.setCornerRadius(dp(10));
            syncBtn.setBackground(pill);
            LinearLayout.LayoutParams syncLp = new LinearLayout.LayoutParams(dp(58), dp(32));
            syncLp.setMargins(dp(4), 0, dp(4), 0);
            toolbar.addView(syncBtn, syncLp);
            syncBtn.setOnClickListener(v -> {
                if (MODE_RESULTS.equals(portalMode)) captureResults();
                else captureAttendance(true);
            });
        }
        toolbar.addView(refresh, new LinearLayout.LayoutParams(dp(40), dp(36)));
        toolbar.addView(more, new LinearLayout.LayoutParams(dp(40), dp(36)));
        root.addView(toolbar);

        progressBar = new ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal);
        progressBar.setMax(100);
        progressBar.setVisibility(View.GONE);
        root.addView(progressBar, new LinearLayout.LayoutParams(-1, dp(3)));

        webView = new WebView(this);
        CookieManager cookieManager = CookieManager.getInstance();
        cookieManager.setAcceptCookie(true);
        cookieManager.setAcceptThirdPartyCookies(webView, true);

        WebSettings settings = webView.getSettings();
        settings.setJavaScriptEnabled(true);
        settings.setDomStorageEnabled(true);
        settings.setDatabaseEnabled(true);
        settings.setCacheMode(WebSettings.LOAD_DEFAULT);
        settings.setBuiltInZoomControls(true);
        settings.setDisplayZoomControls(false);
        settings.setUseWideViewPort(true);
        settings.setLoadWithOverviewMode(true);
        settings.setAllowFileAccess(false);
        settings.setAllowContentAccess(false);
        settings.setMixedContentMode(WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE);

        webView.setWebChromeClient(new WebChromeClient() {
            @Override public void onProgressChanged(WebView view, int newProgress) {
                progressBar.setProgress(newProgress);
                progressBar.setVisibility(newProgress >= 100 ? View.GONE : View.VISIBLE);
            }
        });

        webView.setWebViewClient(new WebViewClient() {
            @Override public boolean shouldOverrideUrlLoading(WebView view, WebResourceRequest request) {
                Uri uri = request.getUrl();
                String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
                if ("https".equals(scheme)) return false;
                if ("tel".equals(scheme) || "mailto".equals(scheme)) {
                    try { startActivity(new Intent(Intent.ACTION_VIEW, uri)); } catch (Exception ignored) { }
                    return true;
                }
                Toast.makeText(MiniBrowserActivity.this, "Blocked non-HTTPS redirect.", Toast.LENGTH_SHORT).show();
                return true;
            }

            @Override public void onPageFinished(WebView view, String url) {
                super.onPageFinished(view, url);
                CookieManager.getInstance().flush();
                subtitleView.setText(hostLabel(url) + " · Session saved");
                if (MODE_ATTENDANCE.equals(portalMode) && isSameHttpsHost(startUrl, url)) {
                    Prefs.get(MiniBrowserActivity.this).edit()
                            .putString(lastAttendanceUrlKey(MiniBrowserActivity.this), url).apply();
                    String autoJs = PortalCredentials.buildAutoFillScript(MiniBrowserActivity.this, MODE_ATTENDANCE);
                    if (!autoJs.isEmpty()) view.evaluateJavascript(autoJs, null);
                    syncHandler.removeCallbacks(autoCapture);
                    syncHandler.postDelayed(autoCapture, 2200L);
                } else if (MODE_RESULTS.equals(portalMode) && isSameHttpsHost(startUrl, url)) {
                    Prefs.get(MiniBrowserActivity.this).edit()
                            .putString(lastResultsUrlKey(MiniBrowserActivity.this), url).apply();
                    String autoJs = PortalCredentials.buildAutoFillScript(MiniBrowserActivity.this, MODE_RESULTS);
                    if (!autoJs.isEmpty()) view.evaluateJavascript(autoJs, null);
                }
            }
        });

        webView.setDownloadListener((url, userAgent, contentDisposition, mimeType, contentLength) -> {
            if (!isHttpsUrl(url)) return;
            try {
                startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
                Toast.makeText(this, "Opening download in system handler", Toast.LENGTH_SHORT).show();
            } catch (Exception ignored) {
                Toast.makeText(this, "No app available to download this file", Toast.LENGTH_SHORT).show();
            }
        });

        root.addView(webView, new LinearLayout.LayoutParams(-1, 0, 1));
        setContentView(root);

        back.setOnClickListener(v -> {
            if (webView.canGoBack()) webView.goBack();
            else finish();
        });
        refresh.setOnClickListener(v -> webView.reload());
        more.setOnClickListener(v -> showMenu());

        webView.loadUrl(startUrl);
    }

    private void showMenu() {
        String current = webView.getUrl();
        String activeUrl = isHttpsUrl(current) ? current : startUrl;
        boolean portal = MODE_ATTENDANCE.equals(portalMode) || MODE_RESULTS.equals(portalMode);
        boolean isRes = MODE_RESULTS.equals(portalMode);
        String[] options = portal
                ? new String[]{isRes ? "View saved results" : "View saved attendance details", "Edit portal link", "Pin current page as portal URL", "Open start URL", "Open in external browser", "Close mini browser", "Clear saved login cookies"}
                : new String[]{"Open start URL", "Open in external browser", "Close mini browser", "Clear saved login cookies"};
        new AlertDialog.Builder(this).setTitle("Mini browser").setItems(options, (d, which) -> {
            int offset = portal ? 0 : -3;
            if (portal && which == 0) {
                if (isRes) {
                    startActivity(new Intent(this, MainActivity.class)
                            .putExtra("open_results", true)
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));
                } else {
                    captureAttendance(false);
                    startActivity(new Intent(this, MainActivity.class)
                            .putExtra("open_attendance_details", true)
                            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP));
                }
                finish();
            } else if (portal && which == 1) {
                if (isRes) {
                    ResultsPortal.editLinkDialog(this, () -> {
                        startUrl = ResultsPortal.portalUrl(this);
                        webView.loadUrl(startUrl);
                    });
                } else {
                    AttendancePortal.editLinkDialog(this, () -> {
                        startUrl = AttendancePortal.portalUrl(this);
                        webView.loadUrl(startUrl);
                    });
                }
            } else if (portal && which == 2) {
                if (isHttpsUrl(activeUrl)) {
                    Prefs.get(this).edit()
                            .putString(isRes ? primaryResultsUrlKey(this) : primaryAttendanceUrlKey(this), activeUrl)
                            .putString(isRes ? lastResultsUrlKey(this) : lastAttendanceUrlKey(this), activeUrl)
                            .apply();
                    Toast.makeText(this, "Saved current portal page", Toast.LENGTH_SHORT).show();
                }
            } else if (which == 3 + offset) {
                webView.loadUrl(startUrl);
            } else if (which == 4 + offset) {
                try { startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(activeUrl))); }
                catch (Exception ignored) { Toast.makeText(this, "No external browser found.", Toast.LENGTH_SHORT).show(); }
            } else if (which == 5 + offset) {
                finish();
            } else if (which == 6 + offset) {
                new AlertDialog.Builder(this).setTitle("Clear saved session cookies?")
                        .setMessage("This signs you out of portals inside Semestra's mini browser.")
                        .setNegativeButton("Keep", null)
                        .setPositiveButton("Clear", (cd, cw) -> {
                            CookieManager cm = CookieManager.getInstance();
                            cm.removeAllCookies(ignored -> cm.flush());
                            webView.clearCache(true);
                            Prefs.get(this).edit().remove(lastAttendanceUrlKey(this)).remove(lastResultsUrlKey(this)).apply();
                            Toast.makeText(this, "Cleared mini browser cookies", Toast.LENGTH_SHORT).show();
                        }).show();
            }
        }).show();
    }

    private Button topButton(String text) {
        Button button = new Button(this);
        button.setText(text);
        button.setTextColor(Color.WHITE);
        button.setBackgroundColor(Color.TRANSPARENT);
        button.setAllCaps(false);
        button.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
        button.setPadding(0, 0, 0, 0);
        return button;
    }

    private static String hostLabel(String url) {
        if (url == null) return "";
        String host = Uri.parse(url).getHost();
        return host == null ? url : host;
    }

    @Override public void onBackPressed() {
        if (webView != null && webView.canGoBack()) webView.goBack();
        else super.onBackPressed();
    }

    @Override protected void onPause() {
        syncHandler.removeCallbacks(autoCapture);
        if (MODE_ATTENDANCE.equals(portalMode)) captureAttendance(false);
        CookieManager.getInstance().flush();
        if (webView != null) webView.onPause();
        super.onPause();
    }

    private void captureAttendance(boolean showFeedback) {
        if (!MODE_ATTENDANCE.equals(portalMode) || webView == null) return;
        String currentUrl = webView.getUrl();
        webView.evaluateJavascript("(function(){return document.body ? document.body.innerText : '';})()", raw -> {
            if (raw == null || "null".equals(raw)) {
                if (showFeedback) Toast.makeText(this, "Page still loading — try again in a second", Toast.LENGTH_SHORT).show();
                return;
            }
            String text;
            try {
                Object decoded = new org.json.JSONTokener(raw).nextValue();
                text = decoded == null ? "" : decoded.toString();
            } catch (Exception ignored) {
                text = raw;
            }
            boolean saved = AttendancePortal.parseAndSaveText(this, text, currentUrl);
            if (saved) {
                org.json.JSONObject snap = AttendancePortal.snapshot(this);
                int pct = snap.optInt("overallPercent", -1);
                int subCount = snap.optJSONArray("subjects") == null ? 0 : snap.optJSONArray("subjects").length();
                subtitleView.setText(hostLabel(currentUrl) + (pct >= 0 ? " · Synced " + pct + "%" : " · Synced"));
                if (showFeedback) {
                    String msg = pct >= 0
                            ? "Synced " + pct + "% overall" + (subCount > 0 ? " · " + subCount + " subjects" : "")
                            : "Synced " + subCount + " subjects";
                    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                }
            } else if (showFeedback) {
                Toast.makeText(this, "Sign in and open Home or Subjects tab to sync attendance", Toast.LENGTH_SHORT).show();
            }
        });
    }

    private void captureResults() {
        if (!MODE_RESULTS.equals(portalMode) || webView == null) return;
        String currentUrl = webView.getUrl();
        webView.evaluateJavascript(ResultsPortal.EXPAND_SEMESTERS_JS, expanded ->
                syncHandler.postDelayed(() -> {
                    if (webView == null) return;
                    webView.evaluateJavascript(ResultsPortal.EXTRACT_PAYLOAD_JS, raw -> {
                        String json;
                        try {
                            Object decoded = new org.json.JSONTokener(raw).nextValue();
                            json = decoded == null ? "" : decoded.toString();
                        } catch (Exception ignored) {
                            json = raw == null ? "" : raw;
                        }
                        if (ResultsPortal.parseAndSavePayload(this, json, currentUrl)) {
                            org.json.JSONObject snap = ResultsPortal.snapshot(this);
                            double cgpa = snap.optDouble("cgpa", -1);
                            String msg = cgpa >= 0
                                    ? String.format(Locale.US, "Synced CGPA %.2f", cgpa)
                                    : "Results synced";
                            subtitleView.setText(hostLabel(currentUrl) + " · " + msg);
                            ResultsPortal.setLastSyncStatus(this, msg);
                            Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
                        } else {
                            Toast.makeText(this, "Sign in to AITM Results first, then tap Sync", Toast.LENGTH_SHORT).show();
                        }
                    });
                }, 600L));
    }

    @Override protected void onResume() {
        super.onResume();
        if (webView != null) webView.onResume();
    }

    @Override protected void onDestroy() {
        CookieManager.getInstance().flush();
        if (webView != null) webView.destroy();
        super.onDestroy();
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }
}
