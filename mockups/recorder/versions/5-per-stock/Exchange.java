import java.util.*;

public class Exchange implements Market {

    private final Map<String, List<Order>> bids = new HashMap<>();
    private int sold = 0;

    public Exchange() {
        for (String stock : List.of("ACME", "BOLT", "CORE", "DUNE")) {
            bids.put(stock, new ArrayList<>());
        }
    }

    public void buy(Order order) {
        bids.get(order.stock()).add(order);
    }

    public Trade sell(Order order) {
        List<Order> waiting = bids.get(order.stock());
        Order best = null;
        for (Order bid : waiting) {
            if (best == null || bid.price() > best.price()) {
                best = bid;
            }
        }
        if (best == null) return null;
        waiting.remove(best);
        if (++sold % 20_000 == 0) {
            System.out.println("sold " + sold + ", last price " + best.price());
        }
        return new Trade(best, order);
    }

    /** Each stock gets its own thread, so no two threads share a list. */
    public int worker(Order order) {
        return order.stock().charAt(0) - 'A';
    }
}
