import java.util.*;

public class Exchange implements Market {

    private final Map<String, PriorityQueue<Order>> bids = new HashMap<>();
    private int sold = 0;

    public Exchange() {
        for (String stock : List.of("ACME", "BOLT", "CORE", "DUNE")) {
            bids.put(stock, new PriorityQueue<>(
                    (a, b) -> Integer.compare(b.price(), a.price())));
        }
    }

    public void buy(Order order) {
        bids.get(order.stock()).offer(order);
    }

    public Trade sell(Order order) {
        PriorityQueue<Order> queue = bids.get(order.stock());
        Order best = queue.poll();
        if (best == null) return null;
        if (++sold % 50_000 == 0) {
            System.out.println("sold " + sold + ", last price " + best.price());
        }
        return new Trade(best, order);
    }

    /** Share the orders out between 4 threads. */
    public int worker(Order order) {
        return (int) (order.id() % 4);
    }
}
