import desk.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.Supplier;

/**
 * Sends one day of client orders through the real classes, writes down what went into each of them, then times
 * every class (and every version of it) on exactly that input. Writes data.js for the page.
 */
public class Firm {
    static final int JOBS = 1500, ROUNDS = 15, RESTING = 2500;
    static final String[] VENUES = {"HOME", "NORTH", "EAST"};
    static final int[] FEES = {1, 3, 4};

    /** Everything one client order caused, station by station. */
    static class Job {
        List<Map.Entry<Integer, Update>> updates = new ArrayList<>();
        MarketState state; int shares, limit;
        List<VenueBook> books; List<Slice> slices;
        List<Order> sent = new ArrayList<>(); List<Integer> venue = new ArrayList<>(); long millis;
        List<Order> crowd = new ArrayList<>(); List<Long> cancels = new ArrayList<>();
        List<Report> reports = new ArrayList<>(); List<String> lines = new ArrayList<>();
        String[] said = new String[7];
    }
    interface Replay { Object job(Job j) throws Exception; }

    public static void main(String[] a) throws Exception {
        List<Order> resting = new ArrayList<>();
        List<Job> jobs = day(resting);
        Path dir = Files.createTempDirectory("firm");
        StringBuilder out = new StringBuilder("window.FIRM={");
        out.append("home:[");
        for (Job j : jobs) out.append(j.venue.contains(0) ? 1 : 0).append(',');
        out.append("],stations:{");

        time(out, "prices", jobs, 0, Map.entry("simple", () -> { SimplePrices[] v = {new SimplePrices(), new SimplePrices(), new SimplePrices()};
            return j -> { for (var e : j.updates) v[e.getKey()].on(e.getValue()); List<Object> r = new ArrayList<>(); for (var x : v) { r.add(x.depth(Side.SELL, 5)); r.add(x.depth(Side.BUY, 5)); } return r; }; }),
            Map.entry("good", () -> { MarketView[] v = {new MarketView(), new MarketView(), new MarketView()};
            return j -> { for (var e : j.updates) v[e.getKey()].on(e.getValue()); List<Object> r = new ArrayList<>(); for (var x : v) { r.add(x.depth(Side.SELL, 5)); r.add(x.depth(Side.BUY, 5)); } return r; }; }));
        time(out, "strategy", jobs, 1, Map.entry("good", () -> { Steady s = new Steady(); return j -> s.next(j.state); }));
        time(out, "router", jobs, 2, Map.entry("good", () -> { Router r = new Router(); return j -> r.route(Side.BUY, j.shares, j.limit, j.books); }));
        time(out, "risk", jobs, 3, Map.entry("good", () -> { RiskGate g = gate(); return j -> { boolean ok = true; for (Order o : j.sent) ok &= g.check(o, 0, j.millis).allowed(); return ok; }; }));
        time(out, "exchange", jobs, 4, Map.entry("simple", () -> { SimpleExchange x = new SimpleExchange(); for (Order o : resting) x.submit(o);
            return j -> { List<Object> r = new ArrayList<>(); for (Order o : j.crowd) r.add(x.submit(o)); for (long id : j.cancels) r.add(x.cancel(id)); for (int i = 0; i < j.sent.size(); i++) if (j.venue.get(i) == 0) r.add(x.submit(j.sent.get(i))); return r; }; }),
            Map.entry("good", () -> { Exchange x = new Exchange(); for (Order o : resting) x.submit(o);
            return j -> { List<Object> r = new ArrayList<>(); for (Order o : j.crowd) r.add(x.submit(o)); for (long id : j.cancels) r.add(x.cancel(id)); for (int i = 0; i < j.sent.size(); i++) if (j.venue.get(i) == 0) r.add(x.submit(j.sent.get(i))); return r; }; }));
        time(out, "tracker", jobs, 5, Map.entry("good", () -> { OrderTracker t = new OrderTracker(); return j -> { for (Order o : j.sent) t.sent(o); for (Report r : j.reports) t.on(r); return t.position("ACME"); }; }));
        int[] n = {0};
        time(out, "journal", jobs, 6, Map.entry("good", () -> { Journal w; try { w = new Journal(dir.resolve("j" + n[0]++)); } catch (Exception e) { throw new RuntimeException(e); } return j -> { for (String l : j.lines) w.append(l); return null; }; }));
        out.append("}};\n");
        Files.writeString(Path.of(a[0]), out.toString());
        try (var s = Files.list(dir)) { for (Path p : s.toList()) Files.delete(p); }
        Files.delete(dir);
    }

    static RiskGate gate() { RiskGate g = new RiskGate(100_000, 1_000_000_000, 50, 1000); g.lastPrice("ACME", 2500); return g; }

    /** The day itself, wired from the good versions. */
    static List<Job> day(List<Order> resting) {
        Random r = new Random(7);
        Exchange home = new Exchange();
        MarketView[] views = {new MarketView(), new MarketView(), new MarketView()};
        Router router = new Router(); Steady steady = new Steady(); RiskGate gate = gate(); OrderTracker tracker = new OrderTracker();
        long id = 1, fill = 1; long[] seq = new long[3];
        List<Long> crowdIds = new ArrayList<>();
        for (int i = 0; i < RESTING * 2; i++) {
            Side s = i % 2 == 0 ? Side.BUY : Side.SELL;
            Order o = new Order(id++, "Mara", "ACME", s, s == Side.BUY ? 2499 - r.nextInt(120) : 2501 + r.nextInt(120), 100 + r.nextInt(5) * 100);
            resting.add(o); home.submit(o); crowdIds.add(o.id());
        }
        List<Map<Side, Map<Integer, Integer>>> shown = new ArrayList<>();
        for (int v = 0; v < 3; v++) shown.add(Map.of(Side.BUY, new HashMap<>(), Side.SELL, new HashMap<>()));
        List<Job> jobs = new ArrayList<>();
        for (int k = 0; k < JOBS; k++) {
            Job j = new Job(); jobs.add(j);
            // What each exchange says about its book now, as updates for what changed.
            for (int v = 0; v < 3; v++) for (Side s : Side.values()) {
                Map<Integer, Integer> now = new HashMap<>(), old = shown.get(v).get(s);
                if (v == 0) for (PriceLevel l : home.depth(s, 60)) now.put(l.price(), l.shares());
                else { now.putAll(old); for (int i = k == 0 ? 60 : 1; i > 0; i--) { int p = s == Side.BUY ? 2499 - r.nextInt(60) : 2502 + r.nextInt(60); now.put(p, 100 * r.nextInt(9)); } now.values().removeIf(x -> x == 0); }
                Set<Integer> all = new TreeSet<>(old.keySet()); all.addAll(now.keySet());
                for (int p : all) if (!Objects.equals(old.get(p), now.get(p))) j.updates.add(Map.entry(v, new Update(++seq[v], s, p, now.getOrDefault(p, 0))));
                old.clear(); old.putAll(now);
            }
            for (var e : j.updates) views[e.getKey()].on(e.getValue());
            j.books = new ArrayList<>();
            for (int v = 0; v < 3; v++) j.books.add(new VenueBook(VENUES[v], FEES[v], views[v].depth(Side.BUY, 5), views[v].depth(Side.SELL, 5)));
            int ask = j.books.stream().filter(b -> !b.asks().isEmpty()).mapToInt(b -> b.asks().getFirst().price()).min().orElse(2501);
            j.said[0] = j.updates.size() + " price changes. Best seller now " + money(ask);

            int minutes = 40, minute = r.nextInt(39), target = 4000 + 1000 * r.nextInt(30);
            j.state = new MarketState(minute, minutes, target / minutes * minute, target, ask - 2, ask, 2000, 5000);
            j.shares = Math.max(1, steady.next(j.state));
            j.limit = ask + 4;
            j.said[1] = String.format("%,d shares wanted, %d minutes left: buy %,d now", j.state.left(), j.state.minutesLeft(), j.shares);
            j.slices = router.route(Side.BUY, j.shares, j.limit, j.books);
            StringJoiner to = new StringJoiner(", then ");
            for (Slice s : j.slices) to.add(s.shares() + " to " + s.venue() + " at " + money(s.price()));
            j.said[2] = to.toString();
            j.millis = k * 20L;
            for (Slice s : j.slices) { Order o = new Order(id++, "you", "ACME", Side.BUY, s.price(), s.shares()); j.sent.add(o); j.venue.add(List.of(VENUES).indexOf(s.venue())); if (!gate.check(o, 0, j.millis).allowed()) throw new IllegalStateException("refused " + o); }
            j.said[3] = j.sent.size() + (j.sent.size() == 1 ? " order" : " orders") + " checked, all allowed";

            // Other people use the exchange too.
            for (int i = 0; i < 2; i++) { Side s = i % 2 == 0 ? Side.BUY : Side.SELL; Order o = new Order(id++, "Theo", "ACME", s, s == Side.BUY ? 2499 - r.nextInt(120) : 2501 + r.nextInt(6), 300 + 100 * r.nextInt(8)); j.crowd.add(o); home.submit(o); crowdIds.add(o.id()); }
            j.cancels.add(crowdIds.remove(r.nextInt(crowdIds.size()))); home.cancel(j.cancels.getFirst());
            int got = 0, trades = 0;
            for (int i = 0; i < j.sent.size(); i++) {
                Order o = j.sent.get(i); tracker.sent(o); j.reports.add(new Report.Accepted(o.id())); j.lines.add("SENT " + o.id() + " " + o.shares() + " " + o.price());
                List<Trade> t = j.venue.get(i) == 0 ? home.submit(o) : List.of(new Trade(o.id(), 0, o.price(), o.shares()));
                for (Trade x : t) { j.reports.add(new Report.Fill(o.id(), fill++, x.price(), x.shares())); j.lines.add("FILL " + o.id() + " " + fill + " " + x.price() + " " + x.shares()); if (j.venue.get(i) == 0) { got += x.shares(); trades++; } }
            }
            for (Report x : j.reports) tracker.on(x);
            j.said[4] = trades == 0 ? "Nothing for you here" : String.format("%,d shares bought in %d %s", got, trades, trades == 1 ? "trade" : "trades");
            j.said[5] = String.format("%d reports. You own %,d shares", j.reports.size(), tracker.position("ACME"));
            j.said[6] = j.lines.size() + " lines written, the last is " + j.lines.getLast();
        }
        return jobs;
    }

    @SafeVarargs static void time(StringBuilder out, String name, List<Job> jobs, int said, Map.Entry<String, Supplier<Replay>>... versions) throws Exception {
        out.append(name).append(":{said:[");
        for (Job j : jobs) out.append('"').append(j.said[said]).append("\",");
        out.append("]");
        List<Object> first = null;
        for (var v : versions) {
            long[][] t = new long[jobs.size()][ROUNDS];
            List<Object> answers = new ArrayList<>();
            for (int round = -8; round < ROUNDS; round++) {
                Replay x = v.getValue().get();
                for (int i = 0; i < jobs.size(); i++) {
                    long s = System.nanoTime(); Object r = x.job(jobs.get(i)); long e = System.nanoTime() - s;
                    if (round >= 0) t[i][round] = e;
                    if (round == 0) answers.add(r);
                }
            }
            if (first == null) first = answers; else if (!first.equals(answers)) throw new IllegalStateException(name + " versions disagree");
            long total = 0;
            out.append(',').append(v.getKey()).append(":[");
            for (long[] x : t) { Arrays.sort(x); total += x[ROUNDS / 2]; out.append(x[ROUNDS / 2]).append(','); }
            out.append("]");
            System.out.printf("%-9s %-7s %,8d ns an order, %,9d a second%n", name, v.getKey(), total / jobs.size(), 1_000_000_000L * jobs.size() / total);
        }
        out.append("},");
    }

    static String money(int c) { return String.format("%.2f", c / 100.0); }
}
