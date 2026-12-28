package exchange.levels.v4;

import static exchange.core.Script.call;
import static exchange.core.Script.callAs;
import static exchange.levels.v3.EasyModel.plain;

import desk.*;
import exchange.core.Cases.Case;
import exchange.core.Day;
import exchange.core.Script;
import exchange.core.Script.Call;
import exchange.levels.v3.EasyModel;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The small tests for each method of ProfitReport. In the morning, all shares cost 100.00 and all options 250, at 25 points. */
final class ProfitReportTests {
    private ProfitReportTests() {}

    private static final Contract CALL = new Contract("ACME", 30, 10000, Right.CALL), PUT = new Contract("ACME", 30, 10000, Right.PUT), HIGH = new Contract("ACME", 30, 10500, Right.CALL),
        LATER = new Contract("ACME", 58, 9000, Right.CALL), ZETA = new Contract("ZETA", 30, 10000, Right.CALL), ORBT = new Contract("ORBT", 30, 10000, Right.CALL);
    private static final List<Contract> ALL = List.of(CALL, PUT, HIGH, LATER, ZETA, ORBT);
    private static final Model MODEL = new EasyModel();

    /** What byStock returned, with its order, which two equal maps can differ in. */
    public record Stocks(List<String> order, Map<String, Causes> causes) {
        @Override public String toString() { return causes.toString(); }
    }

    private static MarketMoment moment(int day, int spot, double vol, Map<Contract, Integer> prices, List<Contract> known) {
        Map<Contract, Double> vols = new HashMap<>();
        Map<Contract, Integer> all = new HashMap<>();
        for (Contract c : known) { vols.put(c, vol); all.put(c, prices.getOrDefault(c, 250)); }
        return new MarketMoment(day, Map.of("ACME", spot, "ZETA", spot, "ORBT", spot), Map.copyOf(vols), Map.copyOf(all));
    }

    /** A report on a day that began on day 1 with these contracts. It knows nothing about the others, as the brief says. */
    private static Script held(Map<Contract, Integer> held) {
        return Script.of("ProfitReport", MODEL, moment(1, 10000, 25, Map.of(), List.copyOf(held.keySet())), held).compare("byStock", x -> { Map<?, ?> m = (Map<?, ?>) x; Map<String, Causes> all = new java.util.LinkedHashMap<>(); m.forEach((k, v) -> all.put((String) k, (Causes) v)); return new Stocks(List.copyOf(all.keySet()), all); });
    }

    private static Call explain(Contract c, int position, int day, int spot, double vol, int price) {
        String text = "explain(" + c + ", close)\n// We held " + position + ". One has " + plain(MODEL.greeks(c, 10000, 25)) + "\n// Shares: 100.00 to " + Day.money(spot) + ". Option: 250 to " + price + "\n// Volatility: 25 to " + plain(vol) + ". Day: 1 to " + day;
        return callAs(text, "explain", c, moment(day, spot, vol, Map.of(c, price), ALL));
    }
    /** For a contract that has only trades. */
    private static Call only(Contract c, int price) { return callAs("explain(" + c + ", close)\n// It closes at " + price + ", and we held none in the morning", "explain", c, moment(2, 10200, 27, Map.of(c, price), ALL)); }
    private static Call trade(Contract c, Side side, int price, int n) { return call("trade", c, side, price, n); }

    /** The evening of the same day. Only these option prices have changed, so each change is a rest. */
    private static Call byStock(String prices, Map<Contract, Integer> close) { return callAs("byStock(close)\n// Everything as in the morning, but " + prices, "byStock", moment(1, 10000, 25, close, ALL)); }
    private static Call surprises(double dollars, Map<Contract, Integer> held, Map<Contract, Integer> close) {
        List<String> rests = new ArrayList<>();
        for (Contract c : ALL) if (held.containsKey(c)) rests.add(c + " has a rest of " + held.get(c) * (close.getOrDefault(c, 250) - 250));
        return callAs("surprises(close, " + dollars + ")\n// " + String.join("\n// ", rests), "surprises", moment(1, 10000, 25, close, ALL), dollars);
    }

    private static Case surprise(String name, double dollars, Map<Contract, Integer> held, Map<Contract, Integer> close) { return held(held).test("surprises", name, surprises(dollars, held, close)); }

    static List<Case> all() {
        Script ten = held(Map.of(CALL, 10)), none = held(Map.of());
        return List.of(
            ten.test("explain", "The shares go up by 1.00", explain(CALL, 10, 2, 10100, 25, 296)),
            ten.test("explain", "The shares move by dollars and cents", explain(CALL, 10, 2, 9850, 25, 180)),
            ten.test("explain", "Volatility rises", explain(CALL, 10, 2, 10000, 27, 265)),
            ten.test("explain", "A weekend passes", explain(CALL, 10, 4, 10000, 25, 235)),
            held(Map.of(CALL, -10)).test("explain", "We were short", explain(CALL, -10, 2, 10200, 27, 370)),
            ten.test("explain", "Something is left over", explain(CALL, 10, 2, 10200, 27, 400)),
            ten.test("explain", "Trades during the day", trade(CALL, Side.BUY, 240, 4), trade(CALL, Side.SELL, 270, 3), explain(CALL, 10, 2, 10000, 25, 250)),
            none.test("explain", "Traded, but not held in the morning", trade(PUT, Side.BUY, 240, 4), only(PUT, 250)),
            none.test("explain", "Bought and sold again", trade(PUT, Side.BUY, 240, 4), trade(PUT, Side.SELL, 245, 4), only(PUT, 300)),
            ten.test("explain", "Never held and never traded", callAs("explain(" + ZETA + ", close)", "explain", ZETA, moment(2, 10200, 27, Map.of(), ALL))),
            ten.test("explain", "Asked again with another close", explain(CALL, 10, 2, 10100, 25, 296), explain(CALL, 10, 3, 10200, 26, 350)),
            none.test("byStock", "Nothing held, nothing traded", byStock("nothing matters today", Map.of())),
            held(Map.of(CALL, 10, PUT, 5)).test("byStock", "Two contracts of one stock", callAs("explain(" + CALL + ", close)", "explain", CALL, moment(2, 10100, 27, Map.of(CALL, 320, PUT, 240), ALL)),
                callAs("explain(" + PUT + ", close)", "explain", PUT, moment(2, 10100, 27, Map.of(CALL, 320, PUT, 240), ALL)), callAs("byStock(close)", "byStock", moment(2, 10100, 27, Map.of(CALL, 320, PUT, 240), ALL))),
            held(Map.of(ZETA, 10, CALL, 5, ORBT, 2)).test("byStock", "Stocks from A to Z", byStock("the options cost 251", Map.of(ZETA, 251, CALL, 251, ORBT, 251))),
            held(Map.of(ZETA, 10)).test("byStock", "A stock we only traded", trade(CALL, Side.BUY, 240, 4), byStock(ZETA + " costs 253", Map.of(ZETA, 253))),
            held(Map.of(ZETA, 0, CALL, 5)).test("byStock", "A position of 0 isn't held", byStock(CALL + " costs 253. We held 5 of it, and 0 of " + ZETA, Map.of(CALL, 253))),
            surprise("Everything is explained", 20, Map.of(CALL, 10, ZETA, 5), Map.of()),
            surprise("Exactly this many dollars isn't more", 30, Map.of(CALL, 10, HIGH, 10), Map.of(CALL, 253, HIGH, 254)),
            surprise("A loss can surprise us too", 20, Map.of(CALL, 10, HIGH, 10), Map.of(CALL, 245, HIGH, 251)),
            surprise("The furthest away goes first", 20, Map.of(CALL, 10, HIGH, 10, ZETA, 10), Map.of(CALL, 253, HIGH, 241, ZETA, 256)),
            surprise("Equal, so by stock, then expiry", 20, Map.of(ZETA, 10, LATER, 10, CALL, 10), Map.of(ZETA, 253, LATER, 253, CALL, 253)),
            surprise("Equal, so by strike, then call before put", 20, Map.of(HIGH, 10, PUT, 10, CALL, 10), Map.of(HIGH, 253, PUT, 247, CALL, 253)));
    }
}
