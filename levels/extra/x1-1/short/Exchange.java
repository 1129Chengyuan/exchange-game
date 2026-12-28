import desk.*;
import java.util.*;

public class Exchange {
    private final List<Order> buyers = new ArrayList<>();
    private final List<Order> sellers = new ArrayList<>();

    public List<Trade> submit(Order order) {
        boolean buying = order.side() == Side.BUY;
        List<Order> others = buying ? sellers : buyers;
        int sign = buying ? 1 : -1; // a lower price is better for a buyer, a higher one for a seller
        Order best = null;
        for (Order o : others) if (sign * o.price() <= sign * order.price() && (best == null || sign * o.price() < sign * best.price())) best = o;
        if (best == null) {
            (buying ? buyers : sellers).add(order);
            return List.of();
        }
        others.remove(best);
        return List.of(new Trade((buying ? order : best).id(), (buying ? best : order).id(), best.price(), 100));
    }
}
