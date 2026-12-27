package exchange.levels.jobs;

import exchange.core.Day;
import exchange.core.Day.Tone;
import exchange.core.Level;
import exchange.core.PlayerError;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.Supplier;

/** A short piece of work for a client: one class, one or two methods, small cases first and then a big one. */
abstract class Job extends Level {
    static final String[] STOCKS = {"ACME", "NOVA", "UMBRA", "COBALT", "WILLOW", "VELVET", "SUMMIT", "JUNIPER", "PINE", "ORBIT", "TIDAL", "FALCON"};
    static final String[] NAMES = {"Mara", "Theo", "June", "Ivo", "Sol", "Kit", "Ada", "Noor", "Finn", "Lena", "Nils", "Omar"};

    private final int number;
    private final String title, className;

    Job(int number, String title, String className) {
        this.number = number;
        this.title = title;
        this.className = className;
    }

    @Override public final String id() { return "job-" + number; }
    @Override public final String title() { return title; }
    @Override public final String folder() { return "jobs"; }
    @Override public final List<String> files() { return List.of(className); }
    @Override public final Map<String, String> starter() { return Map.of(className, code()); }

    /** The starter file. */
    abstract String code();

    final <T> T start(Day day, Class<T> view, Object... args) { return day.call(view, day.create(className, args)); }

    /** One call in a brief's example. result is null when the method returns nothing. */
    record Shown(String call, Object result, String why) {}

    /** The example as text for a brief. Results must come from the job's reference, so the brief can't be wrong. */
    static String example(List<Shown> calls) {
        StringBuilder out = new StringBuilder("```example");
        for (Shown s : calls) out.append('\n').append(s.call).append(s.result == null ? "" : "\n=> " + s.result).append('\n').append(s.why).append('\n');
        return out.append("```").toString();
    }

    /** Logs an answer beside the right one. Returns true if they're the same. */
    static boolean answer(Day day, Day.Goal goal, boolean same, String yours, String right) {
        day.line(same ? Tone.DEAL : Tone.PLAIN, "You: " + yours);
        return goal.expect(same, "Right answer: " + right);
    }

    /** "3 orders" or "1 order". */
    static String count(int n, String what) { return String.format("%,d %s%s", n, what, n == 1 ? "" : "s"); }

    /** A readable list. Long ones are cut. */
    static String list(List<?> items) {
        if (items == null) return "null";
        if (items.isEmpty()) return "nothing";
        List<String> out = new ArrayList<>();
        for (Object o : items) {
            if (out.size() == 14) return String.join(", ", out) + " and " + (items.size() - 14) + " more";
            out.add(String.valueOf(o));
        }
        return String.join(", ", out);
    }

    /** Time of day, from minutes since midnight or milliseconds since the open. */
    static String clock(int minutes) { return String.format("%02d:%02d", minutes / 60, minutes % 60); }

    static String stock(Random r) { return STOCKS[r.nextInt(STOCKS.length)]; }

    /**
     * The big request. Runs the player's code on another thread and gives up after `seconds`, so slow code
     * gets a clear answer. Returns null if it didn't finish.
     */
    static <T> T big(Day day, Day.Goal fast, double seconds, String what, Supplier<T> work) {
        day.event(what);
        day.led(Tone.PLAIN, "BIG REQUEST", "");
        day.watch(false);
        day.mute(true);
        Object[] got = new Object[1];
        Throwable[] threw = new Throwable[1];
        long from = System.nanoTime();
        Thread t = new Thread(() -> {
            try { got[0] = work.get(); } catch (Throwable e) { threw[0] = e; }
        }, "big request");
        t.setDaemon(true);
        t.start();
        try { t.join((long) (seconds * 1000)); } catch (InterruptedException e) { throw new IllegalStateException(e); }
        day.mute(false);
        if (t.isAlive()) {
            fast.fail(String.format("Still working after %.0f seconds", seconds));
            return null;
        }
        if (threw[0] instanceof PlayerError p) throw p;
        if (threw[0] != null) throw new PlayerError(threw[0]);
        double ms = (System.nanoTime() - from) / 1e6;
        day.line(Tone.DEAL, String.format("Done in %.1f ms", ms));
        day.led(Tone.DEAL, "BIG REQUEST", String.format("%.0f MS", ms));
        @SuppressWarnings("unchecked") T out = (T) got[0];
        return out;
    }
}
