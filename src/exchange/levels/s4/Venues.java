package exchange.levels.s4;

import desk.PriceLevel;
import desk.Side;
import desk.Slice;
import desk.VenueBook;
import exchange.core.Day;
import exchange.core.Day.Tone;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/** What set 4 shares: a trusted router, random exchanges, and how to compare and show slices. */
final class Venues {
    private Venues() {}

    static final String[] NAMES = {"North", "Harbor", "Delta", "Union"};

    interface Calls {
        List<Slice> route(Side side, int shares, int limit, List<VenueBook> books);
        List<Slice> reroute(List<VenueBook> books);
        void result(Slice asked, int filled);
        void down(String venue);
        void up(String venue);
    }

    /** A book as one bullet in a brief. */
    static String bullet(VenueBook b) {
        return "- " + b.venue() + ", fee " + b.fee() + ". `asks`: " + spots(b.asks()) + ". `bids`: " + spots(b.bids()) + ".";
    }
    private static String spots(List<PriceLevel> levels) { return String.join(", ", levels.stream().map(l -> l.shares() + " at " + l.price()).toList()); }

    /** A call to route in a worked example. */
    static String routeCall(Side side, int shares, int limit) { return "route(" + side + ", " + shares + ", " + limit + ", books)"; }

    /** One line of one exchange's book. Cost is in tenths of a cent, and lower is always better. */
    private record Line(int cost, int venue, String name, int price, int shares) {}
    private record Result(int asked, int filled) {}

    /** Lists every price on offer and sorts them all. Slow, and easy to trust. */
    static final class Reference {
        final Map<String, Deque<Result>> results = new HashMap<>();
        final Set<String> down = new HashSet<>();
        Side side;
        int limit, need;

        List<Slice> route(Side side, int shares, int limit, List<VenueBook> books) {
            this.side = side;
            this.limit = limit;
            need = shares;
            return reroute(books);
        }

        List<Slice> reroute(List<VenueBook> books) {
            List<Slice> out = new ArrayList<>();
            if (side == null) return out;
            List<Line> all = new ArrayList<>();
            for (int v = 0; v < books.size(); v++) {
                VenueBook b = books.get(v);
                if (down.contains(b.venue())) continue;
                for (PriceLevel l : lines(b, side)) {
                    int n = usable(b.venue(), l.shares());
                    if (n > 0 && within(side, l.price(), limit)) all.add(new Line(cost(side, l.price(), b.fee()), v, b.venue(), l.price(), n));
                }
            }
            all.sort(Comparator.comparingInt(Line::cost).thenComparingInt(Line::venue)); // stable, so one exchange's lines stay in order
            for (Line l : all) {
                int n = Math.min(need, l.shares());
                if (n == 0) break;
                need -= n;
                Slice last = out.isEmpty() ? null : out.getLast();
                if (last != null && last.venue().equals(l.name()) && last.price() == l.price()) out.set(out.size() - 1, new Slice(l.name(), l.price(), last.shares() + n));
                else out.add(new Slice(l.name(), l.price(), n));
            }
            return out;
        }

        int usable(String venue, int shown) {
            Deque<Result> d = results.get(venue);
            if (d == null) return shown;
            return (int) Math.max((long) shown * filled(venue) / asked(venue), shown / 10);
        }
        long asked(String venue) { return results.getOrDefault(venue, new ArrayDeque<>()).stream().mapToLong(Result::asked).sum(); }
        long filled(String venue) { return results.getOrDefault(venue, new ArrayDeque<>()).stream().mapToLong(Result::filled).sum(); }

        void result(Slice asked, int filled) {
            Deque<Result> d = results.computeIfAbsent(asked.venue(), k -> new ArrayDeque<>());
            d.addLast(new Result(asked.shares(), filled));
            if (d.size() > 5) d.removeFirst();
            need += asked.shares() - filled;
        }
        void down(String venue) { down.add(venue); }
        void up(String venue) { down.remove(venue); }
    }

    static List<PriceLevel> lines(VenueBook b, Side side) { return side == Side.BUY ? b.asks() : b.bids(); }
    static boolean within(Side side, int price, int limit) { return side == Side.BUY ? price <= limit : price >= limit; }
    /** What a share costs in tenths of a cent, or minus what it brings in. Lower is better either way. */
    static int cost(Side side, int price, int fee) { return side == Side.BUY ? price * 10 + fee : -(price * 10 - fee); }

    /** Four exchanges around the same price. With repeats, some list one price twice. */
    static List<VenueBook> books(Random r, int mid, int[] fees, boolean repeats) {
        List<VenueBook> out = new ArrayList<>();
        for (int i = 0; i < NAMES.length; i++)
            out.add(new VenueBook(NAMES[i], fees[i], levels(r, mid - 1, -1, repeats), levels(r, mid + 1, 1, repeats)));
        return out;
    }

    private static List<PriceLevel> levels(Random r, int from, int step, boolean repeats) {
        List<PriceLevel> out = new ArrayList<>();
        int price = from + step * r.nextInt(3), n = r.nextInt(3, 7);
        for (int i = 0; i < n; i++) {
            out.add(new PriceLevel(price, 10 * r.nextInt(3, 31)));
            if (!repeats || r.nextInt(4) > 0) price += step * r.nextInt(1, 3);
        }
        return out;
    }

    static String wants(Side side, int shares, int limit) {
        return (side == Side.BUY ? "Buy " : "Sell ") + String.format("%,d", shares) + (side == Side.BUY ? " for at most " : " for at least ") + Day.money(limit);
    }

    static String show(List<Slice> slices) {
        if (slices.isEmpty()) return "nothing";
        List<String> out = new ArrayList<>();
        for (Slice s : slices) {
            if (out.size() == 8) { out.add("and more"); break; }
            out.add(show(s));
        }
        return String.join(", then ", out);
    }
    static String show(Slice s) { return s == null ? "null" : s.shares() + " to " + s.venue() + " at " + Day.money(s.price()); }

    /** Short enough for the LED wall. */
    private static String brief(long n) { return n < 100_000 ? "" + n : n / 1000 + "K"; }

    static long total(List<Slice> slices) { return slices.stream().mapToLong(s -> s == null ? 0 : s.shares()).sum(); }

    static void table(Day day, Side side, List<VenueBook> books, Reference ref, boolean fees, boolean record) {
        List<String> columns = new ArrayList<>(List.of("Exchange"));
        if (fees) columns.add("Fee in cents");
        if (record) columns.add("Last 5 results");
        columns.add("Shows");
        List<List<String>> rows = new ArrayList<>();
        for (VenueBook b : books) {
            List<String> row = new ArrayList<>(List.of(b.venue()));
            if (fees) row.add(String.format("%.1f", b.fee() / 10.0));
            if (record) row.add(ref.down.contains(b.venue()) ? "down" : ref.results.containsKey(b.venue()) ? ref.filled(b.venue()) + " of " + ref.asked(b.venue()) : "none yet");
            row.add((side == Side.BUY ? "sellers: " : "buyers: ") + String.join(", ", lines(b, side).stream().map(l -> l.shares() + " at " + Day.money(l.price())).toList()));
            rows.add(row);
        }
        day.table("The exchanges", columns, rows);
    }

    /** Logs the player's slices and compares them. need is how many shares may be sent at most. */
    static boolean compare(Day day, List<Slice> yours, List<Slice> right, Side side, int need, int limit, Day.Goal best, Day.Goal safe) {
        if (yours == null) { best.fail("You returned null. When there's nothing to send, return an empty list"); return false; }
        int shown = 0;
        for (Slice s : yours) {
            if (shown++ == 10) { day.line(Tone.DIM, "and " + (yours.size() - 10) + " more"); break; }
            day.line(Tone.DEAL, "Send " + show(s));
        }
        if (yours.isEmpty()) day.line(Tone.DIM, "You send nothing");
        long total = total(yours);
        day.led(yours.equals(right) ? Tone.DEAL : Tone.BAD, need == 0 && total == 0 ? "NOTHING" : (side == Side.BUY ? "BUY " : "SELL ") + brief(need), need == 0 && total == 0 ? "TO PLACE" : "SENT " + brief(total));
        boolean ok = safe.expect(total <= need, "You sent " + total + " shares, but only " + need + " were needed");
        for (Slice s : yours) {
            if (s == null || s.shares() > 0 && within(side, s.price(), limit)) continue;
            ok = safe.expect(false, s.shares() <= 0 ? "A slice has " + s.shares() + " shares. Leave out slices with nothing in them"
                : Day.money(s.price()) + " at " + s.venue() + " is past the limit of " + Day.money(limit));
            break;
        }
        if (!yours.equals(right)) { best.fail("Should have been: " + show(right)); return false; }
        if (total < need) day.line(Tone.FACT, "There's no good place for the other " + (need - total));
        return ok;
    }

    /** Average price of these slices in cents, before fees. */
    static double average(List<Slice> slices) {
        return slices.stream().mapToDouble(s -> (double) s.price() * s.shares()).sum() / total(slices);
    }

    /** The slices if the whole order had to go to one exchange: the cheapest one that has enough. Null if none has. */
    static List<Slice> oneExchange(Side side, int shares, int limit, List<VenueBook> books) {
        List<Slice> best = null;
        for (VenueBook b : books) {
            List<Slice> only = new Reference().route(side, shares, limit, List.of(b));
            if (total(only) == shares && (best == null || cost(side, only, books) < cost(side, best, books))) best = only;
        }
        return best;
    }

    /** Total cost with fees, in tenths of a cent. */
    static long cost(Side side, List<Slice> slices, List<VenueBook> books) {
        long sum = 0;
        for (Slice s : slices) for (VenueBook b : books) if (b.venue().equals(s.venue())) sum += (long) s.shares() * cost(side, s.price(), b.fee());
        return sum;
    }
}
