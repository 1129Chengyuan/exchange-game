package exchange.levels.s5;

import static exchange.core.Script.callAs;

import desk.MarketState;
import exchange.core.Cases.Case;
import exchange.core.Script;
import exchange.core.Script.Call;
import java.util.Arrays;
import java.util.List;

/** The small tests for Follow, for 5-2. next is called once for each minute from the first, as in the game. */
final class FollowTests {
    private FollowTests() {}

    /** An answer that's off by 1 share is accepted, as the brief says. */
    private static final class Near {
        final int shares;
        Near(int shares) { this.shares = shares; }
        @Override public boolean equals(Object o) { return o instanceof Near n && Math.abs((long) shares - n.shares) <= 1; }
        @Override public int hashCode() { return 0; }
        @Override public String toString() { return "" + shares; }
    }

    /** What the market says at the start of one minute. */
    private record Minute(int done, int marketVolume) {}

    private static Case test(String name, int target, int[] typical, Minute... minutes) {
        Call[] calls = new Call[minutes.length];
        for (int i = 0; i < minutes.length; i++) {
            Minute m = minutes[i];
            String created = i > 0 ? "" : "new Follow(new int[] {" + String.join(", ", Arrays.stream(typical).mapToObj(String::valueOf).toList()) + "}).";
            calls[i] = callAs(String.format("%snext(minute=%d, minutes=%d, done=%d, target=%d, marketVolume=%d)", created, i, typical.length, m.done, target, m.marketVolume),
                "next", new MarketState(i, typical.length, m.done, target, 2498, 2500, 5000, m.marketVolume));
        }
        // Each class gets its own array, because a player may change it.
        return Script.fresh("Follow", () -> new Object[] {typical.clone()}).compare("next", n -> new Near((Integer) n)).test("next", name, calls);
    }

    private static Minute at(int done, int marketVolume) { return new Minute(done, marketVolume); }

    static List<Case> all() {
        int[] even = {100, 100, 100, 100};
        return List.of(
            test("Every minute is usually the same", 1000, even, at(0, 0)),
            test("Less in a minute that's usually quiet", 1000, new int[] {100, 300}, at(0, 0)),
            test("Volume from before the order doesn't count", 1000, even, at(0, 900), at(250, 100)),
            test("A normal day, up to the last minute", 1000, even, at(0, 0), at(250, 100), at(500, 100), at(750, 100)),
            test("News: 700 traded instead of 100", 1000, even, at(0, 0), at(250, 700)),
            test("Volume adds up over the minutes", 1000, even, at(0, 0), at(250, 700), at(800, 100)),
            test("Only 100 of the 250 were for sale", 1000, even, at(0, 0), at(100, 100)),
            test("Ahead when the market is quiet", 1000, new int[] {600, 100, 300}, at(0, 0), at(600, 100), at(600, 100)),
            test("Numbers too big for an int", 60_000, new int[] {50_000, 50_000}, at(0, 0), at(30_000, 50_000)));
    }
}
