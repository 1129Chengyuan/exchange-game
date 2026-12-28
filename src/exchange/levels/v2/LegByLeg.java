package exchange.levels.v2;

import static exchange.levels.v2.Parts.*;

import desk.*;
import exchange.core.Day;
import exchange.core.Level;
import java.util.*;

public final class LegByLeg extends Level {
    @Override public String id() { return "v2-2"; }
    @Override public String title() { return "Leg by leg"; }
    @Override public String problem() { return "We sent all the legs at once. One traded, the others didn't, and we were left holding half a package."; }
    @Override public List<String> skills() { return List.of("keeping state between calls", "sealed types and switch", "arrays or small classes", "using your own class"); }
    @Override public List<String> files() { return List.of("LegWorker", "PackagePricer"); }
    @Override public String folder() { return "volatility"; }

    @Override public String brief() {
        return """
            Each leg trades on its own, and the sizes on screen aren't promises: someone else can be faster. If we buy one leg and miss the other, we hold a risk nobody asked for. So we start with the leg that's hardest to get, and only then get the others, for exactly as many as we need.

            ## What to write
            Finish the class `LegWorker`. The program creates one for each `OptionPackage`. It keeps calling `next`, sends the orders you return, and passes every answer to `on`. You can use your `PackagePricer`.

            ## LegWorker(OptionPackage wanted, Quotes quotes, long firstId)
            Your first order has the id `firstId`, the next one `firstId + 1`, and so on.

            ## Words used below
            - A leg **has** the contracts that traded for it so far.
            - A package is **complete** when every leg has its `ratio()` for it. With ratios 1 and 2, having 5 and 7 makes 3 complete packages.
            - A package is **begun** when any leg has at least one contract for it. In the same example, 5 are begun.
            - The legs are **even** when each leg has exactly `ratio()` × the number of complete packages.

            ## List<OptionOrder> next(int step)
            The orders to send now. Use the first case that fits:

            1. **We're waiting.** An order you returned earlier isn't over yet. Return an empty list.
            2. **The legs aren't even.** Return one order for each leg that has less than `ratio()` × the number of begun packages, for exactly the contracts it's missing. Keep the order of `wanted.legs()`. Leave out legs that can't trade now, as in `PackagePricer`. The limit doesn't matter here: we need those legs.
            3. **The legs are even.** Work out how many packages to start: at most `step`, at most `wanted.count()` minus the complete ones, at most what's available for all legs, and none if one package costs more than `wanted.limit()`. If that's 0, return an empty list. Otherwise return **one** order, for the hardest leg only: the one whose shown size allows the fewest whole packages. If several are equal, take the first of them in `wanted.legs()`. Order `ratio()` contracts for each package you start.

            Every order has its leg's contract and side. Its price is the ask for a BUY, and the bid for a SELL.

            ## void on(OptionReport report)
            An answer about one of your orders.
            - `Fill`: this many contracts traded. An order can have several fills, for less than you asked in total.
            - `Done` or `Refused`: the order is over, and nothing more of it will trade.

            ## int complete()
            The number of complete packages.

            ## long cash()
            Money that came in minus money that went out, in cents, for all fills so far. A contract covers 100 shares.

            ## boolean finished()
            `true` if no order is waiting for an answer and `wanted.count()` packages are complete.

            ## Example
            The day opens with the same calls. We want 6 packages for at most 200: BUY 1 `C100` and SELL 2 `C105`.

            %s

            ## You can rely on
            - `step` is at least 1.
            - Reports are only about orders you returned. Answers to different orders can arrive mixed.
            """.formatted(example());
    }

    @Override public List<String> hints() {
        return List.of(
            "Everything follows from one number for each leg: how many contracts it has. Complete, begun, even, and what's missing can all be worked out from those, so don't store them.",
            "A report only gives you an order id. So when you create an order, remember which leg it belongs to, in a `Map<Long, Integer>` from order id to leg number. Remove it on `Done` or `Refused`. Then \"are we waiting?\" is `!open.isEmpty()`.",
            "`complete` is the smallest `has / ratio` over all legs, rounded down. `begun` is the largest, rounded up. For whole numbers, `(has + ratio - 1) / ratio` rounds up. The legs are even when the two are the same number.",
            "Write a private method `order(int leg, int contracts)` that takes the next id, looks up the price, remembers the leg, and returns the `OptionOrder`. Then cases 2 and 3 are both short.",
            "In case 3, `pricer.affordable(wanted)` already handles the limit and the sizes. What's left is `Math.min(step, wanted.count() - complete())`. To find the hardest leg, `pricer.available(List.of(leg))` tells you what a single leg allows.",
            "`switch (report) { case OptionReport.Fill f -> ...; case OptionReport.Done d -> ...; case OptionReport.Refused r -> ...; }` covers every kind, and Java complains if you forget one.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("-(-a // b)  # round up", "(a + b - 1) / b"),
            row("has = [0] * len(legs)", "int[] has = new int[legs.size()];"),
            row("for i, leg in enumerate(legs):", "for (int i = 0; i < legs.size(); i++) {\n    Leg leg = legs.get(i);\n}"),
            row("match report:\n    case Fill(id, price, n):", "switch (report) {\n    case OptionReport.Fill f -> has += f.contracts();\n    ...\n}"),
            row("next_id += 1", "long id = nextId++;  // use it, then add 1"));
    }

    @Override public Map<String, String> starter() {
        return Map.of("LegWorker", """
            import desk.*;
            import java.util.*;

            /** Gets one package done, leg by leg. */
            public class LegWorker {

                /** Order ids start at firstId and go up by 1. */
                public LegWorker(OptionPackage wanted, Quotes quotes, long firstId) {
                }

                /** The orders to send now: missing legs first, otherwise the hardest leg of up to step new packages. */
                public List<OptionOrder> next(int step) {
                    return List.of();
                }

                /** An answer about one of your orders. */
                public void on(OptionReport report) {
                }

                /** Packages that have all their legs. */
                public int complete() {
                    return 0;
                }

                /** Money that came in minus money that went out, in cents. A contract covers 100 shares. */
                public long cash() {
                    return 0;
                }

                /** Is every package complete, with no order waiting for an answer? */
                public boolean finished() {
                    return false;
                }
            }
            """);
    }

    static final Contract A = call(9, 10000), B = call(9, 10500);
    static final OptionPackage FIRST = new OptionPackage(List.of(buy(A, 1), sell(B, 2)), 6, 200);
    static final Map<Contract, OptionQuote> BOOK = Map.of(A, new OptionQuote(A, 290, 20, 300, 8), B, new OptionQuote(B, 60, 9, 65, 30));

    static String example() {
        Worker w = new Worker(FIRST, BOOK::get, 1);
        StringBuilder s = new StringBuilder("```example\nC100: 20 wanted at 290, 8 for sale at 300\nC105: 9 wanted at 60, 30 for sale at 65\n\n");
        say(s, w, 5, "One package costs 300 - 2 × 60 = 180. C105 allows\nonly 9 / 2 = 4 packages, so it's the hardest leg.");
        say(s, w, 5, "Order 1 isn't over yet.");
        s.append("on(Fill(id 1, price 60, contracts 5))\non(Done(id 1))\n\n");
        w.on(new OptionReport.Fill(1, 60, 5));
        w.on(new OptionReport.Done(1));
        say(s, w, 5, "5 sold contracts begin 3 packages. They need 3 of\nC100, and 1 more of C105.");
        return s.toString().stripTrailing() + "\n```";
    }

    private static void say(StringBuilder s, Worker w, int step, String why) {
        s.append("next(").append(step).append(")\n=> ").append(orders(w.next(step)).replace("C 9 100.00", "C100").replace("C 9 105.00", "C105")).append("\n").append(why).append("\n\n");
    }

    @Override public List<exchange.core.Cases.Case> cases() { return WorkerTests.working(); }

    @Override public void play(Day day) {
        Random r = day.random;
        Day.Goal send = day.goal("Sends the right orders"), count = day.goal("Keeps count of legs and cash"), loose = day.goal("Knows when it's finished");
        Floor f = new Floor(r, List.of(A, B));
        f.now.putAll(BOOK);
        Work w = new Work(day, FIRST, f, Work.View.class, send, count, loose);
        List<OptionOrder> a = w.real.next(5), b = w.you.next(5);
        day.line(Day.Tone.FACT, "You sent " + orders(b).replace("\n   ", ""));
        if (!send.expect(a.equals(b), "next(5) should return " + orders(a))) return;
        day.event("The program asks again before the answer");
        List<OptionOrder> again = w.you.next(5);
        if (!send.expect(again != null && again.isEmpty(), "Order 1 isn't over yet, so next(5) should return []")) return;
        day.event("Someone was faster, so only 5 of 8 trade");
        w.report(new OptionReport.Fill(1, 60, 5));
        w.report(new OptionReport.Done(1));
        if (!w.check()) return;
        if (!run(day, w, r, 5)) return;
        for (int i = 0; i < 4; i++) {
            List<Leg> legs = Work.SHAPES.get((i + (int) day.seed) % Work.SHAPES.size());
            f = new Floor(r, legs.stream().map(Leg::contract).toList());
            f.empty = i * 6;
            f.refuse = i * 8;
            f.tick(0);
            f.now.replaceAll((c, q) -> new OptionQuote(c, Math.max(1, q.bid()), q.bidSize(), Math.max(1, q.ask()), q.askSize()));
            Integer c = cost(f, legs);
            f.tick(0);
            w = new Work(day, new OptionPackage(legs, 8 + r.nextInt(20), c + 3 + r.nextInt(6)), f, Work.View.class, send, count, loose);
            if (!run(day, w, r, 2 + r.nextInt(8))) return;
        }
    }

    private static boolean run(Day day, Work w, Random r, int step) {
        for (int i = 0; i < 22 && !w.real.finished(); i++) {
            w.floor.tick(w.real.even() ? 25 : 0);
            day.event("Moment " + (i + 1));
            if (!w.step(step, false)) return false;
        }
        day.event(w.real.finished() ? "Every package is complete" : "The day ends with " + w.real.complete() + " of " + w.p.count() + " complete");
        day.led(Day.Tone.DEAL, w.real.complete() + " OF " + w.p.count(), "DONE");
        return w.check();
    }
}
