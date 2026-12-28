import desk.*;
import java.util.*;

/** Works out what was going on before the program died, from the lines in its journal. */
public class Recovery {

    /** The kinds of line. Each line starts with the name of its kind. */
    private enum Kind { ORDER, ACCEPTED, FILL, CANCELLED, REJECTED }

    /** Between the parts of a line. Names and reasons never contain it. */
    private static final String TAB = "\t";

    private final OrderTracker tracker = new OrderTracker();
    /** Orders that nobody has answered yet, oldest first. */
    private final Map<Long, Order> unanswered = new LinkedHashMap<>();
    private long lastId;

    /** Reads the journal's lines, oldest first. Each was made by one of the two line methods. */
    public Recovery(List<String> lines) {
        for (String line : lines) read(line.split(TAB));
    }

    private void read(String[] parts) {
        long id = Long.parseLong(parts[1]);
        switch (Kind.valueOf(parts[0])) {
            case ORDER -> sent(new Order(id, parts[2], parts[3], Side.valueOf(parts[4]),
                    Integer.parseInt(parts[5]), Integer.parseInt(parts[6])));
            case ACCEPTED -> on(new Report.Accepted(id));
            case FILL -> on(new Report.Fill(id, Long.parseLong(parts[2]),
                    Integer.parseInt(parts[3]), Integer.parseInt(parts[4])));
            case CANCELLED -> on(new Report.Cancelled(id));
            case REJECTED -> on(new Report.Rejected(id, parts[2]));
        }
    }

    private void sent(Order order) {
        tracker.sent(order);
        unanswered.put(order.id(), order);
        lastId = Math.max(lastId, order.id());
    }

    private void on(Report report) {
        tracker.on(report);
        unanswered.remove(report.orderId()); // any answer proves that the exchange has it
    }

    /** One line of text for an order we're about to send. */
    public static String line(Order order) {
        return String.join(TAB, Kind.ORDER.name(), "" + order.id(), order.trader(), order.stock(),
                order.side().name(), "" + order.price(), "" + order.shares());
    }

    /** One line of text for a report from an exchange. */
    public static String line(Report report) {
        return switch (report) {
            case Report.Accepted a -> String.join(TAB, Kind.ACCEPTED.name(), "" + a.orderId());
            case Report.Fill f -> String.join(TAB, Kind.FILL.name(), "" + f.orderId(), "" + f.fillId(), "" + f.price(), "" + f.shares());
            case Report.Cancelled c -> String.join(TAB, Kind.CANCELLED.name(), "" + c.orderId());
            case Report.Rejected r -> String.join(TAB, Kind.REJECTED.name(), "" + r.orderId(), r.reason());
        };
    }

    /** A tracker that knows everything in the journal. */
    public OrderTracker tracker() {
        return tracker;
    }

    /** Orders with no report of any kind, oldest first. They may or may not have reached the exchange. */
    public List<Order> unsure() {
        return List.copyOf(unanswered.values());
    }

    /** The highest order id in the journal, or 0 if it has no orders. */
    public long lastId() {
        return lastId;
    }
}
