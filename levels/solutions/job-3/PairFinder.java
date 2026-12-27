import desk.*;
import java.util.*;

public class PairFinder {

    /**
     * Ids of two orders whose shares add up to exactly shares, the earlier one first. Of all pairs,
     * the one completed first, with its earliest partner. An empty list if there is no pair.
     */
    public List<Long> find(List<Order> orders, int shares) {
        Map<Integer, Long> firstWithSize = new HashMap<>();
        for (Order o : orders) {
            Long partner = firstWithSize.get(shares - o.shares());
            if (partner != null) return List.of(partner, o.id());
            firstWithSize.putIfAbsent(o.shares(), o.id());
        }
        return List.of();
    }
}
