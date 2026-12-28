package exchange.levels.s5;

import desk.MarketState;
import desk.Strategy;
import exchange.core.Cases.Case;
import exchange.core.PlayerError;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.util.List;
import java.util.function.IntUnaryOperator;

/**
 * The small tests for Best, for 5-3. Every player's Best answers differently, so these only check what holds for all of
 * them: never less than 0 or more than what's left, and everything is bought at the end. The brief promises that every
 * order is for 60,000 shares in 90 minutes, so these are too. Slippage is only measured by a full run.
 */
final class BestTests {
    private BestTests() {}

    private static final int MINUTES = 90, TARGET = 60_000;

    /** An answer in the first minute. Each one that can be bought is as good as another. */
    private record Answer(int shares, String text) {
        Answer(int shares) { this(shares, "" + shares); }
        boolean good() { return shares >= 0 && shares <= TARGET; }
        @Override public boolean equals(Object o) { return o instanceof Answer a && good() && a.good(); }
        @Override public int hashCode() { return 0; }
        @Override public String toString() { return text; }
    }

    /** The usual volume, busier towards the close. */
    private static int[] typical() {
        int[] out = new int[MINUTES];
        for (int i = 0; i < MINUTES; i++) out[i] = 5000 + 100 * i;
        return out;
    }

    private static Strategy create() throws Exception {
        try {
            Constructor<?> k = Class.forName("Best").getDeclaredConstructor(int[].class);
            k.setAccessible(true);
            return (Strategy) k.newInstance((Object) typical());
        } catch (InvocationTargetException e) { throw new PlayerError(e.getCause()); }
        catch (NoSuchMethodException e) { throw new PlayerError(new NoSuchMethodException("Best needs a constructor taking an int[]")); }
    }

    private static MarketState now(int minute, int done, int ask, int askShares) {
        return new MarketState(minute, MINUTES, done, TARGET, ask - 2, ask, askShares, 5000 + 100 * Math.max(0, minute - 1));
    }

    private static Case first() {
        return new Case("next", "The first minute", log -> {
            Strategy you = create();
            log.call("next", "next(minute=0, minutes=90, done=0, target=60000, ask=2500, askShares=100000)", () -> new Answer(you.next(now(0, 0, 2500, 100_000))), new Answer(0, "from 0 to 60000"));
        });
    }

    /** A whole order. The last minute always has enough shares for sale. */
    private static Case order(String name, String text, IntUnaryOperator ask, IntUnaryOperator askShares) {
        return new Case("next", name, log -> {
            Strategy you = create();
            log.call("next", "next(now) in each of the 90 minutes, " + text, () -> {
                int done = 0;
                for (int i = 0; i < MINUTES; i++) {
                    int offered = i == MINUTES - 1 ? 100_000 : askShares.applyAsInt(i), left = TARGET - done, n = you.next(now(i, done, ask.applyAsInt(i), offered));
                    if (n < 0 || n > left) return String.format("%d in minute %d, with %d left", n, i, left);
                    done += Math.min(n, offered);
                }
                return bought(done);
            }, bought(TARGET));
        });
    }

    private static String bought(int shares) { return String.format("%d of %d bought in total", shares, TARGET); }

    static List<Case> all() {
        return List.of(
            first(),
            order("The price never moves", "with ask always 2500", i -> 2500, i -> 100_000),
            order("The price keeps rising", "with ask 2500, 2501, 2502, and so on", i -> 2500 + i, i -> 100_000),
            order("The price keeps falling", "with ask 2500, 2499, 2498, and so on", i -> 2500 - i, i -> 100_000),
            order("Almost nobody sells until the end", "with askShares 200 until the last minute", i -> 2500, i -> 200));
    }
}
