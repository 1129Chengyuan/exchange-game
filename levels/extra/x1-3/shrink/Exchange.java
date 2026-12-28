import desk.*;
import java.util.*;

/** An order book where each waiting order is one object that changes, so making it smaller copies nothing. */
public class Exchange {

    /** An order in line, and the shares it still wants. An Order can't change, but this can. */
    private static class Waiting {
        final Order order;
        final Level level; // the price where it waits, so there's no need to look that up again
        int left;

        Waiting(Order order, Level level, int left) {
            this.order = order;
            this.level = level;
            this.left = left;
        }

        /** Changes the shares it wants. Its place in line stays the same. */
        void resize(int shares) {
            level.shares += shares - left;
            left = shares;
        }
    }

    /** Everyone waiting at one price, first in line first. */
    private static class Level {
        final LinkedHashMap<Long, Waiting> line = new LinkedHashMap<>();
        int shares; // the total of everyone in line
    }

    // The best price is the first key on both sides. A price with nobody waiting is never in the map.
    private final TreeMap<Integer, Level> buyers = new TreeMap<>(Comparator.reverseOrder());
    private final TreeMap<Integer, Level> sellers = new TreeMap<>();

    /** Every waiting order by id. These are the same objects as in the lines, so a change shows in both. */
    private final Map<Long, Waiting> waiting = new HashMap<>();

    public List<Trade> submit(Order order) {
        List<Trade> trades = new ArrayList<>();
        int left = trade(order, order.price(), trades);
        if (left > 0) add(order, left);
        return trades;
    }

    /** Trades at any price, best first. Shares that find nobody are dropped. */
    public List<Trade> submitMarket(Order order) {
        List<Trade> trades = new ArrayList<>();
        trade(order, order.side() == Side.BUY ? Integer.MAX_VALUE : 0, trades);
        return trades;
    }

    /** Trades until the order is done or the best price is past the limit. Returns the shares still needed. */
    private int trade(Order order, int limit, List<Trade> trades) {
        boolean buying = order.side() == Side.BUY;
        TreeMap<Integer, Level> others = side(order.side().other());
        int left = order.shares();
        while (left > 0 && !others.isEmpty()) {
            int price = others.firstKey();
            if (buying ? price > limit : price < limit) break;
            Waiting first = others.firstEntry().getValue().line.values().iterator().next();
            int n = Math.min(left, first.left);
            trades.add(buying
                    ? new Trade(order.id(), first.order.id(), price, n)
                    : new Trade(first.order.id(), order.id(), price, n));
            left -= n;
            if (n == first.left) remove(first);
            else first.resize(first.left - n);
        }
        return left;
    }

    /** Takes a waiting order off the exchange. Returns true if it was still waiting. */
    public boolean cancel(long id) {
        Waiting w = waiting.get(id);
        if (w == null) return false;
        remove(w);
        return true;
    }

    /** Sets the shares a waiting order still wants. Growing sends it to the back of the line at its price. */
    public boolean change(long id, int shares) {
        Waiting w = waiting.get(id);
        if (w == null) return false;
        if (shares <= w.left) {
            w.resize(shares);
        } else {
            remove(w);
            add(w.order, shares);
        }
        return true;
    }

    public int bestBid() {
        return buyers.isEmpty() ? 0 : buyers.firstKey();
    }

    public int bestAsk() {
        return sellers.isEmpty() ? 0 : sellers.firstKey();
    }

    /** The best prices on one side, best first, with all the shares waiting at each. */
    public List<PriceLevel> depth(Side side, int levels) {
        List<PriceLevel> out = new ArrayList<>();
        for (Map.Entry<Integer, Level> e : side(side).entrySet()) {
            if (out.size() == levels) break;
            out.add(new PriceLevel(e.getKey(), e.getValue().shares));
        }
        return out;
    }

    private TreeMap<Integer, Level> side(Side side) {
        return side == Side.BUY ? buyers : sellers;
    }

    /** Puts an order at the back of the line at its price, wanting this many shares. */
    private void add(Order order, int shares) {
        Level level = side(order.side()).computeIfAbsent(order.price(), p -> new Level());
        Waiting w = new Waiting(order, level, shares);
        level.line.put(order.id(), w);
        level.shares += shares;
        waiting.put(order.id(), w);
    }

    private void remove(Waiting w) {
        w.level.line.remove(w.order.id());
        w.level.shares -= w.left;
        if (w.level.line.isEmpty()) side(w.order.side()).remove(w.order.price());
        waiting.remove(w.order.id());
    }
}
