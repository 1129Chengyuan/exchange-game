package exchange.levels.s8;

import desk.ChildOrder;
import desk.ClientOrder;
import desk.Order;
import desk.PriceLevel;
import desk.Report;
import desk.Side;
import desk.Snapshot;
import desk.Update;
import exchange.core.Cases.Case;
import exchange.core.Cases.Log;
import exchange.core.Day;
import exchange.core.Runner;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.Callable;

/**
 * The small tests for each method of ExecutionSystem. Each level adds the methods it asks for. Which orders to send is up to
 * the player, so the tests answer whatever orders come, and only check the rules that hold for every design: the ones in the
 * brief, and that the last minute buys all the shares that are left.
 */
final class SystemTests {
    private SystemTests() {}

    private static final String NORTH = "NORTH", EAST = "EAST";
    private static final int SHARES = 300, LIMIT = 2560;

    private interface Steps { void run(Desk d) throws Exception; }
    /** A case, before we know whether the level makes the system with its constructor or with start. */
    private record Test(String method, String name, int minutes, Steps steps) {}

    private static List<Case> make(boolean journal, List<Test> tests) {
        return tests.stream().map(t -> new Case(t.method, t.name, log -> {
            Path folder = journal ? Files.createTempDirectory("exchange-journal") : null;
            try {
                Desk d = new Desk(log, t.minutes, journal ? folder.resolve("journal.txt") : null);
                if (!t.method.equals("start")) d.begin();
                t.steps.run(d);
            } catch (Wrong e) {
                // The answer is in the log, and the case stops here.
            } finally {
                if (journal) Runner.deleteTree(folder);
            }
        })).toList();
    }

    static List<Case> first() { return make(false, join(List.of(minutes(), done()))); }
    static List<Case> second() { return make(false, join(List.of(minutes(), rejected(), done(), badReports(), trouble()))); }
    static List<Case> third() { return make(true, join(List.of(minutes(), rejected(), done(), badReports(), trouble(), crashes()))); }

    private static List<Test> join(Collection<List<Test>> all) { return all.stream().flatMap(List::stream).toList(); }

    // ---------------------------------------------------------------- the cases

    private static List<Test> minutes() {
        return List.of(
            new Test("onMinute", "One exchange has enough", 1, d -> { d.sells(NORTH, 2500, 500); d.sells(EAST, 2510, 500); d.minute(0); }),
            new Test("onMinute", "No exchange has enough", 1, d -> { d.sells(NORTH, 2500, 200); d.sells(EAST, 2500, 200); d.minute(0); }),
            new Test("onMinute", "Not enough at the best price", 1, d -> { d.sells(NORTH, 2500, 100); d.sells(NORTH, 2510, 100); d.sells(EAST, 2520, 100); d.minute(0); }),
            new Test("onMinute", "Too expensive at one exchange", 1, d -> { d.sells(NORTH, 2600, 500); d.sells(EAST, 2500, 500); d.minute(0); }),
            new Test("onMinute", "The best offer is gone", 1, d -> { d.sells(NORTH, 2500, 500); d.sells(EAST, 2510, 500); d.sells(NORTH, 2500, 0); d.sells(NORTH, 2550, 100); d.minute(0); }),
            new Test("onMinute", "Too expensive everywhere for a minute", 2, d -> { d.sells(NORTH, 2600, 500); d.sells(EAST, 2600, 500); d.minute(0); d.cancelled(); d.sells(EAST, 2500, 10_000); d.minute(1); }),
            new Test("onMinute", "What didn't trade is bought later", 2, d -> { d.offers(); d.minute(0); d.accepted(); d.cancelled(); d.minute(1); }),
            new Test("onMinute", "Everything trades, for three minutes", 3, d -> { d.offers(); for (int i = 0; i < 3; i++) { d.minute(i); d.accepted(); d.trades(SHARES); } }));
    }

    private static List<Test> rejected() {
        return List.of(new Test("onMinute", "What was rejected is bought later", 2, d -> { d.offers(); d.minute(0); d.rejected(); d.minute(1); }));
    }

    private static List<Test> done() {
        return List.of(
            new Test("done", "Before the first order", 1, Desk::done),
            new Test("done", "Accepted, but nothing traded yet", 1, d -> { d.send(); d.accepted(); d.done(); }),
            new Test("done", "Some of the shares trade", 1, d -> { d.send(); d.accepted(); d.trades(100); d.done(); }),
            new Test("done", "Fills are added up", 1, d -> { d.send(); d.accepted(); d.trades(100); d.trades(50); d.done(); d.trades(150); d.done(); }),
            new Test("done", "The rest is cancelled", 1, d -> { d.send(); d.accepted(); d.trades(100); d.cancelled(); d.done(); }),
            new Test("done", "Orders from two minutes", 2, d -> { d.send(); d.accepted(); d.trades(SHARES); d.done(); d.minute(1); d.accepted(); d.trades(SHARES); d.done(); }));
    }

    private static List<Test> badReports() {
        return List.of(
            new Test("done", "The same fill arrives twice", 1, d -> { d.send(); d.accepted(); d.trades(100); d.repeat(); d.done(); }),
            new Test("done", "A fill arrives before Accepted", 1, d -> { d.send(); d.trades(100); d.accepted(); d.done(); }),
            new Test("done", "A fill arrives after Cancelled", 1, d -> { d.send(); d.accepted(); d.cancelled(); d.late(100); d.done(); }),
            new Test("done", "A rejected order", 1, d -> { d.send(); d.rejected(); d.done(); }));
    }

    private static List<Test> trouble() {
        return List.of(
            new Test("stale", "Nothing has happened", 1, d -> d.stale()),
            new Test("stale", "Every update arrived", 1, d -> { d.sells(NORTH, 2500, 500); d.sells(NORTH, 2510, 100); d.sells(EAST, 2500, 200); d.stale(); }),
            new Test("stale", "Update 2 is missing", 1, d -> { d.sells(NORTH, 2500, 500); d.lost(NORTH); d.sells(NORTH, 2510, 100); d.stale(NORTH); }),
            new Test("stale", "The very first update is missing", 1, d -> { d.lost(EAST); d.sells(EAST, 2510, 100); d.sells(NORTH, 2500, 100); d.stale(EAST); }),
            new Test("stale", "Two exchanges have a gap", 1, d -> { for (String v : List.of(NORTH, EAST)) { d.sells(v, 2500, 500); d.lost(v); d.sells(v, 2510, 100); } d.stale(NORTH, EAST); }),
            new Test("stale", "A snapshot closes the gap", 1, d -> { d.sells(NORTH, 2500, 500); d.lost(NORTH); d.sells(NORTH, 2510, 100); d.snapshot(NORTH, 2520, 500); d.stale(); }),
            new Test("stale", "Another gap after the snapshot", 1, d -> { d.lost(NORTH); d.sells(NORTH, 2510, 100); d.snapshot(NORTH, 2520, 500); d.sells(NORTH, 2530, 100); d.stale(); d.lost(NORTH); d.sells(NORTH, 2540, 100); d.stale(NORTH); }),
            new Test("onSnapshot", "The old prices are gone", 1, d -> { d.sells(EAST, 2600, 500); d.sells(NORTH, 2500, 500); d.lost(NORTH); d.sells(NORTH, 2505, 100); d.snapshot(NORTH, 2550, 500); d.minute(0); }),
            new Test("onSnapshot", "Later updates still count", 1, d -> { d.sells(EAST, 2600, 500); d.lost(NORTH); d.sells(NORTH, 2505, 100); d.snapshot(NORTH, 2510, 500); d.sells(NORTH, 2510, 0); d.sells(NORTH, 2550, 500); d.minute(0); }),
            new Test("onSnapshot", "The other exchange keeps its prices", 1, d -> { d.sells(EAST, 2520, 200); d.lost(NORTH); d.sells(NORTH, 2505, 500); d.snapshot(NORTH, 2510, 100); d.minute(0); }),
            new Test("onDown", "The cheaper exchange is down", 1, d -> { d.sells(NORTH, 2500, 500); d.sells(EAST, 2520, 500); d.down(NORTH); d.minute(0); }),
            new Test("onDown", "Its updates keep coming", 1, d -> { d.down(NORTH); d.sells(NORTH, 2500, 500); d.sells(EAST, 2520, 500); d.minute(0); }),
            new Test("onDown", "It stays down for two minutes", 2, d -> { d.offers(); d.down(NORTH); d.minute(0); d.accepted(); d.cancelled(); d.minute(1); }),
            new Test("onUp", "It can be used again", 1, d -> { d.sells(NORTH, 2500, 500); d.sells(EAST, 2600, 500); d.down(NORTH); d.up(NORTH); d.minute(0); }),
            new Test("onUp", "The other exchange is still down", 1, d -> { d.sells(NORTH, 2520, 500); d.sells(EAST, 2500, 500); d.down(NORTH); d.down(EAST); d.up(NORTH); d.minute(0); }),
            new Test("stop", "Nothing is sent after it", 1, d -> { d.sells(NORTH, 2500, 500); d.sells(EAST, 2500, 500); d.stop(); d.minute(0); }),
            new Test("stop", "Not in a later minute either", 3, d -> { d.offers(); d.minute(0); d.accepted(); d.cancelled(); d.stop(); d.minute(1); d.minute(2); }),
            new Test("stop", "Shares that trade after it still count", 1, d -> { d.send(); d.stop(); d.accepted(); d.trades(100); d.done(); }));
    }

    private static List<Test> crashes() {
        return List.of(
            new Test("start", "The file doesn't exist yet", 1, d -> { d.begin(); d.done(); }),
            new Test("start", "The file is empty", 1, d -> { Files.createFile(d.journal); d.note = "The file is there, but empty"; d.begin(); d.done(); }),
            new Test("start", "It remembers what it bought", 1, d -> { d.begin(); d.send(); d.accepted(); d.trades(100); d.crash(); d.done(); }),
            new Test("start", "The exchange repeats a fill", 1, d -> { d.begin(); d.send(); d.accepted(); d.trades(100); d.crash(); d.unanswered(); d.repeat(); d.done(); }),
            new Test("start", "Two crashes", 1, d -> { d.begin(); d.send(); d.accepted(); d.trades(100); d.crash(); d.done(); d.unanswered(); d.trades(50); d.crash(); d.done(); }),
            new Test("start", "The last line is cut off", 1, d -> { d.begin(); d.send(); d.accepted(); d.trades(100); d.half(); d.crash(); d.done(); }),
            new Test("start", "Another crash after a line was cut off", 1, d -> { d.begin(); d.send(); d.accepted(); d.half(); d.crash(); d.unanswered(); d.trades(100); d.crash(); d.done(); }),
            new Test("start", "Old ids aren't used again", 2, d -> { d.begin(); d.offers(); d.minute(0); d.accepted(); d.cancelled(); d.crash(); d.unanswered(); d.snapshots(); d.minute(1); }),
            new Test("start", "The program died before any report", 2, d -> { d.begin(); d.offers(); d.minute(0); d.crash(); d.unanswered(); d.accepted(); d.trades(SHARES); d.snapshots(); d.done(); d.minute(1); }),
            new Test("unanswered", "A new day", 1, Desk::unanswered),
            new Test("unanswered", "No report has arrived", 1, d -> { d.send(); d.crash(); d.unanswered(); }),
            new Test("unanswered", "Accepted, but not finished", 1, d -> { d.send(); d.accepted(); d.crash(); d.unanswered(); }),
            new Test("unanswered", "Only some of the shares traded", 1, d -> { d.send(); d.accepted(); d.trades(100); d.crash(); d.unanswered(); }),
            new Test("unanswered", "All of the shares traded", 1, d -> { d.send(); d.accepted(); d.trades(SHARES); d.crash(); d.unanswered(); }),
            new Test("unanswered", "The rest was cancelled", 1, d -> { d.send(); d.accepted(); d.trades(100); d.cancelled(); d.crash(); d.unanswered(); }),
            new Test("unanswered", "The exchange rejected it", 1, d -> { d.send(); d.rejected(); d.crash(); d.unanswered(); }));
    }

    // ---------------------------------------------------------------- the two exchanges

    /** An answer was wrong, so the rest of the case is skipped. */
    private static final class Wrong extends RuntimeException {
        Wrong() { super(null, null, false, false); }
    }

    /** What onMinute gave. It's right if it follows every rule, whatever the orders are. */
    private record Orders(String text, String rule) {
        @Override public boolean equals(Object o) { return rule.isEmpty(); }
        @Override public int hashCode() { return 0; }
        @Override public String toString() { return text; }
    }

    /** Makes the calls of the game for one small client order, and knows what's true. */
    private static final class Desk {
        private final Log log;
        private final ClientOrder client;
        private final Map<String, Integer> fees = new LinkedHashMap<>();
        final Path journal;
        String note = "";
        private Street.Calls you;

        /** For each exchange: what's for sale, and the number of its last update. */
        private final Map<String, TreeMap<Integer, Integer>> asks = new LinkedHashMap<>();
        private final Map<String, Long> seq = new HashMap<>();
        private final Set<String> down = new HashSet<>();
        private boolean stopped;

        private final Set<Long> used = new HashSet<>();
        /** The orders of the last minute, and how many shares each can still trade. */
        private final Map<ChildOrder, Integer> open = new LinkedHashMap<>();
        private final Map<ChildOrder, Integer> cancelled = new LinkedHashMap<>();
        private Report.Fill lastFill;
        private long fills;
        private int bought;

        Desk(Log log, int minutes, Path journal) {
            this.log = log;
            this.journal = journal;
            int[] typical = new int[minutes];
            Arrays.fill(typical, 900);
            client = new ClientOrder("ACME", SHARES, LIMIT, minutes, typical);
            fees.put(NORTH, 3);
            fees.put(EAST, 1);
            for (String v : fees.keySet()) { asks.put(v, new TreeMap<>()); seq.put(v, 0L); }
        }

        /** Shows one answer. The case ends if it's wrong. */
        private void check(String method, String text, Callable<Object> yours, Object right) throws Exception {
            if (!log.call(method, text, yours, right)) throw new Wrong();
        }

        /** A method that returns nothing. */
        private void tell(String method, String text, Runnable call) throws Exception {
            log.tell(method, text, () -> { call.run(); return null; });
        }

        void begin() throws Exception {
            String order = String.format("  // %d ACME for %d at most, %d minute%s", SHARES, LIMIT, client.minutes(), client.minutes() == 1 ? "" : "s");
            create(order + (note.isEmpty() ? "" : ". " + note));
        }

        private void create(String about) throws Exception {
            Day day = Day.forTests();
            Object[] made = new Object[1];
            Callable<Object> make = journal == null ? () -> day.create("ExecutionSystem", client, Collections.unmodifiableMap(fees))
                : () -> day.callStatic("ExecutionSystem", "start", new Class<?>[] {ClientOrder.class, Map.class, Path.class}, client, Collections.unmodifiableMap(fees), journal);
            check(journal == null ? "ExecutionSystem" : "start", (journal == null ? "new ExecutionSystem(client, fees)" : "start(client, fees, journal)") + about,
                () -> (made[0] = make.call()) == null ? null : "a system", "a system");
            you = day.call(Street.Calls.class, made[0]);
        }

        // ---- the market

        void sells(String venue, int price, int shares) throws Exception {
            Update u = new Update(seq.merge(venue, 1L, Long::sum), Side.SELL, price, shares);
            if (shares == 0) asks.get(venue).remove(price); else asks.get(venue).put(price, shares);
            tell("onUpdate", String.format("onUpdate(\"%s\", new Update(%d, Side.SELL, %d, %d))", venue, u.seq(), price, shares), () -> you.onUpdate(venue, u));
        }

        /** Far more than enough at both exchanges, also for a router that trusts an exchange less after an order that didn't trade. */
        void offers() throws Exception { sells(NORTH, 2500, 10_000); sells(EAST, 2510, 10_000); }

        void lost(String venue) { seq.merge(venue, 1L, Long::sum); }

        void snapshot(String venue, int price, int shares) throws Exception {
            asks.get(venue).clear();
            asks.get(venue).put(price, shares);
            snapshot(venue);
        }

        void snapshots() throws Exception { for (String v : fees.keySet()) snapshot(v); }

        private void snapshot(String venue) throws Exception {
            List<PriceLevel> levels = asks.get(venue).entrySet().stream().map(e -> new PriceLevel(e.getKey(), e.getValue())).toList();
            String text = String.join(", ", levels.stream().map(l -> l.shares() + " for sale at " + l.price()).toList());
            Snapshot s = new Snapshot(seq.get(venue), List.of(), levels);
            tell("onSnapshot", String.format("onSnapshot(\"%s\", snapshot)  // up to update %d: %s", venue, s.seq(), text), () -> you.onSnapshot(venue, s));
        }

        void down(String venue) throws Exception { down.add(venue); tell("onDown", "onDown(\"" + venue + "\")", () -> you.onDown(venue)); }
        void up(String venue) throws Exception { down.remove(venue); tell("onUp", "onUp(\"" + venue + "\")", () -> you.onUp(venue)); }
        void stop() throws Exception { stopped = true; tell("stop", "stop()", () -> you.stop()); }

        // ---- the orders

        /** The first minute, with plenty for sale. */
        void send() throws Exception { offers(); minute(0); }

        void minute(int minute) throws Exception {
            String[] rule = {""};
            open.clear();
            check("onMinute", "onMinute(" + minute + ", 900)", () -> {
                List<ChildOrder> orders = you.onMinute(minute, 900);
                if (orders == null) return null;
                orders = new ArrayList<>(orders);
                rule[0] = rule(orders, minute == client.minutes() - 1);
                if (rule[0].isEmpty()) for (ChildOrder c : orders) open.put(c, c.order().shares());
                return new Orders(orders.isEmpty() ? "[]" : String.join("\n", orders.stream().map(Desk::show).toList()), rule[0]);
            }, new Object() {
                @Override public String toString() { return rule[0].isEmpty() ? "a list, never null" : rule[0]; }
            });
        }

        private static String show(ChildOrder c) {
            if (c == null || c.order() == null) return "null";
            Order o = c.order();
            return String.format("order %d: %s, %s%d%s at %d", o.id(), c.venue(), o.side() == Side.BUY ? "" : "SELL ", o.shares(), "ACME".equals(o.stock()) ? "" : " " + o.stock(), o.price());
        }

        /** What should be different about these orders, or "". */
        private String rule(List<ChildOrder> orders, boolean last) {
            if (stopped) return orders.isEmpty() ? "" : "[]";
            int asked = 0, get = 0, left = SHARES - bought;
            Map<String, TreeMap<Integer, Integer>> sale = new HashMap<>();
            asks.forEach((v, m) -> sale.put(v, new TreeMap<>(m)));
            for (ChildOrder c : orders) {
                if (c == null || c.order() == null) return "no null in the list";
                Order o = c.order();
                if (!fees.containsKey(c.venue())) return "only NORTH and EAST as exchanges";
                if (down.contains(c.venue())) return "no order for " + c.venue() + ", which is down";
                if (o.side() != Side.BUY || !"ACME".equals(o.stock())) return "only orders that buy ACME";
                if (o.shares() < 1) return "at least 1 share in every order";
                if (o.price() > LIMIT) return "no price above " + LIMIT;
                if (!used.add(o.id())) return "a new id for every order, and " + o.id() + " was used before";
                asked += o.shares();
                TreeMap<Integer, Integer> m = sale.get(c.venue());
                for (int want = o.shares(); want > 0 && !m.isEmpty() && m.firstKey() <= o.price(); ) {
                    int price = m.firstKey(), n = Math.min(want, m.get(price));
                    if (m.merge(price, -n, Integer::sum) == 0) m.remove(price);
                    want -= n;
                    get += n;
                }
            }
            if (asked > left) return left + " shares in all at most";
            if (last && get < left) return "orders that get " + (left == SHARES ? "all " + left : "the last " + left) + " shares, because it's the last minute. These get " + get;
            return "";
        }

        // ---- the reports

        private void report(Report r) throws Exception { tell("onReport", "onReport(" + r + ")", () -> you.onReport(r)); }

        void accepted() throws Exception { for (ChildOrder c : open.keySet()) report(new Report.Accepted(c.order().id())); }
        void rejected() throws Exception { for (ChildOrder c : List.copyOf(open.keySet())) report(new Report.Rejected(c.order().id(), "too busy")); open.clear(); }

        /** Cancels whatever hasn't traded. */
        void cancelled() throws Exception {
            for (ChildOrder c : List.copyOf(open.keySet())) report(new Report.Cancelled(c.order().id()));
            cancelled.putAll(open);
            open.clear();
        }

        /** This many shares trade, or fewer if fewer were asked for, starting with the first order. */
        void trades(int shares) throws Exception { fill(open, shares); }
        /** The same for orders that we heard were cancelled, because the reports got mixed up on the way. */
        void late(int shares) throws Exception { fill(cancelled, shares); }

        private void fill(Map<ChildOrder, Integer> from, int shares) throws Exception {
            for (ChildOrder c : List.copyOf(from.keySet())) {
                int n = Math.min(shares, from.get(c));
                if (n == 0) break;
                shares -= n;
                bought += n;
                if (from.merge(c, -n, Integer::sum) == 0) from.remove(c);
                lastFill = new Report.Fill(c.order().id(), ++fills, c.order().price(), n);
                report(lastFill);
            }
        }

        void repeat() throws Exception { report(lastFill); }

        // ---- the questions

        void done() throws Exception { check("done", "done()", you::done, bought); }

        /** The names can come in any order. */
        void stale(String... venues) throws Exception { check("stale", "stale()", () -> sorted(you.stale()), sorted(List.of(venues))); }

        void unanswered() throws Exception { check("unanswered", "unanswered()", () -> sorted(you.unanswered()), sorted(open.keySet().stream().map(c -> c.order().id()).toList())); }

        private static <T extends Comparable<T>> List<T> sorted(Collection<T> all) { return all == null || all.stream().anyMatch(java.util.Objects::isNull) ? null : all.stream().sorted().toList(); }

        // ---- the crash

        /** The program died while it wrote a line. */
        void half() throws Exception { Files.write(journal, "FILL\t12".getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE, StandardOpenOption.APPEND); note = "with half a line at the end of the file"; }

        void crash() throws Exception { create("  // after a crash" + (note.isEmpty() ? "" : ", " + note)); note = ""; }
    }
}
