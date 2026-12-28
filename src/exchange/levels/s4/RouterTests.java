package exchange.levels.s4;

import static exchange.core.Script.callAs;

import desk.PriceLevel;
import desk.Side;
import desk.Slice;
import desk.VenueBook;
import exchange.core.Cases.Case;
import exchange.core.Script;
import exchange.core.Script.Call;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/** The small tests for each method of Router. Each level adds its own after those of the levels before. */
final class RouterTests {
    private RouterTests() {}

    private static final Script ROUTER = Script.of("Router");
    private static final Side BUY = Side.BUY, SELL = Side.SELL;

    // ---------------------------------------------------------------- short ways to write a call

    private static PriceLevel at(int price, int shares) { return new PriceLevel(price, shares); }
    private static VenueBook asks(String venue, int fee, PriceLevel... asks) { return new VenueBook(venue, fee, List.of(), List.of(asks)); }
    private static VenueBook bids(String venue, int fee, PriceLevel... bids) { return new VenueBook(venue, fee, List.of(bids), List.of()); }

    /** [North, fee 11, asks 150 at 2486, 200 at 2489; Harbor, ...]. A side that's empty is left out. */
    private static String show(VenueBook... books) {
        return "[" + String.join("; ", Arrays.stream(books).map(b -> b.venue() + ", fee " + b.fee() + side(", bids ", b.bids()) + side(", asks ", b.asks())
            + (b.bids().isEmpty() && b.asks().isEmpty() ? ", no prices" : "")).toList()) + "]";
    }
    private static String side(String name, List<PriceLevel> levels) {
        return levels.isEmpty() ? "" : name + String.join(", ", levels.stream().map(l -> l.shares() + " at " + l.price()).toList());
    }

    private static Call route(Side side, int shares, int limit, VenueBook... books) { return route(side, shares, limit, show(books), books); }
    /** For books that an earlier call of the case has already shown. */
    private static Call routeSame(Side side, int shares, int limit, VenueBook... books) { return route(side, shares, limit, "the same books", books); }
    private static Call route(Side side, int shares, int limit, String text, VenueBook... books) {
        return callAs("route(" + side + ", " + shares + ", " + limit + ", " + text + ")", "route", side, shares, limit, List.of(books));
    }
    private static Call reroute(VenueBook... books) { return callAs("reroute(" + show(books) + ")", "reroute", List.of(books)); }
    private static Call rerouteSame(VenueBook... books) { return callAs("reroute(the same books)", "reroute", List.of(books)); }
    /** What happened to a slice that the call before returned. */
    private static Call result(String venue, int price, int asked, int filled) { return Script.call("result", new Slice(venue, price, asked), filled); }
    private static Call down(String venue) { return Script.call("down", venue); }
    private static Call up(String venue) { return Script.call("up", venue); }

    private static Case test(String method, String name, Call... calls) { return ROUTER.test(method, name, calls); }

    // ---------------------------------------------------------------- the levels

    /** 4-1 and 4-2. */
    static List<Case> prices() {
        return List.of(
            test("route", "One exchange has enough", route(BUY, 60, 2510, asks("North", 0, at(2500, 100)))),
            test("route", "No exchange is open", route(BUY, 100, 2510)),
            test("route", "Nobody is selling", route(BUY, 100, 2510, bids("North", 0, at(2490, 100)))),
            test("route", "The lowest price goes first", route(BUY, 150, 2510, asks("North", 0, at(2505, 100)), asks("Harbor", 0, at(2500, 100)))),
            test("route", "Back and forth between two exchanges", route(BUY, 250, 2510, asks("North", 0, at(2500, 100), at(2502, 100)), asks("Harbor", 0, at(2501, 100)))),
            test("route", "Not enough shares", route(BUY, 500, 2510, asks("North", 0, at(2500, 100)), asks("Harbor", 0, at(2501, 100)))),
            test("route", "A fee can make the lower price worse", route(BUY, 100, 2510, asks("North", 20, at(2500, 100)), asks("Harbor", 0, at(2501, 100)))),
            test("route", "A fee of 4 is less than one cent", route(BUY, 100, 2510, asks("North", 0, at(2501, 100)), asks("Harbor", 4, at(2500, 100)))),
            test("route", "An exchange that pays you", route(BUY, 100, 2510, asks("North", 0, at(2500, 100)), asks("Harbor", -20, at(2501, 100)))),
            test("route", "Equal real prices: the earlier exchange goes first", route(BUY, 150, 2510, asks("North", 0, at(2501, 100)), asks("Harbor", 10, at(2500, 100)))),
            test("route", "The limit itself is fine, one cent more isn't", route(BUY, 200, 2500, asks("North", 0, at(2500, 100), at(2501, 100)))),
            test("route", "Every price is past the limit", route(BUY, 100, 2490, asks("North", 0, at(2500, 100)), asks("Harbor", 0, at(2501, 100)))),
            test("route", "The limit is about the listed price", route(BUY, 200, 2500, asks("North", -20, at(2501, 100)), asks("Harbor", 5, at(2500, 100)))),
            test("route", "The same price listed twice", route(BUY, 100, 2510, asks("North", 0, at(2500, 30), at(2500, 40)), asks("Harbor", 0, at(2500, 50)))),
            test("route", "Selling: the highest price goes first", route(SELL, 150, 2490, bids("North", 0, at(2495, 100)), bids("Harbor", 0, at(2500, 100)))),
            test("route", "Selling uses the bids", route(SELL, 100, 2490, new VenueBook("North", 0, List.of(at(2500, 100)), List.of(at(2505, 100))))),
            test("route", "Selling: a fee means you get less", route(SELL, 100, 2490, bids("North", 20, at(2501, 100)), bids("Harbor", 0, at(2500, 100)))),
            test("route", "Selling: equal real prices", route(SELL, 150, 2490, bids("North", 0, at(2500, 100)), bids("Harbor", 10, at(2501, 100)))),
            test("route", "Selling: never below the limit", route(SELL, 200, 2500, bids("North", 0, at(2500, 100), at(2499, 100)))));
    }

    /** 4-3. result returns nothing, so the next order shows what the router remembers. */
    static List<Case> results() {
        VenueBook harbor = asks("Harbor", 0, at(2500, 200)), north = asks("North", 0, at(2505, 500));
        VenueBook third = asks("Harbor", 0, at(2500, 100));
        VenueBook two = asks("Harbor", 0, at(2500, 100), at(2501, 300));
        VenueBook six = asks("Harbor", 0, at(2500, 100), at(2501, 100), at(2502, 100), at(2503, 100), at(2504, 100), at(2505, 100));
        VenueBook tiny = asks("Harbor", 0, at(2500, 5), at(2501, 100));
        VenueBook huge = asks("Harbor", 0, at(2500, 100_000)), hugeNorth = asks("North", 0, at(2505, 500_000));
        VenueBook buyers = bids("Harbor", 0, at(2495, 200)), moreBuyers = bids("North", 0, at(2490, 500));
        List<Case> all = new ArrayList<>(prices());
        all.addAll(List.of(
            test("route", "Everything was really there", route(BUY, 200, 2510, harbor, north), result("Harbor", 2500, 200, 200), routeSame(BUY, 200, 2510, harbor, north)),
            test("route", "Half of it was really there", route(BUY, 200, 2510, harbor, north), result("Harbor", 2500, 200, 100), routeSame(BUY, 200, 2510, harbor, north)),
            test("route", "Rounded down", route(BUY, 30, 2510, third, north), result("Harbor", 2500, 30, 10), routeSame(BUY, 100, 2510, third, north)),
            test("route", "Results are added up, for all prices", route(BUY, 400, 2510, two, north), result("Harbor", 2500, 100, 100), result("Harbor", 2501, 300, 100), routeSame(BUY, 400, 2510, two, north)),
            test("route", "Each exchange has its own results", route(BUY, 300, 2510, harbor, north), result("North", 2505, 100, 100), result("Harbor", 2500, 200, 100), routeSame(BUY, 300, 2510, harbor, north)),
            test("route", "Nothing was there: count on a tenth", route(BUY, 200, 2510, harbor, north), result("Harbor", 2500, 200, 0), routeSame(BUY, 200, 2510, harbor, north)),
            test("route", "A price that comes to 0 shares is skipped", route(BUY, 5, 2510, tiny, north), result("Harbor", 2500, 5, 0), routeSame(BUY, 50, 2510, tiny, north)),
            test("route", "A sixth result pushes out the first", route(BUY, 600, 2510, six), result("Harbor", 2500, 100, 0), result("Harbor", 2501, 100, 100), result("Harbor", 2502, 100, 100),
                result("Harbor", 2503, 100, 100), result("Harbor", 2504, 100, 100), result("Harbor", 2505, 100, 100), route(BUY, 200, 2510, harbor, north)),
            test("route", "Results from buying count for selling", route(BUY, 200, 2510, harbor), result("Harbor", 2500, 200, 100), route(SELL, 200, 2490, buyers, moreBuyers)),
            test("route", "Numbers too big for an int", route(BUY, 100_000, 2510, huge, hugeNorth), result("Harbor", 2500, 100_000, 50_000), routeSame(BUY, 100_000, 2510, huge, hugeNorth))));
        return all;
    }

    /** 4-4. */
    static List<Case> outages() {
        VenueBook harbor = asks("Harbor", 0, at(2500, 100)), north = asks("North", 0, at(2505, 500));
        VenueBook shows200 = asks("Harbor", 0, at(2500, 200));
        VenueBook buyers = bids("Harbor", 0, at(2500, 100)), moreBuyers = bids("North", 0, at(2495, 500));
        List<Case> all = new ArrayList<>(results());
        all.addAll(List.of(
            test("route", "Nothing goes to an exchange that's down", down("Harbor"), route(BUY, 100, 2510, harbor, north)),
            test("route", "Every exchange is down", down("Harbor"), down("North"), route(BUY, 100, 2510, harbor, north)),
            test("route", "It works again", down("Harbor"), route(BUY, 50, 2510, harbor), up("Harbor"), routeSame(BUY, 50, 2510, harbor)),
            test("route", "Down twice, up once", down("Harbor"), down("Harbor"), up("Harbor"), route(BUY, 100, 2510, harbor, north)),
            test("route", "Up without being down", up("Harbor"), route(BUY, 100, 2510, harbor, north)),
            test("route", "Results are kept during an outage", route(BUY, 200, 2510, shows200, north), result("Harbor", 2500, 200, 100), down("Harbor"), up("Harbor"), routeSame(BUY, 200, 2510, shows200, north)),

            test("reroute", "There has been no order yet", reroute(harbor, north)),
            test("reroute", "Everything is on its way", route(BUY, 100, 2510, harbor), reroute(north)),
            test("reroute", "Everything is filled", route(BUY, 100, 2510, harbor), result("Harbor", 2500, 100, 100), reroute(north)),
            test("reroute", "Shares that weren't filled", route(BUY, 100, 2510, harbor), result("Harbor", 2500, 100, 40), reroute(north)),
            test("reroute", "Shares that had no place before", route(BUY, 150, 2510, harbor), reroute(north)),
            test("reroute", "Two results that both fell short", route(BUY, 200, 2510, harbor, north), result("Harbor", 2500, 100, 70), result("North", 2505, 100, 80), reroute(asks("Union", 0, at(2500, 500)))),
            test("reroute", "Asking twice sends nothing twice", route(BUY, 150, 2510, harbor), reroute(north), rerouteSame(north)),
            test("reroute", "New slices can fall short too", route(BUY, 100, 2510, harbor), result("Harbor", 2500, 100, 40), reroute(north), result("North", 2505, 60, 50), reroute(asks("Union", 0, at(2500, 500)))),
            test("reroute", "It counts on what was really there", route(BUY, 200, 2510, shows200, north), result("Harbor", 2500, 200, 80), rerouteSame(shows200, north)),
            test("reroute", "Your shares are at an exchange that went down", route(BUY, 100, 2510, harbor, north), down("Harbor"), rerouteSame(harbor, north)),
            test("reroute", "A late answer from an exchange that's down", route(BUY, 100, 2510, harbor, north), down("Harbor"), result("Harbor", 2500, 100, 30), rerouteSame(harbor, north)),
            test("reroute", "The order's limit still counts", route(BUY, 150, 2503, harbor), reroute(north)),
            test("reroute", "The rest of a sell order", route(SELL, 100, 2490, buyers, moreBuyers), result("Harbor", 2500, 100, 0), down("Harbor"), rerouteSame(buyers, moreBuyers)),
            test("reroute", "A new order forgets the last one", route(BUY, 100, 2510, harbor), result("Harbor", 2500, 100, 40), route(BUY, 50, 2510, north), reroute(asks("Union", 0, at(2500, 500))))));
        return all;
    }
}
