package exchange.levels.s3;

import static exchange.core.Script.call;
import static exchange.core.Script.callAs;

import desk.PriceLevel;
import desk.Side;
import desk.Snapshot;
import desk.Update;
import exchange.core.Cases.Case;
import exchange.core.Script;
import exchange.core.Script.Call;
import java.util.List;

/** The small tests for each method of MarketView. on and reset return nothing, so the questions test them. */
final class ViewTests {
    private ViewTests() {}

    private static final Side BUY = Side.BUY, SELL = Side.SELL;

    private static Call on(long seq, Side side, int price, int shares) {
        return callAs("on(seq=" + seq + ", side=" + side + ", price=" + price + ", shares=" + shares + ")", "on", new Update(seq, side, price, shares));
    }
    private static Call reset(long seq, List<PriceLevel> bids, List<PriceLevel> asks) {
        return callAs("reset(seq=" + seq + ", bids=" + show(bids) + ", asks=" + show(asks) + ")", "reset", new Snapshot(seq, bids, asks));
    }
    private static List<String> show(List<PriceLevel> levels) { return levels.stream().map(l -> l.shares() + " at " + l.price()).toList(); }
    private static PriceLevel at(int price, int shares) { return new PriceLevel(price, shares); }
    private static Call bid() { return call("bestBid"); }
    private static Call ask() { return call("bestAsk"); }
    private static Call stale() { return call("stale"); }
    private static Call depth(Side side, int levels) { return call("depth", side, levels); }

    static List<Case> all() {
        Script view = Script.of("MarketView");
        return List.of(
            view.test("bestBid", "0 when the book is empty", bid()),
            view.test("bestBid", "The highest of several prices", on(1, BUY, 2500, 100), on(2, BUY, 2505, 100), on(3, BUY, 2495, 100), bid()),
            view.test("bestBid", "Sellers don't count", on(1, SELL, 2510, 100), bid()),
            view.test("bestBid", "Nobody is left at the best price", on(1, BUY, 2500, 100), on(2, BUY, 2505, 100), on(3, BUY, 2505, 0), bid()),
            view.test("bestBid", "0 again when every buyer has left", on(1, BUY, 2500, 100), on(2, BUY, 2500, 0), bid()),

            view.test("bestAsk", "0 when the book is empty", ask()),
            view.test("bestAsk", "The lowest of several prices", on(1, SELL, 2510, 100), on(2, SELL, 2505, 100), on(3, SELL, 2515, 100), ask()),
            view.test("bestAsk", "Buyers don't count", on(1, BUY, 2500, 100), ask()),
            view.test("bestAsk", "Nobody is left at the best price", on(1, SELL, 2510, 100), on(2, SELL, 2505, 100), on(3, SELL, 2505, 0), ask()),
            view.test("bestAsk", "0 again when every seller has left", on(1, SELL, 2510, 100), on(2, SELL, 2510, 0), ask()),

            view.test("depth", "An empty book", depth(BUY, 3), depth(SELL, 3)),
            view.test("depth", "Buyers, highest price first", on(1, BUY, 2500, 10), on(2, BUY, 2505, 20), on(3, BUY, 2495, 30), depth(BUY, 5)),
            view.test("depth", "Sellers, lowest price first", on(1, SELL, 2510, 10), on(2, SELL, 2505, 20), on(3, SELL, 2515, 30), depth(SELL, 5)),
            view.test("depth", "At most this many prices", on(1, BUY, 2500, 10), on(2, BUY, 2505, 20), on(3, BUY, 2495, 30), depth(BUY, 2), depth(BUY, 1)),
            view.test("depth", "New shares replace the old number", on(1, BUY, 2500, 300), on(2, BUY, 2500, 120), depth(BUY, 5)),
            view.test("depth", "0 shares removes the price", on(1, SELL, 2505, 10), on(2, SELL, 2510, 20), on(3, SELL, 2505, 0), depth(SELL, 5)),
            view.test("depth", "Removing a price you don't have", on(1, SELL, 2505, 10), on(2, SELL, 2510, 0), depth(SELL, 5)),
            view.test("depth", "An update you already have is ignored", on(1, BUY, 2500, 10), on(2, BUY, 2500, 20), on(1, BUY, 2500, 10), depth(BUY, 5)),
            view.test("depth", "Nothing changes after a gap", on(1, BUY, 2500, 10), on(3, BUY, 2505, 30), depth(BUY, 5)),
            view.test("depth", "The missing update comes late", on(1, BUY, 2500, 10), on(3, BUY, 2505, 30), on(2, BUY, 2495, 20), depth(BUY, 5)),
            view.test("depth", "A snapshot replaces the whole book", on(1, BUY, 2500, 10), on(2, SELL, 2510, 20), reset(4, List.of(at(2505, 40)), List.of()), depth(BUY, 5), depth(SELL, 5)),
            view.test("depth", "A snapshot older than your book", on(1, BUY, 2500, 10), on(2, BUY, 2500, 20), reset(1, List.of(at(2500, 10)), List.of()), depth(BUY, 5)),
            view.test("depth", "The kept update comes right after the snapshot", on(1, BUY, 2500, 10), on(3, BUY, 2505, 30), reset(2, List.of(at(2500, 20)), List.of()), depth(BUY, 5)),
            view.test("depth", "Kept updates arrived in the wrong order", on(4, BUY, 2500, 40), on(3, BUY, 2500, 30), reset(2, List.of(at(2500, 20)), List.of()), depth(BUY, 5)),
            view.test("depth", "The snapshot already includes a kept update", on(2, BUY, 2500, 20), on(4, BUY, 2505, 40), reset(3, List.of(at(2500, 30)), List.of()), depth(BUY, 5)),
            view.test("depth", "Another update is missing after the snapshot", on(3, BUY, 2505, 30), on(5, BUY, 2510, 50), reset(2, List.of(at(2500, 20)), List.of()), depth(BUY, 5)),

            view.test("stale", "A new view isn't stale", stale()),
            view.test("stale", "Every update has arrived", on(1, BUY, 2500, 10), on(2, BUY, 2505, 20), stale()),
            view.test("stale", "One is missing", on(1, BUY, 2500, 10), on(3, BUY, 2505, 30), stale()),
            view.test("stale", "The very first one is missing", on(2, BUY, 2500, 20), stale()),
            view.test("stale", "A repeated update isn't a gap", on(1, BUY, 2500, 10), on(2, BUY, 2505, 20), on(1, BUY, 2500, 10), stale()),
            view.test("stale", "The missing update comes late", on(1, BUY, 2500, 10), on(3, BUY, 2505, 30), on(2, BUY, 2495, 20), stale()),
            view.test("stale", "A snapshot repairs it", on(1, BUY, 2500, 10), on(3, BUY, 2505, 30), reset(2, List.of(at(2500, 20)), List.of()), stale(), on(4, BUY, 2505, 40), stale()),
            view.test("stale", "A snapshot that's too old doesn't help", on(1, BUY, 2500, 10), on(2, BUY, 2500, 20), on(4, BUY, 2500, 40), reset(1, List.of(at(2500, 10)), List.of()), stale()),
            view.test("stale", "Two gaps need a second snapshot", on(2, BUY, 2500, 20), on(4, BUY, 2500, 40), reset(2, List.of(at(2500, 20)), List.of()), stale(), reset(3, List.of(at(2500, 30)), List.of()), stale()),
            view.test("stale", "The snapshot is ahead of the updates", on(1, BUY, 2500, 10), reset(3, List.of(at(2500, 30)), List.of()), on(2, BUY, 2500, 20), on(3, BUY, 2500, 30), stale(), on(4, BUY, 2500, 40), stale()));
    }
}
