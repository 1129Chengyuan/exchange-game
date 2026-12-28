package exchange.levels.s5;

import desk.Strategy;
import exchange.core.Day;
import exchange.core.Day.Tone;
import exchange.core.Level;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

public final class BeatTheDesk extends Level {
    @Override public String id() { return "5-3"; }
    @Override public String title() { return "Beat the desk"; }
    @Override public String problem() { return "A rival desk never looks at the price. Prove that you can do better."; }
    @Override public List<String> skills() { return List.of("designing a class", "composition", "double vs int", "measuring"); }
    @Override public List<String> files() { return List.of("Best", "Steady", "Follow"); }

    @Override public String brief() {
        return """
            A rival desk uses `Steady` and `Follow`. Neither one ever looks at the price. Design a strategy that does, and beat them.

            ## What to write
            Finish the class `Best`, which implements `Strategy`. How it decides is up to you. The game creates one for each order with `new Best(typical)`, where `typical[i]` is the usual volume in minute `i`, and then calls `next(now)` exactly once at the start of every minute. Its fields start fresh for every order.

            The order is always the same size: 60,000 shares in the last 90 minutes of the day.

            ## To pass
            1. `next` always returns at least 0 and at most `now.left()`.
            2. Every order is completely bought at the end of its last minute.
            3. Your average slippage over 300 days is at least %.2f cents a share lower than `Steady`'s and also at least %.2f lower than `Follow`'s. All three trade the same 300 days.

            You'll also watch two rough days, one with a sudden sell-off and one with very few sellers. There you only need rules 1 and 2.

            ## What is true in this market
            - The price wanders at random, and those moves last. You can't predict them.
            - On top of that, it has spikes and dips of around 8 cents, up or down. These do fade: about half is gone after 4 minutes, and nearly all of it after 15. So shares bought in a dip are a bargain, and in a spike it pays to wait a little.
            - Nobody tells you what the normal price is. You see one `now.ask()` each minute, and have to judge from those.
            - Your own buying pushes the price up, more when your part of the minute's trading is bigger. Buying everything in one dip costs more than the dip saves.
            - The last minutes before the close are the busiest, as `typical` shows.
            - `now.askShares()` is how many shares are for sale. In a busier minute, more are for sale. So it tells you about the minute you're about to trade in, while `now.marketVolume()` is about the one that just ended.
            - In about one minute out of ten, hardly anyone is selling, and you may get fewer shares than you ask for. The last minute always has enough sellers.

            ## A trap
            `Follow` works towards a total. If you buy less than it says in one minute, it asks for more in the next, and undoes your waiting. A strategy that starts from what's left, as `Steady` does, doesn't fight back.

            ## Scores
            The medals are for your average slippage. Bronze needs 5.0 cents or less, silver 4.1, and gold 3.8. Expect to try several versions. Change one thing at a time, and look at the average.

            You can create a `Steady` or a `Follow` inside `Best` if that helps, or start from nothing.
            """.formatted(MARGIN, MARGIN);
    }

    @Override public List<String> hints() {
        return List.of(
            "Get something that finishes first: each minute, buy the shares left divided by the minutes left. Call that the pace. In the last minute, return `now.left()`, whatever the price is.",
            "Now adjust the pace by price. Pick a normal price, buy half the pace when `now.ask()` is above it, and double when it's below. The first `now.ask()` you see is a possible normal price. You only know it on the first call, so that field can't be final.",
            "The real price wanders, so a fixed normal price gets old. A running average follows it slowly: `average += 0.07 * (now.ask() - average);`. It has to be a double, because an int would drop the small steps.",
            "Half or double is crude. Let the size of the difference decide: multiply the pace by `1 - 0.1 * (now.ask() - average)`, kept between 0 and 3 with `Math.clamp`.",
            "Buy more in busy minutes too. Instead of dividing by the minutes left, use the shares left times `typical[now.minute()]`, divided by the usual volume of this minute and all later ones.",
            "Last, use `now.askShares()` to notice minutes that are busier than usual. Compare `askShares` divided by this minute's usual volume with the average of that number so far today.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("self.avg += 0.1 * (x - self.avg)", "average += 0.1 * (x - average);"),
            row("a / b  # true division", "(double) a / b"),
            row("round(x)", "(int) Math.round(x)"),
            row("max(lo, min(x, hi))", "Math.clamp(x, lo, hi)"),
            row("steady = Steady()", "private final Strategy steady = new Steady();"),
            row("sum(typical[i:])", "Arrays.stream(typical, i, typical.length).asLongStream().sum()"));
    }


    @Override public Map<String, String> starter() {
        return Map.of("Best", """
            import desk.*;
            import java.util.*;

            /** Your own strategy. How it works is up to you. */
            public class Best implements Strategy {

                /** typical[i] is the usual volume in minute i of the order. Each is at least 1. */
                public Best(int[] typical) {
                }

                /**
                 * Called exactly once a minute. Returns how many shares to buy in this minute,
                 * from 0 to now.left(). Everything must be bought by the end of the last minute.
                 */
                @Override
                public int next(MarketState now) {
                    return 0;
                }
            }
            """);
    }

    /** How much cheaper than both others Best has to be, in cents a share. */
    private static final double MARGIN = 0.25;

    private static PriceWorld closing(long seed) { return new PriceWorld(seed, 300, 90, 60_000).wobble(8).walk(0.8).thin(0.1).push(40); }

    @Override public List<exchange.core.Cases.Case> cases() { return BestTests.all(); }

    @Override public void play(Day day) {
        PriceWorld w = day.seed == 1 ? closing(61) : day.seed == 2 ? closing(62).crash(35, 5, 150) : closing(63).thin(0.6);
        int[] typical = w.typical();
        Strategy you = day.call(Strategy.class, day.create("Best", (Object) typical.clone()));
        Floor.Basics goals = Floor.Basics.of(day);
        Day.Goal better = day.goal("Beats Steady and Follow by at least " + MARGIN + " cents a share");
        Floor.priceChart(day);
        Floor.arrives(day, w);
        if (day.seed == 2) day.line(Tone.FACT, "Around 15:05, someone will start selling everything they have");
        if (day.seed == 3) day.line(Tone.FACT, "Very few people are selling today");
        boolean usable = Floor.play(day, w, you, goals, (now, n) -> 0);
        if (day.seed != 1 || !usable || !day.ok()) return;
        Map<String, Supplier<Strategy>> all = new LinkedHashMap<>();
        all.put("All at once", Floor.AllAtOnce::new);
        all.put("Steady", Floor.Even::new);
        all.put("Follow", () -> new Floor.Crowd(typical));
        all.put("Your Best", Floor.yours(day, () -> day.createNamed(Floor.HIDDEN, "Best", (Object) typical.clone())));
        Map<String, Double> r = Floor.compare(day, BeatTheDesk::closing, goals.finished(), all);
        if (r == null) return;
        double yours = r.get("Your Best"), rival = Math.min(r.get("Steady"), r.get("Follow"));
        if (!better.expect(yours <= rival - MARGIN, String.format("Best averaged %.2f cents a share. It needs %.2f, because Steady had %.2f and Follow %.2f", yours, rival - MARGIN, r.get("Steady"), r.get("Follow")))) return;
        day.line(Tone.DEAL, String.format("You beat the desk by %.2f cents a share, or $%,.0f on every order", rival - yours, (rival - yours) * w.target() / 100));
        Floor.score(day, yours, 5.0, 4.1, 3.8);
    }
}
