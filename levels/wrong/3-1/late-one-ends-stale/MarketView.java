import desk.*;
import java.util.*;

/** Our own copy of one exchange's order book, built from its updates. */
public class MarketView {

    /** Shares waiting at each price. The best price is always the first key. */
    private final TreeMap<Integer, Integer> bids = new TreeMap<>(Comparator.reverseOrder());
    private final TreeMap<Integer, Integer> asks = new TreeMap<>();

    /** The number of the last update in the book. */
    private long last = 0;
    /** Updates that came after a missing one, by number. Empty means nothing is missing. */
    private final TreeMap<Long, Update> kept = new TreeMap<>();

    public void on(Update update) {
        if (update.seq() <= last) return;
        if (update.seq() == last + 1) { apply(update); while (kept.containsKey(last + 1)) apply(kept.remove(last + 1)); }
        else kept.put(update.seq(), update);
    }

    /** True while an update is missing, which means the book can't be trusted. */
    public boolean stale() {
        return !kept.isEmpty();
    }

    /** Starts again from the exchange's whole book, then catches up with the updates we kept. */
    public void reset(Snapshot snapshot) {
        if (snapshot.seq() < last) return;
        load(bids, snapshot.bids());
        load(asks, snapshot.asks());
        last = snapshot.seq();
        kept.headMap(last, true).clear();
        while (kept.containsKey(last + 1)) apply(kept.remove(last + 1));
    }

    private void apply(Update update) {
        TreeMap<Integer, Integer> book = side(update.side());
        if (update.shares() == 0) book.remove(update.price());
        else book.put(update.price(), update.shares());
        last = update.seq();
    }

    private static void load(TreeMap<Integer, Integer> book, List<PriceLevel> levels) {
        book.clear();
        for (PriceLevel level : levels) book.put(level.price(), level.shares());
    }

    public int bestBid() {
        return best(bids);
    }

    public int bestAsk() {
        return best(asks);
    }

    public List<PriceLevel> depth(Side side, int levels) {
        List<PriceLevel> result = new ArrayList<>();
        for (Map.Entry<Integer, Integer> e : side(side).entrySet()) {
            if (result.size() == levels) break;
            result.add(new PriceLevel(e.getKey(), e.getValue()));
        }
        return result;
    }

    private TreeMap<Integer, Integer> side(Side side) {
        return side == Side.BUY ? bids : asks;
    }

    private static int best(TreeMap<Integer, Integer> book) {
        return book.isEmpty() ? 0 : book.firstKey();
    }
}
