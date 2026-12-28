package exchange.levels.s1;

import desk.Order;
import desk.Side;
import exchange.core.Day;
import exchange.core.Day.Tone;
import exchange.core.Level;
import java.util.List;
import java.util.Random;

public final class RealBook extends Level {
    @Override public String id() { return "1-4"; }
    @Override public String title() { return "The real order book"; }
    @Override public String problem() { return "Everyone is using your exchange. The line is 32,000 orders long, and it can't keep up."; }
    @Override public List<String> skills() { return List.of("choosing data structures", "nested classes", "maps and iterators", "Big-O"); }
    @Override public List<String> files() { return List.of("Exchange"); }

    @Override public String brief() {
        return """
            Your exchange gives the right answers. But the longer the line gets, the longer every search through your lists takes. This level is only about speed, and what you build is what a real exchange runs on: an order book.

            ## What to change
            How `Exchange` stores its orders. There are no new methods, and every method must return exactly what it does now.

            Your lists won't be fast enough. Before you write any code, decide what each method needs to find quickly:
            - `submit` and `submitMarket` need the best price on the other side, and the first order in line at that price.
            - `cancel` and `change` need one order, by its id.
            - `depth` needs the next few prices after the best, each with its total number of shares.
            - `bestBid` and `bestAsk` need only the best price.

            Compile and test still checks each method, so you'll see right away if a change breaks something.

            ## How fast
            After a normal day, the game fills your exchange with 1,000 waiting orders, then doubles that up to 32,000. Each time, it measures a mix of `submit`, `cancel`, `change`, and `depth(side, 5)`. With 32,000 orders waiting, one call must take less than 10 µs on average. A µs is a millionth of a second.

            It does this twice:
            - **Many prices:** the orders are spread over about 800 prices.
            - **One price:** all the buyers want the same price, and so do all the sellers.

            ## You can rely on
            - Ids are never used twice, by any kind of order, and they go up as orders arrive.
            - `shares` and `levels` are always 1 or more.
            - Limit prices are always above 0.
            """.replace("**", "");
    }

    @Override public List<String> hints() {
        return List.of(
            "List what has to be quick: the best price on a side, the next few prices after it, the first order in line at a price, the total at a price, and one order by its id. No single collection does all of that.",
            "Your first idea might be a heap of prices and a queue for each price. That finds the best price, but a heap can't list the next prices in order, and taking an order out of the middle of a queue searches it. `One price` puts 16,000 orders in one queue.",
            "Prices in sorted order, with fast adding and removing: `TreeMap<Integer, Level>`, where `Level` is a small class of your own with everything waiting at that price. Use one map for each side, and give the buyers' map `Comparator.reverseOrder()`, so the best price is first on both.",
            "A `Level` needs its orders in line and its total number of shares. Keep the total up to date as things change, so `depth` never adds anything up. A `LinkedHashMap<Long, Order>` keeps the order things were added, and removes by id without searching. Putting a new value for a key that's already there keeps its place.",
            "To find an order by id, keep one more map from id to its `Order`. That tells you its side and price, which lead to its `Level`. When a `Level` becomes empty, remove it from the `TreeMap`, so `firstEntry()` is always a price where someone is waiting.",
            "`submit` and `submitMarket` can share one method that trades and returns what's left: `private int trade(Order order, int limit, List<Trade> trades)`. For a market order, the limit is `Integer.MAX_VALUE` for a BUY and `0` for a SELL.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("heapq.heappush(h, x), heapq.heappop(h), h[0]", "PriorityQueue: q.offer(x), q.poll(), q.peek()"),
            row("deque: append, popleft, d[0]", "ArrayDeque: q.addLast(x), q.pollFirst(), q.peekFirst()"),
            row("SortedDict()", "new TreeMap<>()  // Comparator.reverseOrder() for largest first"),
            row("sd.peekitem(0)", "map.firstEntry()  // null when empty"),
            row("dict that keeps insertion order", "new LinkedHashMap<>()  // a plain HashMap doesn't"),
            row("d.setdefault(k, [])", "map.computeIfAbsent(k, x -> new ArrayList<>())"),
            row("d.pop(k, None)", "map.remove(k)  // null if it wasn't there"),
            row("next(iter(d.values()))", "map.values().iterator().next()"),
            row("for k, v in d.items():", "for (Map.Entry<K, V> e : map.entrySet()) { e.getKey(); e.getValue(); }"),
            row("class Line: inside another class", "private static class Line { ... }"));
    }

    @Override public int limitSeconds() { return 14; }

    @Override public List<exchange.core.Cases.Case> cases() { return MethodTests.third(); }

    @Override public void play(Day day) {
        new Market.Session(day, 3).play(NewMethods.EXAMPLE, 110);
        if (day.seed != 1 || !day.ok()) return; // one speed run is enough, and only for code that works
        Day.Goal fast = day.goal("Under 10 µs a call with 32,000 orders waiting");
        day.unwatch("Exchange");
        day.chart("Time for one call", Day.Unit.NANOS, "many prices", "one price");
        double worst = 0;
        for (int prices : new int[] {400, 1}) worst = Math.max(worst, rush(day, prices, fast));
        day.score("Time per call", worst, Day.Unit.NANOS, true, 10_000, 2000, 800);
    }

    private static double rush(Day day, int prices, Day.Goal fast) {
        double last = 0;
        for (int waiting = 1000; waiting <= 32_000; waiting *= 2) {
            day.event(String.format("%,d orders waiting, %s", waiting, prices == 1 ? "one price on each side" : "over 800 prices"));
            int n = waiting;
            last = day.nanosPerOp(CALLS, 9, () -> load(day, n, prices));
            day.point(prices == 1 ? "one price" : "many prices", last);
            day.led(last > 10_000 ? Tone.BAD : Tone.DEAL, String.format("%.1f US", last / 1000), String.format("%,d", waiting));
            day.line(last > 10_000 ? Tone.BAD : Tone.FACT, String.format("One call takes %.2f µs, so you could handle %,.0f a second", last / 1000, 1e9 / last));
            if (last > 200_000) { day.line(Tone.DIM, "Too slow to try a longer line"); break; }
        }
        fast.expect(last <= 10_000, String.format("With %s, one call took %.1f µs", prices == 1 ? "everyone at one price" : "many prices", last / 1000));
        return last;
    }

    private static final int CALLS = 600;

    /** A long line on both sides, then a mix of calls that keeps it about the same length. */
    private static Runnable load(Day day, int waiting, int prices) {
        Market.Calls x = day.call(Market.Calls.class, day.createNamed("rush", "Exchange"));
        day.unwatch("rush");
        Random r = new Random(waiting);
        long id = 1;
        for (int i = 0; i < waiting; i++, id++) {
            Side s = i % 2 == 0 ? Side.BUY : Side.SELL;
            x.submit(new Order(id, "Mara", "ACME", s, s == Side.BUY ? 2400 - r.nextInt(prices) : 2600 + r.nextInt(prices), 100));
        }
        Order[] in = new Order[CALLS];
        long[] old = new long[CALLS];
        for (int i = 0; i < CALLS; i++, id++) {
            Side s = i / 6 % 2 == 0 ? Side.BUY : Side.SELL;
            boolean trades = i % 6 == 1;
            in[i] = new Order(id, "Theo", "ACME", s, s == Side.BUY ? trades ? 3100 : 2400 - r.nextInt(prices) : trades ? 1900 : 2600 + r.nextInt(prices), 100);
            old[i] = 1 + r.nextInt(waiting);
        }
        return () -> {
            for (int i = 0; i < CALLS; i++) {
                switch (i % 6) {
                    case 0, 1 -> x.submit(in[i]);
                    case 2, 3 -> x.cancel(old[i]);
                    case 4 -> x.change(old[i], 60);
                    default -> x.depth(in[i].side(), 5);
                }
            }
        };
    }
}
