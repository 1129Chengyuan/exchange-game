import desk.*;
import java.util.*;

/** Matches people who want to buy with people who want to sell. */
public class Exchange {

    private final List<Order> buyers = new ArrayList<>();
    private final List<Order> sellers = new ArrayList<>();

    public List<Trade> submit(Order order) {
        List<Trade> trades = new ArrayList<>();
        int left = trade(order, order.price(), trades);
        if (left > 0) side(order.side()).add(order.withShares(left));
        return trades;
    }

    /** Trades at any price, best first. Shares that find nobody are dropped. */
    public List<Trade> submitMarket(Order order) {
        List<Trade> trades = new ArrayList<>();
        trade(order, order.side() == Side.BUY ? Integer.MAX_VALUE : 0, trades);
        return trades;
    }

    /** Trades with the other side, no worse than limit. Returns the shares that are left. */
    private int trade(Order order, int limit, List<Trade> trades) {
        boolean buying = order.side() == Side.BUY;
        List<Order> others = side(order.side().other());
        int left = order.shares();
        while (left > 0) {
            Order best = best(others);
            if (best == null || (buying ? best.price() > limit : best.price() < limit)) break;
            int n = Math.min(left, best.shares());
            trades.add(buying
                    ? new Trade(order.id(), best.id(), best.price(), n)
                    : new Trade(best.id(), order.id(), best.price(), n));
            left -= n;
            if (n == best.shares()) others.remove(best);
            else others.set(others.indexOf(best), best.withShares(best.shares() - n));
        }
        return left;
    }

    private List<Order> side(Side side) {
        return side == Side.BUY ? buyers : sellers;
    }

    /** The order that should trade next, or null. Only a strictly better price replaces it, so ties go to the earliest. */
    private Order best(List<Order> orders) {
        Order best = null;
        for (Order o : orders) {
            if (best == null || (o.side() == Side.BUY ? o.price() > best.price() : o.price() < best.price())) best = o;
        }
        return best;
    }

    /** Someone changed their mind. Returns true if the order was still waiting. */
    public boolean cancel(long id) {
        return buyers.removeIf(o -> o.id() == id) || sellers.removeIf(o -> o.id() == id);
    }

    /** Sets the shares a waiting order still wants. Growing sends it to the back of the line at its price. */
    public boolean change(long id, int shares) {
        return change(buyers, id, shares) || change(sellers, id, shares);
    }

    private static boolean change(List<Order> orders, long id, int shares) {
        for (int i = 0; i < orders.size(); i++) {
            Order o = orders.get(i);
            if (o.id() != id) continue;
            if (shares <= o.shares()) {
                orders.set(i, o.withShares(shares)); // the same place in line
            } else {
                orders.remove(i);
                orders.add(o.withShares(shares)); // the back of the line
            }
            return true;
        }
        return false;
    }

    /** The best prices on one side, best first, with all the shares waiting at each. */
    public List<PriceLevel> depth(Side side, int levels) {
        Map<Integer, Integer> shares = side == Side.BUY ? new TreeMap<>(Comparator.reverseOrder()) : new TreeMap<>();
        for (Order o : side(side)) shares.merge(o.price(), o.shares(), Integer::sum);
        List<PriceLevel> out = new ArrayList<>();
        for (Map.Entry<Integer, Integer> e : shares.entrySet()) {
            if (out.size() == levels) break;
            out.add(new PriceLevel(e.getKey(), e.getValue()));
        }
        return out;
    }

    public int bestBid() {
        Order best = best(buyers);
        return best == null ? 0 : best.price();
    }

    public int bestAsk() {
        Order best = best(sellers);
        return best == null ? 0 : best.price();
    }
}
