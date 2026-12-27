import java.util.*;

public class PriceHistory {

    private final List<long[]> prices = new ArrayList<>();

    public void record(long millis, int price) {
        prices.removeIf(p -> p[0] == millis);
        prices.add(new long[] {millis, price});
    }

    public int priceAt(long millis) {
        long[] best = null;
        for (long[] p : prices) if (p[0] <= millis && (best == null || p[0] > best[0])) best = p;
        return best == null ? 0 : (int) best[1];
    }
}
