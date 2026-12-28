package exchange.levels.s8;

import exchange.core.Day;
import exchange.core.Level;
import java.util.List;
import java.util.Map;

public final class OpeningDay extends Level {
    @Override public String id() { return "8-1"; }
    @Override public String title() { return "Opening day"; }
    @Override public String problem() { return "Your first client wants 20,000 shares. All your parts work, but nothing connects them."; }
    @Override public List<String> skills() { return List.of("composition", "constructors", "maps", "putting it together"); }
    @Override public List<String> files() { return List.of("ExecutionSystem", "OrderTracker", "MarketView", "Router", "RiskGate", "Steady", "Follow", "Best"); }

    @Override public String brief() {
        return """
            A client wants 20,000 shares of ACME in 40 minutes. Three exchanges sell it. You've built every part you need, so now build the program that uses them.

            ## What to write
            Finish `ExecutionSystem`. The game creates one with `new ExecutionSystem(client, fees)` and calls its methods. Your other classes are there to use: `MarketView`, `Router`, `OrderTracker`, `RiskGate`, and your strategies. Nobody but you calls them now.

            - `client` says what to buy, the highest price allowed, and how many minutes there are.
            - `fees` has the name of every exchange and its fee, in tenths of a cent for each share.

            ## What happens each minute
            1. Each exchange sends the changes to its order book. That's one call to `onUpdate(venue, update)` for each change. The first minute's updates build the whole book from nothing.
            2. The game calls `onMinute(minute, marketVolume)` once. You return the orders to send now.
            3. The exchanges trade what they can right away, at your price or better, and cancel the rest. You hear about it through `onReport(report)`, one call for each report. All of them arrive before the next minute starts.
            4. The game calls `done()`.

            ## List<ChildOrder> onMinute(int minute, int marketVolume)
            Decide how many shares to buy this minute and where. Return one `ChildOrder` for each order, or an empty list to wait. Every order must follow these rules:
            - It's a BUY for `client.stock()`, for 1 share or more. The trader name can be anything.
            - Its price is `client.limit()` or less.
            - Its id has never been used before.
            - Its venue is one of the names in `fees`.
            - `done()` plus all the shares you're asking for now is never more than `client.shares()`.

            `marketVolume` is how many shares everyone else traded in the last minute. In minute 0 it's the usual volume for that minute.

            ## int done()
            Returns how many shares you've bought so far, counting every fill you've been told about.

            ## What your parts need from you
            - A `MarketView` only knows one exchange.
            - A strategy needs a `MarketState`. Its `bid` and `ask` are the best over all exchanges. Its `askShares` is how many shares are for sale at that ask, on all exchanges together.
            - The `Router` needs a `VenueBook` for each exchange. The best 5 prices on each side are plenty.
            - `RiskGate` can wait until the next level.

            ## To pass
            Every order follows the rules, `done()` is right after every minute, and you've bought exactly `client.shares()` when the last minute ends.

            ## Example
            A tiny client order: `new ClientOrder("ACME", 300, 2560, 1, new int[] {900})`. That's 300 shares in a single minute. The fees are 3 for NORTH and 1 for EAST.

            ```example
            onUpdate("NORTH", new Update(1, Side.SELL, 2500, 200))
            200 shares are for sale at 2500 in NORTH.

            onUpdate("EAST", new Update(1, Side.SELL, 2500, 200))
            The same in EAST, where the fee is lower.

            onMinute(0, 900)
            => order 1: EAST, 200 at 2500. order 2: NORTH, 100 at 2500
            It's the last minute, so the strategy asks for all 300. The router takes the cheaper exchange first.

            onReport(new Report.Accepted(1))
            EAST has order 1.

            onReport(new Report.Fill(1, 1, 2500, 200))
            Order 1 traded in full.

            done()
            => 200
            NORTH hasn't answered yet.
            ```

            ## You can rely on
            - Nothing goes wrong today. No update or report is lost, repeated, or late, and every order is accepted.
            - In the last minute there are always enough shares for sale to finish the order, within the client's limit.
            """;
    }

    @Override public List<String> hints() {
        return List.of(
            "Work through one minute on paper first. Updates change what you know, onMinute asks three questions (how many shares, which exchanges, which ids), and reports change what you own. Each of your parts answers one of those.",
            "Start with the simplest strategy, `Steady`. It spreads what's left evenly over the time left, so it always finishes. You can swap in another later by changing one line.",
            "Fields: the client order, the fees, a `Map<String, MarketView>` with one view for each exchange, one `Router`, one `OrderTracker`, one `Strategy`, and a `long` for the next id. Fill the map in the constructor by looping over `fees.keySet()`. A `LinkedHashMap` keeps the exchanges in a fixed order.",
            "Split `onMinute` into private methods: one builds the `MarketState`, one builds the `List<VenueBook>`, and the rest loops over the slices from `router.route(Side.BUY, shares, client.limit(), books)` and makes a `ChildOrder` from each.",
            "Call `tracker.sent(order)` for every order before you return it, or the tracker won't know the order its reports are about.",
            "You started with nothing and only buy, so `done()` is `tracker.position(client.stock())`.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(row("self.views = {v: MarketView() for v in fees}", "for (String v : fees.keySet()) views.put(v, new MarketView());"),
            row("next_id += 1", "nextId++;"),
            row("for name, view in views.items():", "for (Map.Entry<String, MarketView> e : views.entrySet()) { e.getKey(); e.getValue(); }"),
            row("min(v.best for v in views)", "Loop with a running minimum, or views.values().stream().mapToInt(MarketView::bestAsk).filter(p -> p > 0).min()"));
    }


    @Override public Map<String, String> starter() {
        return Map.of("ExecutionSystem", """
            import desk.*;
            import java.util.*;

            /** Takes one big order from a client and gets it done. Everything you've built meets here. */
            public class ExecutionSystem {

                /** fees has every exchange you can use and its fee, in tenths of a cent per share. */
                public ExecutionSystem(ClientOrder client, Map<String, Integer> fees) {
                }

                /** An exchange's order book changed. */
                public void onUpdate(String venue, Update update) {
                }

                /**
                 * A new minute starts. minute counts from 0. marketVolume is how many shares traded in the last one.
                 * Returns the orders to send now, or an empty list.
                 */
                public List<ChildOrder> onMinute(int minute, int marketVolume) {
                    return List.of();
                }

                /** An exchange says something about one of your orders. */
                public void onReport(Report report) {
                }

                /** How many shares have been bought so far. */
                public int done() {
                    return 0;
                }
            }
            """);
    }

    @Override public List<exchange.core.Cases.Case> cases() { return SystemTests.first(); }

    @Override public void play(Day day) throws Exception {
        Street.Trouble calm = new Street.Trouble(false, false, false);
        Street.play(day, day.seed, calm);
    }
}
