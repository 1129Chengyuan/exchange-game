import desk.*;
import java.util.*;

/** Turns the prices of single options into one price for a package. */
public class PackagePricer {

    private final Quotes quotes;

    /** quotes gives the newest quote of a contract, or null if it isn't listed. */
    public PackagePricer(Quotes quotes) {
        this.quotes = quotes;
    }

    /** What one package costs now. Below 0 if we get money. null if a leg can't trade now. */
    public Integer cost(List<Leg> legs) {
        int total = 0;
        for (Leg leg : legs) {
            int price = price(leg);
            if (price == 0) return null;
            total += sign(leg) * price * leg.ratio();
        }
        return total;
    }

    /** The cost with every leg at the middle of its quote. null if a leg has no bid or no ask. */
    public Double middle(List<Leg> legs) {
        double total = 0;
        for (Leg leg : legs) {
            OptionQuote q = quotes.quote(leg.contract());
            if (q == null || q.bid() == 0 || q.ask() == 0) return null;
            total += sign(leg) * (q.bid() + q.ask()) / 2.0 * leg.ratio();
        }
        return total;
    }

    /** How many whole packages the shown sizes allow. 0 if a leg can't trade now. */
    public int available(List<Leg> legs) {
        int least = Integer.MAX_VALUE;
        for (Leg leg : legs) {
            if (price(leg) == 0) return 0;
            OptionQuote q = quotes.quote(leg.contract());
            int size = leg.side() == Side.BUY ? q.askSize() : q.bidSize();
            least = Math.min(least, size / leg.ratio());
        }
        return least;
    }

    /** How many packages to trade now, within the count and the limit. */
    public int affordable(OptionPackage wanted) {
        Integer cost = cost(wanted.legs());
        if (cost == null || cost > wanted.limit()) return 0;
        return Math.min(wanted.count(), available(wanted.legs()));
    }

    /** The legs of a package that does both. Contracts that end at 0 are left out. */
    public List<Leg> combine(List<Leg> first, List<Leg> second) {
        Map<Contract, Integer> total = new LinkedHashMap<>();
        for (Leg leg : first) total.merge(leg.contract(), sign(leg) * leg.ratio(), Integer::sum);
        for (Leg leg : second) total.merge(leg.contract(), sign(leg) * leg.ratio(), Integer::sum);
        List<Leg> out = new ArrayList<>();
        for (Map.Entry<Contract, Integer> e : total.entrySet()) {
            int n = e.getValue();
            if (n != 0) out.add(new Leg(e.getKey(), n > 0 ? Side.BUY : Side.SELL, Math.abs(n)));
        }
        return out;
    }

    /** What we pay or get for one contract of this leg, or 0 if it can't trade now. */
    private int price(Leg leg) {
        OptionQuote q = quotes.quote(leg.contract());
        if (q == null) return 0;
        return leg.side() == Side.BUY ? q.ask() : q.bid();
    }

    private static int sign(Leg leg) {
        return leg.side() == Side.BUY ? 1 : -1;
    }
}
