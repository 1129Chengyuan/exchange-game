import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.atomic.*;

/** Runs any Market under rising load and records what happened. It contains no knowledge of particular bugs. */
public class Recorder {
    static final int BIN = 50, BINS = 80, START = 8000;
    static final double LOW = 20_000, HIGH = 400_000, SECONDS = BIN * BINS / 1000.0;
    static final String[] STOCKS = {"ACME", "BOLT", "CORE", "DUNE"};
    static final String[] NAMES = {"Mara", "Theo", "June", "Ivo", "Sol", "Kit", "Ada", "Noor", "Finn", "Lena"};
    static volatile long t0;
    static volatile boolean pause;
    static final AtomicInteger parked = new AtomicInteger();

    /** Workers stop here, between orders, while the recorder reads the fields. */
    static void rest() {
        parked.incrementAndGet();
        while (pause) Thread.onSpinWait();
        parked.decrementAndGet();
    }
    static final List<String> console = Collections.synchronizedList(new ArrayList<>());

    static Order order(long id, String stock, Random r) {
        return new Order(id, stock, NAMES[r.nextInt(NAMES.length)], 2000 + r.nextInt(1000), 1 + r.nextInt(100));
    }

    static Market fresh(int each) throws Exception {
        Market m = (Market) Class.forName("Exchange").getDeclaredConstructor().newInstance();
        Random r = new Random(3);
        for (int i = 0; i < each * 4; i++) m.buy(order(-1 - i, STOCKS[i % 4], r));
        return m;
    }

    public static void main(String[] a) throws Exception {
        PrintStream real = System.out;
        System.setOut(new PrintStream(OutputStream.nullOutputStream()));
        warm();
        int total = (int) ((LOW + HIGH) / 2 * SECONDS);
        Order[] orders = new Order[total];
        long[] due = new long[total], done = new long[total];
        int[] price = new int[total];
        Random r = new Random(8);
        double slope = (HIGH - LOW) / SECONDS;
        for (int i = 0; i < total; i++) {
            orders[i] = order(i, STOCKS[r.nextInt(4)], r);
            due[i] = (long) ((-LOW + Math.sqrt(LOW * LOW + 2 * slope * i)) / slope * 1e9);
        }
        boolean[] sell = new boolean[total];
        Map<String, Boolean> turn = new HashMap<>();
        for (int i = 0; i < total; i++) sell[i] = !turn.merge(orders[i].stock(), true, (x, y) -> !x);

        Market m = fresh(START);
        List<List<Integer>> jobs = new ArrayList<>();
        for (int i = 0; i < total; i++) {
            int w = m.worker(orders[i]);
            while (jobs.size() <= w) jobs.add(new ArrayList<>());
            jobs.get(w).add(i);
        }
        int n = jobs.size();
        AtomicIntegerArray idle = new AtomicIntegerArray(n * 16);
        Map<String, Integer> errors = Collections.synchronizedMap(new LinkedHashMap<>());
        int[][] errorBins = new int[n][BINS];
        System.setOut(new PrintStream(new OutputStream() {
            final StringBuilder line = new StringBuilder();
            @Override public synchronized void write(int b) {
                if (b != '\n') { line.append((char) b); return; }
                say("print", line.toString());
                line.setLength(0);
            }
        }, true));
        Thread[] ts = new Thread[n];
        long stop = (long) (SECONDS * 1e9);
        t0 = System.nanoTime() + 50_000_000;
        for (int w = 0; w < n; w++) {
            int me = w;
            int[] mine = jobs.get(w).stream().mapToInt(x -> x).toArray();
            ts[w] = new Thread(() -> {
                for (int i : mine) {
                    if (pause) rest();
                    long now = System.nanoTime() - t0;
                    if (now < due[i]) {
                        idle.set(me * 16, 1);
                        while (System.nanoTime() - t0 < due[i]) { if (pause) rest(); Thread.onSpinWait(); }
                        idle.set(me * 16, 0);
                    }
                    if (now > stop) return;
                    try {
                        if (sell[i]) {
                            Trade t = m.sell(orders[i]);
                            price[i] = t == null ? -1 : t.buyer().price();
                        } else m.buy(orders[i]);
                    } catch (Throwable e) {
                        price[i] = -2;
                        int line = 0;
                        for (StackTraceElement s : e.getStackTrace()) if (s.getClassName().startsWith("Exchange")) { line = s.getLineNumber(); break; }
                        String key = e.getClass().getSimpleName() + " at line " + line;
                        if (errors.merge(key, 1, Integer::sum) == 1) say("error", key);
                        errorBins[me][(int) Math.min(BINS - 1, Math.max(0, (System.nanoTime() - t0) / 1_000_000 / BIN))]++;
                    }
                    done[i] = System.nanoTime() - t0;
                }
            }, "worker-" + w);
        }
        for (Thread t : ts) t.start();

        int[][][] state = new int[n][BINS][3];
        Map<Integer, Integer> lines = new TreeMap<>();
        List<Object[]> fields = new ArrayList<>();
        long next = 0;
        while (true) {
            long now = System.nanoTime() - t0;
            if (now >= stop) break;
            if (now >= 0) {
                int bin = (int) (now / 1_000_000 / BIN);
                for (int w = 0; w < n; w++) {
                    Thread.State s = ts[w].getState();
                    int k = idle.get(w * 16) == 1 || s == Thread.State.TERMINATED ? 2 : s == Thread.State.BLOCKED ? 1 : 0;
                    state[w][bin][k]++;
                    if (k == 0) for (StackTraceElement e : ts[w].getStackTrace())
                        if (e.getClassName().startsWith("Exchange")) { lines.merge(e.getLineNumber(), 1, Integer::sum); break; }
                }
                if (now >= next) {
                    long from = System.nanoTime();
                    pause = true;
                    int live = 0;
                    for (Thread t : ts) if (t.isAlive()) live++;
                    while (parked.get() < live && System.nanoTime() - from < 20_000_000) Thread.onSpinWait();
                    if (parked.get() >= live) fields.add(new Object[] {bin, look(m)});
                    t0 += System.nanoTime() - from; // the clock stops too, so pausing doesn't count as slowness
                    pause = false;
                    while (parked.get() > 0) Thread.onSpinWait();
                    next = now + 200_000_000;
                }
            }
            Thread.sleep(1);
        }
        for (Thread t : ts) t.join(3000);
        System.setOut(real);

        // The reference handles the same orders strictly in the order they arrived.
        Map<String, PriorityQueue<Order>> ref = new HashMap<>();
        Random r2 = new Random(3);
        for (String s : STOCKS) ref.put(s, new PriorityQueue<>((x, y) -> Integer.compare(y.price(), x.price())));
        for (int i = 0; i < START * 4; i++) ref.get(STOCKS[i % 4]).offer(order(-1 - i, STOCKS[i % 4], r2));
        int[] wrong = new int[BINS], in = new int[BINS], out = new int[BINS];
        int checked = 0, bad = 0;
        List<Object> samples = new ArrayList<>();
        List<List<Long>> lat = new ArrayList<>();
        for (int b = 0; b < BINS; b++) lat.add(new ArrayList<>());
        for (int i = 0; i < total; i++) {
            in[Math.min(BINS - 1, (int) (due[i] / 1_000_000 / BIN))]++;
            Order best = null;
            if (sell[i]) best = ref.get(orders[i].stock()).poll(); else ref.get(orders[i].stock()).offer(orders[i]);
            int b = (int) (done[i] / 1_000_000 / BIN);
            if (done[i] == 0 || b >= BINS) continue;
            out[b]++;
            lat.get(b).add(done[i] - due[i]);
            if (sell[i]) {
                checked++;
                if (price[i] != best.price()) {
                    bad++;
                    wrong[b]++;
                    if (samples.size() < 40 && bad % Math.max(1, bad / 8) == 0) samples.add(List.of(b, i, orders[i].stock(), price[i], best.price()));
                }
            }
        }
        StringBuilder j = new StringBuilder("{");
        List<Object> p50 = new ArrayList<>(), p99 = new ArrayList<>();
        for (List<Long> l : lat) {
            Collections.sort(l);
            p50.add(l.isEmpty() ? null : l.get(l.size() / 2) / 1000.0);
            p99.add(l.isEmpty() ? null : l.get((int) (l.size() * 0.99)) / 1000.0);
        }
        int[] errs = new int[BINS];
        for (int[] e : errorBins) for (int b = 0; b < BINS; b++) errs[b] += e[b];
        put(j, "bin", BIN); put(j, "in", in); put(j, "out", out); put(j, "p50", p50); put(j, "p99", p99);
        put(j, "wrong", wrong); put(j, "errs", errs); put(j, "threads", state); put(j, "lines", lines); put(j, "fields", fields);
        put(j, "checked", checked); put(j, "bad", bad); put(j, "samples", samples); put(j, "errors", errors);
        put(j, "total", total); put(j, "handled", Arrays.stream(out).sum());
        j.append("\"console\":[").append(String.join(",", console)).append("],\"source\":").append(json(Files.readString(Path.of(a[0])))).append("}");
        Files.writeString(Path.of(a[1]), j.toString());
        real.printf("%s handled %d/%d peak %d/s wrong %d/%d errors %s lines %s%n", a[0], Arrays.stream(out).sum(), total, Arrays.stream(out).max().getAsInt() * 1000 / BIN, bad, checked, errors, lines);
        Runtime.getRuntime().halt(0);
    }

    static void warm() throws Exception {
        Market m = fresh(1000);
        Random r = new Random(1);
        long end = System.nanoTime() + 1_200_000_000L;
        for (int i = 0; System.nanoTime() < end; i++) { Order o = order(i, STOCKS[(i / 2) % 4], r); if (i % 2 == 0) m.buy(o); else m.sell(o); }
    }

    static void say(String kind, String text) {
        if (console.size() < 400) console.add(json(Map.of("t", (System.nanoTime() - t0) / 1_000_000, "kind", kind, "thread", Thread.currentThread().getName(), "text", text)));
    }

    /** A debugger-style look at whatever fields the object has. */
    static List<Object> look(Object o) {
        List<Object> out = new ArrayList<>();
        for (Field f : o.getClass().getDeclaredFields()) {
            try {
                f.setAccessible(true);
                Object v = f.get(o);
                if (v instanceof Map<?, ?> m) for (Map.Entry<?, ?> e : m.entrySet()) out.add(one(f.getName() + "[" + e.getKey() + "]", e.getValue()));
                else out.add(one(f.getName(), v));
            } catch (Exception e) { out.add(List.of(f.getName(), "could not be read: " + e.getClass().getSimpleName(), List.of())); }
        }
        return out;
    }

    static List<Object> one(String name, Object v) {
        if (!(v instanceof Collection<?> c)) return List.of(name, String.valueOf(v), List.of());
        List<Object> first = new ArrayList<>();
        Collection<?> from = v instanceof PriorityQueue<?> q ? new PriorityQueue<>(q) : c;
        for (int i = 0; i < 6 && i < c.size(); i++) {
            Object x = from instanceof PriorityQueue<?> q ? q.poll() : ((List<?>) from).get(i);
            if (x instanceof Order y) first.add(List.of(y.name(), y.price(), y.shares())); else first.add(String.valueOf(x));
        }
        return List.of(name, c.getClass().getSimpleName() + ", " + c.size(), first);
    }

    static void put(StringBuilder j, String k, Object v) { j.append(json(k)).append(':').append(json(v)).append(','); }

    static String json(Object v) {
        if (v == null) return "null";
        if (v instanceof Double d) return String.valueOf(Math.round(d * 100) / 100.0);
        if (v instanceof Number) return v.toString();
        if (v.getClass().isArray()) { List<Object> l = new ArrayList<>(); for (int i = 0; i < Array.getLength(v); i++) l.add(Array.get(v, i)); return json(l); }
        if (v instanceof Collection<?> c) { StringJoiner s = new StringJoiner(",", "[", "]"); for (Object o : c) s.add(json(o)); return s.toString(); }
        if (v instanceof Map<?, ?> m) { StringJoiner s = new StringJoiner(",", "{", "}"); m.forEach((k, x) -> s.add(json(k.toString()) + ":" + json(x))); return s.toString(); }
        return "\"" + v.toString().replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n") + "\"";
    }
}
