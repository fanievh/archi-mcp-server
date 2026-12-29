package net.vheerden.archi.mcp.registry;

import java.util.ArrayList;
import java.util.List;

/**
 * The warnings a tool call put among its {@code nextSteps}, recorded on the thread that runs the call.
 *
 * <p>A full reply keeps every warning where it always was, in {@code nextSteps}. A compact reply has no
 * {@code nextSteps} (a few tools keep the rest of theirs, see {@link CommandRegistry#KEEP_NEXT_STEPS}), so
 * {@link CommandRegistry} moves the entries recorded here into a top-level {@code warnings} array. A step is
 * a warning when it reports something lost, skipped, cut, clipped, regressed or dropped, or a change that was
 * not applied; a navigation hint is not.</p>
 *
 * <p>Only a recorded text that the reply's {@code nextSteps} actually carries is moved, so a warning
 * recorded on a branch that did not reach the reply never appears.</p>
 */
public final class CallWarnings {

    private static final ThreadLocal<List<String>> RECORDED = ThreadLocal.withInitial(ArrayList::new);

    private CallWarnings() {
    }

    /**
     * Records {@code text} as a warning of the current call and returns it unchanged, so a handler can
     * write {@code steps.add(CallWarnings.record(text))}.
     */
    public static String record(String text) {
        if (text != null) {
            RECORDED.get().add(text);
        }
        return text;
    }

    /** Forgets anything recorded on this thread, at the start of a call. */
    static void begin() {
        RECORDED.get().clear();
    }

    /** What the current call recorded, which is then forgotten. */
    static List<String> take() {
        List<String> recorded = new ArrayList<>(RECORDED.get());
        RECORDED.get().clear();
        return recorded;
    }
}
