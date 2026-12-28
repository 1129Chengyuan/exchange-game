import desk.*;
import java.util.*;

/** Our own copy of one exchange's order book, built from its updates. */
public class MarketView {

    /** For each side, the shares waiting at each price. The best price is always the first key. */
    private final Map<Side, TreeMap<Integer, Integer>> books = new EnumMap<>(Side.class);

    /** The number of the last update in the book. */
    private long last = 0;
    /** Updates that came after a missing one, by number. Empty means nothing is missing. */
    private final TreeMap<Long, Update> kept = new TreeMap<>();

    /** The only place that knows how the sides differ. */
    public MarketView() {
        books.put(Side.BUY, new TreeMap<>(Comparator.reverseOrder()));
        books.put(Side.SELL, new TreeMap<>());
    }

    public void on(Update update) {
        if (update.seq() <= last) return;
        if (!stale() && update.seq() == last + 1) apply(update);
        else kept.put(update.seq(), update);
    }

    /** True while an update is missing, which means the book can't be trusted. */
    public boolean stale() {
        return !kept.isEmpty();
    }

    /** Starts again from the exchange's whole book, then catches up with the updates we kept. */
    public void reset(Snapshot snapshot) {
        if (snapshot.seq() < last) return;
        load(Side.BUY, snapshot.bids());
        load(Side.SELL, snapshot.asks());
        last = snapshot.seq();
        kept.headMap(last, true).clear();
        while (kept.containsKey(last + 1)) apply(kept.remove(last + 1));
    }

    private void apply(Update update) {
        TreeMap<Integer, Integer> book = books.get(update.side());
        if (update.shares() == 0) book.remove(update.price());
        else book.put(update.price(), update.shares());
        last = update.seq();
    }

    private void load(Side side, List<PriceLevel> levels) {
        TreeMap<Integer, Integer> book = books.get(side);
        book.clear();
        for (PriceLevel level : levels) book.put(level.price(), level.shares());
    }

    public int bestBid() {
        return best(Side.BUY);
    }

    public int bestAsk() {
        return best(Side.SELL);
    }

    public List<PriceLevel> depth(Side side, int levels) {
        List<PriceLevel> result = new ArrayList<>();
        for (Map.Entry<Integer, Integer> e : books.get(side).entrySet()) {
            if (result.size() == levels) break;
            result.add(new PriceLevel(e.getKey(), e.getValue()));
        }
        return result;
    }

    private int best(Side side) {
        TreeMap<Integer, Integer> book = books.get(side);
        return book.isEmpty() ? 0 : book.firstKey();
    }
}
