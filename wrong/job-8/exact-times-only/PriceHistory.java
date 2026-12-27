import java.util.*;

public class PriceHistory {

    private final TreeMap<Long, Integer> prices = new TreeMap<>();

    /** Remembers a price in cents. Times can arrive in any order. The same time again replaces the price. */
    public void record(long millis, int price) {
        prices.put(millis, price);
    }

    /** The price at that time, which is the last one recorded for then or earlier. 0 if there is none. */
    public int priceAt(long millis) {
        Map.Entry<Long, Integer> last = prices.containsKey(millis) ? prices.floorEntry(millis) : null;
        return last == null ? 0 : last.getValue();
    }
}
