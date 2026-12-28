import desk.*;
import java.util.*;

/** Knows the true state of every order we've sent. */
public class OrderTracker {

    /** An order and what has happened to it so far. It never changes. A report makes the next one. */
    private record Tracked(Order order, OrderState state, int filled, long money) { // money overflows an int

        /** The same order after this report. */
        Tracked after(Report report) {
            return switch (report) {
                case Report.Accepted a -> with(OrderState.ACCEPTED);
                case Report.Fill f -> plus(f);
                case Report.Cancelled c -> with(OrderState.CANCELLED);
                case Report.Rejected r -> with(OrderState.REJECTED);
            };
        }

        private Tracked with(OrderState next) {
            return new Tracked(order, next, filled, money);
        }

        private Tracked plus(Report.Fill f) {
            int total = filled + f.shares();
            OrderState next = total == order.shares() ? OrderState.FILLED : OrderState.PARTLY_FILLED;
            return new Tracked(order, next, total, money + (long) f.price() * f.shares());
        }
    }

    /** Linked, so that looping over it goes from the oldest order to the newest. */
    private final Map<Long, Tracked> orders = new LinkedHashMap<>();

    /** We just sent this order to an exchange. Its state is SENT until the exchange answers. */
    public void sent(Order order) {
        orders.put(order.id(), new Tracked(order, OrderState.SENT, 0, 0));
    }

    /** The exchange told us something about one of our orders. */
    public void on(Report report) {
        // Swaps the value for the next one. The order keeps its place in the map.
        orders.computeIfPresent(report.orderId(), (id, t) -> t.after(report));
    }

    /** Where the order is in its life, or null if we never sent an order with this id. */
    public OrderState state(long id) {
        Tracked t = orders.get(id);
        return t == null ? null : t.state;
    }

    /** How many of its shares have traded. 0 if the id is unknown. */
    public int filled(long id) {
        Tracked t = orders.get(id);
        return t == null ? 0 : t.filled;
    }

    /** How many of its shares could still trade. 0 if it's done or unknown. */
    public int left(long id) {
        Tracked t = orders.get(id);
        return t == null || t.state.done() ? 0 : t.order.shares() - t.filled;
    }

    /** Average cents per traded share, with the fraction. 0 if nothing traded or unknown. */
    public double averagePrice(long id) {
        Tracked t = orders.get(id);
        return t == null || t.filled == 0 ? 0 : (double) t.money / t.filled;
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
