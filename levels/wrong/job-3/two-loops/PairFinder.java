import desk.*;
import java.util.*;

public class PairFinder {

    /** Ids of the first two orders that add up to exactly shares, or an empty list if there are none. */
    public List<Long> find(List<Order> orders, int shares) {
        for (int b = 0; b < orders.size(); b++)
            for (int a = 0; a < b; a++)
                if (orders.get(a).shares() + orders.get(b).shares() == shares)
                    return List.of(orders.get(a).id(), orders.get(b).id());
        return List.of();
    }
}
