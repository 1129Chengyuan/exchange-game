import desk.*;
import java.util.*;

/** What the fund owns and owes, and how much it has made. Money is in cents. */
public class OptionBook {

    private static final int SHARES = 100; // in one contract

    private static final Comparator<Contract> ORDER = Comparator.comparing(Contract::stock)
            .thenComparingInt(Contract::expiry)
            .thenComparingInt(Contract::strike)
            .thenComparing(Contract::right);

    private static class Holding {
        int position;
        double average;
        int mark;
    }

    private final Map<Contract, Holding> holdings = new HashMap<>();
    private long cash;
    private double realized;
    private final Map<String, Integer> shares = new HashMap<>();
    private final Map<String, Integer> sharePrices = new HashMap<>();

    /** We bought or sold this many contracts. price is for one share, and a contract covers 100. */
    public void trade(Contract contract, Side side, int price, int contracts) {
        int change = side == Side.BUY ? contracts : -contracts;
        cash -= (long) change * price * SHARES;
        move(contract, change, price);
        mark(contract, price);
    }

    /** Changes a position, its average, and the realized profit, but not the cash. */
    private void move(Contract contract, int change, int price) {
        Holding h = holding(contract);
        int before = h.position;
        int after = before + change;
        if (Integer.signum(before) * Integer.signum(change) >= 0) {
            h.average = (h.average * Math.abs(before) + (double) price * Math.abs(change)) / Math.abs(after);
        } else {
            int closed = Math.min(Math.abs(before), Math.abs(change));
            realized += (price - h.average) * SHARES * closed * Integer.signum(before);
            if (after == 0) h.average = 0;
            else if (Integer.signum(after) != Integer.signum(before)) h.average = price;
        }
        h.position = after;
    }

    /** The contract's newest price. Nothing was traded. */
    public void mark(Contract contract, int price) {
        holding(contract).mark = price;
    }

    /** How many we own. Below 0 if we're short, 0 if we never traded it. */
    public int position(Contract contract) {
        Holding h = holdings.get(contract);
        return h == null ? 0 : h.position;
    }

    /** The average price of the position we have now. 0 if there is none. */
    public double averagePrice(Contract contract) {
        Holding h = holdings.get(contract);
        return h == null ? 0 : h.average;
    }

    /** Money that came in minus money that went out, in cents. */
    public long cash() {
        return cash;
    }

    /** Profit from contracts that were closed, in cents. */
    public double realized() {
        return realized;
    }

    /** cash() plus what everything we own is worth at the newest prices, in cents. */
    public long profit() {
        long total = cash;
        for (Holding h : holdings.values()) total += (long) h.position * h.mark * SHARES;
        for (String stock : shares.keySet()) total += (long) shares(stock) * sharePrices.get(stock);
        return total;
    }

    /** Contracts with a position, by stock, expiry, strike, then call before put. */
    public List<Contract> held() {
        List<Contract> out = new ArrayList<>();
        for (Contract c : holdings.keySet()) {
            if (position(c) != 0) out.add(c);
        }
        out.sort(ORDER);
        return out;
    }

    /** The newest price of one share of this stock, in cents. */
    public void sharePrice(String stock, int price) {
        sharePrices.put(stock, price);
    }

    /** Shares we own from settled options. Below 0 if we gave shares we didn't have. */
    public int shares(String stock) {
        return shares.getOrDefault(stock, 0);
    }

    /**
     * The market closed on this day at this share price. Settles what we hold in this stock with an
     * expiry on or before the day. Returns the share trades it caused, in the order of held().
     */
    public List<Delivery> expire(String stock, int day, int close) {
        sharePrice(stock, close);
        List<Delivery> out = new ArrayList<>();
        for (Contract c : held()) {
            if (!c.stock().equals(stock) || c.expiry() > day) continue;
            int position = position(c);
            int worth = Math.max(0, c.right() == Right.CALL ? close - c.strike() : c.strike() - close);
            move(c, -position, worth);
            if (worth > 0) out.add(deliver(c, position));
        }
        // Also those closed earlier, which held() leaves out. Nobody asks for them again, and a map never forgets by itself.
        holdings.keySet().removeIf(c -> c.stock().equals(stock) && c.expiry() <= day);
        return out;
    }

    /** Trades the shares at the strike. A long call and a short put both end in buying. */
    private Delivery deliver(Contract c, int position) {
        boolean buy = (c.right() == Right.CALL) == (position > 0);
        int count = Math.abs(position) * SHARES;
        shares.merge(c.stock(), buy ? count : -count, Integer::sum);
        cash += (buy ? -1L : 1L) * count * c.strike();
        return new Delivery(c.stock(), buy ? Side.BUY : Side.SELL, c.strike(), count);
    }

    private Holding holding(Contract contract) {
        return holdings.computeIfAbsent(contract, c -> new Holding());
    }
}
