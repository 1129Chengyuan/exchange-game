package exchange.levels.s4;

import desk.PriceLevel;
import desk.Side;
import desk.Slice;
import desk.VenueBook;
import exchange.core.Day;
import exchange.core.Day.Tone;
import exchange.core.Level;
import exchange.levels.s4.Answers.Session;
import exchange.levels.s4.Answers.Step;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import static exchange.levels.s4.Answers.*;

public final class Unreliable extends Level {
    @Override public String id() { return "4-3"; }
    @Override public String title() { return "Unreliable exchanges"; }
    @Override public String problem() { return "Harbor shows 200 shares, and 80 of them are really there."; }
    @Override public List<String> skills() { return List.of("state between calls", "maps", "queues", "long arithmetic"); }
    @Override public List<String> files() { return List.of("Router"); }

    private static final List<Step> EXAMPLE = List.of(
        new Step.Route(300, "No results yet, so you count on every share shown."),
        new Step.Result(at(HARBOR, 200), 80, "Only 80 were really there."),
        new Step.Result(at(NORTH, 100), 100, "All filled."),
        new Step.Route(200, "Harbor shows 200, but it filled 80 of the 200 you asked for. Count on 200 * 80 / 200 = 80. The other 120 go to North, which filled everything."),
        new Step.Result(at(NORTH, 120), 120, "All filled. Results can come in any order."),
        new Step.Result(at(HARBOR, 80), 30, "Harbor has now filled 80 + 30 of 200 + 80 shares."),
        new Step.Route(100, "Count on 200 * 110 / 280 at Harbor, which rounds down to 78."));

    @Override public String brief() {
        return """
            Your router believes everything the exchanges show. But an order takes time to arrive, and someone faster may have bought the shares by then. Some exchanges show shares that are hardly ever there. Learn which ones to believe.

            ## What to write
            Your `Router` gets one new method, `result`, and `route` changes a little. The same `Router` object is used all day, so it has to remember things between calls.
            - `route` starts a new order and returns slices, as before.
            - `result` is called once for every slice you returned, in any order.
            - Every slice gets its result before `route` starts the next order.

            Shares that weren't filled are lost for now. You'll send them somewhere else in the next level.

            ## void result(Slice asked, int filled)
            `asked` is a slice you returned. `filled` is how many of its shares really traded, from 0 to `asked.shares()`.

            For each exchange, remember its last 5 results. When a sixth comes in, forget the oldest. They still count when a new order starts.

            ## How many shares to count on
            This is the change to `route`. For each price an exchange lists, don't count on all the shares it shows. Work out for that price alone:
            - Add up `asked.shares()` over the exchange's remembered results, and add up `filled`.
            - Count on `shown * filled / asked` shares, rounded down, where `shown` is the shares listed at that price.
            - But always count on at least `shown / 10`, rounded down. That gives a bad exchange a chance to improve.
            - An exchange with no results yet is trusted: count on all the shares shown.
            - If that comes to 0 shares, skip that price. The exchange's next prices may still be useful.

            Everything else about choosing prices stays as it was: real prices, ties, the limit, and joining equal prices into one slice.

            ## Example
            These calls happen one after another on the same `Router`. The trading day opens with them. `books` never changes here:

            %s

            %s

            ## You can rely on
            - `asked.shares()` is always at least 1.
            - Some orders are for hundreds of thousands of shares. Two such numbers multiplied don't fit in an `int`.
            - There are about 40 orders, and each book has only a few prices, so speed doesn't matter here.
            """.formatted(String.join("\n", BOOKS.stream().map(Venues::bullet).toList()), example(EXAMPLE));
    }

    @Override public List<String> hints() {
        return List.of(
            "Write `private int expected(String venue, int shown)`, which returns how many shares to count on, and use it in the one place where `route` reads `level.shares()`.",
            "Remember results in `Map<String, Deque<Result>>`, with `private record Result(int asked, int filled) {}`. `results.computeIfAbsent(venue, k -> new ArrayDeque<>())` gives you an exchange's queue and creates it the first time. Use `addLast`, and then `removeFirst` if there are more than 5.",
            "Multiply before you divide, or `filled / asked` becomes 0. Add up `asked` and `filled` in `long` variables, so that `shown * filled` is a `long` too. Then `(int) Math.max(shown * filled / asked, shown / 10)`.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("d = defaultdict(deque)", "Deque<Result> q = map.computeIfAbsent(key, k -> new ArrayDeque<>());"),
            row("deque(maxlen=5)", "q.addLast(x); if (q.size() > 5) q.removeFirst();"),
            row("a * b // c", "(int) ((long) a * b / c)"),
            row("sum(r.asked for r in results)", "long sum = 0; for (Result r : results) sum += r.asked();"),
            row("max(a, b)", "Math.max(a, b)"));
    }

    @Override public Map<String, List<Add>> adds() {
        return Map.of("Router", List.of(
            new Add("result", """
                /**
                 * What happened to a slice we returned: filled of its asked.shares() shares traded.
                 * The last 5 results of each exchange decide how many of its shares to count on.
                 */
                public void result(Slice asked, int filled) {
                }
                """)));
    }

    @Override public List<exchange.core.Cases.Case> cases() { return RouterTests.results(); }

    @Override public void play(Day day) {
        Session s = new Session(day, false);
        for (Step step : EXAMPLE) s.play(step);
        s.finish();
        trust(s);
    }

    /** Many orders, with exchanges that keep their word to different degrees. */
    private static void trust(Session s) {
        Day day = s.day;
        day.chart("Shares found where you sent them", Day.Unit.PERCENT, "with a memory", "without one");
        double[] sum = new double[4]; // for each router: the sum of each order's percentage, and the number of orders
        double[] honest = {0.97, 0.35, 0.8, 0.95};
        for (int i = 0; i < 36; i++) {
            boolean fund = i % 15 == 9 || i % 15 == 10; // twice in a row, so big results meet big books
            if (i == 11) honest[3] = 0; // Union stops keeping its word completely, then recovers
            if (i == 22) { honest[3] = 1; honest[1] = 0.9; }
            s.mid += day.random.nextGaussian() * 3;
            int mid = (int) s.mid;
            Side side = day.random.nextBoolean() ? Side.BUY : Side.SELL;
            int away = day.random.nextInt(3, 11);
            List<VenueBook> books = fund ? big(day, mid) : Venues.books(day.random, mid, FEES, false);
            int shares = fund ? 100_000 * day.random.nextInt(2, 6) : 10 * day.random.nextInt(20, 100);
            int limit = mid + (side == Side.BUY ? away : -away);
            List<Slice> right = s.route(side, shares, limit, books);
            // What is really there: the same for every router, whatever it asks for.
            double[] luck = new double[Venues.NAMES.length];
            for (int v = 0; v < luck.length; v++) luck[v] = honest[v] == 0 || honest[v] == 1 ? honest[v] : Math.clamp(honest[v] + day.random.nextGaussian() * 0.08, 0, 1);
            long sent = Venues.total(right), plainSent = 0, plainGot = 0;
            for (Slice x : right) s.result(x, found(x, side, books, luck));
            for (Slice x : new Venues.Reference().route(side, shares, limit, books)) {
                plainSent += x.shares();
                plainGot += found(x, side, books, luck);
            }
            average(day, "with a memory", sum, 0, sent, s.filled);
            average(day, "without one", sum, 2, plainSent, plainGot);
        }
    }

    /** A big fund is trading, so every number is a thousand times bigger. */
    private static List<VenueBook> big(Day day, int mid) {
        List<VenueBook> out = new ArrayList<>();
        for (VenueBook b : Venues.books(day.random, mid, FEES, false)) out.add(new VenueBook(b.venue(), b.fee(), times1000(b.bids()), times1000(b.asks())));
        return out;
    }
    private static List<PriceLevel> times1000(List<PriceLevel> in) { return in.stream().map(l -> new PriceLevel(l.price(), l.shares() * 1000)).toList(); }

    /** The average over all orders so far, so one huge order doesn't drown the rest. */
    private static void average(Day day, String line, double[] sum, int at, long sent, long got) {
        if (sent == 0) return;
        sum[at] += 100.0 * got / sent;
        sum[at + 1]++;
        day.point(line, sum[at] / sum[at + 1]);
    }

    static int found(Slice s, Side side, List<VenueBook> books, double[] luck) {
        for (int v = 0; v < Venues.NAMES.length; v++) {
            if (!s.venue().equals(Venues.NAMES[v])) continue;
            for (VenueBook b : books) if (b.venue().equals(s.venue()))
                for (PriceLevel l : Venues.lines(b, side)) if (l.price() == s.price()) return Math.min(s.shares(), (int) (l.shares() * luck[v]));
        }
        return 0;
    }
}
