package exchange.levels.v5;

import exchange.core.Day;
import exchange.core.Level;
import java.util.List;
import java.util.Map;

public final class WholeDesk extends Level {
    static final List<String> FILES = List.of("VolatilityDesk", "Chain", "OptionBook", "PackagePricer", "LegWorker", "Exposure", "Hedger", "ScenarioGate");

    @Override public String id() { return "v5-1"; }
    @Override public String title() { return "The whole desk"; }
    @Override public String problem() { return "The boss asks for five trades before lunch. Each of your parts can do its job, but nobody runs them."; }
    @Override public List<String> skills() { return List.of("composition", "one source of truth", "keeping parts in step", "routing messages"); }
    @Override public List<String> files() { return FILES; }
    @Override public String folder() { return "volatility"; }
    @Override public int limitSeconds() { return 10; }

    @Override public String brief() {
        return """
            This is the desk you've been building towards. Requests for packages come in, you decide which are safe, you trade them leg by leg, and you keep the whole book neutral while the market moves.

            ## What to write
            Finish `VolatilityDesk`. The game creates one with `new VolatilityDesk(rules, model)` and calls its methods. All your earlier classes are there, and you decide which to use and how. You may also change them.

            `rules` is a `DeskRules`. Its fields are explained in the blue tab.

            ## What happens each moment
            1. `onShares(bid, ask)` gives the newest share prices. The **share price** below always means `(bid + ask) / 2`, in whole cents.
            2. `onQuote(quote)` gives the newest quote of every option, one call each.
            3. Sometimes, `request(wanted)`.
            4. `options()`: you return the option orders to send now. Then `onOption(report)` is called for every report about them.
            5. `hedge()`: you return an order for shares, or `null`. Then `onHedge(report)` is called for every report about it.
            6. The game asks for `position`, `shares`, and `profit`.

            Today, all reports arrive before the next step.

            ## Verdict request(OptionPackage wanted)
            Say yes or no, with the rules of `ScenarioGate.check`, using `rules.scenarios()` and `rules.maxLoss()`. Two things to know:
            - Every request you said yes to counts **as if it were already complete**. Otherwise two requests that are fine alone could be too much together.
            - The volatility of a contract is `model.volatility(contract, share price, middle)`, where `middle` is `(bid + ask) / 2` in whole cents. Work it out when its quote arrives. If the bid or the ask is 0, keep the volatility from before.

            Hedges play no role here. If you say yes, you have to get the package.

            ## List<OptionOrder> options()
            The orders for all requests you're working on. You choose the way, but these rules always hold:
            - Orders are only for legs of requests you said yes to, on the leg's side, and never for more than the request needs in total.
            - There's never more than one order at a time for the same contract.
            - Order ids are never used twice.
            - **Loose legs:** in one request, at most `rules.maxLoose()` packages may be begun but not complete. This has to hold even if only one of your orders trades.
            - An order may only begin new packages if one package costs at most `wanted.limit()` right now.

            ## Order hedge()
            Our delta is that of all options we own, with the volatilities from above, plus all shares, plus the shares on their way. The rules are those of your `Hedger`: nothing inside the band, and otherwise back towards 0.

            ## int position(Contract contract), int shares()
            What we own now, below 0 if we're short.

            ## long profit()
            In cents: all money that came in minus all that went out, for options and shares, plus what we own at today's prices. An option is worth the `middle` of its newest quote that had both a bid and an ask, × 100. A share is worth the share price.

            ## To pass
            The rules hold all day, every answer is right, and every request you said yes to is complete at the end.

            ## Example
            A request with two legs, from beginning to end:

            ```example
            onShares(9997, 10003)
            onQuote(C100: 281 to 285, 20 for sale)
            onQuote(C105: 98 to 101, 9 wanted)

            request(8 of [BUY 1 C100, SELL 1 C105], limit 195)
            => OK

            options()
            => [SELL 5 C105 at 98]
            One package costs 285 - 98 = 187. C105 is harder to get,
            and 5 is the most that may be loose.

            onOption(Fill of 3), onOption(Done)

            hedge()
            => null
            3 sold calls have a delta of about -80. That's inside
            the band of 300.

            options()
            => [BUY 3 C100 at 285]
            Next moment: only as many as we need.
            ```

            ## You can rely on
            - Two requests never contain the same contract.
            - Nothing is refused today, but orders can trade only partly or not at all.
            - Prices are good enough at the end of the day to complete everything.
            """;
    }

    @Override public List<String> hints() {
        return List.of(
            "Draw it first: which messages come in, and which of your parts needs each one? A quote goes to the chain, the book, the exposure, and the gate. A fill goes to the worker, the book, and the exposure. Most of this class is passing news to the right places.",
            "Fields: `Chain`, `OptionBook`, `Exposure`, `Hedger`, `ScenarioGate`, and a `List<LegWorker>` with one for each request. The workers need `Quotes`, and `chain::quote` fits, because it takes a `Contract` and returns an `OptionQuote`.",
            "Each worker counts its own order ids, so two workers could use the same one. Give each its own range, such as `(workers.size() + 1) * 1_000_000L`. Then the worker for a report is easy to find too.",
            "A fill only has an order id and a price. For the book you also need the contract and the side, so remember every order you sent in a `Map<Long, OptionOrder>`.",
            "After a yes, tell the gate right away that everything is traded: `gate.traded(...)` for each leg, with `ratio * count`. Don't tell it again when fills arrive.",
            "`worker.next(rules.maxLoose())` for every worker gives all orders. `LegWorker` finishes uneven legs before it begins new packages, so the rule about loose legs holds by itself.",
            "The hedger counts shares but not money. Keep a `long` for the money from hedges and change it in `onHedge`. A SELL brings money in, so you need to know the side: remember the hedge orders too. Profit is `book.profit()`, plus that money, plus shares × share price.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("Worker(p, chain.quote, first_id)", "new LegWorker(p, chain::quote, firstId)"),
            row("orders = [o for w in workers for o in w.next(5)]", "List<OptionOrder> out = new ArrayList<>();\nfor (LegWorker w : workers) out.addAll(w.next(5));"),
            row("1_000_000 * n", "1_000_000L * n  // L makes it a long"),
            row("isinstance(r, Fill)", "if (r instanceof OptionReport.Fill f) { f.price(); }"));
    }

    @Override public Map<String, String> starter() {
        return Map.of("VolatilityDesk", """
            import desk.*;
            import java.util.*;

            /** Runs the whole desk: requests, option orders, and hedges. Everything you've built meets here. */
            public class VolatilityDesk {

                public VolatilityDesk(DeskRules rules, Model model) {
                }

                /** The newest prices of one share, in cents. */
                public void onShares(int bid, int ask) {
                }

                /** The newest prices of one option. */
                public void onQuote(OptionQuote quote) {
                }

                /** May we do this? If the answer is yes, it's our job to get it. */
                public Verdict request(OptionPackage wanted) {
                    return Verdict.no("Not built yet");
                }

                /** The option orders to send now, for all requests. */
                public List<OptionOrder> options() {
                    return List.of();
                }

                /** An answer about one of our option orders. */
                public void onOption(OptionReport report) {
                }

                /** The order for shares that brings us back towards neutral, or null. */
                public Order hedge() {
                    return null;
                }

                /** News about one of our orders for shares. */
                public void onHedge(Report report) {
                }

                /** How many of this contract we own. Below 0 if we're short. */
                public int position(Contract contract) {
                    return 0;
                }

                /** How many shares we own. Below 0 if we're short. */
                public int shares() {
                    return 0;
                }

                /** Everything we've made so far, at today's prices, in cents. */
                public long profit() {
                    return 0;
                }
            }
            """);
    }

    @Override public List<exchange.core.Cases.Case> cases() { return DeskTests.first(); }

    @Override public void play(Day day) { DeskDay.play(day, false, false); }
}
