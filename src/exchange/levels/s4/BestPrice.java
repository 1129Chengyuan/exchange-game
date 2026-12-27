package exchange.levels.s4;

import desk.PriceLevel;
import desk.Side;
import desk.Slice;
import desk.VenueBook;
import exchange.core.Day;
import exchange.core.Day.Tone;
import exchange.core.Level;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

public final class BestPrice extends Level {
    @Override public String id() { return "4-1"; }
    @Override public String title() { return "The best price after fees"; }
    @Override public String problem() { return "You buy at one exchange while another sells the same stock for less."; }
    @Override public List<String> skills() { return List.of("choosing data structures", "Comparator", "nested classes", "integer units"); }
    @Override public List<String> files() { return List.of("Router"); }
    @Override public int limitSeconds() { return 14; }

    private record Call(Side side, int shares, int limit, String note) {}

    private static final List<VenueBook> BOOKS = List.of(
        new VenueBook("North", 11, List.of(new PriceLevel(2484, 150)), List.of(new PriceLevel(2486, 150), new PriceLevel(2489, 200))),
        new VenueBook("Harbor", 1, List.of(new PriceLevel(2485, 150)), List.of(new PriceLevel(2487, 150), new PriceLevel(2489, 200))),
        new VenueBook("Union", -4, List.of(new PriceLevel(2484, 100)), List.of(new PriceLevel(2487, 100))));

    private static final List<Call> EXAMPLE = List.of(
        new Call(Side.BUY, 100, 2490, "Real prices, in tenths of a cent: North 2486 costs 24871, Harbor 2487 costs 24871, Union 2487 costs 24866. Union is lowest."),
        new Call(Side.BUY, 450, 2490, "After Union, North and Harbor both cost 24871. North comes first in books. The last 50 cost 24891 at Harbor and 24901 at North, though both list 2489."),
        new Call(Side.BUY, 450, 2486, "Union has the best real price, but it lists 2487, which is above the limit. So does Harbor. North lists 2486, which equals the limit. The other 300 shares get no slice."),
        new Call(Side.SELL, 200, 2480, "Selling brings in 24849 at Harbor, 24844 at Union, and 24829 at North. The highest goes first."),
        new Call(Side.SELL, 100, 2486, "Every bid is below 2486, so there's nothing to take."));

    @Override public String brief() {
        StringBuilder example = new StringBuilder("```example");
        for (Call c : EXAMPLE) example.append("\n").append(Venues.routeCall(c.side, c.shares, c.limit)).append("\n=> ")
            .append(new Venues.Reference().route(c.side, c.shares, c.limit, BOOKS)).append("\n").append(c.note).append("\n");
        return """
            ACME trades on several exchanges at once, and each has its own prices and its own fee. Split an order between them so that every share gets the best price.

            ## What to write
            Finish the class `Router`. The market calls `route(side, shares, limit, books)` once for each order. Every call stands alone, so your class doesn't have to remember anything between calls.
            - `side` says whether you're buying or selling, and `shares` is how many shares.
            - `limit` is the worst price the client accepts, in cents.
            - `books` has one `VenueBook` for each exchange. To buy, use its `asks`. To sell, use its `bids`. Both list the best price first.

            Return a list of `Slice` objects. Each one says how many shares to send to one exchange at one price.

            ## The real price
            Exchanges charge `book.fee()` for every share. It's in tenths of a cent, while prices are in whole cents. Some exchanges pay you instead, and then the fee is negative. Compare exchanges by the real price, in tenths of a cent:
            - Buying, a share costs `price * 10 + fee`. Lower is better.
            - Selling, a share brings in `price * 10 - fee`. Higher is better.

            ## When side is BUY
            1. Among all the `asks` you haven't used up, ignore those with a price greater than `limit`. The limit is about the listed price, without the fee.
            2. Of the rest, take the one with the lowest real price. On equal real prices, take the exchange that comes earlier in `books`.
            3. Take as many shares as it has, or as many as you still need if that's fewer.
            4. Repeat until you have all the shares, or no price is left. If you run out, return what you have.

            ## When side is SELL
            1. Among all the `bids` you haven't used up, ignore those with a price less than `limit`.
            2. Of the rest, take the one with the highest real price. On equal real prices, take the exchange that comes earlier in `books`.
            3. Take as many shares as it has, or as many as you still need if that's fewer.
            4. Repeat until you have sold all the shares, or no price is left. If you run out, return what you have.

            ## What to return
            - The slices in the order you took them. If there's nothing to take, return an empty list.
            - A slice's `price` is the listed price in whole cents, without the fee.
            - An exchange may list the same price twice in a row. Join those shares into one slice.
            - Leave out slices of 0 shares.

            ## Example
            All five calls get the same `books`, in this order. The trading day opens with them.

            %s

            %s

            ## How fast
            At the end come 20 exchanges with 4,000 prices each, and orders that need only about ten of those prices. One call must take less than 100 µs on average. A µs is a millionth of a second. Looking at all 80,000 prices takes far longer than that.

            ## You can rely on
            - `shares` is at least 1, and every listed price has at least 1 share.
            - `books` can be empty, and so can one side of a book.
            - Exchange names are never repeated in `books`.
            """.formatted(String.join("\n", BOOKS.stream().map(Venues::bullet).toList()), example.append("```"));
    }

    @Override public List<String> hints() {
        return List.of(
            "Each book is already sorted, and the fee moves all of its prices by the same amount. So only the first unused price of each exchange can be the best one. You never need to look deeper than that.",
            "This is a merge of sorted lists, like `heapq.merge`. Keep one entry per exchange in a `PriorityQueue`: where you are in its book. Take the best entry out, use its price, move it to the next price, and put it back unless its book has ended.",
            "Write a small class inside `Router` for an entry: `private static class Cursor`, with the exchange's name, its fee, its place in `books`, its list of prices, and the index you've reached.",
            "Give the entry a method `int cost()` that returns `price * 10 + fee` when buying and `-(price * 10 - fee)` when selling. Now lower is always better, and one comparator does both: `Comparator.comparingInt(Cursor::cost).thenComparingInt(c -> c.place)`.",
            "If the entry you took out is past the limit, don't stop. Leave that exchange out for good, since its later prices are even worse, and carry on with the others. A worse real price can still have a listed price within the limit.",
            "Never change an entry while it's in the queue, because the queue won't notice. Use `poll()`, change it, then `offer()`. To join slices, compare with `slices.getLast()`, and replace it with a bigger one using `slices.set(slices.size() - 1, ...)`.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("heapq.heappush(h, (cost, i, c))", "queue.offer(cursor);  // with a comparator"),
            row("heapq.heappop(h)", "queue.poll()  // null when empty"),
            row("for i, b in enumerate(books):", "for (int i = 0; i < books.size(); i++) { VenueBook b = books.get(i); ... }"),
            row("slices[-1]", "slices.getLast()  // throws when empty"),
            row("a == b", "a.equals(b)  // for strings"),
            row("key=lambda c: (c.cost(), c.place)", "Comparator.comparingInt(Cursor::cost).thenComparingInt(c -> c.place)"));
    }

    @Override public Map<String, String> starter() {
        return Map.of("Router", """
            import desk.*;
            import java.util.*;

            /** Splits an order between exchanges, so that each share gets the best price after fees. */
            public class Router {

                /**
                 * Called once for every order. Takes the best real price first, never past the limit.
                 * Returns one slice for each exchange and price, in the order they were taken,
                 * or an empty list if there's nothing to take.
                 */
                public List<Slice> route(Side side, int shares, int limit, List<VenueBook> books) {
                    return List.of();
                }
            }
            """);
    }

    private static final int[] FEES = {10, 3, 0, -4};

    @Override public void play(Day day) {
        Venues.Calls you = day.call(Venues.Calls.class, day.create("Router"));
        Day.Goal best = day.goal("Every share goes to the best real price");
        Day.Goal safe = day.goal("Never too many shares, never past the limit");
        day.chart("Saved so far against using one exchange", Day.Unit.MONEY, "your router");
        double[] saved = new double[1];
        for (Call c : EXAMPLE) send(day, you, c.side, c.shares, c.limit, BOOKS, saved, best, safe);
        send(day, you, Side.BUY, 200, 2485, List.of(), saved, best, safe);
        send(day, you, Side.SELL, 100, 2480, List.of(new VenueBook("North", 11, List.of(), List.of(new PriceLevel(2486, 150))), BOOKS.get(1)), saved, best, safe);
        double mid = 2490;
        for (int i = 0; i < 60; i++) {
            mid += day.random.nextGaussian() * 3;
            Side side = day.random.nextBoolean() ? Side.BUY : Side.SELL;
            int away = day.random.nextInt(0, 10);
            send(day, you, side, 10 * day.random.nextInt(1, 140), (int) mid + (side == Side.BUY ? away : -away),
                Venues.books(day.random, (int) mid, FEES, true), saved, best, safe);
        }
        if (day.seed == 1 && day.ok()) rush(day);
    }

    /** saved[0] is in cents. */
    private static void send(Day day, Venues.Calls you, Side side, int shares, int limit, List<VenueBook> books, double[] saved, Day.Goal best, Day.Goal safe) {
        day.event(Venues.wants(side, shares, limit) + (books.isEmpty() ? ", with every exchange closed" : ""));
        Venues.Reference ref = new Venues.Reference();
        Venues.table(day, side, books, ref, true, false);
        List<Slice> yours = you.route(side, shares, limit, books), right = ref.route(side, shares, limit, books);
        if (Venues.compare(day, yours, right, side, shares, limit, best, safe)) {
            List<Slice> one = Venues.oneExchange(side, shares, limit, books);
            if (one != null) {
                double by = (Venues.cost(side, one, books) - Venues.cost(side, yours, books)) / 10.0;
                saved[0] += by;
                String name = one.getFirst().venue();
                day.line(Tone.FACT, by == 0 ? "Sending it all to " + name + (side == Side.BUY ? " costs the same" : " brings in the same") : (side == Side.BUY ? "That saves " : "That earns ") + Day.money(by) + (side == Side.BUY ? " compared with " : " more than ") + "sending it all to " + name);
            }
        }
        day.point("your router", saved[0]);
    }

    private static final int OPS = 50, LIMIT = 100_000;

    static void rush(Day day) {
        Day.Goal fast = day.goal("Routes an order across 80,000 prices in under 100 µs");
        day.chart("Time to route one order", Day.Unit.NANOS, "your router");
        day.unwatch("Router");
        double last = 0;
        for (int deep = 125; deep <= 4000; deep *= 2) {
            day.event(String.format("20 exchanges with %,d prices each", deep));
            List<VenueBook> books = deep(deep);
            last = day.nanosPerOp(OPS, 9, () -> {
                Venues.Calls x = day.call(Venues.Calls.class, day.createNamed("rush", "Router"));
                day.unwatch("rush");
                return () -> { for (int i = 0; i < OPS; i++) x.route(i % 2 == 0 ? Side.BUY : Side.SELL, 2000, i % 2 == 0 ? 9000 : 1, books); };
            });
            day.point("your router", last);
            day.led(last > LIMIT ? Tone.BAD : Tone.DEAL, String.format("%.0f US", last / 1000), String.format("%,d", deep * 20));
            day.line(last > LIMIT ? Tone.BAD : Tone.FACT, String.format("One order takes %.1f µs", last / 1000));
            if (last > 3_000_000) { day.line(Tone.DIM, "Too slow to try more prices"); break; }
        }
        fast.expect(last <= LIMIT, String.format("One order took %.0f µs", last / 1000));
        day.score("Time per order", last, Day.Unit.NANOS, true, LIMIT, 25_000, 8_000);
    }

    /** Books with thousands of prices, of which an order for 2,000 shares needs about ten. */
    private static List<VenueBook> deep(int levels) {
        Random r = new Random(levels);
        List<VenueBook> out = new ArrayList<>();
        for (int v = 0; v < 20; v++) {
            List<PriceLevel> bids = new ArrayList<>(), asks = new ArrayList<>();
            int off = r.nextInt(5);
            for (int i = 0; i < levels; i++) {
                bids.add(new PriceLevel(4999 - off - i, 10 * r.nextInt(10, 31)));
                asks.add(new PriceLevel(5001 + off + i, 10 * r.nextInt(10, 31)));
            }
            out.add(new VenueBook("Exchange " + (v + 1), v % 5, bids, asks));
        }
        return out;
    }
}
