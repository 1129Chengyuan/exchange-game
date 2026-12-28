package exchange.levels.s2;

import static exchange.core.Script.call;
import static exchange.core.Script.callAs;

import desk.Order;
import desk.Report;
import desk.Side;
import exchange.core.Cases.Case;
import exchange.core.Script;
import exchange.core.Script.Call;
import java.util.ArrayList;
import java.util.List;

/** The small tests for each method of OrderTracker. The second level adds its own after the first level's, method by method. */
final class TrackerTests {
    private TrackerTests() {}

    private static final Script TRACKER = Script.of("OrderTracker");
    private static final Side BUY = Side.BUY, SELL = Side.SELL;

    private static Call sent(long id, Side side, String stock, int price, int shares) {
        return callAs("sent(id=" + id + ", side=" + side + ", stock=" + stock + ", price=" + price + ", shares=" + shares + ")",
            "sent", new Order(id, "Juniper Fund", stock, side, price, shares));
    }
    /** An order for ACME, when the price and the stock don't matter. */
    private static Call sent(long id, Side side, int shares) { return sent(id, side, "ACME", 2500, shares); }

    private static Call on(Report r) { return call("on", r); }
    private static Call accepted(long id) { return on(new Report.Accepted(id)); }
    private static Call cancelled(long id) { return on(new Report.Cancelled(id)); }
    private static Call rejected(long id) { return on(new Report.Rejected(id, "Market is paused")); }
    private static Report.Fill f(long id, long fillId, int price, int shares) { return new Report.Fill(id, fillId, price, shares); }
    private static Call fill(long id, long fillId, int price, int shares) { return on(f(id, fillId, price, shares)); }

    private static Call state(long id) { return call("state", id); }
    private static Call filled(long id) { return call("filled", id); }
    private static Call left(long id) { return call("left", id); }
    private static Call average(long id) { return call("averagePrice", id); }
    private static Call position(String stock) { return call("position", stock); }
    private static Call open() { return call("open"); }
    private static Call unknown() { return call("unknown"); }
    private static Call missing(Report.Fill... statement) { return call("missing", List.of(statement)); }

    private static Case test(String method, String name, Call... calls) { return TRACKER.test(method, name, calls); }

    /** Tidy reports, as 2-1 promises: Accepted before any fill, and nothing after an order is done. */
    static List<Case> first() {
        return List.of(
            test("state", "An order you never sent", state(5)),
            test("state", "Just sent", sent(1, BUY, 100), state(1)),
            test("state", "The exchange accepts it", sent(1, BUY, 100), accepted(1), state(1)),
            test("state", "Some of its shares traded", sent(1, BUY, 100), accepted(1), fill(1, 11, 2500, 40), state(1)),
            test("state", "All of its shares traded at once", sent(1, BUY, 100), accepted(1), fill(1, 11, 2500, 100), state(1)),
            test("state", "Two fills add up to the whole order", sent(1, BUY, 100), accepted(1), fill(1, 11, 2500, 40), fill(1, 12, 2500, 60), state(1)),
            test("state", "Cancelled", sent(1, BUY, 100), accepted(1), cancelled(1), state(1)),
            test("state", "Rejected", sent(1, BUY, 100), rejected(1), state(1)),
            test("state", "Two orders at the same time", sent(1, BUY, 100), sent(2, SELL, 50), accepted(2), state(1), state(2)),

            test("filled", "An order you never sent", filled(5)),
            test("filled", "Nothing has traded yet", sent(1, BUY, 100), accepted(1), filled(1)),
            test("filled", "Fills are added up", sent(1, BUY, 100), accepted(1), fill(1, 11, 2500, 30), filled(1), fill(1, 12, 2500, 50), filled(1)),
            test("filled", "Shares still count after a cancel", sent(1, BUY, 100), accepted(1), fill(1, 11, 2500, 30), cancelled(1), filled(1)),
            test("filled", "Each order has its own shares", sent(1, BUY, 100), sent(2, BUY, 100), accepted(1), accepted(2), fill(1, 11, 2500, 30), fill(2, 12, 2500, 50), filled(1), filled(2)),

            test("left", "An order you never sent", left(5)),
            test("left", "Nothing has traded yet", sent(1, BUY, 100), left(1)),
            test("left", "Some of its shares traded", sent(1, BUY, 100), accepted(1), fill(1, 11, 2500, 30), left(1)),
            test("left", "All of its shares traded", sent(1, BUY, 100), accepted(1), fill(1, 11, 2500, 100), left(1)),
            test("left", "Cancelled after a fill", sent(1, BUY, 100), accepted(1), fill(1, 11, 2500, 30), cancelled(1), left(1)),
            test("left", "Rejected", sent(1, BUY, 100), rejected(1), left(1)),

            test("averagePrice", "An order you never sent", average(5)),
            test("averagePrice", "Nothing has traded yet", sent(1, BUY, 100), average(1)),
            test("averagePrice", "The price it traded at, not the order's", sent(1, BUY, "ACME", 2500, 100), accepted(1), fill(1, 11, 2480, 50), average(1)),
            test("averagePrice", "Bigger fills count for more", sent(1, BUY, 400), accepted(1), fill(1, 11, 2400, 300), fill(1, 12, 2500, 100), average(1)),
            test("averagePrice", "It keeps the fraction", sent(1, BUY, 100), accepted(1), fill(1, 11, 2400, 50), fill(1, 12, 2401, 50), average(1)),
            test("averagePrice", "Shares still count after a cancel", sent(1, BUY, 100), accepted(1), fill(1, 11, 2480, 50), cancelled(1), average(1)),
            test("averagePrice", "Money too big for an int", sent(1, BUY, "OAK", 300_000, 10_000), accepted(1), fill(1, 11, 300_000, 10_000), average(1)),

            test("position", "A stock that never traded", position("ACME")),
            test("position", "Only traded shares count", sent(1, BUY, 100), accepted(1), fill(1, 11, 2500, 40), position("ACME")),
            test("position", "Sold more than you bought", sent(1, SELL, 100), accepted(1), fill(1, 11, 2500, 40), position("ACME")),
            test("position", "Bought minus sold", sent(1, BUY, 100), accepted(1), fill(1, 11, 2500, 100), sent(2, SELL, 30), accepted(2), fill(2, 12, 2500, 30), position("ACME")),
            test("position", "Shares of a cancelled order count", sent(1, BUY, 100), accepted(1), fill(1, 11, 2500, 40), cancelled(1), position("ACME")),
            test("position", "Each stock by itself", sent(1, BUY, "ACME", 2500, 100), accepted(1), fill(1, 11, 2500, 100), sent(2, BUY, "BOLT", 800, 50), accepted(2), fill(2, 12, 800, 50), position("ACME"), position("BOLT")),
            test("position", "The same name in another String object", sent(1, BUY, 100), accepted(1), fill(1, 11, 2500, 100), callAs("position(new String(\"ACME\"))", "position", new String("ACME"))),

            test("open", "Nothing was sent", open()),
            test("open", "In the order you sent them", sent(7, BUY, 100), sent(4, BUY, 100), sent(9, BUY, 100), open()),
            test("open", "Accepted and partly filled are still open", sent(1, BUY, 100), sent(2, BUY, 100), accepted(1), accepted(2), fill(2, 11, 2500, 40), open()),
            test("open", "Filled is no longer open", sent(1, BUY, 100), sent(2, BUY, 100), accepted(1), fill(1, 11, 2500, 100), open()),
            test("open", "Cancelled and rejected are no longer open", sent(1, BUY, 100), sent(2, BUY, 100), sent(3, BUY, 100), accepted(1), cancelled(1), rejected(3), open()));
    }

    static List<Case> second() {
        List<Case> added = List.of(
            test("state", "A fill before Accepted", sent(1, BUY, 100), fill(1, 11, 2500, 40), state(1), accepted(1), state(1)),
            test("state", "Accepted after everything traded", sent(1, BUY, 100), fill(1, 11, 2500, 100), state(1), accepted(1), state(1)),
            test("state", "Accepted after a cancel", sent(1, BUY, 100), cancelled(1), accepted(1), state(1)),
            test("state", "A fill after a cancel", sent(1, BUY, 100), accepted(1), cancelled(1), fill(1, 11, 2500, 40), state(1)),
            test("state", "The last shares trade after a cancel", sent(1, BUY, 100), fill(1, 11, 2500, 40), cancelled(1), fill(1, 12, 2500, 60), state(1)),
            test("state", "A cancel after everything traded", sent(1, BUY, 100), fill(1, 11, 2500, 100), cancelled(1), state(1)),
            test("state", "The same fill twice", sent(1, BUY, 100), fill(1, 11, 2500, 50), fill(1, 11, 2500, 50), state(1)),

            test("filled", "The same fill twice", sent(1, BUY, 100), fill(1, 11, 2500, 40), fill(1, 11, 2500, 40), filled(1)),
            test("filled", "A repeat that comes later", sent(1, BUY, 100), fill(1, 11, 2500, 40), fill(1, 12, 2510, 20), fill(1, 11, 2500, 40), filled(1)),
            test("filled", "Equal fills with different ids", sent(1, BUY, 100), fill(1, 11, 2500, 40), fill(1, 12, 2500, 40), filled(1)),
            test("filled", "A fill after a cancel", sent(1, BUY, 100), fill(1, 11, 2500, 40), cancelled(1), fill(1, 12, 2500, 20), filled(1)),

            test("left", "The same fill twice", sent(1, BUY, 100), fill(1, 11, 2500, 40), fill(1, 11, 2500, 40), left(1)),
            test("left", "A fill after a cancel", sent(1, BUY, 100), cancelled(1), fill(1, 11, 2500, 40), left(1)),

            test("averagePrice", "The same fill twice", sent(1, BUY, 100), fill(1, 11, 2400, 40), fill(1, 11, 2400, 40), fill(1, 12, 2500, 40), average(1)),
            test("averagePrice", "A fill after a cancel", sent(1, BUY, 100), fill(1, 11, 2400, 40), cancelled(1), fill(1, 12, 2500, 40), average(1)),

            test("position", "The same fill twice", sent(1, BUY, 100), fill(1, 11, 2500, 40), fill(1, 11, 2500, 40), position("ACME")),
            test("position", "A fill after a cancel", sent(1, SELL, 100), cancelled(1), fill(1, 11, 2500, 40), position("ACME")),
            test("position", "A fill for an order you never sent", sent(1, BUY, 100), fill(1, 11, 2500, 40), fill(5, 12, 2500, 30), position("ACME")),

            test("open", "Late reports don't reopen an order", sent(1, BUY, 100), sent(2, BUY, 100), cancelled(1), accepted(1), fill(1, 11, 2500, 40), open()),

            test("unknown", "Nothing strange has arrived", unknown()),
            test("unknown", "Reports about your own orders aren't in it", sent(1, BUY, 100), accepted(1), fill(1, 11, 2500, 40), unknown()),
            test("unknown", "An order you never sent", sent(1, BUY, 100), fill(5, 11, 2500, 40), unknown()),
            test("unknown", "Every kind of report, as they arrived", accepted(5), fill(5, 11, 2500, 40), cancelled(5), rejected(3), unknown()),
            test("unknown", "The same fill twice", fill(5, 11, 2500, 40), fill(5, 11, 2500, 40), unknown()),
            test("unknown", "Equal fills with different ids", fill(5, 11, 2500, 40), fill(5, 12, 2500, 40), unknown()),

            test("missing", "An empty statement", missing()),
            test("missing", "You have them all", sent(1, BUY, 100), fill(1, 11, 2500, 40), missing(f(1, 11, 2500, 40))),
            test("missing", "One never arrived", sent(1, BUY, 100), fill(1, 11, 2500, 40), missing(f(1, 11, 2500, 40), f(1, 12, 2510, 20))),
            test("missing", "In the order of the statement", sent(1, BUY, 100), missing(f(1, 13, 2500, 10), f(1, 11, 2500, 20), f(1, 12, 2500, 30))),
            test("missing", "Twice in the statement, once in the answer", sent(1, BUY, 100), missing(f(1, 12, 2500, 10), f(1, 11, 2500, 20), f(1, 12, 2500, 10))),
            test("missing", "Equal fills with different ids", sent(1, BUY, 100), fill(1, 11, 2500, 40), missing(f(1, 11, 2500, 40), f(1, 12, 2500, 40))),
            test("missing", "Asking doesn't count anything", sent(1, BUY, 100), missing(f(1, 11, 2500, 40)), filled(1), missing(f(1, 11, 2500, 40))),
            test("missing", "The missing fill arrives after all", sent(1, BUY, 100), missing(f(1, 11, 2500, 40)), fill(1, 11, 2500, 40), filled(1), missing(f(1, 11, 2500, 40))));

        List<Case> all = new ArrayList<>();
        for (String method : List.of("state", "filled", "left", "averagePrice", "position", "open", "unknown", "missing")) {
            for (Case c : first()) if (c.method().equals(method)) all.add(c);
            for (Case c : added) if (c.method().equals(method)) all.add(c);
        }
        return all;
    }
}
