import desk.*;
import java.nio.file.*;
import java.util.*;
import java.util.function.Supplier;

/**
 * One stock, one headline. Every price update goes through both real versions of Prices, one at a time, and
 * each is timed. The market is made up; the times and the prices each version answers with aren't.
 */
public class News {
    static final int ROUNDS = 41;
    static final double END = 21, NEWS = 4; // seconds on screen, each a tenth of a millisecond
    interface Prices { void on(Update u); List<PriceLevel> asks(); }

    /** Updates for each second on screen. */
    static double rate(double t) { return t < NEWS ? 10 : t < 11 ? 105 : t < 14 ? 40 : 14; }

    /** The lowest price anyone sells at, in cents. */
    static int ask(double t) {
        double wobble = Math.sin(t * 5) * 1.5 + Math.sin(t * 2.3) * 2;
        double jump = t < NEWS ? 0 : 145 * (1 - Math.exp(-(t - NEWS) / 3.2));
        return (int) Math.round(2500 + wobble * (t < NEWS ? .5 : 2) + jump);
    }

    public static void main(String[] a) throws Exception {
        Random r = new Random(3);
        TreeMap<Integer, Integer> asks = new TreeMap<>(), bids = new TreeMap<>();
        List<Update> before = new ArrayList<>(), updates = new ArrayList<>();
        List<Double> at = new ArrayList<>();
        long seq = 0;
        for (int i = 0; i < 400; i++) { asks.put(2500 + i, 100 + 100 * r.nextInt(9)); bids.put(2498 - i, 100 + 100 * r.nextInt(9)); }
        for (var e : asks.entrySet()) before.add(new Update(++seq, Side.SELL, e.getKey(), e.getValue()));
        for (var e : bids.entrySet()) before.add(new Update(++seq, Side.BUY, e.getKey(), e.getValue()));
        for (double t = 0; t < END; t += 1 / rate(t)) {
            int want = ask(t), best = asks.firstKey(), bid = bids.lastKey();
            Update u;
            // Sellers below the price are bought up or leave, one price at a time, several within one arrival when it jumps.
            if (best < want) { while (asks.firstKey() < want - 1) { int p = asks.firstKey(); asks.remove(p); updates.add(new Update(++seq, Side.SELL, p, 0)); at.add(t); } int p = asks.firstKey(); if (p < want) asks.remove(p); u = new Update(++seq, Side.SELL, p, p < want ? 0 : asks.get(p)); }
            else if (best > want) { int n = 100 + 100 * r.nextInt(5); asks.put(want, n); u = new Update(++seq, Side.SELL, want, n); }
            else if (bid < want - 2 && r.nextInt(3) == 0) { int n = 100 + 100 * r.nextInt(5); bids.put(bid + 1, n); u = new Update(++seq, Side.BUY, bid + 1, n); }
            else { int p = want + 1 + r.nextInt(6), n = 100 + 100 * r.nextInt(9); asks.put(p, n); u = new Update(++seq, Side.SELL, p, n); }
            updates.add(u); at.add(t);
        }
        StringBuilder out = new StringBuilder("window.NEWS={news:" + NEWS + ",end:" + END + ",at:[");
        for (double t : at) out.append(String.format("%.3f,", t));
        out.append("]");
        List<List<PriceLevel>> seen = null;
        Map<String, Supplier<Prices>> versions = new LinkedHashMap<>();
        versions.put("slow", () -> { SimplePrices p = new SimplePrices(); return new Prices() { public void on(Update u) { p.on(u); } public List<PriceLevel> asks() { return p.depth(Side.SELL, 5); } }; });
        versions.put("fast", () -> { MarketView p = new MarketView(); return new Prices() { public void on(Update u) { p.on(u); } public List<PriceLevel> asks() { return p.depth(Side.SELL, 5); } }; });
        for (var v : versions.entrySet()) {
            long[][] took = new long[updates.size()][ROUNDS];
            List<List<PriceLevel>> answers = new ArrayList<>();
            for (int round = -10; round < ROUNDS; round++) {
                Prices p = v.getValue().get();
                for (Update u : before) p.on(u);
                for (int i = 0; i < took.length; i++) {
                    long s = System.nanoTime(); p.on(updates.get(i)); List<PriceLevel> x = p.asks(); long e = System.nanoTime() - s;
                    if (round >= 0) took[i][round] = e;
                    if (round == 0) answers.add(x);
                }
            }
            if (seen == null) seen = answers; else if (!seen.equals(answers)) throw new IllegalStateException("the versions disagree");
            long total = 0;
            out.append("," + v.getKey() + ":[");
            for (long[] x : took) { Arrays.sort(x); total += x[ROUNDS / 2]; out.append(x[ROUNDS / 2]).append(','); }
            out.append("]");
            System.out.printf("%s: %,d ns an update, %,d a second%n", v.getKey(), total / took.length, 1_000_000_000L * took.length / total);
        }
        out.append(",asks:[");
        for (List<PriceLevel> x : seen) { out.append('['); for (PriceLevel l : x) out.append(l.price()).append(',').append(l.shares()).append(','); out.append("],"); }
        out.append("]};\n");
        Files.writeString(Path.of(a[0]), out.toString());
        System.out.println(updates.size() + " updates");
    }
}
