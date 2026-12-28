package exchange.levels.s1;

import desk.Side;
import exchange.core.Day;
import exchange.core.Level;
import java.util.List;
import java.util.Map;

public final class PartialFills extends Level {
    @Override public String id() { return "1-2"; }
    @Override public String title() { return "Part of an order"; }
    @Override public String problem() { return "A buyer wants 100 shares, the seller has 40, and someone else has changed their mind."; }
    @Override public List<String> skills() { return List.of("while loops", "immutable records", "removeIf", "lambdas"); }
    @Override public List<String> files() { return List.of("Exchange"); }

    private static final List<Market.Step> EXAMPLE = List.of(
        Market.Step.submit(1, Side.SELL, 2505, 40, "Nobody is waiting to buy. Order 1 waits."),
        Market.Step.submit(2, Side.SELL, 2505, 50, "Order 2 waits."),
        Market.Step.submit(3, Side.SELL, 2510, 30, "Order 3 waits."),
        Market.Step.submit(4, Side.BUY, 2507, 60, "Order 1 is cheapest and earliest, so it sells all 40 and leaves. 20 are still needed, and order 2 sells those. It keeps waiting, in the same place, with 30."),
        Market.Step.submit(5, Side.BUY, 2506, 100, "Order 2 sells its last 30. The next price is 2510, which is above 2506, so the other 70 shares wait."),
        Market.Step.bid("Order 5 is the only BUY waiting."),
        Market.Step.ask("Order 3 is the only SELL waiting."),
        Market.Step.submit(6, Side.SELL, 2500, 20, "Order 5 is waiting at 2506, so they trade at 2506. Order 5 keeps waiting with 50."),
        Market.Step.cancel(5, "Order 5 still had 50 shares waiting. Those are gone now. What already traded stays traded."),
        Market.Step.cancel(5, "It was already cancelled."),
        Market.Step.cancel(1, "Order 1 traded in full, so it isn't waiting."),
        Market.Step.cancel(99, "There was never an order 99."),
        Market.Step.bid("No BUY is waiting."));

    @Override public String brief() {
        return """
            Orders now come in different sizes, so one order can trade with several others. Traders can also cancel.

            ## What to write
            Change what your `Exchange` does with each order, so that one call to `submit` can make several trades. If you kept the helpers `buy` and `sell`, the change goes in those two, and `submit` itself can stay as it is.

            Then fill in three new methods: `cancel`, `bestBid`, and `bestAsk`. The market calls these and `submit`, in any order, on the same exchange.

            ## List<Trade> submit(Order order)
            The rules for which order is best, when prices match, and what a trade looks like are the same as in First trades. What's new is that you repeat them until the order is finished. Keep count of the shares it still needs, starting from `order.shares()`, and repeat:
            1. Find the best waiting order on the other side: the lowest price in `sellers` for a BUY, or the highest price in `buyers` for a SELL. On equal prices, take the one that arrived first.
            2. Stop if there isn't one, or if the prices don't match. For a BUY they match when the seller's price is less than or equal to `order.price()`. For a SELL they match when the buyer's price is greater than or equal to `order.price()`.
            3. Trade the smaller of what the new order still needs and what the waiting order has. Add one `Trade` to your result, at the waiting order's price.
            4. If the waiting order has no shares left, remove it. If it has some left, it keeps its place in line, with fewer shares.
            5. Stop when the new order needs no more shares.

            Afterwards, if the new order still needs shares, it waits with only the shares it still needs.

            Return one `Trade` for each waiting order you traded with, in the order the trades happened. If nothing traded, return an empty list.

            ## boolean cancel(long id)
            Takes a waiting order off the exchange, so it can never trade again.
            - Return `true` if an order with this id was waiting, on either side.
            - Return `false` and change nothing if it wasn't. That means it already traded in full, was already cancelled, or never existed.
            - An order that has traded only some of its shares is still waiting, so it can be cancelled.

            ## int bestBid()
            Returns the highest price among waiting BUY orders, in cents, or `0` if none are waiting. "Bid" is the market's word for a buying price.

            ## int bestAsk()
            Returns the lowest price among waiting SELL orders, in cents, or `0` if none are waiting. "Ask" is the word for a selling price.

            ## Changing an order's shares
            Records can't be changed. `order.withShares(30)` gives you a copy with 30 shares and everything else the same. To swap it into a list without changing its place, use `list.set(index, copy)`.

            ## Example
            These calls happen one after another on the same exchange. The trading day opens with the same orders and cancels.

            %s

            ## You can rely on
            - Every order is for the same stock, and for 10 to 200 shares.
            - Ids are 1, 2, 3, and so on, in the order the orders arrive.
            - There are about 100 calls. Speed doesn't matter yet, so searching a whole list is fine.
            """.formatted(Market.example(EXAMPLE));
    }

    @Override public List<String> hints() {
        return List.of(
            "Get `buy` working first. Before the loop: `int left = order.shares();` and `List<Trade> trades = new ArrayList<>();`. Then `while (left > 0) { ... }`, with the search for the best seller inside it.",
            "Inside the loop, `break;` when there's no match. Otherwise `int n = Math.min(left, best.shares());`, add the trade with `n` shares, and take `n` away from `left`.",
            "If `n == best.shares()`, remove `best`. Otherwise `sellers.set(sellers.indexOf(best), best.withShares(best.shares() - n));`. Removing it and adding it again would send it to the back of the line.",
            "After the loop: `if (left > 0) buyers.add(order.withShares(left));`.",
            "For `cancel`, you can't remove from a list inside a for-each loop over it. `buyers.removeIf(o -> o.id() == id)` removes every match and returns true if it removed anything. The order could be on either side, so join two of them with `||`.",
            "`submit`, `bestBid`, and `bestAsk` all need the same search. Move it into `private Order best(List<Order> orders)`, which returns null for an empty list. Then `bestBid` is `Order best = best(buyers);` and `return best == null ? 0 : best.price();`.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("while left > 0 and sellers:", "while (left > 0 && !sellers.isEmpty()) { ... }"),
            row("min(a, b)", "Math.min(a, b)"),
            row("lst[i] = x", "list.set(i, x);"),
            row("trades.append(t)", "trades.add(t);"),
            row("[o for o in orders if o.id != id]", "orders.removeIf(o -> o.id() == id);"),
            row("lambda o: o.price", "o -> o.price()"),
            row("a if cond else b", "cond ? a : b"));
    }

    @Override public Map<String, List<Add>> adds() {
        return Map.of("Exchange", List.of(
            new Add("cancel", """
                /** Takes a waiting order off the exchange. Returns true if it was still waiting. */
                public boolean cancel(long id) {
                    return false;
                }
                """),
            new Add("bestBid", """
                /** The highest price any waiting buyer will pay, or 0 if nobody is waiting. */
                public int bestBid() {
                    return 0;
                }
                """),
            new Add("bestAsk", """
                /** The lowest price any waiting seller will accept, or 0 if nobody is waiting. */
                public int bestAsk() {
                    return 0;
                }
                """)));
    }


    @Override public List<exchange.core.Cases.Case> cases() { return MethodTests.second(); }

    @Override public void play(Day day) {
        new Market.Session(day, 2).play(EXAMPLE, 90);
    }
}
