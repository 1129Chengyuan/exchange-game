package exchange.levels.jobs;

import exchange.core.Day;
import exchange.core.Day.Tone;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class BusiestStretch extends Job {
    BusiestStretch() { super(5, "The busiest moment", "BusiestWindow"); }
    @Override public String problem() { return "The computers must survive the busiest second of the day, and nobody knows how busy that was."; }
    @Override public List<String> skills() { return List.of("sliding window", "arrays", "long"); }

    private record Request(long[] times, int[] shares, long window, String why) {}

    private static final List<Request> EXAMPLES = List.of(
        new Request(new long[] {100, 900, 1050, 1100}, new int[] {200, 300, 400, 500}, 1000, "The last three trades fit: 1100 - 900 is less than 1000, and 300 + 400 + 500 = 1200. The trade at 100 is exactly 1000 before the one at 1100, so it doesn't fit with it."),
        new Request(new long[] {500, 500, 700}, new int[] {100, 200, 250}, 100, "The two trades at 500 fit together. The one at 700 is alone, with 250."),
        new Request(new long[] {}, new int[] {}, 1000, "No trades."));

    private static List<Shown> shown() {
        return EXAMPLES.stream().map(r -> new Shown("busiest(" + braces(Arrays.toString(r.times)) + ", " + braces(Arrays.toString(r.shares)) + ", " + r.window + ")", right(r.times, r.shares, r.window), r.why)).toList();
    }

    private static String braces(String s) { return s.replace('[', '{').replace(']', '}'); }

    @Override public String brief() {
        return """
            Finn is buying computers for an exchange, and they must cope with the busiest moment there has ever been. Find the most shares that ever traded within one stretch of time.

            ## What to write
            Finish `busiest(times, shares, window)` in the class `BusiestWindow`. Each call stands alone.

            - `times[i]` is when trade number `i` happened, in milliseconds.
            - `shares[i]` is how many shares it was for.
            - `window` is how long the stretch of time is, in milliseconds.

            ## The rules
            A set of trades fits in one window if the last one happened less than `window` milliseconds after the first one. If they're exactly `window` apart, they don't fit together.

            ## What to return
            The largest number of shares you can get by adding up trades that fit in one window. If there are no trades, return `0`.

            ## Example
            Each call stands alone. These are also the first requests in the log.

            %s

            ## You can rely on
            - Both arrays have the same length, which can be 0.
            - `times` is sorted, earliest first. Several trades can have the same time.
            - `window` and every number of shares are at least 1.
            - The answer can be too big for an `int`, so add up in a `long`.
            - With 400,000 trades, many thousands of which fit in one window, it must take less than 2 seconds. Adding up every window from scratch is too slow.
            """.formatted(example(shown()));
    }

    @Override public List<String> hints() {
        return List.of(
            "Think of each trade in turn as the last one in its window. Which earlier trades still fit with it?",
            "As the last trade moves on by one, some of the earliest ones may no longer fit. Trades that dropped out never come back. So you need one index for the first trade that still fits, and it only ever moves forward.",
            "Don't add up the window again each time. Keep a running total: add the new trade, and subtract the ones that drop out.",
            "In a loop over `last`: `total += shares[last];`, then `while (times[last] - times[first] >= window) total -= shares[first++];`, then `best = Math.max(best, total);`.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("len(times)", "times.length"),
            row("best = max(best, total)", "best = Math.max(best, total);"),
            row("total -= shares[first]; first += 1", "total -= shares[first++];"),
            row("total = 0", "long total = 0;  // an int stops at about 2 billion"));
    }

    @Override String code() {
        return """
            import java.util.*;

            public class BusiestWindow {

                /**
                 * The most shares from trades that are all less than window milliseconds apart.
                 * times is sorted. Returns 0 if there are no trades.
                 */
                public long busiest(long[] times, int[] shares, long window) {
                    return 0;
                }
            }
            """;
    }

    interface Calls { long busiest(long[] times, int[] shares, long window); }

    @Override public List<exchange.core.Cases.Case> cases() { return JobTests.busiestWindow(); }

    @Override public void play(Day day) {
        Calls you = start(day, Calls.class);
        Day.Goal right = day.goal("Finds the busiest stretch");
        for (int i = 0; i < 45; i++) {
            Request known = i < EXAMPLES.size() ? EXAMPLES.get(i) : null;
            int n = known != null ? known.times.length : 1 + (i - 3) / 2;
            long window = known != null ? known.window : 100 * day.random.nextInt(1, 30);
            long[] times = new long[n];
            int[] shares = new int[n];
            long t = 0;
            for (int k = 0; k < n; k++) {
                times[k] = known != null ? known.times[k] : (t += 100L * day.random.nextInt(0, day.random.nextInt(4) == 0 ? 20 : 5));
                shares[k] = known != null ? known.shares[k] : 100 * day.random.nextInt(1, 10);
            }
            long want = right(times, shares, window);
            day.event("The busiest " + window + " ms of " + count(n, "trade"));
            day.led(Tone.PLAIN, "WINDOW " + window, n + " TRADES");
            List<String> all = new ArrayList<>();
            for (int k = 0; k < n; k++) all.add(shares[k] + " at " + times[k]);
            if (n > 0) day.line(Tone.DIM, "Trades: " + list(all));
            long got = you.busiest(times.clone(), shares.clone(), window);
            if (!answer(day, right, got == want, String.format("%,d", got), String.format("%,d", want))) return;
        }
        if (day.seed != 1) return;
        Day.Goal fast = day.goal("Gets through 400,000 trades in under 2 seconds");
        int n = 400_000;
        long[] times = new long[n];
        int[] shares = new int[n];
        for (int k = 0; k < n; k++) { times[k] = k * 60L + day.random.nextInt(60); shares[k] = 10_000 * day.random.nextInt(1, 20); }
        long window = 8_000_000, want = right(times, shares, window);
        Long got = big(day, fast, 2, "A record day: 400,000 trades, and a window of more than two hours", () -> you.busiest(times, shares, window));
        if (got != null) answer(day, right, got == want, String.format("%,d", got), String.format("%,d", want));
    }

    /** With a sum up to each trade, any stretch is one subtraction. */
    private static long right(long[] times, int[] shares, long window) {
        long[] before = new long[times.length + 1];
        for (int i = 0; i < times.length; i++) before[i + 1] = before[i] + shares[i];
        long best = 0;
        for (int from = 0, to = 0; from < times.length; from++) {
            while (to < times.length && times[to] < times[from] + window) to++;
            best = Math.max(best, before[to] - before[from]);
        }
        return best;
    }
}
