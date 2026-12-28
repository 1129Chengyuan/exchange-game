import desk.*;
import java.util.*;

public class Exchange {
    private final List<Order> buyers = new ArrayList<>();
    private final List<Order> sellers = new ArrayList<>();

    public List<Trade> submit(Order order) {
        boolean buying = order.side() == Side.BUY;
        List<Order> others = buying ? sellers : buyers;
        List<Trade> trades = List.of(); // shared by everyone, so an order that only waits makes no list
        int left = order.shares();
        while (left > 0) {
            int i = best(others);
            if (i < 0) break;
            Order best = others.get(i);
            if (buying ? best.price() > order.price() : best.price() < order.price()) break;
            int n = Math.min(left, best.shares());
            if (trades.isEmpty()) trades = new ArrayList<>(2);
            trades.add(buying ? new Trade(order.id(), best.id(), best.price(), n) : new Trade(best.id(), order.id(), best.price(), n));
            left -= n;
            if (n == best.shares()) others.remove(i);
            else others.set(i, best.withShares(best.shares() - n));
        }
        if (left > 0) (buying ? buyers : sellers).add(left == order.shares() ? order : order.withShares(left));
        return trades;
    }

    /** Where the best order is, or -1. An index needs no iterator. */
    private static int best(List<Order> orders) {
        int best = -1;
        for (int i = 0; i < orders.size(); i++) {
            Order o = orders.get(i);
            if (best < 0 || (o.side() == Side.BUY ? o.price() > orders.get(best).price() : o.price() < orders.get(best).price())) best = i;
        }
        return best;
    }

    public boolean cancel(long id) {
        return remove(buyers, id) || remove(sellers, id);
    }

    private static boolean remove(List<Order> orders, long id) {
        for (int i = 0; i < orders.size(); i++) if (orders.get(i).id() == id) {
            orders.remove(i);
            return true;
        }
        return false;
    }

    public int bestBid() {
        return buyers.isEmpty() ? 0 : buyers.get(best(buyers)).price();
    }

    public int bestAsk() {
        return sellers.isEmpty() ? 0 : sellers.get(best(sellers)).price();
    }
}
