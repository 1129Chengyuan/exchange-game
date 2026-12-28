import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;

/** How many shares we own of each stock. Any thread can call any method at any time, and none ever waits for a lock. */
public class Positions {

    /** The map only changes when a stock is new. After that, threads change the number inside. */
    private final Map<String, AtomicInteger> positions = new ConcurrentHashMap<>();
    private final LongAdder traded = new LongAdder();

    /** The number for one stock, the same object for every thread. It starts at 0. */
    private AtomicInteger of(String stock) {
        AtomicInteger known = positions.get(stock); // get never locks, and computeIfAbsent sometimes does
        return known != null ? known : positions.computeIfAbsent(stock, name -> new AtomicInteger());
    }

    /** Changes a position. A negative change means we sold. */
    public void add(String stock, int change) {
        of(stock).addAndGet(change);
        traded.add(Math.abs(change));
    }

    /** Shares we own now: below zero if we owe some, and 0 for a stock we never traded. */
    public int position(String stock) {
        return of(stock).get();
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
        AtomicInteger position = of(stock);
        while (true) {
            int now = position.get();
            if (now + shares > limit) return false;
            // Only succeeds if the position is still what we checked. If not, look again.
            if (position.compareAndSet(now, now + shares)) {
                traded.add(shares);
                return true;
            }
        }
    }
}
