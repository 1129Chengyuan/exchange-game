import desk.*;
import java.util.*;

/** Takes one big order from a client and gets it done. */
public class ExecutionSystem {

    private final ClientOrder client;
    private final Map<String, Venue> venues = new LinkedHashMap<>();
    private final OrderTracker tracker = new OrderTracker();
    private final Router router = new Router();
    private final Strategy strategy = new Steady();
    private final RiskGate gate;
    private long nextId = 1;

    /** Everything we know about one exchange. */
    private static class Venue {
        final String name;
        final int fee;
        final MarketView view = new MarketView();
        boolean up = true;

        Venue(String name, int fee) {
            this.name = name;
            this.fee = fee;
        }

        VenueBook book() {
            return new VenueBook(name, fee, view.depth(Side.BUY, 6), view.depth(Side.SELL, 6));
        }
    }

    public ExecutionSystem(ClientOrder client, Map<String, Integer> fees) {
        this.client = client;
        this.gate = new RiskGate(client.shares(), client.shares(), 20, 100);
        fees.forEach((name, fee) -> venues.put(name, new Venue(name, fee)));
    }

    public void onUpdate(String venue, Update update) {
        venues.get(venue).view.on(update);
    }

    public List<ChildOrder> onMinute(int minute, int marketVolume) {
        List<ChildOrder> out = new ArrayList<>();
        MarketState now = state(minute, marketVolume);
        if (gate.stopped() || now.ask() == 0) return out;
        gate.lastPrice(client.stock(), now.ask());
        int shares = strategy.next(now);
        if (shares <= 0) return out;
        for (Slice slice : router.route(Side.BUY, shares, client.limit(), books())) {
            Order order = new Order(nextId++, "desk", client.stock(), Side.BUY, slice.price(), slice.shares());
            if (!gate.check(order, done(), minute * 60_000L).allowed()) continue;
            tracker.sent(order);
            out.add(new ChildOrder(slice.venue(), order));
        }
        return out;
    }

    private MarketState state(int minute, int marketVolume) {
        int bid = 0, ask = 0, askShares = 0;
        for (Venue venue : venues.values()) {
            if (!venue.up) continue;
            bid = Math.max(bid, venue.view.bestBid());
            for (PriceLevel best : venue.view.depth(Side.SELL, 1)) {
                if (ask == 0 || best.price() < ask) {
                    ask = best.price();
                    askShares = 0;
                }
                if (best.price() == ask) askShares += best.shares();
            }
        }
        return new MarketState(minute, client.minutes(), done(), client.shares(), bid, ask, askShares, marketVolume);
    }

    private List<VenueBook> books() {
        return venues.values().stream().map(Venue::book).toList();
    }

    public void onReport(Report report) {
        tracker.on(report);
    }

    /** We started with nothing and only buy, so our position is what we've bought. */
    public int done() {
        return tracker.position(client.stock());
    }

    public List<String> stale() {
        return venues.values().stream().filter(venue -> venue.view.stale()).map(venue -> venue.name).toList();
    }

    public void onSnapshot(String venue, Snapshot snapshot) {
        venues.get(venue).view.reset(snapshot);
    }

    public void onDown(String venue) {
        venues.get(venue).up = false;
        router.down(venue);
    }

    public void onUp(String venue) {
        venues.get(venue).up = true;
        router.up(venue);
    }

    public void stop() {
        gate.stop();
    }
}
