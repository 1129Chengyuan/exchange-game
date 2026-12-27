import java.util.*;

public class PriceHistory {

    private final TreeMap<Long, Integer> prices = new TreeMap<>();

    /** The price became this many cents at that time. Times come in any order. The same time again replaces it. */
    public void record(long millis, int price) {
        prices.put(millis, price);
    }

    /** The price recorded for that time, or else for the latest time before it. 0 if there is none. */
    public int priceAt(long millis) {
        Map.Entry<Long, Integer> last = prices.floorEntry(millis);
        return last == null ? 0 : last.getValue();
    }
}
