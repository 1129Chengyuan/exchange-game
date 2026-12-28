package exchange.levels.s6;

import desk.Order;
import desk.Side;
import desk.Verdict;
import exchange.core.Day;
import exchange.core.Day.Tone;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Good and dangerous orders on their way to the exchange, with the player's RiskGate in between. */
final class GateDay {
    /** The player's RiskGate, as the game sees it. */
    interface Calls {
        void lastPrice(String stock, int price);
        Verdict check(Order order, int position, long millis);
        void stop();
        boolean stopped();
    }

    private static final int MAX_SHARES = 2000, MAX_POSITION = 5000, MAX_PERCENT = 5, PER_SECOND = 5;

    /** What the gate should answer. Simple on purpose, so it's easy to trust. */
    private static final class Reference {
        final Map<String, Integer> last = new LinkedHashMap<>();
        final Deque<Long> sentAt = new ArrayDeque<>();
        boolean stopped;

        void forget(long now) { while (!sentAt.isEmpty() && sentAt.peekFirst() <= now - 1000) sentAt.pollFirst(); }

        /** Why the order must be refused, or null. The rate limit is separate, because it isn't about the order. */
        String refusal(Order o, int own) {
            if (stopped) return "the stop button was pressed";
            if (o.shares() <= 0) return "the number of shares isn't above zero";
            if (o.shares() > MAX_SHARES) return String.format("it's for more than %,d shares", MAX_SHARES);
            int after = o.side() == Side.BUY ? own + o.shares() : own - o.shares();
            if (Math.abs(after) > MAX_POSITION && Math.abs(after) >= Math.abs(own)) return String.format("the position would be %,d, and the limit is %,d either way", after, MAX_POSITION);
            Integer p = last.get(o.stock());
            if (p == null) return "no price is known for " + o.stock();
            if (Math.abs(o.price() - p) * 100L > (long) p * MAX_PERCENT) return "the price is more than " + MAX_PERCENT + "% away from " + Day.money(p);
            return null;
        }

        boolean tooFast(long now) { forget(now); return sentAt.size() >= PER_SECOND; }
        static final String TOO_FAST = PER_SECOND + " orders already went out in the last 1,000 ms";
    }

    /** One call in the brief's example. The day opens with the same calls. order is null when it's a price. */
    private record Step(String stock, int price, Order order, int position, long millis, String note) {
        static Step price(String stock, int price, String note) { return new Step(stock, price, null, 0, 0, note); }
        static Step check(Side side, int shares, String stock, int price, int position, long millis, String note) {
            return new Step(stock, price, new Order(0, "Juniper Fund", stock, side, price, shares), position, millis, note);
        }
    }

    private static final List<Step> EXAMPLE = List.of(
        Step.price("ACME", 2000, "The gate remembers this."),
        Step.check(Side.BUY, 300, "ACME", 2000, 0, 1000, "No rule is broken."),
        Step.check(Side.BUY, 2001, "ACME", 2000, 300, 1100, "2001 is more than maxShares."),
        Step.check(Side.BUY, 100, "ACME", 2100, 300, 1200, "2100 is exactly 5 percent above 2000. Landing on a limit is allowed."),
        Step.check(Side.BUY, 100, "ACME", 2101, 400, 1300, "2101 is more than 5 percent above 2000."),
        Step.check(Side.BUY, 100, "OAK", 2000, 0, 1300, "lastPrice was never called for OAK."),
        Step.check(Side.BUY, 2000, "ACME", 2000, 3000, 1400, "The position would be exactly maxPosition."),
        Step.check(Side.BUY, 1, "ACME", 2000, 5000, 1500, "The position would be 5001."),
        Step.check(Side.SELL, 300, "ACME", 2000, 5800, 1500, "5500 is still over maxPosition, but it's closer to 0 than 5800."),
        Step.check(Side.BUY, 100, "ACME", 2000, 5800, 1500, "5900 is over maxPosition, and further from 0."),
        Step.check(Side.SELL, 300, "ACME", 2000, 5500, 1600, "The 5th order let through: 1000, 1200, 1400, 1500, and now 1600."),
        Step.check(Side.SELL, 300, "ACME", 2000, 5200, 1999, "All 5 are less than 1000 ms old, so this would be the 6th."),
        Step.check(Side.SELL, 300, "ACME", 2000, 5200, 2000, "The order from 1000 is exactly 1000 ms old, so it no longer counts. The one refused at 1999 never did."));

    /** The example as text for the brief. */
    static String example() {
        Reference ref = new Reference();
        StringBuilder out = new StringBuilder("```example");
        for (Step s : EXAMPLE) {
            if (s.order == null) {
                ref.last.put(s.stock, s.price);
                out.append("\nlastPrice(\"" + s.stock + "\", " + s.price + ")\n");
            } else {
                String why = ref.refusal(s.order, s.position);
                if (why == null && ref.tooFast(s.millis)) why = Reference.TOO_FAST;
                if (why == null) ref.sentAt.addLast(s.millis);
                out.append("\ncheck(" + s.order.side() + " " + s.order.shares() + " " + s.stock + " at " + s.price + ", position=" + s.position + ", millis=" + s.millis + ")\n=> "
                    + (why == null ? "Verdict.OK" : "Verdict.no(...)") + "\n");
            }
            out.append(s.note).append("\n");
        }
        return out.append("```").toString();
    }

    private final Day day;
    private final Random r;
    private final Calls you;
    private final Reference ref = new Reference();
    private final Day.Goal danger, good, reasons, rate, button;
    private final Map<String, Integer> position = new LinkedHashMap<>();
    private long now = 1000, id = 1;

    private GateDay(Day day) {
        this.day = day;
        r = day.random;
        you = day.call(Calls.class, day.create("RiskGate", MAX_SHARES, MAX_POSITION, MAX_PERCENT, PER_SECOND));
        danger = day.goal("Dangerous orders are refused");
        good = day.goal("Safe orders get through");
        reasons = day.goal("Every refusal says why");
        rate = day.goal("Never more than 5 orders in any 1,000 ms");
        button = day.goal("The stop button stops everything");
    }

    static void play(Day day, boolean timed) {
        GateDay g = new GateDay(day);
        day.chart("ACME shares you own", Day.Unit.SHARES, "you own", "most allowed", "most short");
        g.example(day);
        g.limits();
        day.chart("Orders sent in the last second", Day.Unit.NUMBER, "really sent", "limit");
        g.busy();
        if (timed && day.seed == 1 && day.ok()) speed(day);
    }

    private void example(Day day) {
        for (Step s : EXAMPLE) {
            if (s.order == null) { price(s.stock, s.price); continue; }
            position.put(s.stock, s.position);
            now = s.millis;
            send(s.stock, s.order.side(), s.price, s.order.shares());
        }
        day.event("A new morning. You own no ACME shares");
        position.clear();
        now = 10_000;
    }

    // ---------------------------------------------------------------- a day of good and bad orders

    private void limits() {
        price("ACME", 2486);
        send("ACME", Side.BUY, 2486, 300);
        send("ACME", Side.BUY, 2488, 20_000);
        send("ACME", Side.BUY, 24_860, 300);
        send("OAK", Side.BUY, 312_000, 100);
        price("OAK", 312_000);
        send("OAK", Side.SELL, 311_900, 100);
        for (int i = 0; i < 48; i++) {
            String s = r.nextInt(3) == 0 ? "OAK" : "ACME";
            now += 300; // slow enough that the rate limit never matters here
            int p = ref.last.get(s), own = position.getOrDefault(s, 0);
            Side way = own >= 0 ? Side.BUY : Side.SELL; // further from zero
            int edge = p * MAX_PERCENT / 100;
            if (i == 24) {
                position.put("ACME", MAX_POSITION + 800);
                day.event("Another desk hands you its ACME shares. You now own 5,800");
                day.line(Tone.FACT, "That's over your limit, but it already happened");
                send("ACME", Side.BUY, ref.last.get("ACME"), 100);
                send("ACME", Side.SELL, ref.last.get("ACME"), 300);
                send("ACME", Side.SELL, ref.last.get("ACME"), 2000);
                continue;
            }
            switch (r.nextInt(14)) {
                case 0 -> price(s, p + r.nextInt(-p / 100, p / 100 + 1));
                case 1 -> send(s, own >= 0 ? Side.SELL : Side.BUY, p, MAX_SHARES);
                case 2 -> send(s, r.nextBoolean() ? Side.BUY : Side.SELL, p, MAX_SHARES + 1);
                case 3 -> send(s, own >= 0 ? Side.SELL : Side.BUY, p + (r.nextBoolean() ? edge : -edge), 100);
                case 4 -> send(s, own >= 0 ? Side.SELL : Side.BUY, p + (r.nextBoolean() ? edge + 1 : -edge - 1), 100);
                case 5 -> send(s, way, p, r.nextBoolean() ? 0 : -500);
                case 6 -> send("NEWCO", Side.BUY, 1000, 100);
                case 7, 8 -> {
                    int room = MAX_POSITION - Math.abs(own); // exactly up to the limit, or one share past it
                    send(s, way, p, room < 1 ? 1 : Math.min(MAX_SHARES, room + r.nextInt(2)));
                }
                default -> send(s, r.nextInt(4) > 0 ? way : way.other(), p + r.nextInt(-p / 100, p / 100 + 1), 100 * r.nextInt(3, 17));
            }
        }
    }

    // ---------------------------------------------------------------- a busy day

    private void busy() {
        now += 5000;
        position.clear();
        day.event("The next day you own nothing, and orders come in bursts");
        price("ACME", 2486);
        button.expect(!you.stopped(), "stopped() gave true, but nobody has pressed stop");
        for (int i = 0; i < 60; i++) {
            if (i > 0) step(i);
            int own = position.getOrDefault("ACME", 0);
            Side side = own > 1500 ? Side.SELL : own < -1500 ? Side.BUY : r.nextBoolean() ? Side.BUY : Side.SELL;
            boolean silly = i > 8 && r.nextInt(100) < 20;
            send("ACME", side, 2486 + r.nextInt(-9, 10), silly ? 20_000 : 100 * r.nextInt(1, 6));
        }
        now += 1500;
        day.event("Something looks wrong, and someone presses the stop button");
        day.led(Tone.BAD, "STOP", "");
        you.stop();
        ref.stopped = true;
        button.expect(you.stopped(), "stopped() gave false after stop()");
        for (int i = 0; i < 6; i++) {
            send("ACME", Side.BUY, 2486, 100);
            now += i == 3 ? 60_000 : 400;
        }
        button.expect(you.stopped(), "stopped() gave false, but it should stay stopped");
    }

    /** Bursts and quiet spells, often landing exactly on the edge of the one-second window. */
    private void step(int i) {
        ref.forget(now);
        long next = now + (i % 24 < 15 ? r.nextInt(0, 130) : r.nextInt(150, 600));
        if (ref.sentAt.size() >= PER_SECOND && r.nextInt(100) < 45) next = Math.max(now, ref.sentAt.peekFirst() + 999 + r.nextInt(2));
        now = next;
    }

    // ---------------------------------------------------------------- one order

    private void price(String stock, int price) {
        ref.last.put(stock, price);
        day.event(stock + " trades at " + Day.money(price));
        day.led(Tone.PLAIN, stock, Day.money(price));
        you.lastPrice(new String(stock), price);
        tables();
    }

    private void send(String stock, Side side, int price, int shares) {
        Order o = new Order(id++, "Juniper Fund", new String(stock), side, price, shares);
        int own = position.getOrDefault(stock, 0);
        String why = ref.refusal(o, own);
        boolean tooFast = why == null && ref.tooFast(now);
        if (tooFast) why = Reference.TOO_FAST;
        day.event(String.format("At %,d ms: order %d wants to %s %,d %s at %s", now, o.id(), side.name().toLowerCase(), shares, stock, Day.money(price)));
        day.line(Tone.DIM, "You own " + String.format("%,d", own) + ", and the last price is " + (ref.last.containsKey(stock) ? Day.money(ref.last.get(stock)) : "not known"));
        Verdict v = you.check(o, own, now);
        if (v == null) danger.fail("check returned null. Return Verdict.OK or Verdict.no(reason)");
        else {
            day.line(v.allowed() ? Tone.DEAL : Tone.DIM, v.allowed() ? "Your gate lets it through" : "Your gate refuses it: " + v.reason());
            day.led(v.allowed() ? Tone.DEAL : Tone.DIM, v.allowed() ? "SENT" : "REFUSED", "" + o.id());
            if (!v.allowed()) reasons.expect(v.reason() != null && !v.reason().isBlank(), "The refusal has no reason");
            if (v.allowed() && why != null) (ref.stopped ? button : tooFast ? rate : danger).fail("It should have been refused: " + why);
            if (!v.allowed() && why == null) good.fail("It breaks no limit, so it should get through. Orders sent in the last 1,000 ms: " + ref.sentAt.size());
        }
        if (why == null) { // the day goes on as if the right thing had happened
            ref.sentAt.addLast(now);
            position.merge(stock, side == Side.BUY ? shares : -shares, Integer::sum);
        }
        day.point("you own", position.getOrDefault("ACME", 0));
        day.point("most allowed", MAX_POSITION);
        day.point("most short", -MAX_POSITION);
        ref.forget(now);
        day.point("really sent", ref.sentAt.size());
        day.point("limit", PER_SECOND);
        tables();
    }

    private void tables() {
        List<List<String>> limits = new ArrayList<>(List.of(List.of("Shares in one order", "2,000"), List.of("Shares owned, either way", "5,000"), List.of("Distance from last price", "5%"), List.of("Orders in any 1,000 ms", "" + PER_SECOND)));
        day.table("Your limits", List.of("What", "Most"), limits);
        List<List<String>> rows = new ArrayList<>();
        ref.last.forEach((s, p) -> rows.add(List.of(s, Day.money(p), String.format("%,d", position.getOrDefault(s, 0)))));
        day.table("Stocks", List.of("Stock", "Last price", "You own"), rows);
    }

    // ---------------------------------------------------------------- speed

    private static final double LIMIT = 4000;

    /** One gate that has already let more and more orders through. Old ones shouldn't cost anything. */
    private static void speed(Day day) {
        Day.Goal fast = day.goal("After 64,000 orders, a check still takes under 4 µs");
        day.chart("Time for one check", Day.Unit.NANOS, "your gate");
        day.unwatch("RiskGate");
        Calls gate = day.call(Calls.class, day.createNamed("busy", "RiskGate", MAX_SHARES, MAX_POSITION, MAX_PERCENT, 5));
        day.unwatch("busy");
        gate.lastPrice("ACME", 2486);
        Order o = new Order(1, "Juniper Fund", "ACME", Side.BUY, 2486, 100);
        long millis = 0;
        int sent = 0;
        double each = 0;
        day.mute(true);
        try {
            for (int total = 1000; total <= 64_000; total *= 2) {
                day.event(String.format("Your gate has let %,d orders through", total));
                double[] times = new double[(total - sent) / 100];
                for (int b = 0; b < times.length; b++) {
                    long from = System.nanoTime();
                    for (int i = 0; i < 100; i++) gate.check(o, 0, millis += 250);
                    times[b] = (System.nanoTime() - from) / 100.0;
                }
                sent = total;
                Arrays.sort(times);
                each = times[times.length / 2];
                day.point("your gate", each);
                day.led(each > LIMIT ? Tone.BAD : Tone.DEAL, String.format("%.1f US", each / 1000), String.format("%,d", total));
                day.line(each > LIMIT ? Tone.BAD : Tone.FACT, String.format("One check takes %.2f µs", each / 1000));
                if (each > 3 * LIMIT) { day.line(Tone.DIM, "Too slow to try more"); break; }
            }
        } finally { day.mute(false); }
        fast.expect(each <= LIMIT, String.format("One check took %.1f µs", each / 1000));
        day.score("Time per check", each, Day.Unit.NANOS, true, LIMIT, 800, 200);
    }
}
