import desk.*;
import java.util.*;
import java.util.stream.*;

/** Splits one day's profit into its causes. All results are in dollars. */
public class ProfitReport {

    private static final Comparator<Contract> ORDER = Comparator.comparing(Contract::stock)
            .thenComparingInt(Contract::expiry)
            .thenComparingInt(Contract::strike)
            .thenComparing(Contract::right);

    /** All of today's trades in one contract. Selling counts below 0 in both. */
    private static class Traded {
        long contracts;
        long paid;
    }

    /** How far the rest of a contract is from 0, in dollars. */
    private record Surprise(Contract contract, double distance) {}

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
        Traded t = traded.computeIfAbsent(contract, c -> new Traded());
        t.contracts += change;
        t.paid += (long) change * price;
    }

    /** Why this contract made or lost money, if the day ends like this. */
    public Causes explain(Contract contract, MarketMoment close) {
        double trades = 0;
        Traded t = traded.get(contract);
        if (t != null) trades = t.contracts * close.prices().get(contract) - t.paid;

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
        return contracts().collect(Collectors.toMap(Contract::stock, c -> explain(c, close), Causes::plus, TreeMap::new));
    }

    /** Contracts whose rest is more than this many dollars away from 0, furthest first. */
    public List<Contract> surprises(MarketMoment close, double dollars) {
        return contracts()
            .map(c -> new Surprise(c, Math.abs(explain(c, close).rest())))
            .filter(s -> s.distance() > dollars)
            .sorted(Comparator.comparingDouble(Surprise::distance).reversed().thenComparing(Surprise::contract, ORDER))
            .map(Surprise::contract)
            .toList();
    }

    /** Everything we held or traded, each once. */
    private Stream<Contract> contracts() {
        return Stream.concat(held.keySet().stream(), traded.keySet().stream()).distinct();
    }
}
