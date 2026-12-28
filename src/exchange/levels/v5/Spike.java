package exchange.levels.v5;

import exchange.core.Day;
import exchange.core.Level;
import java.util.List;
import java.util.Map;

public final class Spike extends Level {
    @Override public String id() { return "v5-2"; }
    @Override public String title() { return "The volatility spike"; }
    @Override public String problem() { return "Bad news. ACME falls 7%, half the quotes disappear, orders are refused, and we're in the middle of four packages."; }
    @Override public List<String> skills() { return List.of("defensive code", "late and repeated messages", "changing a working system", "several sources for one number"); }
    @Override public List<String> files() { return WholeDesk.FILES; }
    @Override public String folder() { return "volatility"; }
    @Override public int limitSeconds() { return 10; }

    @Override public String brief() {
        return """
            Yesterday was a good day. Today is the kind that ends hedge funds. Your desk has to get through it without a loose leg, without hedging twice, and without losing count.

            ## What's different
            - **Empty quotes.** A bid or an ask can be 0 for a while, and for one unlucky leg, for a very long while.
            - **Refused orders.** `onOption` can bring `Refused`. Nothing of that order traded.
            - **Late news about hedges.** Reports for `onHedge` can arrive several moments later. The same fill can come twice, and a fill can come after its order was cancelled. `hedge()` is called again before they arrive.
            - **Legs that don't come.** If a request's legs are uneven, you now have to finish or undo them within a reasonable time. The game counts the moments in which a request is uneven, none of its orders is open, and either way out was possible at the prices shown. At 14 in a row, you've failed. Your `repair` was made for this, and calling it after 3 uneven moments works well.

            An undo is an order on the other side of a leg, for no more contracts than you have of it. After an undo, the request doesn't have to be completed. Its remaining packages must still be even.

            For `request`, a package that was undone still counts as if it were complete.

            ## void stop()
            The red button. From now on, refuse every request and don't begin new packages. Uneven legs still have to be finished or undone, and hedging goes on.

            ## List<Delivery> expire(int day, int close)
            After the market closed, options that expire on or before `day` are settled at the share price `close`, exactly as in `OptionBook.expire`. Return the same list.

            The shares from deliveries belong to us like all others. They count in `shares()`, `profit()`, and our delta. The settled options don't count any more, also not for `request`. The next moment is on another day, with new quotes for the options that are left.

            ## To pass
            - Everything from the last level still holds, except where this page says something else.
            - At the end of day 1, all legs are even, and every request without an undo is complete.
            - After the expiry, the desk gets back to neutral.

            ## Example
            How one leg goes wrong, for 8 packages of [BUY 1 C100, SELL 1 C105]:

            ```example
            options()
            => [SELL 5 C105 at 98]
            It trades in full, and then ACME falls.

            options()
            => [BUY 5 C100 at 240]
            onOption(Refused: "Too busy")

            options()
            => [BUY 5 C100 at 251]
            Again nothing trades. That's three uneven moments.

            options()
            => [BUY 5 C105 at 44]
            Undo. Buying C105 back is better than finishing.

            onOption(Fill of 5), onOption(Done)
            The legs are even, and this request begins nothing new.
            ```

            ## You can rely on
            - Reports about option orders still arrive before the next step.
            - There's an ask and a bid for every option again before the day ends, and prices are good enough to complete what you didn't undo.
            - `expire` is called when no option order is open.
            """;
    }

    @Override public List<String> hints() {
        return List.of(
            "Run it before you change anything. Much of this day already works if your parts passed their own levels: `Hedger` handles late and repeated reports, and `LegWorker` handles refusals. The log shows what doesn't.",
            "Money from hedges is the trap. The hedger ignores a repeated fill, but does your desk's own cash? Compare `hedger.shares()` before and after `hedger.on(report)`: if nothing changed, no money moved.",
            "To know when to call `repair`, count for each worker how many moments in a row it was uneven. The desk can't see that today, so give `LegWorker` a small public method, such as `boolean even()`. Changing your own classes is part of this level.",
            "Keep the count next to its worker. A small `private static class Job { LegWorker worker; int unevenFor; }` is clearer than two lists that have to stay in step.",
            "For `stop`, the worker has to know that it may not begin anything new, but it must still finish uneven legs. You already have a field for exactly that: `gaveUp`. A public method that sets it is enough.",
            "Shares now come from two places: `hedger.shares()` and `book.shares(stock)`. The hedger only knows its own, so add the delivered ones to the delta you give it.",
            "On expiry, the exposure must forget the settled options: `exposure.position(contract, 0)`. The gate must forget what was promised, not what was filled. So remember the promised contracts yourself, or give the gate a new method that sets a position to 0.");
    }

    @Override public Map<String, List<Add>> adds() {
        return Map.of("VolatilityDesk", List.of(
            new Add("stop", """
                    /** The red button. No new requests or packages, but uneven legs and hedges still need care. */
                    public void stop() {
                    }
                """),
            new Add("expire", """
                    /** Settles the options that end on or before this day. Returns the share trades it caused. */
                    public List<Delivery> expire(int day, int close) {
                        return List.of();
                    }
                """)));
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("before = hedger.shares\nhedger.on(r)\ntraded = hedger.shares - before", "int before = hedger.shares();\nhedger.on(report);\nint traded = hedger.shares() - before;"),
            row("job.uneven = 0 if even else job.uneven + 1", "job.uneven = even ? 0 : job.uneven + 1;"),
            row("for c in [c for c in d if c.expiry <= day]:", "d.keySet().removeIf(c -> c.expiry() <= day);"));
    }

    @Override public List<exchange.core.Cases.Case> cases() { return DeskTests.second(); }

    @Override public void play(Day day) { DeskDay.play(day, true, false); }
}
