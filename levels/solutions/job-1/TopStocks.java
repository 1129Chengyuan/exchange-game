import desk.*;
import java.util.*;

public class TopStocks {

    /** The count stocks with the most shares, biggest total first. Equal totals go by name. */
    public List<String> top(List<Order> orders, int count) {
        Map<String, Integer> totals = new HashMap<>();
        for (Order o : orders) totals.merge(o.stock(), o.shares(), Integer::sum);

        List<String> names = new ArrayList<>(totals.keySet());
        names.sort(Comparator.comparing((String s) -> totals.get(s)).reversed()
                .thenComparing(Comparator.naturalOrder()));
        return names.subList(0, Math.min(count, names.size()));
    }
}
