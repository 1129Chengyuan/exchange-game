package exchange.levels.s3;

import exchange.core.Day;
import exchange.core.Day.Tone;
import exchange.core.Level;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class LastMinute extends Level {
    @Override public String id() { return "3-2"; }
    @Override public String title() { return "The last minute"; }
    @Override public String problem() { return "Is 24.86 a good price? You can't say without knowing what others just paid."; }
    @Override public List<String> skills() { return List.of("sliding window", "running totals", "long overflow", "records"); }
    @Override public List<String> files() { return List.of("Tape"); }
    @Override public int limitSeconds() { return 14; }

    /** One call in the worked example. It's shown with the right answer, and the trading day opens with the same ones. */
    private record Step(Print trade, String method, long now, String note) {
        static Step trade(long millis, int price, int shares, String note) { return new Step(new Print(millis, price, shares), null, millis, note); }
        static Step ask(String method, long now, String note) { return new Step(null, method, now, note); }
    }

    private static final List<Step> EXAMPLE = List.of(
        Step.trade(0, 2400, 300, "300 shares traded at 24.00."),
        Step.trade(10_000, 2800, 100, "10 seconds later, 100 at 28.00."),
        Step.ask("volume", 10_000, "300 + 100."),
        Step.ask("averagePrice", 10_000, "(2400 * 300 + 2800 * 100) / 400. The bigger trade counts for more."),
        Step.ask("volume", 59_999, "The first trade is 59,999 ms old, so it still counts."),
        Step.ask("volume", 60_000, "Now it's exactly 60,000 ms old, so it doesn't."),
        Step.ask("averagePrice", 60_000, "Only the second trade is left."),
        Step.ask("volume", 75_000, "The second trade is 65,000 ms old."),
        Step.ask("averagePrice", 75_000, "Nothing traded in the last minute."));

    private static String example() {
        List<Print> all = new ArrayList<>();
        StringBuilder out = new StringBuilder("```example");
        for (Step s : EXAMPLE) {
            if (s.trade != null) {
                all.add(s.trade);
                out.append("\ntrade(millis=" + s.now + ", price=" + s.trade.price + ", shares=" + s.trade.shares + ")\n");
            } else out.append("\n" + s.method + "(" + s.now + ")\n=> " + (s.method.equals("volume") ? volume(all, s.now) + "" : averagePrice(all, s.now) + "") + "\n");
            out.append(s.note).append('\n');
        }
        return out.append("```").toString();
    }

    @Override public String brief() {
        return """
            Exchanges also publish every trade that happens, between any two traders. That stream is called the tape. It tells you how busy the market is and what others are paying, and both help you decide how fast to trade.

            ## What to write
            Finish the class `Tape`. The game calls `trade` once for every trade, as it happens. At any moment in between it can ask `volume` or `averagePrice`, in either order, any number of times.

            ## void trade(long millis, int price, int shares)
            Records one trade. `millis` is when it happened, in milliseconds since the market opened. `price` is in cents per share.

            ## Which trades count
            `now` is also in milliseconds since the market opened. A trade counts if it's less than one minute old: `now - millis` is less than `60000`. At exactly `60000` it no longer counts.

            ## long volume(long now)
            Returns how many shares traded, added up over the trades that count. `0` if there are none.

            ## double averagePrice(long now)
            Returns the average price per share, in cents, over the trades that count: price times shares, added up, divided by all the shares. Keep the fraction. Return `0` if there are no trades that count.

            ## How fast
            With 64,000 trades in the last minute, one call each to `trade`, `volume`, and `averagePrice` must take less than 3 µs together, on average. A µs is a millionth of a second. Going through all of those trades to answer a question takes far longer than that.

            First comes a normal day, where every answer must be right. Then the game measures the speed with 1,000 trades a minute, and doubles that up to 64,000. The graph shows the time. A fast tape stays nearly flat.

            ## Example
            These calls happen one after another on the same tape. The trading day opens with the same ones.

            %s

            ## You can rely on
            - Time never goes backwards. No `millis` or `now` is smaller than one from an earlier call to any of the three methods.
            - Several trades can have the same `millis`.
            - Prices and shares are above 0. One trade can be over a million shares, so `price` times `shares` can be more than an `int` can hold.
            """.formatted(example());
    }

    @Override public List<String> hints() {
        return List.of(
            "What makes the simple way slow is adding everything up again for each question. Keep the totals instead: when a trade arrives, add it, and when it gets too old, subtract it. How do you find the ones that got too old without looking at all of them?",
            "Trades get too old in the same order they arrived. So it's a queue: new ones go in at the back, and only the front can be too old. In Java: `private final Deque<Print> recent = new ArrayDeque<>();`, with `addLast` and `pollFirst`. A small `private record Print(long millis, int price, int shares) {}` holds one trade.",
            "Keep two totals, one of shares and one of price times shares. Write `private void dropOld(long now)`, which takes old trades off the front and subtracts them, and call it at the start of both questions.",
            "An `int` stops at about 2.1 billion and then silently wraps to negative. Make both totals `long`, and multiply as `(long) price * shares`, because `price * shares` is worked out as an int first.",
            "`dropOld` is `while (!recent.isEmpty() && now - recent.peekFirst().millis() >= 60_000) { Print old = recent.pollFirst(); ... }`. For the average, check for 0 shares first, then `(double) money / shares` keeps the fraction.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("deque()", "new ArrayDeque<>()"),
            row("q.append(x)", "q.addLast(x);"),
            row("q.popleft()", "q.pollFirst()  // null when empty"),
            row("q[0]", "q.peekFirst()  // null when empty"),
            row("a / b", "(double) a / b"),
            row("Print = namedtuple(...)", "private record Print(long millis, int price, int shares) {}"));
    }

    @Override public Map<String, String> starter() {
        return Map.of("Tape", """
            import java.util.*;

            /** Remembers what traded in the last minute. */
            public class Tape {

                /** Shares changed hands at this time, in ms, and this price, in cents. */
                public void trade(long millis, int price, int shares) {
                }

                /** Shares traded in the last minute. A trade exactly 60,000 ms old no longer counts. */
                public long volume(long now) {
                    return 0;
                }

                /** Average price per share over the last minute, in cents, or 0 if nothing traded. */
                public double averagePrice(long now) {
                    return 0;
                }
            }
            """);
    }

    interface Calls {
        void trade(long millis, int price, int shares);
        long volume(long now);
        double averagePrice(long now);
    }

    private record Print(long millis, int price, int shares) {}

    private static String clock(long millis) { return String.format("%d:%02d.%03d", millis / 60_000, millis / 1000 % 60, millis % 1000); }

    @Override public void play(Day day) {
        listen(day);
        if (day.seed == 1 && day.ok()) rush(day);
    }

    static void listen(Day day) {
        Calls you = day.call(Calls.class, day.create("Tape"));
        Day.Goal volume = day.goal("Volume covers exactly the last minute");
        Day.Goal average = day.goal("The average price is right");
        day.chart("Price", Day.Unit.MONEY, "trade", "your average");
        List<Print> all = new ArrayList<>();
        double mid = 2500;
        long now = 0;

        day.event("Nothing has traded yet");
        ask(day, you, all, now, volume, average);
        for (Step s : EXAMPLE) {
            if (s.trade != null) record(day, you, all, s.trade, volume, average);
            else if (s.now > now) look(day, you, all, s.now, "Checking the tape", volume, average);
            now = s.now;
        }
        for (int i = 0; i < 80; i++) {
            mid += day.random.nextGaussian() * 4;
            if (i == 5 || i == 60) { now += 60_000 + day.random.nextInt(20_000); look(day, you, all, now, "The market goes quiet", volume, average); }
            else if (i > 5 && day.random.nextInt(5) == 0) {
                // Land exactly on the moment some trade turns a minute old.
                long edge = now;
                for (Print p : all) if (p.millis() + 60_000 > now) { edge = p.millis() + 60_000; break; }
                if (edge - now < 30_000) { now = edge; look(day, you, all, now, "Checking the tape", volume, average); }
            }
            now += day.random.nextInt(4) == 0 ? 0 : day.random.nextInt(1, 7_000);
            boolean block = i > 20 && day.random.nextInt(12) == 0;
            Print p = new Print(now, (int) mid, block ? 100_000 * day.random.nextInt(5, 15) : 10 * day.random.nextInt(1, 60));
            record(day, you, all, p, volume, average);
        }
    }

    private static void record(Day day, Calls you, List<Print> all, Print p, Day.Goal volume, Day.Goal average) {
        all.add(p);
        day.event(String.format("%s  %,d shares trade at %s", clock(p.millis()), p.shares(), Day.money(p.price())));
        if (p.shares() >= 100_000) day.line(Tone.FACT, "A block trade, probably two big funds");
        day.led(Tone.DEAL, "TRADE " + Day.money(p.price()), p.shares() < 100_000 ? "" + p.shares() : p.shares() / 1000 + "K");
        day.point("trade", p.price());
        you.trade(p.millis(), p.price(), p.shares());
        ask(day, you, all, p.millis(), volume, average);
    }

    /** The trusted answers, added up from scratch every time. */
    private static long volume(List<Print> all, long now) {
        return all.stream().filter(p -> now - p.millis() < 60_000).mapToLong(Print::shares).sum();
    }
    private static double averagePrice(List<Print> all, long now) {
        long money = 0, shares = volume(all, now);
        for (Print p : all) if (now - p.millis() < 60_000) money += (long) p.price() * p.shares();
        return shares == 0 ? 0 : (double) money / shares;
    }

    private static void look(Day day, Calls you, List<Print> all, long now, String why, Day.Goal volume, Day.Goal average) {
        day.event(clock(now) + "  " + why);
        ask(day, you, all, now, volume, average);
    }

    private static void ask(Day day, Calls you, List<Print> all, long now, Day.Goal volume, Day.Goal average) {
        long shares = volume(all, now), count = all.stream().filter(p -> now - p.millis() < 60_000).count();
        double right = averagePrice(all, now);
        // Alternate which question comes first, since either one may have to drop old trades.
        boolean averageFirst = day.random.nextBoolean();
        double a = averageFirst ? you.averagePrice(now) : 0;
        long v = you.volume(now);
        if (!averageFirst) a = you.averagePrice(now);
        day.line(Tone.DIM, String.format("Your tape: %,d shares, average %s", v, Day.money(a)));
        if (a > 0 && a < 10_000) day.point("your average", a);
        volume.expect(v == shares, String.format("volume(%d) gave %,d, but %,d shares traded in the last minute, in %d %s", now, v, shares, count, count == 1 ? "trade" : "trades"));
        average.expect(Math.abs(a - right) < 0.0001, String.format("averagePrice(%d) gave %.4f, but should give %.4f", now, a, right));
    }

    private static final int OPS = 400, LIMIT = 3000;

    static void rush(Day day) {
        Day.Goal fast = day.goal("Keeps up with 64,000 trades a minute, in under 3 µs each");
        day.chart("Time to record a trade and ask both questions", Day.Unit.NANOS, "your tape");
        day.unwatch("Tape");
        double last = 0;
        for (int busy = 1000; busy <= 64_000; busy *= 2) {
            day.event(String.format("%,d trades in the last minute", busy));
            int n = busy;
            last = day.nanosPerOp(OPS, 9, () -> load(day, n));
            day.point("your tape", last);
            day.led(last > LIMIT ? Tone.BAD : Tone.DEAL, String.format("%.2f US", last / 1000), String.format("%,d", busy));
            day.line(last > LIMIT ? Tone.BAD : Tone.FACT, String.format("One trade and two questions take %.2f µs", last / 1000));
            if (last > 20_000) { day.line(Tone.DIM, "Too slow to try a busier market"); break; }
        }
        fast.expect(last <= LIMIT, String.format("It took %.1f µs", last / 1000));
        day.score("Time per trade", last, Day.Unit.NANOS, true, LIMIT, 1200, 500);
    }

    /** A full minute of trades, evenly spread, then new ones that each push an old one out. */
    private static Runnable load(Day day, int busy) {
        Calls x = day.call(Calls.class, day.createNamed("rush", "Tape"));
        day.unwatch("rush");
        for (int i = 0; i < busy; i++) x.trade(at(i, busy), 2500 + i % 7, 100);
        return () -> {
            for (int i = busy; i < busy + OPS; i++) {
                long now = at(i, busy);
                x.trade(now, 2500 + i % 7, 100);
                x.volume(now);
                x.averagePrice(now);
            }
        };
    }
    private static long at(int i, int busy) { return i * 60_000L / busy; }
}
