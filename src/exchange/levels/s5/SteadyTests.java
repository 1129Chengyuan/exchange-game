package exchange.levels.s5;

import static exchange.core.Script.callAs;

import desk.MarketState;
import exchange.core.Cases.Case;
import exchange.core.Script;
import exchange.core.Script.Call;
import java.util.List;

/** The small tests for Steady, for 5-1. Every order starts at its first minute, as in the game. */
final class SteadyTests {
    private SteadyTests() {}

    /** The start of an order. It also says how the Steady was created. */
    private static Call first(String created, int minutes, int target) { return next(created + ".", 0, minutes, 0, target, 5000, ""); }

    private static Call then(int minute, int minutes, int done, int target) { return next("", minute, minutes, done, target, 5000, ""); }

    private static Call few(String created, int minute, int minutes, int done, int target, int askShares) { return next(created, minute, minutes, done, target, askShares, ", askShares=" + askShares); }

    private static Call next(String before, int minute, int minutes, int done, int target, int askShares, String more) {
        return callAs(String.format("%snext(minute=%d, minutes=%d, done=%d, target=%d%s)", before, minute, minutes, done, target, more),
            "next", new MarketState(minute, minutes, done, target, 2498, 2500, askShares, 5000));
    }

    static List<Case> all() {
        Script any = Script.of("Steady"), hundreds = Script.of("Steady", 100), fifties = Script.of("Steady", 50);
        String one = "new Steady()", hundred = "new Steady(100)";
        return List.of(
            any.test("next", "Any number: an even piece", first(one, 4, 1000)),
            any.test("next", "Any number: a fraction rounds up", first(one, 4, 10)),
            any.test("next", "Any number: fewer shares than minutes", first(one, 10, 3)),
            any.test("next", "Any number: only one minute", first(one, 1, 500)),
            hundreds.test("next", "Lots of 100: already a multiple", first(hundred, 4, 1200)),
            hundreds.test("next", "Lots of 100: up to the next multiple", first(hundred, 4, 1000)),
            fifties.test("next", "Lots of 50", first("new Steady(50)", 4, 440)),
            hundreds.test("next", "Never more than what's left", first(hundred, 4, 40)),
            hundreds.test("next", "Nothing left to buy", first(hundred, 2, 100), then(1, 2, 100, 100)),
            any.test("next", "Only 100 for sale", few(one + ".", 0, 4, 0, 1000, 100), few("", 1, 4, 100, 1000, 100)),
            hundreds.test("next", "A whole order in lots of 100", first(hundred, 4, 1000), then(1, 4, 300, 1000), then(2, 4, 600, 1000), then(3, 4, 800, 1000)));
    }
}
