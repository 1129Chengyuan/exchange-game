package exchange.levels.s5;

import desk.MarketState;
import desk.Strategy;
import exchange.core.Day;
import exchange.core.Day.Tone;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.LongFunction;
import java.util.function.Supplier;

/** What the levels of this set share: playing one order minute by minute, and comparing strategies over many days. */
final class Floor {
    private Floor() {}

    static final String YOU = "you paid", MARKET = "price without you", DONE = "shares done", PLAN = "plan";
    private static final int DAYS = 150, SHOWN = 3;

    /** Checks one answer. Returns how many shares the plan wants done by the end of this minute, for the graph. */
    interface Judge { double check(MarketState now, int asked); }

    /** The goals every level has. */
    record Basics(Day.Goal usable, Day.Goal finished) {
        static Basics of(Day day) {
            return new Basics(day.goal("Never asks for less than 0 or more than what's left"), day.goal("The whole order is bought by the deadline"));
        }
    }

    /** A goal checked every minute. The log explains the first few misses, so one mistake doesn't fill it with red. */
    static final class Rule {
        private final Day day;
        private final Day.Goal goal;
        private int misses;

        Rule(Day day, String name) { this.day = day; goal = day.goal(name); }

        void expect(boolean ok, String why) {
            if (ok) return;
            misses++;
            if (misses <= SHOWN) goal.fail(why);
            if (misses == SHOWN) day.line(Tone.DIM, "More misses like this won't be listed");
        }
    }

    static void sharesChart(Day day) { day.chart("Shares bought", Day.Unit.SHARES, DONE, PLAN); }
    static void priceChart(Day day) { day.chart("Price per share", Day.Unit.MONEY, YOU, MARKET); }

    static void arrives(Day day, PriceWorld w) {
        day.event(String.format("%s: a client wants %,d ACME by %s", w.clock(0), w.target(), w.clock(w.minutes())));
        day.led(Tone.BUY, "BUY ACME", String.format("%,d", w.target()));
        day.line(Tone.FACT, "The arrival price is " + Day.money(w.arrival()) + ". Your slippage is measured from here");
    }

    /** Plays the order to its deadline. False if the strategy gave an answer that can't be used. */
    static boolean play(Day day, PriceWorld w, Strategy you, Basics goals, Judge judge) {
        boolean idle = false;
        while (!w.over()) {
            MarketState now = w.now();
            if (now.left() > 0) day.event(String.format("%s: %,d left, %s. ACME costs %s", w.clock(now.minute()), now.left(), count(now.minutesLeft(), "minute"), Day.money(now.ask())));
            else if (!idle) {
                day.event(w.clock(now.minute()) + ": everything is bought. The clock runs on until " + w.clock(w.minutes()));
                day.led(Tone.DEAL, "ALL BOUGHT", w.clock(now.minute()));
                idle = true;
            }
            int n = you.next(now);
            String wrong = PriceWorld.wrongWith(n, now);
            if (wrong != null) {
                goals.usable.fail(wrong);
                day.led(Tone.BAD, "BAD ORDER", w.clock(now.minute()));
                return false;
            }
            if (!idle) day.line(Tone.PLAIN, "You ask for " + String.format("%,d", n));
            double plan = judge.check(now, n);
            PriceWorld.Fill f = w.trade(n);
            if (!idle) show(day, w, f, plan);
        }
        day.event(w.clock(w.minutes()) + ": time is up");
        int missing = w.target() - w.done();
        if (goals.finished.expect(missing == 0, String.format("%,d shares were never bought", missing))) {
            day.led(Tone.DEAL, "DONE", String.format("%+.1f CENTS", w.slippage()));
            day.line(Tone.DEAL, String.format("Bought all %,d at %s on average", w.done(), exact(w.averagePrice())));
        } else day.led(Tone.BAD, "TOO LATE", String.format("%,d", missing));
        if (w.done() > 0) slipped(day, w);
        return true;
    }

    private static void show(Day day, PriceWorld w, PriceWorld.Fill f, double plan) {
        if (f.shares() > 0) {
            day.line(Tone.BUY, String.format("Bought %,d at %s. Your buying pushed the price up %.1f cents", f.shares(), exact(f.averagePrice()), f.averagePrice() - f.ask()));
            day.led(Tone.BUY, "BUY " + f.shares(), Day.money(f.averagePrice()));
            day.point(YOU, f.averagePrice());
        } else day.led(Tone.DIM, "WAIT", Day.money(f.ask()));
        if (f.shares() < f.asked()) day.line(Tone.SELL, String.format("Only %,d were for sale, so %,d didn't fill", f.shares(), f.asked() - f.shares()));
        day.line(Tone.DIM, String.format("Everyone else traded %,d this minute", f.marketVolume()));
        day.point(MARKET, w.withoutYou(f.minute()));
        day.point(DONE, w.done());
        day.point(PLAN, plan);
        day.table("Your order", List.of("", "Now"), List.of(
            List.of("Bought", String.format("%,d", w.done())),
            List.of("Left", String.format("%,d", w.target() - w.done())),
            List.of("Average price", w.done() == 0 ? "none yet" : exact(w.averagePrice())),
            List.of("Slippage so far", w.done() == 0 ? "none yet" : cents(w.slippage()))));
    }

    static void slipped(Day day, PriceWorld w) {
        double s = w.slippage();
        day.line(Tone.FACT, String.format("Slippage: %s a share %s the arrival price of %s, or $%,.0f in total",
            cents(Math.abs(s)), s < 0 ? "better than" : "worse than", Day.money(w.arrival()), Math.abs(s) * w.done() / 100));
    }

    /** Makes a fresh copy of the player's strategy without putting it on screen. */
    static Supplier<Strategy> yours(Day day, Supplier<Object> create) {
        return () -> {
            Object o = create.get();
            day.unwatch(HIDDEN);
            return day.call(Strategy.class, o);
        };
    }
    static final String HIDDEN = "another day";

    /**
     * Runs the same kind of order with each strategy over many days and shows the averages, in the given order.
     * If one can't be used, that is reported to goal, and null is returned.
     */
    static Map<String, Double> compare(Day day, LongFunction<PriceWorld> world, Day.Goal goal, Map<String, Supplier<Strategy>> all) {
        day.event(String.format("The same kind of order on %d other days", DAYS * 2));
        day.line(Tone.DIM, "Every day is played twice, the second time with all random price moves flipped. That cancels out luck");
        Map<String, Double> out = new LinkedHashMap<>();
        List<List<String>> rows = new ArrayList<>();
        day.mute(true);
        try {
            for (var e : all.entrySet()) {
                PriceWorld.Average a = PriceWorld.average(world, 1000, DAYS, e.getValue());
                if (a.problem() != null) {
                    goal.fail(e.getKey() + ": " + a.problem());
                    return null;
                }
                out.put(e.getKey(), a.slippage());
                rows.add(List.of(e.getKey(), cents(a.slippage()), String.format("$%,.0f", a.slippage() * world.apply(1).target() / 100)));
            }
        } finally { day.mute(false); }
        for (var e : out.entrySet()) day.line(Tone.FACT, e.getKey() + ": " + cents(e.getValue()) + " a share");
        day.table("Average slippage", List.of("Strategy", "Per share", "Whole order"), rows);
        return out;
    }

    static void score(Day day, double slippage, double bronze, double silver, double gold) {
        day.led(Tone.DEAL, "SLIPPAGE", String.format("%.1f CENTS", slippage));
        day.score("Slippage in cents per share", Math.round(slippage * 100) / 100.0, Day.Unit.NUMBER, true, bronze, silver, gold);
    }

    static String cents(double c) { return String.format("%.1f cents", c); }
    /** Average prices need more than whole cents. */
    static String exact(double c) { return String.format("%.3f", c / 100); }
    static String count(int n, String what) { return n + " " + what + (n == 1 ? "" : "s"); }

    // ---------------------------------------------------------------- strategies the game trusts

    static int divideUp(long a, long b) { return (int) ((a + b - 1) / b); }

    static final class AllAtOnce implements Strategy {
        @Override public int next(MarketState now) { return now.left(); }
    }

    static final class Even implements Strategy {
        private final int lot;
        Even() { this(1); }
        Even(int lot) { this.lot = lot; }
        @Override public int next(MarketState now) { return Math.min(now.left(), lot * divideUp(now.left(), (long) now.minutesLeft() * lot)); }
    }

    /** Own the part of the order that the day's volume says: what really traded so far, and the usual volume from here on. */
    static final class Crowd implements Strategy {
        private final int[] typical;
        private long seen;
        Crowd(int[] typical) { this.typical = typical; }

        /** Shares to own by the end of this minute. Call it once a minute. */
        int goal(MarketState now) {
            if (now.minute() > 0) seen += now.marketVolume();
            long rest = 0;
            for (int i = now.minute(); i < typical.length; i++) rest += typical[i];
            return (int) (now.target() * (seen + typical[now.minute()]) / (seen + rest));
        }
        @Override public int next(MarketState now) { return Math.max(0, goal(now) - now.done()); }
    }

    // ---------------------------------------------------------------- worked examples

    /** One minute of a worked example. The answer comes from a strategy the game trusts. */
    record Minute(MarketState now, String note) {}

    static Minute minute(int minute, int minutes, int done, int target, int askShares, int volume, String note) {
        return new Minute(new MarketState(minute, minutes, done, target, 2498, 2500, askShares, volume), note);
    }

    /** The example as text for a brief. volume says whether marketVolume matters in this level. */
    static String example(Strategy trusted, boolean volume, List<Minute> minutes) {
        StringBuilder out = new StringBuilder("```example");
        for (Minute m : minutes) {
            MarketState s = m.now;
            out.append(String.format("\nnext(minute=%d, minutes=%d, done=%d, target=%d%s)", s.minute(), s.minutes(), s.done(), s.target(), volume ? ", marketVolume=" + s.marketVolume() : ""))
                .append("\n=> ").append(trusted.next(s)).append("\n").append(m.note).append("\n");
        }
        return out.append("```").toString();
    }

    /** Opens the day with the calls from the brief. */
    static void practice(Day day, String created, Strategy you, Strategy trusted, boolean volume, List<Minute> minutes, Rule rule) {
        for (Minute m : minutes) {
            MarketState s = m.now;
            day.event(String.format("Example from the brief, minute %d: %,d of %,d bought", s.minute(), s.done(), s.target()));
            if (s.minute() == 0) day.line(Tone.FACT, "Created with " + created);
            if (volume) day.line(Tone.DIM, String.format("Everyone else traded %,d in the last minute", s.marketVolume()));
            int n = you.next(s), right = trusted.next(s);
            day.line(Tone.PLAIN, String.format("You ask for %,d", n));
            day.led(n == right ? Tone.PLAIN : Tone.BAD, "EXAMPLE", String.format("%,d", n));
            rule.expect(n == right, String.format("next should have returned %,d", right));
        }
    }
}
