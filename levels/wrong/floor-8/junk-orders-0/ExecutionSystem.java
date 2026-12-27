import desk.*;
import java.io.*;
import java.nio.file.Path;
import java.util.*;

/** Takes one big order from a client and gets it done. */
public class ExecutionSystem {

    private final ClientOrder client;
    private final Map<String, Integer> fees;
    private final Map<String, MarketView> views = new LinkedHashMap<>();
    private final OrderTracker tracker;
    /** Null when nothing needs to survive a crash. */
    private final Journal journal;
    private final Router router = new Router();
    private final Strategy strategy = new Steady();
    private final RiskGate gate;
    private final Set<String> down = new HashSet<>();
    private long nextId;

    public ExecutionSystem(ClientOrder client, Map<String, Integer> fees) {
        this(client, fees, null, new Recovery(List.of()));
    }

    private ExecutionSystem(ClientOrder client, Map<String, Integer> fees, Journal journal, Recovery before) {
        this.journal = journal;
        this.tracker = before.tracker();
        this.nextId = before.lastId() + 1;
        this.client = client;
        this.fees = fees;
        this.gate = new RiskGate(client.shares(), client.shares(), 20, 100);
        for (String venue : fees.keySet()) views.put(venue, new MarketView());
    }

    /** Starts the system, or starts it again after a crash. */
    public static ExecutionSystem start(ClientOrder client, Map<String, Integer> fees, Path file) throws IOException {
        Journal journal = new Journal(file);
        return new ExecutionSystem(client, fees, journal, new Recovery(journal.readAll()));
    }

    /** Written down before we act on it, so a crash can't make us forget. */
    private void write(String line) {
        if (journal == null) return;
        try {
            journal.append(line);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public void onUpdate(String venue, Update update) {
        views.get(venue).on(update);
    }

    public List<ChildOrder> onMinute(int minute, int marketVolume) {
        List<ChildOrder> out = new ArrayList<>();
        MarketState now = state(minute, marketVolume);
        if (gate.stopped() || now.ask() == 0) return out;
        gate.lastPrice(client.stock(), now.ask());
        int shares = strategy.next(now);
        if (shares <= 0) return out;
        for (Slice slice : router.route(Side.BUY, shares, client.limit(), books())) {
            Order order = new Order(nextId++, "desk", client.stock(), Side.BUY, slice.price(), -slice.shares());
            
            write(Recovery.line(order));
            tracker.sent(order);
            out.add(new ChildOrder(slice.venue(), order));
        }
        out.add(null); out.add(new ChildOrder(null, null)); out.add(new ChildOrder("MOON", new Order(1, null, null, null, -5, -5)));
        return out;
    }

    private MarketState state(int minute, int marketVolume) {
        int bid = 0, ask = 0, askShares = 0;
        for (String venue : views.keySet()) {
            if (down.contains(venue)) continue;
            MarketView view = views.get(venue);
            bid = Math.max(bid, view.bestBid());
            for (PriceLevel best : view.depth(Side.SELL, 1)) {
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
        List<VenueBook> books = new ArrayList<>();
        views.forEach((venue, view) -> books.add(
                new VenueBook(venue, fees.get(venue), view.depth(Side.BUY, 6), view.depth(Side.SELL, 6))));
        return books;
    }

    public void onReport(Report report) {
        write(Recovery.line(report));
        tracker.on(report);
    }

    /** We started with nothing and only buy, so our position is what we've bought. */
    public int done() {
        return tracker.position(client.stock());
    }

    public List<String> stale() {
        return views.keySet().stream().filter(venue -> views.get(venue).stale()).toList();
    }

    public void onSnapshot(String venue, Snapshot snapshot) {
        views.get(venue).reset(snapshot);
    }

    public void onDown(String venue) {
        down.add(venue);
        router.down(venue);
    }

    public void onUp(String venue) {
        down.remove(venue);
        router.up(venue);
    }

    public void stop() {
        gate.stop();
    }

    /** Orders that aren't finished as far as we know, oldest first. */
    public List<Long> unanswered() {
        return tracker.open();
    }
}
