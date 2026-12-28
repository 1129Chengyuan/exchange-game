package exchange.levels.s6;

import desk.Order;
import desk.OrderState;
import desk.Report;
import desk.Side;
import exchange.core.Day;
import exchange.core.Day.Tone;
import exchange.core.Runner;
import exchange.levels.s2.Truth;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/** A program that trades, writes to its journal, and keeps dying. The player's Recovery has to bring it back. */
final class CrashDay {
    interface Recovery {
        String line(Order order);
        String line(Report report);
        Object tracker();
        List<Order> unsure();
        long lastId();
    }
    interface Tracker {
        void sent(Order order);
        void on(Report report);
        OrderState state(long id);
        int filled(long id);
        int position(String stock);
    }

    /** Where in its work the program dies. */
    private enum Crash { BEFORE_SENDING, AFTER_SENDING, WRITING_ORDER, WRITING_REPORT, RESTING }

    /** The level can't go on, and a goal already says why. */
    private static final class GiveUp extends RuntimeException { GiveUp() { super(null, null, false, false); } }

    private static final String[] STOCKS = {"ACME", "BOLT"}, CLIENTS = {"Juniper Fund", "Mara", "City Pension, London"};
    private static final int ORDERS = 16;

    /** The brief's example, and the first journal of the day: two orders, and two reports about the first. */
    private static final List<Object> SMALL = List.of(
        new Order(1, "Mara", "ACME", Side.BUY, 2486, 300), new Order(2, "Theo", "BOLT", Side.SELL, 815, 100),
        new Report.Accepted(1), new Report.Fill(1, 301, 2486, 100));

    static String example() {
        Truth t = small();
        return """
            ```example
            new Recovery(lines)
            The lines were made by calling line(...) with these, in this order: order 1, a BUY of 300 ACME. Order 2, a SELL of 100 BOLT. Report.Accepted for order 1. Report.Fill for order 1, with 100 shares.

            tracker().state(1)
            => %s
            It was accepted, and 100 of its 300 shares traded.

            tracker().position("ACME")
            => %d

            unsure()
            => [%s]
            Only order 2 has no report of any kind.

            lastId()
            => 2
            ```""".formatted(t.state(1), t.position("ACME"), SMALL.get(1));
    }

    private static Truth small() {
        Truth t = new Truth();
        for (Object x : SMALL) if (x instanceof Order o) t.sent(o); else t.on((Report) x);
        return t;
    }

    private final Day day;
    private final Random r;
    private final Path file;
    private final Day.Goal lines, states, unsure, ids;

    // What really happened.
    private final Truth truth = new Truth();                 // everything that is whole in the journal
    private final Set<Long> answered = new HashSet<>();      // orders with at least one report in the journal
    private final Set<Long> arrived = new HashSet<>();       // orders the exchange has
    private final List<Deque<Report>> coming = new ArrayList<>();
    private final List<Report.Fill> past = new ArrayList<>();
    private int whole;                                       // lines that are whole in the journal
    private long nextId = 1, nextFill = 300;
    private Order waiting;                                   // never journaled or sent, so the client's order is still to do

    // The player's side.
    private JournalDay.Calls journal;
    private Recovery recovery;
    private Tracker tracker;

    private CrashDay(Day day, Path file) {
        this.day = day;
        this.file = file;
        r = day.random;
        lines = day.goal("Every event becomes one line in the journal");
        states = day.goal("Orders and positions are right after a crash");
        unsure = day.goal("Orders without an answer are found, so none is lost or sent twice");
        ids = day.goal("New orders never reuse an old id");
    }

    static void play(Day day) throws IOException {
        Path dir = Files.createTempDirectory("exchange-recovery");
        try {
            new CrashDay(day, dir.resolve("journal.txt")).run();
        } catch (GiveUp e) {
            // The reason is in the log.
        } finally {
            Runner.deleteTree(dir);
        }
    }

    /** The example, checked before anything complicated happens. */
    private void smallJournal() {
        day.event("First, a small journal: orders 1 and 2 were sent. Order 1 was accepted, and 100 of its 300 shares traded");
        Recovery maker = day.call(Recovery.class, day.createNamed("small", "Recovery", List.of()));
        List<String> text = new ArrayList<>();
        for (Object x : SMALL) text.add(x instanceof Order o ? checked(maker.line(o), "line(order)") : checked(maker.line((Report) x), "line(report)"));
        Recovery made = day.call(Recovery.class, day.createNamed("small", "Recovery", text));
        day.unwatch("small");
        Truth t = small();
        Object back = made.tracker();
        if (back == null) { states.fail("tracker() returned null"); throw new GiveUp(); }
        Tracker k = day.call(Tracker.class, back);
        OrderState s = k.state(1);
        int filled = k.filled(1), position = k.position("ACME");
        day.line(Tone.DIM, "Your tracker says order 1 is " + s + " with " + filled + " filled, and we own " + position + " ACME");
        states.expect(s == t.state(1) && filled == t.filled(1), "Order 1 should be " + t.state(1) + " with " + t.filled(1) + " filled");
        states.expect(position == t.position("ACME"), "position(ACME) should be " + t.position("ACME"));
        List<Order> yours = made.unsure(), right = List.of((Order) SMALL.get(1));
        day.line(Tone.DIM, "unsure() gave " + names(yours));
        if (!right.equals(yours)) unsure.fail("unsure() should give only order 2, exactly as it was sent: " + right.getFirst());
        long last = made.lastId();
        ids.expect(last == 2, "lastId() gave " + last + ". It should be 2");
        if (!day.ok()) throw new GiveUp();
    }

    private void run() throws IOException {
        smallJournal();
        day.event("Now the real thing. The program starts for the first time, with an empty journal");
        day.led(Tone.PLAIN, "START", "");
        start();
        List<Crash> plan = new ArrayList<>(List.of(Crash.values()));
        plan.add(Crash.AFTER_SENDING);
        int crashes = 0, sent = 0;
        while (true) {
            coming.removeIf(Deque::isEmpty);
            // The first crash comes after two calm orders, and then one about every three orders.
            Crash due = sent >= 2 + crashes * 3 && crashes < plan.size() ? plan.get(crashes) : null;
            if (due == Crash.RESTING || due == Crash.WRITING_REPORT && !coming.isEmpty()) {
                crashes++;
                if (due == Crash.RESTING) die("It wasn't writing or sending anything");
                else cutReport();
                restart();
            } else if (due != null && due != Crash.WRITING_REPORT) {
                crashes++;
                send(due);
                sent++;
                restart();
            } else if (sent < ORDERS && (coming.isEmpty() || sent >= 2 && coming.size() < 3 && r.nextInt(100) < 45)) {
                send(null);
                sent++;
            } else if (coming.isEmpty()) break;
            else report(coming.get(r.nextInt(coming.size())).poll());
            if (sent > 4 && !past.isEmpty() && r.nextInt(100) < 8) report(past.get(r.nextInt(past.size())));
        }
        die("The day is over anyway");
        restart();
    }

    // ---------------------------------------------------------------- the program at work

    private void send(Crash crash) throws IOException {
        String stock = STOCKS[r.nextInt(2)];
        Side side = r.nextInt(100) < 60 ? Side.BUY : Side.SELL;
        Order o = waiting != null ? waiting : new Order(nextId++, CLIENTS[r.nextInt(CLIENTS.length)], stock, side, (stock.equals("ACME") ? 2486 : 815) + r.nextInt(-9, 10), 10 * r.nextInt(3, 50));
        waiting = null;
        side = o.side();
        stock = o.stock();
        day.event("Order " + o.id() + ": " + side.name().toLowerCase() + " " + o.shares() + " " + stock + " at " + Day.money(o.price()) + " for " + o.trader());
        day.led(side == Side.BUY ? Tone.BUY : Tone.SELL, side.name() + " " + o.shares(), stock);
        String line = checked(recovery.line(o), "line(order)");
        if (crash == Crash.WRITING_ORDER) {
            cut(line);
            die("It was still writing the line for order " + o.id() + ", so the order was never sent");
            waiting = o;
            return;
        }
        write(line);
        truth.sent(o);
        day.line(Tone.DIM, "Written to the journal first");
        if (crash == Crash.BEFORE_SENDING) { die("Order " + o.id() + " was in the journal, but not sent yet"); return; }
        reach(o);
        day.line(Tone.DIM, "Then sent to the exchange");
        if (crash == Crash.AFTER_SENDING) { die("Order " + o.id() + " had just been sent, and no answer had come back"); return; }
        tracker.sent(o);
    }

    /** The order arrives at the exchange, which will have something to say about it. */
    private void reach(Order o) {
        arrived.add(o.id());
        Deque<Report> out = new ArrayDeque<>();
        int kind = r.nextInt(10), first = Math.max(1, o.shares() / 3);
        if (kind == 0) out.add(new Report.Rejected(o.id(), "Price is too far away, try again"));
        else {
            Report ok = new Report.Accepted(o.id());
            Report.Fill a = new Report.Fill(o.id(), nextFill++, o.price(), first), b = new Report.Fill(o.id(), nextFill++, o.price(), o.shares() - first);
            boolean late = kind < 4; // the first fill arrives before the acceptance
            out.add(late ? a : ok);
            if (kind != 9) out.add(late ? ok : a);
            if (kind >= 8) out.add(new Report.Cancelled(o.id())); else if (kind != 7) out.add(b);
        }
        coming.add(out);
    }

    private void report(Report x) throws IOException {
        boolean again = x instanceof Report.Fill f && truth.seen(f.fillId());
        day.event((again ? "The exchange repeats: " : "The exchange says: ") + say(x));
        day.led(x instanceof Report.Fill ? Tone.DEAL : Tone.PLAIN, x.getClass().getSimpleName().toUpperCase(), "" + x.orderId());
        write(checked(recovery.line(x), "line(report)"));
        truth.on(x);
        answered.add(x.orderId());
        if (x instanceof Report.Fill f && !again) past.add(f);
        tracker.on(x);
        tables();
    }

    private void cutReport() throws IOException {
        Deque<Report> from = coming.getFirst();
        Report x = from.peek(); // it stays in line: the exchange sends it again after the crash
        day.event("The exchange says: " + say(x));
        cut(checked(recovery.line(x), "line(report)"));
        die("It was still writing this down. The exchange will send it again");
    }

    // ---------------------------------------------------------------- the journal

    private String checked(String line, String call) {
        if (line == null || line.isBlank() || line.contains("\n") || line.contains("\r")) {
            lines.fail(call + " gave " + (line == null ? "null" : line.isBlank() ? "an empty line" : "text with a line break in it") + ". It should be one line of text");
            throw new GiveUp();
        }
        return line;
    }

    private void write(String line) throws IOException {
        journal.append(line);
        whole++;
        JournalDay.showFile(day, file, null);
    }

    private void cut(String line) throws IOException {
        String half = line.substring(0, Math.max(1, line.length() / 2));
        Files.writeString(file, half, StandardOpenOption.APPEND);
        JournalDay.showFile(day, file, half);
    }

    private void die(String where) {
        day.event("The program dies");
        day.led(Tone.BAD, "CRASH", "");
        day.line(Tone.FACT, where);
    }

    // ---------------------------------------------------------------- coming back

    private List<String> start() throws IOException {
        journal = day.call(JournalDay.Calls.class, day.create("Journal", file));
        List<String> read = journal.readAll();
        if (read == null || read.size() != whole) {
            lines.fail("Your Journal gave " + (read == null ? "null" : read.size() + " lines") + ", and " + whole + " whole lines were written");
            throw new GiveUp();
        }
        recovery = day.call(Recovery.class, day.create("Recovery", List.copyOf(read)));
        Object t = recovery.tracker();
        if (t == null) { states.fail("tracker() returned null. With an empty journal it should be an empty tracker"); throw new GiveUp(); }
        tracker = day.call(Tracker.class, t);
        JournalDay.showFile(day, file, null);
        return read;
    }

    private void restart() throws IOException {
        day.event("The program starts again and reads its journal");
        day.led(Tone.PLAIN, "START", whole + " LINES");
        start();
        day.line(Tone.DIM, "Your Recovery gets " + whole + " whole lines");
        int wrong = 0;
        for (Order o : truth.orders.values()) {
            OrderState s = tracker.state(o.id());
            int filled = tracker.filled(o.id());
            boolean ok = s == truth.state(o.id()) && filled == truth.filled(o.id());
            if (!ok && wrong++ < 3) states.fail("Order " + o.id() + " came back as " + s + " with " + filled + " filled. It should be " + truth.state(o.id()) + " with " + truth.filled(o.id()));
        }
        for (String s : STOCKS) {
            int p = tracker.position(s);
            states.expect(p == truth.position(s), "position(" + s + ") came back as " + p + ". It should be " + truth.position(s));
        }
        long last = recovery.lastId(), highest = truth.orders.keySet().stream().mapToLong(x -> x).max().orElse(0);
        ids.expect(last == highest, "lastId() gave " + last + ". The highest order id in the journal is " + highest);

        List<Order> right = truth.orders.values().stream().filter(o -> !answered.contains(o.id())).toList();
        List<Order> yours = recovery.unsure();
        day.line(Tone.DIM, "unsure() gave " + names(yours));
        if (!right.equals(yours)) compare(right, yours);
        tables();
        for (Order o : right) ask(o);
    }

    private void compare(List<Order> right, List<Order> yours) {
        if (yours == null) { unsure.fail("unsure() returned null. When there are none, return an empty list"); return; }
        int before = 0;
        for (Order o : yours) if (o == null || !right.contains(o)) {
            if (before++ > 2) break;
            if (o == null) unsure.fail("unsure() has a null in it");
            else if (right.stream().anyMatch(x -> x.id() == o.id()))
                unsure.fail("Order " + o.id() + " came back as " + o + ". It was " + truth.orders.get(o.id()));
            else unsure.fail("The journal has an answer for order " + o.id() + ". Treating it as unsure risks sending it twice");
        }
        for (Order o : right) if (yours.stream().noneMatch(x -> x != null && x.id() == o.id()))
            unsure.fail("The journal has no answer for order " + o.id() + ". If you don't ask about it, it could be lost");
        if (before == 0 && yours.size() == right.size()) unsure.fail("The order should be " + names(right) + ", oldest first");
        else if (before == 0 && yours.size() > right.size()) unsure.fail("Each order should be listed once");
    }

    private void ask(Order o) {
        day.event("You ask the exchange about order " + o.id());
        day.led(Tone.FACT, "ASKING", "" + o.id());
        if (arrived.contains(o.id())) day.line(Tone.FACT, "It got there before the crash, so you don't send it again");
        else {
            day.line(Tone.FACT, "It never got there, so you send it now");
            reach(o);
        }
    }

    // ---------------------------------------------------------------- what the player sees

    private void tables() {
        List<List<String>> rows = new ArrayList<>();
        List<Order> all = new ArrayList<>(truth.orders.values());
        for (Order o : all.subList(Math.max(0, all.size() - 10), all.size()))
            rows.add(List.of("" + o.id(), o.side().name().toLowerCase() + " " + o.shares() + " " + o.stock(), truth.state(o.id()).name().toLowerCase().replace('_', ' '),
                "" + truth.filled(o.id()), arrived.contains(o.id()) ? "yes" : "no"));
        day.table("What really happened", List.of("Order", "Wanted", "State", "Filled", "At the exchange"), rows);
    }

    private static String names(List<Order> orders) {
        return orders == null ? "null" : orders.isEmpty() ? "nothing" : String.join(", ", orders.stream().map(o -> o == null ? "null" : "order " + o.id()).toList());
    }

    private static String say(Report x) {
        return switch (x) {
            case Report.Accepted a -> "order " + a.orderId() + " is accepted";
            case Report.Fill f -> "order " + f.orderId() + " trades " + f.shares() + " at " + Day.money(f.price()) + " (fill " + f.fillId() + ")";
            case Report.Cancelled c -> "order " + c.orderId() + " is cancelled";
            case Report.Rejected j -> "order " + j.orderId() + " is rejected: " + j.reason();
        };
    }
}
