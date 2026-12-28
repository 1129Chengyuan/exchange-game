import desk.*;
import java.util.*;
import java.util.stream.*;

/** Takes one big order from a client and gets it done. */
public class ExecutionSystem {

    private final ClientOrder client;
    private final Map<String, Integer> fees;
    private final Map<String, MarketView> views = new LinkedHashMap<>();
    private final OrderTracker tracker = new OrderTracker();
    private final Router router = new Router();
    private final Strategy strategy = new Steady();
    private long nextId = 1;

    public ExecutionSystem(ClientOrder client, Map<String, Integer> fees) {
        this.client = client;
        this.fees = fees;
        for (String venue : fees.keySet()) views.put(venue, new MarketView());
    }

    public void onUpdate(String venue, Update update) {
        views.get(venue).on(update);
    }

    public List<ChildOrder> onMinute(int minute, int marketVolume) {
        List<ChildOrder> out = new ArrayList<>();
        int shares = strategy.next(state(minute, marketVolume));
        if (shares <= 0) return out;
        for (Slice slice : router.route(Side.BUY, shares, client.limit(), books())) {
            Order order = new Order(nextId++, "desk", client.stock(), Side.BUY, slice.price(), slice.shares());
            tracker.sent(order);
            out.add(new ChildOrder(slice.venue(), order));
        }
        return out;
    }

    private MarketState state(int minute, int marketVolume) {
        int bid = views.values().stream().mapToInt(MarketView::bestBid).max().orElse(0);
        // The best offers of all exchanges, from price to shares. The lowest price comes first.
        TreeMap<Integer, Integer> offers = views.values().stream()
                .flatMap(view -> view.depth(Side.SELL, 1).stream())
                .collect(Collectors.groupingBy(PriceLevel::price, TreeMap::new, Collectors.summingInt(PriceLevel::shares)));
        int ask = offers.isEmpty() ? 0 : offers.firstKey();
        int askShares = offers.getOrDefault(ask, 0);
        return new MarketState(minute, client.minutes(), done(), client.shares(), bid, ask, askShares, marketVolume);
    }

    private List<VenueBook> books() {
        List<VenueBook> books = new ArrayList<>();
        views.forEach((venue, view) -> books.add(
                new VenueBook(venue, fees.get(venue), view.depth(Side.BUY, 6), view.depth(Side.SELL, 6))));
        return books;
    }

    public void onReport(Report report) {
        tracker.on(report);
    }

    /** We started with nothing and only buy, so our position is what we've bought. */
    public int done() {
        return tracker.position(client.stock());
    }
}
