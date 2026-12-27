import desk.*;
import java.util.*;

public class TopStocks {

    /** The stocks with the most shares, biggest total first, and by name when totals are equal. */
    public List<String> top(List<Order> orders, int count) {
        Map<String, Integer> totals = new HashMap<>();
        for (Order o : orders) if (o.side() == Side.BUY) totals.merge(o.stock(), o.shares(), Integer::sum);

        List<String> names = new ArrayList<>(totals.keySet());
        names.sort(Comparator.comparing((String s) -> totals.get(s)).reversed()
                .thenComparing(Comparator.naturalOrder()));
        return names.subList(0, Math.min(count, names.size()));
    }
}
