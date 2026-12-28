package exchange.levels.v2;

import static exchange.levels.v2.Parts.*;

import desk.*;
import exchange.core.Day;
import exchange.core.Level;
import java.util.*;

public final class MissingLeg extends Level {
    @Override public String id() { return "v2-3"; }
    @Override public String title() { return "The missing leg"; }
    @Override public String problem() { return "The price of the last leg ran away. Finishing now is expensive, and waiting could be worse."; }
    @Override public List<String> skills() { return List.of("changing your own design", "comparing outcomes", "null for impossible", "long amounts"); }
    @Override public List<String> files() { return List.of("LegWorker", "PackagePricer"); }
    @Override public String folder() { return "volatility"; }

    @Override public String brief() {
        return """
            Sometimes a missing leg just won't come. Then there are two ways out: pay up and finish the package, or give back the legs we have and forget about it. Both can lose money, and we want the one that loses less.

            ## What to write
            A new method `repair()` in `LegWorker`, and changes to `next` and `finished`. **Has**, **begun**, **complete**, and **even** mean the same as in the last level.

            ## List<OptionOrder> repair()
            The program calls this instead of `next` when the legs have been uneven for too long. Return an empty list if an order isn't over yet, or if the legs are even. Otherwise compare the two ways out, at the prices shown right now:

            **Finish.** Every leg gets the contracts it's missing for all begun packages. The cost is the ask for each contract we buy, minus the bid for each contract we sell. We then have (begun - complete) more packages, and each is worth `wanted.limit()` to us.
            - Its result is (begun - complete) × `limit` - cost.
            - It's impossible if one of the missing legs can't trade now.

            **Undo.** Every leg gives back what it has beyond the complete packages, with a trade on the opposite side. Contracts we bought are sold at the bid, and contracts we sold are bought back at the ask.
            - Its result is the money we get minus the money we pay.
            - It's impossible if nobody is on the side we need for one of those contracts.

            Prices are for one share in both, so there's no need to multiply by 100 to compare. Choose:
            1. If both are impossible, return an empty list.
            2. If one is impossible, choose the other.
            3. Otherwise, choose the higher result. If they're equal, finish.

            Return one order for each leg that has to trade, in the order of `wanted.legs()`, for all the contracts it needs. As before, a BUY has the ask as its price and a SELL the bid. The sizes shown don't matter: what doesn't trade is tried again later.

            ## After an undo
            Contracts given back are subtracted from what a leg has, as their fills arrive. `cash()` counts those fills too.

            From the first time `repair` chooses to undo, `next` never starts new packages. It still finishes missing legs if the legs aren't even.

            ## boolean finished()
            `true` if no order is waiting for an answer, the legs are even, and either `wanted.count()` packages are complete or `repair` has chosen to undo at least once.

            ## Example
            The day opens with the same calls. We want 6 packages for at most 200: BUY 1 `C100` and SELL 2 `C105`. The 8 contracts of `C105` traded at 60, and then prices changed.

            %s

            ## You can rely on
            - The program may call `next` and `repair` in any order.
            - `repair` can be called again after a partly filled undo or finish. Decide again with the newest prices.
            """.formatted(example());
    }

    @Override public List<String> hints() {
        return List.of(
            "Both ways out are the same kind of thing: a list of contracts to trade, some bought and some sold. Only the amounts and sides differ. Look for one private method that works for both.",
            "Finish needs `begun * ratio - has` contracts of a leg, on its own side. Undo needs `has - complete * ratio`, on the other side. One leg can need both: with ratio 2, 7 contracts are 1 short of 4 packages, and maybe also some more than what's complete.",
            "Until now, every fill added to a leg. Now an order can also take away, so remember more than the leg number for each open order. A small `private record Sent(int leg, int sign) {}` as the map's value keeps both together.",
            "Write a method that returns the money an action brings in, as a `Long`, and `null` if one contract can't trade. A cost of 500 is -500 of money. Then finish is worth `packages * limit + money`, and undo is worth `money`.",
            "The sign of cash depends on what the order really did, not on the leg: keep the order's `Side`, or work it out as the leg's side, turned round if `sign` is -1.",
            "Add a field `private boolean gaveUp;`. Set it when `repair` chooses to undo. In `next`, check it just before starting new packages, and in `finished`, use `(gaveUp || complete() == wanted.count())`.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("sent[id] = (leg, sign)", "private record Sent(int leg, int sign) {}\nsent.put(id, new Sent(leg, sign));"),
            row("total = None if x is None else total + x", "if (x == null) return null;\ntotal += x;"),
            row("side = SELL if side == BUY else BUY", "side = side == Side.BUY ? Side.SELL : Side.BUY;"),
            row("a = None  # maybe no number", "Long a = null;  // a long can't be null"));
    }

    @Override public Map<String, List<Add>> adds() {
        return Map.of("LegWorker", List.of(new Add("repair", """
                /**
                 * The legs have been uneven for too long. Returns the orders that finish the begun packages,
                 * or the ones that undo them, whichever leaves us with more at the prices shown now.
                 */
                public List<OptionOrder> repair() {
                    return List.of();
                }
            """)));
    }

    private static final Contract A = LegByLeg.A, B = LegByLeg.B;

    static String example() {
        Map<Contract, OptionQuote> m = new HashMap<>(LegByLeg.BOOK);
        Worker w = new Worker(LegByLeg.FIRST, m::get, 1);
        w.next(5);
        w.on(new OptionReport.Fill(1, 60, 8));
        w.on(new OptionReport.Done(1));
        StringBuilder s = new StringBuilder("```example\n");
        m.put(A, new OptionQuote(A, 330, 20, 340, 8));
        m.put(B, new OptionQuote(B, 70, 9, 75, 30));
        Long[] c = w.choices();
        s.append("C100 is now 330 to 340, and C105 is 70 to 75\n\nrepair()\n=> ").append(orders(w.repair()).replace("C 9 100.00", "C100").replace("C 9 105.00", "C105"))
            .append("\nFinish: 4 × 200 - 4 × 340 = ").append(800 - c[0]).append(".\nUndo: we pay 8 × 75, so ").append(c[1]).append(". Finish is better.\n");
        w.on(new OptionReport.Done(2));
        m.put(A, new OptionQuote(A, 380, 20, 395, 8));
        c = w.choices();
        s.append("\non(Done(id 2))\nNothing traded, and C100 moves to 380 to 395.\n\nrepair()\n=> ").append(orders(w.repair()).replace("C 9 100.00", "C100").replace("C 9 105.00", "C105"))
            .append("\nFinish is now ").append(800 - c[0]).append(" and undo still ").append(c[1]).append(".\n```");
        return s.toString();
    }

    @Override public List<exchange.core.Cases.Case> cases() { return WorkerTests.repairing(); }

    @Override public void play(Day day) {
        Random r = day.random;
        Day.Goal send = day.goal("Sends the right orders"), count = day.goal("Keeps count of legs and cash"), loose = day.goal("Knows when it's finished");
        Floor f = new Floor(r, List.of(A, B));
        f.now.putAll(LegByLeg.BOOK);
        Work w = new Work(day, LegByLeg.FIRST, f, Work.Repairing.class, send, count, loose);
        if (!send.expect(w.real.next(5).equals(w.you.next(5)), "next(5) should return one order for 8 of the second leg")) return;
        w.report(new OptionReport.Fill(1, 60, 8));
        w.report(new OptionReport.Done(1));
        if (!w.check()) return;
        for (int price : new int[] {340, 395}) {
            f.now.put(A, new OptionQuote(A, price - (price == 340 ? 10 : 15), 20, price, 8));
            f.now.put(B, new OptionQuote(B, 70, 9, 75, 30));
            day.event("C 9 100.00 now costs " + Day.money(price));
            List<OptionOrder> a = w.real.repair(), b = ((Work.Repairing) w.you).repair();
            day.line(Day.Tone.FACT, "You sent " + orders(b).replace("\n   ", ""));
            if (!send.expect(a.equals(b), "repair() should return " + orders(a).replace("\n   ", ""))) return;
            if (price == 395) w.report(new OptionReport.Fill(3, 75, 5));
            w.report(new OptionReport.Done(price == 340 ? 2 : 3));
            if (!w.check()) return;
        }
        if (!run(day, w, r, 5)) return;
        for (int i = 0; i < 5; i++) {
            List<Leg> legs = Work.SHAPES.get((i + (int) day.seed) % Work.SHAPES.size());
            f = new Floor(r, legs.stream().map(Leg::contract).toList());
            f.tick(0);
            Integer c = cost(f, legs);
            f.empty = 5 + 5 * i;
            f.refuse = 15;
            f.fake = 60;
            w = new Work(day, new OptionPackage(legs, 10 + r.nextInt(15), c + 4 + r.nextInt(6)), f, Work.Repairing.class, send, count, loose);
            if (!run(day, w, r, 3 + r.nextInt(6))) return;
        }
    }

    private static boolean run(Day day, Work w, Random r, int step) {
        int uneven = 0;
        for (int i = 0; i < 18 && !w.real.finished(); i++) {
            w.floor.tick(w.real.even() ? 20 : 90);
            uneven = w.real.even() ? 0 : uneven + 1;
            boolean repair = uneven >= 2 || r.nextInt(12) == 0;
            day.event(repair ? "The program calls repair" : "Moment " + (i + 1));
            if (!w.step(step, repair)) return false;
        }
        if (w.real.finished()) {
            // A tempting market: whoever gave up must still not start again.
            for (int i = 0; i < 200; i++) { w.floor.tick(30); Integer c = cost(w.floor, w.p.legs()); if (c != null && c <= w.p.limit() && available(w.floor, w.p.legs()) > 0) break; }
            day.event("The price is good again, and the program calls next");
            if (!w.step(step, false)) return false;
        }
        day.event(w.real.finished() ? "This package is finished, with " + w.real.complete() + " of " + w.p.count() : "The day ends with " + w.real.complete() + " of " + w.p.count());
        day.led(Day.Tone.DEAL, w.real.complete() + " OF " + w.p.count(), "DONE");
        return w.check();
    }
}
