package com.scrollguard.focus;

/** In-memory policy for one short-video viewer visit; no video content is stored. */
final class ScrollSession {
    enum Mode { NONE, EXPLORE_ONE, COUNT }
    enum Action { IGNORE, STOP, COUNT }
    private static final long INITIAL_SETTLE_MS = 300;
    private static final long EVENT_COOLDOWN_MS = 900;
    private String pkg = "";
    private Mode mode = Mode.NONE;
    private long enteredAt;
    private long lastAcceptedAt = Long.MIN_VALUE;
    private int lastIndex = -1;
    private int lastOffset;
    private boolean stopped;

    boolean activeFor(String packageName) { return mode != Mode.NONE && pkg.equals(packageName); }
    Mode mode() { return mode; }

    /** Returns true only when a new viewer visit begins. */
    boolean begin(String packageName, Mode newMode, long now) {
        if (activeFor(packageName) && mode == newMode) return false;
        pkg = packageName;
        mode = newMode;
        enteredAt = now;
        lastAcceptedAt = Long.MIN_VALUE;
        lastIndex = -1;
        lastOffset = 0;
        stopped = false;
        return true;
    }

    Action onScroll(String packageName, long now, boolean viewerMotion, int index, int offset) {
        if (!activeFor(packageName) || stopped || !viewerMotion || now - enteredAt < INITIAL_SETTLE_MS) return Action.IGNORE;
        if (lastAcceptedAt != Long.MIN_VALUE && now - lastAcceptedAt < EVENT_COOLDOWN_MS) return Action.IGNORE;
        if (index >= 0 && index == lastIndex && offset == lastOffset
                && lastAcceptedAt != Long.MIN_VALUE && now - lastAcceptedAt < 2500) return Action.IGNORE;
        lastAcceptedAt = now;
        lastIndex = index;
        lastOffset = offset;
        if (mode == Mode.EXPLORE_ONE) { stopped = true; return Action.STOP; }
        return mode == Mode.COUNT ? Action.COUNT : Action.IGNORE;
    }

    void allowStopRetry() { stopped = false; lastAcceptedAt = Long.MIN_VALUE; }
    void reset() { pkg = ""; mode = Mode.NONE; stopped = false; }
}
