package exchange.levels.s3;

import desk.PriceLevel;
import desk.Side;
import desk.Snapshot;
import desk.Update;
import exchange.core.Day;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;

/** What set 3 shares: an exchange that publishes updates, and how to call and compare the player's MarketView. */
final class Feed {
    /** The player's MarketView, as the game sees it. */
    interface View {
        void on(Update update);
        int bestBid();
        int bestAsk();
        List<PriceLevel> depth(Side side, int levels);
        boolean stale();
        void reset(Snapshot snapshot);
    }

    /** An order book kept the plain way: price to shares, cheapest first on both sides. */
    static final class Book {
        final TreeMap<Integer, Integer> bids = new TreeMap<>(), asks = new TreeMap<>();

        void set(Side side, int price, int shares) {
            if (shares == 0) side(side).remove(price); else side(side).put(price, shares);
        }
        TreeMap<Integer, Integer> side(Side s) { return s == Side.BUY ? bids : asks; }
        int bestBid() { return bids.isEmpty() ? 0 : bids.lastKey(); }
        int bestAsk() { return asks.isEmpty() ? 0 : asks.firstKey(); }

        List<PriceLevel> depth(Side s, int levels) {
            List<PriceLevel> out = new ArrayList<>();
            Map<Integer, Integer> bestFirst = s == Side.BUY ? bids.descendingMap() : asks;
            bestFirst.forEach((price, shares) -> { if (out.size() < levels) out.add(new PriceLevel(price, shares)); });
            return out;
        }
        void load(Snapshot s) {
            bids.clear();
            asks.clear();
            for (PriceLevel l : s.bids()) bids.put(l.price(), l.shares());
            for (PriceLevel l : s.asks()) asks.put(l.price(), l.shares());
        }
    }

    private final Random random;
    final Book book = new Book();
    long seq;
    private double mid = 2500;

    Feed(Random random) { this.random = random; }

    Update set(Side side, int price, int shares) {
        book.set(side, price, shares);
        return new Update(++seq, side, price, shares);
    }

    /** The next change at this exchange. Buyers always stay below sellers. */
    Update next() {
        mid += random.nextGaussian() * 1.5;
        Side side = random.nextBoolean() ? Side.BUY : Side.SELL;
        List<Integer> prices = book.depth(side, 100).stream().map(PriceLevel::price).toList();
        int roll = random.nextInt(100), size = 10 * random.nextInt(1, 40);
        if (prices.size() > 2 && roll < 32) return set(side, prices.get(random.nextInt(3) == 0 ? random.nextInt(prices.size()) : 0), 0);
        if (!prices.isEmpty() && roll < 55) return set(side, prices.get(random.nextInt(prices.size())), size);
        int price = (int) mid + (side == Side.BUY ? -1 - random.nextInt(8) : 1 + random.nextInt(8));
        if (side == Side.BUY && book.bestAsk() > 0) price = Math.min(price, book.bestAsk() - 1);
        if (side == Side.SELL && book.bestBid() > 0) price = Math.max(price, book.bestBid() + 1);
        return set(side, price, size);
    }

    Snapshot snapshot() { return new Snapshot(seq, book.depth(Side.BUY, 1000), book.depth(Side.SELL, 1000)); }

    void draw(Day day) { day.ladder("The exchange's real book", pairs(Side.BUY), pairs(Side.SELL)); }
    private List<int[]> pairs(Side s) { return book.depth(s, 8).stream().map(l -> new int[] {l.price(), l.shares()}).toList(); }

    static String show(Update u) {
        String who = u.side() == Side.BUY ? "buyers" : "sellers";
        return "Update " + u.seq() + ": " + (u.shares() == 0 ? "no " + who + " left at " + Day.money(u.price()) : who + " at " + Day.money(u.price()) + " have " + u.shares() + " shares");
    }

    static String price(int cents) { return cents == 0 ? "none" : Day.money(cents); }

    static String show(List<PriceLevel> levels) {
        if (levels == null) return "null";
        if (levels.isEmpty()) return "nothing";
        List<String> out = new ArrayList<>();
        for (PriceLevel l : levels) {
            if (out.size() == 8) { out.add("and more"); break; }
            out.add(l == null ? "null" : l.shares() + " at " + Day.money(l.price()));
        }
        return String.join(", ", out);
    }

    /** Asks the player's view for everything and compares it with the right book. */
    static boolean compare(Day day, View you, Book right, int levels, Day.Goal best, Day.Goal depth) {
        int bid = you.bestBid(), ask = you.bestAsk();
        day.line(Day.Tone.DIM, "Your view: best buyer " + price(bid) + ", best seller " + price(ask));
        if (bid > 0) day.point("best buyer", bid);
        if (ask > 0) day.point("best seller", ask);
        boolean ok = best.expect(bid == right.bestBid(), "bestBid() gave " + bid + ", but should give " + right.bestBid());
        ok &= best.expect(ask == right.bestAsk(), "bestAsk() gave " + ask + ", but should give " + right.bestAsk());
        for (Side s : Side.values()) {
            List<PriceLevel> yours = you.depth(s, levels), should = right.depth(s, levels);
            ok &= depth.expect(should.equals(yours), "depth(" + s + ", " + levels + ") gave " + show(yours) + ". It should give " + show(should));
        }
        return ok;
    }
}
