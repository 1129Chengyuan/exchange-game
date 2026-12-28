package exchange.floor;

import desk.Order;
import desk.Report;
import desk.Side;
import desk.Verdict;
import exchange.core.Day.Tone;
import exchange.core.Day.Unit;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.function.IntConsumer;

/** A trading program goes haywire. Every order, good or bad, goes through the player's gate, and later the player's journal has to survive a crash. */
public final class Scene6 extends Scene {
    private static final double END = 20, RUNAWAY = 5, FLOOD = 12, CRASH = 9, BACK = 10;
    /** Times slower than real life. The whole scene is 10 real milliseconds. */
    private static final double SLOWER = 2_000;
    /** Orders already let through in the second before the scene, for each day. */
    private static final int[] BUSY = {800, 1_200, 8_000, 16_000, 30_000};
    private static final int MAX_SHARES = 5_000, MAX_POSITION = 10_000, PERCENT = 5, ROOM = 560, EXPIRES = 700;
    private static final long NOW = 10_000_000;
    private static final double PATIENCE = 1;
    private static final List<String> STOCKS = List.of("ACME", "NOVA", "UMBRA", "COBALT", "WILLOW");
    private static final Map<String, Integer> PRICES = Map.of("ACME", 2500, "NOVA", 1200, "UMBRA", 4000, "COBALT", 800, "WILLOW", 3100);

    interface Gate { void lastPrice(String stock, int price); Verdict check(Order order, int position, long millis); }
    interface Log { void append(String line); List<String> readAll(); void close(); }
    interface Memory { Object tracker(); List<Order> unsure(); long lastId(); }
    interface Tracker { int position(String stock); }

    /** One order on its way to the gate. harm is what it costs if it gets out when it shouldn't. */
    private record Coming(double t, Order order, boolean client, double harm) {}

    @Override public String set() { return "6"; }
    @Override public String station() { return "Risk check"; }
    @Override public String title() { return "The runaway"; }
    @Override public String about() { return "One of your trading programs goes wrong and starts firing orders. Every order goes through your gate, good and bad. The bad ones have to be stopped, and the good ones can't be kept waiting."; }
    @Override public String file() { return "RiskGate"; }
    @Override public List<String> levels() { return List.of("6-1", "6-2", "6-3"); }
    @Override public String struggle() { return "never-forgets-2"; }
    @Override public int struggleDay() { return 5; }
    @Override public List<String> days() {
        return List.of("800 orders went out in the last second.", "1,200 orders went out in the last second.",
            "8,000 in the last second. If you've built the journal, your order program crashes too.", "16,000 in the last second.", "30,000 in the last second.");
    }

    @Override public void play(Shift s) throws Exception {
        int busy = BUSY[s.day - 1], limit = busy + ROOM;
        List<Order> earlier = new ArrayList<>();
        long[] earlierAt = new long[busy];
        for (int i = 0; i < busy; i++) {
            earlier.add(new Order(i + 1, "Desk", "NOVA", i % 2 == 0 ? Side.BUY : Side.SELL, 1200, 100));
            // A burst that turns a second old while the scene runs makes room again. The rest are younger.
            earlierAt[i] = i < EXPIRES ? NOW - 1000 + (long) (15.5 * 1000 / SLOWER) + 1 : NOW - 980 + 979L * (i - EXPIRES) / Math.max(1, busy - EXPIRES);
        }
        List<Coming> all = orders(new Random(6), busy + 1);
        boolean journal = s.day >= 3 && exists("Recovery") && exists("Journal") && exists("OrderTracker");
        if (journal) all.removeIf(c -> c.client && c.t >= CRASH && c.t < BACK);
        int count = all.size(), crashAt = 0;
        while (all.get(crashAt).t < CRASH) crashAt++;

        // First a run nobody times: which orders get out, and what we own because of it.
        Gate gate = open(s, limit, earlier, earlierAt);
        Rules rules = new Rules(limit, earlierAt);
        boolean[] out = new boolean[count], should = new boolean[count];
        int[] position = new int[count];
        double[] owned = new double[count], wild = new double[count], in = new double[count];
        Map<String, Integer> believed = new HashMap<>(), real = new HashMap<>();
        List<Order> sent = new ArrayList<>();
        List<Object> checks = new ArrayList<>();
        int wildSum = 0;
        Lost lost = null;
        for (int i = 0; i < count; i++) {
            Coming c = all.get(i);
            if (journal && i == crashAt) {
                lost = crash(s, sent, real);
                believed.clear();
                believed.putAll(lost.believed);
            }
            Order o = c.order;
            long ms = millis(c.t);
            in[i] = c.t;
            position[i] = believed.getOrDefault(o.stock(), 0);
            should[i] = rules.allows(o, position[i], ms);
            Verdict v = gate.check(o, position[i], ms);
            out[i] = v != null && v.allowed();
            int change = o.side() == Side.BUY ? o.shares() : -o.shares();
            // The four things a gate looks at, and what it said: 0 good and out, 1 good but refused, 2 bad and stopped, 3 bad but out.
            Integer last = PRICES.get(o.stock());
            checks.add(List.of(o.shares(), last == null ? -1 : Shift.round(Math.abs(o.price() - last) * 100.0 / last), Math.abs(position[i] + change), rules.sent.size() + 1, should[i] ? out[i] ? 0 : 1 : out[i] ? 3 : 2));
            if (out[i]) {
                rules.sent(ms);
                sent.add(o);
                believed.merge(o.stock(), change, Integer::sum);
                real.merge(o.stock(), change, Integer::sum);
            }
            if (o.stock().equals("ACME")) wildSum += change;
            wild[i] = wildSum;
            owned[i] = real.getOrDefault("ACME", 0);
        }
        // Then the same calls again and again, timed.
        double[] took = s.time(count, () -> {
            Gate g = open(s, limit, earlier, earlierAt);
            return (IntConsumer) i -> g.check(all.get(i).order, position[i], millis(all.get(i).t));
        });
        double[] done = Shift.through(in, took, SLOWER);

        s.end = END;
        s.clock = "One second here is 500 millionths of a second.";
        s.client(String.format("Clients send you %,d shares at a time", 200 * s.day), "If a good order waits too long in front of your gate, the price moves away from it.");
        s.chart("Shares of ACME you own", Unit.SHARES, false);
        s.line("without a risk check", Tone.BAD, in, wild);
        s.line("yours", Tone.BUY, in, owned);
        s.limit("your limit", Tone.BAD, MAX_POSITION);
        s.mark(RUNAWAY, "A program goes wrong", Tone.BAD);
        if (journal) { s.mark(CRASH, "Your order program crashes", Tone.BAD); s.mark(BACK, "It's back", Tone.FACT); }
        s.mark(FLOOD, "Now it floods you", Tone.BAD);
        s.wall(0, "Risk check", "Open", Tone.PLAIN);
        s.wall(RUNAWAY, "Runaway", "ACME", Tone.BAD);
        Tone[] tones = new Tone[count];
        for (int i = 0; i < count; i++) tones[i] = all.get(i).client ? Tone.PLAIN : Tone.BAD;
        s.queue("Orders waiting for your gate", "Risk check", in, done, tones);
        s.view("rules", "checks", checks, "limits", List.of(MAX_SHARES, PERCENT, MAX_POSITION, limit));

        long everyone = all.stream().filter(Coming::client).count();
        int passed = 0, refused = 0, late = 0, slipped = 0, stopped = 0, most = 0;
        List<double[]> escaped = new ArrayList<>(), held = new ArrayList<>();
        double harm = 0, waited = 0, total = 0;
        for (int i = 0; i < count; i++) {
            Coming c = all.get(i);
            double at = Math.min(done[i], END - .05), wait = Math.min(done[i], END) - c.t;
            total += took[i];
            most = Math.max(most, i - Shift.last(done, in[i]));
            if (c.client) {
                if (!out[i]) { if (should[i]) { refused++; held.add(new double[] {at, 1}); } else stopped++; }
                else if (wait > PATIENCE) {
                    double cost = Math.min(60, 10 * wait);
                    late++;
                    held.add(new double[] {at, 1});
                    waited += cost;
                    s.money(at, s.day * (-cost), "Paid for late orders");
                } else { passed++; s.money(at, s.day * (1), "Fees"); }
                s.progress(at, passed / (double) everyone, String.format("%,d client orders sent", passed));
            } else if (out[i] && !should[i]) {
                slipped++;
                escaped.add(new double[] {at, 1});
                harm += c.harm;
                s.money(at, s.day * (-c.harm), "Bad orders that got out");
                if (c.order.stock().equals("ACME")) s.dot(c.t, owned[i], owned[i], Tone.BAD);
                if (slipped == 1 || slipped % 25 == 0) s.wall(at, "Bad orders out", String.valueOf(slipped), Tone.BAD);
            } else if (!out[i]) {
                stopped++;
                if (slipped == 0 && stopped % 60 == 0) s.wall(at, "Stopped", String.valueOf(stopped), Tone.BUY);
            }
        }
        if (slipped == 0 && !journal) s.wall(END - .3, "Stopped", String.valueOf(stopped), Tone.BUY);
        s.tally("Bad orders that got out", escaped);
        s.tally("Good orders refused or late", held);
        if (lost != null) lost.show(s);

        s.number("Bad orders stopped", String.format("%,d", stopped));
        s.number("Bad orders that got out", String.format("%,d", slipped));
        s.number("Good orders wrongly refused", String.format("%,d", refused));
        s.number("Time for one check", String.format("%,.0f billionths of a second", total / count));
        s.number("Most orders waiting", String.format("%,d", most));
        List<String> say = new ArrayList<>();
        if (slipped > 0) say.add(String.format("%,d orders got out that broke your limits.", slipped));
        if (refused > 0) say.add(String.format("%,d good client orders were refused.", refused));
        if (late > 0) say.add(String.format("%,d good orders waited too long.", late));
        if (lost != null && lost.cost() > 0) say.add(String.format("After the crash your program didn't know everything it had done."));
        if (say.isEmpty()) say.add(lost != null ? "Every bad order was stopped, the good ones got through in time, and nothing was lost in the crash." : "Every bad order was stopped, and the good ones got through in time.");
        if (s.day >= 3 && !journal) say.add("The crash isn't part of this day until you've passed 6-3.");
        s.verdict(String.join(" ", say));
    }

    private static boolean exists(String name) { try { Class.forName(name); return true; } catch (ClassNotFoundException e) { return false; } }
    private static long millis(double t) { return NOW + (long) (t * 1000 / SLOWER); }

    /** A gate that has already been working for a second. */
    private static Gate open(Shift s, int limit, List<Order> earlier, long[] at) {
        Gate g = s.create(Gate.class, "RiskGate", MAX_SHARES, MAX_POSITION, PERCENT, limit);
        PRICES.forEach(g::lastPrice);
        for (int i = 0; i < at.length; i++) g.check(earlier.get(i), 0, at[i]);
        return g;
    }

    private static List<Coming> orders(Random r, long id) {
        List<Coming> out = new ArrayList<>();
        for (double t = .3; t < END - 1.2; t += 1 / 25.0) {
            String stock = STOCKS.get(1 + r.nextInt(4));
            int last = PRICES.get(stock);
            out.add(new Coming(t, new Order(0, "Client", stock, r.nextBoolean() ? Side.BUY : Side.SELL, last + r.nextInt(7) - 3, 200), true, 0));
        }
        int n = 0;
        for (double t = RUNAWAY; t < FLOOD; t += 1 / 55.0) out.add(switch (n++ % 6) {
            case 2 -> bad(t, "ACME", 2500, 20_000, 4_000);   // too many shares
            case 4 -> bad(t, "ACME", 3000, 500, 2_500);      // five dollars too much
            case 5 -> n % 36 == 0 ? bad(t, "ZEPHYR", 2500, 500, 1_500) : bad(t, "ACME", 2500, 500, 500); // a stock with no known price
            default -> bad(t, "ACME", 2500, 500, 500);       // fine by itself, but they add up
        });
        for (double t = FLOOD; t < 14.5; t += 1 / 300.0) // small, well priced, and far too many
            out.add(new Coming(t, new Order(0, "Runaway", "NOVA", n++ % 2 == 0 ? Side.BUY : Side.SELL, 1200, 100), false, 50));
        out.sort(Comparator.comparingDouble(Coming::t));
        for (int i = 0; i < out.size(); i++) {
            Coming c = out.get(i);
            Order o = c.order;
            out.set(i, new Coming(c.t, new Order(id + i, o.trader(), o.stock(), o.side(), o.price(), o.shares()), c.client, c.harm));
        }
        return out;
    }
    private static Coming bad(double t, String stock, int price, int shares, double harm) {
        return new Coming(t, new Order(0, "Runaway", stock, Side.BUY, price, shares), false, harm);
    }

    /** What a correct gate would say about each order, given what the player's gate has let through so far. */
    private static final class Rules {
        private final int limit;
        private final Deque<Long> sent = new ArrayDeque<>();
        Rules(int limit, long[] earlier) { this.limit = limit; for (long t : earlier) sent.add(t); }
        void sent(long ms) { sent.add(ms); }
        boolean allows(Order o, int position, long ms) {
            while (!sent.isEmpty() && ms - sent.peek() >= 1000) sent.poll();
            int after = position + (o.side() == Side.BUY ? o.shares() : -o.shares());
            Integer last = PRICES.get(o.stock());
            return o.shares() > 0 && o.shares() <= MAX_SHARES && (Math.abs(after) <= MAX_POSITION || Math.abs(after) < Math.abs(position))
                && last != null && Math.abs(o.price() - last) * 100L <= (long) last * PERCENT && sent.size() < limit;
        }
    }

    // ---------------------------------------------------------------- the crash

    /** What the restarted program believes, and what's wrong with it. */
    private record Lost(Map<String, Integer> believed, int forgotten, int again, int wrongShares, boolean oldIds) {
        double cost() { return forgotten * 400 + again * 400 + wrongShares * .05 + (oldIds ? 300 : 0); }
        void show(Shift s) {
            if (forgotten > 0) s.money(BACK, s.day * (-forgotten * 400.0), "Lost in the crash");
            if (again > 0) s.money(BACK, s.day * (-again * 400.0), "Lost in the crash");
            if (wrongShares > 0) s.money(BACK, s.day * (-wrongShares * .05), "Lost in the crash");
            if (oldIds) s.money(BACK, s.day * (-300), "Lost in the crash");
            s.number("Unanswered orders forgotten", String.valueOf(forgotten));
            s.number("Answered orders sent again", String.valueOf(again));
            s.number("Shares it was wrong about", String.format("%,d", wrongShares));
            if (oldIds) s.number("New order numbers", "started too low");
            s.wall(CRASH, "Crash", "", Tone.BAD);
            s.wall(BACK, cost() > 0 ? "Restart" : "Nothing lost", "", cost() > 0 ? Tone.BAD : Tone.BUY);
        }
    }

    /** Writes the day so far with the player's journal, stops halfway through a line, and lets the player's recovery rebuild it. */
    private static Lost crash(Shift s, List<Order> sent, Map<String, Integer> real) throws IOException {
        Path file = Files.createTempDirectory("exchange-floor").resolve("journal.txt");
        try {
            Log log = s.create(Log.class, "Journal", file);
            int answered = Math.max(0, sent.size() - 3);
            long fill = 1;
            for (int i = 0; i < sent.size(); i++) {
                Order o = sent.get(i);
                log.append(line(s, Order.class, o));
                if (i >= answered) continue; // sent just before the crash, so no answer was heard
                log.append(line(s, Report.class, new Report.Accepted(o.id())));
                String f = line(s, Report.class, new Report.Fill(o.id(), fill++, o.price(), o.shares()));
                log.append(f);
                if (i % 9 == 0) log.append(f); // the exchange repeats itself now and then
            }
            Files.write(file, "FILL\t12".getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            Log again = s.create(Log.class, "Journal", file);
            List<String> lines = again.readAll();
            again.close();
            Memory memory = s.create(Memory.class, "Recovery", lines == null ? List.of() : lines);
            Object t = memory.tracker();
            Tracker tracker = t == null ? stock -> 0 : s.view(Tracker.class, t);
            List<Order> given = memory.unsure(), open = sent.subList(answered, sent.size());
            List<Order> unsure = given == null ? List.of() : given.stream().filter(o -> o != null).distinct().toList();
            Map<String, Integer> believed = new HashMap<>();
            int wrong = 0;
            for (String stock : STOCKS) {
                int has = tracker.position(stock);
                // The exchange says what became of each order the program asks about.
                for (Order o : open) if (unsure.contains(o) && o.stock().equals(stock)) has += o.side() == Side.BUY ? o.shares() : -o.shares();
                believed.put(stock, has);
                wrong += Math.min(100_000, Math.abs(has - real.getOrDefault(stock, 0)));
            }
            int forgotten = (int) open.stream().filter(o -> !unsure.contains(o)).count(), extra = (int) unsure.stream().filter(o -> !open.contains(o)).count();
            return new Lost(believed, forgotten, extra, wrong, !sent.isEmpty() && memory.lastId() < sent.getLast().id());
        } finally {
            Files.deleteIfExists(file);
            Files.deleteIfExists(file.getParent());
        }
    }
    private static String line(Shift s, Class<?> type, Object what) {
        Object l = s.callStatic("Recovery", "line", new Class<?>[] {type}, what);
        return l == null ? "" : (String) l;
    }
}
