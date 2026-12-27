package exchange.levels.v2;

import desk.*;
import exchange.core.Day;
import exchange.levels.v1.Pricing;
import java.util.*;

/** Trusted answers and a small options market for set 2. */
public final class Parts {
    private Parts() {}

    public static Contract call(int e, int k) { return new Contract("ACME", e, k, Right.CALL); }
    public static Contract put(int e, int k) { return new Contract("ACME", e, k, Right.PUT); }
    public static Leg buy(Contract c, int n) { return new Leg(c, Side.BUY, n); }
    public static Leg sell(Contract c, int n) { return new Leg(c, Side.SELL, n); }
    public static Side other(Side s) { return s == Side.BUY ? Side.SELL : Side.BUY; }

    public static String name(Contract c) { return c == null ? "null" : (c.right() == Right.CALL ? "C " : "P ") + c.expiry() + " " + Day.money(c.strike()); }
    public static String name(Leg l) { return l == null ? "null" : l.side() + " " + l.ratio() + " " + name(l.contract()); }
    public static String legs(List<Leg> l) { return l == null ? "null" : "[" + String.join(", ", l.stream().map(Parts::name).toList()) + "]"; }
    public static String name(OptionOrder o) { return o == null ? "null" : o.side() + " " + o.contracts() + " " + name(o.contract()) + " at " + o.price() + " (id " + o.id() + ")"; }
    public static String orders(List<OptionOrder> l) { return l == null ? "null" : "[" + String.join(",\n    ", l.stream().map(Parts::name).toList()) + "]"; }

    /** What it takes to trade n of this contract now: the price to use, or 0 if nobody is there. */
    static int price(Quotes q, Contract c, Side s) { OptionQuote x = q.quote(c); return x == null ? 0 : s == Side.BUY ? x.ask() : x.bid(); }
    static int size(Quotes q, Contract c, Side s) { OptionQuote x = q.quote(c); return x == null || price(q, c, s) == 0 ? 0 : s == Side.BUY ? x.askSize() : x.bidSize(); }

    public static Integer cost(Quotes q, List<Leg> legs) {
        int sum = 0;
        for (Leg l : legs) {
            int p = price(q, l.contract(), l.side());
            if (p == 0) return null;
            sum += (l.side() == Side.BUY ? p : -p) * l.ratio();
        }
        return sum;
    }

    public static int available(Quotes q, List<Leg> legs) { return legs.stream().mapToInt(l -> size(q, l.contract(), l.side()) / l.ratio()).min().orElse(0); }

    /** The trusted LegWorker. */
    public static final class Worker {
        final OptionPackage p;
        final Quotes q;
        long id;
        public final int[] filled;
        public final Map<Long, int[]> open = new HashMap<>();
        boolean gaveUp;
        public long cash;

        public Worker(OptionPackage p, Quotes q, long firstId) { this.p = p; this.q = q; id = firstId; filled = new int[p.legs().size()]; }

        private Leg leg(int i) { return p.legs().get(i); }
        public int complete() { int m = Integer.MAX_VALUE; for (int i = 0; i < filled.length; i++) m = Math.min(m, filled[i] / leg(i).ratio()); return m; }
        int begun() { int m = 0; for (int i = 0; i < filled.length; i++) m = Math.max(m, (filled[i] + leg(i).ratio() - 1) / leg(i).ratio()); return m; }
        public boolean even() { return begun() == complete(); }
        public boolean finished() { return open.isEmpty() && even() && (gaveUp || complete() == p.count()); }

        private OptionOrder order(int i, boolean back, int n) {
            Side s = back ? other(leg(i).side()) : leg(i).side();
            open.put(id, new int[] {i, back ? -1 : 1});
            return new OptionOrder(id++, leg(i).contract(), s, price(q, leg(i).contract(), s), n);
        }

        public List<OptionOrder> next(int step) {
            if (!open.isEmpty()) return List.of();
            if (!even()) return finish();
            if (gaveUp) return List.of();
            Integer c = cost(q, p.legs());
            int n = c == null || c > p.limit() ? 0 : Math.min(Math.min(step, p.count() - complete()), available(q, p.legs()));
            if (n == 0) return List.of();
            int hard = 0;
            for (int i = 1; i < filled.length; i++) if (room(i) < room(hard)) hard = i;
            return List.of(order(hard, false, n * leg(hard).ratio()));
        }

        private int room(int i) { return size(q, leg(i).contract(), leg(i).side()) / leg(i).ratio(); }

        private List<OptionOrder> finish() {
            List<OptionOrder> out = new ArrayList<>();
            int to = begun();
            for (int i = 0; i < filled.length; i++) {
                int n = to * leg(i).ratio() - filled[i];
                if (n > 0 && price(q, leg(i).contract(), leg(i).side()) > 0) out.add(order(i, false, n));
            }
            return out;
        }

        /** Cost of finishing and money back from undoing, in cents for one share, or null if it can't be done now. */
        Long[] choices() {
            Long finish = 0L, undo = 0L;
            for (int i = 0; i < filled.length; i++) {
                Leg l = leg(i);
                int missing = begun() * l.ratio() - filled[i], extra = filled[i] - complete() * l.ratio();
                int a = price(q, l.contract(), l.side()), b = price(q, l.contract(), other(l.side()));
                if (missing > 0) finish = a == 0 || finish == null ? null : finish + (long) missing * (l.side() == Side.BUY ? a : -a);
                if (extra > 0) undo = b == 0 || undo == null ? null : undo + (long) extra * (l.side() == Side.BUY ? b : -b);
            }
            return new Long[] {finish, undo};
        }

        public List<OptionOrder> repair() {
            if (!open.isEmpty() || even()) return List.of();
            Long[] c = choices();
            if (c[0] == null && c[1] == null) return List.of();
            long worth = (long) (begun() - complete()) * p.limit();
            if (c[1] == null || c[0] != null && worth - c[0] >= c[1]) return finish();
            gaveUp = true;
            List<OptionOrder> out = new ArrayList<>();
            for (int i = 0; i < filled.length; i++) {
                int extra = filled[i] - complete() * leg(i).ratio();
                if (extra > 0) out.add(order(i, true, extra));
            }
            return out;
        }

        public void on(OptionReport r) {
            int[] o = open.get(r.orderId());
            if (o == null) return;
            if (r instanceof OptionReport.Fill f) {
                filled[o[0]] += o[1] * f.contracts();
                boolean paid = (leg(o[0]).side() == Side.BUY) == (o[1] > 0);
                cash += (paid ? -100L : 100L) * f.price() * f.contracts();
            } else open.remove(r.orderId());
        }
    }

    /** Quotes that move, with a real size that can be smaller than the one shown. */
    public static final class Floor implements Quotes {
        final Random r;
        final Pricing model = new Pricing(1);
        final List<Contract> all;
        public final Map<Contract, OptionQuote> now = new LinkedHashMap<>();
        public int spot = 10000, spread = 4;
        public double vol = 25;
        /** Chances in 100: a leg nobody trades, a shown size that isn't there, a refused order. */
        public int empty, fake = 30, refuse;

        public Floor(Random r, List<Contract> all) { this.r = r; this.all = all; }

        public void tick(int move) {
            spot += move == 0 ? 0 : r.nextInt(-move, move + 1);
            for (Contract c : all) {
                int p = Math.max(5, model.price(c, spot, vol)), half = 1 + r.nextInt(spread);
                boolean gone = r.nextInt(100) < empty;
                now.put(c, new OptionQuote(c, r.nextInt(100) < empty ? 0 : p - half, 1 + r.nextInt(30), gone ? 0 : p + half, 1 + r.nextInt(30)));
            }
        }

        @Override public OptionQuote quote(Contract c) { return now.get(c); }

        public List<OptionReport> send(OptionOrder o) {
            if (r.nextInt(100) < refuse) return List.of(new OptionReport.Refused(o.id(), "Too busy"));
            int p = price(this, o.contract(), o.side()), n = Math.min(o.contracts(), size(this, o.contract(), o.side()));
            if (p == 0 || (o.side() == Side.BUY ? o.price() < p : o.price() > p)) n = 0;
            if (n > 0 && r.nextInt(100) < fake) n = r.nextInt(n + 1);
            List<OptionReport> out = new ArrayList<>();
            int first = n > 1 && r.nextInt(3) == 0 ? 1 + r.nextInt(n - 1) : n;
            if (first > 0) out.add(new OptionReport.Fill(o.id(), p, first));
            if (n > first) out.add(new OptionReport.Fill(o.id(), p, n - first));
            out.add(new OptionReport.Done(o.id()));
            return out;
        }
    }

    public static void draw(Day day, Quotes q, List<Contract> all, int spot, java.util.function.ToIntFunction<Contract> own) {
        Map<Integer, TreeMap<Integer, int[]>> by = new TreeMap<>();
        for (Contract c : all) {
            OptionQuote x = q.quote(c);
            int[] row = by.computeIfAbsent(c.expiry(), k -> new TreeMap<>()).computeIfAbsent(c.strike(), k -> new int[] {0, 0, k, 0, 0, 0, 0});
            int at = c.right() == Right.CALL ? 0 : 3;
            if (x != null) { row[at] = x.bid(); row[at + 1] = x.ask(); }
            row[at == 0 ? 5 : 6] = own.applyAsInt(c);
        }
        by.forEach((e, rows) -> day.chain("Expiry day " + e, spot, List.copyOf(rows.values())));
    }
}
