import desk.*;
import java.io.*;
import java.nio.file.Path;
import java.util.*;
import java.util.function.Consumer;

/** Takes one big order from a client and gets it done. */
public class ExecutionSystem {

    private final ClientOrder client;
    private final Map<String, Integer> fees;
    private final Map<String, MarketView> views = new LinkedHashMap<>();
    private final OrderTracker tracker;
    /** Writes one line down. Does nothing when nothing needs to survive a crash. */
    private final Consumer<String> journal;
    private final Router router = new Router();
    private final Strategy strategy = new Steady();
    private final RiskGate gate;
    private final Set<String> down = new HashSet<>();
    private long nextId;

    public ExecutionSystem(ClientOrder client, Map<String, Integer> fees) {
        this(client, fees, line -> {}, new Recovery(List.of()));
    }

    private ExecutionSystem(ClientOrder client, Map<String, Integer> fees, Consumer<String> journal, Recovery before) {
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
        return new ExecutionSystem(client, fees, line -> append(journal, line), new Recovery(journal.readAll()));
    }

    /** A Consumer can't throw an IOException, so it goes on as one that needs no throws. */
    private static void append(Journal journal, String line) {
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
            Order order = new Order(nextId++, "desk", client.stock(), Side.BUY, slice.price(), slice.shares());
            if (!gate.check(order, done(), minute * 60_000L).allowed()) continue;
            journal.accept(Recovery.line(order)); // before we act on it, so a crash can't make us forget
            tracker.sent(order);
            out.add(new ChildOrder(slice.venue(), order));
        }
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
        journal.accept(Recovery.line(report));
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
