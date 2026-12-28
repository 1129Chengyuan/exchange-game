import desk.*;
import java.util.*;

/** Trades shares of one stock so that our options don't care where its price goes. */
public class Hedger {

    private static class Sent {
        final int sign;                                // 1 for a BUY, -1 for a SELL
        final Set<Long> fills = new HashSet<>();       // forgotten together with the order
        int left;                                      // shares without a fill
        boolean cancelled;                             // they aren't on their way any more

        Sent(int sign, int left) {
            this.sign = sign;
            this.left = left;
        }
    }

    private final String stock;
    private final int band;
    private final int lot;
    private final int maxShares;
    private final Map<Long, Sent> orders = new HashMap<>(); // only those that can still get a new fill
    private long nextId;
    private int shares;

    /**
     * band: how far from 0 our delta may be before we trade.
     * lot: orders are for a multiple of this many shares.
     * maxShares: the most shares in one order.
     */
    public Hedger(String stock, int band, int lot, int maxShares, long firstId) {
        this.stock = stock;
        this.band = band;
        this.lot = lot;
        this.maxShares = maxShares;
        this.nextId = firstId;
    }

    /** The market moved. Returns the order to send, or null if there's nothing to do. */
    public Order hedge(double optionDelta, int bid, int ask) {
        double delta = optionDelta + shares + onTheWay();
        if (Math.abs(delta) <= band) return null;
        Side side = delta > 0 ? Side.SELL : Side.BUY;
        int price = side == Side.BUY ? ask : bid;
        int count = Math.min(maxShares, (int) (Math.abs(delta) / lot) * lot);
        if (price == 0 || count == 0) return null;
        long id = nextId++;
        orders.put(id, new Sent(side == Side.BUY ? 1 : -1, count));
        return new Order(id, "Desk", stock, side, price, count);
    }

    /** News about one of your orders. The same fill can arrive twice, and a fill can come after a cancel. */
    public void on(Report report) {
        Sent order = orders.get(report.orderId());
        if (order == null) return; // it's over for good, so this can only be a repeat
        switch (report) {
            case Report.Accepted a -> { }
            case Report.Fill f -> {
                if (!order.fills.add(f.fillId())) return;
                shares += order.sign * f.shares();
                order.left -= f.shares();
                if (order.left == 0) orders.remove(f.orderId());
            }
            case Report.Cancelled c -> order.cancelled = true; // a late fill can still come
            case Report.Rejected r -> orders.remove(r.orderId());
        }
    }

    /** Shares we own from fills. Below 0 if we sold more than we bought. */
    public int shares() {
        return shares;
    }

    /** Shares ordered but not traded yet: above 0 to buy, below 0 to sell. */
    public int onTheWay() {
        int total = 0;
        for (Sent order : orders.values()) {
            if (!order.cancelled) total += order.sign * order.left;
        }
        return total;
    }
}
