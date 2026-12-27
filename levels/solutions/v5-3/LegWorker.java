import desk.*;
import java.util.*;

/** Gets one package done, leg by leg. */
public class LegWorker {

    private final OptionPackage wanted;
    private final List<Leg> legs;
    private final Quotes quotes;
    private final PackagePricer pricer;

    private final int[] has;                                 // contracts traded, for each leg
    private final Map<Long, Sent> open = new HashMap<>();    // by order id, until the order is over
    private long nextId;
    private long cash;
    private boolean gaveUp;

    /** sign is 1 for an order that builds the package, and -1 for one that gives contracts back. */
    private record Sent(int leg, Side side, int sign) {}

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
        return List.of(order(leg, 1, packages * legs.get(leg).ratio()));
    }

    /** One order for each leg that's behind the begun packages. */
    private List<OptionOrder> finish() {
        return orders(missing(), 1);
    }

    /**
     * The legs have been uneven for too long. Returns the orders that finish the begun packages,
     * or the ones that undo them, whichever leaves us with more at the prices shown now.
     */
    public List<OptionOrder> repair() {
        if (!open.isEmpty() || begun() == complete()) return List.of();
        Long finish = money(missing(), 1);
        Long undo = money(extra(), -1);
        if (finish != null) finish += (long) (begun() - complete()) * wanted.limit();
        if (finish == null && undo == null) return List.of();
        if (undo == null || finish != null && finish >= undo) return finish();
        gaveUp = true;
        return orders(extra(), -1);
    }

    /** What each leg still needs for the begun packages. */
    private int[] missing() {
        int[] out = new int[has.length];
        for (int i = 0; i < out.length; i++) out[i] = begun() * legs.get(i).ratio() - has[i];
        return out;
    }

    /** What each leg has beyond the complete packages. */
    private int[] extra() {
        int[] out = new int[has.length];
        for (int i = 0; i < out.length; i++) out[i] = has[i] - complete() * legs.get(i).ratio();
        return out;
    }

    /** What these trades bring in now, below 0 if we pay. null if one of them can't trade. */
    private Long money(int[] contracts, int sign) {
        long total = 0;
        for (int i = 0; i < contracts.length; i++) {
            if (contracts[i] == 0) continue;
            Side side = side(i, sign);
            int price = price(legs.get(i).contract(), side);
            if (price == 0) return null;
            total += (side == Side.BUY ? -1L : 1L) * price * contracts[i];
        }
        return total;
    }

    private List<OptionOrder> orders(int[] contracts, int sign) {
        List<OptionOrder> out = new ArrayList<>();
        for (int i = 0; i < contracts.length; i++) {
            if (contracts[i] > 0 && price(legs.get(i).contract(), side(i, sign)) > 0) out.add(order(i, sign, contracts[i]));
        }
        return out;
    }

    /** The leg's own side, or the opposite one to give contracts back. */
    private Side side(int leg, int sign) {
        return (legs.get(leg).side() == Side.BUY) == (sign > 0) ? Side.BUY : Side.SELL;
    }

    private int hardest() {
        int best = 0;
        for (int i = 1; i < legs.size(); i++) {
            if (pricer.available(List.of(legs.get(i))) < pricer.available(List.of(legs.get(best)))) best = i;
        }
        return best;
    }

    private OptionOrder order(int leg, int sign, int contracts) {
        Contract contract = legs.get(leg).contract();
        Side side = side(leg, sign);
        long id = nextId++;
        open.put(id, new Sent(leg, side, sign));
        return new OptionOrder(id, contract, side, price(contract, side), contracts);
    }

    /** What this contract trades at now, or 0 if it can't. */
    private int price(Contract contract, Side side) {
        OptionQuote q = quotes.quote(contract);
        if (q == null) return 0;
        return side == Side.BUY ? q.ask() : q.bid();
    }

    /** An answer about one of your orders. */
    public void on(OptionReport report) {
        switch (report) {
            case OptionReport.Fill f -> {
                Sent sent = open.get(f.orderId());
                has[sent.leg()] += sent.sign() * f.contracts();
                long money = 100L * f.price() * f.contracts();
                cash += sent.side() == Side.BUY ? -money : money;
            }
            case OptionReport.Done d -> open.remove(d.orderId());
            case OptionReport.Refused r -> open.remove(r.orderId());
        }
    }

    /** Does every leg have exactly what the complete packages need? */
    public boolean even() {
        return begun() == complete();
    }

    /** After a restart: this order was sent before. If it gave contracts back, we had given up. */
    public void resume(OptionOrder order) {
        for (int i = 0; i < legs.size(); i++) {
            Leg leg = legs.get(i);
            if (!leg.contract().equals(order.contract())) continue;
            boolean undo = leg.side() != order.side();
            gaveUp |= undo;
            open.put(order.id(), new Sent(i, order.side(), undo ? -1 : 1));
        }
        nextId = Math.max(nextId, order.id() + 1);
    }

    /** From now on, only finish or undo what was begun. */
    public void startNothingNew() {
        gaveUp = true;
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
