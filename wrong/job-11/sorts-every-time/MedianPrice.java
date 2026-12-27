import java.util.*;

public class MedianPrice {

    private final List<Integer> prices = new ArrayList<>();

    public void add(int price) {
        prices.add(price);
        Collections.sort(prices);
    }

    public double median() {
        int n = prices.size();
        return n == 0 ? 0 : (prices.get((n - 1) / 2) + prices.get(n / 2)) / 2.0;
    }
}
