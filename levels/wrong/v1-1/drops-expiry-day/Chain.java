import desk.*;
import java.util.*;

/** Every option on one stock, with its newest prices. */
public class Chain {

    /** Expiry, then strike, then the newest quote. */
    private final TreeMap<Integer, TreeMap<Integer, OptionQuote>> calls = new TreeMap<>();
    private final TreeMap<Integer, TreeMap<Integer, OptionQuote>> puts = new TreeMap<>();

    /** New prices for quote.contract(). They replace its earlier ones. */
    public void on(OptionQuote quote) {
        Contract c = quote.contract();
        side(c.right()).computeIfAbsent(c.expiry(), e -> new TreeMap<>()).put(c.strike(), quote);
    }

    /** The newest quote of this contract, or null if it isn't listed. */
    public OptionQuote quote(Contract contract) {
        return strikes(contract.right(), contract.expiry()).get(contract.strike());
    }

    /** Each expiry with at least one listed contract, once, earliest first. */
    public List<Integer> expiries() {
        Set<Integer> all = new TreeSet<>(calls.keySet());
        all.addAll(puts.keySet());
        return new ArrayList<>(all);
    }

    /** The strike closest to price, among calls and puts. The lower one if two are equally close. 0 if none. */
    public int nearestStrike(int expiry, int price) {
        int best = 0;
        for (Right right : Right.values()) {
            TreeMap<Integer, OptionQuote> strikes = strikes(right, expiry);
            best = closer(best, strikes.floorKey(price), price);
            best = closer(best, strikes.ceilingKey(price), price);
        }
        return best;
    }

    private static int closer(int best, Integer strike, int price) {
        if (strike == null) return best;
        if (best == 0) return strike;
        int gap = Math.abs(strike - price) - Math.abs(best - price);
        return gap < 0 || gap == 0 && strike < best ? strike : best;
    }

    /**
     * Quotes for up to count strikes at or below price, and up to count strikes above it.
     * Only this expiry and this right. Lowest strike first.
     */
    public List<OptionQuote> around(int expiry, Right right, int price, int count) {
        TreeMap<Integer, OptionQuote> strikes = strikes(right, expiry);
        List<OptionQuote> out = new ArrayList<>();
        int below = 0;
        for (OptionQuote q : strikes.headMap(price, true).descendingMap().values()) {
            if (below++ == count) break;
            out.addFirst(q);
        }
        int above = 0;
        for (OptionQuote q : strikes.tailMap(price, false).values()) {
            if (above++ == count) break;
            out.add(q);
        }
        return out;
    }

    /** A new day. Contracts that expired before it are no longer listed. */
    public void today(int day) {
        calls.headMap(day, true).clear();
        puts.headMap(day, true).clear();
    }

    private TreeMap<Integer, TreeMap<Integer, OptionQuote>> side(Right right) {
        return right == Right.CALL ? calls : puts;
    }

    private TreeMap<Integer, OptionQuote> strikes(Right right, int expiry) {
        return side(right).getOrDefault(expiry, new TreeMap<>());
    }
}
