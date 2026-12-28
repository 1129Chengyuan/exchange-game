package exchange.floor;

import desk.Order;
import desk.Report;
import desk.Side;
import exchange.core.Day.Tone;
import exchange.core.Day.Unit;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.List;
import java.util.PriorityQueue;
import java.util.Random;
import java.util.function.IntConsumer;

/** A buying program asks the player's OrderTracker what's still missing, and orders exactly that. Wrong counts buy the wrong amount. */
public final class Scene2 extends Scene {
    private static final double END = 21, FULL = 16, STOP = 18.5, EVERY = .25;
    private static final int TARGET = 100_000, BIGGEST = 4000, MORNING = 4000;
    private static final double FEE = .0025, PENALTY = .6;
    /** Times slower than real life. */
    private static final double[] SLOWER = {40, 100, 350, 1_000, 1_700};
    /** Chance that a fill's report comes twice, and how many seconds reports can be held up. */
    private static final double[] TWICE = {0, .12, .2, .3, .4}, HELD = {0, .3, .5, .7, .9};

    interface Calls { int filled(long id);
        void sent(Order order);
        void on(Report report);
        int left(long id);
        int position(String stock);
        List<Long> open();
    }

    @Override public String set() { return "2"; }
    @Override public String station() { return "Order tracker"; }
    @Override public String title() { return "The echo"; }
    @Override public String about() { return "A program buys 100,000 ACME for a client in small orders. It asks your class what's still missing, and orders that. If your class counts wrong, it buys the wrong amount."; }
    @Override public String file() { return "OrderTracker"; }
    @Override public List<String> levels() { return List.of("2-1", "2-2"); }
    @Override public String struggle() { return "counts-twice-1"; }
    @Override public int struggleDay() { return 3; }
    @Override public List<String> days() {
        return List.of("Every report arrives once and in order.", "Some reports arrive late, and some twice.", "One fill in five is reported twice.", "Almost a third are repeated, and it's busy.", "The network is falling apart.");
    }

    /** One call to the tracker: an order that was sent, a report, or a question about what's missing. */
    private record Call(double at, Order sent, Report report) {}
    private record Event(double at, long order, Report report) {}

    private static double rise(double t) { return 80 * t / END + 3 * Math.sin(t * 1.7); }

    @Override public void play(Shift s) {
        int d = s.day - 1;
        List<Order> morning = new ArrayList<>();
        for (int i = 1; i <= MORNING; i++) morning.add(new Order(i, "Juniper", "BOLT", i % 2 == 0 ? Side.BUY : Side.SELL, 4000, 100));

        // First the day itself, with the tracker's own answers deciding what is ordered.
        Calls you = open(s, morning);
        List<Call> calls = new ArrayList<>();
        PriorityQueue<Event> coming = new PriorityQueue<>(Comparator.comparingDouble(Event::at));
        List<double[]> trades = new ArrayList<>(); // time, shares
        List<Integer> asked = new ArrayList<>(), says = new ArrayList<>(); // for each question
        long id = MORNING + 1, fill = MORNING + 1;
        int twice = 0, orders = 0;
        // For the picture: every order with what really traded, and what the tracker says after each report.
        Map<Long, List<Object>> traded = new LinkedHashMap<>();
        Map<Long, List<int[]>> heard2 = new HashMap<>(); // index of the call, then the answer
        Map<Long, double[]> placed = new HashMap<>();
        for (double t = .5; t < END - .3; t += EVERY) {
            while (!coming.isEmpty() && coming.peek().at <= t) {
                Event e = coming.poll();
                you.on(e.report);
                calls.add(new Call(e.at, null, e.report));
                heard2.get(e.order).add(new int[] {calls.size() - 1, you.filled(e.order), e.report instanceof Report.Cancelled ? 1 : 0});
            }
            if (t > STOP) continue;
            int[] a = question(you);
            calls.add(new Call(t, null, null));
            long want = Math.round(Math.min(1, t / FULL) * TARGET / 100) * 100 - (long) a[0] - a[1];
            int n = (int) Math.max(0, Math.min(BIGGEST, want));
            says.add(a[0]);
            asked.add(n);
            if (n == 0) continue;
            Order o = new Order(id, "Juniper", "ACME", Side.BUY, 2600, n);
            you.sent(o);
            List<Object> mine = new ArrayList<>();
            traded.put(id, mine);
            heard2.put(id, new ArrayList<>());
            placed.put(id, new double[] {t, n});
            int sum = 0;
            calls.add(new Call(t, o, null));
            // What the exchange does with it depends only on which order it is, never on what the player's code did before.
            Random r = new Random(orders++ * 31L + 5);
            double at = t + .06 + .05 * r.nextDouble();
            coming.add(new Event(at, id, new Report.Accepted(id)));
            boolean calm = t > FULL - 3; // no report is late near the end, so a tracker that counts right can finish exactly
            boolean cancelled = n > 300 && r.nextInt(4) == 0;
            int left = cancelled ? n * 6 / 10 : n, parts = Math.clamp(left / 50, 1, 14 + r.nextInt(12));
            for (int k = parts; k > 0; k--) {
                int part = k == 1 ? left : left / k;
                left -= part;
                at += .02 + .05 * r.nextDouble();
                Report f = new Report.Fill(id, fill++, 2500 + (int) rise(at), part);
                trades.add(new double[] {at, part});
                sum += part;
                mine.add(Shift.round(at));
                mine.add(sum);
                double heard = at + (r.nextInt(3) == 0 && !calm ? HELD[d] * r.nextDouble() : 0);
                coming.add(new Event(heard, id, f));
                if (r.nextDouble() < TWICE[d]) { twice++; coming.add(new Event(heard + .05 + HELD[d] * r.nextDouble(), id, f)); }
            }
            if (cancelled) coming.add(new Event(at + .03, id, new Report.Cancelled(id)));
            id++;
        }

        // Then the same calls again, timed.
        int count = calls.size();
        double[] in = calls.stream().mapToDouble(Call::at).toArray();
        double[] took = s.time(count, () -> {
            Calls x = open(s, morning);
            return (IntConsumer) i -> {
                Call c = calls.get(i);
                if (c.report != null) x.on(c.report); else if (c.sent != null) x.sent(c.sent); else question(x);
            };
        });
        double[] out = Shift.through(in, took, SLOWER[d]);

        s.end = END;
        s.clock = String.format("One second here is %s thousandths of a second.", exact(1e3 / SLOWER[d]));
        s.client("Juniper wants exactly 100,000 shares of ACME", "The program buys whatever your tracker says is still missing. A wrong count means the wrong number of shares.");
        s.chart("Shares of ACME", Unit.SHARES, true);
        s.wall(0, "Juniper buys", "100,000", Tone.PLAIN);
        if (d > 0) s.mark(.6, "Some reports come late or twice", Tone.FACT);
        s.mark(STOP, "Last orders", Tone.DIM);
        trades.sort(Comparator.comparingDouble(x -> x[0]));
        double[] when = new double[trades.size() + 1], own = new double[when.length];
        for (int i = 1; i < when.length; i++) {
            when[i] = trades.get(i - 1)[0];
            own[i] = own[i - 1] + trades.get(i - 1)[1];
            double shares = Math.min(own[i], TARGET) - Math.min(own[i - 1], TARGET);
            if (shares > 0) s.money(when[i], shares * FEE * s.day, "Fees");
            s.progress(when[i], Math.min(1, own[i] / TARGET), String.format("%,.0f really bought", own[i]));
        }
        s.line("you own", Tone.PLAIN, when, own);

        List<Double> told = new ArrayList<>(List.of(0.0)), value = new ArrayList<>(List.of(0.0));
        Tone[] tones = new Tone[count];
        double slow = 0, total = 0, worst = 0;
        int q = 0, most = 0, late = 0;
        for (int i = 0; i < count; i++) {
            Call c = calls.get(i);
            total += took[i];
            most = Math.max(most, i - Shift.last(out, in[i]));
            tones[i] = c.report instanceof Report.Fill ? Tone.PLAIN : c.report == null && c.sent == null ? Tone.DEAL : Tone.DIM;
            if (c.report != null || c.sent != null) continue;
            told.add(out[i]);
            value.add((double) says.get(q));
            // The price climbs all day, so an order that waits for its answer pays more.
            double wait = out[i] - in[i], cost = asked.get(q) * Math.max(0, rise(Math.min(out[i], END)) - rise(in[i])) / 100;
            if (wait > .2 && cost > .5) { s.money(Math.min(out[i], END - .1), -cost, "Orders sent too late"); slow += cost; late++; }
            worst = Math.max(worst, wait);
            q++;
        }
        double[] at = told.stream().mapToDouble(x -> x).toArray(), v = value.stream().mapToDouble(x -> x).toArray();
        s.line("your tracker says", Tone.BUY, at, v);
        s.queue("Reports and questions waiting for your class", "Order tracker", in, out, tones);
        List<Object> tiles = new ArrayList<>();
        traded.forEach((order, real) -> {
            List<Object> yours = new ArrayList<>();
            double over = END + 1;
            for (int[] h : heard2.get(order)) {
                yours.add(Shift.round(out[h[0]]));
                yours.add(h[1]);
                if (h[2] == 1) over = out[h[0]];
            }
            tiles.add(exchange.core.Day.map("t", placed.get(order)[0], "shares", (int) placed.get(order)[1], "real", real, "says", yours, "cancelled", Shift.round(over)));
        });
        s.view("tiles", "orders", tiles);
        for (int k = 10; k < (END - 1) * 10; k++) { // ten times a second, so the number matches the graph
            double t = k / 10.0;
            int mine = Shift.last(when, t), yours = Shift.last(at, t);
            double gap = yours < 0 || mine < 0 ? 0 : v[yours] - own[mine];
            boolean wrong = Math.abs(gap) > 4000;
            s.table(t, "Now", List.of(List.of("You own", String.format("%,.0f", mine < 0 ? 0 : own[mine])), List.of("Your tracker says", String.format("%,.0f", yours < 0 ? 0 : v[yours]))));
            s.score(t, "Your count is off by", String.format("%,.0f", Math.abs(gap)), wrong ? Tone.BAD : Math.abs(gap) < 1 ? Tone.BUY : Tone.PLAIN);
            if (t > 2 && k % 10 == 0) s.wall(t, wrong ? "Off by" : "Juniper buys", wrong ? String.format("%,.0f", Math.abs(gap)) : String.format("%.0f%%", 100 * own[Math.max(0, mine)] / TARGET), wrong ? Tone.BAD : Tone.PLAIN);
        }
        long bought = Math.round(own[own.length - 1]), wrong = bought - TARGET;
        s.score(END - .5, "Your count is off by", String.format("%,.0f", Math.abs(v[v.length - 1] - bought)), Math.round(v[v.length - 1]) == bought ? Tone.BUY : Tone.BAD);
        if (wrong < 0) s.money(END - .5, wrong * PENALTY, "Buying the rest at the end");
        if (wrong > 0) s.money(END - .5, -wrong * PENALTY, "Selling shares you didn't need");
        if (wrong != 0) s.wall(END - .5, wrong < 0 ? "Missing" : "Too many", String.format("%,d", Math.abs(wrong)), Tone.BAD); else s.wall(END - .5, "Exactly", "100,000", Tone.BUY);
        s.number("Shares really bought", String.format("%,d", bought));
        s.number("What your tracker says", String.format("%,.0f", v[v.length - 1]));
        s.number("Fills reported twice", String.format("%,d", twice));
        s.number("Time for one call", String.format("%,.0f billionths of a second", total / count));
        s.number("Most calls waiting", String.format("%,d", most));
        s.verdict(wrong != 0 ? String.format("Juniper wanted 100,000 shares and you bought %,d, because the program trusted your tracker's count. That's %,d too %s.", bought, Math.abs(wrong), wrong < 0 ? "few" : "many")
            : slow > 0 ? String.format("The count was right, but %,d answers came late, up to %s millionths of a second. The price had moved by then.", late, exact(worst / SLOWER[d] * 1e6))
            : "Your tracker's count was right, so you bought exactly what Juniper wanted.");
    }

    private static String exact(double v) { return v >= 10 ? String.format("%,.0f", v) : v >= 1 ? String.format("%.1f", v) : String.format("%.2f", v); }

    private static Calls open(Shift s, List<Order> morning) {
        Calls x = s.create(Calls.class, "OrderTracker");
        for (Order o : morning) { x.sent(o); x.on(new Report.Fill(o.id(), o.id(), 4000, 100)); }
        return x;
    }

    /** Shares we own, and shares that open orders could still buy. */
    private static int[] question(Calls x) {
        long open = 0;
        List<Long> ids = x.open();
        if (ids != null) for (Long id : ids) if (id != null) open += Math.max(0, x.left(id));
        return new int[] {x.position("ACME"), (int) Math.clamp(open, -10_000_000, 10_000_000)};
    }
}
