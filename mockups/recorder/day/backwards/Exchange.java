import java.util.*;

public class Exchange {

    private final PriorityQueue<Order> bids = new PriorityQueue<>(
            (a, b) -> Integer.compare(a.price(), b.price()));

    /** Someone wants to buy. They wait in the queue. */
    public void buy(Order order) {
        bids.offer(order);
        System.out.println("waiting: " + bids.size());
    }

    /** Someone wants to sell. Match them with the best buyer. */
    public Trade sell(Order order) {
        Order best = bids.peek();
        System.out.println("best buyer: " + best);
        if (best == null || best.price() < order.price()) return null;
        bids.poll();
        return new Trade(best, order);
    }
}
