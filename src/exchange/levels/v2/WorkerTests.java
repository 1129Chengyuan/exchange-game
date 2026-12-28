package exchange.levels.v2;

import static exchange.levels.v2.Parts.*;

import desk.*;
import exchange.core.Cases.Case;
import exchange.levels.v2.QuotedCase.Step;
import java.util.ArrayList;
import java.util.List;

/** The small tests for each method of LegWorker, for v2-2 and v2-3. */
final class WorkerTests {
    private WorkerTests() {}

    private static final Contract A = LegByLeg.A, B = LegByLeg.B, D = call(9, 11000);
    private static final OptionQuote QA = LegByLeg.BOOK.get(A), QB = LegByLeg.BOOK.get(B), MANY = q(A, 290, 20, 300, 20); // with MANY, C105 is the hardest leg of ONE too
    /** The package of the brief, and a simpler one. */
    private static final OptionPackage TWO = LegByLeg.FIRST, ONE = new OptionPackage(List.of(buy(A, 1), sell(B, 1)), 3, 250);

    private static OptionQuote q(Contract c, int bid, int bidSize, int ask, int askSize) { return new OptionQuote(c, bid, bidSize, ask, askSize); }

    /** The first call also says which package it is. */
    private static Case test(OptionPackage p, String method, String name, Step... steps) {
        steps[0] = steps[0].note(p.count() + (p.count() == 1 ? " package" : " packages") + " of " + QuotedCase.names(p.legs()) + ", limit " + p.limit());
        return QuotedCase.test("LegWorker", quotes -> new Object[] {p, quotes, 1L}, "on", method, name, steps);
    }

    private static Step next(int step) { return Step.of("next(" + step + ")", "next", step); }
    private static Step repair() { return Step.of("repair()", "repair"); }
    private static Step complete() { return Step.of("complete()", "complete"); }
    private static Step cash() { return Step.of("cash()", "cash"); }
    private static Step finished() { return Step.of("finished()", "finished"); }
    private static Step fill(long id, int price, int contracts) { return Step.of("on(Fill(id " + id + ", price " + price + ", contracts " + contracts + "))", "on", new OptionReport.Fill(id, price, contracts)); }
    private static Step done(long id) { return Step.of("on(Done(id " + id + "))", "on", new OptionReport.Done(id)); }
    private static Step refused(long id) { return Step.of("on(Refused(id " + id + "))", "on", new OptionReport.Refused(id, "Too busy")); }

    static List<Case> working() {
        return List.of(
            test(TWO, "next", "The hardest leg goes first", next(5).at(QA, QB)),
            test(ONE, "next", "Two legs are equally hard", next(5).at(q(A, 290, 9, 300, 2), q(B, 60, 2, 65, 9))),
            test(TWO, "next", "No more than step packages", next(2).at(QA, QB)),
            test(TWO, "next", "Just over the limit, then exactly at it", next(5).at(q(A, 310, 20, 321, 8), QB), next(5).at(q(A, 310, 20, 320, 8))),
            test(TWO, "next", "Nobody sells one of the legs", next(5).at(q(A, 290, 20, 0, 0), QB)),
            test(TWO, "next", "A fill doesn't mean the order is over", next(5).at(QA, QB), fill(1, 60, 8), next(5)),
            test(TWO, "next", "A refused order is over", next(5).at(QA, QB), refused(1), next(5)),
            test(TWO, "next", "It gets what's missing", next(5).at(QA, QB), fill(1, 60, 5), done(1), next(5)),
            test(TWO, "next", "The limit doesn't matter for a missing leg", next(5).at(QA, QB), fill(1, 60, 8), done(1), next(5).at(q(A, 480, 20, 500, 8))),
            test(TWO, "next", "A missing leg that nobody buys", next(5).at(QA, QB), fill(1, 60, 5), done(1), next(5).at(q(B, 0, 0, 65, 30))),
            test(TWO, "next", "Only one of two orders is over", next(5).at(QA, QB), fill(1, 60, 5), done(1), next(5), done(2), next(5)),
            test(ONE, "next", "Complete packages aren't started again", next(2).at(MANY, QB), fill(1, 60, 2), done(1), next(2), fill(2, 300, 2), done(2), next(5)),
            test(TWO, "complete", "Nothing has traded", complete().at(QA, QB)),
            test(ONE, "complete", "One leg alone isn't a package", next(2).at(MANY, QB), fill(1, 60, 2), done(1), complete()),
            test(ONE, "complete", "Both legs have traded", next(2).at(MANY, QB), fill(1, 60, 2), done(1), next(2), fill(2, 300, 2), complete()),
            test(TWO, "complete", "5 of one leg and 7 of the other", next(5).at(q(A, 290, 20, 300, 5), q(B, 60, 40, 65, 30)), fill(1, 300, 5), done(1), next(5), fill(2, 60, 7), complete()),
            test(TWO, "complete", "Several fills add up", next(1).at(QA, QB), fill(1, 60, 1), fill(1, 60, 1), done(1), next(1), fill(2, 300, 1), complete()),
            test(TWO, "cash", "Nothing has traded", next(5).at(QA, QB), cash()),
            test(TWO, "cash", "Selling brings money", next(5).at(QA, QB), fill(1, 60, 8), cash()),
            test(ONE, "cash", "Buying costs money", next(5).at(q(A, 290, 9, 300, 2), QB), fill(1, 300, 2), cash()),
            test(TWO, "cash", "Fills at different prices", next(5).at(QA, QB), fill(1, 60, 5), fill(1, 62, 3), cash()),
            test(ONE, "cash", "Both legs", next(1).at(MANY, QB), fill(1, 60, 1), done(1), next(1), fill(2, 300, 1), cash()),
            test(TWO, "finished", "Nothing has traded", finished().at(QA, QB)),
            test(ONE, "finished", "One leg is missing", next(3).at(MANY, QB), fill(1, 60, 3), done(1), finished()),
            test(ONE, "finished", "The last order has to be over", next(3).at(MANY, QB), fill(1, 60, 3), done(1), next(3), fill(2, 300, 3), finished(), done(2), finished()),
            test(ONE, "finished", "2 of 3 packages are complete", next(2).at(MANY, QB), fill(1, 60, 2), done(1), next(2), fill(2, 300, 2), done(2), finished()));
    }

    static List<Case> repairing() {
        OptionQuote up = q(B, 70, 9, 75, 30), far = q(A, 380, 20, 395, 8);
        OptionPackage fly = new OptionPackage(List.of(buy(A, 1), sell(B, 1), buy(D, 1)), 1, 300);
        List<Case> all = new ArrayList<>(working());
        all.addAll(List.of(
            test(TWO, "repair", "The legs are even", repair().at(QA, QB)),
            test(TWO, "repair", "An order isn't over yet", next(5).at(QA, QB), fill(1, 60, 8), repair()),
            test(TWO, "repair", "Finishing is better", next(5).at(QA, QB), fill(1, 60, 8), done(1), repair().at(q(A, 330, 20, 340, 8), up)),
            test(TWO, "repair", "Undoing is better", next(5).at(QA, QB), fill(1, 60, 8), done(1), repair().at(far, up)),
            test(TWO, "repair", "Both are equally good", next(5).at(QA, QB), fill(1, 60, 8), done(1), repair().at(q(A, 340, 20, 350, 8), up)),
            test(TWO, "repair", "Nobody sells the missing leg", next(5).at(QA, QB), fill(1, 60, 8), done(1), repair().at(q(A, 290, 20, 0, 0))),
            test(TWO, "repair", "Nobody is there to undo with", next(5).at(QA, QB), fill(1, 60, 8), done(1), repair().at(q(A, 880, 20, 900, 8), q(B, 60, 9, 0, 0))),
            test(TWO, "repair", "Neither is possible", next(5).at(QA, QB), fill(1, 60, 8), done(1), repair().at(q(A, 290, 20, 0, 0), q(B, 60, 9, 0, 0))),
            test(TWO, "repair", "Finishing can take both legs", next(5).at(QA, QB), fill(1, 60, 5), done(1), repair()),
            test(TWO, "repair", "The sizes shown don't matter", next(5).at(QA, QB), fill(1, 60, 8), done(1), repair().at(q(A, 290, 20, 300, 1))),
            test(ONE, "repair", "Complete packages are kept", next(3).at(MANY, QB), fill(1, 60, 3), done(1), next(3), fill(2, 300, 1), done(2), repair().at(q(A, 480, 20, 500, 8))),
            test(fly, "repair", "Undoing can take several legs", next(1).at(q(A, 290, 20, 300, 1), QB, q(D, 10, 9, 15, 9)), fill(1, 300, 1), done(1), next(1), done(2), fill(3, 15, 1), done(3), repair().at(q(B, 0, 0, 65, 30))),
            test(TWO, "repair", "It decides again after part of an undo", next(5).at(QA, QB), fill(1, 60, 8), done(1), repair().at(far, up), fill(2, 75, 5), done(2), repair().at(q(A, 290, 20, 300, 8))),
            test(TWO, "next", "No new packages after an undo", next(5).at(QA, QB), fill(1, 60, 8), done(1), repair().at(far, up), fill(2, 75, 8), done(2), next(5).at(QA, QB)),
            test(TWO, "next", "Part of an undo leaves legs to finish", next(5).at(QA, QB), fill(1, 60, 8), done(1), repair().at(far, up), fill(2, 75, 5), done(2), next(5)),
            test(ONE, "complete", "An undo keeps the complete ones", next(3).at(MANY, QB), fill(1, 60, 3), done(1), next(3), fill(2, 300, 1), done(2), repair().at(q(A, 480, 20, 500, 8)), fill(3, 65, 2), complete()),
            test(TWO, "cash", "Undoing costs money too", next(5).at(QA, QB), fill(1, 60, 8), done(1), repair().at(far, up), fill(2, 75, 8), cash()),
            test(TWO, "finished", "After an undo", next(5).at(QA, QB), fill(1, 60, 8), done(1), repair().at(far, up), fill(2, 75, 8), finished(), done(2), finished()),
            test(TWO, "finished", "After only part of an undo", next(5).at(QA, QB), fill(1, 60, 8), done(1), repair().at(far, up), fill(2, 75, 5), done(2), finished())));
        return all;
    }
}
