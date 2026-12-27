import desk.*;
import java.util.*;

/** Every order must pass through here before it goes to an exchange. */
public class RiskGate {

    private final int maxShares;
    private final int maxPosition;
    private final int maxPercent;
    private final int maxPerSecond;

    /** The last price of each stock, in cents. */
    private final Map<String, Integer> prices = new HashMap<>();

    /** When the orders of the last second went out, oldest first. */
    private final Deque<Long> sent = new ArrayDeque<>();

    /** Volatile, because the button may be pressed on another thread. */
    private volatile boolean stopped;

    public RiskGate(int maxShares, int maxPosition, int maxPercent, int maxPerSecond) {
        this.maxShares = maxShares;
        this.maxPosition = maxPosition;
        this.maxPercent = maxPercent;
        this.maxPerSecond = maxPerSecond;
    }

    /** The stock just traded at this price, in cents. */
    public void lastPrice(String stock, int price) {
        prices.put(stock, price);
    }

    /**
     * May this order go out? Returns Verdict.OK, or Verdict.no with a reason.
     * position is how many shares of this stock we own now, below zero if we're short.
     */
    public Verdict check(Order order, int position, long millis) {
        if (stopped) return Verdict.no("stopped");
        if (order.shares() <= 0) return Verdict.no("no shares");
        if (order.shares() > maxShares) return Verdict.no("more than " + maxShares + " shares");

        int after = order.side() == Side.BUY ? position + order.shares() : position - order.shares();
        boolean shrinks = Math.abs(after) < Math.abs(position);
        if (Math.abs(after) > maxPosition && !shrinks) return Verdict.no("position would be " + after);

        Integer last = prices.get(order.stock());
        if (last == null) return Verdict.no("no price known for " + order.stock());
        // Multiplying instead of dividing keeps the comparison exact. The long leaves room for big prices.
        if (Math.abs(order.price() - last) * 100L > (long) last * maxPercent) return Verdict.no("price too far from " + last);

        while (!sent.isEmpty() && sent.peekFirst() / 1000 < millis / 1000) sent.pollFirst();
        if (sent.size() >= maxPerSecond) return Verdict.no("already " + sent.size() + " orders in the last second");

        sent.addLast(millis); // only orders that really go out count
        return Verdict.OK;
    }

    /** The stop button. From now on every order is refused, and nothing undoes it. */
    public void stop() {
        stopped = true;
    }

    /** Has the stop button been pressed? */
    public boolean stopped() {
        return stopped;
    }
}
