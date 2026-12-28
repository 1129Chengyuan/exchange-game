import desk.*;
import java.util.*;

/** Keeps one waiting order at the right price while the shares move. */
public class VolatilityOrder {

    private final Contract contract;
    private final Side side;
    private final double limit;
    private final Model model;
    private final int minMove;
    private final int maxPerSecond;
    private final long[] times; // of the newest messages. A new one goes where the oldest was
    private int sent;           // messages so far
    private int left;
    private int waitingAt; // 0 if no order is waiting

    /**
     * limit: the highest volatility we buy at, or the lowest we sell at.
     * minMove: improving the price by less than this many cents isn't worth a message.
     * maxPerSecond: the most Place and Change messages in any 1,000 ms.
     */
    public VolatilityOrder(Contract contract, Side side, int contracts, double limit, Model model, int minMove, int maxPerSecond) {
        this.contract = contract;
        this.side = side;
        this.left = contracts;
        this.limit = limit;
        this.model = model;
        this.minMove = minMove;
        this.maxPerSecond = maxPerSecond;
        this.times = new long[maxPerSecond];
        Arrays.fill(times, -1000); // long ago, so that the empty places never count as recent
    }

    /** The highest price to buy at, or the lowest to sell at, that respects the limit. */
    public int bestPrice(int sharePrice) {
        int price = model.price(contract, sharePrice, limit);
        if (side == Side.BUY) {
            while (price > 0 && volatility(sharePrice, price) > limit) price--;
            while (volatility(sharePrice, price + 1) <= limit) price++;
        } else {
            price = Math.max(1, price);
            while (volatility(sharePrice, price) < limit) price++;
            while (price > 1 && volatility(sharePrice, price - 1) >= limit) price--;
        }
        return price;
    }

    private double volatility(int sharePrice, int price) {
        return model.volatility(contract, sharePrice, price);
    }

    /** The shares moved. What should happen to our order? */
    public OrderAction next(int sharePrice, long millis) {
        int recent = recent(millis);
        int target = bestPrice(sharePrice);

        if (left == 0) return new OrderAction.Nothing();
        if (waitingAt == 0) {
            if (target == 0 || recent >= maxPerSecond) return new OrderAction.Nothing();
            move(target, millis);
            return new OrderAction.Place(target, left);
        }
        if (waitingAt == target) return new OrderAction.Nothing();

        boolean danger = side == Side.BUY ? waitingAt > target : waitingAt < target;
        if (danger && (target == 0 || recent >= maxPerSecond)) {
            waitingAt = 0;
            return new OrderAction.Cancel();
        }
        if (!danger && (Math.abs(target - waitingAt) < minMove || recent >= maxPerSecond - 1)) {
            return new OrderAction.Nothing();
        }
        move(target, millis);
        return new OrderAction.Change(target);
    }

    private void move(int price, long millis) {
        waitingAt = price;
        times[sent % times.length] = millis;
        sent++;
    }

    /** Messages in the last second. There are never more than maxPerSecond, so the array holds them all. */
    private int recent(long millis) {
        int recent = 0;
        for (long time : times) {
            if (millis - time < 1000) recent++;
        }
        return recent;
    }

    /** This many contracts of the waiting order traded. */
    public void filled(int contracts) {
        left -= contracts;
        if (left == 0) waitingAt = 0;
    }

    /** Contracts still to trade. */
    public int left() {
        return left;
    }

    /** The price of the waiting order, or 0 if there is none. */
    public int waitingAt() {
        return waitingAt;
    }
}
