import java.util.*;

public class QuoteCache {

    private final int capacity;

    private final Map<String, Integer> prices = new HashMap<>();
    private final List<String> used = new ArrayList<>();

    public QuoteCache(int capacity) {
        this.capacity = capacity;
    }

    public int get(String stock) {
        if (!prices.containsKey(stock)) return -1;
        used.remove(stock);
        used.add(stock);
        return prices.get(stock);
    }

    public void put(String stock, int price) {
        used.remove(stock);
        used.add(stock);
        prices.put(stock, price);
        if (used.size() > capacity) prices.remove(used.removeFirst());
    }
}
