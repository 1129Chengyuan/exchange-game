import java.util.*;

public class QuoteCache {

    private final int capacity;

    /** Because of the true, using an entry moves it to the end. The first was used longest ago. */
    private final LinkedHashMap<String, Integer> prices = new LinkedHashMap<>(16, 0.75f, true);

    /** Starts empty, with room for this many stocks, at least 1. */
    public QuoteCache(int capacity) {
        this.capacity = capacity;
    }

    /** The remembered price in cents, which counts as using the stock. -1 if it isn't remembered. */
    public int get(String stock) {
        return prices.getOrDefault(stock, -1);
    }

    /** Remembers or replaces a price. If that's one stock too many, forgets the one used longest ago. */
    public void put(String stock, int price) {
        prices.put(stock, price);
        if (prices.size() > capacity) prices.pollFirstEntry();
    }
}
