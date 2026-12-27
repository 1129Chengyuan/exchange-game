import desk.*;
import java.util.*;

/** Correct, but it sorts every price again after each update. */
public class MarketView {
    private final List<PriceLevel> bids = new ArrayList<>(), asks = new ArrayList<>();
    private final TreeMap<Long, Update> kept = new TreeMap<>();
    private long last;

    public void on(Update u) {
        if (u.seq() <= last) return;
        if (!stale() && u.seq() == last + 1) apply(u); else kept.put(u.seq(), u);
    }
    public boolean stale() { return !kept.isEmpty(); }
    public void reset(Snapshot s) {
        if (s.seq() < last) return;
        bids.clear(); bids.addAll(s.bids());
        asks.clear(); asks.addAll(s.asks());
        last = s.seq();
        kept.headMap(last, true).clear();
        while (kept.containsKey(last + 1)) apply(kept.remove(last + 1));
    }
    private void apply(Update u) {
        List<PriceLevel> book = u.side() == Side.BUY ? bids : asks;
        book.removeIf(l -> l.price() == u.price());
        if (u.shares() > 0) book.add(new PriceLevel(u.price(), u.shares()));
        bids.sort(Comparator.comparingInt(PriceLevel::price).reversed());
        asks.sort(Comparator.comparingInt(PriceLevel::price));
        last = u.seq();
    }
    public int bestBid() { return bids.isEmpty() ? 0 : bids.getFirst().price(); }
    public int bestAsk() { return asks.isEmpty() ? 0 : asks.getFirst().price(); }
    public List<PriceLevel> depth(Side side, int n) {
        List<PriceLevel> book = side == Side.BUY ? bids : asks;
        return new ArrayList<>(book.subList(0, Math.min(n, book.size())));
    }
}
