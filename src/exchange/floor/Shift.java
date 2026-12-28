package exchange.floor;

import exchange.core.Day;
import exchange.core.Explain;
import exchange.core.Json;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.function.IntConsumer;
import java.util.function.Supplier;

/**
 * One station's day, recorded. Times are seconds on screen, and the page shows nothing before its time.
 * Call things in any order; the page sorts by time.
 */
public final class Shift {
    /** 1 is Monday, 5 is Friday. */
    public final int day;
    /** The same every time for the same day, so two versions of a class face the same market. */
    public final Random random;
    /** How long the scene lasts on screen, in seconds. Aim for 18 to 25. */
    public double end = 20;
    /** One line for the key bar, such as "One second here is a tenth of a millisecond". */
    public String clock = "";

    /** True when what waits in the queues is simply work still to do, so a big pile isn't a problem and isn't drawn in red. */
    public boolean calm;

    private final Day maker = Day.offscreen(1);
    private final Map<String, Object> client = new LinkedHashMap<>();
    private final List<Object> lines = new ArrayList<>(), queues = new ArrayList<>(), money = new ArrayList<>(), marks = new ArrayList<>(),
        dots = new ArrayList<>(), wall = new ArrayList<>(), tables = new ArrayList<>(), numbers = new ArrayList<>(), progress = new ArrayList<>(),
        limits = new ArrayList<>(), scores = new ArrayList<>();
    private Map<String, Object> chart = Map.of(), problem, view;
    private String verdict = "";
    private double profit;
    private double fair;

    Shift(int day, String set) {
        this.day = day;
        random = new Random(day * 7919L + set.hashCode());
        maker.mute(true);
    }

    // ---------------------------------------------------------------- the player's code

    /** The player's class seen through a private interface. What it throws ends the scene with a clear message. */
    public <T> T create(Class<T> view, String className, Object... args) { return maker.call(view, maker.create(className, args)); }
    /** The same for an object you already have, such as one the player's code returned. */
    public <T> T view(Class<T> view, Object o) { return maker.call(view, o); }
    /** Calls a static method of the player's. */
    public Object callStatic(String className, String method, Class<?>[] types, Object... args) { return maker.callStatic(className, method, types, args); }

    /**
     * Nanoseconds each operation really takes, one at a time: the median of many rounds. Every round gets a fresh object
     * from setup, which isn't timed, and must do the same work. Corrected for how fast this laptop is right now, so a
     * busy or power-saving machine doesn't change the result.
     */
    public double[] time(int operations, Supplier<IntConsumer> setup) {
        for (int i = 0; i < 8; i++) speed(); // Java makes code fast only once it has run a while
        double before = speed();
        List<long[]> rounds = new ArrayList<>();
        long from = System.nanoTime();
        for (int r = 0; ; r++) {
            IntConsumer work = setup.get();
            long[] t = new long[operations];
            for (int i = 0; i < operations; i++) {
                long s = System.nanoTime();
                work.accept(i);
                t[i] = System.nanoTime() - s;
            }
            double spent = (System.nanoTime() - from) / 1e9;
            if (r >= 30 && spent > 0.4 || spent > 1.5) rounds.add(t);
            if (rounds.size() >= 41 || rounds.size() >= 3 && spent > 2.5) break;
        }
        fair = Math.clamp(Math.min(before, speed()), 0.7, 8);
        double[] out = new double[operations];
        long[] one = new long[rounds.size()];
        for (int i = 0; i < operations; i++) {
            for (int r = 0; r < one.length; r++) one[r] = rounds.get(r)[i];
            Arrays.sort(one);
            out[i] = one[one.length / 2] / fair;
        }
        return out;
    }

    /** 1 on the laptop this was tuned on. 2 means it's running at half that speed now. */
    private static double speed() {
        long best = Long.MAX_VALUE;
        for (int r = 0; r < 25; r++) {
            TreeMap<Integer, Integer> m = new TreeMap<>();
            long s = System.nanoTime();
            for (int i = 0; i < 4000; i++) m.merge(i * 7919 % 1000, 1, Integer::sum);
            best = Math.min(best, System.nanoTime() - s);
            if (m.size() != 1000) throw new IllegalStateException();
        }
        return best / BEST_NANOS;
    }
    /** What speed() measures on that laptop, plugged in and idle. */
    private static final double BEST_NANOS = 68_000;

    /**
     * When each thing gets through a station that handles one at a time. arrive is in seconds on screen, nanos is how long
     * the player's code really took, and slower is how many times slower the screen is than the real thing.
     */
    public static double[] through(double[] arrive, double[] nanos, double slower) {
        double[] out = new double[arrive.length];
        double free = 0;
        for (int i = 0; i < out.length; i++) out[i] = free = Math.max(free, arrive[i]) + nanos[i] * 1e-9 * slower;
        return out;
    }
    /** Index of the last time that is at or before t in a sorted array, or -1. */
    public static int last(double[] times, double t) {
        int a = 0, b = times.length;
        while (a < b) { int m = (a + b) >>> 1; if (times[m] <= t) a = m + 1; else b = m; }
        return a - 1;
    }

    // ---------------------------------------------------------------- what the page shows

    /** Who you work for today: "Juniper wants 50,000 shares of ACME", then one line on how you're paid. */
    public void client(String want, String deal) { client.put("want", want); client.put("deal", deal); }
    /** The bar under the client: part is 0 to 1, text is such as "12,000 bought". */
    public void progress(double t, double part, String text) { progress.add(List.of(t, part, text)); }

    /** The graph. Colors come from tone. Shade the space between the first two lines with fill, when that gap costs money. */
    public void chart(String title, Day.Unit unit, boolean fill) { chart = Day.map("title", title, "unit", unit.name().toLowerCase(), "fill", fill); }
    /** One line on the graph. The value holds until the next time, so it's drawn as steps. At most 3 lines. */
    public void line(String name, Day.Tone tone, double[] times, double[] values) {
        List<Object> p = new ArrayList<>();
        double was = Double.NaN;
        for (int i = 0; i < times.length; i++) if (values[i] != was) { p.add(round(times[i])); p.add(round(was = values[i])); }
        lines.add(Day.map("name", name, "tone", tone.name().toLowerCase(), "points", p));
    }
    /** A limit that never moves, such as when traders give up. It's drawn across the whole graph from the start, like the lines behind it. */
    public void limit(String name, Day.Tone tone, double value) { limits.add(Day.map("name", name, "tone", tone.name().toLowerCase(), "value", round(value))); }
    /** The big number beside the graph, from this time on. The first title is the day's main one. At most 2 titles. */
    public void score(double t, String title, String text, Day.Tone tone) { scores.add(Day.map("t", round(t), "title", title, "text", text, "tone", tone.name().toLowerCase())); }
    /** A score that counts what went wrong. Each event is {when, how many}, in any order. It starts at 0. */
    public void tally(String title, List<double[]> events) {
        score(0, title, "0", Day.Tone.BUY);
        double sum = 0;
        for (double[] e : events.stream().sorted(java.util.Comparator.comparingDouble(x -> x[0])).toList()) if (e[1] > 0) score(Math.min(e[0], end - .05), title, String.format("%,.0f", sum += e[1]), Day.Tone.BAD);
    }
    /** A trade on the graph. If from and to differ, a line joins them: what the difference cost. */
    public void dot(double t, double from, double to, Day.Tone tone) { dots.add(List.of(round(t), round(from), round(to), tone.name().toLowerCase())); }
    /** Something happened, written on the graph at its time. Keep it to about 5 words, and at most 5 marks a day. */
    public void mark(double t, String text, Day.Tone tone) { marks.add(Day.map("t", t, "text", text, "tone", tone.name().toLowerCase())); }
    /** Words for the LED wall from this time on. About 16 characters together. */
    public void wall(double t, String left, String right, Day.Tone tone) { wall.add(Day.map("t", t, "left", left, "right", right, "tone", tone.name().toLowerCase())); }

    /**
     * Things that wait in front of a box and go through it one at a time, drawn as squares that pile up. out[i] at or after the end
     * means it never got through. tones may be null. Up to 4 queues, drawn as rows; about 4,000 things in all.
     */
    public void queue(String title, String box, double[] in, double[] out, Day.Tone[] tones) {
        queues.add(Day.map("title", title, "box", box, "in", doubles(in), "out", doubles(out), "tones", tones == null ? null : Arrays.stream(tones).map(x -> x.name().toLowerCase()).toList()));
    }

    /**
     * What fills the lower half: a picture of the thing this station works on, drawn by the function of the same name in web/views.js.
     * Without one the page draws the queues. facts are names and values, turned into JSON.
     */
    public void view(String kind, Object... facts) { view = Day.map(facts); view.put("kind", kind); }

    /** A small table beside the graph, which replaces the one with the same title from this time on. At most 2 titles, 5 rows, 3 columns. */
    public void table(double t, String title, List<List<String>> rows) { tables.add(Day.map("t", t, "title", title, "rows", rows)); }

    /** Money made or lost, in dollars. why is a row in the side panel: use 2 to 4 different ones, such as "Fees" and "Paid for old prices". */
    public void money(double t, double dollars, String why) {
        profit += dollars;
        money.add(List.of(round(t), Math.round(dollars * 100) / 100.0, why));
    }
    /** A line in the summary at the end: a fact about how the code behaved, such as "Most updates waiting", "505". */
    public void number(String name, String value) { numbers.add(List.of(name, value)); }
    /** One or two sentences for the end: what happened and what it cost. Facts, not a guess at the bug. */
    public void verdict(String text) { verdict = text; }

    /** What it made so far today. The day is a success when this ends above zero. */
    public double profit() { return profit; }

    static double round(double v) { return Math.round(v * 1000) / 1000.0; }
    private static List<Object> doubles(double[] a) { List<Object> l = new ArrayList<>(); for (double v : a) l.add(round(v)); return l; }

    // ---------------------------------------------------------------- used by FloorChild

    void crash(Throwable t) { problem(Explain.name(t), Explain.exception(t), Explain.frame(t.getStackTrace())); }
    void stuck(StackTraceElement f) { problem("Your code was still busy after a long wait", "Look for a loop that never ends, or work that grows with everything seen so far.", f); }
    private void problem(String message, String explain, StackTraceElement f) {
        problem = Day.map("file", f == null ? "" : f.getFileName(), "line", f == null ? 0 : f.getLineNumber(), "message", message, "explain", explain);
    }

    String json(String set) {
        profit = Math.round(profit * 100) / 100.0;
        return Json.write(Day.map("status", problem == null ? "ran" : "crash", "profit", problem == null ? profit : 0, "set", set, "day", day, "end", end, "clock", clock, "client", client,
            "chart", chart, "lines", lines, "limits", limits, "scores", scores, "dots", dots, "marks", marks, "wall", wall, "queues", queues, "calm", calm, "view", view, "tables", tables, "money", money,
            "progress", progress, "numbers", numbers, "verdict", verdict, "problem", problem, "speed", round(fair)));
    }
}
