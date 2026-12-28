package exchange.levels.s4;

import exchange.core.Day;
import exchange.core.Level;
import java.util.List;

/** The class from the level before, with nothing new except that it has to be fast. */
public final class FastRouter extends Level {
    @Override public String id() { return "4-2"; }
    @Override public String title() { return "Eighty thousand prices"; }
    @Override public String problem() { return "Twenty exchanges list 80,000 prices, and your router looks at every one of them for a small order."; }
    @Override public List<String> skills() { return List.of("PriorityQueue", "merging sorted lists", "nested classes", "Big-O"); }
    @Override public List<String> files() { return List.of("Router"); }
    @Override public int limitSeconds() { return 14; }

    @Override public String brief() {
        return """
            Your router finds the best price, but it looks at every price of every exchange first. This level is only about speed.

            ## What to change
            How `route` finds the next best price. It must return exactly what it does now, in the same order.

            An order usually needs only a few prices. Each side of a book is already sorted, best price first. Use that, so you never look at a price you don't need.

            ## How fast
            At the end come 20 exchanges with 4,000 prices each, and orders that need only about ten of those prices. One call must take less than 100 µs on average. A µs is a millionth of a second. Looking at all 80,000 prices takes far longer than that.

            ## You can rely on
            - `shares` is at least 1, and every listed price has at least 1 share.
            - `books` can be empty, and so can one side of a book.
            - Exchange names are never repeated in `books`.
            """;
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

    @Override public List<exchange.core.Cases.Case> cases() { return RouterTests.prices(); }

    @Override public void play(Day day) {
        BestPrice.market(day);
        if (day.seed == 1 && day.ok()) BestPrice.rush(day);
    }
}
