import desk.*;
import java.util.*;

public class Exchange {
    private static final Comparator<Order> BY_PRICE = Comparator.comparingInt(Order::price);

    private final List<Order> buyers = new ArrayList<>();
    private final List<Order> sellers = new ArrayList<>();

    public List<Trade> submit(Order order) {
        return order.side() == Side.BUY ? buy(order) : sell(order);
    }

    private List<Trade> buy(Order order) {
        Optional<Order> best = sellers.stream().min(BY_PRICE).filter(o -> o.price() <= order.price());
        if (best.isEmpty()) {
            buyers.add(order);
            return List.of();
        }
        sellers.remove(best.get());
        return List.of(new Trade(order.id(), best.get().id(), best.get().price(), 100));
    }

    private List<Trade> sell(Order order) {
        Optional<Order> best = buyers.stream().max(BY_PRICE).filter(o -> o.price() >= order.price());
        if (best.isEmpty()) {
            sellers.add(order);
            return List.of();
        }
        buyers.remove(best.get());
        return List.of(new Trade(best.get().id(), order.id(), best.get().price(), 100));
    }
}
