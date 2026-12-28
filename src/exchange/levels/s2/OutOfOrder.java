package exchange.levels.s2;

import desk.Report;
import desk.Side;
import exchange.core.Day;
import exchange.core.Level;
import java.util.List;
import java.util.Map;

public final class OutOfOrder extends Level {
    private static final Report.Fill FIRST = new Report.Fill(7, 101, 2480, 100), LATE = new Report.Fill(7, 102, 2490, 50),
        LOST = new Report.Fill(7, 104, 2485, 20), STRANGE = new Report.Fill(5, 103, 2486, 30);

    @Override public String id() { return "2-2"; }
    @Override public String title() { return "Repeated, late, and lost"; }
    @Override public String problem() { return "Fills arrive twice or not at all, and finished orders come back to life."; }
    @Override public List<String> skills() { return List.of("HashSet", "state machines", "streams", "guarded cases"); }
    @Override public List<String> files() { return List.of("OrderTracker"); }

    static final List<Step> EXAMPLE = List.of(
        Step.sent(7, Side.BUY, "ACME", 2490, 400, "state(7) is SENT."),
        Step.on(FIRST, "The fill got here before Accepted. It counts, and state(7) is PARTLY_FILLED."),
        Step.on(new Report.Accepted(7), "Late. state(7) stays PARTLY_FILLED."),
        Step.on(FIRST, "Fill 101 again. It was counted already, so nothing changes."),
        Step.ask("filled(7)", t -> t.filled(7), "Not 200."),
        Step.on(new Report.Cancelled(7), "state(7) is CANCELLED."),
        Step.on(LATE, "It traded just before the cancel, so the shares count."),
        Step.ask("filled(7)", t -> t.filled(7), "100 + 50."),
        Step.ask("state(7)", t -> t.state(7), "A done order stays as it is."),
        Step.on(STRANGE, "We never sent an order 5. No position changes."),
        Step.on(STRANGE, "The same fill again, so it isn't kept a second time."),
        Step.ask("unknown()", t -> List.copyOf(t.unknown), "One report, even though it came twice."),
        Step.missing(List.of(FIRST, LOST, LATE, LOST), "We've counted 101 and 102. Fill 104 never arrived. It's in the list twice, and in the answer once."),
        Step.on(LOST, "The exchange sends the lost fill again. Now it counts."),
        Step.ask("filled(7)", t -> t.filled(7), "150 + 20."));

    @Override public String brief() {
        return """
            Real networks send messages twice, lose them, and deliver them in the wrong order. Count one fill twice and you'll believe you own shares that don't exist.

            ## What to write
            Change `on(report)` in your `OrderTracker` so that it gives the right answer whatever order the reports arrive in, and add two new methods, `unknown` and `missing`. Everything else keeps its meaning.

            ## When a report arrives
            1. If it's a `Fill` whose `fillId()` has arrived before, ignore it completely. Two fills with different ids are different trades, even if everything else about them is equal.
            2. If you never sent an order with the id `report.orderId()`, keep the report for `unknown()` and stop. It must not change any order or position.
            3. If it's a `Fill`, always count its shares and its money, whatever the order's state is.
            4. Then update the state, using the state the order was in before this report:

            If that state was `FILLED`, `CANCELLED`, or `REJECTED`, it never changes again. `left(id)` stays `0` too. For any other state:
            - `Accepted`: `SENT` becomes `ACCEPTED`. `ACCEPTED` and `PARTLY_FILLED` stay as they are.
            - `Fill`: the state becomes `FILLED` if all of the order's shares have now traded, otherwise `PARTLY_FILLED`. This also happens if `Accepted` hasn't arrived yet.
            - `Cancelled`: the state becomes `CANCELLED`.
            - `Rejected`: the state becomes `REJECTED`.

            ## List<Report> unknown()
            Every report you kept in step 2, in the order they arrived. An empty list if there are none. A person can then look into them. They might come from a program that ran before yours.

            ## List<Report.Fill> missing(List<Report.Fill> statement)
            Now and then the exchange sends a statement: a list of the fills it knows about. Compare it with yours, and return the fills you haven't counted.
            - Keep the order of the statement. If nothing is missing, return an empty list.
            - A fill can be in the statement more than once. In your answer it's there once, at its first place.
            - This only looks. It must not count anything, or change what `on` does later. After the call, the missing fills are sent to `on`, and that's when they count.

            ## Example
            These calls happen one after another on the same tracker. The trading day opens with the same reports.

            %s

            ## You can rely on
            - No two different fills have the same `fillId()`, even on different orders. A repeated fill is exactly the same as the first one.
            - Only fills are repeated. Fills never add up to more than `order.shares()`.
            - `sent(order)` is called before any report about that order.
            - Every fill in a statement is about an order you sent.
            - There are about 20 orders. Speed doesn't matter.
            """.formatted(Step.example(EXAMPLE));
    }

    @Override public List<String> hints() {
        return List.of(
            "Repeats first. Remember the id of every fill that arrives: `private final Set<Long> counted = new HashSet<>();`. `counted.add(x)` returns false when x was already there, so checking and remembering is one line at the top of `on`: `if (report instanceof Report.Fill f && !counted.add(f.fillId())) return;`",
            "Next, a list for strange reports: `private final List<Report> unknown = new ArrayList<>();`. If `orders.get(report.orderId())` is null, add the report to it and return.",
            "Split a fill into two steps. First add the shares and the money, always. Then `if (t.state.done()) return;`. Only after that comes the switch that changes the state.",
            "A case can carry a condition: `case Report.Accepted a when t.state == OrderState.SENT -> t.state = OrderState.ACCEPTED;`. The switch must still cover everything, so add a plain `case Report.Accepted a -> {}` below it.",
            "In `missing`, ask with `counted.contains(...)`, which changes nothing. As a stream: `statement.stream().filter(f -> !counted.contains(f.fillId())).distinct().toList()`. `distinct` works because two records with equal values are equal.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("seen = set()", "Set<Long> seen = new HashSet<>();"),
            row("if x in seen: return\nseen.add(x)", "if (!seen.add(x)) return;"),
            row("isinstance(report, Fill)", "report instanceof Report.Fill f"),
            row("case Accepted() if ok:", "case Report.Accepted a when ok -> ..."),
            row("pass", "{}"),
            row("[f for f in fills if f.id not in seen]", "fills.stream().filter(f -> !seen.contains(f.fillId())).toList()"),
            row("list(dict.fromkeys(xs))", "xs.stream().distinct().toList()"),
            row("list(self.items)", "List.copyOf(items)"));
    }

    @Override public Map<String, List<Add>> adds() {
        return Map.of("OrderTracker", List.of(
            new Add("unknown", """
                /** Reports about orders we never sent, as they arrived. A repeated fill is in it once. */
                public List<Report> unknown() {
                    return List.of();
                }
                """),
            new Add("missing", """
                /**
                 * The fills in the statement that we haven't counted, in its order, each one once.
                 * This only looks. It doesn't count them.
                 */
                public List<Report.Fill> missing(List<Report.Fill> statement) {
                    return List.of();
                }
                """)));
    }

    @Override public List<exchange.core.Cases.Case> cases() { return TrackerTests.second(); }

    @Override public void play(Day day) { Floor.play(day, EXAMPLE, true, 20); }
}
