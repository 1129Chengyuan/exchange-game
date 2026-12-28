import desk.*;
import java.util.*;

/** Splits an order between exchanges, so that each share gets the best price after fees. */
public class Router {

    /** The order we're working on. A share needs a place unless it's filled or on its way to an exchange. */
    private static class Current {
        final Side side;
        final int limit;
        int needPlace;

        Current(Side side, int limit, int shares) {
            this.side = side;
            this.limit = limit;
            this.needPlace = shares;
        }

        boolean accepts(int price) {
            return side == Side.BUY ? price <= limit : price >= limit;
        }
    }

    private record Result(int asked, int filled) {}

    /** What we know about one exchange: whether it works, and how its last few results went. */
    private static class Exchange {
        static final int REMEMBERED = 5;

        final Deque<Result> recent = new ArrayDeque<>(); // oldest first
        boolean down = false;

        void add(Result result) {
            recent.addLast(result);
            if (recent.size() > REMEMBERED) recent.removeFirst();
        }

        /** How many of the shares shown are likely to be there. */
        int expected(int shown) {
            if (recent.isEmpty()) return shown;
            long asked = 0, filled = 0;
            for (Result r : recent) {
                asked += r.asked();
                filled += r.filled();
            }
            return (int) Math.max(shown * filled / asked, shown / 10);
        }
    }

    private final Map<String, Exchange> exchanges = new HashMap<>();
    private Current order = new Current(Side.BUY, 0, 0); // before the first order, nothing needs a place

    private Exchange exchange(String venue) {
        return exchanges.computeIfAbsent(venue, k -> new Exchange());
    }

    /** A position in one exchange's book. It never changes: moving on makes a new one. */
    private record Cursor(VenueBook book, Side side, int place, int next) {
        List<PriceLevel> levels() { return side == Side.BUY ? book.asks() : book.bids(); }
        boolean done() { return next == levels().size(); }
        PriceLevel level() { return levels().get(next); }
        Cursor moved() { return new Cursor(book, side, place, next + 1); }

        /** What a share really costs, in tenths of a cent. Negative when selling, so lower is always better. */
        int cost() {
            int price = level().price() * 10;
            return side == Side.BUY ? price + book.fee() : -(price - book.fee());
        }
    }

    public List<Slice> route(Side side, int shares, int limit, List<VenueBook> books) {
        order = new Current(side, limit, shares);
        return reroute(books);
    }

    /** Finds a place for the shares of the current order that need one. */
    public List<Slice> reroute(List<VenueBook> books) {
        PriorityQueue<Cursor> queue = new PriorityQueue<>(
                Comparator.comparingInt(Cursor::cost).thenComparingInt(Cursor::place));
        for (int i = 0; i < books.size(); i++) {
            if (exchange(books.get(i).venue()).down) continue;
            Cursor cursor = new Cursor(books.get(i), order.side, i, 0);
            if (!cursor.done()) queue.offer(cursor);
        }

        List<Slice> slices = new ArrayList<>();
        while (order.needPlace > 0 && !queue.isEmpty()) {
            Cursor best = queue.poll();
            PriceLevel level = best.level();
            if (!order.accepts(level.price())) continue; // the rest of this exchange is worse, but others may be fine
            int n = Math.min(order.needPlace, exchange(best.book().venue()).expected(level.shares()));
            if (n > 0) add(slices, best.book().venue(), level.price(), n);
            order.needPlace -= n;
            Cursor moved = best.moved();
            if (!moved.done()) queue.offer(moved);
        }
        return slices;
    }

    /** Some of the shares an exchange showed may have been gone. Remember how it went. */
    public void result(Slice asked, int filled) {
        exchange(asked.venue()).add(new Result(asked.shares(), filled));
        order.needPlace += asked.shares() - filled;
    }

    /** Slices already on their way there may still trade, so they don't need a new place yet. */
    public void down(String venue) {
        exchange(venue).down = true;
    }

    public void up(String venue) {
        exchange(venue).down = false;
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
