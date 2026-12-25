package com.scrollguard.focus;
import android.content.Context;
public final class FocusEngineTest {
    private static void check(boolean value, String message) { if (!value) throw new AssertionError(message); }
    public static void main(String[] args) {
        Context context = new Context();
        FocusEngine.start(context, "pomodoro", 1, 1, 2);
        check(FocusEngine.targetCycles(context) == 2, "custom rounds");
        FocusEngine.togglePause(context);
        check(FocusEngine.isPaused(context), "pause");
        long remaining = FocusEngine.remainingMillis(context);
        Prefs.STORE.values.put("focus_engine_paused_at", System.currentTimeMillis() - 30_000L);
        check(FocusEngine.remainingMillis(context) > remaining, "paused clock is frozen");
        FocusEngine.togglePause(context);
        check(!FocusEngine.isPaused(context), "resume");
        Prefs.STORE.values.put("focus_engine_phase_end", System.currentTimeMillis() - 1L);
        check(FocusEngine.phase(context).equals("break"), "focus becomes break");
        Prefs.STORE.values.put("focus_engine_phase_end", System.currentTimeMillis() - 1L);
        check(FocusEngine.phase(context).equals("focus") && FocusEngine.cycle(context) == 2, "break becomes second round");
        Prefs.STORE.values.put("focus_engine_phase_end", System.currentTimeMillis() - 1L);
        check(FocusEngine.phase(context).equals("idle"), "session finishes after selected rounds");
        Prefs.strict = true;
        FocusEngine.start(context, "timer", 1, 1, 2);
        FocusEngine.togglePause(context);
        FocusEngine.stop(context);
        check(!FocusEngine.isPaused(context) && FocusEngine.activeFocus(context), "strict prevents pause and early stop");
        System.out.println("Focus timer checks passed");
    }
}
