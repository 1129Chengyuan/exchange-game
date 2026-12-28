import desk.*;
import java.util.*;

/** Matches people who want to buy with people who want to sell. */
public class Exchange {

    private final List<Order> buyers = new ArrayList<>();
    private final List<Order> sellers = new ArrayList<>();

    public List<Trade> submit(Order order) {
        boolean buying = order.side() == Side.BUY;
        List<Order> others = buying ? sellers : buyers;
        List<Trade> trades = new ArrayList<>();
        int left = order.shares();
        while (left > 0) {
            Order best = best(others);
            if (best == null || !overlap(order, best)) break;
            int n = Math.min(left, best.shares());
            trades.add(buying
                    ? new Trade(order.id(), best.id(), best.price(), n)
                    : new Trade(best.id(), order.id(), best.price(), n));
            left -= n;
            if (n == best.shares()) others.remove(best);
            else others.set(others.indexOf(best), best.withShares(best.shares() - n));
        }
        if (left > 0) (buying ? buyers : sellers).add(order.withShares(left));
        return trades;
    }

    /** The order that should trade next, or null. Only a strictly better price replaces it, so ties go to the earliest. */
    private Order best(List<Order> orders) {
        Order best = null;
        for (Order o : orders) {
            if (best == null || better(o, best)) best = o;
        }
        return best;
    }

    private boolean better(Order a, Order b) {
        return a.side() == Side.BUY ? a.price() > b.price() : a.price() < b.price();
    }

    private boolean overlap(Order order, Order waiting) {
        return order.side() == Side.BUY ? waiting.price() <= order.price() : waiting.price() >= order.price();
    }

    /** Someone changed their mind. Returns true if the order was still waiting. */
    public boolean cancel(long id) {
        return buyers.removeIf(o -> o.id() == id) || sellers.removeIf(o -> o.id() == id);
    }

    public int bestBid() {
        Order best = best(buyers);
        return best == null ? 0 : best.price();
    }

    public int bestAsk() {
        Order best = best(sellers);
        return best == null ? 0 : best.price();
    }

    public List<Trade> submitMarket(Order o) {
        Order any = new Order(o.id(), o.trader(), o.stock(), o.side(), o.side() == Side.BUY ? Integer.MAX_VALUE : 0, o.shares());
        List<Trade> trades = submit(any);
        cancel(o.id());
        return trades;
    }

    public boolean change(long id, int shares) {
        for (List<Order> side : List.of(buyers, sellers)) for (int i = 0; i < side.size(); i++) {
            Order o = side.get(i);
            if (o.id() != id) continue;
            if (shares <= o.shares()) side.set(i, o.withShares(shares));
            else { side.remove(i); side.add(o.withShares(shares)); }
            return true;
        }
        return false;
    }

    public List<PriceLevel> depth(Side side, int levels) {
        TreeMap<Integer, Integer> totals = side == Side.BUY ? new TreeMap<>(Comparator.reverseOrder()) : new TreeMap<>();
        for (Order o : side == Side.BUY ? buyers : sellers) totals.merge(o.price(), o.shares(), Integer::sum);
        return totals.entrySet().stream().limit(levels).map(e -> new PriceLevel(e.getKey(), e.getValue())).toList();
    }
}
