package exchange.levels.s1;

import desk.Side;
import exchange.core.Day;
import exchange.core.Level;
import java.util.List;
import java.util.Map;

/** Three new methods, with whatever lists the player already has. Making them fast is the next level. */
public final class NewMethods extends Level {
    @Override public String id() { return "1-3"; }
    @Override public String title() { return "Three new requests"; }
    @Override public String problem() { return "Traders want to buy at any price, change their orders, and see who else is waiting."; }
    @Override public List<String> skills() { return List.of("lists by position", "TreeMap", "merge", "sharing code"); }
    @Override public List<String> files() { return List.of("Exchange"); }

    static final List<Market.Step> EXAMPLE = List.of(
        Market.Step.submit(1, Side.SELL, 2510, 50, "Order 1 waits."),
        Market.Step.submit(2, Side.SELL, 2510, 40, "Order 2 waits behind order 1, at the same price."),
        Market.Step.submit(3, Side.SELL, 2515, 30, "Order 3 waits."),
        Market.Step.depth(Side.SELL, 2, "Orders 1 and 2 add up to 90 at 2510."),
        Market.Step.change(1, 30, "It shrinks from 50 to 30, so it keeps its place in front of order 2."),
        Market.Step.submit(4, Side.BUY, 2510, 20, "Order 1 is still first. It has 10 left."),
        Market.Step.change(1, 80, "It grows from 10 to 80, so it moves behind order 2."),
        Market.Step.submit(5, Side.BUY, 2510, 50, "Order 2 is now first and sells all 40. Order 1 sells 10 and has 70 left."),
        Market.Step.depth(Side.SELL, 5, "Only two prices have anyone waiting."),
        Market.Step.market(6, Side.BUY, 120, "It takes 70 at 2510 and 30 at 2515. No sellers are left, so the other 20 are dropped."),
        Market.Step.bid("Order 6 didn't stay to wait."),
        Market.Step.change(6, 10, "Order 6 isn't waiting."),
        Market.Step.depth(Side.SELL, 3, "Nobody is waiting to sell."));

    @Override public String brief() {
        return """
            Your exchange works, and now its traders want more from it.

            ## What to write
            Three new methods in `Exchange`: `submitMarket`, `change`, and `depth`. Your other methods stay as they are.

            Your lists are fine for this. Speed doesn't count in this level, only the right answers. The next level is about speed.

            ## List<Trade> submitMarket(Order order)
            A market order trades right away at whatever prices are available.
            - It takes the best waiting orders first, by the same rules as `submit`, but no price is too high or too low. Ignore `order.price()`, which is 0.
            - It never waits. If the other side runs out, the shares that are left are dropped.
            - Return the trades in the order they happened, or an empty list.

            ## boolean change(long id, int shares)
            Sets how many shares a waiting order still wants. Its price and id stay the same.
            - If `shares` is less than or equal to what it has left now, it keeps its place in line.
            - If `shares` is more than it has left now, it goes to the back of the line at its price, behind every order already waiting there. Otherwise people could hold a place with a tiny order and grow it later.
            - Return `true` if the order was waiting. Return `false` and change nothing if it wasn't. A change never causes a trade.

            ## List<PriceLevel> depth(Side side, int levels)
            Shows the market how many shares are waiting at each price.
            - Return one `PriceLevel` for each price that has orders waiting on that side, with the shares of all of those orders added together.
            - Best price first: highest first for `Side.BUY`, lowest first for `Side.SELL`.
            - Return at most `levels` of them. If fewer prices have anyone waiting, return those. If none do, return an empty list.

            ## Example
            These calls happen one after another on the same exchange. The trading day opens with the same calls.

            %s

            ## You can rely on
            - Ids are never used twice, by any kind of order, and they go up as orders arrive.
            - `shares` and `levels` are always 1 or more.
            - Limit prices are always above 0.
            """.formatted(Market.example(EXAMPLE)).replace("**", "");
    }

    @Override public List<String> hints() {
        return List.of(
            "Write one method at a time, and press Compile and test after each. `submitMarket` is the closest to what you already have.",
            "`submitMarket` is `submit` without two things: the price check, and adding what's left to a list. If you want to write the loop only once, both can share a private method that takes the worst price it may pay.",
            "`change` needs the order's position in its list. `list.set(i, order.withShares(shares))` keeps the place. To send it to the back, remove it and add it again at the end: your lists are in order of arrival, and a tie goes to the earliest.",
            "Compare `shares` with what the order has left now, not with what it started with. If you replace an order after a partial trade, the order in your list already has the right number.",
            "`depth` adds up shares for each price. That's a map from price to shares: `map.merge(o.price(), o.shares(), Integer::sum)`. A `TreeMap` keeps its keys in order, and `new TreeMap<>(Comparator.reverseOrder())` puts the highest first.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("for i in range(len(a)):", "for (int i = 0; i < a.size(); i++) { ... }"),
            row("a[i] = x", "a.set(i, x)"),
            row("del a[i]", "a.remove(i)  // with an int: the position"),
            row("d[k] = d.get(k, 0) + n", "map.merge(k, n, Integer::sum)"),
            row("sorted(d.items())", "new TreeMap<>()  // always in order of its keys"),
            row("sorted(d.items(), reverse=True)", "new TreeMap<>(Comparator.reverseOrder())"),
            row("for k, v in d.items():", "for (Map.Entry<Integer, Integer> e : map.entrySet()) { e.getKey(); e.getValue(); }"),
            row("float('inf')", "Integer.MAX_VALUE"));
    }

    @Override public Map<String, List<Add>> adds() {
        return Map.of("Exchange", List.of(
            new Add("submitMarket", """
                /** Trades at any price, best first. Shares that find nobody are dropped. */
                public List<Trade> submitMarket(Order order) {
                    return List.of();
                }
                """),
            new Add("change", """
                /** Sets the shares a waiting order still wants. Growing sends it to the back of the line at its price. */
                public boolean change(long id, int shares) {
                    return false;
                }
                """),
            new Add("depth", """
                /** The best prices on one side, best first, with all the shares waiting at each. At most `levels` of them. */
                public List<PriceLevel> depth(Side side, int levels) {
                    return List.of();
                }
                """)));
    }

    @Override public List<exchange.core.Cases.Case> cases() { return MethodTests.third(); }

    @Override public void play(Day day) { new Market.Session(day, 3).play(EXAMPLE, 110); }
}
