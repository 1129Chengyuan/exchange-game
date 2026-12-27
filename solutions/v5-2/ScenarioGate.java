import desk.*;
import java.util.*;

/** Imagines bad days, and refuses trades that would make them too bad. Results are in cents. */
public class ScenarioGate {

    private final Model model;
    private final List<Scenario> scenarios;
    private final long maxLoss;
    private final Map<String, Integer> sharePrices = new HashMap<>();
    private final Map<Contract, Double> volatilities = new HashMap<>();
    private final Map<Contract, Integer> positions = new HashMap<>();
    /** What one contract makes in each scenario. An entry is removed when it's out of date. */
    private final Map<Contract, long[]> values = new HashMap<>();

    /** maxLoss is the most we may lose in any scenario, as a number above 0. */
    public ScenarioGate(Model model, List<Scenario> scenarios, long maxLoss) {
        this.model = model;
        this.scenarios = scenarios;
        this.maxLoss = maxLoss;
    }

    /** The newest price of one share, in cents. */
    public void sharePrice(String stock, int price) {
        sharePrices.put(stock, price);
        values.keySet().removeIf(c -> c.stock().equals(stock));
    }

    /** The newest volatility of this contract, in points. */
    public void volatility(Contract contract, double points) {
        volatilities.put(contract, points);
        values.remove(contract);
    }

    /** We bought or sold this many more contracts. */
    public void traded(Contract contract, Side side, int contracts) {
        positions.merge(contract, side == Side.BUY ? contracts : -contracts, Integer::sum);
    }

    /** This contract doesn't exist any more. */
    public void forget(Contract contract) {
        positions.remove(contract);
    }

    /** What we'd gain if this happened right now. Below 0 for a loss. */
    public long result(Scenario scenario) {
        return totals()[scenarios.indexOf(scenario)];
    }

    /** The scenario with the lowest result, or the first of them if several are equal. */
    public Scenario worst() {
        long[] totals = totals();
        int worst = 0;
        for (int i = 1; i < totals.length; i++) {
            if (totals[i] < totals[worst]) worst = i;
        }
        return scenarios.get(worst);
    }

    /** May we trade these packages? Changes nothing. */
    public Verdict check(OptionPackage wanted) {
        for (Leg leg : wanted.legs()) {
            Contract c = leg.contract();
            if (!volatilities.containsKey(c) || !sharePrices.containsKey(c.stock())) return Verdict.no("No price for " + c);
        }
        long[] totals = totals();
        long before = lowest(totals);
        for (Leg leg : wanted.legs()) {
            int contracts = leg.ratio() * wanted.count();
            add(totals, leg.contract(), leg.side() == Side.BUY ? contracts : -contracts);
        }
        long after = lowest(totals);
        if (after >= -maxLoss || after > before) return Verdict.OK;
        return Verdict.no("Could lose " + -after + " cents");
    }

    /** Our result in each scenario, in a new array. */
    private long[] totals() {
        long[] totals = new long[scenarios.size()];
        positions.forEach((contract, position) -> add(totals, contract, position));
        return totals;
    }

    private void add(long[] totals, Contract contract, int position) {
        if (position == 0) return;
        long[] one = values.computeIfAbsent(contract, this::valuesOf);
        for (int i = 0; i < totals.length; i++) totals[i] += position * one[i];
    }

    private long[] valuesOf(Contract c) {
        int price = sharePrices.get(c.stock());
        double volatility = volatilities.get(c);
        int now = model.price(c, price, volatility);
        long[] out = new long[scenarios.size()];
        for (int i = 0; i < out.length; i++) {
            Scenario s = scenarios.get(i);
            int moved = (int) Math.round(price * (1 + s.sharesPercent() / 100));
            int then = model.price(c, moved, Math.max(1, volatility + s.volatilityPoints()));
            out[i] = 100L * (then - now);
        }
        return out;
    }

    private static long lowest(long[] totals) {
        long lowest = totals[0];
        for (long t : totals) lowest = Math.min(lowest, t);
        return lowest;
    }
}
