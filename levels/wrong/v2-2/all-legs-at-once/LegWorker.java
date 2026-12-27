import desk.*;
import java.util.*;

/** Gets one package done, leg by leg. */
public class LegWorker {

    private final OptionPackage wanted;
    private final List<Leg> legs;
    private final Quotes quotes;
    private final PackagePricer pricer;

    private final int[] has;                                 // contracts traded, for each leg
    private final Map<Long, Integer> open = new HashMap<>(); // order id to leg, until the order is over
    private long nextId;
    private long cash;

    /** Order ids start at firstId and go up by 1. */
    public LegWorker(OptionPackage wanted, Quotes quotes, long firstId) {
        this.wanted = wanted;
        this.legs = wanted.legs();
        this.quotes = quotes;
        this.pricer = new PackagePricer(quotes);
        this.has = new int[legs.size()];
        this.nextId = firstId;
    }

    /** The orders to send now: missing legs first, otherwise the hardest leg of up to step new packages. */
    public List<OptionOrder> next(int step) {
        if (!open.isEmpty()) return List.of();
        if (begun() > complete()) return finish();
        int packages = Math.min(pricer.affordable(wanted), Math.min(step, wanted.count() - complete()));
        if (packages == 0) return List.of();
        List<OptionOrder> out = new ArrayList<>();
        for (int i = 0; i < legs.size(); i++) out.add(order(i, packages * legs.get(i).ratio()));
        return out;
    }

    /** One order for each leg that's behind the begun packages. */
    private List<OptionOrder> finish() {
        List<OptionOrder> out = new ArrayList<>();
        int target = begun();
        for (int i = 0; i < legs.size(); i++) {
            int missing = target * legs.get(i).ratio() - has[i];
            if (missing > 0 && price(legs.get(i)) > 0) out.add(order(i, missing));
        }
        return out;
    }

    private int hardest() {
        int best = 0;
        for (int i = 1; i < legs.size(); i++) {
            if (pricer.available(List.of(legs.get(i))) < pricer.available(List.of(legs.get(best)))) best = i;
        }
        return best;
    }

    private OptionOrder order(int i, int contracts) {
        Leg leg = legs.get(i);
        long id = nextId++;
        open.put(id, i);
        return new OptionOrder(id, leg.contract(), leg.side(), price(leg), contracts);
    }

    /** What this leg trades at now, or 0 if it can't. */
    private int price(Leg leg) {
        OptionQuote q = quotes.quote(leg.contract());
        if (q == null) return 0;
        return leg.side() == Side.BUY ? q.ask() : q.bid();
    }

    /** An answer about one of your orders. */
    public void on(OptionReport report) {
        switch (report) {
            case OptionReport.Fill f -> {
                int i = open.get(f.orderId());
                has[i] += f.contracts();
                long money = 100L * f.price() * f.contracts();
                cash += legs.get(i).side() == Side.BUY ? -money : money;
            }
            case OptionReport.Done d -> open.remove(d.orderId());
            case OptionReport.Refused r -> open.remove(r.orderId());
        }
    }

    /** Packages that have all their legs. */
    public int complete() {
        int least = Integer.MAX_VALUE;
        for (int i = 0; i < legs.size(); i++) least = Math.min(least, has[i] / legs.get(i).ratio());
        return least;
    }

    /** Packages for which any leg has a contract. */
    private int begun() {
        int most = 0;
        for (int i = 0; i < legs.size(); i++) {
            int ratio = legs.get(i).ratio();
            most = Math.max(most, (has[i] + ratio - 1) / ratio);
        }
        return most;
    }

    /** Money that came in minus money that went out, in cents. A contract covers 100 shares. */
    public long cash() {
        return cash;
    }

    /** Is every package complete, with no order waiting for an answer? */
    public boolean finished() {
        return open.isEmpty() && complete() == wanted.count();
    }
}
