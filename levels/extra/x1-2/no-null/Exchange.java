import desk.*;
import java.util.*;

public class Exchange {
    private final List<Order> buyers = new ArrayList<>();
    private final List<Order> sellers = new ArrayList<>();

    /** The best waiting order. Prices are turned around for buyers, so the best is always the smallest. min keeps the first of equals. */
    private static Optional<Order> best(List<Order> orders) {
        return orders.stream().min(Comparator.comparingInt(o -> o.side() == Side.BUY ? -o.price() : o.price()));
    }

    private static boolean overlap(Order order, Order other) {
        return order.side() == Side.BUY ? other.price() <= order.price() : other.price() >= order.price();
    }

    public List<Trade> submit(Order order) {
        boolean buying = order.side() == Side.BUY;
        List<Order> others = buying ? sellers : buyers;
        List<Trade> trades = new ArrayList<>();
        int left = order.shares();
        while (left > 0 && best(others).filter(o -> overlap(order, o)).isPresent()) {
            Order best = best(others).get();
            int n = Math.min(left, best.shares());
            trades.add(new Trade((buying ? order : best).id(), (buying ? best : order).id(), best.price(), n));
            left -= n;
            others.set(others.indexOf(best), best.withShares(best.shares() - n));
            others.removeIf(o -> o.shares() == 0);
        }
        if (left > 0) (buying ? buyers : sellers).add(order.withShares(left));
        return trades;
    }

    public boolean cancel(long id) {
        return buyers.removeIf(o -> o.id() == id) || sellers.removeIf(o -> o.id() == id);
    }

    public int bestBid() {
        return best(buyers).map(Order::price).orElse(0);
    }

    public int bestAsk() {
        return best(sellers).map(Order::price).orElse(0);
    }
}
