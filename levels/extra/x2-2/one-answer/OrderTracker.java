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

        void count(Report.Fill f) {
            filled += f.shares();
            money += (long) f.price() * f.shares();
        }

        /** The state after this report. The first case that fits decides, so the general rule comes first. */
        OrderState after(Report report) {
            return switch (report) {
                case Report r when state.done() -> state; // a finished order stays finished
                case Report.Accepted a -> state == OrderState.SENT ? OrderState.ACCEPTED : state; // it may arrive late
                case Report.Fill f -> filled == order.shares() ? OrderState.FILLED : OrderState.PARTLY_FILLED;
                case Report.Cancelled c -> OrderState.CANCELLED;
                case Report.Rejected r -> OrderState.REJECTED;
            };
        }
    }

    /** Linked, so that looping over it goes from the oldest order to the newest. */
    private final Map<Long, Tracked> orders = new LinkedHashMap<>();

    /** Ids of the fills we've counted. */
    private final Set<Long> counted = new HashSet<>();

    /** Reports about orders that aren't ours. */
    private final List<Report> unknown = new ArrayList<>();

    /** We just sent this order to an exchange. Its state is SENT until the exchange answers. */
    public void sent(Order order) {
        orders.put(order.id(), new Tracked(order));
    }

    /** The exchange told us something about one of our orders. */
    public void on(Report report) {
        if (report instanceof Report.Fill f && !counted.add(f.fillId())) return;
        Tracked t = orders.get(report.orderId());
        if (t == null) {
            unknown.add(report);
            return;
        }
        if (report instanceof Report.Fill f) t.count(f); // shares that traded always count
        t.state = t.after(report);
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

    /**
     * The fills in the exchange's statement that we haven't counted, in the statement's order, each one once.
     * This only looks. It doesn't count them.
     */
    public List<Report.Fill> missing(List<Report.Fill> statement) {
        return statement.stream()
                .filter(f -> !counted.contains(f.fillId()))
                .distinct()
                .toList();
    }

    /** Reports about orders we never sent, in the order they arrived. A repeated fill is listed once. */
    public List<Report> unknown() {
        return List.copyOf(unknown);
    }
}
