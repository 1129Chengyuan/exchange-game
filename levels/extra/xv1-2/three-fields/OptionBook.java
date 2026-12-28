import desk.*;
import java.util.*;

/** What the fund owns and owes, and how much it has made. Money is in cents. */
public class OptionBook {

    private static final int SHARES = 100; // in one contract

    private static final Comparator<Contract> ORDER = Comparator.comparing(Contract::stock)
            .thenComparingInt(Contract::expiry)
            .thenComparingInt(Contract::strike)
            .thenComparing(Contract::right);

    /** What we know about one contract. It never changes: a trade makes a new one, which takes its place in the map. */
    private record Holding(int position, double average, int mark) {

        Holding marked(int price) {
            return new Holding(position, average, price);
        }

        Holding traded(int change, int price) {
            return new Holding(position + change, averageAfter(change, price), price);
        }

        private double averageAfter(int change, int price) {
            int after = position + change;
            if (after == 0) return 0;
            if (Integer.signum(position) * Integer.signum(change) >= 0) {
                return (average * Math.abs(position) + (double) price * Math.abs(change)) / Math.abs(after);
            }
            return Integer.signum(after) == Integer.signum(position) ? average : price;
        }

        /** The profit from the contracts this trade closes. 0 if it closes none. */
        double profitFrom(int change, int price) {
            if (Integer.signum(position) * Integer.signum(change) >= 0) return 0;
            int closed = Math.min(Math.abs(position), Math.abs(change));
            return (price - average) * SHARES * closed * Integer.signum(position);
        }

        long worth() {
            return (long) position * mark * SHARES;
        }
    }

    /** For a contract we never heard of, so that nobody has to check for null. */
    private static final Holding NONE = new Holding(0, 0, 0);

    private final Map<Contract, Holding> holdings = new HashMap<>();
    private long cash;
    private double realized;

    /** We bought or sold this many contracts. price is for one share, and a contract covers 100. */
    public void trade(Contract contract, Side side, int price, int contracts) {
        int change = side == Side.BUY ? contracts : -contracts;
        cash -= (long) change * price * SHARES;
        Holding before = holding(contract);
        realized += before.profitFrom(change, price);
        holdings.put(contract, before.traded(change, price));
    }

    /** The contract's newest price. Nothing was traded. */
    public void mark(Contract contract, int price) {
        holdings.put(contract, holding(contract).marked(price));
    }

    /** How many we own. Below 0 if we're short, 0 if we never traded it. */
    public int position(Contract contract) {
        return holding(contract).position();
    }

    /** The average price of the position we have now. 0 if there is none. */
    public double averagePrice(Contract contract) {
        return holding(contract).average();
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
        for (Holding h : holdings.values()) total += h.worth();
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

    private Holding holding(Contract contract) {
        return holdings.getOrDefault(contract, NONE);
    }
}
