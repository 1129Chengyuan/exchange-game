package exchange.levels.s8;

import exchange.core.Day;
import exchange.core.Level;
import java.util.List;
import java.util.Map;

public final class BadDay extends Level {
    @Override public String id() { return "8-2"; }
    @Override public String title() { return "When the market breaks"; }
    @Override public String problem() { return "Updates vanish, an exchange goes down, and fills arrive twice."; }
    @Override public List<String> skills() { return List.of("defensive code", "delegation", "sets", "streams"); }
    @Override public List<String> files() { return List.of("ExecutionSystem", "OrderTracker", "MarketView", "Router", "RiskGate", "Steady", "Follow", "Best"); }

    @Override public String brief() {
        return """
            The market crashes and everything goes wrong at once. The client still wants 20,000 shares in 40 minutes, and your system has to get them.

            ## What to write
            Five new methods in `ExecutionSystem`. `onMinute`, `onReport`, and `done` follow the same rules as in Opening day, but the world around them is worse. Your parts already know how to deal with most of this. The system has to tell them what happened.

            ## Lost updates: List<String> stale() and void onSnapshot(String venue, Snapshot snapshot)
            Sometimes an update never arrives. The game then calls `stale()`.
            - `stale()` returns the names of the exchanges whose view has noticed a gap, in any order, or an empty list.
            - The game then calls `onSnapshot` with the whole book of an exchange you listed. From then on that exchange isn't stale.

            ## Outages: void onDown(String venue) and void onUp(String venue)
            - After `onDown`, that exchange rejects everything. Don't send it any orders.
            - After `onUp`, it works again.

            ## The red button: void stop()
            After `stop()`, `onMinute` returns an empty list every time. Nobody expects the order to be finished on a day like that.

            ## Bad reports
            Reports can now arrive twice or in the wrong order, and an exchange that's too busy may reject an order. `done()` must still be right. Shares you didn't get have to be bought later, so the order still finishes on time.

            ## Your safety limits
            From now on, every order should pass `RiskGate.check` before it's sent, and one that's refused isn't sent. Give the gate limits that let a 20,000 share order through, even when a lot is left for the last minute.

            ## To pass
            - No order goes to an exchange that's down, and none is sent after `stop()`.
            - `stale()` lists an exchange as soon as it has missed an update.
            - `done()` is right after every minute.
            - Except on the day with the red button, all 20,000 shares are bought when the last minute ends.

            ## You can rely on
            - The last update of a minute is never the one that's lost, so a gap always shows before `stale()` is called.
            - Nothing is rejected in the last minute, except by an exchange that's down, and there are enough shares for sale to finish.
            """;
    }

    @Override public List<String> hints() {
        return List.of(
            "Most of the new methods are one line that passes the news to the right part. Which of your classes already knows about gaps, about outages, and about a stop button?",
            "An exchange that's down still has a view with old prices in it. Keep a `Set<String>` of the names that are down, skip them when you work out the best ask, and tell the `Router` too.",
            "For the gate: `new RiskGate(client.shares(), client.shares(), 20, 100)`. Call `lastPrice` with the best ask at the start of `onMinute`, and use `minute * 60_000L` as the time in `check`.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(row("[v for v in views if views[v].stale()]", "views.keySet().stream().filter(v -> views.get(v).stale()).toList()"),
            row("if not verdict.allowed: continue", "if (!verdict.allowed()) continue;"),
            row("minute * 60_000", "minute * 60_000L  // the L makes it a long"));
    }


    @Override public Map<String, List<Add>> adds() {
        return Map.of("ExecutionSystem", List.of(
            new Add("stale", """
                /** The exchanges whose view has missed an update, or an empty list. */
                public List<String> stale() {
                    return List.of();
                }
                """),
            new Add("onSnapshot", """
                /** A fresh copy of one exchange's order book. */
                public void onSnapshot(String venue, Snapshot snapshot) {
                }
                """),
            new Add("onDown", """
                /** This exchange stopped working. Orders sent there are rejected. */
                public void onDown(String venue) {
                }
                """),
            new Add("onUp", """
                /** This exchange works again. */
                public void onUp(String venue) {
                }
                """),
            new Add("stop", """
                /** The red button. Nothing may be sent after this. */
                public void stop() {
                }
                """)));
    }

    @Override public List<exchange.core.Cases.Case> cases() { return SystemTests.second(); }

    @Override public void play(Day day) throws Exception {
        Street.Trouble trouble = new Street.Trouble(true, day.seed == 3, false);
        Street.play(day, day.seed, trouble);
    }
}
