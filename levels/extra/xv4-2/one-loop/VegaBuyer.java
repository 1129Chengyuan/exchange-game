import desk.*;
import java.util.*;
import java.util.stream.*;

/** Buys options until a rise in volatility by one point earns us the target. */
public class VegaBuyer {

    /** Something we could buy now. vega is for one contract. */
    private record Offer(Contract contract, double volatility, double vega, int ask, int size) {}

    private final Model model;
    private final Quotes quotes;
    private final List<Contract> allowed;
    private final double target;
    private final double limit;
    private final double maxPerExpiry;
    private final Map<Contract, Integer> owned = new HashMap<>();
    private final Map<Long, Contract> open = new HashMap<>(); // by order id, until the order is over
    private long nextId;

    /**
     * target: the vega we want in total, in dollars.
     * limit: the most volatility we pay, in points.
     * maxPerExpiry: the most vega from contracts with the same expiry.
     */
    public VegaBuyer(Model model, Quotes quotes, List<Contract> allowed, double target, double limit, double maxPerExpiry, long firstId) {
        this.model = model;
        this.quotes = quotes;
        this.allowed = allowed;
        this.target = target;
        this.limit = limit;
        this.maxPerExpiry = maxPerExpiry;
        this.nextId = firstId;
    }

    /** The orders to send now, cheapest volatility first. Empty while an order isn't over yet. */
    public List<OptionOrder> next(int sharePrice) {
        if (!open.isEmpty()) return List.of();
        List<Offer> all = allowed.stream().map(c -> offer(c, sharePrice)).toList();
        double total = all.stream().mapToDouble(this::ownedVega).sum();
        Map<Integer, Double> perExpiry = all.stream()
            .collect(Collectors.groupingBy(o -> o.contract().expiry(), HashMap::new, Collectors.summingDouble(this::ownedVega)));
        List<Offer> offers = all.stream()
            .filter(o -> o.ask() > 0 && o.volatility() <= limit)
            .sorted(Comparator.comparingDouble(Offer::volatility))
            .toList();

        // What we buy depends on what we chose before, so this stays a loop.
        List<OptionOrder> out = new ArrayList<>();
        for (Offer offer : offers) {
            int expiry = offer.contract().expiry();
            double room = Math.min(target - total, maxPerExpiry - perExpiry.get(expiry));
            int count = (int) Math.min(offer.size(), Math.floor(room / offer.vega()));
            if (count < 1) continue;
            total += count * offer.vega();
            perExpiry.merge(expiry, count * offer.vega(), Double::sum);
            long id = nextId++;
            open.put(id, offer.contract());
            out.add(new OptionOrder(id, offer.contract(), Side.BUY, offer.ask(), count));
        }
        return out;
    }

    /** What the market says about this contract. An ask of 0 means that nobody sells it. */
    private Offer offer(Contract c, int sharePrice) {
        OptionQuote q = quotes.quote(c);
        int ask = q == null ? 0 : q.ask();
        double volatility = ask == 0 ? limit : model.volatility(c, sharePrice, ask);
        return new Offer(c, volatility, model.greeks(c, sharePrice, volatility).vega(), ask, q == null ? 0 : q.askSize());
    }

    /** The vega of what we already have of this contract. */
    private double ownedVega(Offer offer) {
        return owned(offer.contract()) * offer.vega();
    }

    /** An answer about one of your orders. */
    public void on(OptionReport report) {
        switch (report) {
            case OptionReport.Fill f -> owned.merge(open.get(f.orderId()), f.contracts(), Integer::sum);
            case OptionReport.Done d -> open.remove(d.orderId());
            case OptionReport.Refused r -> open.remove(r.orderId());
        }
    }

    /** How many of this contract we've bought. */
    public int owned(Contract contract) {
        return owned.getOrDefault(contract, 0);
    }

    /** The vega of everything we've bought, at the newest quotes. */
    public double vega(int sharePrice) {
        return owned.keySet().stream().mapToDouble(c -> ownedVega(offer(c, sharePrice))).sum();
    }
}
