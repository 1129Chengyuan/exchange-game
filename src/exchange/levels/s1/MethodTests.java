package exchange.levels.s1;

import static exchange.levels.s1.Market.Step.*;
import static exchange.levels.s1.Market.test;

import desk.Side;
import exchange.core.Cases.Case;
import java.util.ArrayList;
import java.util.List;

/** The small tests for each method of Exchange. Each level adds the methods it asks for. */
final class MethodTests {
    private MethodTests() {}

    private static final Side BUY = Side.BUY, SELL = Side.SELL;

    private static Market.Step order(long id, Side side, int price, int shares) { return submit(id, side, price, shares, ""); }

    static List<Case> first() {
        return List.of(
            test("submit", "The first order waits", order(1, SELL, 2510, 100)),
            test("submit", "A seller who is too expensive", order(1, SELL, 2510, 100), order(2, BUY, 2505, 100)),
            test("submit", "A buyer who offers too little", order(1, BUY, 2500, 100), order(2, SELL, 2505, 100)),
            test("submit", "Equal prices trade", order(1, SELL, 2505, 100), order(2, BUY, 2505, 100)),
            test("submit", "The waiting order sets the price", order(1, SELL, 2500, 100), order(2, BUY, 2510, 100), order(3, BUY, 2520, 100), order(4, SELL, 2490, 100)),
            test("submit", "The cheapest seller goes first", order(1, SELL, 2510, 100), order(2, SELL, 2505, 100), order(3, BUY, 2520, 100)),
            test("submit", "The highest buyer goes first", order(1, BUY, 2500, 100), order(2, BUY, 2505, 100), order(3, SELL, 2490, 100)),
            test("submit", "At the same price, first come, first served", order(1, SELL, 2505, 100), order(2, SELL, 2505, 100), order(3, BUY, 2505, 100), order(4, BUY, 2505, 100)),
            test("submit", "An order that traded is gone", order(1, SELL, 2505, 100), order(2, BUY, 2505, 100), order(3, BUY, 2505, 100)));
    }

    static List<Case> second() {
        List<Case> out = new ArrayList<>(first());
        out.addAll(List.of(
            test("submit", "Part of a waiting order", order(1, SELL, 2505, 100), order(2, BUY, 2505, 40), order(3, BUY, 2505, 100)),
            test("submit", "One order trades with several", order(1, SELL, 2505, 30), order(2, SELL, 2500, 20), order(3, SELL, 2510, 50), order(4, BUY, 2510, 80)),
            test("submit", "What's left of a new order waits", order(1, SELL, 2505, 40), order(2, BUY, 2505, 100), order(3, SELL, 2500, 90)),
            test("submit", "A partly traded order keeps its place", order(1, BUY, 2505, 50), order(2, BUY, 2505, 50), order(3, SELL, 2505, 20), order(4, SELL, 2505, 40)),
            test("bestBid", "0 when nobody is waiting", bid("")),
            test("bestBid", "The highest of several buyers", order(1, BUY, 2500, 10), order(2, BUY, 2505, 10), order(3, BUY, 2495, 10), bid("")),
            test("bestBid", "Sellers don't count", order(1, SELL, 2510, 10), bid("")),
            test("bestBid", "After the best buyer has traded", order(1, BUY, 2500, 10), order(2, BUY, 2505, 10), order(3, SELL, 2505, 10), bid("")),
            test("bestAsk", "0 when nobody is waiting", ask("")),
            test("bestAsk", "The lowest of several sellers", order(1, SELL, 2510, 10), order(2, SELL, 2505, 10), order(3, SELL, 2515, 10), ask("")),
            test("bestAsk", "Buyers don't count", order(1, BUY, 2500, 10), ask("")),
            test("bestAsk", "After the best seller has traded", order(1, SELL, 2510, 10), order(2, SELL, 2505, 10), order(3, BUY, 2505, 10), ask(""))));
        out.addAll(cancels());
        return out;
    }

    static List<Case> third() {
        List<Case> all = new ArrayList<>(second());
        all.removeAll(all.stream().filter(c -> c.method().equals("cancel")).toList());
        all.addAll(List.of(
            test("submitMarket", "Nobody to trade with", market(1, BUY, 50, "")),
            test("submitMarket", "Any price is fine", order(1, SELL, 9900, 50), market(2, BUY, 50, ""), order(3, BUY, 100, 50), market(4, SELL, 50, "")),
            test("submitMarket", "The best price goes first", order(1, SELL, 2510, 50), order(2, SELL, 2505, 50), market(3, BUY, 50, "")),
            test("submitMarket", "It trades with several", order(1, BUY, 2500, 30), order(2, BUY, 2505, 20), order(3, BUY, 2500, 50), market(4, SELL, 70, "")),
            test("submitMarket", "Part of a waiting order", order(1, SELL, 2505, 100), market(2, BUY, 40, ""), market(3, BUY, 100, "")),
            test("submitMarket", "What's left over is dropped", order(1, SELL, 2505, 30), market(2, BUY, 100, ""), order(3, SELL, 2505, 50)),
            test("submitMarket", "What's left over is dropped, for a seller", order(1, BUY, 2505, 30), market(2, SELL, 100, ""), order(3, BUY, 2505, 50))));
        all.addAll(cancels());
        all.addAll(List.of(
            test("change", "An order that isn't waiting", change(5, 10, "")),
            test("change", "Fewer shares", order(1, SELL, 2505, 100), change(1, 30, ""), order(2, BUY, 2505, 100)),
            test("change", "More shares", order(1, BUY, 2505, 20), change(1, 80, ""), order(2, SELL, 2505, 100)),
            test("change", "Fewer shares keeps its place", order(1, SELL, 2505, 50), order(2, SELL, 2505, 50), change(1, 30, ""), order(3, BUY, 2505, 50)),
            test("change", "The same number keeps its place", order(1, SELL, 2505, 50), order(2, SELL, 2505, 50), change(1, 50, ""), order(3, BUY, 2505, 60)),
            test("change", "More shares goes to the back", order(1, SELL, 2505, 50), order(2, SELL, 2505, 50), change(1, 60, ""), order(3, BUY, 2505, 70)),
            test("change", "It's about the shares it has left", order(1, SELL, 2505, 100), order(2, SELL, 2505, 50), order(3, BUY, 2505, 70), change(1, 40, ""), order(4, BUY, 2505, 60)),
            test("change", "An order that has traded", order(1, SELL, 2505, 50), order(2, BUY, 2505, 50), change(1, 80, ""), order(3, BUY, 2505, 80)),
            test("depth", "Nobody is waiting", depth(BUY, 3, ""), depth(SELL, 3, "")),
            test("depth", "Buyers, highest price first", order(1, BUY, 2495, 10), order(2, BUY, 2505, 20), order(3, BUY, 2500, 30), depth(BUY, 5, "")),
            test("depth", "Sellers, lowest price first", order(1, SELL, 2510, 10), order(2, SELL, 2505, 20), order(3, SELL, 2515, 30), depth(SELL, 5, "")),
            test("depth", "Shares at one price are added up", order(1, SELL, 2505, 10), order(2, SELL, 2510, 5), order(3, SELL, 2505, 30), depth(SELL, 5, "")),
            test("depth", "At most this many prices", order(1, BUY, 2500, 10), order(2, BUY, 2495, 10), order(3, BUY, 2490, 10), order(4, BUY, 2495, 10), depth(BUY, 2, "")),
            test("depth", "After a trade", order(1, SELL, 2505, 50), order(2, SELL, 2505, 50), order(3, SELL, 2510, 10), order(4, BUY, 2505, 70), depth(SELL, 5, ""), order(5, BUY, 2505, 30), depth(SELL, 5, ""))));
        return all;
    }

    private static List<Case> cancels() {
        return List.of(
            test("cancel", "An order that never existed", cancel(99, "")),
            test("cancel", "A seller who is waiting", order(1, SELL, 2505, 50), cancel(1, "")),
            test("cancel", "A buyer who is waiting", order(1, BUY, 2505, 50), cancel(1, "")),
            test("cancel", "It can't trade any more", order(1, SELL, 2505, 50), order(2, SELL, 2505, 50), cancel(1, ""), order(3, BUY, 2505, 50)),
            test("cancel", "Only the first time", order(1, BUY, 2500, 50), cancel(1, ""), cancel(1, "")),
            test("cancel", "An order that already traded", order(1, SELL, 2505, 50), order(2, BUY, 2505, 50), cancel(1, "")),
            test("cancel", "An order that partly traded", order(1, SELL, 2505, 50), order(2, BUY, 2505, 20), cancel(1, ""), order(3, BUY, 2505, 50)));
    }
}
