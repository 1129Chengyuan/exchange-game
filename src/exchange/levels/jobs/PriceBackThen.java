package exchange.levels.jobs;

import exchange.core.Day;
import exchange.core.Day.Tone;
import java.util.Collections;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

final class PriceBackThen extends Job {
    PriceBackThen() { super(8, "What was the price?", "PriceHistory"); }
    @Override public String problem() { return "A customer says the price was different when they called, and nobody can check."; }
    @Override public List<String> skills() { return List.of("TreeMap", "binary search"); }

    /** One call. A price of 0 means it's a question. */
    private record Step(long millis, int price, String why) {}

    private static final List<Step> EXAMPLE = List.of(
        new Step(1000, 2410, "The first price."),
        new Step(5000, 2450, "It changes at 5000."),
        new Step(4999, 0, "The latest one before 4999 is from 1000."),
        new Step(5000, 0, "Recorded for exactly this time."),
        new Step(999, 0, "Nothing was recorded that early."),
        new Step(3000, 2430, "This one arrives late."),
        new Step(4999, 0, "Now the latest one before 4999 is from 3000."),
        new Step(5000, 2460, "A new price for the same time replaces 2450."),
        new Step(9000, 0, "The latest one is from 5000."));

    private static int right(TreeMap<Long, Integer> known, long millis) {
        Map.Entry<Long, Integer> e = known.floorEntry(millis);
        return e == null ? 0 : e.getValue();
    }

    private static List<Shown> shown() {
        TreeMap<Long, Integer> known = new TreeMap<>();
        List<Shown> out = new ArrayList<>();
        for (Step s : EXAMPLE) {
            if (s.price > 0) known.put(s.millis, s.price);
            out.add(s.price > 0 ? new Shown("record(" + s.millis + ", " + s.price + ")", null, s.why) : new Shown("priceAt(" + s.millis + ")", right(known, s.millis), s.why));
        }
        return out;
    }

    @Override public String brief() {
        return """
            Kit answers complaints such as "When I called at 10:14, the price was 24.10!" Prices are only written down when they change, so there's rarely one for that exact moment. Build the record that can answer anyway.

            ## What to write
            Finish the class `PriceHistory`. There's one object for the whole day, and calls to its two methods come in any order. It has to remember every price it's given.

            ## void record(long millis, int price)
            At time `millis`, the price became `price`, in cents.
            - Times don't come in order. Some prices arrive late, after ones with a later time.
            - If there's already a price for exactly this time, the new one replaces it.

            ## int priceAt(long millis)
            Returns the price that was valid at time `millis`:
            1. If a price was recorded for exactly this time, return it.
            2. Otherwise return the one with the latest time before `millis`.
            3. If nothing was recorded for this time or earlier, return `0`.

            It uses what has been recorded so far, and changes nothing.

            ## Example
            These calls happen one after another on the same object, and they're the first events in the log. The log shows the same times as minutes and seconds.

            %s

            ## You can rely on
            - Times and prices are above 0. A time is in milliseconds, and a price in cents.
            - After 200,000 calls to `record`, in no order, come 200,000 calls to `priceAt`. All of them together must take less than 3 seconds. Looking through every price for each question is too slow.
            """.formatted(example(shown()));
    }

    @Override public List<String> hints() {
        return List.of(
            "A `HashMap` from time to price is fast, but it can only find exact times. Here you need the closest time that isn't later. What would make that quick to find?",
            "If the times are kept sorted, you can jump close to the right one instead of looking at them all. Java has a map that keeps its keys sorted while you add to it.",
            "That's a `TreeMap<Long, Integer>`. `put` works as in any map, and also replaces the price for a time that's there already. `map.floorEntry(key)` gives the entry with the biggest key that isn't above `key`.",
            "`floorEntry` returns null if there's no such entry. Keep it in a variable: `Map.Entry<Long, Integer> last = prices.floorEntry(millis);`. Then return `last == null ? 0 : last.getValue()`.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("bisect_right(times, t) - 1", "map.floorEntry(t)  // null if there is none"),
            row("sorted(d)[0]", "map.firstKey()"),
            row("d[t] = price", "map.put(t, price);"),
            row("entry[1]", "entry.getValue()"));
    }

    @Override String code() {
        return """
            import java.util.*;

            public class PriceHistory {

                /** The price became this many cents at that time. Times come in any order. The same time again replaces it. */
                public void record(long millis, int price) {
                }

                /** The price recorded for that time, or else for the latest time before it. 0 if there is none. */
                public int priceAt(long millis) {
                    return 0;
                }
            }
            """;
    }

    interface Calls {
        void record(long millis, int price);
        int priceAt(long millis);
    }

    /** Milliseconds as minutes, seconds, and thousandths. */
    private static String time(long ms) { return String.format("%d:%02d.%03d", ms / 60_000, ms / 1000 % 60, ms % 1000); }

    @Override public List<exchange.core.Cases.Case> cases() { return JobTests.priceHistory(); }

    @Override public void play(Day day) {
        Calls you = start(day, Calls.class);
        Day.Goal right = day.goal("Every price is the one from that moment");
        TreeMap<Long, Integer> known = new TreeMap<>();
        long now = 5000;
        for (int i = 0; i < 90; i++) {
            Step step = i < EXAMPLE.size() ? EXAMPLE.get(i) : null;
            if (step != null ? step.price > 0 : day.random.nextInt(5) < 2) {
                boolean late = step != null ? step.millis == 3000 : day.random.nextInt(3) == 0;
                boolean again = step == null && day.random.nextInt(8) == 0;
                if (step == null && !late) now += 1 + day.random.nextInt(8000);
                List<Long> times = List.copyOf(known.keySet());
                long t = step != null ? step.millis : again ? times.get(day.random.nextInt(times.size())) : late ? 1000 + (now - 1000) / 2 + day.random.nextInt(300) : now;
                int price = step != null ? step.price : 2400 + day.random.nextInt(100);
                day.event("The price at " + time(t) + " is " + Day.money(price) + (known.containsKey(t) ? ", a correction" : late ? ", which arrived late" : ""));
                day.led(Tone.DEAL, time(t), Day.money(price));
                you.record(t, price);
                known.put(t, price);
            } else {
                List<Long> times = List.copyOf(known.keySet());
                long t = step != null ? step.millis : times.get(day.random.nextInt(times.size())) + new int[] {-1, 0, 1, 500, 3000}[day.random.nextInt(5)];
                Map.Entry<Long, Integer> e = known.floorEntry(t);
                int want = right(known, t);
                day.event("What was the price at " + time(t) + "?");
                day.led(Tone.PLAIN, "PRICE AT", time(t));
                int got = you.priceAt(t);
                if (!answer(day, right, got == want, Day.money(got), e == null ? "0, because nothing was recorded that early" : Day.money(want) + ", recorded at " + time(e.getKey()))) return;
            }
        }
        if (day.seed != 1) return;
        Day.Goal fast = day.goal("Stores 200,000 prices and answers 200,000 questions in under 3 seconds");
        int n = 200_000;
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < n; i++) order.add(i);
        Collections.shuffle(order, day.random);
        Calls fresh = start(day, Calls.class);
        Integer wrong = big(day, fast, 3, "A year of prices, in no order, and 200,000 questions", () -> {
            for (int i : order) fresh.record(1000L + i * 10L, 2000 + i % 997);
            int bad = 0;
            for (int i : order) if (fresh.priceAt(1000L + i * 10L + 7) != 2000 + i % 997) bad++;
            return bad;
        });
        if (wrong != null) right.expect(wrong == 0, String.format("%,d of the answers were wrong", wrong));
    }
}
