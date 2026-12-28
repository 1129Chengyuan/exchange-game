package exchange.levels.s1;

import desk.Side;
import exchange.core.Day;
import exchange.core.Level;
import java.util.List;
import java.util.Map;

public final class FirstTrades extends Level {
    @Override public String id() { return "1-1"; }
    @Override public String title() { return "First trades"; }
    @Override public String problem() { return "Orders arrive, and nobody trades."; }
    @Override public List<String> skills() { return List.of("ArrayList", "for-each loops", "records", "null"); }
    @Override public List<String> files() { return List.of("Exchange"); }

    private static final List<Market.Step> EXAMPLE = List.of(
        Market.Step.submit(1, Side.SELL, 2510, 100, "Nobody is waiting to buy. Order 1 waits."),
        Market.Step.submit(2, Side.SELL, 2505, 100, "Nobody is waiting to buy. Order 2 waits."),
        Market.Step.submit(3, Side.SELL, 2505, 100, "Nobody is waiting to buy. Order 3 waits."),
        Market.Step.submit(4, Side.BUY, 2507, 100, "The lowest waiting price is 2505, from orders 2 and 3. Order 2 came first. 2505 is not above 2507, so they trade at 2505."),
        Market.Step.submit(5, Side.BUY, 2500, 100, "The lowest waiting price is 2505, from order 3. That's above 2500, so order 5 waits."),
        Market.Step.submit(6, Side.BUY, 2501, 100, "2505 is above 2501 too, so order 6 waits."),
        Market.Step.submit(7, Side.SELL, 2490, 100, "The highest waiting price is 2501, from order 6. 2501 is not below 2490, so they trade at 2501."),
        Market.Step.submit(8, Side.BUY, 2505, 100, "The lowest waiting price is 2505, from order 3. Equal prices trade."));

    @Override public String brief() {
        return """
            People send orders to buy or sell shares of one stock. Pair each buyer with a seller.

            ## What to write
            Finish the class `Exchange`. The market calls one method, `submit`, once for every order, in the order they arrive. BUY and SELL orders both come through it, and `order.side()` says which one you have.

            An order that can't trade yet has to wait, because a later order might match it. Keep waiting orders in the two lists: `buyers` for BUY orders and `sellers` for SELL orders.

            The starter sends BUY orders to a helper called `buy` and SELL orders to one called `sell`. Fill in those two. You can also delete them and organize it your own way, because the market only ever calls `submit`.

            ## When a BUY order arrives
            1. Find the order in `sellers` with the lowest price. If several have that price, take the one that arrived first.
            2. If its price is less than or equal to `order.price()`, they trade. Remove it from `sellers`, and return a list holding one `Trade`. The BUY order is finished, so it isn't added to `buyers`.
            3. If its price is higher, or `sellers` is empty, nothing trades. Add the BUY order to the end of `buyers`, and return an empty list.

            ## When a SELL order arrives
            1. Find the order in `buyers` with the highest price. If several have that price, take the one that arrived first.
            2. If its price is greater than or equal to `order.price()`, they trade. Remove it from `buyers`, and return a list holding one `Trade`. The SELL order isn't added to `sellers`.
            3. If its price is lower, or `buyers` is empty, nothing trades. Add the SELL order to the end of `sellers`, and return an empty list.

            ## The trade
            Create it with `new Trade(buyId, sellId, price, shares)`.
            - `buyId` is the id of the BUY order and `sellId` is the id of the SELL order. It doesn't matter which came first.
            - `price` is the price of the order that was waiting, not the one that just arrived.
            - `shares` is 100.

            ## Example
            These calls happen one after another on the same exchange. They're also the first 8 orders of the trading day, so you can compare them with the log.

            %s

            ## You can rely on
            - Every order is for the same stock and for 100 shares.
            - Ids are 1, 2, 3, and so on, in the order they arrive.
            - Prices are whole cents above 0, so 2505 means 25.05.
            - There are about 70 orders. Speed doesn't matter, so looping over a whole list is fine.
            """.formatted(Market.example(EXAMPLE));
    }

    @Override public List<String> hints() {
        return List.of(
            "Write `buy` first and leave `sell` for later. `buy` has two parts: loop over `sellers` to find the cheapest order, then decide whether to trade or wait.",
            "To find the cheapest, start with `Order best = null;` before the loop. Inside it, replace `best` when `best == null || o.price() < best.price()`. Using `<` and not `<=` keeps the earlier order when prices are equal.",
            "After the loop, `best` is null if nobody was waiting. So the test for waiting is `if (best == null || best.price() > order.price())`. In that case, add the order to `buyers` and `return List.of();`.",
            "Otherwise they trade: `sellers.remove(best);` and then `return List.of(new Trade(order.id(), best.id(), best.price(), 100));`. For `sell`, swap the lists, turn both comparisons around, and swap the two ids.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("order.price", "order.price()"),
            row("sellers.append(order)", "sellers.add(order);"),
            row("sellers.remove(best)", "sellers.remove(best);"),
            row("for o in buyers:", "for (Order o : buyers) { ... }"),
            row("best is None", "best == null"),
            row("return []", "return List.of();"),
            row("return [trade]", "return List.of(trade);"),
            row("a or b", "a || b"));
    }

    @Override public Map<String, String> starter() {
        return Map.of("Exchange", """
            import desk.*;
            import java.util.*;

            /** Matches people who want to buy with people who want to sell. */
            public class Exchange {

                /** Orders still waiting to trade, oldest first. */
                private final List<Order> buyers = new ArrayList<>();
                private final List<Order> sellers = new ArrayList<>();

                /** Called once for every order. Returns the trade it caused, or an empty list. */
                public List<Trade> submit(Order order) {
                    if (order.side() == Side.BUY) {
                        return buy(order);
                    } else {
                        return sell(order);
                    }
                }

                /** Trades a BUY order with the cheapest waiting seller, or adds it to buyers. */
                private List<Trade> buy(Order order) {
                    return List.of();
                }

                /** Trades a SELL order with the highest waiting buyer, or adds it to sellers. */
                private List<Trade> sell(Order order) {
                    return List.of();
                }
            }
            """);
    }

    @Override public List<exchange.core.Cases.Case> cases() { return MethodTests.first(); }

    @Override public void play(Day day) {
        new Market.Session(day, 1).play(EXAMPLE, 60);
    }
}
