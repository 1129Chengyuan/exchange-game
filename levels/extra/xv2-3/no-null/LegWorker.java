import desk.*;
import java.util.*;
import java.util.stream.*;

/** Gets one package done, leg by leg. */
public class LegWorker {

    private final OptionPackage wanted;
    private final List<Leg> legs;
    private final Quotes quotes;
    private final PackagePricer pricer;

    private final int[] has;                                 // contracts traded, for each leg
    private final Map<Long, Step> open = new HashMap<>();    // by order id, until the order is over
    private long nextId;
    private long cash;
    private boolean gaveUp;

    /** One order to send. back is true if it gives contracts back instead of adding to the package. */
    private record Step(int leg, Side side, int price, int contracts, boolean back) {}

    /** One way out of an uneven package. worth is what it leaves us with, in cents for one share. */
    private record Plan(List<Step> steps, long worth, boolean undo) {}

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
        if (gaveUp) return List.of();
        int packages = Math.min(pricer.affordable(wanted), Math.min(step, wanted.count() - complete()));
        if (packages == 0) return List.of();
        int leg = hardest();
        return send(step(leg, packages * legs.get(leg).ratio(), false).stream());
    }

    /** One order for each leg that's behind the begun packages, if it can trade now. */
    private List<OptionOrder> finish() {
        return send(IntStream.range(0, has.length)
                .filter(i -> missing(i) > 0)
                .mapToObj(i -> step(i, missing(i), false))
                .flatMap(Optional::stream));
    }

    /**
     * The legs have been uneven for too long. Returns the orders that finish the begun packages,
     * or the ones that undo them, whichever leaves us with more at the prices shown now.
     */
    public List<OptionOrder> repair() {
        if (!open.isEmpty() || begun() == complete()) return List.of();
        // An impossible plan is empty and drops out. On a tie, max keeps the first, which is to finish.
        Optional<Plan> best = Stream.of(plan(false), plan(true))
                .flatMap(Optional::stream)
                .max(Comparator.comparingLong(Plan::worth));
        if (best.isEmpty()) return List.of();
        if (best.get().undo()) gaveUp = true;
        return send(best.get().steps().stream());
    }

    /** The trades that finish or undo every begun package, or empty if one of them can't be done now. */
    private Optional<Plan> plan(boolean undo) {
        List<Step> steps = new ArrayList<>();
        long worth = undo ? 0 : (long) (begun() - complete()) * wanted.limit();
        for (int i = 0; i < has.length; i++) {
            int contracts = undo ? extra(i) : missing(i);
            if (contracts == 0) continue;
            Optional<Step> step = step(i, contracts, undo);
            if (step.isEmpty()) return Optional.empty();
            steps.add(step.get());
            long money = (long) step.get().price() * contracts;
            worth += step.get().side() == Side.BUY ? -money : money;
        }
        return Optional.of(new Plan(steps, worth, undo));
    }

    /** What a leg still needs for the begun packages. */
    private int missing(int leg) {
        return begun() * legs.get(leg).ratio() - has[leg];
    }

    /** What a leg has beyond the complete packages. */
    private int extra(int leg) {
        return has[leg] - complete() * legs.get(leg).ratio();
    }

    /** A trade in this leg at the price shown now, or empty if nobody is there. */
    private Optional<Step> step(int leg, int contracts, boolean back) {
        Side own = legs.get(leg).side();
        Side side = back ? own.other() : own;
        return Optional.ofNullable(quotes.quote(legs.get(leg).contract()))
                .map(q -> side == Side.BUY ? q.ask() : q.bid())
                .filter(price -> price > 0)
                .map(price -> new Step(leg, side, price, contracts, back));
    }

    /** Gives each step an order id and remembers it until the order is over. */
    private List<OptionOrder> send(Stream<Step> steps) {
        return steps.map(step -> {
            long id = nextId++;
            open.put(id, step);
            return new OptionOrder(id, legs.get(step.leg()).contract(), step.side(), step.price(), step.contracts());
        }).toList();
    }

    private int hardest() {
        int best = 0;
        for (int i = 1; i < legs.size(); i++) {
            if (pricer.available(List.of(legs.get(i))) < pricer.available(List.of(legs.get(best)))) best = i;
        }
        return best;
    }

    /** An answer about one of your orders. */
    public void on(OptionReport report) {
        switch (report) {
            case OptionReport.Fill f -> {
                Step sent = open.get(f.orderId());
                has[sent.leg()] += sent.back() ? -f.contracts() : f.contracts();
                long money = 100L * f.price() * f.contracts();
                cash += sent.side() == Side.BUY ? -money : money;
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

    /** Is there nothing left to do? Either every package is complete, or we gave up on the rest. */
    public boolean finished() {
        return open.isEmpty() && begun() == complete() && (gaveUp || complete() == wanted.count());
    }
}
