package exchange.levels.v5;

import exchange.core.Day;
import exchange.core.Level;
import java.util.List;
import java.util.Map;

public final class MorningAfter extends Level {
    @Override public String id() { return "v5-3"; }
    @Override public String title() { return "Dead in the middle"; }
    @Override public String problem() { return "The program dies with half a package bought and hedges on their way. When it comes back, it thinks we own nothing."; }
    @Override public List<String> skills() { return List.of("rebuilding state from events", "static factory methods", "write first, then act", "sealed types and switch"); }
    @Override public List<String> files() { return WholeDesk.FILES; }
    @Override public String folder() { return "volatility"; }
    @Override public int limitSeconds() { return 10; }

    @Override public String brief() {
        return """
            The last piece. It's the same rough day as before, and your own program dies four times. Everything in memory is lost: positions, open orders, requests, and which packages were given up. Only a log survives. The market doesn't wait, so the new program has to carry on exactly where the old one stopped.

            ## What to write
            Two new methods in `VolatilityDesk`: `start` and `unanswered`. Everything else keeps its meaning.

            ## static VolatilityDesk start(DeskRules rules, Model model, DeskLog log)
            The game now calls this and never your constructor: once in the morning, and once after each crash, with the same log.
            - `log.all()` has every event that you added before, oldest first. On a new day it's empty.
            - Return a desk that knows everything the log says. `position`, `shares`, and `unanswered` must be right immediately.
            - It's your job to add events while the desk runs. `DeskEvent` has a record for everything that needs to be remembered. You can only find out later what you added.

            The program can die right after `options()` or `hedge()` returns. By then, the exchanges have your orders.

            ## List<Long> unanswered()
            The ids of option orders that aren't over, lowest first. The game asks right after `start`. Then the exchanges send the reports for exactly those orders.

            Reports about hedges that you haven't heard yet still arrive too, whenever they're ready.

            ## After a crash, in this order
            1. `start`, then `unanswered`, `position`, and `shares`.
            2. `onShares`, and then `onQuote` with the last quote of each option that had both a bid and an ask. After that, `onQuote` with the newest quotes.
            3. The reports that hadn't arrived yet, and the day goes on.

            ## To pass
            Everything that had to be true in the last level, before and after each crash. Order ids from before a crash must not be used again.

            ## Example
            The log after a crash in the middle of a package:

            ```example
            Requested(8 of [BUY 1 C100, SELL 1 C105])
            Sent(request 0, order 1000000: SELL 5 C105 at 98)
            Heard(Fill(order 1000000, 98, 5))
            Heard(Done(order 1000000))
            Sent(request 0, order 1000001: BUY 5 C100 at 285)

            start(rules, model, log)

            position(C105)
            => -5

            unanswered()
            => [1000001]
            It was sent, and we never heard back.

            onOption(Fill(1000001, 285, 5))
            onOption(Done(1000001))

            options()
            => [SELL 3 C105 at 97 (id 1000002)]
            5 of 8 are complete, so 3 are left. The id is new.
            ```

            ## You can rely on
            - The log never loses an event, and the program never dies while adding one.
            - You never hear the same report about an option order twice, not even after a crash.
            """;
    }

    @Override public List<String> hints() {
        return List.of(
            "Rebuilding is living the day again, but only the parts that can't be known otherwise. So the best rebuild uses the same methods as the real day. If `onOption` updates the book and the worker, the replay should end up in the same code.",
            "Split each action in two: one half adds the event to the log, and the other changes the state. The real day does both, in this order: log first, then state, then return. The replay only does the second half. If the replay also added to the log, it would double with each crash.",
            "One `private void apply(DeskEvent event)` with a `switch` over all seven records can be the only place that changes the state. Then `onOption(report)` is just `record(new DeskEvent.Heard(report))`, and `record` is `log.add(event); apply(event);`.",
            "`options()` and `hedge()` are different: your worker and hedger already changed when they made the order. In a replay, they must learn about an order that they don't remember making. Give both a new method, such as `resume(order)`, which stores the order as open and moves the next id past it.",
            "In `LegWorker.resume`, the contract tells you the leg. If the order's side isn't the leg's side, it was an undo, so the worker had given up. That's how `gaveUp` survives without an event of its own.",
            "Prices aren't in the log. So the replay mustn't use quotes, volatilities, or `profit`. Check that your gate, your exposure, and your book can take positions before they've heard any price.",
            "`unanswered` is every order you know from `Sent` without a `Done` or `Refused`. A `TreeMap<Long, OptionOrder>` or a sorted list of ids gives the right order.");
    }

    @Override public Map<String, List<Add>> adds() {
        return Map.of("VolatilityDesk", List.of(
            new Add("start", """
                    /** Starts the desk, or starts it again after a crash. The log has everything that was added before. */
                    public static VolatilityDesk start(DeskRules rules, Model model, DeskLog log) {
                        return new VolatilityDesk(rules, model);
                    }
                """),
            new Add("unanswered", """
                    /** Ids of the option orders that aren't over, lowest first. */
                    public List<Long> unanswered() {
                        return List.of();
                    }
                """)));
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("@staticmethod\ndef start(...):", "public static VolatilityDesk start(...) {\n    VolatilityDesk desk = new VolatilityDesk(...);\n    ...\n    return desk;\n}"),
            row("match event:\n    case Sent(request, order):", "switch (event) {\n    case DeskEvent.Sent s -> resume(s.request(), s.order());\n    ...\n}"),
            row("next_id = max(next_id, order.id + 1)", "nextId = Math.max(nextId, order.id() + 1);"),
            row("sorted(open_orders)", "new ArrayList<>(new TreeSet<>(open.keySet()))"));
    }

    @Override public List<exchange.core.Cases.Case> cases() { return DeskTests.third(); }

    @Override public void play(Day day) { DeskDay.play(day, true, true); }
}
