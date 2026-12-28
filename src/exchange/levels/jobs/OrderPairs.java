package exchange.levels.jobs;

import desk.Order;
import desk.Side;
import exchange.core.Day;
import exchange.core.Day.Tone;
import java.util.ArrayList;
import java.util.List;

final class OrderPairs extends Job {
    OrderPairs() { super(3, "Two that fit", "PairFinder"); }
    @Override public String problem() { return "A customer wants exactly 1,700 shares, and only from two sellers."; }
    @Override public List<String> skills() { return List.of("hash map", "Big-O"); }

    private record Request(int[] sizes, int shares, String why) {}

    private static final List<Request> EXAMPLES = List.of(
        new Request(new int[] {500, 900, 1200, 500, 800}, 1700, "500 + 1200 = 1700, and order 3 completes that pair. Orders 2 and 5 fit too, and so do 3 and 4, but those are completed later."),
        new Request(new int[] {600, 200, 600, 400}, 1000, "Order 4 fits with orders 1 and 3. Order 1 is earlier."),
        new Request(new int[] {500, 300}, 1000, "Order 1 can't be used twice."),
        new Request(new int[] {500, 300, 500}, 1000, "Two different orders of the same size are fine."));

    private static List<Order> orders(int[] sizes) {
        List<Order> out = new ArrayList<>();
        for (int s : sizes) out.add(sell(out.size() + 1, s));
        return out;
    }

    private static List<Shown> shown() {
        return EXAMPLES.stream().map(r -> new Shown("find([" + String.join(", ", orders(r.sizes).stream().map(o -> "#" + o.id() + " " + o.shares()).toList()) + "], " + r.shares + ")", right(orders(r.sizes), r.shares), r.why)).toList();
    }

    private static List<Long> right(List<Order> orders, int shares) {
        for (int b = 0; b < orders.size(); b++) for (int a = 0; a < b; a++)
            if (orders.get(a).shares() + orders.get(b).shares() == shares) return List.of(orders.get(a).id(), orders.get(b).id());
        return List.of();
    }

    @Override public String brief() {
        return """
            Noor's customers often want an exact number of shares, bought from exactly two sellers. Find two sell orders whose sizes add up to that number.

            ## What to write
            Finish `find(orders, shares)` in the class `PairFinder`. `orders` is the list of sell orders to choose from, and `shares` is the number the customer wants. Each call stands alone.

            ## The rules
            Look for two different orders in the list where `a.shares() + b.shares()` is exactly `shares`. Several pairs may fit, so which one you return matters:
            1. Go through the list from the start. Stop at the first order that fits together with an order before it.
            2. If it fits with several orders before it, use the one that's earliest in the list.

            An order can't be paired with itself. Two different orders of the same size can be a pair. Only sizes matter, so ignore the price.

            ## What to return
            A list with the two values of `order.id()`: first the order that's earlier in the list, then the later one. If no pair fits, return an empty list.

            ## Example
            Each call stands alone. These are also the first requests in the log. Orders are shortened to their id and shares.

            %s

            ## You can rely on
            - `orders` has at least 1 order. Each has at least 1 share, and no two sizes add up to more than an `int` can hold.
            - Ids are different from each other.
            - With 200,000 orders, it must take less than 2 seconds. Comparing every order with every other would be 20 billion comparisons, which is far too slow.
            """.formatted(example(shown()));
    }

    @Override public List<String> hints() {
        return List.of(
            "For each order, you know exactly which size would complete a pair: `shares - order.shares()`. The only question is whether an earlier order has that size.",
            "Looking back through the list for it is what makes it slow. What could tell you at once whether you've seen a size, and which order it was?",
            "Keep a `Map<Integer, Long>` from size to the id of the first order with that size. For each order, look up the missing size first and add the order afterwards. That way it can't pair with itself.",
            "`map.get(size)` gives null if the size isn't there, so put it in a `Long`, not a `long`. `map.putIfAbsent(order.shares(), order.id())` keeps the earliest order of each size.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("seen.setdefault(size, id)", "seen.putIfAbsent(size, id);"),
            row("if size in seen:", "if (seen.containsKey(size)) { ... }"),
            row("return [a, b]", "return List.of(a, b);"));
    }

    @Override String code() {
        return """
            import desk.*;
            import java.util.*;

            public class PairFinder {

                /**
                 * Ids of two orders whose shares add up to exactly shares, the earlier one first. Of all pairs,
                 * the one completed first, with its earliest partner. An empty list if there is no pair.
                 */
                public List<Long> find(List<Order> orders, int shares) {
                    return List.of();
                }
            }
            """;
    }

    interface Calls { List<Long> find(List<Order> orders, int shares); }

    private static Order sell(int id, int shares) { return new Order(id, NAMES[id % NAMES.length], "ACME", Side.SELL, 2500, shares); }

    @Override public List<exchange.core.Cases.Case> cases() { return JobTests.pairFinder(); }

    @Override public void play(Day day) {
        Calls you = start(day, Calls.class);
        Day.Goal right = day.goal("Every pair is the right one");
        for (int i = 0; i < 53; i++) {
            Request known = i < EXAMPLES.size() ? EXAMPLES.get(i) : null;
            int n = i < 7 ? i - 3 : 3 + i / 3;
            List<Order> orders = new ArrayList<>();
            if (known != null) orders = orders(known.sizes);
            else for (int k = 0; k < n; k++) orders.add(sell(k + 1, 100 * day.random.nextInt(1, i < 18 ? 8 : 40)));
            int shares = known != null ? known.shares : 100 * day.random.nextInt(2, i < 18 ? 14 : 78);
            // Twice the size of one order tempts code into using that order two times.
            if (known == null && i % 7 == 5) shares = 2 * orders.get(day.random.nextInt(n)).shares();
            List<Long> want = right(orders, shares);
            day.event(String.format("Noor needs exactly %,d shares", shares));
            day.led(want.isEmpty() ? Tone.DIM : Tone.BUY, "NEED", "" + shares);
            day.line(Tone.DIM, "Orders: " + String.join(", ", orders.stream().map(o -> "#" + o.id() + " for " + o.shares()).toList()));
            List<Long> got = you.find(new ArrayList<>(orders), shares);
            if (!answer(day, right, want.equals(got), list(got), list(want))) return;
        }
        if (day.seed != 1) return;
        Day.Goal fast = day.goal("Finds a pair among 200,000 orders in under 2 seconds");
        List<Order> many = new ArrayList<>();
        // Even sizes and an odd total: only the last order, the one odd size, completes a pair.
        for (int k = 0; k < 199_999; k++) many.add(sell(k + 1, 2 * (1 + day.random.nextInt(400_000))));
        many.add(sell(200_000, 1_000_001 - many.get(150_000).shares()));
        int partner = many.get(150_000).shares(), at = 0;
        while (many.get(at).shares() != partner) at++;
        List<Long> want = List.of(at + 1L, 200_000L);
        List<Long> got = big(day, fast, 2, "Noor needs 1,000,001 shares, and has 200,000 orders to choose from", () -> you.find(many, 1_000_001));
        if (!fast.failed()) answer(day, right, want.equals(got), list(got), list(want));
    }
}
