import desk.*;
import java.util.*;

/** Splits one day's profit into its causes. All results are in dollars. */
public class ProfitReport {

    private static final Comparator<Contract> ORDER = Comparator.comparing(Contract::stock)
            .thenComparingInt(Contract::expiry)
            .thenComparingInt(Contract::strike)
            .thenComparing(Contract::right);

    /** All of today's trades in one contract. Selling counts below 0 in both. */
    private record Traded(long contracts, long paid) {
        Traded plus(Traded o) {
            return new Traded(contracts + o.contracts, paid + o.paid);
        }
    }

    private final Model model;
    private final MarketMoment open;
    private final Map<Contract, Integer> held = new HashMap<>();
    private final Map<Contract, Traded> traded = new HashMap<>();

    /** The market when the day began, and what we held then. */
    public ProfitReport(Model model, MarketMoment open, Map<Contract, Integer> held) {
        this.model = model;
        this.open = open;
        held.forEach((contract, position) -> {
            if (position != 0) this.held.put(contract, position);
        });
    }

    /** We bought or sold during the day. */
    public void trade(Contract contract, Side side, int price, int contracts) {
        int change = side == Side.BUY ? contracts : -contracts;
        traded.merge(contract, new Traded(change, (long) change * price), Traded::plus);
    }

    /** Why this contract made or lost money, if the day ends like this. */
    public Causes explain(Contract contract, MarketMoment close) {
        double trades = 0;
        Traded t = traded.get(contract);
        if (t != null) trades = t.contracts() * close.prices().get(contract) - t.paid();

        int position = held.getOrDefault(contract, 0);
        if (position == 0) return new Causes(0, 0, 0, 0, trades, 0);

        int before = open.sharePrices().get(contract.stock());
        double move = (close.sharePrices().get(contract.stock()) - before) / 100.0;
        double volatility = open.volatilities().get(contract);
        Greeks g = model.greeks(contract, before, volatility).times(position);

        double delta = g.delta() * move;
        double gamma = g.gamma() * move * move / 2;
        double vega = g.vega() * (close.volatilities().get(contract) - volatility);
        double theta = g.theta() * (close.day() - open.day());
        double made = (double) position * (close.prices().get(contract) - open.prices().get(contract));
        return new Causes(delta, gamma, vega, theta, trades, made - delta - gamma - vega - theta);
    }

    /** The causes for each stock, from A to Z. */
    public Map<String, Causes> byStock(MarketMoment close) {
        Map<String, Causes> out = new TreeMap<>();
        for (Contract c : contracts()) out.merge(c.stock(), explain(c, close), Causes::plus);
        return out;
    }

    /** Contracts whose rest is more than this many dollars away from 0, furthest first. */
    public List<Contract> surprises(MarketMoment close, double dollars) {
        Map<Contract, Double> distance = new HashMap<>();
        for (Contract c : contracts()) {
            double rest = Math.abs(explain(c, close).rest());
            if (rest > dollars) distance.put(c, rest);
        }
        List<Contract> out = new ArrayList<>(distance.keySet());
        out.sort(Comparator.comparingDouble((Contract c) -> distance.get(c)).reversed().thenComparing(ORDER));
        return out;
    }

    /** Everything we held or traded, each once. */
    private Set<Contract> contracts() {
        Set<Contract> all = new HashSet<>(held.keySet());
        all.addAll(traded.keySet());
        return all;
    }
}
