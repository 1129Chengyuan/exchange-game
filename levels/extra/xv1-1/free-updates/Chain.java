import desk.*;
import java.util.*;

/** Every option on one stock, with its newest prices. */
public class Chain {

    /** Calls before puts, then by expiry, then by strike. So one expiry's calls sit next to each other, lowest strike first. */
    private static final Comparator<Contract> ORDER = Comparator.comparing(Contract::right)
            .thenComparingInt(Contract::expiry)
            .thenComparingInt(Contract::strike);

    /** The contract is the key. It already exists, so a new price creates nothing. */
    private final TreeMap<Contract, OptionQuote> quotes = new TreeMap<>(ORDER);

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
        for (Right right : Right.values()) {
            Contract at = place(expiry, right, price);
            best = closer(best, quotes.floorKey(at), at);
            best = closer(best, quotes.ceilingKey(at), at);
        }
        return best;
    }

    /** The better of a strike and a contract next to the place we want. That one may belong to another expiry or right. */
    private static int closer(int best, Contract c, Contract at) {
        if (c == null || c.expiry() != at.expiry() || c.right() != at.right()) return best;
        if (best == 0) return c.strike();
        int gap = Math.abs(c.strike() - at.strike()) - Math.abs(best - at.strike());
        return gap < 0 || gap == 0 && c.strike() < best ? c.strike() : best;
    }

    /**
     * Quotes for up to count strikes at or below price, and up to count strikes above it.
     * Only this expiry and this right. Lowest strike first.
     */
    public List<OptionQuote> around(int expiry, Right right, int price, int count) {
        Contract from = place(expiry, right, 0), at = place(expiry, right, price), to = place(expiry, right, Integer.MAX_VALUE);
        List<OptionQuote> out = new ArrayList<>();
        int below = 0;
        for (OptionQuote q : quotes.subMap(from, true, at, true).descendingMap().values()) {
            if (below++ == count) break;
            out.addFirst(q);
        }
        int above = 0;
        for (OptionQuote q : quotes.subMap(at, false, to, true).values()) {
            if (above++ == count) break;
            out.add(q);
        }
        return out;
    }

    /** A new day. Contracts that expired before it are no longer listed. */
    public void today(int day) {
        quotes.keySet().removeIf(c -> c.expiry() < day);
    }

    /** A contract to search with. The order ignores the stock, so it can be empty. */
    private static Contract place(int expiry, Right right, int strike) {
        return new Contract("", expiry, strike, right);
    }
}
