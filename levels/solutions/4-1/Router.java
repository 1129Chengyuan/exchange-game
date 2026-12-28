import desk.*;
import java.util.*;

/** Splits an order between exchanges, so that each share gets the best price after fees. */
public class Router {

    /** One price at one exchange. cost is the real price in tenths of a cent, and lower is always better. */
    private record Offer(String venue, int price, int shares, int cost) {}

    public List<Slice> route(Side side, int shares, int limit, List<VenueBook> books) {
        List<Offer> offers = new ArrayList<>();
        for (VenueBook book : books) {
            for (PriceLevel level : side == Side.BUY ? book.asks() : book.bids()) {
                int price = level.price();
                if (side == Side.BUY ? price > limit : price < limit) continue;
                int cost = side == Side.BUY ? price * 10 + book.fee() : -(price * 10 - book.fee());
                offers.add(new Offer(book.venue(), price, level.shares(), cost));
            }
        }
        offers.sort(Comparator.comparingInt(Offer::cost)); // equal ones keep the order of books

        List<Slice> slices = new ArrayList<>();
        int left = shares;
        for (Offer offer : offers) {
            if (left == 0) break;
            int n = Math.min(left, offer.shares());
            add(slices, offer.venue(), offer.price(), n);
            left -= n;
        }
        return slices;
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
