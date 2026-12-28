package exchange.levels.v3;

import static exchange.core.Script.call;
import static exchange.levels.v3.EasyModel.note;

import desk.*;
import exchange.core.Cases.Case;
import exchange.core.Script;
import exchange.core.Script.Call;
import java.util.ArrayList;
import java.util.List;

/** The small tests for each method of ScenarioGate. Every option costs 250 at first. */
final class ScenarioGateTests {
    private ScenarioGateTests() {}

    private static final Model MODEL = new EasyModel();
    private static final Scenario CRASH = new Scenario("Crash", -20, 20), CALM = new Scenario("Calm", 0, -5), JUMP = new Scenario("Jump", 10, 5),
        SLEEPY = new Scenario("Sleepy", 0, -5), ASLEEP = new Scenario("Asleep", 0, -40);
    private static final Contract PUT = new Contract("ACME", 30, 10000, Right.PUT), LOW = new Contract("ACME", 30, 9000, Right.PUT), CALL = new Contract("ACME", 30, 10000, Right.CALL);

    private static Call price(int p) { return call("sharePrice", "ACME", p); }
    private static Call volatility(Contract c, double v) { return call("volatility", c, v); }
    private static Call buy(Contract c, int n) { return call("traded", c, Side.BUY, n); }
    private static Call sell(Contract c, int n) { return call("traded", c, Side.SELL, n); }
    private static Call result(Scenario s) { return call("result", s); }
    private static Call check(int count, Leg... legs) { return call("check", new OptionPackage(List.of(legs), count, 0)); }
    private static Leg sells(Contract c, int ratio) { return new Leg(c, Side.SELL, ratio); }
    private static Leg buys(Contract c, int ratio) { return new Leg(c, Side.BUY, ratio); }

    /** Adds the prices that the model gives for this contract from this call on. */
    private static Call prices(Contract c, int spot, double vol, Call call, Scenario... all) {
        List<String> out = new ArrayList<>(List.of("costs " + MODEL.price(c, spot, vol) + " now"));
        for (Scenario s : all) out.add(MODEL.price(c, (int) Math.round(spot * (1 + s.sharesPercent() / 100)), Math.max(1, vol + s.volatilityPoints())) + " in " + s);
        return note(String.join(", ", out), call);
    }

    static List<Case> all() {
        Script s = Script.of("ScenarioGate", MODEL, List.of(CRASH, CALM, JUMP), 1_100_000L), quiet = Script.of("ScenarioGate", MODEL, List.of(ASLEEP), 1_100_000L),
            twins = Script.of("ScenarioGate", MODEL, List.of(CRASH, SLEEPY, CALM), 1_100_000L);
        for (Script x : List.of(s, quiet, twins)) x.compare("check", v -> ((Verdict) v).allowed() ? "allowed" : ((Verdict) v).reason() == null || ((Verdict) v).reason().isBlank() ? "refused, but without a reason" : "refused");
        Call open = price(10000), put = prices(PUT, 10000, 25, volatility(PUT, 25), CRASH, CALM, JUMP), low = prices(LOW, 10000, 25, volatility(LOW, 25), CRASH, CALM, JUMP), call = prices(CALL, 10000, 25, volatility(CALL, 25), CRASH, CALM, JUMP);
        String limit = "maxLoss is 1,100,000";
        return List.of(
            s.test("result", "0 when we have nothing", result(CRASH)),
            s.test("result", "One contract we bought", open, put, buy(PUT, 1), result(CRASH), result(CALM), result(JUMP)),
            s.test("result", "Contracts we sold", open, put, sell(PUT, 10), result(CRASH), result(CALM)),
            s.test("result", "Trades add up", open, put, buy(PUT, 3), sell(PUT, 5), result(CRASH), buy(PUT, 2), result(CRASH)),
            s.test("result", "Two contracts", open, put, call, buy(PUT, 1), sell(CALL, 2), result(CRASH), result(JUMP)),
            s.test("result", "The share price moves", open, put, buy(PUT, 1), result(CRASH), prices(PUT, 11000, 25, price(11000), CRASH), result(CRASH)),
            s.test("result", "The volatility changes", open, prices(PUT, 10000, 3, volatility(PUT, 3), CALM), buy(PUT, 1), result(CALM), prices(PUT, 10000, 25, volatility(PUT, 25), CALM), result(CALM)),
            s.test("result", "The moved share price is rounded", price(9997), prices(PUT, 9997, 25, volatility(PUT, 25), CRASH), buy(PUT, 1), result(CRASH)),
            quiet.test("result", "Volatility never goes below 1", open, prices(PUT, 10000, 25, volatility(PUT, 25), ASLEEP), buy(PUT, 1), result(ASLEEP)),
            s.test("result", "Too much for an int", open, put, sell(PUT, 20_000), result(CRASH)),
            s.test("worst", "The first one when nothing can happen", note("the list is Crash, Calm, Jump", call("worst"))),
            s.test("worst", "It depends on what we have", open, put, sell(PUT, 1), call("worst"), buy(PUT, 2), call("worst")),
            s.test("worst", "Several contracts together", open, put, call, sell(PUT, 1), sell(CALL, 3), call("worst")),
            twins.test("worst", "Two are equally bad", open, prices(PUT, 10000, 25, volatility(PUT, 25), CRASH, SLEEPY, CALM), buy(PUT, 1), note("the list is Crash, Sleepy, Calm", call("worst"))),
            s.test("check", "Its volatility isn't known", open, put, check(1, buys(CALL, 1)), check(1, buys(PUT, 1), sells(CALL, 1))),
            s.test("check", "The share price isn't known", volatility(PUT, 25), check(1, buys(PUT, 1))),
            s.test("check", "Up to the limit, and no further", open, put, note(limit, check(5, sells(PUT, 1))), check(6, sells(PUT, 1))),
            s.test("check", "Ratio and count together", open, put, note(limit, check(2, sells(PUT, 2))), check(3, sells(PUT, 2))),
            s.test("check", "What we have already counts", open, put, sell(PUT, 3), note(limit, check(2, sells(PUT, 1))), check(3, sells(PUT, 1))),
            s.test("check", "One leg protects the other", open, put, low, note(limit, check(10, sells(PUT, 1))), check(10, sells(PUT, 1), buys(LOW, 1))),
            s.test("check", "In danger, only a step out is allowed", open, put, sell(PUT, 10), note(limit, check(1, buys(PUT, 1))), check(1, sells(PUT, 1))),
            s.test("check", "It doesn't trade anything", open, put, note(limit, check(4, sells(PUT, 1))), check(4, sells(PUT, 1)), result(CRASH)));
    }
}
