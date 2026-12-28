package exchange.levels.jobs;

import desk.Order;
import desk.Side;
import exchange.core.Day;
import exchange.core.Day.Tone;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

final class MostTraded extends Job {
    MostTraded() { super(1, "The front page", "TopStocks"); }
    @Override public String problem() { return "A newspaper prints the most traded stocks every evening, and counts them by hand."; }
    @Override public List<String> skills() { return List.of("map", "sorting", "Comparator"); }

    private record Evening(List<Order> orders, int count, String why) {}

    private static Order order(long id, String stock, Side side, int shares) { return new Order(id, NAMES[(int) id % NAMES.length], stock, side, 2500, shares); }

    private static final List<Order> FOUR = List.of(order(1, "PINE", Side.BUY, 500), order(2, "ACME", Side.SELL, 300), order(3, "NOVA", Side.SELL, 500), order(4, "ACME", Side.BUY, 400));
    private static final List<Evening> EXAMPLES = List.of(
        new Evening(FOUR, 2, "ACME has 300 + 400 = 700. NOVA and PINE both have 500, and NOVA comes first in the alphabet."),
        new Evening(FOUR, 5, "There are only three stocks, so all three are returned."),
        new Evening(List.of(), 3, "Nothing traded."));

    private static List<Shown> shown() {
        return EXAMPLES.stream().map(e -> new Shown("top([" + String.join(", ", e.orders.stream().map(o -> o.stock() + " " + o.shares()).toList()) + "], " + e.count + ")", right(totals(e.orders), e.count), e.why)).toList();
    }

    private static Map<String, Integer> totals(List<Order> orders) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (Order o : orders) out.merge(o.stock(), o.shares(), Integer::sum);
        return out;
    }

    private static List<String> right(Map<String, Integer> totals, int count) {
        return totals.keySet().stream().sorted((a, b) -> totals.get(a).equals(totals.get(b)) ? a.compareTo(b) : totals.get(b) - totals.get(a)).limit(count).toList();
    }

    @Override public String brief() {
        return """
            June runs the markets page of a newspaper. Every evening it lists the stocks that traded the most that day. Work out that list from the day's orders.

            ## What to write
            Finish `top(orders, count)` in the class `TopStocks`. It's called once for each evening, with that day's orders. Nothing carries over from one evening to the next, so the class doesn't have to remember anything.

            ## The rules
            1. For each stock, add up `order.shares()` over all of its orders. BUY and SELL orders both count, and the price doesn't matter.
            2. Sort the stocks by their total, biggest first.
            3. If two stocks have the same total, the name that comes first in the alphabet goes first.
            4. Keep only the first `count` stocks. If there are fewer than `count`, keep them all.

            ## What to return
            A list of stock names, in that order. If `orders` is empty, return an empty list.

            ## Example
            Each call stands alone. These are also the first evenings in the log. Orders are shortened to their stock and shares.

            %s

            ## You can rely on
            - `count` is at least 1.
            - Every order has at least 100 shares, and no total is too big for an `int`.
            - Stock names are all in capital letters, so comparing them as strings is alphabetical.
            - There are fewer than 400 orders in a day. Speed doesn't matter.
            """.formatted(example(shown()));
    }

    @Override public List<String> hints() {
        return List.of(
            "Do it in two separate steps: first add up the shares for each stock, and only then sort.",
            "To add up, keep a `Map<String, Integer> totals` from stock to shares. `totals.merge(order.stock(), order.shares(), Integer::sum)` adds to an entry, or creates it if it isn't there.",
            "A map can't be sorted by its values. Make a list of the names with `new ArrayList<>(totals.keySet())`, then sort that list with a comparator that looks up each total.",
            "`names.sort(Comparator.comparing((String s) -> totals.get(s)).reversed().thenComparing(Comparator.naturalOrder()));` puts big totals first, then goes by name. `reversed()` flips everything before it, so it has to come before the names.",
            "For the first few: `names.subList(0, Math.min(count, names.size()))`. Without `Math.min`, it crashes when there are fewer stocks than `count`.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("Counter()", "Map<String, Integer> totals = new HashMap<>();"),
            row("totals[s] += n", "totals.merge(s, n, Integer::sum);"),
            row("sorted(d, key=lambda s: (-d[s], s))", "names.sort(Comparator.comparing((String s) -> -d.get(s)).thenComparing(s -> s));"),
            row("names[:k]", "names.subList(0, Math.min(k, names.size()))"));
    }

    @Override String code() {
        return """
            import desk.*;
            import java.util.*;

            public class TopStocks {

                /** The count stocks with the most shares, biggest total first. Equal totals go by name. */
                public List<String> top(List<Order> orders, int count) {
                    return List.of();
                }
            }
            """;
    }

    interface Calls { List<String> top(List<Order> orders, int count); }

    @Override public List<exchange.core.Cases.Case> cases() { return JobTests.topStocks(); }

    @Override public void play(Day day) {
        Calls you = start(day, Calls.class);
        Day.Goal right = day.goal("The right stocks, in the right order");
        for (int i = 0; i < 43; i++) {
            Evening known = i < EXAMPLES.size() ? EXAMPLES.get(i) : null;
            int k = i - EXAMPLES.size(), size = k < 3 ? k + 2 : k < 12 ? 4 + k : 10 * k;
            int count = known != null ? known.count : 1 + day.random.nextInt(k < 12 ? 3 : 6), stocks = Math.min(STOCKS.length, 2 + Math.max(0, k) / 2);
            List<Order> orders = new ArrayList<>(known != null ? known.orders : List.of());
            // Few different sizes, so equal totals happen often.
            if (known == null) for (int n = 1; n <= size; n++)
                orders.add(order(n, STOCKS[day.random.nextInt(stocks)], day.random.nextBoolean() ? Side.BUY : Side.SELL, 100 * day.random.nextInt(1, 6)));
            Map<String, Integer> totals = totals(orders);
            day.event("Evening " + (i + 1) + ": the top " + count + " from " + (orders.isEmpty() ? "no orders" : count(orders.size(), "order")));
            day.led(Tone.PLAIN, "TOP " + count, orders.size() + " ORDERS");
            if (!orders.isEmpty() && orders.size() <= 12) day.line(Tone.DIM, String.join(", ", orders.stream().map(o -> o.stock() + " " + o.shares()).toList()));
            List<String> want = right(totals, count);
            day.table("Totals that evening", List.of("Stock", "Shares"), totals.keySet().stream().sorted((a, b) -> totals.get(b) - totals.get(a)).map(x -> List.of(x, "" + totals.get(x))).toList());
            List<String> got = you.top(new ArrayList<>(orders), count);
            if (!answer(day, right, want.equals(got), list(got), list(want))) return;
        }
    }
}
