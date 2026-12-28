package exchange.levels.s3;

import exchange.core.Day;
import exchange.core.Level;
import java.util.List;

/** The class from the level before, with nothing new except that it has to be fast. */
public final class FastTape extends Level {
    @Override public String id() { return "3-3"; }
    @Override public String title() { return "Keeping up"; }
    @Override public String problem() { return "The market gets busy. 64,000 trades a minute go by, and your tape adds them all up again for every question."; }
    @Override public List<String> skills() { return List.of("sliding window", "running totals", "ArrayDeque", "Big-O"); }
    @Override public List<String> files() { return List.of("Tape"); }
    @Override public int limitSeconds() { return 14; }

    @Override public String brief() {
        return """
            Your tape gives the right answers, but it goes through its trades again for every question. The more trades there are, the longer each answer takes. This level is only about speed.

            ## What to change
            How `Tape` remembers its trades. There are no new methods, and all three must return exactly what they do now.

            Before you write any code, think about what changes between two questions: a few new trades arrive, and a few old ones no longer count. Everything else stays the same.

            ## How fast
            With 64,000 trades in the last minute, one call each to `trade`, `volume`, and `averagePrice` must take less than 3 µs together, on average. A µs is a millionth of a second. Going through all of those trades to answer a question takes far longer than that.
            First comes a normal day, where every answer must be right. Then the game measures the speed with 1,000 trades a minute, and doubles that up to 64,000. The graph shows the time. A fast tape stays nearly flat.

            ## You can rely on
            - Time never goes backwards. No `millis` or `now` is smaller than one from an earlier call to any of the three methods.
            - Several trades can have the same `millis`.
            """;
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

    @Override public List<exchange.core.Cases.Case> cases() { return TapeTests.all(); }

    @Override public void play(Day day) {
        LastMinute.listen(day);
        if (day.seed == 1 && day.ok()) LastMinute.rush(day);
    }
}
