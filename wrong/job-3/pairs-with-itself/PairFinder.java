import desk.*;
import java.util.*;

public class PairFinder {

    /** Ids of the first two orders that add up to exactly shares, or an empty list if there are none. */
    public List<Long> find(List<Order> orders, int shares) {
        Map<Integer, Long> firstWithSize = new HashMap<>();
        for (Order o : orders) {
            firstWithSize.putIfAbsent(o.shares(), o.id());
            Long partner = firstWithSize.get(shares - o.shares());
            if (partner != null) return List.of(partner, o.id());
        }
        return List.of();
    }
}
