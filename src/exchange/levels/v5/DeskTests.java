package exchange.levels.v5;

import static exchange.core.Script.call;
import static exchange.core.Script.callAs;
import static exchange.levels.v3.EasyModel.note;

import desk.*;
import exchange.core.Cases.Case;
import exchange.core.Script;
import exchange.core.Script.Call;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The small tests for each method of VolatilityDesk. The player chooses the orders, so Street checks promises instead of
 * fixed answers. Each call has a delta of 50, each put of -50, and a sold put at 100.00 loses 220,000 in the crash.
 */
final class DeskTests {
    private DeskTests() {}

    private static final Contract C100 = c(30, 10000, Right.CALL), C105 = c(30, 10500, Right.CALL), P100 = c(30, 10000, Right.PUT), P95 = c(30, 9500, Right.PUT), NEAR = c(9, 10000, Right.CALL), NEAR_PUT = c(9, 10000, Right.PUT), HIGH_PUT = c(9, 10500, Right.PUT);
    private static final DeskRules RULES = new DeskRules("ACME", 5, 300, 100, 2000, List.of(new Scenario("Crash", -20, 20), new Scenario("Jump", 20, 20)), 1_100_000);

    private static Contract c(int expiry, int strike, Right r) { return new Contract("ACME", expiry, strike, r); }
    private static Leg buy(Contract c) { return new Leg(c, Side.BUY, 1); }
    private static Leg sell(Contract c) { return new Leg(c, Side.SELL, 1); }

    private static Call shares(int bid, int ask) { return call("onShares", bid, ask); }
    private static final Call OPEN = shares(9997, 10003);
    /** Prices 2 below and 2 above this one, 50 contracts each. */
    private static Call quote(Contract c, int middle) { return call("onQuote", new OptionQuote(c, middle - 2, 50, middle + 2, 50)); }
    private static Call noAsk(Contract c, int bid) { return call("onQuote", new OptionQuote(c, bid, 50, 0, 0)); }
    private static Call request(int count, int limit, Leg... legs) { return call("request", new OptionPackage(List.of(legs), count, limit)); }
    private static Call request(int count, Leg... legs) { return request(count, 1000, legs); }
    private static Call losing(String loss, Call c) { return note(loss, c); }

    private static final Call OPTIONS = call("options"), HEDGE = call("hedge"), SHARES = call("shares"), PROFIT = call("profit"), STOP = call("stop"),
        UNTIL_DONE = callAs("options()  // again and again, and all orders trade in full, until the work is done", "options", 40),
        TRADED = callAs("onOption(...)  // every order trades in full, and is over", "onOption", "all"),
        ONE = callAs("onOption(...)  // every order trades 1 contract, and is over", "onOption", "one"),
        NONE = callAs("onOption(...)  // every order is over, and nothing traded", "onOption", "none"),
        REFUSED = callAs("onOption(...)  // every order is refused", "onOption", "refused"),
        FIRST = callAs("onOption(...)  // only the first order trades, and all are over", "onOption", "first"),
        BEGUN = callAs("onOption(...)  // every order trades 1 contract, and isn't over", "onOption", "begun"),
        HEDGED = callAs("onHedge(...)  // the hedge trades in full", "onHedge", "all"),
        HEDGED_TWICE = callAs("onHedge(...)  // the hedge trades in full, and the same fill comes twice", "onHedge", "twice"),
        CANCELLED = callAs("onHedge(...)  // the hedge is cancelled", "onHedge", "cancelled"),
        LATE = callAs("onHedge(...)  // the hedge is cancelled, and then a fill of 100 still arrives", "onHedge", "late"),
        MISSING = callAs("onQuote(...)  // nobody trades the missing leg any more", "onQuote", "the missing leg"),
        DIES = callAs("start(rules, model, log)  // the program died", "start"),
        MORNING = callAs("onQuote(...)  // onShares and all quotes again, as after every start", "onQuote"),
        UNANSWERED = call("unanswered");

    private static Call position(Contract c) { return call("position", c); }
    private static Call expire(int close) { return call("expire", 9, close); }

    /** level is 1 to 3. Script asks twice: first for the side that knows what's right, then for the player's. */
    private static Case test(int level, String method, String name, Object... calls) {
        Street.Market[] market = {null};
        List<Call> all = new ArrayList<>();
        for (Object o : calls) if (o instanceof Call c) all.add(c); else all.addAll(Arrays.asList((Call[]) o));
        return Script.fresh("exchange.levels.v5.Street", () -> {
            boolean player = market[0] != null;
            Street.Market m = player ? market[0] : new Street.Market(level, RULES);
            market[0] = player ? null : m;
            return new Object[] {m, player};
        }).compare("request", v -> ((Verdict) v).allowed() ? "allowed" : "refused").test(method, name, all.toArray(Call[]::new));
    }

    /** This many of one leg, requested and traded in full. */
    private static Call[] owns(int count, Leg leg) { return new Call[] {OPEN, quote(leg.contract(), 250), request(count, leg), OPTIONS, TRADED, UNTIL_DONE}; }
    private static final Call[] SPREAD = {OPEN, quote(C100, 250), quote(C105, 100)};

    static List<Case> first() { return first(1); }
    static List<Case> second() { return second(2); }

    private static List<Case> first(int v) {
        String limit = "maxLoss is 1,100,000, and each could lose 220,000";
        return List.of(
            test(v, "request", "A small one", OPEN, quote(C100, 250), request(1, buy(C100))),
            test(v, "request", "As much as we may lose, and no more", OPEN, quote(P100, 250), losing(limit, request(6, sell(P100))), request(5, sell(P100))),
            test(v, "request", "What we promised already counts", OPEN, quote(P100, 250), quote(P95, 250), losing(limit, request(3, sell(P100))), losing("each could lose 170,000", request(3, sell(P95))), request(2, sell(P95))),
            test(v, "request", "What we refused doesn't count", OPEN, quote(P100, 250), quote(P95, 250), losing(limit, request(6, sell(P100))), losing("each could lose 170,000", request(5, sell(P95)))),
            test(v, "request", "No volatility without a bid and an ask", OPEN, noAsk(C100, 248), request(1, buy(C100)), quote(C100, 250), request(1, buy(C100))),
            test(v, "request", "An empty quote keeps the old volatility", OPEN, quote(P100, 250), noAsk(P100, 248), losing(limit, request(6, sell(P100))), request(5, sell(P100))),
            test(v, "options", "Nothing to do without a request", OPEN, quote(C100, 250), OPTIONS),
            test(v, "options", "One leg", OPEN, quote(C100, 250), request(8, buy(C100)), OPTIONS, TRADED, UNTIL_DONE),
            test(v, "options", "Two legs, at most 5 loose", SPREAD, request(8, buy(C100), sell(C105)), OPTIONS, TRADED, UNTIL_DONE),
            test(v, "options", "Two of one leg for each of the other", SPREAD, request(8, buy(C100), new Leg(C105, Side.SELL, 2)), OPTIONS, TRADED, UNTIL_DONE),
            test(v, "options", "Too expensive to begin", SPREAD, note("one costs 252 - 98 = 154", request(8, 150, buy(C100), sell(C105))), OPTIONS, quote(C100, 240), UNTIL_DONE),
            test(v, "options", "One leg isn't for sale", OPEN, quote(C100, 250), quote(C105, 100), noAsk(C100, 248), request(8, buy(C100), sell(C105)), OPTIONS, quote(C100, 250), UNTIL_DONE),
            test(v, "options", "Orders trade only partly", SPREAD, request(8, buy(C100), sell(C105)), OPTIONS, ONE, OPTIONS, NONE, UNTIL_DONE),
            test(v, "options", "Two requests at once", SPREAD, quote(P100, 250), quote(P95, 100), request(8, buy(C100), sell(C105)), request(7, buy(P95), sell(P100)), OPTIONS, TRADED, UNTIL_DONE),
            test(v, "hedge", "Nothing to hedge", OPEN, HEDGE),
            test(v, "hedge", "Inside the band of 300", owns(4, buy(C100)), note("4 calls with a delta of 50 each", HEDGE)),
            test(v, "hedge", "Too far above 0", owns(10, buy(C100)), note("10 calls with a delta of 50 each", HEDGE)),
            test(v, "hedge", "Too far below 0", owns(10, sell(C100)), note("-10 calls with a delta of 50 each", HEDGE)),
            test(v, "hedge", "The shares we own count", owns(10, buy(C100)), HEDGE, HEDGED, HEDGE),
            test(v, "position", "0 for what we never traded", OPEN, quote(C100, 250), position(C100)),
            test(v, "position", "A request alone changes nothing", OPEN, quote(C100, 250), request(4, buy(C100)), position(C100)),
            test(v, "position", "Bought and sold", SPREAD, request(8, buy(C100), sell(C105)), OPTIONS, TRADED, UNTIL_DONE, position(C100), position(C105)),
            test(v, "position", "Only what has traded counts", SPREAD, request(8, buy(C100), sell(C105)), OPTIONS, ONE, position(C100), position(C105)),
            test(v, "shares", "0 at first", OPEN, SHARES),
            test(v, "shares", "After a hedge", owns(10, buy(C100)), HEDGE, HEDGED, SHARES),
            test(v, "profit", "0 at first", OPEN, quote(C100, 250), PROFIT),
            test(v, "profit", "Bought at 252, worth 250", owns(4, buy(C100)), PROFIT),
            test(v, "profit", "Sold at 248, and the price falls", owns(4, sell(C100)), quote(C100, 200), PROFIT),
            test(v, "profit", "An empty quote keeps the old price", owns(4, buy(C100)), noAsk(C100, 300), PROFIT),
            test(v, "profit", "Hedges count too", owns(10, buy(C100)), HEDGE, HEDGED, PROFIT, shares(9897, 9903), quote(C100, 250), PROFIT));
    }

    private static List<Case> second(int v) {
        List<Case> out = new ArrayList<>(first(v));
        out.addAll(List.of(
            test(v, "options", "Refused orders are tried again", SPREAD, request(8, buy(C100), sell(C105)), OPTIONS, REFUSED, UNTIL_DONE, position(C100), position(C105)),
            test(v, "options", "The missing leg never comes", SPREAD, request(5, buy(C100), sell(C105)), OPTIONS, FIRST, MISSING, callAs("options()  // for 14 moments, or until the legs are even", "options", 14)),
            test(v, "hedge", "A hedge on its way counts", owns(10, buy(C100)), HEDGE, HEDGE),
            test(v, "hedge", "The hedge was cancelled", owns(10, buy(C100)), HEDGE, CANCELLED, HEDGE),
            test(v, "shares", "The same fill twice", owns(10, buy(C100)), HEDGE, HEDGED_TWICE, SHARES),
            test(v, "shares", "A fill after the cancel", owns(10, buy(C100)), HEDGE, LATE, SHARES),
            test(v, "profit", "The same fill twice", owns(10, buy(C100)), HEDGE, HEDGED_TWICE, PROFIT),
            test(v, "stop", "No more requests", OPEN, quote(C100, 250), request(1, buy(C100)), STOP, request(1, buy(C100))),
            test(v, "stop", "No new packages", SPREAD, request(8, buy(C100), sell(C105)), STOP, OPTIONS),
            test(v, "stop", "Loose legs still need care", SPREAD, request(8, buy(C100), sell(C105)), OPTIONS, FIRST, STOP, UNTIL_DONE, OPTIONS),
            test(v, "stop", "Hedging goes on", owns(10, buy(C100)), STOP, HEDGE),
            test(v, "expire", "Nothing ends yet", owns(4, buy(C100)), expire(10200), position(C100)),
            test(v, "expire", "A call we own turns into shares", owns(4, buy(NEAR)), expire(10200), SHARES, position(NEAR)),
            test(v, "expire", "Worth nothing", owns(4, buy(NEAR)), expire(9900), SHARES, position(NEAR)),
            test(v, "expire", "Two that we sold", OPEN, quote(NEAR, 250), quote(HIGH_PUT, 750), request(1, sell(HIGH_PUT)), request(2, sell(NEAR)), OPTIONS, TRADED, UNTIL_DONE, expire(10200), SHARES),
            test(v, "expire", "The profit afterwards", owns(4, buy(NEAR)), expire(10200), shares(10197, 10203), PROFIT, shares(10297, 10303), PROFIT),
            test(v, "expire", "Shares from options are hedged", owns(5, buy(NEAR)), expire(10200), shares(10197, 10203), HEDGE, HEDGED, SHARES),
            test(v, "expire", "Old promises are gone", owns(5, sell(NEAR_PUT)), expire(10200), shares(9997, 10003), quote(P100, 250), losing("maxLoss is 1,100,000, and each could lose 220,000", request(5, sell(P100))))));
        out.sort(java.util.Comparator.comparingInt(c -> ORDER.indexOf(c.method())));
        return out;
    }

    static List<Case> third() {
        List<Case> out = new ArrayList<>(second(3));
        out.addAll(List.of(
            test(3, "start", "Positions survive", owns(4, buy(C100)), DIES, position(C100)),
            test(3, "start", "Shares survive", owns(10, buy(C100)), HEDGE, HEDGED, DIES, SHARES),
            test(3, "start", "Dying twice", owns(4, buy(C100)), DIES, DIES, position(C100)),
            test(3, "start", "The work goes on", SPREAD, request(8, buy(C100), sell(C105)), OPTIONS, FIRST, DIES, MORNING, UNTIL_DONE, position(C100), position(C105)),
            test(3, "start", "Reports about orders from before", SPREAD, request(8, buy(C100), sell(C105)), OPTIONS, DIES, MORNING, TRADED, position(C100), position(C105), UNTIL_DONE),
            test(3, "start", "A hedge on its way still counts", owns(10, buy(C100)), HEDGE, DIES, MORNING, HEDGE, HEDGED, SHARES),
            test(3, "start", "The profit is the same", owns(10, buy(C100)), HEDGE, HEDGED, DIES, MORNING, PROFIT),
            test(3, "start", "Promises survive", OPEN, quote(P100, 250), quote(P95, 250), losing("maxLoss is 1,100,000, and each could lose 220,000", request(3, sell(P100))), DIES, MORNING, losing("each could lose 170,000", request(3, sell(P95)))),
            test(3, "start", "It stays stopped", OPEN, quote(C100, 250), STOP, DIES, MORNING, request(1, buy(C100))),
            test(3, "start", "What ended stays ended", owns(4, buy(NEAR)), expire(10200), DIES, position(NEAR), SHARES),
            test(3, "unanswered", "Nothing was sent", OPEN, quote(C100, 250), request(4, buy(C100)), DIES, UNANSWERED),
            test(3, "unanswered", "Sent, and no answer yet", OPEN, quote(C100, 250), request(4, buy(C100)), OPTIONS, DIES, UNANSWERED),
            test(3, "unanswered", "Orders that are over don't count", SPREAD, request(1, buy(C100)), request(1, sell(C105)), OPTIONS, TRADED, DIES, UNANSWERED),
            test(3, "unanswered", "A fill alone doesn't end it", OPEN, quote(C100, 250), request(4, buy(C100)), OPTIONS, BEGUN, DIES, UNANSWERED, position(C100)),
            test(3, "unanswered", "Several orders, lowest id first", SPREAD, quote(P100, 250), request(4, sell(P100)), request(4, buy(C100)), request(4, sell(C105)), OPTIONS, DIES, UNANSWERED)));
        return out;
    }

    private static final List<String> ORDER = List.of("request", "options", "hedge", "position", "shares", "profit", "stop", "expire");
}
