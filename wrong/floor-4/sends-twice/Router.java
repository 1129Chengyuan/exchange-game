import desk.*;
import java.util.*;

/** Splits an order between exchanges, so that each share gets the best price after fees. */
public class Router {

    private static final int REMEMBERED = 5;

    private record Result(int asked, int filled) {}

    /** The last few results of each exchange, oldest first. */
    private final Map<String, Deque<Result>> results = new HashMap<>();

    private final Set<String> down = new HashSet<>();

    // The current order. A share needs a place unless it's filled or on its way to an exchange.
    private final Map<String, Integer> onWay = new HashMap<>();
    private Side side;
    private int limit;
    private int needPlace = 0;

    /** How far we've got in one exchange's book. */
    private static class Cursor {
        final String venue;
        final int place;
        final int fee;
        final Side side;
        final List<PriceLevel> levels;
        int next = 0;

        Cursor(VenueBook book, int place, Side side) {
            this.venue = book.venue();
            this.place = place;
            this.fee = book.fee();
            this.side = side;
            this.levels = side == Side.BUY ? book.asks() : book.bids();
        }

        boolean done() { return next == levels.size(); }
        PriceLevel level() { return levels.get(next); }

        /** What a share really costs, in tenths of a cent. Negative when selling, so lower is always better. */
        int cost() {
            int price = level().price() * 10;
            return side == Side.BUY ? price + fee : -(price - fee);
        }
    }

    public List<Slice> route(Side side, int shares, int limit, List<VenueBook> books) {
        this.side = side;
        this.limit = limit;
        this.needPlace = shares;
        return reroute(books);
    }

    /** Finds a place for the shares of the current order that need one. */
    public List<Slice> reroute(List<VenueBook> books) {
        PriorityQueue<Cursor> queue = new PriorityQueue<>(
                Comparator.comparingInt(Cursor::cost).thenComparingInt(c -> c.place));
        for (int i = 0; i < books.size(); i++) {
            if (down.contains(books.get(i).venue())) continue;
            Cursor cursor = new Cursor(books.get(i), i, side);
            if (!cursor.done()) queue.offer(cursor);
        }

        List<Slice> slices = new ArrayList<>();
        while (needPlace > 0 && !queue.isEmpty()) {
            Cursor best = queue.poll();
            PriceLevel level = best.level();
            if (!within(side, level.price(), limit)) continue; // the rest of this exchange is worse, but others may be fine
            int n = Math.min(needPlace, expected(best.venue, level.shares()));
            if (n > 0) add(slices, best.venue, level.price(), n);
            needPlace -= n;
            onWay.merge(best.venue, n, Integer::sum);
            best.next++;
            if (!best.done()) queue.offer(best);
        }
        return slices;
    }

    /** Some of the shares an exchange showed may have been gone. Remember how it went. */
    public void result(Slice asked, int filled) {
        Deque<Result> recent = results.computeIfAbsent(asked.venue(), k -> new ArrayDeque<>());
        recent.addLast(new Result(asked.shares(), filled));
        if (recent.size() > REMEMBERED) recent.removeFirst();
        needPlace += asked.shares() - filled;
    }

    /** Slices already on their way there may still trade, so they don't need a new place yet. */
    public void down(String venue) {
        down.add(venue);
        Integer lost = onWay.remove(venue);
        if (lost != null) needPlace += lost;
    }

    public void up(String venue) {
        down.remove(venue);
    }

    /** How many of the shares shown are likely to be there, going by the exchange's recent record. */
    private int expected(String venue, int shown) {
        Deque<Result> recent = results.get(venue);
        if (recent == null) return shown;
        long asked = 0, filled = 0;
        for (Result r : recent) {
            asked += r.asked();
            filled += r.filled();
        }
        return (int) Math.max(shown * filled / asked, shown / 10);
    }

    private static boolean within(Side side, int price, int limit) {
        return side == Side.BUY ? price <= limit : price >= limit;
    }

    /** Adds shares to the last slice if it's for the same exchange and price. */
    private static void add(List<Slice> slices, String venue, int price, int shares) {
        if (!slices.isEmpty()) {
            Slice last = slices.getLast();
            if (last.venue().equals(venue) && last.price() == price) {
                slices.set(slices.size() - 1, new Slice(venue, price, last.shares() + shares));
                return;
            }
        }
        slices.add(new Slice(venue, price, shares));
    }
}
