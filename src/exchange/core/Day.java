package exchange.core;

import java.io.OutputStream;
import java.io.PrintStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * One market day, recorded. The page plays it back event by event, so nothing here needs to be fast,
 * and everything the player sees must come through this class.
 */
public final class Day {
    /** Colors for words on the LED wall and lines in the log. */
    public enum Tone { PLAIN, BUY, SELL, DEAL, BAD, FACT, DIM }
    public enum Unit { MONEY, SHARES, NANOS, PER_SECOND, NUMBER, PERCENT }

    private static final int MAX_EVENTS = 400, MAX_PRINTS = 3000, PRINTS_PER_EVENT = 40;

    public final long seed;
    public final Random random;

    private final List<Event> events = new ArrayList<>();
    private final List<Goal> goals = new ArrayList<>();
    private final List<Object> scores = new ArrayList<>();
    private final Map<String, Object> watched = new LinkedHashMap<>();
    private final Map<String, Object> panels = new LinkedHashMap<>();
    private final StringBuilder printing = new StringBuilder();
    private Map<String, Object> problem;
    private final List<Object> charts = new ArrayList<>();
    private Event now;
    private String lastFields = "", lastPanels = "";
    private int prints, skipped;
    private boolean quiet;
    /** Counts events, so Child can tell slow from stuck. */
    volatile int progress;
    private volatile boolean muted, watching = true;

    private static final class Event {
        String head;
        final List<Object> lines = new ArrayList<>(), prints = new ArrayList<>();
        final Map<String, Object> points = new LinkedHashMap<>();
        Object led, fields, panels;
        boolean bad;
    }

    /** Something that must be true for the player to pass. */
    public final class Goal {
        private final String name;
        private String detail = "";
        private boolean failed;

        private Goal(String name) { this.name = name; }

        /** Marks the goal failed and writes the reason in the log under the current event. */
        public void fail(String why) {
            line(Tone.BAD, why);
            if (now != null) now.bad = true;
            if (!failed) detail = why;
            failed = true;
        }

        /** fail(why) unless ok. Returns ok. */
        public boolean expect(boolean ok, String why) {
            if (!ok) fail(why);
            return ok;
        }

        public boolean failed() { return failed; }
    }

    /** For creating and calling the player's classes outside a market day. */
    public static Day forTests() { return new Day(0); }

    Day(long seed) {
        this.seed = seed;
        this.random = new Random(seed * 7919 + 17);
    }

    // ---------------------------------------------------------------- the player's code

    /** Creates one of the player's classes. Its fields appear on screen from then on. */
    public Object create(String className, Object... args) {
        return createNamed(className, className, args);
    }

    /** As create, with a label for when there are several, such as "MarketView NYSE". */
    public Object createNamed(String label, String className, Object... args) {
        try {
            Class<?> c = Class.forName(className);
            for (Constructor<?> k : c.getDeclaredConstructors()) {
                if (k.getParameterCount() != args.length || !fits(k.getParameterTypes(), args)) continue;
                k.setAccessible(true);
                Object o = k.newInstance(args);
                watched.put(label, o);
                return o;
            }
            throw new PlayerError(new NoSuchMethodException(className + " needs a constructor taking " + args.length + " value(s)"));
        } catch (InvocationTargetException e) {
            throw new PlayerError(e.getCause());
        } catch (ReflectiveOperationException e) {
            throw new PlayerError(e);
        }
    }

    /** Calls a static method of the player's, for classes that make their own objects. */
    public Object callStatic(String className, String method, Class<?>[] types, Object... args) {
        try {
            Method m = Class.forName(className).getDeclaredMethod(method, types);
            m.setAccessible(true);
            return m.invoke(null, args);
        } catch (InvocationTargetException e) {
            throw new PlayerError(e.getCause());
        } catch (NullPointerException e) {
            throw new PlayerError(new NoSuchMethodException(className + "." + method + " should be static"));
        } catch (NoSuchMethodException e) {
            throw new PlayerError(new NoSuchMethodException(className + " needs a static method " + method));
        } catch (ReflectiveOperationException e) {
            throw new PlayerError(e);
        }
    }

    /** Shows an object made by the player's own code. */
    public void show(String label, Object o) { if (o != null) watched.put(label, o); }

    private static boolean fits(Class<?>[] types, Object[] args) {
        for (int i = 0; i < types.length; i++) {
            if (args[i] == null) { if (types[i].isPrimitive()) return false; continue; }
            Class<?> t = java.lang.invoke.MethodType.methodType(types[i]).wrap().returnType();
            if (!t.isInstance(args[i])) return false;
        }
        return true;
    }

    /**
     * Lets a level call the player's object through a private interface, without the player implementing it.
     * Whatever the player's method throws arrives as PlayerError. A missing method gives a readable message.
     */
    @SuppressWarnings("unchecked")
    public <T> T call(Class<T> view, Object target) {
        Map<Method, Method> found = new java.util.concurrent.ConcurrentHashMap<>();
        return (T) Proxy.newProxyInstance(view.getClassLoader(), new Class<?>[] {view}, (p, m, a) -> {
            Method real = found.get(m);
            if (real == null) {
                if (m.getDeclaringClass() == Object.class) return m.invoke(target, a);
                try {
                    real = target.getClass().getDeclaredMethod(m.getName(), m.getParameterTypes());
                } catch (NoSuchMethodException e) {
                    throw new PlayerError(new NoSuchMethodException(target.getClass().getSimpleName() + " needs a method "
                        + m.getName() + "(" + String.join(", ", Arrays.stream(m.getParameterTypes()).map(Class::getSimpleName).toList()) + ")"));
                }
                if (m.getReturnType() != void.class && !m.getReturnType().isAssignableFrom(real.getReturnType()))
                    throw new PlayerError(new NoSuchMethodException(m.getName() + " should return " + m.getReturnType().getSimpleName()));
                real.setAccessible(true);
                found.put(m, real);
            }
            try {
                return real.invoke(target, a);
            } catch (InvocationTargetException e) {
                throw e.getCause() instanceof PlayerError q ? q : new PlayerError(e.getCause());
            }
        });
    }

    /** Stop or start capturing prints. Turn them off while timing. */
    public void mute(boolean on) { System.out.flush(); muted = on; }
    /** Stop or start reading the player's fields after each event. Turn it off while other threads are running. */
    public void watch(boolean on) { watching = on; }
    /** Take an object off the screen. */
    public void unwatch(String label) { watched.remove(label); }

    // ---------------------------------------------------------------- the log

    /** Starts a new event, such as "Mara wants to buy 100 for up to 24.86". Call this before the player's code. */
    public void event(String head) {
        progress++;
        close();
        if (quiet || events.size() >= MAX_EVENTS) { skipped++; now = new Event(); now.head = head; return; }
        now = new Event();
        now.head = head;
        events.add(now);
        Trace.event(events.size() - 1);
    }

    /** Adds what happened under the current event. */
    public void line(Tone tone, String text) {
        if (now == null) event("Before the market opens");
        now.lines.add(map("tone", tone.name().toLowerCase(), "text", text));
    }

    /** Words on the LED wall for this event. Keep both short: about 16 characters together. */
    public void led(Tone tone, String left, String right) {
        if (now == null) event("Before the market opens");
        now.led = List.of(left, right, tone.name().toLowerCase());
    }

    /** Declare the graph and the names of its lines. Calling it again starts a new graph from the next event on. */
    public void chart(String title, Unit unit, String... series) {
        charts.add(map("from", events.size(), "title", title, "unit", unit.name().toLowerCase(), "series", List.of(series)));
    }

    /** Adds a point to a line at the current event. The page draws it only when playback gets there. */
    public void point(String series, double value) {
        if (now != null) now.points.put(series, value);
    }

    /** A table beside the log. Call again to update it; rows are matched by their first cell. */
    public void table(String title, List<String> columns, List<List<String>> rows) {
        panels.put(title, map("kind", "table", "columns", columns, "rows", rows));
    }

    /** An order book: each entry is {price in cents, shares}, best first. */
    public void ladder(String title, List<int[]> bids, List<int[]> asks) {
        panels.put(title, map("kind", "ladder", "bids", pairs(bids), "asks", pairs(asks)));
    }

    /**
     * An option chain for one expiry, lowest strike first. Each row is {call bid, call ask, strike, put bid, put ask,
     * calls we own, puts we own}. Prices of 0 are drawn as empty.
     */
    public void chain(String title, int sharePrice, List<int[]> rows) {
        List<Object> out = new ArrayList<>();
        for (int[] r : rows) out.add(Arrays.stream(r).boxed().toList());
        panels.put(title, map("kind", "chain", "spot", sharePrice, "rows", out));
    }

    /** A what-if grid of dollars: one row for each name in down, one column for each name in across. */
    public void heat(String title, List<String> across, List<String> down, double[][] dollars) {
        List<Object> out = new ArrayList<>();
        for (double[] r : dollars) out.add(Arrays.stream(r).mapToObj(v -> (Object) Math.round(v)).toList());
        panels.put(title, map("kind", "heat", "across", across, "down", down, "rows", out));
    }

    /** What threads were doing: one row per thread, each a string of r (running), w (waiting for a lock), i (idle). */
    public void lanes(String title, List<String> names, List<String> states) {
        panels.put(title, map("kind", "lanes", "names", names, "states", states));
    }

    private static List<Object> pairs(List<int[]> in) {
        List<Object> out = new ArrayList<>();
        for (int[] p : in) out.add(List.of(p[0], p[1]));
        return out;
    }

    // ---------------------------------------------------------------- results

    public Goal goal(String name) {
        Goal g = new Goal(name);
        goals.add(g);
        return g;
    }

    /**
     * A score to beat. Medals compare value with the three limits; lowerIsBetter says which way.
     * Scores never decide whether the level is passed: use a goal for that.
     */
    public void score(String name, double value, Unit unit, boolean lowerIsBetter, double bronze, double silver, double gold) {
        double s = lowerIsBetter ? -1 : 1;
        String medal = value * s >= gold * s ? "gold" : value * s >= silver * s ? "silver" : value * s >= bronze * s ? "bronze" : "";
        scores.add(map("name", name, "value", value, "unit", unit.name().toLowerCase(), "lower", lowerIsBetter,
            "medal", medal, "limits", List.of(bronze, silver, gold)));
    }

    /** Median time per operation in nanoseconds. Each round gets fresh state from setup, whose cost isn't counted. */
    public double nanosPerOp(int operations, int rounds, java.util.function.Supplier<Runnable> setup) {
        boolean was = muted;
        mute(true);
        try {
            double[] t = new double[rounds];
            for (int i = -2; i < rounds; i++) { // two rounds to warm up
                Runnable work = setup.get();
                long from = System.nanoTime();
                work.run();
                if (i >= 0) t[i] = (System.nanoTime() - from) / (double) operations;
            }
            Arrays.sort(t);
            return t[rounds / 2];
        } finally { mute(was); }
    }

    public static String money(double cents) { return Look.money(cents); }

    public static Map<String, Object> map(Object... kv) {
        Map<String, Object> m = new LinkedHashMap<>();
        for (int i = 0; i < kv.length; i += 2) m.put((String) kv[i], kv[i + 1]);
        return m;
    }

    /** A day nobody watches, for playing many markets quickly. Read firstFailure() when it's over. */
    public static Day offscreen(long seed) {
        Day d = new Day(seed);
        d.quiet = true;
        d.watching = false;
        return d;
    }

    /** Why the first failed goal failed, or null. */
    public String firstFailure() { return goals.stream().filter(g -> g.failed).map(g -> g.detail).findFirst().orElse(null); }

    // ---------------------------------------------------------------- used by Child

    private void close() {
        System.out.flush();
        endPrint();
        if (now == null) return;
        if (watching) {
            List<Object> all = new ArrayList<>();
            watched.forEach((label, o) -> all.add(map("label", label, "fields", Look.at(o))));
            String s = Json.write(all);
            if (!s.equals(lastFields)) now.fields = new Json.Raw(lastFields = s);
        }
        String p = Json.write(panels);
        if (!p.equals(lastPanels)) now.panels = new Json.Raw(lastPanels = p);
    }

    void crash(Throwable t) {
        if (now == null) event("Starting your code");
        now.bad = true;
        StackTraceElement f = Explain.frame(t.getStackTrace());
        String where = f == null ? "" : " at " + f.getFileName() + " line " + f.getLineNumber();
        line(Tone.BAD, Explain.name(t) + where);
        problem = map("file", f == null ? "" : f.getFileName(), "line", f == null ? 0 : f.getLineNumber(),
            "message", Explain.name(t), "explain", Explain.exception(t));
    }

    void stuck(StackTraceElement[] trace, int seconds) {
        if (now == null) event("Starting your code");
        watching = false;
        now.bad = true;
        StackTraceElement f = Explain.frame(trace);
        String m = "Stuck on this for " + seconds + " seconds";
        line(Tone.BAD, m + (f == null ? "" : ", at " + f.getFileName() + " line " + f.getLineNumber()));
        problem = map("file", f == null ? "" : f.getFileName(), "line", f == null ? 0 : f.getLineNumber(), "message", m,
            "explain", "This is usually a loop whose condition never becomes false, or code that does far more work than it needs to.");
    }

    /** True while nothing has gone wrong. Check it before a speed run, so broken code can't win a medal. */
    public boolean ok() { return goals.stream().noneMatch(g -> g.failed); }

    boolean passed() {
        return problem == null && !goals.isEmpty() && goals.stream().noneMatch(g -> g.failed);
    }

    /** Counts for a level's extra goals. */
    List<Object> extras = List.of();

    Map<String, Object> result() {
        close();
        List<Object> ev = new ArrayList<>(), ch = new ArrayList<>();
        for (Event e : events) ev.add(map("head", e.head, "lines", e.lines, "prints", e.prints, "led", e.led,
            "fields", e.fields, "panels", e.panels, "points", e.points, "bad", e.bad));
        for (Goal g : goals) ch.add(map("name", g.name, "ok", !g.failed, "detail", g.detail));
        return map("status", problem == null ? "ran" : "crash", "passed", passed(), "seed", seed, "goals", ch,
            "scores", scores, "extras", extras, "charts", charts, "problem", problem, "skipped", skipped, "events", ev);
    }

    private synchronized void printed(int b) {
        if (muted) return;
        if (b == '\n') endPrint();
        else if (printing.length() < 400) printing.append((char) b);
    }

    private synchronized void endPrint() {
        if (printing.isEmpty()) return;
        String s = new String(printing.toString().getBytes(StandardCharsets.ISO_8859_1), StandardCharsets.UTF_8);
        printing.setLength(0);
        Event e = now;
        if (e == null || prints++ > MAX_PRINTS) return;
        if (e.prints.size() < PRINTS_PER_EVENT) e.prints.add(s);
        else if (e.prints.size() == PRINTS_PER_EVENT) e.prints.add("… more lines from this event were cut");
    }

    PrintStream out() {
        return new PrintStream(new OutputStream() {
            @Override public void write(int b) { printed(b & 0xff); }
        }, true, StandardCharsets.UTF_8);
    }
}
