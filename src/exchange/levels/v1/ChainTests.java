package exchange.levels.v1;

import static desk.Right.*;
import static exchange.core.Script.call;

import desk.Contract;
import desk.OptionQuote;
import desk.Right;
import exchange.core.Cases.Case;
import exchange.core.Script;
import exchange.core.Script.Call;
import java.util.List;

/** The small tests for each method of Chain, for v1-1 and v1-2. */
final class ChainTests {
    private ChainTests() {}

    private static Contract c(int expiry, int strike, Right right) { return new Contract("ACME", expiry, strike, right); }
    private static Call on(int expiry, int strike, Right right, int bid, int ask) { return call("on", new OptionQuote(c(expiry, strike, right), bid, bid == 0 ? 0 : 10, ask, ask == 0 ? 0 : 10)); }
    private static Call on(int expiry, int strike, Right right) { return on(expiry, strike, right, 200, 210); }
    private static Call quote(int expiry, int strike, Right right) { return call("quote", c(expiry, strike, right)); }
    private static Call expiries() { return call("expiries"); }
    private static Call nearest(int expiry, int price) { return call("nearestStrike", expiry, price); }
    private static Call around(int expiry, Right right, int price, int count) { return call("around", expiry, right, price, count); }
    private static Call today(int day) { return call("today", day); }

    static List<Case> all() {
        Script chain = Script.of("Chain");
        return List.of(
            chain.test("quote", "A contract that isn't listed", quote(9, 10000, CALL)),
            chain.test("quote", "One contract", on(9, 10000, CALL, 240, 255), quote(9, 10000, CALL)),
            chain.test("quote", "The newest prices replace the old ones", on(9, 10000, CALL, 240, 255), on(9, 10000, CALL, 260, 275), quote(9, 10000, CALL)),
            chain.test("quote", "A call and a put are two contracts", on(9, 10000, CALL, 240, 255), on(9, 10000, PUT, 180, 190), quote(9, 10000, CALL), quote(9, 10000, PUT)),
            chain.test("quote", "Another strike or expiry isn't listed", on(9, 10000, CALL), quote(9, 10500, CALL), quote(30, 10000, CALL)),
            chain.test("quote", "Listed, but nobody is there", on(9, 10000, CALL, 0, 0), quote(9, 10000, CALL)),
            chain.test("quote", "Gone after its expiry day", on(9, 10000, CALL), on(30, 10000, CALL), today(10), quote(9, 10000, CALL), quote(30, 10000, CALL)),
            chain.test("expiries", "Nothing is listed", expiries()),
            chain.test("expiries", "Earliest first", on(30, 10000, CALL), on(9, 10000, CALL), on(17, 10000, CALL), expiries()),
            chain.test("expiries", "Each one only once", on(9, 10000, CALL), on(9, 10500, CALL), on(9, 10000, PUT), expiries()),
            chain.test("expiries", "Puts count too", on(9, 10000, CALL), on(30, 10000, PUT), expiries()),
            chain.test("expiries", "A quote with nobody there counts", on(9, 10000, CALL, 0, 0), expiries()),
            chain.test("expiries", "The expiry day itself, and the day after", on(9, 10000, CALL), on(9, 10000, PUT), on(30, 10000, CALL), today(9), expiries(), today(10), expiries()),
            chain.test("nearestStrike", "Nothing is listed for this expiry", on(30, 10000, CALL), nearest(9, 10000)),
            chain.test("nearestStrike", "The closest one below or above", on(9, 10000, CALL), on(9, 10500, CALL), nearest(9, 10100), nearest(9, 10400)),
            chain.test("nearestStrike", "Exactly at a strike", on(9, 9500, CALL), on(9, 10000, CALL), on(9, 10500, CALL), nearest(9, 10000)),
            chain.test("nearestStrike", "Equally close, so the lower one", on(9, 10500, CALL), on(9, 10000, CALL), nearest(9, 10250)),
            chain.test("nearestStrike", "Equally close, a call and a put", on(9, 10000, PUT), on(9, 10500, CALL), nearest(9, 10250)),
            chain.test("nearestStrike", "Calls and puts together", on(9, 10000, CALL), on(9, 10500, PUT), nearest(9, 10000), nearest(9, 10500)),
            chain.test("nearestStrike", "Below or above every strike", on(9, 10000, CALL), on(9, 10500, CALL), nearest(9, 8000), nearest(9, 12000)),
            chain.test("nearestStrike", "Other expiries don't count", on(9, 9000, CALL), on(30, 10000, CALL), nearest(9, 10000)),
            chain.test("around", "One on each side", on(9, 9500, CALL), on(9, 10000, CALL), on(9, 10500, CALL), on(9, 11000, CALL), around(9, CALL, 10200, 1)),
            chain.test("around", "A strike at the price isn't above it", on(9, 9500, CALL), on(9, 10000, CALL), on(9, 10500, CALL), around(9, CALL, 10000, 1)),
            chain.test("around", "Lowest strike first", on(9, 11000, CALL), on(9, 9500, CALL), on(9, 10500, CALL), on(9, 10000, CALL), around(9, CALL, 10200, 2)),
            chain.test("around", "One side has too few", on(9, 10000, CALL), on(9, 10500, CALL), on(9, 11000, CALL), on(9, 11500, CALL), around(9, CALL, 10200, 2)),
            chain.test("around", "Only this right and this expiry", on(9, 10000, CALL), on(9, 10000, PUT), on(30, 10000, CALL), around(9, CALL, 10000, 3), around(9, PUT, 10000, 3)),
            chain.test("around", "Nothing to show", on(9, 10000, CALL), around(9, PUT, 10000, 2), around(30, CALL, 10000, 2)),
            chain.test("around", "It shows the newest prices", on(9, 10000, CALL, 240, 255), on(9, 10000, CALL, 260, 275), around(9, CALL, 10000, 1)),
            chain.test("around", "Expired contracts are gone", on(9, 10000, CALL), today(10), around(9, CALL, 10000, 1)));
    }
}
