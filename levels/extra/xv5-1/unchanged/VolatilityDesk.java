import desk.*;
import java.util.*;

/** Runs the whole desk: requests, option orders, and hedges. Everything you've built meets here. */
public class VolatilityDesk {

    private static final long IDS_PER_WORKER = 1_000_000;

    /** What the numbers of a contract were worked out from. */
    private record Seen(OptionQuote quote, int sharePrice) {}

    private final DeskRules rules;
    private final Model model;
    private final Chain chain = new Chain();
    private final OptionBook book = new OptionBook();
    private final Exposure exposure;
    private final Hedger hedger;
    private final ScenarioGate gate;
    private final List<LegWorker> workers = new ArrayList<>();
    private final Map<Long, OptionOrder> orders = new HashMap<>();
    private final Map<Contract, Integer> middles = new HashMap<>(); // from the newest quotes with both sides
    private final Map<Contract, Seen> seen = new HashMap<>();
    private int shareBid;
    private int shareAsk;
    private long hedgeCash;

    public VolatilityDesk(DeskRules rules, Model model) {
        this.rules = rules;
        this.model = model;
        this.exposure = new Exposure(model);
        this.hedger = new Hedger(rules.stock(), rules.band(), rules.lot(), rules.maxShares(), 1);
        this.gate = new ScenarioGate(model, rules.scenarios(), rules.maxLoss());
    }

    private int sharePrice() {
        return (shareBid + shareAsk) / 2;
    }

    /** The newest prices of one share, in cents. */
    public void onShares(int bid, int ask) {
        shareBid = bid;
        shareAsk = ask;
        exposure.sharePrice(rules.stock(), sharePrice());
        gate.sharePrice(rules.stock(), sharePrice());
    }

    /** The newest prices of one option. */
    public void onQuote(OptionQuote quote) {
        Seen now = new Seen(quote, sharePrice());
        if (now.equals(seen.put(quote.contract(), now))) return; // nothing new, so every part already knows
        chain.on(quote);
        if (quote.bid() == 0 || quote.ask() == 0) return;
        Contract c = quote.contract();
        int middle = (quote.bid() + quote.ask()) / 2;
        double volatility = model.volatility(c, sharePrice(), middle);
        middles.put(c, middle);
        book.mark(c, middle);
        exposure.volatility(c, volatility);
        gate.volatility(c, volatility);
    }

    /** May we do this? If the answer is yes, it's our job to get it. */
    public Verdict request(OptionPackage wanted) {
        Verdict verdict = gate.check(wanted);
        if (!verdict.allowed()) return verdict;
        for (Leg leg : wanted.legs()) gate.traded(leg.contract(), leg.side(), leg.ratio() * wanted.count());
        workers.add(new LegWorker(wanted, chain::quote, (workers.size() + 1) * IDS_PER_WORKER));
        return verdict;
    }

    /** The option orders to send now, for all requests. */
    public List<OptionOrder> options() {
        List<OptionOrder> out = new ArrayList<>();
        for (LegWorker worker : workers) out.addAll(worker.next(rules.maxLoose()));
        for (OptionOrder order : out) orders.put(order.id(), order);
        return out;
    }

    /** An answer about one of our option orders. */
    public void onOption(OptionReport report) {
        workers.get((int) (report.orderId() / IDS_PER_WORKER) - 1).on(report);
        if (report instanceof OptionReport.Fill f) {
            OptionOrder order = orders.get(f.orderId());
            Contract c = order.contract();
            book.trade(c, order.side(), f.price(), f.contracts());
            book.mark(c, middles.get(c)); // trade() also set the newest price, but profit uses the middle
            exposure.position(c, book.position(c));
        }
    }

    /** The order for shares that brings us back towards neutral, or null. */
    public Order hedge() {
        return hedger.hedge(exposure.total(rules.stock()).delta(), shareBid, shareAsk);
    }

    /** News about one of our orders for shares. */
    public void onHedge(Report report) {
        int before = hedger.shares();
        hedger.on(report);
        if (report instanceof Report.Fill f) hedgeCash -= (long) (hedger.shares() - before) * f.price();
    }

    /** How many of this contract we own. Below 0 if we're short. */
    public int position(Contract contract) {
        return book.position(contract);
    }

    /** How many shares we own. Below 0 if we're short. */
    public int shares() {
        return hedger.shares();
    }

    /** Everything we've made so far, at today's prices, in cents. */
    public long profit() {
        return book.profit() + hedgeCash + (long) hedger.shares() * sharePrice();
    }
}
