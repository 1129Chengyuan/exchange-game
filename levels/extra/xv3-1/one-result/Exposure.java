import desk.*;
import java.util.*;

/** How everything we hold reacts to the market, always up to date. */
public class Exposure {

    private static class Item {
        int position;
        double volatility;          // 0 until we hear it
        Greeks one = Greeks.ZERO;   // for one contract
    }

    private final Model model;
    private final Map<String, Map<Contract, Item>> items = new HashMap<>(); // by stock
    private final Map<String, Integer> sharePrices = new HashMap<>();
    private final Map<String, Integer> shares = new HashMap<>();

    /** model works out the Greeks of one contract. It's slow, so call it only when you must. */
    public Exposure(Model model) {
        this.model = model;
    }

    /** We now have this many contracts in total. Below 0 if we're short. */
    public void position(Contract contract, int contracts) {
        Item item = item(contract);
        boolean outdated = item.position == 0;
        item.position = contracts;
        if (outdated) update(contract, item);
    }

    /** We now own this many shares in total. */
    public void shares(String stock, int count) {
        shares.put(stock, count);
    }

    /** The newest price of one share, in cents. */
    public void sharePrice(String stock, int price) {
        sharePrices.put(stock, price);
        items.getOrDefault(stock, Map.of()).forEach(this::update);
    }

    /** The newest volatility of this contract, in points. */
    public void volatility(Contract contract, double points) {
        Item item = item(contract);
        item.volatility = points;
        update(contract, item);
    }

    /** Works out one contract again. A contract we don't hold waits until we do. */
    private void update(Contract contract, Item item) {
        Integer price = sharePrices.get(contract.stock());
        if (item.position == 0 || item.volatility == 0 || price == null) item.one = Greeks.ZERO;
        else item.one = model.greeks(contract, price, item.volatility);
    }

    /** Everything we hold in this stock, options and shares. */
    public Greeks total(String stock) {
        // Adding up plain numbers creates nothing. Only the answer is an object.
        double delta = shares.getOrDefault(stock, 0), gamma = 0, vega = 0, theta = 0;
        for (Item item : items.getOrDefault(stock, Map.of()).values()) {
            delta += item.one.delta() * item.position;
            gamma += item.one.gamma() * item.position;
            vega += item.one.vega() * item.position;
            theta += item.one.theta() * item.position;
        }
        return new Greeks(delta, gamma, vega, theta);
    }

    /** Only the options of this stock with this expiry. Asked for less often, so the shorter code is fine here. */
    public Greeks expiry(String stock, int expiry) {
        Greeks total = Greeks.ZERO;
        for (Map.Entry<Contract, Item> e : items.getOrDefault(stock, Map.of()).entrySet()) {
            if (e.getKey().expiry() == expiry) total = total.plus(e.getValue().one.times(e.getValue().position));
        }
        return total;
    }

    /** The vega of all options of all stocks. */
    public double vega() {
        double total = 0;
        for (Map<Contract, Item> stock : items.values()) {
            for (Item item : stock.values()) total += item.one.vega() * item.position;
        }
        return total;
    }

    private Item item(Contract contract) {
        return items.computeIfAbsent(contract.stock(), s -> new HashMap<>()).computeIfAbsent(contract, c -> new Item());
    }
}
