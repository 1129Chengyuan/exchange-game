import java.util.*;

public class QuoteCache {

    private final int capacity;

    /** Because of the true, using an entry moves it to the end. The first was used longest ago. */
    private final LinkedHashMap<String, Integer> prices = new LinkedHashMap<>(16, 0.75f, true);

    /** Has room for this many stocks, at least 1. */
    public QuoteCache(int capacity) {
        this.capacity = capacity;
    }

    /** The remembered price in cents, or -1. Counts as using the stock. */
    public int get(String stock) {
        return prices.getOrDefault(stock, -1);
    }

    /** Remembers a price. If there's no room, forgets the stock that was used longest ago. */
    public void put(String stock, int price) {
        for (Map.Entry<String, Integer> e : prices.entrySet()) if (e.getKey().equals(stock)) { e.setValue(price); return; }
        prices.put(stock, price);
        if (prices.size() > capacity) prices.pollFirstEntry();
    }
}
