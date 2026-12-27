import desk.*;
import java.util.*;

/** Matches people who want to buy with people who want to sell. */
public class Exchange {

    private final List<Order> buyers = new ArrayList<>();
    private final List<Order> sellers = new ArrayList<>();

    public List<Trade> submit(Order order) {
        boolean buying = order.side() == Side.BUY;
        Order best = best(buying ? sellers : buyers);
        if (best == null || !overlap(order, best)) {
            (buying ? buyers : sellers).add(order);
            return List.of();
        }
        (buying ? sellers : buyers).remove(best);
        return List.of(buying
                ? new Trade(order.id(), best.id(), best.price(), order.shares())
                : new Trade(best.id(), order.id(), best.price(), order.shares()));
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
        return a.side() == Side.BUY ? a.price() >= b.price() : a.price() <= b.price();
    }

    private boolean overlap(Order order, Order waiting) {
        return order.side() == Side.BUY ? waiting.price() <= order.price() : waiting.price() >= order.price();
    }
}
