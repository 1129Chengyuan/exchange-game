package exchange.levels.v4;

import static exchange.core.Script.call;
import static exchange.core.Script.callAs;
import static exchange.levels.v3.EasyModel.note;
import static exchange.levels.v3.EasyModel.plain;
import static exchange.levels.v4.VegaShop.*;

import desk.*;
import exchange.core.Cases.Case;
import exchange.core.Script;
import exchange.core.Script.Call;
import java.util.List;

/** The small tests for each method of VegaBuyer. A quote isn't a call to the player's class: it changes what quotes says. */
final class VegaBuyerTests {
    private VegaBuyerTests() {}

    /** The first of the two is the one with the right answers. */
    private static Script buyer(double target, double perExpiry) {
        boolean[] player = {true};
        return Script.fresh("exchange.levels.v4.VegaShop", () -> new Object[] {player[0] = !player[0], target, perExpiry});
    }

    private static Call quote(Contract c, int ask, int size) {
        String more = ask == 0 ? "nobody sells it now" : size + " for sale at " + ask + ", volatility " + plain(ask / 10.0) + ", vega " + plain(MODEL.greeks(c, 10000, ask / 10.0).vega());
        return callAs("// " + c + ": " + more, "quote", new OptionQuote(c, Math.max(1, ask - 10), 50, ask, ask == 0 ? 0 : size));
    }
    private static Call unlist(Contract c) { return callAs("// " + c + ": not listed any more", "unlist", c); }
    private static Call next() { return call("next", 10000); }
    private static Call first(int target, int perExpiry) { return note("target " + target + ", limit 26, maxPerExpiry " + perExpiry, next()); }
    private static Call fill(long id, int price, int n) { return call("on", new OptionReport.Fill(id, price, n)); }
    private static Call done(long id) { return call("on", new OptionReport.Done(id)); }
    private static Call refused(long id) { return call("on", new OptionReport.Refused(id, "Too busy")); }
    private static Call owned(Contract c) { return call("owned", c); }
    private static Call vega(int spot) { return call("vega", spot); }

    static List<Case> all() {
        Call ten = quote(FIRST, 200, 50);
        return List.of(
            buyer(105, 1000).test("next", "As many whole contracts as fit", ten, first(105, 1000)),
            buyer(1000, 1000).test("next", "No more than there are for sale", quote(FIRST, 200, 4), first(1000, 1000)),
            buyer(1000, 1000).test("next", "Nobody sells anything", quote(FIRST, 0, 0), first(1000, 1000)),
            buyer(1000, 1000).test("next", "The lowest volatility goes first", quote(FIRST, 240, 3), quote(SECOND, 200, 4), quote(LATER, 220, 5), first(1000, 1000)),
            buyer(1000, 1000).test("next", "Equal volatility, so the order of allowed", quote(SECOND, 200, 4), quote(FIRST, 200, 3), first(1000, 1000)),
            buyer(1000, 1000).test("next", "At the limit, and above it", quote(FIRST, 261, 5), quote(SECOND, 260, 5), first(1000, 1000)),
            buyer(104, 60).test("next", "One expiry is full", ten, quote(SECOND, 210, 50), quote(LATER, 220, 50), first(104, 60)),
            buyer(15, 1000).test("next", "One doesn't fit, but the next does", quote(LATER, 200, 5), quote(FIRST, 220, 5), first(15, 1000)),
            buyer(1000, 1000).test("next", "It waits until all orders are over", quote(FIRST, 200, 3), quote(LATER, 220, 5), first(1000, 1000), next(), done(1), next(), done(2), next()),
            buyer(100, 1000).test("next", "What we own counts", ten, first(100, 1000), fill(1, 200, 4), done(1), next(), refused(2), next()),
            buyer(100, 1000).test("owned", "0 at first, and an order alone changes nothing", ten, owned(FIRST), first(100, 1000), owned(FIRST)),
            buyer(100, 1000).test("owned", "Several fills of one order", ten, first(100, 1000), fill(1, 200, 4), owned(FIRST), fill(1, 200, 3), done(1), owned(FIRST), owned(SECOND)),
            buyer(1000, 1000).test("owned", "One order trades, the other is refused", quote(FIRST, 200, 3), quote(LATER, 220, 5), first(1000, 1000), refused(1), fill(2, 220, 5), done(2), owned(FIRST), owned(LATER)),
            buyer(100, 1000).test("vega", "0 before we own something", ten, vega(10000), first(100, 1000), vega(10000)),
            buyer(1000, 1000).test("vega", "Two contracts together", quote(FIRST, 200, 3), quote(LATER, 220, 5), first(1000, 1000), fill(1, 200, 3), fill(2, 220, 5), vega(10000)),
            buyer(100, 1000).test("vega", "A new quote changes it", ten, first(100, 1000), fill(1, 200, 10), vega(10000), quote(FIRST, 240, 50), vega(10000)),
            buyer(100, 1000).test("vega", "The share price changes it", ten, first(100, 1000), fill(1, 200, 10), vega(10000), note("one has a vega of 11 now", vega(11000))),
            buyer(100, 1000).test("vega", "Without an ask, it uses the limit", ten, first(100, 1000), fill(1, 200, 10), quote(FIRST, 0, 0), note("at 26 points, one has a vega of 13", vega(10000)), unlist(FIRST), vega(10000)));
    }
}
