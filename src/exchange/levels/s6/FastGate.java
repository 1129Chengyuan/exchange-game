package exchange.levels.s6;

import exchange.core.Day;
import exchange.core.Level;
import java.util.List;

/** The class from the level before, with nothing new except that it has to be fast. */
public final class FastGate extends Level {
    @Override public String id() { return "6-2"; }
    @Override public String title() { return "A gate that keeps up"; }
    @Override public String problem() { return "Your gate has let 64,000 orders through today, and it still looks at all of them for every new one."; }
    @Override public List<String> skills() { return List.of("sliding window", "ArrayDeque", "Big-O"); }
    @Override public List<String> files() { return List.of("RiskGate"); }
    @Override public int limitSeconds() { return 10; }

    @Override public String brief() {
        return """
            Your gate stops the right orders. But it remembers every order it ever let through, and counts through them again for each new one. By the afternoon, that takes too long. This level is only about speed.

            ## What to change
            How `RiskGate` applies the rate limit: at most `maxPerSecond` orders let through in the last 1,000 ms. Every answer must stay exactly the same.

            Which of the times you keep can still matter for the next order? Forget the others.

            ## How fast
            The gate runs all day, so old orders mustn't slow it down. After it has let 64,000 orders through, one `check` must take less than 4 µs on average. A µs is a millionth of a second.

            ## You can rely on
            - `millis` never goes backwards, but several orders can have the same time.
            - `stop` may be called from another thread than `check`.
            """;
    }

    @Override public List<String> hints() {
        return List.of(
            "Keeping the times of all orders makes each check slower as the day goes on. A time that's 1000 ms old never matters again, so throw it away. They arrive oldest first, so the ones to drop are always at the same end.",
            "Use an `ArrayDeque<Long>`: `while (!sent.isEmpty() && sent.peekFirst() <= millis - 1000) sent.pollFirst();`. Then `sent.size()` is the number of orders in the window. Add `millis` as the very last step before `return Verdict.OK`, so a refused order never gets in.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("d = deque()", "Deque<Long> d = new ArrayDeque<>();"),
            row("d.append(x)", "d.addLast(x);"),
            row("d.popleft()", "d.pollFirst()  // null when empty"),
            row("d[0]", "d.peekFirst()  // null when empty"),
            row("while d and d[0] <= t:", "while (!d.isEmpty() && d.peekFirst() <= t) { ... }"));
    }

    @Override public List<exchange.core.Cases.Case> cases() { return GateTests.all(); }

    @Override public void play(Day day) {
        GateDay.play(day, true);
    }
}
