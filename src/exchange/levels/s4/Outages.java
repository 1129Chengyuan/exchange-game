package exchange.levels.s4;

import desk.PriceLevel;
import desk.Side;
import desk.Slice;
import desk.VenueBook;
import exchange.core.Day;
import exchange.core.Day.Tone;
import exchange.core.Level;
import exchange.levels.s4.Answers.Session;
import exchange.levels.s4.Answers.Step;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import static exchange.levels.s4.Answers.*;

public final class Outages extends Level {
    @Override public String id() { return "4-4"; }
    @Override public String title() { return "Outages"; }
    @Override public String problem() { return "Harbor stops answering while it has 80 of your shares."; }
    @Override public List<String> skills() { return List.of("sets", "state between calls", "redesigning a class"); }
    @Override public List<String> files() { return List.of("Router"); }

    private static final List<Step> EXAMPLE = List.of(
        new Step.Route(300, "No results yet, so you count on every share shown. All 300 are now on their way."),
        new Step.Result(at(HARBOR, 200), 80, "Only 80 were really there. The other 120 need a place."),
        new Step.Result(at(NORTH, 100), 100, "All filled."),
        new Step.Reroute("Harbor shows 200, but it filled 80 of the 200 you asked for. Count on 200 * 80 / 200 = 80. The other 40 go to North."),
        new Step.Down("Harbor", "Those 80 shares may still trade there, so they don't need a place yet."),
        new Step.Reroute("All 120 shares are on their way, so there's nothing to send."),
        new Step.Result(at(NORTH, 40), 40, "All filled."),
        new Step.Result(at(HARBOR, 80), 30, "The late answer from Harbor. 50 shares need a place."),
        new Step.Reroute("Harbor is still down, so North gets them all."),
        new Step.Result(at(NORTH, 50), 50, "The whole order is filled: 80 + 100 + 40 + 30 + 50 = 300."),
        new Step.Up("Harbor", "It works again. Its results still count."),
        new Step.Route(100, "A new order. Harbor filled 80 + 30 of 200 + 80 shares, so count on 200 * 110 / 280, which rounds down to 78."));


    @Override public String brief() {
        return """
            Sometimes an exchange stops working while it has your order. Did those shares trade or not? Until you know, you can't buy them again, or the client may end up with too many. The rest of the order still has to get done.

            ## What to write
            Your `Router` gets three new methods: `down`, `up`, and `reroute`.
            - `route` starts a new order and returns slices. Each slice is now on its way.
            - `result` is called once for every slice you returned, in any order, sometimes much later.
            - `reroute` may be called at any time, to place shares that still need a place. Its slices get results too.
            - `down` and `up` may be called at any time.
            - Every slice gets its result before `route` starts the next order.

            ## void down(String venue) and void up(String venue)
            - After `down`, that exchange has stopped working. Return no slices for it, even though it's still in `books`.
            - After `up`, it works again. It keeps its remembered results.
            - `down` does nothing if it's already down, and `up` does nothing if it isn't.

            ## List<Slice> reroute(List<VenueBook> books)
            Continues the current order, the one from the last `route`, with the same side and limit but new `books`. It returns slices for the shares that need a place, chosen by all the same rules as in `route`, including how many shares to count on. At any moment, each share of the order is in one of three states:
            - Filled, because a `result` said so. It's finished.
            - On its way, because it's in a slice you returned and that slice has no result yet. Never send it again, not even if its exchange went down. It may have traded, and then you'd buy too many.
            - Needs a place, which is all the rest: shares you couldn't place, and shares that a `result` said weren't filled.

            Return an empty list if no shares need a place, or if `route` has never been called.

            ## Example
            These calls happen one after another on the same `Router`. The trading day opens with them. `books` never changes here:

            %s

            %s

            ## You can rely on
            - `asked.shares()` is always at least 1.
            - There are 10 orders, and each book has only a few prices, so speed doesn't matter here.
            """.formatted(String.join("\n", BOOKS.stream().map(Venues::bullet).toList()), example(EXAMPLE));
    }

    @Override public List<String> hints() {
        return List.of(
            "For `reroute` you don't need to follow every slice. One number is enough: how many shares need a place. Which calls make it smaller, and which make it bigger?",
            "`route` sets that number to `shares`. Every slice you return subtracts its shares. `result` adds `asked.shares() - filled` back. `down` doesn't touch it, because those shares are still on their way.",
            "`route` and `reroute` do the same work. Let `route` store the side, the limit, and the number of shares in fields, and then `return reroute(books);`. Keep the exchanges that are down in a `Set<String>` and skip them in that one loop.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("down = set()", "private final Set<String> down = new HashSet<>();"),
            row("down.discard(v)", "down.remove(v);"),
            row("if v in down: continue", "if (down.contains(v)) continue;"),
            row("self.limit = limit", "this.limit = limit;"));
    }

    @Override public Map<String, List<Add>> adds() {
        return Map.of("Router", List.of(
            new Add("down", """
                /** This exchange has stopped working. Return no slices for it until it's up again. */
                public void down(String venue) {
                }
                """),
            new Add("up", """
                /** This exchange works again. */
                public void up(String venue) {
                }
                """),
            new Add("reroute", """
                /**
                 * Finds a place for the shares of the current order that need one: not filled, and not
                 * on their way in a slice without a result. Same side and limit as the last route.
                 * Returns an empty list if there are none, or if there has been no order yet.
                 */
                public List<Slice> reroute(List<VenueBook> books) {
                    return List.of();
                }
                """)));
    }

    @Override public List<exchange.core.Cases.Case> cases() { return RouterTests.outages(); }

    @Override public void play(Day day) {
        // A router that hasn't had an order yet must return an empty list.
        Venues.Calls fresh = day.call(Venues.Calls.class, day.createNamed("fresh", "Router"));
        day.unwatch("fresh");
        Session s = new Session(day, true);
        for (Step step : EXAMPLE) s.play(step);
        s.finish();
        outages(s);
        day.event("A new Router is asked to reroute before it has had any order");
        Venues.compare(day, fresh.reroute(BOOKS), List.of(), Side.BUY, 0, 0, s.best, s.safe);
    }

    private static void outages(Session s) {
        Day day = s.day;
        day.chart("This order", Day.Unit.SHARES, "filled", "on the way", "ordered");
        for (int i = 0; i < 10; i++) {
            s.route();
            String broken = s.busy();
            switch (i % 5) {
                case 0 -> { // down with your shares, and the answer comes late
                    s.down(broken);
                    s.reroute();
                    s.results();
                    s.reroute();
                    s.late(broken);
                    s.reroute();
                    s.up(broken);
                }
                case 1 -> { // down after answering, and still down for the next order
                    s.results();
                    s.down(broken);
                    s.reroute();
                    s.down(broken);
                }
                case 2 -> { // two exchanges down at once; one comes back while the order is running
                    s.down(broken);
                    s.results();
                    s.reroute();
                    for (String v : Venues.NAMES) if (s.ref.down.contains(v)) { s.late(v); s.up(v); }
                    s.reroute();
                    s.up(broken);
                }
                case 3 -> { // asked twice before any result: nothing may be sent twice
                    s.reroute();
                    s.results();
                    s.reroute();
                }
                default -> { // it comes back before it answers
                    s.down(broken);
                    s.up(broken);
                    s.reroute();
                }
            }
            s.results();
            for (String v : Venues.NAMES) s.late(v);
            day.line(Tone.FACT, "Done with this order: " + s.filled + " of " + s.shares + " filled");
        }
    }
}
