import desk.*;
import java.util.*;

/** Imagines bad days, and refuses trades that would make them too bad. Results are in cents. */
public class ScenarioGate {

    /** All we know about one contract. */
    private static class Item {
        double volatility;
        int position;
        long[] values; // what one contract makes in each scenario, or null if that's out of date
    }

    private final Model model;
    private final List<Scenario> scenarios;
    private final long maxLoss;
    private final Map<String, Integer> sharePrices = new HashMap<>();
    private final Map<Contract, Item> items = new HashMap<>(); // every contract whose volatility we heard

    /** maxLoss is the most we may lose in any scenario, as a number above 0. */
    public ScenarioGate(Model model, List<Scenario> scenarios, long maxLoss) {
        this.model = model;
        this.scenarios = scenarios;
        this.maxLoss = maxLoss;
    }

    /** The newest price of one share, in cents. */
    public void sharePrice(String stock, int price) {
        sharePrices.put(stock, price);
        items.forEach((contract, item) -> {
            if (contract.stock().equals(stock)) item.values = null;
        });
    }

    /** The newest volatility of this contract, in points. */
    public void volatility(Contract contract, double points) {
        Item item = items.computeIfAbsent(contract, c -> new Item());
        item.volatility = points;
        item.values = null;
    }

    /** We bought or sold this many more contracts. */
    public void traded(Contract contract, Side side, int contracts) {
        items.get(contract).position += side == Side.BUY ? contracts : -contracts;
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
            if (!items.containsKey(c) || !sharePrices.containsKey(c.stock())) return Verdict.no("No price for " + c);
        }
        long[] totals = totals();
        long before = lowest(totals);
        for (Leg leg : wanted.legs()) {
            int contracts = leg.ratio() * wanted.count();
            add(totals, leg.contract(), items.get(leg.contract()), leg.side() == Side.BUY ? contracts : -contracts);
        }
        long after = lowest(totals);
        if (after >= -maxLoss || after > before) return Verdict.OK;
        return Verdict.no("Could lose " + -after + " cents");
    }

    /** Our result in each scenario, in a new array. */
    private long[] totals() {
        long[] totals = new long[scenarios.size()];
        items.forEach((contract, item) -> add(totals, contract, item, item.position));
        return totals;
    }

    private void add(long[] totals, Contract contract, Item item, int position) {
        if (position == 0) return;
        if (item.values == null) item.values = valuesOf(contract, item.volatility);
        for (int i = 0; i < totals.length; i++) totals[i] += position * item.values[i];
    }

    private long[] valuesOf(Contract c, double volatility) {
        int price = sharePrices.get(c.stock());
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
