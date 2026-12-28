package exchange.floor;

import desk.Order;
import desk.Side;
import desk.Trade;
import exchange.core.Day.Tone;
import exchange.core.Day.Unit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.function.IntConsumer;

/** The player's Exchange, open for business. Bad news makes everyone cancel at once, and traders who wait too long go elsewhere. */
public final class Scene1 extends Scene {
    private static final double END = 21, NEWS = 5, CALM = 12, PATIENCE = .4, FEE = .0003;
    private static final int WAITING = 6000, RUNNING = 18, REFUND = 25;
    /** Times slower than real life. More means more orders in each real second, so a busier day. */
    private static final double[] SLOWER = {80, 200, 1_800, 3_000, 4_500};

    interface Calls { List<Trade> submit(Order order); boolean cancel(long id); }

    @Override public String set() { return "1"; }
    @Override public String station() { return "Your exchange"; }
    @Override public String title() { return "The cancel storm"; }
    @Override public String about() { return "Traders send their orders to your exchange. When bad news hits, they all cancel at once. Anyone who waits too long for an answer trades somewhere else."; }
    @Override public String file() { return "Exchange"; }
    @Override public List<String> levels() { return List.of("1-2", "1-3", "1-4"); }
    @Override public String struggle() { return "lists-2"; }
    @Override public int struggleDay() { return 3; }
    @Override public List<String> days() {
        return List.of("6,000 orders are waiting, and the news is bad.", "More than twice as many orders a second.", "Over twenty times Monday's orders.", "Almost forty times Monday's orders.", "Everyone wants out at the same time.");
    }

    private static double rate(double t) { return t < NEWS ? 40 : t < CALM ? 230 : t < 15 ? 90 : 45; }
    /** What most traders think the stock is worth, in cents. */
    private static int worth(double t) { return (int) Math.round(2500 + 2 * Math.sin(t * 2) - (t < NEWS ? 0 : 90 * (1 - Math.exp(-(t - NEWS) / 2.5)))); }

    /** One call to the exchange: an order, or a cancel when order is null. */
    private record Call(double at, Order order, long cancel) {}

    @Override public void play(Shift s) {
        double slower = SLOWER[s.day - 1];
        Random r = new Random(11);
        Book right = new Book();
        List<Order> before = new ArrayList<>();
        List<Long> ids = new ArrayList<>();
        long id = 1;
        for (int i = 0; i < WAITING; i++, id++) {
            Side side = i % 2 == 0 ? Side.BUY : Side.SELL;
            Order o = new Order(id, "Mara", "ACME", side, side == Side.BUY ? 2496 - r.nextInt(200) : 2504 + r.nextInt(200), 1000 + 100 * r.nextInt(30));
            before.add(o);
            right.submit(o);
            ids.add(id);
        }
        List<Object> levels = right.levels(), changes = new ArrayList<>(), what = new ArrayList<>(); // for the picture of the book
        List<Call> calls = new ArrayList<>();
        List<List<Trade>> trades = new ArrayList<>();
        List<Boolean> gone = new ArrayList<>();
        for (double t = 0; t < END - .5; t += 1 / rate(t)) {
            int worth = worth(t);
            boolean storm = t >= NEWS && t < CALM;
            double kind = r.nextDouble();
            if (kind < (storm ? .5 : .2)) { // someone cancels, mostly the buyers whose price is now too high
                long who = 0;
                if (storm && right.bestBid() > worth - 3) who = right.first(Side.BUY);
                while (who == 0) { long x = ids.get(r.nextInt(ids.size())); if (right.waiting.containsKey(x)) who = x; }
                Order was = right.waiting.get(who);
                calls.add(new Call(t, null, who));
                gone.add(right.cancel(who));
                trades.add(List.of());
                what.add(List.of("c", was.side() == Side.BUY ? "b" : "s", was.price(), was.shares()));
                changes.add(right.changed());
            } else {
                boolean trade = kind > (storm ? .8 : .55);
                Side side = r.nextInt(10) < (storm ? 7 : 5) ? Side.SELL : Side.BUY;
                int away = trade ? -40 : 4 + r.nextInt(60);
                Order o = new Order(id, trade ? "Theo" : "Mara", "ACME", side, side == Side.BUY ? worth - away : worth + away, 1000 + 100 * r.nextInt(40));
                ids.add(id++);
                calls.add(new Call(t, o, 0));
                gone.add(false);
                List<Trade> made = right.submit(o);
                trades.add(made);
                what.add(List.of(made.isEmpty() ? "w" : "t", side == Side.BUY ? "b" : "s", made.isEmpty() ? o.price() : made.getFirst().price(), made.isEmpty() ? o.shares() : made.stream().mapToInt(Trade::shares).sum()));
                changes.add(right.changed());
            }
        }

        int count = calls.size();
        List<?>[] got = new List<?>[count];
        boolean[] said = new boolean[count];
        double[] in = calls.stream().mapToDouble(Call::at).toArray();
        double[] took = s.time(count, () -> {
            Calls x = s.create(Calls.class, "Exchange");
            for (Order o : before) x.submit(o);
            return (IntConsumer) i -> {
                Call c = calls.get(i);
                if (c.order == null) said[i] = x.cancel(c.cancel); else got[i] = x.submit(c.order);
            };
        });
        double[] out = Shift.through(in, took, slower);

        String patience = span(PATIENCE / slower * 1e9);
        s.end = END;
        s.clock = "One second here is " + span(1e9 / slower) + ".";
        s.client("Traders send you " + String.format("%,d", count) + " orders and cancels", "A trader who waits more than " + patience + " trades elsewhere.");
        s.chart("How long traders wait for your answer", Unit.NANOS, false);
        s.mark(NEWS, "ACME's boss quits. Everyone cancels", Tone.FACT);
        s.wall(0, "ACME " + String.format("%.2f", worth(0) / 100.0), "Open", Tone.PLAIN);
        s.wall(NEWS, "ACME's boss quits", "News", Tone.FACT);
        Tone[] tones = new Tone[count];
        double[] wait = new double[count]; double[] sum = {0};
        for (int i = 0; i < count; i++) {
            tones[i] = calls.get(i).order == null ? Tone.BAD : Tone.PLAIN;
            wait[i] = (out[i] - in[i]) / slower * 1e9;
            sum[0] += took[i];
        }
        s.line("wait", Tone.BUY, out, wait);
        s.limit("they give up", Tone.BAD, PATIENCE / slower * 1e9);
        s.queue("Orders and cancels waiting for your class", "Exchange", in, out, tones);
        s.view("book", "levels", levels, "changes", changes, "what", what, "slower", slower);

        for (double t = 1; t < END; t++) s.money(t, -RUNNING * s.day, "Running the exchange");
        int all = 0, done = 0, left = 0, wrong = 0, answers = 0;
        for (int i = 0; i < count; i++) {
            if (calls.get(i).order == null) { if (said[i] != gone.get(i)) { answers++; s.money(Math.min(out[i], END - .2), -REFUND * s.day, "Refunds for wrong answers"); } continue; }
            List<Trade> truth = trades.get(i);
            boolean same = truth.equals(got[i]);
            if (truth.isEmpty() && same) continue;
            all++;
            double t = Math.min(out[i], END - .2);
            if (!same) { // the traders are promised something that isn't right, and you make it good
                wrong++;
                s.money(t, -REFUND * s.day, "Refunds for wrong answers");
                s.dot(t, wait[i], wait[i], Tone.BAD);
            } else if (out[i] - in[i] > PATIENCE) {
                left++;
                if (out[i] < END) s.dot(out[i], wait[i], wait[i], Tone.BAD);
            } else {
                done++;
                double fee = truth.stream().mapToInt(Trade::shares).sum() * FEE * s.day;
                s.money(t, fee, "Fees");
                s.dot(t, wait[i], wait[i], Tone.BUY);
            }
        }
        // The wall and the bar follow the same trades, in the order they finish.
        int seen = 0, lost = 0, next = 0, told = 0;
        double longest = 0;
        s.score(0, "Traders who left", "0", Tone.BUY);
        for (double t = .1; t < END; t += .1) {
            for (; told < count && out[told] <= t; told++) longest = Math.max(longest, wait[told]);
            s.score(t, "Longest wait so far", span(longest), longest > PATIENCE / slower * 1e9 ? Tone.BAD : Tone.BUY);
        }
        for (double t = .5; t < END; t += .5) {
            for (; next < count && in[next] + PATIENCE <= t; next++) {
                if (calls.get(next).order == null || trades.get(next).isEmpty()) continue;
                if (out[next] - in[next] > PATIENCE) lost++; else if (trades.get(next).equals(got[next])) seen++;
            }
            s.score(t, "Traders who left", String.format("%,d", lost), lost > 0 ? Tone.BAD : Tone.BUY);
            s.progress(t, all == 0 ? 0 : seen / (double) all, String.format("%,d orders traded, %,d went elsewhere", seen, lost));
            if (t > NEWS + 2) s.wall(t, lost > 5 ? lost + " gave up" : String.format("ACME %.2f", worth(t) / 100.0), "", lost > 5 ? Tone.BAD : Tone.PLAIN);
        }
        int most = 0;
        double worst = 0;
        for (int i = 0; i < count; i++) { most = Math.max(most, i - Shift.last(out, in[i])); worst = Math.max(worst, wait[i]); }
        s.number("Time for one order or cancel", span(sum[0] / count));
        s.number("Orders a second it can handle", String.format("%,.0f", 1e9 * count / sum[0]));
        s.number("Orders a second in the storm", String.format("%,.0f", 230 * slower));
        s.number("Most waiting at once", String.format("%,d", most));
        if (wrong + answers > 0) s.number("Wrong answers", String.format("%,d", wrong + answers));
        s.verdict(wrong > 0 ? String.format("%,d orders got different trades than they should have%s.", wrong, answers > 0 ? String.format(", and %,d cancels got the wrong answer", answers) : "")
            : answers > 0 ? String.format("%,d cancels got the wrong answer.", answers)
            : left > 0 ? String.format("%,d of %,d traders gave up and traded elsewhere. The longest wait was %s, and they give up after %s.", left, all, span(worst), span(PATIENCE / slower * 1e9))
            : String.format("Nobody left. The longest wait was %s, and traders give up after %s.", span(worst), span(PATIENCE / slower * 1e9)));
    }

    /** Nanoseconds in the unit that fits, as on the graph. */
    private static String span(double ns) { return ns < 1000 ? String.format("%.0f ns", ns) : ns < 1e6 ? String.format("%.1f µs", ns / 1e3) : String.format("%.1f ms", ns / 1e6); }

    /** The trusted exchange: price first, then who came first. */
    private static final class Book {
        final Map<Long, Order> waiting = new HashMap<>();
        private final TreeMap<Integer, LinkedHashMap<Long, Order>> bids = new TreeMap<>(), asks = new TreeMap<>();

        /** Shares at each price when levels or changed was last called. Buyers' prices are negative. */
        private Map<Integer, Integer> told = Map.of();

        private Map<Integer, Integer> totals() {
            Map<Integer, Integer> m = new TreeMap<>();
            bids.forEach((p, l) -> m.put(-p, l.values().stream().mapToInt(Order::shares).sum()));
            asks.forEach((p, l) -> m.put(p, l.values().stream().mapToInt(Order::shares).sum()));
            return m;
        }
        /** Every price and its shares, one after the other. */
        List<Object> levels() {
            List<Object> out = new ArrayList<>();
            (told = totals()).forEach((p, n) -> { out.add(p); out.add(n); });
            return out;
        }
        /** The same for the prices that changed since the last time. 0 shares means the price is gone. */
        List<Object> changed() {
            Map<Integer, Integer> now = totals();
            List<Object> out = new ArrayList<>();
            now.forEach((p, n) -> { if (!n.equals(told.get(p))) { out.add(p); out.add(n); } });
            for (int p : told.keySet()) if (!now.containsKey(p)) { out.add(p); out.add(0); }
            told = now;
            return out;
        }

        int bestBid() { return bids.isEmpty() ? 0 : bids.lastKey(); }
        long first(Side side) { return (side == Side.BUY ? bids.lastEntry() : asks.firstEntry()).getValue().keySet().iterator().next(); }

        List<Trade> submit(Order o) {
            List<Trade> out = new ArrayList<>();
            boolean buy = o.side() == Side.BUY;
            var others = buy ? asks : bids;
            int left = o.shares();
            while (left > 0 && !others.isEmpty()) {
                var level = buy ? others.firstEntry() : others.lastEntry();
                if (buy ? level.getKey() > o.price() : level.getKey() < o.price()) break;
                Iterator<Order> line = level.getValue().values().iterator();
                Order best = line.next();
                int n = Math.min(left, best.shares());
                out.add(new Trade(buy ? o.id() : best.id(), buy ? best.id() : o.id(), best.price(), n));
                left -= n;
                if (n == best.shares()) cancel(best.id());
                else { Order rest = best.withShares(best.shares() - n); level.getValue().put(best.id(), rest); waiting.put(best.id(), rest); }
            }
            if (left > 0) { Order rest = o.withShares(left); (buy ? bids : asks).computeIfAbsent(o.price(), p -> new LinkedHashMap<>()).put(o.id(), rest); waiting.put(o.id(), rest); }
            return out;
        }

        boolean cancel(long id) {
            Order o = waiting.remove(id);
            if (o == null) return false;
            var side = o.side() == Side.BUY ? bids : asks;
            var line = side.get(o.price());
            line.remove(id);
            if (line.isEmpty()) side.remove(o.price());
            return true;
        }
    }
}
