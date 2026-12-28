import desk.*;
import java.io.*;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Stream;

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
        MarketState now = state(minute, marketVolume);
        if (gate.stopped() || now.ask() == 0) return List.of();
        gate.lastPrice(client.stock(), now.ask());
        return buy(strategy.next(now), minute);
    }

    private List<ChildOrder> buy(int shares, int minute) {
        List<ChildOrder> out = new ArrayList<>();
        if (shares <= 0) return out;
        for (Slice slice : router.route(Side.BUY, shares, client.limit(), books())) {
            Order order = new Order(nextId++, "desk", client.stock(), Side.BUY, slice.price(), slice.shares());
            if (send(order, minute)) out.add(new ChildOrder(slice.venue(), order));
        }
        return out;
    }

    /** Returns false, and leaves no trace of the order, if the gate refuses it. */
    private boolean send(Order order, int minute) {
        if (!gate.check(order, done(), minute * 60_000L).allowed()) return false;
        write(Recovery.line(order));
        tracker.sent(order);
        return true;
    }

    private MarketState state(int minute, int marketVolume) {
        int bid = open().mapToInt(MarketView::bestBid).max().orElse(0);
        int ask = offers().mapToInt(PriceLevel::price).min().orElse(0);
        int askShares = offers().filter(offer -> offer.price() == ask).mapToInt(PriceLevel::shares).sum();
        return new MarketState(minute, client.minutes(), done(), client.shares(), bid, ask, askShares, marketVolume);
    }

    /** The views of the exchanges that work. */
    private Stream<MarketView> open() {
        return views.keySet().stream().filter(venue -> !down.contains(venue)).map(views::get);
    }

    /** The best offer of each exchange that works and has one. */
    private Stream<PriceLevel> offers() {
        return open().flatMap(view -> view.depth(Side.SELL, 1).stream());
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
