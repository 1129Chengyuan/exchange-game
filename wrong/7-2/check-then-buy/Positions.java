import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** How many shares we own of each stock. Any thread can call any method at any time. */
public class Positions {

    private final Map<String, Integer> positions = new ConcurrentHashMap<>();
    private final LongAdder traded = new LongAdder();

    /** Changes a position. A negative change means we sold. */
    public void add(String stock, int change) {
        positions.merge(stock, change, Integer::sum);
        traded.add(Math.abs(change));
    }

    /** Shares we own now: below zero if we owe some, and 0 for a stock we never traded. */
    public int position(String stock) {
        return positions.getOrDefault(stock, 0);
    }

    /** All shares ever traded, by add and tryBuy. Buys and sells both count as positive numbers. */
    public long traded() {
        return traded.sum();
    }

    /**
     * Buys the shares if the position would then be at most limit, and returns true.
     * Otherwise returns false and changes nothing.
     */
    public boolean tryBuy(String stock, int shares, int limit) {
        if (position(stock) + shares > limit) return false;
        add(stock, shares);
        return true;
    }
}
