package exchange.levels.v3;

import static exchange.core.Script.call;
import static exchange.levels.v3.EasyModel.note;

import desk.Report;
import exchange.core.Cases.Case;
import exchange.core.Script;
import exchange.core.Script.Call;
import java.util.List;

/** The small tests for each method of Hedger. */
final class HedgerTests {
    private HedgerTests() {}

    private static Call hedge(double delta) { return hedge(delta, 9990, 10010); }
    private static Call hedge(double delta, int bid, int ask) { return call("hedge", delta, bid, ask); }
    /** The first call of a test also says what the hedger was made with. */
    private static Call first(double delta) { return note("band 200, lot 100, maxShares 1000", hedge(delta)); }
    private static Call fill(long order, long fill, int shares) { return call("on", new Report.Fill(order, fill, 10000, shares)); }
    private static Call cancelled(long order) { return call("on", new Report.Cancelled(order)); }
    private static Call accepted(long order) { return call("on", new Report.Accepted(order)); }

    static List<Case> all() {
        Script s = Script.of("Hedger", "ACME", 200, 100, 1000, 1L), narrow = Script.of("Hedger", "ACME", 50, 100, 1000, 1L);
        Call shares = call("shares"), way = call("onTheWay");
        return List.of(
            s.test("hedge", "Nothing to do inside the band", first(150), hedge(-150)),
            s.test("hedge", "Exactly at the edge of the band", first(200), hedge(-200)),
            s.test("hedge", "Above 0, it sells at the bid", first(600)),
            s.test("hedge", "Below 0, it buys at the ask", first(-600)),
            s.test("hedge", "Rounded down to a multiple of the lot", first(680.5)),
            s.test("hedge", "Never more than maxShares", first(1700)),
            narrow.test("hedge", "Outside the band, but less than one lot", note("band 50, lot 100, maxShares 1000", hedge(80)), hedge(-80), hedge(100)),
            s.test("hedge", "Nobody is there", note("band 200, lot 100, maxShares 1000", hedge(600, 0, 10010)), hedge(-600, 9990, 0), hedge(600, 9990, 0)),
            s.test("hedge", "Shares on their way count", first(600), hedge(600), hedge(900)),
            s.test("hedge", "Shares that traded count", first(600), fill(1, 51, 600), hedge(600), hedge(100)),
            s.test("hedge", "What was cancelled is ordered again", first(600), fill(1, 51, 200), cancelled(1), hedge(600)),
            s.test("shares", "0 at first, and an order alone changes nothing", shares, first(600), accepted(1), shares),
            s.test("shares", "Sold shares count below 0", first(600), fill(1, 51, 600), shares),
            s.test("shares", "Several fills of one order", first(-600), fill(1, 51, 200), shares, fill(1, 52, 300), shares),
            s.test("shares", "The same fill twice", first(600), fill(1, 51, 200), fill(1, 51, 200), shares, fill(1, 52, 200), shares),
            s.test("shares", "A fill that comes after the cancel", first(600), cancelled(1), fill(1, 51, 200), shares),
            s.test("shares", "Bought and sold", first(-600), fill(1, 51, 600), hedge(300), fill(2, 52, 900), shares),
            s.test("onTheWay", "Everything we ordered", way, first(600), way),
            s.test("onTheWay", "Orders on both sides", first(600), hedge(-100), way),
            s.test("onTheWay", "What has traded isn't on its way", first(-600), accepted(1), way, fill(1, 51, 400), way, fill(1, 52, 200), way),
            s.test("onTheWay", "The same fill twice", first(600), fill(1, 51, 200), fill(1, 51, 200), way),
            s.test("onTheWay", "The rest is cancelled", first(600), fill(1, 51, 200), cancelled(1), way),
            s.test("onTheWay", "The order is rejected", first(600), call("on", new Report.Rejected(1, "Too busy")), way),
            s.test("onTheWay", "A fill that comes after the cancel", first(600), cancelled(1), fill(1, 51, 200), way));
    }
}
