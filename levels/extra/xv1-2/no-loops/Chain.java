import desk.*;
import java.util.*;
import java.util.stream.*;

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
        return Stream.of(calls, puts)
                .map(side -> side.getOrDefault(expiry, new TreeMap<>()))
                .flatMap(strikes -> Stream.of(strikes.floorKey(price), strikes.ceilingKey(price)))
                .filter(Objects::nonNull) // no strike on that side of the price
                .min(Comparator.<Integer>comparingInt(strike -> Math.abs(strike - price)).thenComparing(Comparator.naturalOrder()))
                .orElse(0);
    }

    /**
     * Quotes for up to count strikes at or below price, and up to count strikes above it.
     * Only this expiry and this right. Lowest strike first.
     */
    public List<OptionQuote> around(int expiry, Right right, int price, int count) {
        TreeMap<Integer, OptionQuote> strikes = strikes(right, expiry);
        List<OptionQuote> below = strikes.headMap(price, true).descendingMap().values().stream().limit(count).toList();
        List<OptionQuote> above = strikes.tailMap(price, false).values().stream().limit(count).toList();
        List<OptionQuote> out = new ArrayList<>(below.reversed()); // they came out highest first
        out.addAll(above);
        return out;
    }

    /** A new day. Contracts that expired before it are no longer listed. */
    public void today(int day) {
        calls.headMap(day).clear();
        puts.headMap(day).clear();
    }

    private TreeMap<Integer, TreeMap<Integer, OptionQuote>> side(Right right) {
        return right == Right.CALL ? calls : puts;
    }

    private TreeMap<Integer, OptionQuote> strikes(Right right, int expiry) {
        return side(right).getOrDefault(expiry, new TreeMap<>());
    }
}
