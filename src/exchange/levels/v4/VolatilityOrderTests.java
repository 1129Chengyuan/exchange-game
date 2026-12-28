package exchange.levels.v4;

import static exchange.core.Script.call;
import static exchange.levels.v3.EasyModel.note;

import desk.*;
import exchange.core.Cases.Case;
import exchange.core.Script;
import exchange.core.Script.Call;
import exchange.levels.v3.EasyModel;
import java.util.List;

/** The small tests for each method of VolatilityOrder. */
final class VolatilityOrderTests {
    private VolatilityOrderTests() {}

    /** With the shares at 100.00, a price of 250 means 25 points. When the shares move by a cent, the option does too. */
    private static final Model MODEL = new EasyModel() {
        @Override public int price(Contract c, int spot, double vol) { return Math.max(0, (int) Math.round(10 * vol + spot - c.strike())); }
        @Override public double volatility(Contract c, int spot, int price) { return (price + c.strike() - spot) / 10.0; }
    };

    private static Script order(Side side, double limit, int maxPerSecond) { return Script.of("VolatilityOrder", new Contract("ACME", 30, 10000, Right.CALL), side, 20, limit, MODEL, 3, maxPerSecond); }
    private static Call best(int spot) { return call("bestPrice", spot); }
    private static Call next(int spot, long millis) { return call("next", spot, millis); }
    private static Call filled(int n) { return call("filled", n); }

    /** Says which volatility this price and the next one mean. */
    private static Call means(String limit, int spot, int price) {
        return note(limit + ". " + price + " means " + MODEL.volatility(new Contract("ACME", 30, 10000, Right.CALL), spot, price) + ", and " + (price + 1) + " means " + MODEL.volatility(new Contract("ACME", 30, 10000, Right.CALL), spot, price + 1), best(spot));
    }

    static List<Case> all() {
        Script buy = order(Side.BUY, 25, 3), sell = order(Side.SELL, 25, 3), few = order(Side.BUY, 25, 2);
        Call start = note("BUY 20 at 25 or less, minMove 3, 3 messages a second. At this share price, 250 means 25.0", next(10000, 0)),
            startSell = note("SELL 20 at 25 or more, minMove 3, 3 messages a second. At this share price, 250 means 25.0", next(10000, 0)),
            startFew = note("BUY 20 at 25 or less, minMove 3, 2 messages a second. At this share price, 250 means 25.0", next(10000, 0)),
            left = call("left"), at = call("waitingAt");
        return List.of(
            buy.test("bestPrice", "Exactly the limit is fine", means("BUY at 25 or less", 10000, 250)),
            order(Side.BUY, 25.07, 3).test("bestPrice", "A buyer stays below the limit", means("BUY at 25.07 or less", 10000, 250)),
            order(Side.SELL, 25.03, 3).test("bestPrice", "A seller stays above the limit", means("SELL at 25.03 or more", 10000, 250)),
            buy.test("bestPrice", "It moves with the shares", means("BUY at 25 or less", 10000, 250), means("BUY at 25 or less", 10020, 270), means("BUY at 25 or less", 9900, 150)),
            buy.test("bestPrice", "Even 1 is too much for a buyer", means("BUY at 25 or less", 9740, 1)),
            sell.test("bestPrice", "A seller wants at least 1", means("SELL at 25 or more", 9740, 1)),
            buy.test("next", "The first order", start),
            buy.test("next", "It already waits at the target", start, next(10000, 100)),
            buy.test("next", "A buyer waits too high", start, next(9999, 100)),
            sell.test("next", "A seller waits too low", startSell, next(10001, 100)),
            buy.test("next", "Too shy, and at least minMove apart", start, next(10002, 100), next(10003, 200)),
            sell.test("next", "A seller is too shy", startSell, next(9998, 100), next(9997, 200)),
            buy.test("next", "The last message is for danger", start, next(10010, 100), next(10020, 200), next(9990, 300)),
            few.test("next", "No message left in danger", startFew, next(9990, 100), next(9980, 200)),
            few.test("next", "A message is recent for 999 ms", startFew, next(9990, 100), next(9980, 200), next(9980, 999), next(9980, 1000)),
            buy.test("next", "The target is 0", start, next(9740, 100), next(9740, 200), next(10000, 300)),
            buy.test("next", "A new order is only for what's left", start, filled(5), next(9740, 100), next(10000, 200)),
            buy.test("next", "Nothing left to trade", start, filled(20), next(9990, 100), next(10000, 5000)),
            buy.test("left", "Everything at first", left, start, left),
            buy.test("left", "After two fills", start, filled(5), left, filled(15), left),
            buy.test("waitingAt", "0 before the first order", at, start, at),
            buy.test("waitingAt", "After the price has changed", start, next(9990, 100), at, next(9991, 200), at),
            few.test("waitingAt", "After a cancel", startFew, next(9990, 100), next(9980, 200), at),
            buy.test("waitingAt", "It goes on waiting until all has traded", start, filled(5), at, filled(15), at));
    }
}
