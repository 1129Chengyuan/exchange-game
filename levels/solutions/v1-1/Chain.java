import desk.*;
import java.util.*;

/** Every option on one stock, with its newest prices. */
public class Chain {

    private final Map<Contract, OptionQuote> quotes = new HashMap<>();

    /** New prices for quote.contract(). They replace its earlier ones. */
    public void on(OptionQuote quote) {
        quotes.put(quote.contract(), quote);
    }

    /** The newest quote of this contract, or null if it isn't listed. */
    public OptionQuote quote(Contract contract) {
        return quotes.get(contract);
    }

    /** Each expiry with at least one listed contract, once, earliest first. */
    public List<Integer> expiries() {
        Set<Integer> all = new TreeSet<>();
        for (Contract c : quotes.keySet()) all.add(c.expiry());
        return new ArrayList<>(all);
    }

    /** The strike closest to price, among calls and puts. The lower one if two are equally close. 0 if none. */
    public int nearestStrike(int expiry, int price) {
        int best = 0;
        for (Contract c : quotes.keySet()) {
            if (c.expiry() != expiry) continue;
            int gap = Math.abs(c.strike() - price), bestGap = Math.abs(best - price);
            if (best == 0 || gap < bestGap || gap == bestGap && c.strike() < best) best = c.strike();
        }
        return best;
    }

    /**
     * Quotes for up to count strikes at or below price, and up to count strikes above it.
     * Only this expiry and this right. Lowest strike first.
     */
    public List<OptionQuote> around(int expiry, Right right, int price, int count) {
        List<OptionQuote> found = new ArrayList<>();
        for (OptionQuote q : quotes.values()) {
            if (q.contract().expiry() == expiry && q.contract().right() == right) found.add(q);
        }
        found.sort(Comparator.comparingInt(q -> q.contract().strike()));
        int above = 0; // the position of the first strike above price
        while (above < found.size() && found.get(above).contract().strike() <= price) above++;
        return new ArrayList<>(found.subList(Math.max(0, above - count), Math.min(found.size(), above + count)));
    }

    /** A new day. Contracts that expired before it are no longer listed. */
    public void today(int day) {
        quotes.keySet().removeIf(c -> c.expiry() < day);
    }
}
