package exchange.levels.s5;

import desk.Strategy;
import exchange.core.Day;
import exchange.core.Day.Tone;
import exchange.core.Level;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

public final class EvenPieces extends Level {
    @Override public String id() { return "5-1"; }
    @Override public String title() { return "Even pieces"; }
    @Override public String problem() { return "A client wants 50,000 shares, and buying them all at once costs a fortune."; }
    @Override public List<String> skills() { return List.of("interfaces", "@Override", "overloaded constructors", "this(...)", "final fields", "int division"); }
    @Override public List<String> files() { return List.of("Steady"); }

    private static final List<Floor.Minute> LOTS = List.of(
        Floor.minute(0, 4, 0, 1000, 5000, 0, "1,000 left in 4 minutes is 250 a minute. The next multiple of 100 is 300."),
        Floor.minute(1, 4, 300, 1000, 80, 0, "700 left in 3 minutes is 233.3. That rounds up to 300. Only 80 are for sale, so you'll get 80, but you still ask for 300."),
        Floor.minute(2, 4, 380, 1000, 5000, 0, "620 left in 2 minutes is 310. That rounds up to 400."),
        Floor.minute(3, 4, 780, 1000, 5000, 0, "220 left in 1 minute rounds up to 300, but only 220 are left."));
    private static final List<Floor.Minute> ONES = List.of(
        Floor.minute(0, 4, 0, 10, 5000, 0, "10 left in 4 minutes is 2.5, which rounds up to 3."),
        Floor.minute(1, 4, 3, 10, 5000, 0, "7 left in 3 minutes is 2.3, which rounds up to 3."),
        Floor.minute(2, 4, 6, 10, 5000, 0, "4 left in 2 minutes is exactly 2."),
        Floor.minute(3, 4, 8, 10, 5000, 0, "The last 2."));

    @Override public String brief() {
        return """
            A client says "buy 50,000 ACME by 3pm". If you buy them all at once, you push the price up against yourself. Buy them in equal pieces instead, one each minute.

            ## Why the price moves
            Buying pushes the price up for that minute. The bigger your part of the minute's trading, the bigger the push. A little of every push stays, so later shares cost more too.

            Slippage is how many cents per share more you paid, on average, than the price when the order arrived. If ACME cost 25.00 then and you paid 25.06 on average, it's 6 cents. Lower is better. The whole set is about getting it down.

            ## What to write
            Finish the class `Steady`. The game creates one for each order, and then calls `next(now)` once at the start of every minute until the time is up. Return how many shares to buy in that minute. The game buys them and tells you the new totals in the next call.

            `Steady` implements `Strategy`, an interface in the reference tabs. That's a promise that the class has the method `next`. The game only knows about `Strategy`, so it can run anything that keeps the promise, including the strategies you write next.

            ## Two constructors
            Many brokers want orders in round lots, such as 100, 200, or 300 shares. So there are two ways to create a `Steady`:
            - `new Steady(100)` buys in multiples of 100. Any lot size of 1 or more can be given.
            - `new Steady()` has a lot size of 1, so any number of shares is fine.

            Two constructors with different parameters are called overloaded. Java picks the one that fits the call.

            ## What next returns
            1. Divide the shares still to buy, `now.left()`, by the minutes left, `now.minutesLeft()`. The current minute counts, so in the last minute that's 1.
            2. Round the result up to a multiple of the lot size. With a lot size of 100, 555.6 becomes 600, and exactly 600 stays 600.
            3. If that's more than `now.left()`, return `now.left()` instead.

            When `now.left()` is 0, return 0.

            ## When there aren't enough sellers
            In some minutes, few shares are for sale. You ask for 600 and get 80. Ask for the full amount anyway, even when `now.askShares()` is smaller. The missing shares are still in `now.left()` next minute, so the steps above catch up by themselves.

            ## Example 1
            Created with `new Steady(100)`. `left()` is `target` minus `done`, and `minutesLeft()` is `minutes` minus `minute`.

            %s

            ## Example 2
            Created with `new Steady()`.

            %s

            The first trading day opens with example 1, and the second with example 2.

            ## You can rely on
            - `now.minutesLeft()` is always at least 1.
            - In the last minute there are always enough sellers.
            - `now.left()` is at most 50,000, a lot size is at most 100, and an order has at most 100 minutes.
            - Some orders have fewer shares than minutes. The same steps work for them.
            """.formatted(Floor.example(new Floor.Even(100), false, LOTS), Floor.example(new Floor.Even(), false, ONES));
    }

    @Override public List<String> hints() {
        return List.of(
            "Start with the constructors. The class needs one field to remember the lot size: `private final int lot;`. A final field is set once, in the constructor: `this.lot = lot;`.",
            "`new Steady()` can hand over to the other constructor. Its whole body is `this(1);`.",
            "In Java, `/` between two ints drops the remainder: 700 / 3 is 233. `Math.ceil(a / b)` doesn't help, because the remainder is gone before `ceil` sees it. For positive ints, `(a + b - 1) / b` divides and rounds up.",
            "Put that in a helper, `private static int divideUp(int a, int b)`. Then count in lots: how many lots do you need each minute? That's `divideUp(now.left(), now.minutesLeft() * lot)`.",
            "Multiply the number of lots by `lot` to get shares, and return that or `now.left()`, whichever is smaller: `Math.min(lots * lot, now.left())`.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("class Steady(Strategy):", "public class Steady implements Strategy { ... }"),
            row("def __init__(self, lot=1):", "public Steady() { this(1); }\npublic Steady(int lot) { this.lot = lot; }"),
            row("a // b", "a / b  // when both are ints"),
            row("-(-a // b)", "(a + b - 1) / b"),
            row("now.minute", "now.minute()"),
            row("min(a, b)", "Math.min(a, b)"),
            row("def _divide_up(a, b):", "private static int divideUp(int a, int b) { ... }"));
    }

    @Override public Map<String, String> starter() {
        return Map.of("Steady", """
            import desk.*;

            /** Spreads whatever is left evenly over the minutes that are left. */
            public class Steady implements Strategy {

                /** A lot size of 1, so any number of shares is fine. */
                public Steady() {
                }

                /** Buys in multiples of lot, which is at least 1. Only a last piece may be smaller. */
                public Steady(int lot) {
                }

                /**
                 * Called once at the start of every minute. Returns how many shares to buy in it:
                 * now.left() divided by now.minutesLeft(), rounded up to a multiple of the lot size,
                 * but never more than now.left().
                 */
                @Override
                public int next(MarketState now) {
                    return 0;
                }
            }
            """);
    }

    @Override public long[] seeds() { return new long[] {1, 2, 3, 4}; }

    private static PriceWorld world(long seed) { return new PriceWorld(seed, 240, 90, 50_000).thin(0.3); }

    private static Strategy steady(Day day, String label, int lot) {
        return day.call(Strategy.class, lot == 1 ? day.createNamed(label, "Steady") : day.createNamed(label, "Steady", lot));
    }

    @Override public List<exchange.core.Cases.Case> cases() { return SteadyTests.all(); }

    @Override public void play(Day day) {
        int lot = day.seed == 1 ? 100 : day.seed == 3 ? 50 : 1;
        PriceWorld w = day.seed == 1 ? world(24) : day.seed == 2 ? new PriceWorld(22, 90, 80, 31_417).thin(0.4)
            : day.seed == 3 ? new PriceWorld(23, 180, 100, 22_222).thin(0.5) : new PriceWorld(13, 150, 60, 40);
        String created = lot == 1 ? "new Steady()" : "new Steady(" + lot + ")";
        Floor.Basics goals = Floor.Basics.of(day);
        Floor.Rule fair = new Floor.Rule(day, "Every minute asks for an even piece of what's left");
        if (day.seed <= 2) {
            Floor.practice(day, created, steady(day, "Steady", lot), new Floor.Even(lot), false, day.seed == 1 ? LOTS : ONES, fair);
        }
        if (day.seed == 1) {
            PriceWorld rush = new PriceWorld(24, 240, 90, 50_000); // every minute has enough sellers
            day.event("A client wants 50,000 shares. What if you bought them all right now?");
            PriceWorld.Fill f = rush.trade(rush.target());
            day.led(Tone.BAD, "ALL AT ONCE", Day.money(f.averagePrice()));
            day.line(Tone.PLAIN, String.format("Everyone else traded %,d shares this minute, so nearly all the buying was you", f.marketVolume()));
            day.line(Tone.BAD, "You'd pay " + Day.money(f.averagePrice()) + " on average, when the price was " + Day.money(f.ask()));
            Floor.slipped(day, rush);
            day.line(Tone.DIM, "That didn't happen. Now it's your turn");
        }
        Strategy you = steady(day, "Steady", lot), trusted = new Floor.Even(lot);
        Floor.sharesChart(day);
        Floor.arrives(day, w);
        day.line(Tone.FACT, "Created with " + created + (lot == 1 ? ", so any number of shares is fine" : ", so ask for multiples of " + lot));
        boolean usable = Floor.play(day, w, you, goals, (now, n) -> {
            int right = trusted.next(now);
            fair.expect(n == right, String.format("%,d left over %s is %,.1f a minute, so it should ask for %,d",
                now.left(), Floor.count(now.minutesLeft(), "minute"), now.left() / (double) now.minutesLeft(), right));
            return (double) w.target() * (now.minute() + 1) / w.minutes();
        });
        if (day.seed != 1 || !usable || !day.ok()) return;
        Map<String, Supplier<Strategy>> all = new LinkedHashMap<>();
        all.put("All at once", Floor.AllAtOnce::new);
        all.put("Your Steady", Floor.yours(day, () -> day.createNamed(Floor.HIDDEN, "Steady", lot)));
        Floor.compare(day, EvenPieces::world, goals.finished(), all);
    }
}
