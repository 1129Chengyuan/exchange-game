import desk.*;
import java.util.*;

/** Knows the true state of every order we've sent. */
public class OrderTracker {

    /** We just sent this order to an exchange. Its state is SENT until the exchange answers. */
    public void sent(Order order) {
    }

    /** The exchange told us something about one of our orders. */
    public void on(Report report) {
    }

    /** Where the order is in its life, or null if we never sent an order with this id. */
    public OrderState state(long id) {
        return null;
    }

    /** How many of its shares have traded. 0 if the id is unknown. */
    public int filled(long id) {
        return 0;
    }

    /** How many of its shares could still trade. 0 if it's done or unknown. */
    public int left(long id) {
        return 0;
    }

    /** Average cents per traded share, with the fraction. 0 if nothing traded or unknown. */
    public double averagePrice(long id) {
        return 0;
    }

    /** Shares bought minus shares sold in this stock, over all our orders. */
    public int position(String stock) {
        return 0;
    }

    /** Ids of the orders that aren't done yet, in the order they were sent. */
    public List<Long> open() {
        return List.of();
    }
}
