package exchange.levels.s3;

import static exchange.core.Script.call;

import exchange.core.Cases.Case;
import exchange.core.Script;
import exchange.core.Script.Call;
import java.util.List;

/** The small tests for each method of Tape, for 3-2 and 3-3. */
final class TapeTests {
    private TapeTests() {}

    private static Call trade(long millis, int price, int shares) { return call("trade", millis, price, shares); }
    private static Call volume(long now) { return call("volume", now); }
    private static Call average(long now) { return call("averagePrice", now); }

    static List<Case> all() {
        Script tape = Script.of("Tape");
        return List.of(
            tape.test("volume", "Nothing has traded", volume(0)),
            tape.test("volume", "One trade", trade(1000, 2500, 300), volume(1000)),
            tape.test("volume", "Several trades are added up", trade(0, 2500, 300), trade(0, 2510, 100), trade(20_000, 2490, 50), volume(30_000)),
            tape.test("volume", "59,999 ms old still counts", trade(1000, 2500, 300), volume(60_999)),
            tape.test("volume", "60,000 ms old doesn't", trade(1000, 2500, 300), volume(61_000)),
            tape.test("volume", "Only the old ones go", trade(0, 2500, 300), trade(30_000, 2500, 100), volume(60_000), volume(89_999), volume(90_000)),
            tape.test("volume", "Asking twice changes nothing", trade(0, 2500, 300), volume(10_000), volume(10_000)),
            tape.test("averagePrice", "0 when nothing has traded", average(0)),
            tape.test("averagePrice", "One trade", trade(0, 2512, 300), average(10)),
            tape.test("averagePrice", "Bigger trades count for more", trade(0, 2400, 300), trade(10, 2800, 100), average(20)),
            tape.test("averagePrice", "It keeps the fraction", trade(0, 2500, 1), trade(0, 2501, 2), average(0)),
            tape.test("averagePrice", "Old trades don't count", trade(0, 2400, 300), trade(30_000, 2800, 100), average(60_000)),
            tape.test("averagePrice", "0 again after a quiet minute", trade(0, 2400, 300), average(60_000)),
            tape.test("averagePrice", "Numbers too big for an int", trade(0, 2500, 1_500_000), trade(0, 2600, 1_500_000), average(0)));
    }
}
