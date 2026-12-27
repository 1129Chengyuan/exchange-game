import desk.*;
import java.util.*;

/** Matches people who want to buy with people who want to sell. */
public class Exchange {

    /** Orders still waiting to trade, oldest first. */
    private final List<Order> buyers = new ArrayList<>();
    private final List<Order> sellers = new ArrayList<>();

    /** Called once for every order. Returns the trade it caused, or an empty list. */
    public List<Trade> submit(Order order) {
        if (order.side() == Side.BUY) {
            return buy(order);
        } else {
            return sell(order);
        }
    }

    /** Trades a BUY order with the cheapest waiting seller, or adds it to buyers. */
    private List<Trade> buy(Order order) {
        Order best = null;
        for (Order o : sellers) {
            if (best == null || o.price() < best.price()) best = o; // on a tie, keep the earlier one
        }
        if (best == null || best.price() > order.price()) {
            buyers.add(order);
            return List.of();
        }
        sellers.remove(best);
        return List.of(new Trade(order.id(), best.id(), best.price(), 100));
    }

    /** Trades a SELL order with the highest waiting buyer, or adds it to sellers. */
    private List<Trade> sell(Order order) {
        Order best = null;
        for (Order o : buyers) {
            if (best == null || o.price() > best.price()) best = o;
        }
        if (best == null || best.price() < order.price()) {
            sellers.add(order);
            return List.of();
        }
        buyers.remove(best);
        return List.of(new Trade(best.id(), order.id(), best.price(), 100));
    }
}
