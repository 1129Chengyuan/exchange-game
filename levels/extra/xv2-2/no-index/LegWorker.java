import desk.*;
import java.util.*;

/** Gets one package done, leg by leg. */
public class LegWorker {

    /** One leg, and how many of its contracts have traded. */
    private static class Part {
        final Leg leg;
        int has;

        Part(Leg leg) {
            this.leg = leg;
        }

        /** Packages for which this leg has everything. */
        int complete() {
            return has / leg.ratio();
        }

        /** Packages for which this leg has at least one contract. */
        int begun() {
            return (has + leg.ratio() - 1) / leg.ratio();
        }

        int missing(int packages) {
            return packages * leg.ratio() - has;
        }
    }

    private final OptionPackage wanted;
    private final Quotes quotes;
    private final PackagePricer pricer;

    private final List<Part> parts;
    private final Map<Long, Part> open = new HashMap<>(); // by order id, until the order is over
    private long nextId;
    private long cash;

    /** Order ids start at firstId and go up by 1. */
    public LegWorker(OptionPackage wanted, Quotes quotes, long firstId) {
        this.wanted = wanted;
        this.quotes = quotes;
        this.pricer = new PackagePricer(quotes);
        this.parts = wanted.legs().stream().map(Part::new).toList();
        this.nextId = firstId;
    }

    /** The orders to send now: missing legs first, otherwise the hardest leg of up to step new packages. */
    public List<OptionOrder> next(int step) {
        if (!open.isEmpty()) return List.of();
        if (begun() > complete()) return finish();
        int packages = Math.min(pricer.affordable(wanted), Math.min(step, wanted.count() - complete()));
        if (packages == 0) return List.of();
        Part hardest = hardest();
        return List.of(order(hardest, packages * hardest.leg.ratio()));
    }

    /** One order for each leg that's behind the begun packages. */
    private List<OptionOrder> finish() {
        List<OptionOrder> out = new ArrayList<>();
        int target = begun();
        for (Part part : parts) {
            int missing = part.missing(target);
            if (missing > 0 && price(part.leg) > 0) out.add(order(part, missing));
        }
        return out;
    }

    /** The leg whose shown size allows the fewest packages. min keeps the first of equals. */
    private Part hardest() {
        return Collections.min(parts, Comparator.comparingInt(part -> pricer.available(List.of(part.leg))));
    }

    private OptionOrder order(Part part, int contracts) {
        long id = nextId++;
        open.put(id, part);
        return new OptionOrder(id, part.leg.contract(), part.leg.side(), price(part.leg), contracts);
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
                Part part = open.get(f.orderId());
                part.has += f.contracts();
                long money = 100L * f.price() * f.contracts();
                cash += part.leg.side() == Side.BUY ? -money : money;
            }
            case OptionReport.Done d -> open.remove(d.orderId());
            case OptionReport.Refused r -> open.remove(r.orderId());
        }
    }

    /** Packages that have all their legs. */
    public int complete() {
        return parts.stream().mapToInt(Part::complete).min().orElse(0);
    }

    /** Packages for which any leg has a contract. */
    private int begun() {
        return parts.stream().mapToInt(Part::begun).max().orElse(0);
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
