package exchange.levels.s6;

import static exchange.core.Script.call;
import static exchange.core.Script.callAs;

import desk.Order;
import desk.Side;
import desk.Verdict;
import exchange.core.Cases.Case;
import exchange.core.Script;
import exchange.core.Script.Call;
import java.util.List;

/** The small tests for each method of RiskGate, for 6-1 and 6-2. The names say the limits, because the calls don't show them. */
final class GateTests {
    private GateTests() {}

    private static final Side BUY = Side.BUY, SELL = Side.SELL;
    private static final Call ACME = call("lastPrice", "ACME", 2000), STOP = call("stop"), STOPPED = call("stopped");

    private static Call check(Side side, int shares, String stock, int price, int position, long millis) {
        return callAs(String.format("check(%s %d %s at %d, position=%d, millis=%d)", side, shares, stock, price, position, millis),
            "check", new Order(1, "Mara", stock, side, price, shares), position, millis);
    }

    /** An order with nothing wrong, so only its time can matter. */
    private static Call fine(long millis) { return check(BUY, 100, "ACME", 2000, 0, millis); }

    /** The wording of a reason is up to the player, but there has to be one. */
    private static Object answer(Object o) {
        Verdict v = (Verdict) o;
        return v.allowed() ? "allowed" : v.reason() == null || v.reason().isBlank() ? "refused without a reason" : "refused with a reason";
    }

    private static Script gate(int perSecond) { return Script.of("RiskGate", 2000, 5000, 5, perSecond).compare("check", GateTests::answer); }

    static List<Case> all() {
        Script five = gate(5), two = gate(2);
        return List.of(
            five.test("check", "An order that breaks no rule", ACME, check(BUY, 300, "ACME", 2000, 0, 1000)),
            five.test("check", "0 shares or fewer", ACME, check(BUY, 0, "ACME", 2000, 0, 1000), check(BUY, -500, "ACME", 2000, 0, 2000)),
            five.test("check", "At most 2,000 shares in one order", ACME, check(BUY, 2000, "ACME", 2000, 0, 1000), check(BUY, 2001, "ACME", 2000, 0, 2000)),
            five.test("check", "Owning at most 5,000", ACME, check(BUY, 1000, "ACME", 2000, 4000, 1000), check(BUY, 1000, "ACME", 2000, 4001, 2000)),
            five.test("check", "Being short at most 5,000", ACME, check(SELL, 1000, "ACME", 2000, -4000, 1000), check(SELL, 1000, "ACME", 2000, -4001, 2000)),
            five.test("check", "Over 5,000, but closer to 0", ACME, check(SELL, 300, "ACME", 2000, 5800, 1000), check(BUY, 300, "ACME", 2000, -5800, 2000)),
            five.test("check", "Over 5,000, and further from 0", ACME, check(BUY, 100, "ACME", 2000, 5800, 1000), check(SELL, 100, "ACME", 2000, -5800, 2000)),
            five.test("check", "A stock without a price", ACME, check(BUY, 100, "OAK", 2000, 0, 1000)),
            five.test("check", "Each stock has its own price", ACME, call("lastPrice", "OAK", 8000), check(BUY, 100, "OAK", 8000, 0, 1000), check(BUY, 100, "ACME", 2000, 0, 2000), check(BUY, 100, "ACME", 8000, 0, 3000)),
            five.test("check", "Only the newest price counts", ACME, call("lastPrice", "ACME", 3000), check(BUY, 100, "ACME", 3000, 0, 1000), check(BUY, 100, "ACME", 2000, 0, 2000)),
            five.test("check", "At most 5 percent above the last price", ACME, check(BUY, 100, "ACME", 2100, 0, 1000), check(BUY, 100, "ACME", 2101, 0, 2000)),
            five.test("check", "At most 5 percent below the last price", ACME, check(SELL, 100, "ACME", 1900, 0, 1000), check(SELL, 100, "ACME", 1899, 0, 2000)),
            five.test("check", "When 5 percent is 100.5 cents", call("lastPrice", "ACME", 2010), check(BUY, 100, "ACME", 2110, 0, 1000), check(BUY, 100, "ACME", 2111, 0, 2000)),
            two.test("check", "2 a second: the third is refused", ACME, fine(1800), fine(1900), fine(2100)),
            two.test("check", "2 a second: all at the same moment", ACME, fine(1000), fine(1000), fine(1000)),
            two.test("check", "2 a second: 1,000 ms old doesn't count", ACME, fine(1000), fine(1500), fine(1999), fine(2000)),
            two.test("check", "2 a second: a refused order doesn't count", ACME, check(BUY, 9000, "ACME", 2000, 0, 1000), fine(1100), fine(1200)),
            two.test("check", "2 a second: one refused for the rate", ACME, fine(1000), fine(1100), fine(1900), fine(2000), fine(2100)),
            two.test("check", "2 a second: all stocks together", ACME, call("lastPrice", "OAK", 8000), fine(1000), check(BUY, 100, "OAK", 8000, 0, 1100), fine(1200)),
            five.test("check", "After the red button", ACME, fine(1000), STOP, fine(2000), fine(90_000)),
            five.test("stopped", "Nobody has pressed the button", STOPPED),
            five.test("stopped", "After the button", STOP, STOPPED),
            five.test("stopped", "Pressed twice", STOP, STOP, STOPPED),
            five.test("stopped", "A refused order doesn't press it", ACME, check(BUY, 9000, "ACME", 2000, 0, 1000), STOPPED));
    }
}
