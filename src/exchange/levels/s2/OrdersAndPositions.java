package exchange.levels.s2;

import desk.Report;
import desk.Side;
import exchange.core.Day;
import exchange.core.Level;
import java.util.List;
import java.util.Map;

public final class OrdersAndPositions extends Level {
    @Override public String id() { return "2-1"; }
    @Override public String title() { return "Where is my order?"; }
    @Override public String problem() { return "You sent orders to an exchange, and nobody knows what happened to them or what you own."; }
    @Override public List<String> skills() { return List.of("switch on types", "nested classes", "LinkedHashMap", "long and double"); }
    @Override public List<String> files() { return List.of("OrderTracker"); }

    static final List<Step> EXAMPLE = List.of(
        Step.sent(7, Side.BUY, "ACME", 2490, 400, "We want 400 ACME. state(7) is now SENT."),
        Step.on(new Report.Accepted(7), "state(7) is now ACCEPTED."),
        Step.on(new Report.Fill(7, 101, 2480, 100), "100 of the 400 shares traded, so state(7) is now PARTLY_FILLED."),
        Step.ask("left(7)", t -> t.left(7), "400 wanted, 100 traded."),
        Step.on(new Report.Fill(7, 102, 2490, 300), "All 400 have traded, so state(7) is now FILLED."),
        Step.ask("averagePrice(7)", t -> t.averagePrice(7), "(2480 * 100 + 2490 * 300) / 400."),
        Step.sent(4, Side.SELL, "ACME", 2485, 200, "Now we sell. A smaller id doesn't mean an older order."),
        Step.on(new Report.Accepted(4), "state(4) is now ACCEPTED."),
        Step.on(new Report.Fill(4, 103, 2486, 50), "50 of the 200 shares traded."),
        Step.ask("position(\"ACME\")", t -> t.position("ACME"), "400 bought minus 50 sold."),
        Step.on(new Report.Cancelled(4), "state(4) is now CANCELLED."),
        Step.ask("filled(4)", t -> t.filled(4), "The 50 that traded still count."),
        Step.ask("left(4)", t -> t.left(4), "A cancelled order can't trade any more."),
        Step.sent(9, Side.BUY, "BOLT", 815, 100, "A different stock. The ACME position doesn't change."),
        Step.sent(3, Side.BUY, "ACME", 2484, 100, "Two orders are now open."),
        Step.ask("open()", Truth::open, "7 and 4 are done. 9 was sent before 3."),
        Step.on(new Report.Rejected(9, "Market is paused"), "state(9) is now REJECTED, so it's no longer open."),
        Step.ask("state(5)", t -> t.state(5), "We never sent an order 5."));

    @Override public String brief() {
        return """
            You've changed sides. Now you're a trading firm that sends orders to exchanges. An exchange doesn't answer right away. It sends back reports, one at a time, and you have to keep track of what they mean.

            ## What to write
            Finish the class `OrderTracker`. The game calls two methods as things happen:
            - `sent(order)` once for every order you send, before any report about it.
            - `on(report)` once for every report that comes back. Reports about different orders are mixed together.

            Neither returns anything. They have to remember what happened, because after every call the game asks questions with the other six methods. A question never changes anything.

            ## When an order is sent
            Remember it. Its state is `SENT`, and 0 of its shares have traded.

            ## When a report arrives
            Find the order whose id is `report.orderId()`. A `Report` is always one of these four:
            1. `Accepted`: the state becomes `ACCEPTED`.
            2. `Fill`: `shares()` more shares have traded, each for `price()` cents. Add them to what traded before. If that adds up to `order.shares()`, the state becomes `FILLED`. Otherwise it becomes `PARTLY_FILLED`.
            3. `Cancelled`: the state becomes `CANCELLED`. Shares that already traded still count.
            4. `Rejected`: the state becomes `REJECTED`.

            ## Questions about one order
            - `state(id)`: its state, or `null` if you never sent an order with this id.
            - `filled(id)`: how many of its shares have traded. `0` for an unknown id.
            - `left(id)`: how many shares could still trade. That's `order.shares()` minus the shares filled. It's `0` if the state is `FILLED`, `CANCELLED`, or `REJECTED`, and `0` for an unknown id.
            - `averagePrice(id)`: price times shares, added up over its fills, divided by the shares filled. It's in cents, and the fraction is kept: `2487.5`. It's `0` if nothing traded or the id is unknown.

            ## Questions about everything
            - `position(stock)`: all shares bought in this stock, minus all shares sold in it, over every order, whatever its state. If you sold more than you bought, it's below zero. It's `0` for a stock that never traded.
            - `open()`: the ids of all orders that are `SENT`, `ACCEPTED`, or `PARTLY_FILLED`, in the order you sent them. An empty list if there are none.

            ## One way to organize it
            Several facts belong to each order: the order itself, its state, the shares filled, and the money. Put them in a small class of your own inside `OrderTracker`, and keep one map from order id to an object of that class. Then `on` finds the object and changes it, and most questions take a line or two.

            ## Example
            These calls happen one after another on the same tracker. The trading day opens with the same orders and reports.

            %s

            ## You can rely on
            - No two orders have the same id. Ids are in no particular order here, so a smaller id can be newer.
            - Every report is about an order you sent, and arrives once. `Accepted` comes before any fill, and nothing comes after an order is filled, cancelled, or rejected.
            - Fills never add up to more than `order.shares()`.
            - Money can get large. One order can trade 24,000 shares at 312,000 cents, which is over 7 billion cents. An `int` stops at 2,147,483,647 and then silently goes wrong.
            - Two equal stock names can be different `String` objects. Compare them with `equals`, because `==` asks if they're the same object.
            - There are about 25 orders. Speed doesn't matter.
            """.formatted(Step.example(EXAMPLE));
    }

    @Override public List<String> hints() {
        return List.of(
            "Start with the small class, inside OrderTracker: `private static class Tracked { ... }`. Give it the fields `final Order order;`, `OrderState state = OrderState.SENT;`, `int filled;`, and `long money;`, and a constructor that takes the order. A record won't do, because its values can't change.",
            "One map holds everything: `private final Map<Long, Tracked> orders = new LinkedHashMap<>();`. A `HashMap` has no useful order. A `LinkedHashMap` works the same, but looping over it goes in the order you added things, which is what `open` needs.",
            "A switch can look at the type: `switch (report) { case Report.Accepted a -> t.state = OrderState.ACCEPTED; case Report.Fill f -> { ... } ... }`. `Report` is sealed, so Java knows all four kinds and complains if you forget one.",
            "`map.get(id)` gives null for an unknown id, so each question starts with `Tracked t = orders.get(id);` and a check like `return t == null ? 0 : t.filled;`. For `left`, `t.state.done()` is true for the three final states.",
            "`price * shares` is worked out as an int even when you store it in a long. Turn one side into a long first: `t.money += (long) f.price() * f.shares();`. For the average, `(double) t.money / t.filled` keeps the fraction. Check for 0 filled first.",
            "`position` loops over `orders.values()`, skips orders where `!t.order.stock().equals(stock)`, and adds `t.filled` for a BUY or subtracts it for a SELL. `open` loops the same way and adds `t.order.id()` when `!t.state.done()`.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("match report:\n    case Fill(): ...", "switch (report) {\n    case Report.Fill f -> ...\n}"),
            row("d = {}  # keeps insertion order", "Map<Long, Tracked> d = new LinkedHashMap<>();"),
            row("d.get(k)", "d.get(k)  // null when missing"),
            row("d[k] = v", "d.put(k, v);"),
            row("for v in d.values():", "for (Tracked t : d.values()) { ... }"),
            row("total / count", "(double) total / count"),
            row("total // count", "total / count  // when both are whole numbers"),
            row("a == b  # strings", "a.equals(b)"),
            row("a if ok else b", "ok ? a : b"));
    }

    @Override public Map<String, String> starter() {
        return Map.of("OrderTracker", """
            import desk.*;
            import java.util.*;

            /** Knows the true state of every order we've sent. */
            public class OrderTracker {

                /** We just sent this order to an exchange. Its state is SENT until the exchange answers. */
                public void sent(Order order) {
                }

                /** The exchange told us something about one of our orders. */
                public void on(Report report) {
                }

                /** Where the order is in its life, or null if we never sent an order with this id. */
                public OrderState state(long id) {
                    return null;
                }

                /** How many of its shares have traded. 0 if the id is unknown. */
                public int filled(long id) {
                    return 0;
                }

                /** How many of its shares could still trade. 0 if it's done or unknown. */
                public int left(long id) {
                    return 0;
                }

                /** Average cents per traded share, with the fraction. 0 if nothing traded or unknown. */
                public double averagePrice(long id) {
                    return 0;
                }

                /** Shares bought minus shares sold in this stock, over all our orders. */
                public int position(String stock) {
                    return 0;
                }

                /** Ids of the orders that aren't done yet, in the order they were sent. */
                public List<Long> open() {
                    return List.of();
                }
            }
            """);
    }

    @Override public List<exchange.core.Cases.Case> cases() { return TrackerTests.first(); }

    @Override public void play(Day day) { Floor.play(day, EXAMPLE, false, 22); }
}
