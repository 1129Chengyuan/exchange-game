package exchange.levels.s5;

import desk.Strategy;
import exchange.core.Day;
import exchange.core.Day.Tone;
import exchange.core.Level;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

public final class FollowVolume extends Level {
    @Override public String id() { return "5-2"; }
    @Override public String title() { return "Following volume"; }
    @Override public String problem() { return "Your even pieces stand out when the market is quiet, and miss the crowd when news breaks."; }
    @Override public List<String> skills() { return List.of("arrays", "state between calls", "long vs int", "casts"); }
    @Override public List<String> files() { return List.of("Follow"); }

    private static final int[] USUAL = {100, 100, 100, 100};
    private static final List<Floor.Minute> EXAMPLE = List.of(
        Floor.minute(0, 4, 0, 1000, 5000, 500, "Nothing counts as traded yet: the 500 were before your order. traded + soon is 0 + 100, and the whole day is 0 + 400. 1000 * 100 / 400 = 250."),
        Floor.minute(1, 4, 250, 1000, 400, 800, "News! Minute 0 had 800, not 100. traded + soon is 800 + 100, and the whole day is 800 + 300. 1000 * 900 / 1100 rounds down to 818. You own 250."),
        Floor.minute(2, 4, 650, 1000, 5000, 200, "Only 400 were for sale, so you own 650. traded is now 800 + 200. 1000 * 1100 / 1200 rounds down to 916."),
        Floor.minute(3, 4, 916, 1000, 5000, 100, "The last minute. Both sums are 1100 + 100, so the goal is the whole 1000."));

    @Override public String brief() {
        return """
            Volume is the number of shares that trade. Buying 600 shares hardly shows when 15,000 others trade, but it moves the price when only 3,000 do. So buy a lot when the market is busy, and little when it's quiet.

            Some of that you know beforehand. It's busy after the open at 9:30, quiet around lunch, and busiest just before the close at 16:00. Some you don't: news breaks, and volume jumps to eight times normal.

            ## What to write
            Finish the class `Follow`, which implements `Strategy`. The game creates one for each order with `new Follow(typical)`, and then calls `next(now)` exactly once at the start of every minute.
            - `typical[i]` is the usual volume in minute `i` of the order. There's one entry for each minute.
            - `now.marketVolume()` is what everyone else really traded in the minute that just ended.

            ## The idea
            Own the same fraction of your order as the fraction of the day's volume that has passed. For minutes that are over, use what really traded. For this minute and later ones, use what is usual.

            ## What next returns
            1. Work out `traded`: the sum of `now.marketVolume()` over all calls so far for this order, including this one. Leave out the call where `now.minute()` is 0, because that volume came before your order.
            2. Work out `soon`: the usual volume of this minute, `typical[now.minute()]`.
            3. Work out `rest`: the usual volume of this minute and all later ones, added up.
            4. The shares you want to own by the end of this minute are `now.target() * (traded + soon) / (traded + rest)`, rounded down.
            5. Return that number minus `now.done()`, or 0 if you already own that many or more.

            In the last minute, `soon` and `rest` are equal, so the goal is the whole order. That's how it always finishes on time.

            ## Example
            Created with `new Follow(new int[] {100, 100, 100, 100})`. The trading day opens with these calls.

            %s

            ## You can rely on
            - Every entry of `typical` is at least 1, and `typical.length` equals `now.minutes()`.
            - In the last minute there are always enough sellers. In other minutes you may get fewer shares than you asked for. `now.done()` always has the real number.
            - An answer that is off by 1 share is accepted, except that everything must be bought at the end.
            - An `int` ends at about 2.1 billion, and 60,000 shares times an afternoon's volume is far more. Java doesn't warn you: the number wraps around, often to a negative one. Use `long`.
            """.formatted(Floor.example(new Floor.Crowd(USUAL), true, EXAMPLE));
    }

    @Override public List<String> hints() {
        return List.of(
            "What has to survive from one call to the next? The array, how much has really traded, and how much usual volume is still to come.",
            "Three fields: `private final int[] typical;`, `private long traded;`, and `private long rest;`. A long field starts at 0. Add up `rest` once, in the constructor, with a loop over `typical`.",
            "Start every call with `if (now.minute() > 0) traded += now.marketVolume();`. Do it before anything that might return early, or a minute gets lost.",
            "Multiply before you divide. Because `traded` is a long, `now.target() * (traded + soon) / (traded + rest)` is worked out as a long. Put the whole thing in parentheses with `(int)` in front.",
            "After using `rest`, subtract this minute from it: `rest -= soon;`. Then it's right for the next call. Finish with `return Math.max(0, goal - now.done());`.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("self.traded = 0", "private long traded;"),
            row("self.traded += x", "traded += x;"),
            row("sum(typical)", "long sum = 0;\nfor (int volume : typical) sum += volume;"),
            row("typical[-1]", "typical[typical.length - 1]"),
            row("big = a * b  # never overflows", "long big = (long) a * b;"),
            row("int(x)", "(int) x"),
            row("max(0, x)", "Math.max(0, x)"));
    }

    @Override public Map<String, String> starter() {
        return Map.of("Follow", """
            import desk.*;

            /** Buys in step with the market's volume, on usual days and on days with news. */
            public class Follow implements Strategy {

                /** typical[i] is the usual volume in minute i of the order. Each is at least 1. */
                public Follow(int[] typical) {
                }

                /**
                 * Called exactly once a minute. By the end of this minute, the order should own the same
                 * fraction of its target as the fraction of the day's volume that has passed: what really
                 * traded in the minutes before, and the usual volume for this one and those to come.
                 * Returns how many shares that still takes, or 0 if there are already enough.
                 */
                @Override
                public int next(MarketState now) {
                    return 0;
                }
            }
            """);
    }

    @Override public long[] seeds() { return new long[] {1, 2, 3, 4}; }

    private static PriceWorld news(long seed) { return new PriceWorld(seed, 270, 120, 60_000).burst(30, 20, 8).thin(0.1); }

    @Override public List<exchange.core.Cases.Case> cases() { return FollowTests.all(); }

    @Override public void play(Day day) {
        // News before the close, a quiet morning, one whole day, and a very busy hour with few sellers.
        PriceWorld w = day.seed == 1 ? news(41) : day.seed == 2 ? new PriceWorld(32, 0, 90, 45_678).busy(0.5).thin(0.2)
            : day.seed == 3 ? new PriceWorld(33, 0, PriceWorld.FULL_DAY, 200_001).thin(0.1) : new PriceWorld(43, 60, 60, 30_500).busy(2).thin(0.4);
        int[] typical = w.typical();
        Floor.Basics goals = Floor.Basics.of(day);
        Floor.Rule follow = new Floor.Rule(day, "Buys in step with the market's volume");
        Floor.practice(day, "new Follow(new int[] {100, 100, 100, 100})", day.call(Strategy.class, day.create("Follow", (Object) USUAL.clone())),
            new Floor.Crowd(USUAL), true, EXAMPLE, follow);
        Strategy you = day.call(Strategy.class, day.create("Follow", (Object) typical.clone()));
        Floor.Crowd ref = new Floor.Crowd(typical);
        Floor.sharesChart(day);
        Floor.arrives(day, w);
        day.line(Tone.FACT, String.format("Usual volume in the first minute is %,d, and in the last %,d", typical[0], typical[typical.length - 1]));
        long[] usual = new long[2]; // what really traded so far, and what usually would have
        boolean usable = Floor.play(day, w, you, goals, (now, n) -> {
            if (now.minute() == 30 && day.seed == 1) day.line(Tone.SELL, "News about ACME! Everyone starts trading");
            if (now.minute() > 0) { usual[0] += now.marketVolume(); usual[1] += typical[now.minute() - 1]; }
            int goal = ref.goal(now), right = Math.max(0, goal - now.done());
            if (now.left() > 0 && now.minute() > 0) day.line(Tone.DIM, String.format("So far %,d really traded. Usually it's %,d", usual[0], usual[1]));
            follow.expect(Math.abs(n - right) <= 1, String.format("By the end of this minute you should own %,d. You have %,d, so it should ask for %,d", goal, now.done(), right));
            return goal;
        });
        if (day.seed != 1 || !usable || !day.ok()) return;
        Map<String, Supplier<Strategy>> all = new LinkedHashMap<>();
        all.put("All at once", Floor.AllAtOnce::new);
        all.put("Steady", Floor.Even::new);
        all.put("Your Follow", Floor.yours(day, () -> day.createNamed(Floor.HIDDEN, "Follow", (Object) typical.clone())));
        Floor.compare(day, FollowVolume::news, goals.finished(), all);
    }
}
