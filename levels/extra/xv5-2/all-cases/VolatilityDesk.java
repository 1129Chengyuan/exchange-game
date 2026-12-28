import desk.*;
import java.util.*;

/** Runs the whole desk: requests, option orders, and hedges. Everything you've built meets here. */
public class VolatilityDesk {

    private static final long IDS_PER_WORKER = 1_000_000;
    private static final int PATIENCE = 3; // moments with uneven legs before we repair

    private static class Job {
        final OptionPackage wanted;
        final LegWorker worker;
        int unevenFor;

        Job(OptionPackage wanted, LegWorker worker) {
            this.wanted = wanted;
            this.worker = worker;
        }
    }

    private final DeskRules rules;
    private final Model model;
    private final Chain chain = new Chain();
    private final OptionBook book = new OptionBook();
    private final Exposure exposure;
    private final Hedger hedger;
    private final ScenarioGate gate;
    private final List<Job> jobs = new ArrayList<>();
    private final Map<Long, OptionOrder> orders = new HashMap<>();
    private final Map<Contract, Integer> middles = new HashMap<>(); // from the newest quotes with both sides
    private int shareBid;
    private int shareAsk;
    private long hedgeCash;
    private boolean stopped;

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
        book.sharePrice(rules.stock(), sharePrice());
    }

    /** The newest prices of one option. */
    public void onQuote(OptionQuote quote) {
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
        if (stopped) return Verdict.no("The desk is stopped");
        Verdict verdict = gate.check(wanted);
        if (!verdict.allowed()) return verdict;
        for (Leg leg : wanted.legs()) gate.traded(leg.contract(), leg.side(), leg.ratio() * wanted.count());
        jobs.add(new Job(wanted, new LegWorker(wanted, chain::quote, (jobs.size() + 1) * IDS_PER_WORKER)));
        return verdict;
    }

    /** The option orders to send now, for all requests. */
    public List<OptionOrder> options() {
        List<OptionOrder> out = new ArrayList<>();
        for (Job job : jobs) {
            job.unevenFor = job.worker.even() ? 0 : job.unevenFor + 1;
            out.addAll(job.unevenFor > PATIENCE ? job.worker.repair() : job.worker.next(rules.maxLoose()));
        }
        for (OptionOrder order : out) orders.put(order.id(), order);
        return out;
    }

    /** An answer about one of our option orders. */
    public void onOption(OptionReport report) {
        jobs.get((int) (report.orderId() / IDS_PER_WORKER) - 1).worker.on(report);
        switch (report) {
            case OptionReport.Fill f -> {
                OptionOrder order = orders.get(f.orderId());
                Contract c = order.contract();
                book.trade(c, order.side(), f.price(), f.contracts());
                book.mark(c, middles.get(c)); // trade() also set the newest price, but profit uses the middle
                exposure.position(c, book.position(c));
            }
            case OptionReport.Done d -> orders.remove(d.orderId());
            case OptionReport.Refused r -> orders.remove(r.orderId()); // the worker tries again by itself
        }
    }

    /** The order for shares that brings us back towards neutral, or null. */
    public Order hedge() {
        return hedger.hedge(exposure.total(rules.stock()).delta() + book.shares(rules.stock()), shareBid, shareAsk);
    }

    /** News about one of our orders for shares. */
    public void onHedge(Report report) {
        int before = hedger.shares();
        hedger.on(report);
        switch (report) {
            case Report.Fill f -> hedgeCash -= (long) (hedger.shares() - before) * f.price(); // 0 for a repeat
            case Report.Accepted a -> { }
            case Report.Cancelled c -> { } // the hedger knows, and no money moves
            case Report.Rejected r -> { }
        }
    }

    /** How many of this contract we own. Below 0 if we're short. */
    public int position(Contract contract) {
        return book.position(contract);
    }

    /** How many shares we own. Below 0 if we're short. */
    public int shares() {
        return hedger.shares() + book.shares(rules.stock());
    }

    /** Everything we've made so far, at today's prices, in cents. */
    public long profit() {
        return book.profit() + hedgeCash + (long) hedger.shares() * sharePrice();
    }

    /** The red button. No new requests or packages, but uneven legs and hedges still need care. */
    public void stop() {
        stopped = true;
        for (Job job : jobs) job.worker.startNothingNew();
    }

    /** Settles the options that end on or before this day. Returns the share trades it caused. */
    public List<Delivery> expire(int day, int close) {
        List<Delivery> out = book.expire(rules.stock(), day, close);
        for (Job job : jobs) {
            for (Leg leg : job.wanted.legs()) {
                if (leg.contract().expiry() > day) continue;
                exposure.position(leg.contract(), 0);
                gate.forget(leg.contract());
            }
        }
        return out;
    }
}
