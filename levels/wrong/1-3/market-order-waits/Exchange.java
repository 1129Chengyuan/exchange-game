import desk.*;
import java.util.*;

/** An order book: prices in order, and at each price a line of orders. */
public class Exchange {

    /** Everyone waiting at one price, first in line first. */
    private static class Level {
        final LinkedHashMap<Long, Order> line = new LinkedHashMap<>();
        int shares; // the total of everyone in line
    }

    // The best price is the first key on both sides. A price with nobody waiting is never in the map.
    private final TreeMap<Integer, Level> buyers = new TreeMap<>(Comparator.reverseOrder());
    private final TreeMap<Integer, Level> sellers = new TreeMap<>();

    /** Every waiting order by id, with the shares it has left. */
    private final Map<Long, Order> waiting = new HashMap<>();

    public List<Trade> submit(Order order) {
        List<Trade> trades = new ArrayList<>();
        int left = trade(order, order.price(), trades);
        if (left > 0) add(order.withShares(left));
        return trades;
    }

    /** Trades at any price, best first. Shares that find nobody are dropped. */
    public List<Trade> submitMarket(Order order) {
        List<Trade> trades = new ArrayList<>();
        int left = trade(order, order.side() == Side.BUY ? Integer.MAX_VALUE : 0, trades);
        if (left > 0) add(new Order(order.id(), order.trader(), order.stock(), order.side(), order.side() == Side.BUY ? 9999 : 1, left));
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
            Order first = others.firstEntry().getValue().line.values().iterator().next();
            int n = Math.min(left, first.shares());
            trades.add(buying
                    ? new Trade(order.id(), first.id(), price, n)
                    : new Trade(first.id(), order.id(), price, n));
            left -= n;
            if (n == first.shares()) remove(first);
            else resize(first, first.shares() - n);
        }
        return left;
    }

    /** Takes a waiting order off the exchange. Returns true if it was still waiting. */
    public boolean cancel(long id) {
        Order order = waiting.get(id);
        if (order == null) return false;
        remove(order);
        return true;
    }

    /** Sets the shares a waiting order still wants. Growing sends it to the back of the line at its price. */
    public boolean change(long id, int shares) {
        Order order = waiting.get(id);
        if (order == null) return false;
        if (shares <= order.shares()) {
            resize(order, shares);
        } else {
            remove(order);
            add(order.withShares(shares));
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

    /** Puts an order at the back of the line at its price. */
    private void add(Order order) {
        Level level = side(order.side()).computeIfAbsent(order.price(), p -> new Level());
        level.line.put(order.id(), order);
        level.shares += order.shares();
        waiting.put(order.id(), order);
    }

    private void remove(Order order) {
        TreeMap<Integer, Level> side = side(order.side());
        Level level = side.get(order.price());
        level.line.remove(order.id());
        level.shares -= order.shares();
        if (level.line.isEmpty()) side.remove(order.price());
        waiting.remove(order.id());
    }

    /** Changes the shares of a waiting order without moving it. */
    private void resize(Order order, int shares) {
        Order now = order.withShares(shares);
        Level level = side(order.side()).get(order.price());
        level.line.put(order.id(), now); // a key that's already there keeps its place
        level.shares += shares - order.shares();
        waiting.put(order.id(), now);
    }
}
