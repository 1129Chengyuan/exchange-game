import desk.*;
import java.util.*;

/** Knows the true state of every order we've sent. */
public class OrderTracker {

    /** An order and what has happened to it so far. */
    private static class Tracked {
        final Order order;
        OrderState state = OrderState.SENT;
        int filled;
        long money; // an int overflows at about 21 million dollars

        Tracked(Order order) {
            this.order = order;
        }
    }

    /** Linked, so that looping over it goes from the oldest order to the newest. */
    private final Map<Long, Tracked> orders = new LinkedHashMap<>();

    /** We just sent this order to an exchange. Its state is SENT until the exchange answers. */
    public void sent(Order order) {
        orders.put(order.id(), new Tracked(order));
    }

    /** The exchange told us something about one of our orders. */
    public void on(Report report) {
        Tracked t = orders.get(report.orderId());
        switch (report) {
            case Report.Accepted a -> t.state = OrderState.ACCEPTED;
            case Report.Fill f -> {
                t.filled += f.shares();
                t.money += (long) f.price() * f.shares();
                t.state = t.filled == t.order.shares() ? OrderState.FILLED : OrderState.PARTLY_FILLED;
            }
            case Report.Cancelled c -> t.state = OrderState.CANCELLED;
            case Report.Rejected r -> t.state = OrderState.REJECTED;
        }
    }

    /** The order with this id, or nothing if we never sent it. The only place that looks an id up for a question. */
    private Optional<Tracked> find(long id) {
        return Optional.ofNullable(orders.get(id));
    }

    /** Where the order is in its life, or null if we never sent an order with this id. */
    public OrderState state(long id) {
        return find(id).map(t -> t.state).orElse(null);
    }

    /** How many of its shares have traded. 0 if the id is unknown. */
    public int filled(long id) {
        return find(id).map(t -> t.filled).orElse(0);
    }

    /** How many of its shares could still trade. 0 if it's done or unknown. */
    public int left(long id) {
        return find(id).filter(t -> !t.state.done()).map(t -> t.order.shares() - t.filled).orElse(0);
    }

    /** Average cents per traded share, with the fraction. 0 if nothing traded or unknown. */
    public double averagePrice(long id) {
        return find(id).filter(t -> t.filled > 0).map(t -> (double) t.money / t.filled).orElse(0.0);
    }

    /** Shares bought minus shares sold in this stock, over all our orders. */
    public int position(String stock) {
        int position = 0;
        for (Tracked t : orders.values()) {
            if (!t.order.stock().equals(stock)) continue;
            position += t.order.side() == Side.BUY ? t.filled : -t.filled;
        }
        return position;
    }

    /** Ids of the orders that aren't done yet, in the order they were sent. */
    public List<Long> open() {
        List<Long> ids = new ArrayList<>();
        for (Tracked t : orders.values()) {
            if (!t.state.done()) ids.add(t.order.id());
        }
        return ids;
    }
}
