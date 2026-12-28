package exchange.floor;

import desk.PriceLevel;
import desk.Side;
import desk.Slice;
import desk.VenueBook;
import exchange.core.Day.Tone;
import exchange.core.Day.Unit;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

/** Client orders split between four exchanges, some of which show shares that aren't there, or stop answering with orders in hand. */
public final class Scene4 extends Scene {
    private static final double END = 32.5, GAP = 1.1;
    private static final int ORDERS = 28, LOT = 100;
    private static final List<String> NAMES = List.of("North", "East", "Harbor", "Union");
    private static final int[] FEES = {10, 3, 1, -4}; // tenths of a cent a share
    /** Shares in one client order, and cents a share that late shares cost extra, for each day. */
    private static final int[] SIZE = {2_000, 2_000, 3_000, 4_000, 5_000}, LATE = {6, 6, 4, 14, 18};
    /** The part of the shares shown that is really there. */
    private static final double[][] HONEST = {{1, 1, 1, 1}, {1, 1, .97, 1}, {1, 1, 0, 1}, {1, 1, .9, 1}, {1, .97, 0, 1}};

    /** An exchange that stops working while it holds the shares of order `from`, and works again before order `to`. */
    private record Outage(int venue, int from, int to) {}
    private static final List<List<Outage>> OUTAGES = List.of(List.of(), List.of(), List.of(),
        List.of(new Outage(3, 6, 17)), List.of(new Outage(3, 4, 13), new Outage(1, 10, 20), new Outage(3, 22, 26)));

    /** Everything the last level's router can do. Earlier ones lack some of it, so check with has first. */
    interface Calls {
        List<Slice> route(Side side, int shares, int limit, List<VenueBook> books);
        void result(Slice asked, int filled);
        List<Slice> reroute(List<VenueBook> books);
        void down(String venue);
        void up(String venue);
    }

    @Override public String set() { return "4"; }
    @Override public String station() { return "Router"; }
    @Override public String title() { return "The outage"; }
    @Override public String about() { return "Clients send you orders, and your router splits each one between four exchanges. Every share should get the best price there is, and none should get stuck at an exchange that isn't answering."; }
    @Override public String file() { return "Router"; }
    @Override public List<String> levels() { return List.of("4-1", "4-2", "4-3", "4-4"); }
    @Override public String struggle() { return "first-router-2"; }
    @Override public int struggleDay() { return 5; }
    @Override public List<String> days() {
        return List.of("Four exchanges, four fees, and everything works.", "Harbor shows a few shares that aren't there.", "The shares Harbor shows are all gone by the time you ask.",
            "Union stops answering while it has your orders.", "Three outages, and Harbor can't be believed.");
    }

    /** One exchange during one client order. */
    private static final class Venue {
        final int[] price = new int[5], shown = new int[5], real = new int[5];

        Venue(Random r, int best, double honest) {
            for (int i = 0; i < 5; i++) {
                price[i] = best + i;
                shown[i] = LOT * (4 + r.nextInt(7)) * (i + 2) / (honest == 0 ? 4 : 2);
                real[i] = (int) (shown[i] * honest);
            }
        }

        VenueBook book(int v) {
            List<PriceLevel> asks = new ArrayList<>();
            for (int i = 0; i < 5; i++) if (shown[i] > 0) asks.add(new PriceLevel(price[i], shown[i]));
            return new VenueBook(NAMES.get(v), FEES[v], List.of(new PriceLevel(price[0] - 2, LOT)), List.copyOf(asks));
        }
    }

    /** What has happened to one client order. Money is in cents. */
    private static final class Order {
        final Venue[] venues = new Venue[4];
        int filled, asked;
        double paid;

        /** Buys what's there at the slice's price or better, up to max shares. */
        int fill(int v, Slice s, int max) {
            int left = Math.min(max, s.shares()), got = 0;
            for (int i = 0; i < 5 && left > 0; i++) {
                if (venues[v].price[i] > s.price()) break;
                int n = Math.min(left, venues[v].real[i]);
                venues[v].real[i] -= n;
                left -= n;
                got += n;
                paid += n * (venues[v].price[i] + FEES[v] / 10.0);
            }
            filled += got;
            return got;
        }

        /** Shares asked for are no longer shown. A price where nothing is left disappears. */
        void hide(int v, Slice s) {
            int left = s.shares();
            for (int i = 0; i < 5 && left > 0; i++) if (venues[v].price[i] <= s.price()) {
                int n = Math.min(left, venues[v].shown[i]);
                venues[v].shown[i] = venues[v].real[i] == 0 ? 0 : venues[v].shown[i] - n;
                left -= n;
            }
        }
    }

    /** The lowest average cost of this many shares that are really there, in cents, on exchanges that work. */
    private static double best(Venue[] venues, Set<Integer> down, int shares) {
        List<double[]> all = new ArrayList<>();
        for (int v = 0; v < 4; v++) if (!down.contains(v)) for (int i = 0; i < 5; i++) all.add(new double[] {venues[v].price[i] + FEES[v] / 10.0, venues[v].real[i]});
        all.sort((a, b) -> Double.compare(a[0], b[0]));
        double cost = 0;
        int left = shares;
        for (double[] x : all) { double n = Math.min(left, x[1]); cost += n * x[0]; left -= (int) n; }
        return cost / (shares - left);
    }

    /** The cost of the dearest share in the best split. Every share that costs less should be bought first. */
    private static double dearest(Venue[] venues, int[][] real, Set<Integer> down, int shares) {
        List<double[]> all = new ArrayList<>();
        for (int v = 0; v < 4; v++) if (!down.contains(v)) for (int i = 0; i < 5; i++) if (real[v][i] > 0) all.add(new double[] {venues[v].price[i] + FEES[v] / 10.0, real[v][i]});
        all.sort((a, b) -> Double.compare(a[0], b[0]));
        int left = shares;
        for (double[] x : all) { left -= (int) x[1]; if (left <= 0) return x[0]; }
        return all.isEmpty() ? 0 : all.getLast()[0];
    }

    private static boolean has(String method) {
        try {
            return Arrays.stream(Class.forName("Router").getDeclaredMethods()).anyMatch(m -> m.getName().equals(method));
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    private final List<Object> seen = new ArrayList<>(); // each client order, for the picture
    private int nonsense;

    /** The slices that can be sent. Anything else the player returned is counted and dropped. */
    private List<Slice> usable(List<Slice> answer) {
        List<Slice> out = new ArrayList<>();
        if (answer == null) { nonsense++; return out; }
        for (Slice x : answer) {
            if (x == null || x.shares() <= 0 || x.shares() > 1_000_000 || x.venue() == null || !NAMES.contains(x.venue()) || out.size() == 200) nonsense++; else out.add(x);
        }
        return out;
    }

    @Override public void play(Shift s) {
        int size = SIZE[s.day - 1], late = LATE[s.day - 1];
        double[] honest = HONEST[s.day - 1];
        List<Outage> outages = OUTAGES.get(s.day - 1);
        Random r = new Random(11 + s.day);
        Calls you = s.create(Calls.class, "Router");
        boolean learns = has("result"), reroutes = has("reroute") && has("down") && has("up");

        s.end = END;
        s.clock = "Each second is about one client order. What counts here is where they go, not how fast your code is.";
        s.client(String.format("%d clients want %,d ACME each", ORDERS, size), "They want the best price there is when they ask, fees included.");
        s.chart("Average cost of a share, with fees", Unit.MONEY, true);
        s.wall(0, "ACME orders", String.valueOf(ORDERS), Tone.PLAIN);
        double[] at = new double[ORDERS], ideal = new double[ORDERS], yours = new double[ORDERS];
        Set<Integer> down = new HashSet<>();
        List<double[]> tooLate = new ArrayList<>();
        int lateShares = 0, extraShares = 0, dead = 0;
        double lost = 0, mid = 2500;

        for (int k = 0; k < ORDERS; k++) {
            double t = .8 + k * GAP;
            mid += .8 + r.nextGaussian() * 1.6;
            for (Outage o : outages) if (o.to == k) {
                down.remove(o.venue);
                if (reroutes) you.up(NAMES.get(o.venue));
                s.mark(t - .1, NAMES.get(o.venue) + " is back", Tone.FACT);
                s.wall(t - .1, NAMES.get(o.venue), "Back", Tone.FACT);
            }
            Order order = new Order();
            for (int v = 0; v < 4; v++) // a dead exchange still shows its last prices, which look better and better
                order.venues[v] = new Venue(r, (int) mid + r.nextInt(3) - (v == 2 && honest[2] < .5 || down.contains(v) ? 2 : 0), honest[v]);
            int breaks = -1;
            for (Outage o : outages) if (o.from == k) breaks = o.venue;
            Set<Integer> closed = new HashSet<>(down);
            if (breaks >= 0) closed.add(breaks);
            double fair = best(order.venues, closed, size);
            int[][] shown = new int[4][], real = new int[4][];
            for (int v = 0; v < 4; v++) { shown[v] = order.venues[v].shown.clone(); real[v] = order.venues[v].real.clone(); }
            int[] sentTo = new int[4], stuck = new int[4];

            Map<Slice, Integer> waiting = new IdentityHashMap<>(); // slices with no answer yet, and how many shares did trade
            List<Slice> unanswered = new ArrayList<>();
            List<Slice> next = usable(you.route(Side.BUY, size, (int) mid + 40, books(order)));
            double now = t;
            for (int round = 0; round < 6; round++) {
                List<Slice> sent = next;
                for (Slice x : sent) {
                    int v = NAMES.indexOf(x.venue());
                    order.asked += x.shares();
                    sentTo[v] += x.shares();
                    if (down.contains(v)) dead += x.shares();
                    if (down.contains(v) || v == breaks) {
                        waiting.put(x, down.contains(v) ? 0 : order.fill(v, x, x.shares() * 2 / 5));
                        unanswered.add(x);
                        stuck[v] += x.shares() - waiting.get(x);
                    }
                }
                if (breaks >= 0 && !down.contains(breaks)) {
                    String name = NAMES.get(breaks);
                    down.add(breaks);
                    if (reroutes) you.down(name);
                    s.mark(now + .05, name + " stops answering", Tone.BAD);
                    s.wall(now + .05, name, "Down", Tone.BAD);
                }
                for (Slice x : sent) if (!waiting.containsKey(x)) {
                    int v = NAMES.indexOf(x.venue()), got = order.fill(v, x, x.shares());
                    order.hide(v, x);
                    if (learns) you.result(x, got);
                }
                now += .1;
                if (!reroutes || round == 5) break;
                if (round == 3) for (Slice x : unanswered) you.result(x, waiting.get(x)); // the late answers arrive
                if (round == 3) unanswered.clear();
                next = usable(you.reroute(books(order)));
            }
            if (learns) for (Slice x : unanswered) you.result(x, waiting.get(x));

            int kept = Math.min(order.filled, size), surplus = order.filled - kept, missed = size - kept;
            double average = order.filled == 0 ? 0 : order.paid / order.filled, dear = Math.max(0, (average - fair) * kept) / 100;
            double lateCost = missed * (double) late / 100, surplusCost = surplus * (double) late / 100, done = t + .6;
            s.money(done, size * .005, "Fees");
            if (dear > 0) s.money(done, -dear, "Paid more than the best price");
            if (missed > 0) s.money(done, -lateCost, "Shares bought too late");
            if (surplus > 0) s.money(done, -surplusCost, "Bought shares nobody ordered");
            lost += lateCost;
            lateShares += missed;
            tooLate.add(new double[] {done, missed});
            extraShares += surplus;
            List<Object> places = new ArrayList<>();
            for (int v = 0; v < 4; v++) {
                List<Object> blocks = new ArrayList<>();
                for (int i = 0; i < 5; i++) blocks.add(List.of(order.venues[v].price[i] + FEES[v] / 10.0, shown[v][i], real[v][i], real[v][i] - order.venues[v].real[i]));
                places.add(exchange.core.Day.map("blocks", blocks, "sent", sentTo[v], "stuck", stuck[v], "down", closed.contains(v)));
            }
            seen.add(exchange.core.Day.map("t", t, "places", places, "line", dearest(order.venues, real, closed, size), "want", size, "got", kept, "extra", surplus, "over", Math.round((dear + lateCost + surplusCost) * 100) / 100.0));
            at[k] = done;
            ideal[k] = fair;
            yours[k] = kept == 0 ? fair + late : (average * kept + (fair + late) * missed) / size;
            if (yours[k] < fair) yours[k] = fair;
            boolean bad = dear + lateCost + surplusCost > size * .005;
            s.dot(done, fair, yours[k], bad ? Tone.BAD : Tone.BUY);
            s.progress(done, (k + 1) / (double) ORDERS, String.format("%d of %d orders done", k + 1, ORDERS));
            if (breaks < 0) s.wall(done, String.format("ACME %.2f", fair / 100), bad ? "Late" : "Filled", bad ? Tone.BAD : Tone.PLAIN);
            List<List<String>> rows = new ArrayList<>();
            for (int v = 0; v < 4; v++) rows.add(List.of(NAMES.get(v), String.format("%+.1f¢ fee", FEES[v] / 10.0), down.contains(v) ? "not answering" : "open"));
            s.table(done, "Exchanges", rows);
        }

        s.line("best price there was", Tone.PLAIN, at, ideal);
        s.line("you paid", Tone.BUY, at, yours);
        s.tally("Shares bought too late", tooLate);
        s.view("split", "names", NAMES, "orders", seen);
        double all = (double) ORDERS * size;
        double above = 0;
        for (int k = 0; k < ORDERS; k++) above += yours[k] - ideal[k];
        s.number("Paid above the best price", String.format("%.2f cents a share", above / ORDERS));
        s.number("Shares bought too late", String.format("%,d of %,.0f", lateShares, all));
        s.number("Shares sent to an exchange that was down", String.format("%,d", dead));
        if (extraShares > 0) s.number("Shares nobody ordered", String.format("%,d", extraShares));
        if (nonsense > 0) s.number("Answers that couldn't be used", String.format("%,d", nonsense));
        s.verdict(lateShares > 0 ? String.format("%,d shares weren't bought when the client asked. By the time they were, the price was %d cents higher.", lateShares, late)
            : "Every share was bought while the client's price was still there.");
    }

    private static List<VenueBook> books(Order o) {
        List<VenueBook> out = new ArrayList<>();
        for (int v = 0; v < 4; v++) out.add(o.venues[v].book(v));
        return out;
    }
}
