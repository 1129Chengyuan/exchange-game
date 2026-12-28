import desk.*;
import java.util.*;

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
        List<Offer> offers = new ArrayList<>();
        Map<Integer, Double> perExpiry = new HashMap<>();
        double total = 0;
        for (Contract c : allowed) {
            Offer offer = offer(c, sharePrice);
            double have = owned(c) * offer.vega();
            total += have;
            perExpiry.merge(c.expiry(), have, Double::sum);
            if (offer.ask() > 0 && offer.volatility() <= limit) offers.add(offer);
        }
        offers.sort(Comparator.comparingDouble(Offer::volatility));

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
        // From here on, "not listed" and "nobody sells it" are the same: an empty Optional.
        Optional<OptionQuote> quote = Optional.ofNullable(quotes.quote(c)).filter(q -> q.ask() > 0);
        double volatility = quote.map(q -> model.volatility(c, sharePrice, q.ask())).orElse(limit);
        double vega = model.greeks(c, sharePrice, volatility).vega();
        return new Offer(c, volatility, vega, quote.map(OptionQuote::ask).orElse(0), quote.map(OptionQuote::askSize).orElse(0));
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
        double total = 0;
        for (Map.Entry<Contract, Integer> e : owned.entrySet()) total += e.getValue() * offer(e.getKey(), sharePrice).vega();
        return total;
    }
}
