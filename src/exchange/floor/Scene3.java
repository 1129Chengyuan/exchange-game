package exchange.floor;

import desk.PriceLevel;
import desk.Side;
import desk.Update;
import exchange.core.Day.Tone;
import exchange.core.Day.Unit;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.TreeMap;
import java.util.function.IntConsumer;

/** One stock, one headline. A price class that falls behind makes you promise prices that are already gone. */
public final class Scene3 extends Scene {
    private static final double END = 21, NEWS = 4;
    private static final int ORDERS = 50;
    /** Times slower than real life. Fewer means more updates in each real second, so a busier day. */
    private static final double[] SLOWER = {700, 1_700, 6_000, 12_000, 20_000};

    interface Prices { void on(Update u); List<PriceLevel> depth(Side side, int levels); }

    @Override public String set() { return "3"; }
    @Override public String station() { return "Prices"; }
    @Override public String title() { return "The headline"; }
    @Override public String about() { return "A client buys ACME while news breaks. They pay the price your class shows. If the real price has already moved, you pay the difference."; }
    @Override public String file() { return "MarketView"; }
    @Override public List<String> levels() { return List.of("3-1"); }
    @Override public String struggle() { return "list-sorted-2"; }
    @Override public int struggleDay() { return 3; }
    @Override public List<String> days() {
        return List.of("A quiet day, until the news.", "More than twice as many updates a second.", "Seven times Monday's updates.", "Fifteen times Monday's updates.", "The whole market is awake.");
    }

    private static double rate(double t) { return t < NEWS ? 10 : t < 11 ? 105 : t < 14 ? 40 : 14; }

    /** The lowest price anyone sells at, in cents. */
    private static int ask(double t) {
        double wobble = Math.sin(t * 5) * 1.5 + Math.sin(t * 2.3) * 2, jump = t < NEWS ? 0 : 145 * (1 - Math.exp(-(t - NEWS) / 3.2));
        return (int) Math.round(2500 + wobble * (t < NEWS ? .5 : 2) + jump);
    }

    @Override public void play(Shift s) {
        double slower = SLOWER[s.day - 1];
        int each = 1000 * s.day; // bigger clients on harder days
        Random r = new Random(3);
        TreeMap<Integer, Integer> asks = new TreeMap<>(), bids = new TreeMap<>();
        List<Update> before = new ArrayList<>(), updates = new ArrayList<>();
        List<Double> when = new ArrayList<>();
        List<Integer> best = new ArrayList<>();
        List<List<Object>> truth5 = new ArrayList<>();
        long seq = 0;
        for (int i = 0; i < 400; i++) { asks.put(2500 + i, 100 + 100 * r.nextInt(9)); bids.put(2498 - i, 100 + 100 * r.nextInt(9)); }
        for (var e : asks.entrySet()) before.add(new Update(++seq, Side.SELL, e.getKey(), e.getValue()));
        for (var e : bids.entrySet()) before.add(new Update(++seq, Side.BUY, e.getKey(), e.getValue()));
        for (double t = 0; t < END; t += 1 / rate(t)) {
            int want = ask(t);
            // Sellers below the price are bought up, one price at a time, several within one arrival when it jumps.
            while (asks.firstKey() < want) { int p = asks.firstKey(); asks.remove(p); updates.add(new Update(++seq, Side.SELL, p, 0)); when.add(t); best.add(asks.firstKey()); truth5.add(five(asks)); }
            boolean lower = asks.firstKey() > want;
            int p = lower ? want : want + 1 + r.nextInt(6), n = 100 + 100 * r.nextInt(9);
            if (!lower && bids.lastKey() < want - 2 && r.nextInt(3) == 0) { p = bids.lastKey() + 1; bids.put(p, n); updates.add(new Update(++seq, Side.BUY, p, n)); }
            else { asks.put(p, n); updates.add(new Update(++seq, Side.SELL, p, n)); }
            when.add(t);
            best.add(asks.firstKey());
            truth5.add(five(asks));
        }
        int count = updates.size();
        double[] in = when.stream().mapToDouble(x -> x).toArray(), real = best.stream().mapToDouble(x -> x).toArray(), seen = new double[count];
        List<?>[] answer = new List<?>[count];
        double[] took = s.time(count, () -> {
            Prices p = s.create(Prices.class, "MarketView");
            for (Update u : before) p.on(u);
            return (IntConsumer) i -> {
                p.on(updates.get(i));
                List<PriceLevel> d = p.depth(Side.SELL, 5);
                answer[i] = d;
                seen[i] = d == null || d.isEmpty() || d.getFirst() == null ? 0 : d.getFirst().price();
            };
        });
        double[] out = Shift.through(in, took, slower);

        s.end = END;
        s.clock = String.format("One second here is %s millionths of a second.", exact(1e6 / slower));
        s.client(String.format("Juniper wants %,d shares of ACME", each * ORDERS), "They pay the price your class shows. If the real price has already moved, that order was sent on an old price.");
        s.chart("Price of ACME", Unit.MONEY, true);
        double[] from = new double[count + 1], show = new double[count + 1];
        show[0] = real[0];
        for (int i = 0; i < count; i++) { from[i + 1] = out[i]; show[i + 1] = seen[i]; }
        s.line("real price", Tone.PLAIN, in, real);
        s.line("you see", Tone.BUY, from, show);
        s.mark(NEWS, "ACME wins a giant chip deal", Tone.FACT);
        s.wall(0, "Juniper buys", String.format("%,d", each * ORDERS), Tone.PLAIN);
        s.wall(NEWS, "ACME wins chip deal", "News", Tone.FACT);
        Tone[] tones = new Tone[count];
        for (int i = 0; i < count; i++) tones[i] = i > 0 && real[i] != real[i - 1] ? Tone.DEAL : Tone.PLAIN;
        s.queue("Price updates waiting for your class", "Prices", in, out, tones);

        List<Object> yours5 = new ArrayList<>(), sold = new ArrayList<>();
        for (List<?> d : answer) {
            List<Object> row = new ArrayList<>();
            if (d != null) for (Object x : d) if (x instanceof PriceLevel l && row.size() < 10) { row.add(l.price()); row.add(l.shares()); }
            yours5.add(row);
        }
        s.view("ladders", "real", truth5, "yours", yours5, "orders", sold, "each", each);
        double paid = 0;
        List<double[]> old = new ArrayList<>();
        int filled = 0;
        for (int k = 0; k < ORDERS; k++) {
            double t = 1 + k * .38;
            int now = Shift.last(in, t), saw = Shift.last(out, t);
            double truth = real[now], yours = saw < 0 ? real[0] : seen[saw], fee = each * .005;
            if (yours <= 0) { s.dot(t, truth, truth, Tone.DIM); continue; } // no price to offer the client, so no trade
            // Promising too little costs the difference. Asking too much sends the client elsewhere for this piece.
            if (yours > truth + 20) { s.dot(t, yours, truth, Tone.SELL); continue; }
            double cost = Math.max(0, truth - yours) * each / 100;
            sold.add(List.of(Shift.round(t), yours, truth, Shift.round(cost)));
            s.money(t, fee, "Fees");
            if (cost > 0) s.money(t, -cost, "Paid for old prices");
            paid += cost;
            if (cost > 0) old.add(new double[] {t, 1});
            filled++;
            s.dot(t, yours, truth, cost > 0 ? Tone.BAD : Tone.BUY);
            s.progress(t, filled / (double) ORDERS, String.format("%,d bought", filled * each));
            if (t > NEWS + 2.6) s.wall(t, s.profit() < 0 ? "Prices too old" : String.format("ACME %.2f", truth / 100), filled * 2 + "%", s.profit() < 0 ? Tone.BAD : Tone.PLAIN);
        }
        s.tally("Orders sent on an old price", old);
        int most = 0;
        double late = 0, total = 0;
        for (int i = 0; i < count; i++) {
            most = Math.max(most, i - Shift.last(out, in[i]));
            late = Math.max(late, out[i] - in[i]);
            total += took[i];
        }
        s.number("Time for one update", String.format("%,.0f billionths of a second", total / count));
        s.number("Updates a second it can handle", String.format("%,.0f", 1e9 * count / total));
        s.number("Updates a second in the rush", String.format("%,.0f", 105 * slower));
        s.number("Most updates waiting", String.format("%,d", most));
        s.verdict(filled < ORDERS ? String.format("Your class showed no usable price for %d of %d orders, so the client bought those elsewhere.", ORDERS - filled, ORDERS)
            : paid > 0 ? String.format("At its worst your class was %s millionths of a second behind the market. %,d of %,d orders were sent on an old price.", exact(late / slower * 1e6), old.size(), ORDERS)
            : "Your class kept up, so every order used the real price.");
    }

    private static List<Object> five(TreeMap<Integer, Integer> asks) {
        List<Object> out = new ArrayList<>();
        for (var e : asks.entrySet()) { if (out.size() == 10) break; out.add(e.getKey()); out.add(e.getValue()); }
        return out;
    }

    static String exact(double v) { return v >= 100 ? String.format("%,.0f", v) : v >= 10 ? String.format("%.0f", v) : String.format("%.1f", v); }
}
