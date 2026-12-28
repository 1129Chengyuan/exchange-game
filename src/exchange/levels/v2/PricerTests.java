package exchange.levels.v2;

import static exchange.levels.v2.Parts.*;
import static exchange.levels.v2.QuotedCase.names;

import desk.*;
import exchange.core.Cases.Case;
import exchange.levels.v2.QuotedCase.Step;
import java.util.List;

/** The small tests for each method of PackagePricer. */
final class PricerTests {
    private PricerTests() {}

    private static final Contract A = call(9, 10000), B = call(9, 10500), D = call(9, 11000), E = call(9, 9500);
    private static final OptionQuote QA = q(A, 240, 12, 250, 9), QB = q(B, 65, 30, 70, 20), QD = q(D, 10, 7, 15, 40);
    private static final List<Leg> BUY_A = List.of(buy(A, 1)), SELL_B = List.of(sell(B, 1)), SPREAD = List.of(buy(A, 1), sell(B, 1)), FLY = List.of(buy(A, 1), sell(B, 2), buy(D, 1));

    private static OptionQuote q(Contract c, int bid, int bidSize, int ask, int askSize) { return new OptionQuote(c, bid, bidSize, ask, askSize); }
    private static Case test(String method, String name, Step... steps) { return QuotedCase.test("PackagePricer", quotes -> new Object[] {quotes}, "", method, name, steps); }
    private static Step cost(List<Leg> l) { return Step.of("cost(" + names(l) + ")", "cost", l); }
    private static Step middle(List<Leg> l) { return Step.of("middle(" + names(l) + ")", "middle", l); }
    private static Step available(List<Leg> l) { return Step.of("available(" + names(l) + ")", "available", l); }
    private static Step affordable(List<Leg> l, int count, int limit) { return Step.of("affordable(" + names(l) + ", count=" + count + ", limit=" + limit + ")", "affordable", new OptionPackage(l, count, limit)); }
    private static Case combine(String name, List<Leg> a, List<Leg> b) { return test("combine", name, Step.of("combine(" + names(a) + ", " + names(b) + ")", "combine", a, b)); }

    static List<Case> all() {
        return List.of(
            test("cost", "One leg to buy", cost(BUY_A).at(QA)),
            test("cost", "One leg to sell", cost(SELL_B).at(QB)),
            test("cost", "Several legs with ratios", cost(FLY).at(QA, QB, QD)),
            test("cost", "Paying and getting the same", cost(List.of(buy(A, 1), sell(B, 2))).at(q(A, 110, 5, 120, 5), q(B, 60, 5, 70, 5))),
            test("cost", "Nobody on the side we need", cost(SPREAD).at(QA, q(B, 0, 0, 70, 20))),
            test("cost", "Nobody on the side we don't need", cost(BUY_A).at(q(A, 0, 0, 250, 9))),
            test("cost", "A leg that isn't listed", cost(SPREAD).at(QA).note("C105 isn't listed")),
            test("cost", "The market moves", cost(BUY_A).at(QA), cost(BUY_A).at(q(A, 260, 12, 270, 9))),
            test("middle", "One leg to buy", middle(BUY_A).at(QA)),
            test("middle", "Halves are kept", middle(SELL_B).at(QB)),
            test("middle", "Several legs with ratios", middle(FLY).at(QA, QB, QD)),
            test("middle", "It needs a bid, even to buy", middle(BUY_A).at(q(A, 0, 0, 250, 9))),
            test("middle", "It needs an ask, even to sell", middle(SPREAD).at(QA, q(B, 65, 30, 0, 0))),
            test("middle", "A leg that isn't listed", middle(SPREAD).at(QA).note("C105 isn't listed")),
            test("available", "One leg to buy", available(BUY_A).at(QA)),
            test("available", "One leg to sell", available(SELL_B).at(QB)),
            test("available", "Only whole packages", available(List.of(sell(B, 3))).at(q(B, 65, 11, 70, 20))),
            test("available", "Too few for even one", available(List.of(buy(A, 2))).at(q(A, 240, 12, 250, 1))),
            test("available", "The leg with the least decides", available(List.of(buy(A, 1), sell(B, 2))).at(QA, q(B, 65, 10, 70, 20))),
            test("available", "Nobody on the side we need", available(SPREAD).at(QA, q(B, 0, 0, 70, 20))),
            test("available", "A leg that isn't listed", available(SPREAD).at(QA).note("C105 isn't listed")),
            test("affordable", "All we want", affordable(SPREAD, 5, 200).at(QA, QB)),
            test("affordable", "Fewer are available", affordable(SPREAD, 20, 200).at(QA, QB)),
            test("affordable", "Exactly at the limit, and just over it", affordable(SPREAD, 5, 185).at(QA, QB), affordable(SPREAD, 5, 184)),
            test("affordable", "We must get at least 200", affordable(List.of(sell(A, 1)), 5, -200).at(q(A, 210, 10, 220, 10)), affordable(List.of(sell(A, 1)), 5, -200).at(q(A, 190, 10, 200, 10))),
            test("affordable", "Nobody on the side we need", affordable(SPREAD, 5, 200).at(QA, q(B, 0, 0, 70, 20))),
            combine("Different contracts", BUY_A, SELL_B),
            combine("The same contract, bought twice", BUY_A, List.of(buy(A, 2))),
            combine("Bought more than sold", List.of(buy(A, 3)), List.of(sell(A, 1))),
            combine("Sold more than bought", List.of(buy(A, 1)), List.of(sell(A, 3))),
            combine("Bought and sold equally", SPREAD, List.of(buy(B, 1), sell(D, 1))),
            combine("Nothing is left", BUY_A, List.of(sell(A, 1))),
            combine("They stay in the order they first appear", List.of(buy(A, 1), buy(D, 1)), List.of(sell(B, 1), sell(A, 2), buy(E, 1))));
    }
}
