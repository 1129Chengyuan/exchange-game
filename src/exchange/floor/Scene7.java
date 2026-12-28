package exchange.floor;

import desk.Order;
import desk.Side;
import exchange.core.Day.Tone;
import exchange.core.Day.Unit;
import exchange.core.PlayerError;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;

/**
 * News hits three stocks. The player's workers really run, but only to see who handles what and in which sequence. The queues are then
 * worked out with a fixed time for each order, so a busy laptop can't change them.
 */
public final class Scene7 extends Scene {
    private static final double END = 20, HANDLE = .02, CLOSE = 18.5, STEP = .25;
    private static final int COUNT = 4, SHARES = 100, FREE_CENTS = 8;
    /** Orders a second for each stock in the news, and for all other stocks together, as a part of what one worker can do. */
    private static final double[] NEWS = {.15, .35, .42, .48, .55}, REST = {.15, .25, .3, .35, .4};
    /** The first four, and the three in the news, sit with different workers whether you go by hash code or by turns. */
    private static final List<String> STOCKS = List.of("ACME", "NOVA", "UMBRA", "COBALT", "WILLOW", "VELVET", "SUMMIT", "JUNIPER");
    private static final double[] HEADLINE = {4, 5.5, 7};
    private static final double RUSH = 7;

    interface Calls { void submit(Order order); void close(); }
    private record Coming(double t, Order order, boolean fails) {}
    private record Handled(int index, Thread by) {}

    @Override public String set() { return "7"; }
    @Override public String station() { return "Workers"; }
    @Override public String title() { return "Three headlines"; }
    @Override public String about() { return "News hits three stocks almost at once, and everyone wants to buy. Your workers share the orders. While an order waits its price runs away, and orders for one stock that overtake each other are wrong trades."; }
    @Override public String file() { return "Workers"; }
    @Override public List<String> levels() { return List.of("7-3"); }
    @Override public String struggle() { return "one-worker-1"; }
    @Override public int struggleDay() { return 4; }
    @Override public List<String> days() {
        return List.of("Three small headlines, four stocks.", "Bigger headlines. More orders than one worker can handle.", "Six stocks, and more orders.",
            "Eight stocks. Now and then handling an order throws an exception.", "The most orders, and more exceptions.");
    }

    private static List<Coming> orders(int day, List<String> news) {
        Random r = new Random(77);
        List<String> stocks = STOCKS.subList(0, day <= 2 ? 4 : day == 3 ? 6 : 8);
        List<String> rest = stocks.stream().filter(x -> !news.contains(x)).toList();
        List<Coming> all = new ArrayList<>();
        for (int i = 0; i < 4; i++) all.add(new Coming(.2 + i * .1, order(stocks.get(i)), false)); // every worker gets to know a stock
        for (int k = 0; k < 3; k++) {
            double rate = NEWS[day - 1] / HANDLE;
            for (double t = .7 + k * .13; t < CLOSE - .5; t += (.6 + .8 * r.nextDouble()) * 3 / (t < HEADLINE[k] || t > HEADLINE[k] + RUSH ? 5 : rate))
                for (int i = 0; i < 3; i++) all.add(new Coming(t, order(news.get(k)), false)); // a client's order comes in three parts
        }
        for (double t = .8; t < CLOSE; t += (.6 + .8 * r.nextDouble()) * HANDLE / REST[day - 1]) all.add(new Coming(t, order(rest.get(r.nextInt(rest.size()))), false));
        for (int i = 0; i < 40; i++) all.add(new Coming(CLOSE - .05 + i * .002, order(stocks.get(i % stocks.size())), false)); // everyone hurries before the close
        all.sort(Comparator.comparingDouble(Coming::t));
        int bad = day == 4 ? 150 : day == 5 ? 60 : Integer.MAX_VALUE;
        for (int i = 0; i < all.size(); i++) {
            Coming c = all.get(i);
            Order o = c.order;
            all.set(i, new Coming(c.t, new Order(i + 1, o.trader(), o.stock(), o.side(), o.price(), o.shares()), i % bad == bad - 1));
        }
        return all;
    }
    private static Order order(String stock) { return new Order(0, "Client", stock, Side.BUY, 2500, SHARES); }

    /** Cents a stock has gained since the morning. */
    private static double gained(int k, double t) {
        return Math.sin(t * 3 + k) + (t < HEADLINE[k] ? 0 : (150 - 35 * k) * (1 - Math.exp(-(t - HEADLINE[k]) / 3.5)));
    }

    @Override public void play(Shift s) throws Exception {
        List<String> news = STOCKS.subList(0, 3);
        List<Coming> all = orders(s.day, news);
        int count = all.size();
        Real real = new Real(all);
        real.run(s);

        // Who handles what comes from the real run. When comes from here: every order takes the same time.
        Map<Thread, Integer> rows = new LinkedHashMap<>();
        real.log.forEach(h -> rows.computeIfAbsent(h.by, k -> rows.size()));
        boolean alone = !real.together; // several threads that never work at the same time are no faster than one
        int lanes = alone ? 1 : Math.min(COUNT, Math.max(1, rows.size()));
        double[] free = new double[lanes], start = new double[count], done = new double[count];
        int[] lane = new int[count];
        java.util.Arrays.fill(done, Double.MAX_VALUE);
        List<Handled> sequence = new ArrayList<>(real.log);
        if (alone && !real.mixed) sequence.sort(Comparator.comparingInt(Handled::index)); // which thread gets the lock next is chance
        Map<String, Double> stockFree = new HashMap<>();
        for (Handled h : sequence) {
            int i = h.index, w = lane[i] = alone ? 0 : rows.get(h.by) % COUNT; // the laptop in this story has four processors
            String stock = all.get(i).order.stock();
            // If the real run never mixed up a stock, something in the code makes each order wait for the one before.
            double from = Math.max(all.get(i).t, Math.max(free[w], real.mixed ? 0 : stockFree.getOrDefault(stock, 0.0)));
            start[i] = from;
            done[i] = free[w] = from + HANDLE;
            stockFree.merge(stock, done[i], Math::max);
        }

        s.end = END;
        s.clock = "One second here is a tenth of a second.";
        s.client("Clients want 100 shares at a time, in " + (s.day <= 2 ? 4 : s.day == 3 ? 6 : 8) + " stocks", "An order is late if its price rises more than 8 cents while it waits.");
        s.chart("Cents gained today", Unit.NUMBER, false);
        double[] at = new double[200];
        for (int i = 0; i < at.length; i++) at[i] = i * END / at.length;
        Tone[] colors = {Tone.PLAIN, Tone.FACT, Tone.SELL};
        for (int k = 0; k < 3; k++) {
            double[] v = new double[at.length];
            for (int i = 0; i < v.length; i++) v[i] = Math.round(gained(k, at[i]));
            s.line(news.get(k), colors[k], at, v);
            s.mark(HEADLINE[k], news.get(k) + " in the news", Tone.FACT);
            s.wall(HEADLINE[k], news.get(k), "News", Tone.FACT);
        }
        s.wall(0, "Workers", lanes + " busy", Tone.PLAIN);

        int fine = 0, late = 0, lost = 0, wrong = 0, most = 0;
        double paid = 0, longest = 0;
        List<double[]> tooLate = new ArrayList<>(), broken = new ArrayList<>();
        Map<String, Integer> latest = new HashMap<>();
        List<double[]> crossed = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            Coming c = all.get(i);
            String stock = c.order.stock();
            // After close() returns the program ends, and whatever is still waiting is gone.
            boolean gone = done[i] == Double.MAX_VALUE || real.leftEarly && done[i] > CLOSE + .05;
            if (gone) {
                lost++;
                broken.add(new double[] {Math.max(c.t, CLOSE + .1), 1});
                done[i] = END + 1;
                s.money(Math.max(c.t, CLOSE + .1), -60, "Lost orders");
                continue;
            }
            Integer before = latest.get(stock);
            if (before == null || done[i] > done[before]) latest.put(stock, i);
            if (before != null && start[i] < done[before] - 1e-9) {
                wrong++;
                broken.add(new double[] {Math.min(done[i], END - .1), 1});
                crossed.add(new double[] {start[i], lane[i]});
                s.money(Math.min(done[i], END - .1), -50, "Wrong trades");
                continue;
            }
            longest = Math.max(longest, done[i] - c.t);
            if (c.fails) continue; // the handler threw, so there was no trade
            double t = Math.min(done[i], END - .1);
            int k = news.indexOf(stock);
            double was = k < 0 ? 0 : gained(k, c.t), is = k < 0 ? 0 : gained(k, t), cost = is - was > FREE_CENTS ? (is - was) * SHARES / 100 : 0;
            s.money(t, SHARES * .005, "Fees");
            fine++;
            if (cost > 0) { late++; tooLate.add(new double[] {t, 1}); paid += cost; s.money(t, -cost, "Paid for waiting"); }
            if (k >= 0 && (cost > 0 ? late % 5 == 0 : fine % 12 == 0)) s.dot(t, Math.round(was), Math.round(is), cost > 0 ? Tone.BAD : Tone.BUY);
            if (fine % 10 == 0) s.progress(t, fine / (double) count, String.format("%,d orders filled", fine));
            if (cost > 0 && late % 40 == 0) s.wall(t, "Late orders", String.valueOf(late), Tone.BAD);
        }
        // How busy each worker was in every quarter of a second, and with which stock.
        List<Object> workers = new ArrayList<>();
        for (int w = 0; w < COUNT; w++) {
            List<Object> busy = new ArrayList<>(), waits = new ArrayList<>();
            for (double t = 0; t < END; t += STEP) {
                double[] part = new double[4];
                int waiting = 0;
                for (int i = 0; i < count; i++) {
                    if (lane[i] != w || done[i] >= END && start[i] == 0) continue;
                    int k = news.indexOf(all.get(i).order.stock());
                    part[k < 0 ? 3 : k] += Math.max(0, Math.min(t + STEP, start[i] + HANDLE) - Math.max(t, start[i])) / STEP;
                    if (all.get(i).t <= t + STEP && start[i] > t + STEP) waiting++;
                }
                busy.add(java.util.Arrays.stream(part).mapToObj(x -> (Object) Shift.round(x)).toList());
                waits.add(waiting);
                most = Math.max(most, waiting);
            }
            workers.add(exchange.core.Day.map("busy", busy, "waits", waits));
        }
        List<Object> bad = new ArrayList<>();
        for (double[] x : crossed) bad.add(List.of(Shift.round(x[0]), (int) x[1]));
        s.tally("Late orders", tooLate);
        s.tally("Wrong or lost orders", broken);
        s.view("workers", "step", STEP, "workers", workers, "stocks", List.of(news.get(0), news.get(1), news.get(2), "Other stocks"), "wrong", bad);

        s.number("Threads that handled orders", String.valueOf(rows.size()));
        s.number("Working at the same time", alone ? "never more than one" : "yes");
        s.number("Most orders waiting for one worker", String.format("%,d", most));
        s.number("Longest wait", String.format("%,.0f thousandths of a second", longest * 100));
        if (wrong > 0) s.number("Wrong trades", String.format("%,d", wrong));
        if (lost > 0) s.number("Orders never handled", String.format("%,d", lost));
        List<String> say = new ArrayList<>();
        if (real.twice > 0) say.add(String.format("%,d orders were handled more than once.", real.twice));
        if (wrong > 0) say.add(String.format("%,d orders started before an earlier order for the same stock was finished.", wrong));
        if (real.hung) say.add("Your workers stopped making progress, and close() hadn't returned 3 seconds later.");
        if (lost > 0) say.add(String.format("%,d orders were never handled%s.", lost, real.leftEarly && !real.hung ? ", because close() returned before they were" : ""));
        if (late > 0) say.add(String.format("%,d orders waited while their price ran away.", late));
        if (say.isEmpty()) say.add("Every order was handled in sequence, before its price ran away.");
        if (real.twice > 0) s.money(END - .1, -50.0 * real.twice, "Wrong trades");
        if (real.hung) { s.money(END - .1, -1_000, "Fine for not closing"); s.mark(END - 1, "Still not closed", Tone.BAD); }
        s.verdict(String.join(" ", say));
    }

    /** One real run of the player's workers, with every order submitted at once. */
    private static final class Real {
        final List<Coming> all;
        final List<Handled> log = new ArrayList<>();
        /** Two handlers ran at the same time. / Two orders of one stock overlapped or swapped. / close() came back too soon. / It got stuck. */
        volatile boolean together, mixed, leftEarly, hung;
        int twice;
        private final AtomicInteger inside = new AtomicInteger(), finished = new AtomicInteger();
        private final Map<String, Integer> last = new ConcurrentHashMap<>();
        private final Set<String> busy = ConcurrentHashMap.newKeySet();
        private boolean over;

        Real(List<Coming> all) { this.all = all; }

        private void handle(Order o) {
            int i = o == null ? -1 : (int) o.id() - 1;
            if (i < 0 || i >= all.size()) return;
            if (inside.incrementAndGet() > 1) together = true;
            boolean mine = busy.add(o.stock());
            try {
                synchronized (this) {
                    if (over) return;
                    if (!mine || last.getOrDefault(o.stock(), -1) >= i) mixed = true;
                    last.put(o.stock(), i);
                    log.add(new Handled(i, Thread.currentThread()));
                }
                LockSupport.parkNanos(150_000); // long enough that waiting workers get their turn
                if (all.get(i).fails) throw new IllegalStateException("This order can't be handled");
            } finally {
                if (mine) busy.remove(o.stock());
                inside.decrementAndGet();
                finished.incrementAndGet();
            }
        }

        void run(Shift s) throws InterruptedException {
            Throwable[] threw = new Throwable[1];
            Thread market = new Thread(() -> {
                try {
                    Calls you = s.create(Calls.class, "Workers", COUNT, (Consumer<Order>) this::handle);
                    for (Coming c : all) you.submit(c.order);
                    you.close();
                    leftEarly = finished.get() < all.size();
                } catch (Throwable e) { threw[0] = e; }
            }, "market thread");
            Thread.setDefaultUncaughtExceptionHandler((t, e) -> {}); // a worker that dies shows up as orders nobody handles
            market.setDaemon(true);
            market.start();
            long moved = System.nanoTime();
            for (int seen = -1; market.isAlive(); market.join(20)) {
                if (finished.get() != seen) { seen = finished.get(); moved = System.nanoTime(); }
                if (System.nanoTime() - moved > 3_000_000_000L) { hung = true; break; }
            }
            if (threw[0] instanceof PlayerError e) throw e;
            if (threw[0] != null) throw new IllegalStateException(threw[0]);
            if (!hung) // give workers that outlive close() time to show their sequence
                for (int seen = -1; seen != finished.get(); ) { seen = finished.get(); Thread.sleep(leftEarly ? 100 : 0); }
            synchronized (this) {
                over = true;
                Set<Integer> once = new HashSet<>();
                int before = log.size();
                log.removeIf(h -> !once.add(h.index));
                twice = before - log.size();
            }
        }
    }
}
