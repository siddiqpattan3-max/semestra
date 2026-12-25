package com.scrollguard.focus;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.AccessibilityServiceInfo;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import java.util.Locale;
import java.util.Map;

/** Event-driven short-video guard and focus-session app allowlist. */
public final class GuardService extends AccessibilityService {
    private static volatile boolean connected;
    static boolean isConnected() { return connected; }
    private final Handler handler = new Handler(Looper.getMainLooper());
    private String pendingPackage = "";
    private String recentClick = "";
    private String recentClickPackage = "";
    private long recentClickAt = 0;
    private long lastScan = 0;
    private long lastBlock = 0;
    private boolean scanQueued = false;
    private boolean forceUsageRead = false;
    private String usagePackage = "";
    private String usageDay = "";
    private long usageAt = 0;
    private long usageMillis = 0;
    private long quotaDeadlineAt = 0;
    private String quotaPackage = "";
    private String retryPackage = "";
    private String shortAttemptPackage = "";
    private int shortBackAttempts = 0;
    private long scheduleCheckedAt = 0;
    private long scheduleBoundary = 0;
    private long feedNavigationUntil = 0;
    private long lastSeenAt = 0;
    private String lastSeenPackage = "";
    private int settlingChecks = 0;
    private long settlingUntil = 0;
    private final ScrollSession scrollSession = new ScrollSession();
    private ScrollCounterOverlay scrollOverlay;
    private YouTubeChannelPromptOverlay ytChannelOverlay;
    private String dismissedYtPromptKey = "";
    private boolean watchingOtherApps;
    private String viewerPackage = "";
    private long viewerLastSeen;
    private boolean instagramExploreVisible;
    private long exploreTapUntil;
    private long diagnosticAt;
    private String diagnosticState = "";
    private boolean screenReceiverRegistered;
    private final android.content.BroadcastReceiver screenChanges = new android.content.BroadcastReceiver() {
        @Override public void onReceive(android.content.Context c, android.content.Intent intent) {
            if (android.content.Intent.ACTION_SCREEN_OFF.equals(intent.getAction())) {
                endViewer(); handler.removeCallbacks(scanRunnable); scanQueued = false;
                handler.removeCallbacks(retryRunnable); handler.removeCallbacks(quotaRunnable);
                if (ytChannelOverlay != null) ytChannelOverlay.hide();
                dismissedYtPromptKey = "";
                recentClick = ""; exploreTapUntil = 0; instagramExploreVisible = false;
            } else {
                scheduleCheckedAt = 0; handler.removeCallbacks(transitionRunnable); handler.post(transitionRunnable);
            }
        }
    };
    private final SharedPreferences.OnSharedPreferenceChangeListener packageChanges = (prefs, key) -> {
        if (key == null) return;
        if ("focus_blocked_packages".equals(key) || key.startsWith("focus_engine_")
                || key.startsWith("schedule_") || "break_end".equals(key)
                || "pause_end".equals(key) || "strict".equals(key)
                || "short_video_daily_budget".equals(key)
                || "scroll_count_only".equals(key) || "scroll_count_unblocked".equals(key)
                || key.startsWith("focus_allow_")
                || YouTubeChannelGuard.PREF_PRODUCTIVE_ONLY.equals(key)
                || YouTubeChannelGuard.PREF_CHANNELS.equals(key)) {
            scheduleCheckedAt = 0;
            setWatchingOtherApps(!viewerPackage.isEmpty());
            if ("focus_blocked_packages".equals(key) && !watchingOtherApps) {
                AccessibilityServiceInfo info = getServiceInfo();
                if (info != null) {
                    info.packageNames = Prefs.monitoredPackages(this);
                    setServiceInfo(info);
                }
            }
            armTransition();
        }
    };

    @Override protected void onServiceConnected() {
        super.onServiceConnected();
        DetectorRules.configure(this);
        connected = true;
        if (!screenReceiverRegistered) {
            android.content.IntentFilter filter = new android.content.IntentFilter();
            filter.addAction(android.content.Intent.ACTION_SCREEN_OFF); filter.addAction(android.content.Intent.ACTION_USER_PRESENT);
            filter.addAction(android.content.Intent.ACTION_TIME_CHANGED); filter.addAction(android.content.Intent.ACTION_TIMEZONE_CHANGED);
            if (Build.VERSION.SDK_INT >= 33) registerReceiver(screenChanges, filter, RECEIVER_NOT_EXPORTED); else registerReceiver(screenChanges, filter);
            screenReceiverRegistered = true;
        }
        if (scrollOverlay == null) scrollOverlay = new ScrollCounterOverlay(this);
        AccessibilityServiceInfo info = getServiceInfo();
        if (info != null) {
            info.flags |= AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS | AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS;
            info.packageNames = Prefs.studying(this) ? null : Prefs.monitoredPackages(this);
            setServiceInfo(info);
            watchingOtherApps = Prefs.studying(this);
        }
        Prefs.get(this).registerOnSharedPreferenceChangeListener(packageChanges);
        Prefs.get(this).edit().putLong("guard_connected_at", System.currentTimeMillis()).apply();
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root != null) {
            String pkg = root.getPackageName() == null ? "" : root.getPackageName().toString();
            if (Build.VERSION.SDK_INT < 33) root.recycle();
            if (!Prefs.key(pkg).isEmpty() || Prefs.focusBlockedPackages(this).contains(pkg)
                    || Prefs.studying(this)) {
                pendingPackage = pkg;
                settlingChecks = 3;
                settlingUntil = SystemClock.elapsedRealtime() + 1800;
                scheduleRetry(pkg, 100);
            }
        }
        armTransition();
    }

    private final Runnable scanRunnable = () -> {
        scanQueued = false;
        String pkg = pendingPackage;
        boolean force = forceUsageRead;
        forceUsageRead = false;
        scan(pkg, force);
    };
    private final Runnable quotaRunnable = () -> {
        String pkg = quotaPackage;
        quotaDeadlineAt = 0;
        quotaPackage = "";
        scan(pkg, false);
    };
    private final Runnable retryRunnable = () -> {
        String pkg = retryPackage;
        retryPackage = "";
        scan(pkg, false);
    };
    private final Runnable transitionRunnable = () -> {
        setWatchingOtherApps(!viewerPackage.isEmpty());
        AccessibilityNodeInfo active = getRootInActiveWindow();
        String pkg = active == null || active.getPackageName() == null ? pendingPackage : active.getPackageName().toString();
        if (active != null && Build.VERSION.SDK_INT < 33) active.recycle();
        pendingPackage = pkg;
        scan(pkg, true);
        armTransition();
    };
    private final Runnable viewerGoneRunnable = () -> {
        if (!viewerPackage.isEmpty() && SystemClock.elapsedRealtime() - viewerLastSeen >= 1000) endViewer();
    };
    private final Runnable foregroundCheckRunnable = () -> {
        if (!watchingOtherApps || viewerPackage.isEmpty()) return;
        AccessibilityNodeInfo active = getRootInActiveWindow();
        String foreground = active == null || active.getPackageName() == null ? "" : active.getPackageName().toString();
        if (active != null && Build.VERSION.SDK_INT < 33) active.recycle();
        if (!viewerPackage.equals(foreground)) endViewer();
    };

    @Override public void onAccessibilityEvent(AccessibilityEvent event) {
        String pkg = event.getPackageName() == null ? "" : event.getPackageName().toString();
        if (Prefs.key(pkg).isEmpty()) {
            if (Prefs.focusBlockedPackages(this).contains(pkg) || Prefs.studying(this)) {
                pendingPackage = pkg;
                if (!scanQueued && (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                        || event.getEventType() == AccessibilityEvent.TYPE_WINDOWS_CHANGED)) {
                    scanQueued = true; handler.postDelayed(scanRunnable, 35);
                }
            }
            if (watchingOtherApps && (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                    || event.getEventType() == AccessibilityEvent.TYPE_WINDOWS_CHANGED)) {
                handler.removeCallbacks(foregroundCheckRunnable);
                handler.postDelayed(foregroundCheckRunnable, 120);
            }
            return;
        }
        if (!viewerPackage.isEmpty() && !viewerPackage.equals(pkg)) {
            AccessibilityNodeInfo active = getRootInActiveWindow();
            String foreground = active == null || active.getPackageName() == null ? "" : active.getPackageName().toString();
            if (active != null && Build.VERSION.SDK_INT < 33) active.recycle();
            if (!pkg.equals(foreground)) return;
            endViewer();
        }
        long observedAt = System.currentTimeMillis();
        if (!pkg.equals(lastSeenPackage) || observedAt - lastSeenAt >= 30_000) {
            lastSeenPackage = pkg;
            lastSeenAt = observedAt;
            Prefs.get(this).edit().putLong("guard_last_seen", observedAt)
                    .putString("guard_last_seen_pkg", Prefs.key(pkg)).apply();
        }
        if (event.getEventType() == AccessibilityEvent.TYPE_VIEW_CLICKED) {
            String hint = String.valueOf(event.getText()).toLowerCase(Locale.ROOT);
            AccessibilityNodeInfo source = event.getSource();
            if (source != null) {
                hint += ShortFormDetector.clickHint(source);
                if (Build.VERSION.SDK_INT < 33) source.recycle();
            }
            recentClick = hint;
            recentClickPackage = pkg;
            recentClickAt = SystemClock.elapsedRealtime();
            boolean navTap = hint.contains("clips_tab") || hint.contains("reels_tab") || hint.contains("reel_tab")
                    || hint.contains("feed_tab") || hint.contains("home_tab");
            if (Prefs.INSTAGRAM.equals(pkg) && navTap) {
                exploreTapUntil = 0;
                instagramExploreVisible = false;
                if (pkg.equals(viewerPackage)) endViewer();
            } else if (Prefs.INSTAGRAM.equals(pkg) && instagramExploreVisible && !scrollSession.activeFor(pkg)) {
                exploreTapUntil = recentClickAt + 4000;
            }
        }
        if (event.getEventType() == AccessibilityEvent.TYPE_VIEW_SCROLLED && scrollSession.activeFor(pkg)) {
            boolean motion = ShortFormDetector.isViewerScroll(event, pkg,
                    getResources().getDisplayMetrics().widthPixels, getResources().getDisplayMetrics().heightPixels,
                    (int) (24 * getResources().getDisplayMetrics().density));
            if (motion) motion = isCurrentViewer(pkg);
            ScrollSession.Action action = scrollSession.onScroll(pkg, SystemClock.elapsedRealtime(), motion,
                    event.getFromIndex(), event.getScrollY());
            if (action == ScrollSession.Action.COUNT) {
                int budget = Prefs.shortVideoBudget(this);
                boolean enforcingBudget = budget > 0 && Prefs.protectedShorts(this, pkg)
                        && !Prefs.countOnly(this) && !Prefs.paused(this) && !Prefs.focusActive(this);
                if (enforcingBudget && Prefs.videosSeenToday(this) >= budget) {
                    if (performGlobalAction(GLOBAL_ACTION_BACK)) {
                        lastBlock = SystemClock.elapsedRealtime();
                        Prefs.countBlock(this, pkg, "Daily short-video budget");
                        endViewer();
                        scheduleRetry(pkg, 700);
                    } else {
                        scheduleRetry(pkg, 300);
                    }
                } else {
                    Prefs.recordScroll(this, pkg);
                    long seen = Prefs.recordVideoSeen(this, pkg);
                    if (watchingOtherApps && Prefs.showScrollOverlay(this) && scrollOverlay != null) {
                        scrollOverlay.show(pkg, seen, Prefs.videosSeenToday(this), enforcingBudget ? budget : 0);
                    }
                }
            } else if (action == ScrollSession.Action.STOP) {
                if (performGlobalAction(GLOBAL_ACTION_BACK)) {
                    lastBlock = SystemClock.elapsedRealtime();
                    Prefs.countBlock(this, pkg, "Returned after one Explore Reel");
                    exploreTapUntil = 0;
                    instagramExploreVisible = false;
                    endViewer();
                    scheduleRetry(pkg, 800);
                } else scrollSession.allowStopRetry();
            }
        }
        if (event.getEventType() == AccessibilityEvent.TYPE_VIEW_CLICKED
                || event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
                || event.getEventType() == AccessibilityEvent.TYPE_VIEW_SCROLLED) {
            settlingChecks = 3;
            settlingUntil = SystemClock.elapsedRealtime() + 1600;
        }
        if (event.getEventType() == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) forceUsageRead = true;
        pendingPackage = pkg;
        if (scanQueued) return;
        scanQueued = true;
        long since = SystemClock.elapsedRealtime() - lastScan;
        long delay = event.getEventType() == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED ? Math.max(80, 220 - since) : 35;
        handler.postDelayed(scanRunnable, delay);
    }

    private void scan(String pkg, boolean forceQuota) {
        if (Prefs.key(pkg).isEmpty()) {
            if (!Prefs.focusBlockedPackages(this).contains(pkg) && !Prefs.studying(this)) return;
            AccessibilityNodeInfo active = getRootInActiveWindow();
            if (active == null) { settleAgain(pkg); return; }
            boolean foreground = active.getPackageName() != null && pkg.equals(active.getPackageName().toString());
            boolean lockedSettings = foreground && Prefs.studying(this) && !Prefs.paused(this)
                    && isProtectedSettingsPackage(pkg) && isLockedSettingsScreen(active);
            if (Build.VERSION.SDK_INT < 33) active.recycle();
            if (!foreground) return;
            armTransition();
            boolean deny = lockedSettings || (Prefs.studying(this) ? !Prefs.allowedDuringFocus(this, pkg)
                    : Prefs.focusActive(this) && Prefs.focusBlockedPackages(this).contains(pkg)
                        && !Prefs.isImportantApp(this, pkg));
            if (deny && !Prefs.paused(this)) {
                long now = SystemClock.elapsedRealtime();
                if (now - lastBlock <= 650) scheduleRetry(pkg, 700 - (now - lastBlock));
                else {
                    if (lockedSettings) performGlobalAction(GLOBAL_ACTION_BACK);
                    if (performGlobalAction(GLOBAL_ACTION_HOME)) {
                        lastBlock = now;
                        Prefs.countBlock(this, pkg, lockedSettings ? "Focus lock: Accessibility & Uninstall" : "Focus app allowlist");
                        if (lockedSettings) {
                            handler.post(() -> android.widget.Toast.makeText(
                                    GuardService.this,
                                    "Focus mode: Accessibility & Uninstall settings are locked",
                                    android.widget.Toast.LENGTH_SHORT).show());
                        }
                    }
                }
            }
            return;
        }
        boolean shortRule = Prefs.protectedShorts(this, pkg);
        int limit = Prefs.limit(this, pkg);
        int launchLimit = Prefs.launchLimit(this, pkg);
        boolean paused = Prefs.paused(this);
        boolean countOnly = Prefs.countOnly(this);
        boolean withinBudget = shortRule && !paused && !countOnly && Prefs.budgetAllows(this, scrollSession.activeFor(pkg));
        boolean countViewing = (Prefs.countUnblocked(this) && (paused || countOnly || !shortRule)) || withinBudget;
        boolean blockShorts = shortRule && !paused && !countOnly && !withinBudget;
        if (!blockShorts && !countViewing && limit <= 0 && launchLimit <= 0 && !StudySchedules.hasEnabled(this)) {
            if (pkg.equals(viewerPackage)) endViewer();
            return;
        }
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) { viewerTemporarilyMissing(); settleAgain(pkg); return; }
        if (root.getPackageName() == null || !pkg.equals(root.getPackageName().toString())) {
            if (root != null && Build.VERSION.SDK_INT < 33) root.recycle();
            resetForeground(pkg);
            return;
        }
        try {
        lastScan = SystemClock.elapsedRealtime();
        armTransition();
        if (Prefs.studying(this) && !Prefs.paused(this) && !Prefs.allowedDuringFocus(this, pkg)) {
            if (pkg.equals(viewerPackage)) endViewer();
            long now = SystemClock.elapsedRealtime();
            if (now - lastBlock <= 650) scheduleRetry(pkg, 700 - (now - lastBlock));
            else if (performGlobalAction(GLOBAL_ACTION_HOME)) {
                lastBlock = now;
                Prefs.countBlock(this, pkg, "Focus app allowlist");
            }
            return;
        }
        boolean wholeApp = !paused && Prefs.wholeApp(this, pkg);
        boolean overLimit = !paused && limit > 0 && overLimit(pkg, limit, forceQuota);
        boolean overLaunches = !paused && launchLimit > 0 && forceQuota
                && UsageTracker.launchCountToday(this, pkg) > launchLimit;
        if (wholeApp || overLimit || overLaunches) {
            if (pkg.equals(viewerPackage)) endViewer();
            long now = SystemClock.elapsedRealtime();
            if (now - lastBlock <= 650) {
                scheduleRetry(pkg, 700 - (now - lastBlock));
            } else if (performGlobalAction(GLOBAL_ACTION_HOME)) {
                lastBlock = now;
                Prefs.countBlock(this, pkg, wholeApp ? "Entire app" : overLimit ? "Daily limit" : "Daily launch limit");
            }
            return;
        }
        if (Prefs.studying(this) && !paused && Prefs.isYoutube(pkg)
                && Prefs.allowedDuringFocus(this, pkg)
                && YouTubeChannelGuard.isProductiveOnlyEnabled(this)) {
            YouTubeChannelGuard.WatchInspection inspection = YouTubeChannelGuard.inspectWatchScreen(this, root);
            if (inspection.decision == YouTubeChannelGuard.Decision.ALLOWED || inspection.decision == YouTubeChannelGuard.Decision.NONE) {
                if (ytChannelOverlay != null) ytChannelOverlay.hide();
            } else if (inspection.decision == YouTubeChannelGuard.Decision.BLOCKED) {
                if (ytChannelOverlay != null) ytChannelOverlay.hide();
                if (pkg.equals(viewerPackage)) endViewer();
                long now = SystemClock.elapsedRealtime();
                if (now - lastBlock <= 1200) {
                    scheduleRetry(pkg, 1250 - (now - lastBlock));
                } else if (performGlobalAction(GLOBAL_ACTION_BACK)) {
                    lastBlock = now;
                    Prefs.countBlock(this, pkg, "Non-productive YouTube channel");
                    handler.post(() -> android.widget.Toast.makeText(
                            GuardService.this,
                            "Focus: blocked non-productive channel",
                            android.widget.Toast.LENGTH_SHORT).show());
                }
                return;
            } else if (inspection.decision == YouTubeChannelGuard.Decision.ASK
                    && !inspection.lookupKey.isEmpty()
                    && !inspection.lookupKey.equals(dismissedYtPromptKey)) {
                if (ytChannelOverlay == null) ytChannelOverlay = new YouTubeChannelPromptOverlay(this);
                String label = inspection.channelLabel;
                String key = inspection.lookupKey;
                handler.post(() -> {
                    if (ytChannelOverlay == null) return;
                    ytChannelOverlay.show(
                            key,
                            label,
                            () -> {
                                YouTubeChannelGuard.addChannel(GuardService.this, label);
                                dismissedYtPromptKey = "";
                                android.widget.Toast.makeText(GuardService.this,
                                        "Saved \"" + label + "\" to productive channels",
                                        android.widget.Toast.LENGTH_SHORT).show();
                            },
                            () -> {
                                YouTubeChannelGuard.addBlockedChannel(GuardService.this, label);
                                dismissedYtPromptKey = "";
                                performGlobalAction(GLOBAL_ACTION_BACK);
                                Prefs.countBlock(GuardService.this, pkg, "Non-productive YouTube channel");
                            },
                            () -> dismissedYtPromptKey = key
                    );
                });
            }
        } else if (ytChannelOverlay != null) {
            ytChannelOverlay.hide();
        }
        if (!blockShorts && !countViewing) { resetShortAttempt(pkg); if (pkg.equals(viewerPackage)) endViewer(); return; }
        if (blockShorts && SystemClock.elapsedRealtime() < feedNavigationUntil && Prefs.INSTAGRAM.equals(pkg)) return;
        String hint = pkg.equals(recentClickPackage) && SystemClock.elapsedRealtime() - recentClickAt < 2_000 ? recentClick : "";
        ShortFormDetector.ScreenState screen = ShortFormDetector.inspect(root, pkg, hint,
                getResources().getDisplayMetrics().widthPixels,
                getResources().getDisplayMetrics().heightPixels);
        String state = pkg + ":" + screen.viewer;
        if (!state.equals(diagnosticState) || SystemClock.elapsedRealtime() - diagnosticAt > 30_000) {
            diagnosticState = state; diagnosticAt = SystemClock.elapsedRealtime();
            Prefs.get(this).edit().putString("guard_last_decision", Prefs.key(pkg) + ": "
                    + (screen.viewer ? "short-video viewer recognized" : "ordinary screen; no viewer recognized"))
                    .putLong("guard_last_decision_at", System.currentTimeMillis()).apply();
        }
        if (!screen.viewer) {
            instagramExploreVisible = Prefs.INSTAGRAM.equals(pkg) && screen.instagramExplore;
            if (instagramExploreVisible && pkg.equals(viewerPackage)) endViewer();
            else viewerTemporarilyMissing();
            resetShortAttempt(pkg); settleAgain(pkg); return;
        }
        long now = SystemClock.elapsedRealtime();
        boolean exploreOne = blockShorts && Prefs.INSTAGRAM.equals(pkg) && Prefs.allowExploreOne(this)
                && ((scrollSession.activeFor(pkg) && scrollSession.mode() == ScrollSession.Mode.EXPLORE_ONE)
                    || now < exploreTapUntil);
        instagramExploreVisible = false;
        if (countViewing || exploreOne) {
            boolean newViewer = scrollSession.begin(pkg, countViewing ? ScrollSession.Mode.COUNT : ScrollSession.Mode.EXPLORE_ONE, now);
            viewerPackage = pkg;
            viewerLastSeen = now;
            handler.removeCallbacks(viewerGoneRunnable);
            boolean canWatchForeground = setWatchingOtherApps(true);
            if (exploreOne && !canWatchForeground) {
                endViewer();
                exploreTapUntil = 0;
            } else {
                long seen = newViewer ? Prefs.recordVideoSeen(this, pkg) : Prefs.videosSeenTodayFor(this, pkg);
                int activeBudget = withinBudget ? Prefs.shortVideoBudget(this) : 0;
                if (canWatchForeground && Prefs.showScrollOverlay(this) && scrollOverlay != null) scrollOverlay.show(pkg, seen, Prefs.videosSeenToday(this), activeBudget);
                else if (scrollOverlay != null) scrollOverlay.hide();
                resetShortAttempt(pkg);
                return;
            }
        }
        if (pkg.equals(viewerPackage)) endViewer();
        if (!pkg.equals(shortAttemptPackage)) {
            shortAttemptPackage = pkg;
            shortBackAttempts = 0;
        }
        if (now - lastBlock <= 650) {
            scheduleRetry(pkg, 700 - (now - lastBlock));
            return;
        }
        if (ShortFormDetector.openInstagramFeed(root, pkg)) {
            lastBlock = now;
            shortBackAttempts = 0;
            feedNavigationUntil = now + 1800;
            Prefs.countBlock(this, pkg, "Instagram feed tab");
            scheduleRetry(pkg, 1900);
        } else if (shortBackAttempts >= 2) {
            // A Shorts-only rule must not silently become an entire-app rule.
            Prefs.get(this).edit().putString("guard_last_decision", Prefs.key(pkg)
                    + ": viewer did not close after Back; report a missed block in Protection health").apply();
            shortBackAttempts = 0;
            lastBlock = now;
        } else if (performGlobalAction(GLOBAL_ACTION_BACK)) {
            lastBlock = now;
            shortBackAttempts++;
            Prefs.countBlock(this, pkg, "Back from video");
            scheduleRetry(pkg, 720);
        }
        } finally {
            if (Build.VERSION.SDK_INT < 33) root.recycle();
        }
    }

    private void scheduleRetry(String pkg, long delay) {
        retryPackage = pkg;
        handler.removeCallbacks(retryRunnable);
        handler.postDelayed(retryRunnable, Math.max(100, delay));
    }

    private void settleAgain(String pkg) {
        if (settlingChecks > 0 && SystemClock.elapsedRealtime() < settlingUntil) {
            settlingChecks--;
            scheduleRetry(pkg, 300);
        }
    }

    private boolean isCurrentViewer(String pkg) {
        AccessibilityNodeInfo root = getRootInActiveWindow();
        if (root == null) return false;
        try {
            return root.getPackageName() != null && pkg.equals(root.getPackageName().toString())
                    && ShortFormDetector.isViewer(root, pkg, "", getResources().getDisplayMetrics().widthPixels,
                            getResources().getDisplayMetrics().heightPixels);
        } finally {
            if (Build.VERSION.SDK_INT < 33) root.recycle();
        }
    }

    private void viewerTemporarilyMissing() {
        if (scrollOverlay != null) scrollOverlay.hide();
        if (!viewerPackage.isEmpty()) {
            handler.removeCallbacks(viewerGoneRunnable);
            handler.postDelayed(viewerGoneRunnable, 1050);
        }
    }

    private void endViewer() {
        handler.removeCallbacks(viewerGoneRunnable);
        handler.removeCallbacks(foregroundCheckRunnable);
        if (scrollOverlay != null) scrollOverlay.hide();
        scrollSession.reset();
        viewerPackage = "";
        viewerLastSeen = 0;
        setWatchingOtherApps(false);
    }

    /** Observe all apps only during a focus round or short-video viewer session. */
    private boolean setWatchingOtherApps(boolean watch) {
        boolean observeAll = watch || Prefs.studying(this);
        if (watchingOtherApps == observeAll) return true;
        AccessibilityServiceInfo info = getServiceInfo();
        if (info == null) { if (!observeAll) watchingOtherApps = false; return false; }
        info.packageNames = observeAll ? null : Prefs.monitoredPackages(this);
        try {
            setServiceInfo(info);
            watchingOtherApps = observeAll;
            return true;
        } catch (RuntimeException ignored) {
            if (!observeAll) watchingOtherApps = false;
            return false;
        }
    }

    static boolean isProtectedSettingsPackage(String pkg) {
        return "com.android.settings".equals(pkg)
                || "com.android.packageinstaller".equals(pkg)
                || "com.google.android.packageinstaller".equals(pkg)
                || "com.vivo.permissionmanager".equals(pkg)
                || "com.iqoo.secure".equals(pkg);
    }

    static boolean isLockedSettingsScreen(AccessibilityNodeInfo root) {
        if (root == null) return false;
        StringBuilder sb = new StringBuilder();
        collectScreenText(root, sb, 0, new int[]{0});
        return isLockedSettingsText(sb.toString());
    }

    static boolean isLockedSettingsText(String rawText) {
        if (rawText == null || rawText.trim().isEmpty()) return false;
        String text = rawText.toLowerCase(Locale.US);
        if (text.contains("accessibility") || text.contains("semestra study shield")
                || text.contains("downloaded apps") || text.contains("installed services")) {
            return true;
        }
        boolean mentionsApp = text.contains("semestra") || text.contains("com.scrollguard.focus");
        if (mentionsApp && (text.contains("uninstall") || text.contains("force stop")
                || text.contains("disable") || text.contains("deactivate")
                || text.contains("device admin") || text.contains("app info"))) {
            return true;
        }
        return text.contains("device admin") && text.contains("deactivate");
    }

    private static void collectScreenText(AccessibilityNodeInfo node, StringBuilder sb, int depth, int[] visited) {
        if (node == null || depth > 12 || visited[0] > 140 || sb.length() > 2400) return;
        visited[0]++;
        CharSequence t = node.getText();
        CharSequence d = node.getContentDescription();
        if (t != null && t.length() > 0) sb.append(t).append(' ');
        if (d != null && d.length() > 0) sb.append(d).append(' ');
        int count = node.getChildCount();
        for (int i = 0; i < count; i++) {
            AccessibilityNodeInfo child = node.getChild(i);
            if (child != null) {
                collectScreenText(child, sb, depth + 1, visited);
                if (Build.VERSION.SDK_INT < 33) child.recycle();
            }
        }
    }

    private void resetShortAttempt(String pkg) {
        if (pkg.equals(shortAttemptPackage)) {
            shortAttemptPackage = "";
            shortBackAttempts = 0;
        }
        if (pkg.equals(retryPackage)) {
            handler.removeCallbacks(retryRunnable);
            retryPackage = "";
        }
    }

    private void resetForeground(String pkg) {
        if (pkg.equals(viewerPackage)) endViewer();
        if (Prefs.isYoutube(pkg) && ytChannelOverlay != null) ytChannelOverlay.hide();
        if (Prefs.INSTAGRAM.equals(pkg)) { instagramExploreVisible = false; exploreTapUntil = 0; }
        resetShortAttempt(pkg);
        if (pkg.equals(usagePackage)) {
            usagePackage = "";
            usageAt = 0;
            usageMillis = 0;
        }
        if (pkg.equals(quotaPackage)) {
            handler.removeCallbacks(quotaRunnable);
            quotaDeadlineAt = 0;
            quotaPackage = "";
        }
    }

    private boolean overLimit(String pkg, int minutes, boolean force) {
        if (!UsageTracker.hasAccess(this)) return false;
        long now = System.currentTimeMillis();
        String day = dayKey(now);
        boolean sameSession = pkg.equals(usagePackage) && day.equals(usageDay) && usageAt > 0;
        if (force || !sameSession || now - usageAt > 60_000) {
            boolean leftApp = sameSession && UsageTracker.otherAppOpenedSince(this, pkg, usageAt, now);
            long priorEstimate = usageMillis + Math.max(0, now - usageAt);
            Map<String, Long> all = UsageTracker.today(this);
            long system = all.containsKey(pkg) ? all.get(pkg) : 0;
            usageMillis = sameSession && !leftApp ? Math.max(system, priorEstimate) : system;
            usageAt = now;
            usagePackage = pkg;
            usageDay = day;
        }
        long estimated = usageMillis + Math.max(0, now - usageAt);
        long remaining = minutes * 60_000L - estimated;
        if (remaining <= 0) return true;
        long nextMidnight = nextMidnight(now);
        long deadline = Math.min(now + remaining, nextMidnight);
        if (quotaDeadlineAt == 0 || !pkg.equals(quotaPackage) || Math.abs(quotaDeadlineAt - deadline) > 1000) {
            handler.removeCallbacks(quotaRunnable);
            quotaPackage = pkg;
            quotaDeadlineAt = deadline;
            handler.postDelayed(quotaRunnable, Math.max(1000, deadline - now));
        }
        return false;
    }

    private String dayKey(long time) {
        java.util.Calendar c = java.util.Calendar.getInstance(); c.setTimeInMillis(time);
        return c.get(java.util.Calendar.YEAR) + "-" + c.get(java.util.Calendar.DAY_OF_YEAR);
    }

    private long nextMidnight(long time) {
        java.util.Calendar c = java.util.Calendar.getInstance(); c.setTimeInMillis(time);
        c.add(java.util.Calendar.DAY_OF_YEAR, 1);
        c.set(java.util.Calendar.HOUR_OF_DAY, 0); c.set(java.util.Calendar.MINUTE, 0);
        c.set(java.util.Calendar.SECOND, 0); c.set(java.util.Calendar.MILLISECOND, 0);
        return c.getTimeInMillis();
    }

    private void armTransition() {
        handler.removeCallbacks(transitionRunnable);
        long now = System.currentTimeMillis();
        if (now >= scheduleBoundary || now - scheduleCheckedAt > 30_000 || scheduleCheckedAt == 0) {
            scheduleBoundary = Prefs.nextScheduleBoundary(this);
            scheduleCheckedAt = now;
        }
        long next = scheduleBoundary;
        long pause = Prefs.get(this).getLong("pause_end", 0);
        long breakEnd = Prefs.get(this).getLong("break_end", 0);
        long focus = FocusEngine.remainingMillis(this);
        if (pause > now) next = next == 0 ? pause : Math.min(next, pause);
        if (breakEnd > now) next = next == 0 ? breakEnd : Math.min(next, breakEnd);
        if (focus > 0 && !FocusEngine.isPaused(this)) next = next == 0 ? now + focus : Math.min(next, now + focus);
        if (next > now) handler.postDelayed(transitionRunnable, Math.max(100, next - now));
    }

    @Override public void onInterrupt() {
        endViewer();
        instagramExploreVisible = false;
        exploreTapUntil = 0;
        handler.removeCallbacks(scanRunnable);
        handler.removeCallbacks(quotaRunnable);
        handler.removeCallbacks(transitionRunnable);
        handler.removeCallbacks(retryRunnable);
        scanQueued = false;
    }
    @Override public void onDestroy() {
        if (screenReceiverRegistered) { unregisterReceiver(screenChanges); screenReceiverRegistered = false; }
        Prefs.get(this).unregisterOnSharedPreferenceChangeListener(packageChanges);
        connected = false; Prefs.get(this).edit().putLong("guard_disconnected_at",System.currentTimeMillis()).apply();
        onInterrupt(); super.onDestroy();
    }
}
