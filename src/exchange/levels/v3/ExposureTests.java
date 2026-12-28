package exchange.levels.v3;

import static exchange.core.Script.call;
import static exchange.levels.v3.EasyModel.note;
import static exchange.levels.v3.EasyModel.plain;

import desk.*;
import exchange.core.Cases.Case;
import exchange.core.Script;
import exchange.core.Script.Call;
import java.util.List;

/** The small tests for each method of Exposure. */
final class ExposureTests {
    private ExposureTests() {}

    /** Here the Greeks change with the market, so that old ones are noticed. */
    private static final Model MODEL = new EasyModel() {
        @Override public Greeks greeks(Contract c, int spot, double vol) {
            double away = (spot - c.strike()) / 100.0;
            return new Greeks((c.right() == Right.CALL ? 50 : -50) + away, 1, 10 - Math.abs(away), -vol / 5);
        }
    };
    private static final Contract CALL = new Contract("ACME", 30, 10000, Right.CALL), PUT = new Contract("ACME", 30, 10000, Right.PUT),
        LATER = new Contract("ACME", 58, 10000, Right.CALL), ZETA = new Contract("ZETA", 30, 5000, Right.CALL);

    private static Call position(Contract c, int n) { return call("position", c, n); }
    private static Call shares(int n) { return call("shares", "ACME", n); }
    private static Call price(int p) { return call("sharePrice", "ACME", p); }
    private static Call volatility(Contract c, double v) { return call("volatility", c, v); }
    private static Call total(String stock) { return call("total", stock); }
    private static Call expiry(int day) { return call("expiry", "ACME", day); }
    private static Call vega() { return call("vega"); }

    /** Adds what the model says about one contract from this call on. */
    private static Call one(Contract c, int spot, double vol, Call call) { return note("one has " + plain(MODEL.greeks(c, spot, vol)), call); }

    static List<Case> all() {
        Script s = Script.of("Exposure", MODEL);
        Call open = price(10000), callVol = one(CALL, 10000, 25, volatility(CALL, 25)), putVol = one(PUT, 10000, 25, volatility(PUT, 25)),
            laterVol = one(LATER, 10000, 20, volatility(LATER, 20)), zetaPrice = call("sharePrice", "ZETA", 5000), zetaVol = one(ZETA, 5000, 30, volatility(ZETA, 30));
        return List.of(
            s.test("total", "A stock you've never heard of", total("NOPE")),
            s.test("total", "Ten of one contract", position(CALL, 10), open, callVol, total("ACME")),
            s.test("total", "Short contracts count below 0", position(CALL, -10), open, callVol, total("ACME")),
            s.test("total", "Zeros until everything is known", position(CALL, 10), total("ACME"), open, total("ACME"), callVol, total("ACME")),
            s.test("total", "The position can come last", open, callVol, total("ACME"), position(CALL, 10), total("ACME")),
            s.test("total", "Shares only add to delta", shares(500), total("ACME"), position(CALL, 10), open, callVol, total("ACME"), shares(-300), total("ACME")),
            s.test("total", "The market moves", position(CALL, 10), open, callVol, total("ACME"), one(CALL, 10200, 25, price(10200)), total("ACME"), one(CALL, 10200, 30, volatility(CALL, 30)), total("ACME")),
            s.test("total", "A new position replaces the old one", open, callVol, position(CALL, 10), position(CALL, 4), total("ACME"), position(CALL, 0), total("ACME")),
            s.test("total", "Sold, and bought again at another price", open, callVol, position(CALL, 10), position(CALL, 0), one(CALL, 10200, 25, price(10200)), position(CALL, 10), total("ACME")),
            s.test("total", "Two contracts, and one of another stock", open, zetaPrice, callVol, putVol, zetaVol, position(CALL, 10), position(PUT, 5), position(ZETA, 20), total("ACME")),
            s.test("expiry", "An expiry we have nothing for", open, callVol, position(CALL, 10), expiry(58)),
            s.test("expiry", "Only the contracts of that day", open, callVol, laterVol, position(CALL, 10), position(LATER, 2), expiry(30), expiry(58)),
            s.test("expiry", "Shares don't count", open, callVol, position(CALL, 10), shares(500), expiry(30)),
            s.test("expiry", "Another stock with the same expiry", open, zetaPrice, callVol, zetaVol, position(CALL, 10), position(ZETA, 20), expiry(30)),
            s.test("vega", "0 when we have nothing", vega()),
            s.test("vega", "All stocks together", open, zetaPrice, callVol, zetaVol, position(CALL, 10), position(ZETA, 5), vega()),
            s.test("vega", "Short contracts take away", open, callVol, laterVol, position(CALL, 10), position(LATER, -4), vega()),
            s.test("vega", "It follows the share price", open, callVol, position(CALL, 10), vega(), one(CALL, 10200, 25, price(10200)), vega()),
            s.test("vega", "A contract without a volatility", open, callVol, position(CALL, 10), position(LATER, 5), vega()));
    }
}
