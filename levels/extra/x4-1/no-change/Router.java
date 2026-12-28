import desk.*;
import java.util.*;

/** Splits an order between exchanges, so that each share gets the best price after fees. */
public class Router {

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
        PriorityQueue<Cursor> queue = new PriorityQueue<>(
                Comparator.comparingInt(Cursor::cost).thenComparingInt(Cursor::place));
        for (int i = 0; i < books.size(); i++) {
            Cursor cursor = new Cursor(books.get(i), side, i, 0);
            if (!cursor.done()) queue.offer(cursor);
        }

        List<Slice> slices = new ArrayList<>();
        int left = shares;
        while (left > 0 && !queue.isEmpty()) {
            Cursor best = queue.poll();
            PriceLevel level = best.level();
            if (!within(side, level.price(), limit)) continue; // the rest of this exchange is worse, but others may be fine
            int n = Math.min(left, level.shares());
            add(slices, best.book().venue(), level.price(), n);
            left -= n;
            Cursor moved = best.moved();
            if (!moved.done()) queue.offer(moved);
        }
        return slices;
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
