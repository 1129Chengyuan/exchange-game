package exchange.levels.jobs;

import exchange.core.Day;
import exchange.core.Day.Tone;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class MiddlePrice extends Job {
    MiddlePrice() { super(11, "The middle price", "MedianPrice"); }
    @Override public String problem() { return "One typing mistake for 9,999.00 ruins the average price for the whole day."; }
    @Override public List<String> skills() { return List.of("two heaps", "PriorityQueue"); }

    private static final int[] EXAMPLE = {2410, 2500, 2400, 2411};

    private static double right(List<Integer> sorted) {
        int n = sorted.size();
        return n == 0 ? 0 : (sorted.get((n - 1) / 2) + sorted.get(n / 2)) / 2.0;
    }

    private static List<Shown> shown() {
        String[] why = {"Only one price.", "Two prices: halfway between 2410 and 2500.", "Sorted: 2400, 2410, 2500.", "Sorted: 2400, 2410, 2411, 2500. Halfway between the two in the middle."};
        List<Integer> sorted = new ArrayList<>();
        List<Shown> out = new ArrayList<>(List.of(new Shown("median()", right(sorted), "No prices yet.")));
        for (int i = 0; i < EXAMPLE.length; i++) {
            sorted.add(EXAMPLE[i]);
            Collections.sort(sorted);
            out.add(new Shown("add(" + EXAMPLE[i] + ")", null, "Now there " + (i == 0 ? "is 1 price." : "are " + (i + 1) + " prices.")));
            out.add(new Shown("median()", right(sorted), why[i]));
        }
        return out;
    }

    @Override public String brief() {
        return """
            Nils publishes one fair price for a stock all through the day. An average isn't good enough, because a single typing mistake pulls it far away. The median, the price in the middle, hardly moves.

            ## What to write
            Finish the class `MedianPrice`. Calls to `add` and `median` are made on the same object. It has to remember what it needs from all earlier prices.

            ## void add(int price)
            Adds one price, in cents. The same price can be added several times, and each one counts.

            ## double median()
            Returns the median of all prices added so far. Imagine them sorted:
            1. If there's an odd number of prices, return the one in the middle.
            2. If there's an even number, return the point halfway between the two in the middle. That can be half a cent, such as `2410.5`.
            3. If there are none yet, return `0`.

            It changes nothing, so asking twice gives the same answer.

            ## Example
            These calls happen one after another on the same object, and they're the first events in the log.

            %s

            ## You can rely on
            - Prices are above 0 and at most 1,000,000.
            - They come in no particular order.
            - A million prices, with a call to `median` after each one, must take less than 4 seconds in total. Sorting again for each price is far too slow.
            """.formatted(example(shown()));
    }

    @Override public List<String> hints() {
        return List.of(
            "You don't need all the prices sorted. You only need the one or two in the middle. Imagine splitting them into a lower half and an upper half.",
            "From the lower half you only ever need the biggest, and from the upper half the smallest. What hands you the biggest or the smallest of many things, and stays quick when you add one?",
            "Two `PriorityQueue`s. `new PriorityQueue<Integer>()` has the smallest in front, which is right for the upper half. `new PriorityQueue<Integer>(Comparator.reverseOrder())` has the biggest in front, for the lower half.",
            "The halves must stay equally big, or the lower one may have one more. In `add`: put the new price in the lower half, then move the lower half's biggest to the upper half. If the upper half is now larger, move its smallest back.",
            "In `median`: with none, return 0. If the lower half has one more, its front is the answer. Otherwise it's `(low.peek() + high.peek()) / 2.0`. The `.0` matters, because dividing by 2 would drop the half cent.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("heappush(h, -x)  # biggest first", "new PriorityQueue<Integer>(Comparator.reverseOrder())"),
            row("heappush(h, x)", "h.offer(x);"),
            row("(a + b) / 2", "(a + b) / 2.0  // with 2 it would drop the half"),
            row("len(h)", "h.size()"));
    }

    @Override String code() {
        return """
            import java.util.*;

            public class MedianPrice {

                /** Adds a price in cents. */
                public void add(int price) {
                }

                /** The middle of all prices so far. Halfway between the middle two for an even number, 0 for none. */
                public double median() {
                    return 0;
                }
            }
            """;
    }

    interface Calls {
        void add(int price);
        double median();
    }

    private static String cents(double c) { return c == Math.rint(c) ? String.format("%.0f", c) : String.valueOf(c); }

    @Override public List<exchange.core.Cases.Case> cases() { return JobTests.medianPrice(); }

    @Override public void play(Day day) {
        Calls you = start(day, Calls.class);
        Day.Goal right = day.goal("The median is right after every price");
        day.chart("Price", Day.Unit.MONEY, "price", "your median");
        List<Integer> sorted = new ArrayList<>();
        day.event("Before the first price");
        double none = you.median();
        if (!answer(day, right, none == 0, cents(none), "0, because there are no prices yet")) return;
        double mid = 2450;
        for (int i = 0; i < 80; i++) {
            mid += day.random.nextGaussian() * 6;
            boolean typo = i > 6 && day.random.nextInt(15) == 0;
            int price = i < EXAMPLE.length ? EXAMPLE[i] : typo ? 10 * (int) mid : (int) mid + day.random.nextInt(-20, 21);
            int at = Collections.binarySearch(sorted, price);
            sorted.add(at < 0 ? -at - 1 : at, price);
            int n = sorted.size();
            double want = right(sorted);
            day.event("Price " + n + ": " + price + (typo ? ", surely a typing mistake" : ""));
            day.led(typo ? Tone.BAD : Tone.PLAIN, "PRICE", Day.money(price));
            if (n <= 12) day.line(Tone.DIM, "Sorted: " + list(sorted));
            you.add(price);
            double got = you.median();
            if (!typo) day.point("price", price);
            day.point("your median", got);
            if (!answer(day, right, Math.abs(got - want) < 1e-6, cents(got), cents(want))) return;
        }
        if (day.seed != 1) return;
        Day.Goal fast = day.goal("A million prices, with a median after each, in under 4 seconds");
        int n = 1_000_000;
        int[] prices = new int[n];
        for (int i = 0; i < n; i++) prices[i] = 1 + day.random.nextInt(1_000_000);
        Calls fresh = start(day, Calls.class);
        double[] got = new double[1];
        Integer done = big(day, fast, 4, "A whole day: a million prices, and the median after each", () -> {
            for (int p : prices) { fresh.add(p); got[0] = fresh.median(); }
            return 1;
        });
        if (done == null) return;
        java.util.Arrays.sort(prices);
        double want = (prices[n / 2 - 1] + prices[n / 2]) / 2.0;
        answer(day, right, Math.abs(got[0] - want) < 1e-6, "at the end, " + cents(got[0]), cents(want));
    }

    @Override public int limitSeconds() { return 8; }
}
