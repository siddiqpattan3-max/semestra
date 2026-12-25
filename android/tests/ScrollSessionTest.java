package com.scrollguard.focus;

/** Small JVM checks for real viewer visits, app switches, and duplicate scroll events. */
public final class ScrollSessionTest {
    private static void expect(String name, ScrollSession.Action actual, ScrollSession.Action expected) {
        if (actual != expected) throw new AssertionError(name + ": expected " + expected + ", got " + actual);
    }
    private static void expect(String name, boolean actual, boolean expected) {
        if (actual != expected) throw new AssertionError(name + ": expected " + expected + ", got " + actual);
    }
    public static void main(String[] args) {
        ScrollSession session = new ScrollSession();
        String instagram = "com.instagram.android", youtube = "com.google.android.youtube";
        expect("first viewer is new", session.begin(instagram, ScrollSession.Mode.EXPLORE_ONE, 1000), true);
        expect("same viewer is not double-counted", session.begin(instagram, ScrollSession.Mode.EXPLORE_ONE, 1200), false);
        expect("viewer loading does not close first Reel", session.onScroll(instagram, 1100, true, 0, 0), ScrollSession.Action.IGNORE);
        expect("caption scrolling is ignored", session.onScroll(instagram, 1600, false, 1, 0), ScrollSession.Action.IGNORE);
        expect("first Explore swipe exits", session.onScroll(instagram, 1700, true, 1, 300), ScrollSession.Action.STOP);
        expect("duplicate stop ignored", session.onScroll(instagram, 3000, true, 1, 300), ScrollSession.Action.IGNORE);
        session.reset();
        expect("new visit after exit", session.begin(instagram, ScrollSession.Mode.COUNT, 4000), true);
        expect("first detected scroll", session.onScroll(instagram, 4400, true, 1, 300), ScrollSession.Action.COUNT);
        expect("duplicate event burst", session.onScroll(instagram, 4700, true, 1, 310), ScrollSession.Action.IGNORE);
        expect("same position after burst", session.onScroll(instagram, 5500, true, 1, 300), ScrollSession.Action.IGNORE);
        expect("next video", session.onScroll(instagram, 5700, true, 2, 600), ScrollSession.Action.COUNT);
        expect("different app ignored", session.onScroll(youtube, 7000, true, 3, 900), ScrollSession.Action.IGNORE);
        expect("different app starts a new visit", session.begin(youtube, ScrollSession.Mode.COUNT, 7000), true);
        expect("new app has its own settling time", session.onScroll(youtube, 7100, true, 0, 0), ScrollSession.Action.IGNORE);
        expect("new app scroll counted", session.onScroll(youtube, 7400, true, 1, 300), ScrollSession.Action.COUNT);
        System.out.println("15 short-video session checks passed");
    }
}
