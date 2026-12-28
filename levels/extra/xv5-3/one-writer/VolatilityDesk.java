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
    private final Map<Long, OptionOrder> orders = new TreeMap<>(); // until they're over
    private final Map<Contract, Integer> middles = new HashMap<>(); // from the newest quotes with both sides
    private int shareBid;
    private int shareAsk;
    private long hedgeCash;
    private boolean stopped;
    private List<Delivery> delivered = List.of(); // by the newest expiry
    private DeskLog log;

    private VolatilityDesk(DeskRules rules, Model model) {
        this.rules = rules;
        this.model = model;
        this.exposure = new Exposure(model);
        this.hedger = new Hedger(rules.stock(), rules.band(), rules.lot(), rules.maxShares(), 1);
        this.gate = new ScenarioGate(model, rules.scenarios(), rules.maxLoss());
    }

    /** Starts the desk, or starts it again after a crash. The log has everything that was added before. */
    public static VolatilityDesk start(DeskRules rules, Model model, DeskLog log) {
        VolatilityDesk desk = new VolatilityDesk(rules, model);
        for (DeskEvent event : log.all()) desk.apply(event); // not record: it's in the log already
        desk.log = log;
        return desk;
    }

    /** Every change goes through here. Written down first, so that a crash in between loses nothing. */
    private void record(DeskEvent event) {
        log.add(event);
        apply(event);
    }

    /** The only code that carries out an event, on the day itself and after a restart. */
    private void apply(DeskEvent event) {
        switch (event) {
            case DeskEvent.Requested e -> accept(e.wanted());
            case DeskEvent.Sent e -> {
                jobs.get(e.request()).worker.resume(e.order()); // on the day itself, the worker knows it already
                orders.put(e.order().id(), e.order());
            }
            case DeskEvent.Heard e -> apply(e.report());
            case DeskEvent.Hedged e -> hedger.resume(e.order());
            case DeskEvent.HedgeHeard e -> apply(e.report());
            case DeskEvent.Stopped e -> applyStop();
            case DeskEvent.Expired e -> settle(e.day(), e.close());
        }
    }

    /** Ids of the option orders that aren't over, lowest first. */
    public List<Long> unanswered() {
        return new ArrayList<>(orders.keySet());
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
        record(new DeskEvent.Requested(wanted));
        return verdict;
    }

    private void accept(OptionPackage wanted) {
        for (Leg leg : wanted.legs()) gate.traded(leg.contract(), leg.side(), leg.ratio() * wanted.count());
        jobs.add(new Job(wanted, new LegWorker(wanted, chain::quote, (jobs.size() + 1) * IDS_PER_WORKER)));
    }

    /** The option orders to send now, for all requests. */
    public List<OptionOrder> options() {
        List<OptionOrder> out = new ArrayList<>();
        for (int i = 0; i < jobs.size(); i++) {
            Job job = jobs.get(i);
            job.unevenFor = job.worker.even() ? 0 : job.unevenFor + 1;
            for (OptionOrder order : job.unevenFor > PATIENCE ? job.worker.repair() : job.worker.next(rules.maxLoose())) {
                record(new DeskEvent.Sent(i, order));
                out.add(order);
            }
        }
        return out;
    }

    /** An answer about one of our option orders. */
    public void onOption(OptionReport report) {
        record(new DeskEvent.Heard(report));
    }

    private void apply(OptionReport report) {
        jobs.get((int) (report.orderId() / IDS_PER_WORKER) - 1).worker.on(report);
        if (report instanceof OptionReport.Fill f) {
            OptionOrder order = orders.get(f.orderId());
            Contract c = order.contract();
            book.trade(c, order.side(), f.price(), f.contracts());
            if (middles.containsKey(c)) book.mark(c, middles.get(c)); // after a crash, we don't know it yet
            exposure.position(c, book.position(c));
        } else {
            orders.remove(report.orderId());
        }
    }

    /** The order for shares that brings us back towards neutral, or null. */
    public Order hedge() {
        Order order = hedger.hedge(exposure.total(rules.stock()).delta() + book.shares(rules.stock()), shareBid, shareAsk);
        if (order != null) record(new DeskEvent.Hedged(order));
        return order;
    }

    /** News about one of our orders for shares. */
    public void onHedge(Report report) {
        record(new DeskEvent.HedgeHeard(report));
    }

    private void apply(Report report) {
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
        return hedger.shares() + book.shares(rules.stock());
    }

    /** Everything we've made so far, at today's prices, in cents. */
    public long profit() {
        return book.profit() + hedgeCash + (long) hedger.shares() * sharePrice();
    }

    /** The red button. No new requests or packages, but uneven legs and hedges still need care. */
    public void stop() {
        record(new DeskEvent.Stopped());
    }

    private void applyStop() {
        stopped = true;
        for (Job job : jobs) job.worker.startNothingNew();
    }

    /** Settles the options that end on or before this day. Returns the share trades it caused. */
    public List<Delivery> expire(int day, int close) {
        record(new DeskEvent.Expired(day, close));
        return delivered;
    }

    private void settle(int day, int close) {
        delivered = book.expire(rules.stock(), day, close);
        for (Job job : jobs) {
            for (Leg leg : job.wanted.legs()) {
                if (leg.contract().expiry() > day) continue;
                exposure.position(leg.contract(), 0);
                gate.forget(leg.contract());
            }
        }
    }
}
