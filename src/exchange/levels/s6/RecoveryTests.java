package exchange.levels.s6;

import desk.Order;
import desk.Report;
import desk.Side;
import exchange.core.Cases.Case;
import exchange.core.Cases.Log;
import exchange.core.PlayerError;
import exchange.levels.s2.Truth;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * The small tests for each method of Recovery, for 6-3. The lines come from the player's own line methods, because the
 * format is up to them. The right answers come from the tracker the game trusts.
 */
final class RecoveryTests {
    private RecoveryTests() {}

    /** A question for the finished Recovery. */
    private interface Question { boolean ask(Log log, Object recovery, Truth truth, Set<Long> answered) throws Exception; }

    /** What a line method gave. Any one line of text is as good as another. */
    private record Line(String text) {
        boolean good() { return text != null && !text.isBlank() && !text.contains("\n") && !text.contains("\r"); }
        @Override public boolean equals(Object o) { return o instanceof Line l && good() && l.good(); }
        @Override public int hashCode() { return 0; }
        @Override public String toString() { return text == null ? "null" : text.isBlank() ? "an empty line" : text.replace("\n", "\\n").replace("\r", "\\r"); }
    }

    private static Case test(String method, String name, List<Object> journal, Question... questions) {
        return new Case(method, name, log -> {
            List<String> lines = new ArrayList<>();
            Truth truth = new Truth();
            Set<Long> answered = new HashSet<>();
            for (Object x : journal) {
                if (!log.call("line", "line(" + say(x) + ")", () -> { String s = line(x); lines.add(s); return new Line(s); }, new Line("one line of text"))) return;
                if (x instanceof Order o) truth.sent(o); else { truth.on((Report) x); answered.add(((Report) x).orderId()); }
            }
            if (questions.length == 0) return;
            Object[] made = new Object[1];
            String text = journal.isEmpty() ? "new Recovery(List.of())" : "new Recovery(lines)";
            // Counted as part of the tested method, so a crash in the constructor is shown with its line.
            if (!log.call(method, text, () -> { made[0] = create(lines); return "a Recovery"; }, "a Recovery")) return;
            for (Question q : questions) if (!q.ask(log, made[0], truth, answered)) return;
        });
    }

    // ---------------------------------------------------------------- the questions

    private static Question state(long id) { return (log, r, t, a) -> tracker(log, r, "state", id, t.state(id)); }
    private static Question filled(long id) { return (log, r, t, a) -> tracker(log, r, "filled", id, t.filled(id)); }
    private static Question average(long id) { return (log, r, t, a) -> tracker(log, r, "averagePrice", id, t.averagePrice(id)); }
    private static Question position(String stock) { return (log, r, t, a) -> tracker(log, r, "position", stock, t.position(stock)); }

    private static boolean tracker(Log log, Object recovery, String name, Object arg, Object right) throws Exception {
        return log.call("tracker", "tracker()." + name + "(" + (arg instanceof String s ? '"' + s + '"' : arg) + ")", () -> {
            Object tracker = call(recovery, "tracker");
            return tracker == null ? "nothing, because tracker() gave null" : call(tracker, name, arg);
        }, right);
    }

    private static final Question UNSURE = (log, r, t, answered) ->
        log.call("unsure", "unsure()", () -> call(r, "unsure"), t.orders.values().stream().filter(o -> !answered.contains(o.id())).toList());

    private static final Question LAST_ID = (log, r, t, answered) ->
        log.call("lastId", "lastId()", () -> call(r, "lastId"), t.orders.keySet().stream().mapToLong(x -> x).max().orElse(0));

    // ---------------------------------------------------------------- what's in the journal

    private static Order order(long id, String trader, Side side, int shares, String stock, int price) { return new Order(id, trader, stock, side, price, shares); }
    private static Order buy(long id, int shares) { return order(id, "Mara", Side.BUY, shares, "ACME", 2500); }
    private static Order sell(long id, int shares) { return order(id, "Theo", Side.SELL, shares, "ACME", 2500); }
    private static Report accepted(long id) { return new Report.Accepted(id); }
    private static Report fill(long id, long fillId, int shares) { return new Report.Fill(id, fillId, 2490, shares); }
    private static Report cancelled(long id) { return new Report.Cancelled(id); }
    private static Report rejected(long id, String reason) { return new Report.Rejected(id, reason); }

    private static String say(Object x) {
        return switch (x) {
            case Order o -> "order " + o.id() + ": " + o.side() + " " + o.shares() + " " + o.stock() + " at " + o.price() + " for " + o.trader();
            case Report.Accepted a -> "order " + a.orderId() + " accepted";
            case Report.Fill f -> "fill " + f.fillId() + " of order " + f.orderId() + ": " + f.shares() + " at " + f.price();
            case Report.Cancelled c -> "order " + c.orderId() + " cancelled";
            case Report.Rejected r -> "order " + r.orderId() + " rejected: " + r.reason();
            default -> throw new IllegalArgumentException();
        };
    }

    // ---------------------------------------------------------------- the player's class

    private static String line(Object x) throws Exception {
        Class<?> type = x instanceof Order ? Order.class : Report.class;
        Method m;
        try { m = Class.forName("Recovery").getDeclaredMethod("line", type); }
        catch (NoSuchMethodException e) { throw new PlayerError(new NoSuchMethodException("Recovery needs a method line taking a " + type.getSimpleName())); }
        return (String) invoke(m, Modifier.isStatic(m.getModifiers()) ? null : create(List.of()), x);
    }

    private static Object create(List<String> lines) throws Exception {
        try {
            var k = Class.forName("Recovery").getDeclaredConstructor(List.class);
            k.setAccessible(true);
            return k.newInstance(List.copyOf(lines));
        } catch (InvocationTargetException e) { throw new PlayerError(e.getCause()); }
        catch (NoSuchMethodException e) { throw new PlayerError(new NoSuchMethodException("Recovery needs a constructor taking a List<String>")); }
    }

    private static Object call(Object target, String name, Object... args) throws Exception {
        for (Method m : target.getClass().getDeclaredMethods()) if (m.getName().equals(name) && !m.isBridge() && m.getParameterCount() == args.length) return invoke(m, target, args);
        throw new PlayerError(new NoSuchMethodException(target.getClass().getSimpleName() + " needs a method " + name + " taking " + args.length + " value(s)"));
    }

    private static Object invoke(Method m, Object target, Object... args) throws Exception {
        m.setAccessible(true);
        try { return m.invoke(target, args); } catch (InvocationTargetException e) { throw new PlayerError(e.getCause()); }
    }

    static List<Case> all() {
        List<Object> none = List.of();
        return List.of(
            test("line", "An order", List.of(buy(1, 300))),
            test("line", "A name with spaces and a comma", List.of(order(1, "City Pension, London", Side.SELL, 100, "BOLT", 815))),
            test("line", "Every kind of report", List.of(accepted(1), fill(1, 301, 100), cancelled(1), rejected(2, "Price is too far away, try again"))),
            test("tracker", "No lines", none, position("ACME")),
            test("tracker", "An order without a report", List.of(buy(1, 300)), state(1), filled(1)),
            test("tracker", "Accepted, and partly traded", List.of(buy(1, 300), accepted(1), fill(1, 301, 100)), state(1), filled(1), average(1), position("ACME")),
            test("tracker", "One cancelled, one rejected", List.of(buy(1, 300), buy(2, 100), cancelled(1), rejected(2, "Too far away, try again")), state(1), state(2)),
            test("tracker", "Bought 300 and sold 100", List.of(buy(1, 300), sell(2, 100), fill(1, 301, 300), fill(2, 302, 100)), position("ACME")),
            test("tracker", "The same fill arrives twice", List.of(buy(1, 300), fill(1, 301, 100), fill(1, 301, 100)), state(1), filled(1)),
            test("tracker", "A fill arrives before the acceptance", List.of(buy(1, 300), fill(1, 301, 100), accepted(1)), state(1), filled(1)),
            test("unsure", "No lines", none, UNSURE),
            test("unsure", "One order without a report", List.of(order(1, "City Pension, London", Side.SELL, 100, "BOLT", 815)), UNSURE),
            test("unsure", "An accepted order isn't in it", List.of(buy(1, 300), sell(2, 100), accepted(1)), UNSURE),
            test("unsure", "A fill is a report too", List.of(buy(1, 300), sell(2, 100), fill(2, 301, 100)), UNSURE),
            test("unsure", "So are a cancel and a rejection", List.of(buy(1, 300), buy(2, 100), sell(3, 200), cancelled(1), rejected(2, "Market is paused")), UNSURE),
            test("unsure", "All of them have a report", List.of(buy(1, 300), accepted(1)), UNSURE),
            test("unsure", "Oldest first", List.of(buy(15, 300), buy(16, 100), sell(17, 200)), UNSURE),
            test("lastId", "No lines", none, LAST_ID),
            test("lastId", "The highest of two", List.of(buy(7, 300), sell(8, 100)), LAST_ID),
            test("lastId", "Reports don't change it", List.of(buy(7, 300), sell(8, 100), accepted(8), fill(8, 301, 100)), LAST_ID),
            test("lastId", "A number too big for an int", List.of(buy(3_000_000_000L, 300)), LAST_ID));
    }
}
