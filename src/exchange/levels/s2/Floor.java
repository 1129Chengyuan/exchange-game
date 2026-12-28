package exchange.levels.s2;

import desk.Order;
import desk.OrderState;
import desk.Report;
import desk.Side;
import exchange.core.Day;
import exchange.core.Day.Tone;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Random;
import java.util.Set;

/** A trading day as set 2 sees it: orders go out, and messages about them come back, tidy or messy. */
final class Floor {
    /** The player's OrderTracker, as the game sees it. */
    interface Calls {
        void sent(Order order);
        void on(Report report);
        OrderState state(long id);
        int filled(long id);
        int left(long id);
        double averagePrice(long id);
        int position(String stock);
        List<Long> open();
        List<Report.Fill> missing(List<Report.Fill> statement);
        List<Report> unknown();
    }

    /** A message on its way. A lost one happened at the exchange but never arrives. */
    private record Msg(Report report, boolean lost) {}

    private static final String[] STOCKS = {"ACME", "ACME", "BOLT", "OAK"}, CLIENTS = {"Juniper Fund", "Mara", "City Pension", "Theo"};
    private static final int[] PRICES = {2486, 2486, 815, 312_000};

    private final Day day;
    private final Random r;
    private final boolean messy;
    private final Calls you;
    private final Truth truth = new Truth();
    private final Day.Goal states, shares, averages, positions, open, missing, strange;
    private final Set<Long> usedIds = new HashSet<>();
    private final List<Deque<Msg>> coming = new ArrayList<>();
    private final List<Report.Fill> statement = new ArrayList<>();
    private long nextFill;
    private int lost;
    private boolean closing;

    private Floor(Day day, boolean messy) {
        this.day = day;
        this.messy = messy;
        r = day.random;
        nextFill = 500 + r.nextInt(300);
        you = day.call(Calls.class, day.create("OrderTracker"));
        states = day.goal("Every order is in the right state");
        shares = day.goal("Shares filled and left are right");
        averages = day.goal("Average prices are exact");
        positions = day.goal("You know how many shares you own");
        open = day.goal("Open orders are listed, oldest first");
        missing = !messy ? null : day.goal("Fills that got lost are found");
        strange = !messy ? null : day.goal("Reports about unknown orders are kept apart");
        day.chart("ACME shares you own", Day.Unit.SHARES, "really", "your tracker");
    }

    /** Plays the example, then a day of random orders. A messy day repeats, loses, and shuffles the reports. */
    static void play(Day day, List<Step> example, boolean messy, int orders) { new Floor(day, messy).run(example, orders); }

    private void run(List<Step> example, int orders) {
        day.event("Before the first order, someone asks about order 9999");
        checkOrder(9999);
        checkDesk("ACME");
        for (Step s : example) {
            if (s.sent() != null) send(s.sent());
            else if (s.report() != null) deliver(s.report());
            else if (s.statement() != null) compare(s.statement());
        }
        if (messy) for (Step s : example) if (s.report() instanceof Report.Fill f && truth.orders.containsKey(f.orderId()) && !statement.contains(f)) statement.add(f);
        int sent = 0, events = 0;
        while (true) {
            coming.removeIf(Deque::isEmpty);
            // One order at a time at first, then several at once.
            if (sent < orders && (coming.isEmpty() || sent >= 3 && coming.size() < 5 && r.nextInt(100) < 35)) send(sent++);
            else if (coming.isEmpty()) break;
            else arrive(coming.get(r.nextInt(coming.size())).poll());
            if (++events % 25 == 0 && lost > 0) reconcile();
        }
        if (messy) reconcile();
        day.event("The market closes, and every order is checked once more");
        day.led(Tone.FACT, "CLOSED", "");
        closing = true;
        for (long id : truth.orders.keySet()) checkOrder(id);
        for (String s : List.of("ACME", "BOLT", "OAK")) checkDesk(s);
        if (states.failed() || shares.failed()) return;
        day.line(Tone.FACT, truth.orders.size() + " orders sent, " + truth.open().size() + " still open");
    }

    // ---------------------------------------------------------------- what happens

    private void send(int i) {
        int k = i < 3 ? 0 : r.nextInt(STOCKS.length), size = k == 3 ? 1000 * r.nextInt(8, 25) : 10 * r.nextInt(6, 51);
        Side side = i == 0 || r.nextInt(100) < 60 ? Side.BUY : Side.SELL;
        // A new String each time, as if it came over the network.
        Order o = new Order(newId(), CLIENTS[r.nextInt(CLIENTS.length)], new String(STOCKS[k]), side, PRICES[k] + r.nextInt(-12, 13), size);
        coming.add(plan(o, i));
        send(o);
        if (messy && i % 7 == 5) coming.add(stranger());
    }

    private void send(Order o) {
        Side side = o.side();
        day.event("You send order " + o.id() + ": " + side.name().toLowerCase() + " " + num(o.shares()) + " " + o.stock()
            + (side == Side.BUY ? " for up to " : " for at least ") + Day.money(o.price()));
        day.led(side == Side.BUY ? Tone.BUY : Tone.SELL, "SENT " + o.id(), o.stock());
        truth.sent(o);
        you.sent(o);
        check(o.id());
    }

    private void arrive(Msg m) {
        Report report = m.report();
        long id = report.orderId();
        if (report instanceof Report.Fill f && truth.orders.containsKey(id) && !statement.contains(f)) statement.add(f);
        if (m.lost()) {
            lost++;
            day.event("The line to the exchange drops for a moment");
            day.line(Tone.DIM, "If a message was sent just now, you didn't get it");
            day.led(Tone.BAD, "LINE DOWN", "");
            return;
        }
        deliver(report);
    }

    private void deliver(Report report) {
        long id = report.orderId();
        Order o = truth.orders.get(id);
        OrderState before = truth.state(id);
        boolean again = report instanceof Report.Fill f && truth.seen(f.fillId());
        day.event(say(report, o));
        switch (report) {
            case Report.Accepted a -> day.led(Tone.PLAIN, "ACCEPTED", "" + id);
            case Report.Fill f -> day.led(Tone.DEAL, "FILL " + Day.money(f.price()), num(f.shares()));
            case Report.Cancelled c -> day.led(Tone.DIM, "CANCELLED", "" + id);
            case Report.Rejected x -> day.led(Tone.BAD, "REJECTED", "" + id);
        }
        if (again) day.line(Tone.FACT, "Fill " + ((Report.Fill) report).fillId() + " has arrived before");
        else if (o == null) day.line(Tone.FACT, "You never sent an order with this id");
        else if (before.done()) day.line(Tone.FACT, "The order was already " + words(before)
            + (report instanceof Report.Fill ? ", but these shares did trade" : ""));
        else if (report instanceof Report.Fill && before == OrderState.SENT) day.line(Tone.FACT, "The exchange hasn't said it accepted this order yet");
        truth.on(report);
        you.on(report);
        check(id);
    }

    /** The exchange lists every fill it knows of. The player finds the ones that never arrived. */
    private void reconcile() {
        List<Report.Fill> all = new ArrayList<>(statement);
        for (int i = 0; i < 3 && !statement.isEmpty(); i++) all.add(r.nextInt(all.size() + 1), statement.get(r.nextInt(statement.size())));
        List<Report.Fill> right = truth.missing(all);
        if (!right.isEmpty()) all.add(right.getFirst()); // a missing one can be listed twice too
        compare(all);
        lost = 0;
        for (Report.Fill f : right) deliver(f);
    }

    private void compare(List<Report.Fill> all) {
        List<Report.Fill> right = truth.missing(all);
        day.event("The exchange sends its statement, a list of " + all.size() + " fills");
        day.led(Tone.FACT, "STATEMENT", all.size() + "");
        List<Report.Fill> yours = you.missing(List.copyOf(all));
        day.line(Tone.DIM, "missing() gave " + fillIds(yours));
        missing.expect(right.equals(yours), "The fills you haven't seen are " + fillIds(right));
    }

    // ---------------------------------------------------------------- what the exchange will say about an order

    private Deque<Msg> plan(Order o, int i) {
        List<Report> out = new ArrayList<>();
        List<Report.Fill> fills = fills(o, i == 0 ? 1 : i == 1 ? 3 : r.nextInt(1, 5), r.nextInt(100) < 30 || messy && i == 1);
        Report ok = new Report.Accepted(o.id()), stop = new Report.Cancelled(o.id());
        boolean canLose = false;
        // 0 fills completely, 1 stays open, 2 is cancelled after some fills, 3 is cancelled before any, 4 is rejected
        int roll = r.nextInt(100), kind = i < 2 ? 0 : i == 2 ? 2 : i == 3 ? 4 : i == 4 ? 3 : i == 5 ? 1 : roll < 50 ? 0 : roll < 65 ? 1 : roll < 80 ? 2 : roll < 90 ? 3 : 4;
        if (messy) {
            int race = i == 0 ? 0 : i % 6;
            if (race > 0 && race < 5 && fills.size() < 2) fills = fills(o, 3, false);
            switch (race) {
                case 1 -> { out.addAll(fills); out.add(1, ok); return messages(out, false); }             // a fill beats the acceptance
                case 2 -> { out.add(ok); out.addAll(fills); out.add(fills.size(), stop); return messages(out, false); } // a fill just after the cancel
                case 3 -> { out.addAll(fills); out.add(ok); return messages(out, false); }                // accepted, long after it finished
                case 4 -> { out.add(ok); out.addAll(fills); out.add(stop); out.add(fills.getLast()); return messages(out, false); } // cancelled too late
                default -> {}
            }
        }
        if (kind == 4) return messages(List.of(new Report.Rejected(o.id(), r.nextBoolean() ? "Market is paused" : "Price is not allowed")), false);
        out.add(ok);
        if (kind == 0) { out.addAll(fills); canLose = i > 2; }
        if (kind == 1 || kind == 2) out.addAll(fills.size() > 1 ? fills.subList(0, fills.size() - 1) : half(fills.getFirst()));
        if (kind == 1) canLose = true;
        if (kind == 2 || kind == 3) out.add(stop);
        return messages(out, canLose);
    }

    /** Adds what goes wrong on the way: some fills come twice, and some get lost. */
    private Deque<Msg> messages(List<Report> reports, boolean canLose) {
        Deque<Msg> out = new ArrayDeque<>();
        List<Msg> list = new ArrayList<>();
        for (Report x : reports) list.add(new Msg(x, messy && canLose && x instanceof Report.Fill && r.nextInt(100) < 30));
        if (messy) for (Report x : reports) {
            Msg m = new Msg(x, false);
            int at = list.indexOf(m);
            boolean second = usedIds.size() == 2;
            if (at >= 0 && x instanceof Report.Fill && (second || r.nextInt(100) < 35)) list.add(second ? at + 1 : r.nextInt(at + 1, list.size() + 1), m);
        }
        out.addAll(list);
        return out;
    }

    private List<Report.Fill> fills(Order o, int parts, boolean same) {
        int unit = o.shares() >= 1000 ? 1000 : 10, left = o.shares() / unit, better = r.nextInt(7);
        List<Report.Fill> out = new ArrayList<>();
        for (int p = parts; p > 0 && left > 0; p--) {
            int n = p == 1 ? left : same ? Math.max(1, o.shares() / unit / parts) : r.nextInt(1, Math.max(2, left - p + 2));
            if (!same) better = r.nextInt(7);
            out.add(new Report.Fill(o.id(), nextFill++, o.price() + (o.side() == Side.BUY ? -better : better), n * unit));
            left -= n;
        }
        return out;
    }

    private static List<Report.Fill> half(Report.Fill f) { return List.of(new Report.Fill(f.orderId(), f.fillId(), f.price(), f.shares() / 2)); }

    /** Messages about an order from somewhere else, such as one sent before your program started. */
    private Deque<Msg> stranger() {
        long id = newId();
        Report fill = new Report.Fill(id, nextFill++, 2480 + r.nextInt(9), 10 * r.nextInt(1, 30));
        return new ArrayDeque<>(List.of(new Msg(new Report.Accepted(id), false), new Msg(fill, false), new Msg(fill, false), new Msg(new Report.Cancelled(id), false)));
    }

    private long newId() {
        long id;
        do id = r.nextInt(1000, 9900); while (!usedIds.add(id));
        return id;
    }

    // ---------------------------------------------------------------- comparing

    private void check(long id) {
        checkOrder(id);
        Order o = truth.orders.get(id);
        checkDesk(o == null ? "ACME" : o.stock());
        if (messy) {
            List<Report> got = you.unknown();
            strange.expect(truth.unknown.equals(got), "unknown() gave " + (got == null ? "null" : got.size() + " report(s)")
                + ". It should have " + truth.unknown.size() + (truth.unknown.isEmpty() ? "" : ", ending with " + truth.unknown.getLast()));
        }
        tables();
        day.point("really", truth.position("ACME"));
        day.point("your tracker", you.position("ACME"));
    }

    private void checkOrder(long id) {
        OrderState s = you.state(id), right = truth.state(id);
        int filled = you.filled(id), left = you.left(id);
        double average = you.averagePrice(id);
        if (!closing && (s != null || right != null)) day.line(Tone.DIM, "Your tracker has order " + id + " as " + (s == null ? "unknown" : words(s)) + ", " + num(filled) + " filled, " + num(left) + " left");
        states.expect(s == right, "state(" + id + ") gave " + s + ". It should be " + right);
        shares.expect(filled == truth.filled(id), "filled(" + id + ") gave " + num(filled) + ". It should be " + num(truth.filled(id)));
        shares.expect(left == truth.left(id), "left(" + id + ") gave " + num(left) + ". It should be " + num(truth.left(id)));
        averages.expect(Math.abs(average - truth.averagePrice(id)) < 0.0001,
            "averagePrice(" + id + ") gave " + cents(average) + ". It should be " + cents(truth.averagePrice(id)) + " cents");
    }

    private void checkDesk(String stock) {
        int p = you.position(stock);
        positions.expect(p == truth.position(stock), "position(" + stock + ") gave " + num(p) + ". It should be " + num(truth.position(stock)));
        List<Long> ids = you.open();
        open.expect(Objects.equals(truth.open(), ids), "open() gave " + ids + ". It should be " + truth.open());
    }

    private void tables() {
        List<List<String>> rows = new ArrayList<>();
        List<Order> all = new ArrayList<>(truth.orders.values());
        for (Order o : all.subList(Math.max(0, all.size() - 12), all.size())) {
            rows.add(List.of("" + o.id(), o.side().name().toLowerCase() + " " + num(o.shares()) + " " + o.stock(),
                words(truth.state(o.id())), num(truth.filled(o.id())),
                truth.filled(o.id()) == 0 ? "" : Day.money(truth.averagePrice(o.id()))));
        }
        day.table("What really happened", List.of("Order", "Wanted", "State", "Filled", "Average"), rows);
        day.table("What you really own", List.of("Stock", "Shares"),
            List.of("ACME", "BOLT", "OAK").stream().map(s -> List.of(s, num(truth.position(s)))).toList());
    }

    // ---------------------------------------------------------------- words

    private static String say(Report report, Order o) {
        long id = report.orderId();
        return switch (report) {
            case Report.Accepted a -> "The exchange accepts order " + id;
            case Report.Fill f -> "Order " + id + (o == null ? " trades " : o.side() == Side.BUY ? " buys " : " sells ") + num(f.shares()) + " at " + Day.money(f.price()) + " (fill " + f.fillId() + ")";
            case Report.Cancelled c -> "Order " + id + " is cancelled";
            case Report.Rejected x -> "The exchange rejects order " + id + ": " + x.reason();
        };
    }

    private static String fillIds(List<Report.Fill> fills) {
        return fills == null ? "null" : fills.isEmpty() ? "nothing" : String.join(", ", fills.stream().map(f -> f == null ? "null" : "fill " + f.fillId()).toList());
    }

    static String words(OrderState s) { return s.name().toLowerCase().replace('_', ' '); }
    private static String num(long n) { return String.format("%,d", n); }
    private static String cents(double c) { return String.format("%.4f", c); }
}
