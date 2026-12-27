package exchange.core;

/** The step-through debugger stops at here() when the chosen event starts. See exchange.ide.Tracer. */
public final class Trace {
    private Trace() {}
    static int target = Integer.getInteger("exchange.trace", -1);

    static void event(int n) {
        if (target < 0) return;
        if (n == target) here();
        else if (n == target + 1) done();
    }

    static void here() {}
    static void done() {}
}
