package exchange.levels.v4;

import static exchange.levels.v2.Parts.*;

import desk.*;
import exchange.core.Day;
import exchange.core.Day.Tone;
import exchange.core.Level;
import exchange.levels.v1.Pricing;
import exchange.levels.v2.Parts;
import java.util.*;

public final class BuyingVega extends Level {
    interface View {
        List<OptionOrder> next(int sharePrice);
        void on(OptionReport report);
        int owned(Contract contract);
        double vega(int sharePrice);
    }

    static final class Plain implements View {
        final Model m; final Quotes q; final List<Contract> all; final double target, limit, perExpiry;
        long id;
        final Map<Contract, Integer> own = new HashMap<>();
        final Map<Long, Contract> open = new HashMap<>();
        Plain(Model m, Quotes q, List<Contract> all, double target, double limit, double perExpiry, long id) { this.m = m; this.q = q; this.all = all; this.target = target; this.limit = limit; this.perExpiry = perExpiry; this.id = id; }
        int ask(Contract c) { OptionQuote x = q.quote(c); return x == null ? 0 : x.ask(); }
        double vol(Contract c, int spot) { return ask(c) == 0 ? limit : m.volatility(c, spot, ask(c)); }
        double one(Contract c, int spot) { return m.greeks(c, spot, vol(c, spot)).vega(); }
        double sum(int spot, int expiry) { return all.stream().filter(c -> expiry == 0 || c.expiry() == expiry).mapToDouble(c -> owned(c) == 0 ? 0 : owned(c) * one(c, spot)).sum(); }
        public double vega(int spot) { return sum(spot, 0); }
        public int owned(Contract c) { return own.getOrDefault(c, 0); }
        public List<OptionOrder> next(int spot) {
            if (!open.isEmpty()) return List.of();
            double have = vega(spot);
            Map<Integer, Double> by = new HashMap<>();
            for (Contract c : all) by.putIfAbsent(c.expiry(), sum(spot, c.expiry()));
            List<OptionOrder> out = new ArrayList<>();
            for (Contract c : all.stream().filter(c -> ask(c) > 0 && vol(c, spot) <= limit).sorted(Comparator.comparingDouble(c -> vol(c, spot))).toList()) {
                double one = one(c, spot), room = Math.min(target - have, perExpiry - by.get(c.expiry()));
                int n = (int) Math.min(q.quote(c).askSize(), Math.floor(room / one));
                if (n < 1) continue;
                have += n * one;
                by.merge(c.expiry(), n * one, Double::sum);
                open.put(id, c);
                out.add(new OptionOrder(id++, c, Side.BUY, ask(c), n));
            }
            return out;
        }
        public void on(OptionReport r) { if (r instanceof OptionReport.Fill f) own.merge(open.get(f.orderId()), f.contracts(), Integer::sum); else open.remove(r.orderId()); }
    }

    @Override public String id() { return "v4-2"; }
    @Override public String title() { return "Buying vega"; }
    @Override public String problem() { return "The boss says \"get me 5,000 dollars of vega\". No single option has that much for sale, and the cheap ones keep changing."; }
    @Override public List<String> skills() { return List.of("sorting by a computed value", "records for in-between results", "budgets", "waiting for answers"); }
    @Override public List<String> files() { return List.of("VegaBuyer"); }
    @Override public String folder() { return "volatility"; }

    @Override public String brief() {
        return """
            The fund believes that volatility will rise. **Vega** is how many dollars we gain when it rises by one point, so we want a lot of it. It doesn't matter much which options give it to us. We'd like the ones where volatility is cheapest, without putting everything on one expiry.

            ## What to write
            Finish the class `VegaBuyer`. The program keeps calling `next`, sends the orders you return, and passes every answer to `on`, as with `LegWorker`.

            ## VegaBuyer(Model model, Quotes quotes, List<Contract> allowed, double target, double limit, double maxPerExpiry, long firstId)
            - `allowed`: the contracts we may buy.
            - `target`: the vega we want in total, in dollars.
            - `limit`: the most volatility we pay, in points.
            - `maxPerExpiry`: the most vega from contracts with the same expiry.

            ## Volatility and vega of a contract
            - Its **volatility** is `model.volatility(contract, sharePrice, ask)`. If it isn't listed or its ask is 0, use `limit` instead.
            - Its **vega** is `model.greeks(contract, sharePrice, volatility).vega()`, for one contract.

            Both change with the market, also for contracts we already own.

            ## double vega(int sharePrice)
            The vega of everything we've bought so far, at the newest quotes.

            ## List<OptionOrder> next(int sharePrice)
            If an order you returned earlier isn't over yet, return an empty list. Otherwise:
            1. Start with the vega we own now, in total and for each expiry.
            2. Go through the allowed contracts that have an ask above 0 and a volatility of at most `limit`. The lowest volatility comes first. If two are equal, the one that's earlier in `allowed`.
            3. For each, buy as many whole contracts as you can. The order can't have more than `askSize()`, the total can't go above `target`, and its expiry can't go above `maxPerExpiry`. Count the orders of this round as if they had already traded in full. If not even 1 fits, skip the contract and go on with the next, because one with less vega may still fit.
            4. Return the orders in the order you made them. Each is a BUY at the contract's ask, and ids count up from `firstId`.

            ## void on(OptionReport report)
            `Fill`: these contracts are ours now. `Done` or `Refused`: the order is over.

            ## int owned(Contract contract)
            How many of this contract we've bought, or 0.

            ## Example
            The day opens with the same calls. The target is 1,000 dollars, the limit 26 points, and one expiry may have 600.

            %s

            ## You can rely on
            - No contract is twice in `allowed`, and all are about the same stock.
            - The vega of one contract is always above 0.
            - When the market moves, the vega we own can grow past `target` by itself. Then there's just nothing to buy.
            """.formatted(example());
    }

    @Override public List<String> hints() {
        return List.of(
            "Split it into two steps: first find out everything about each contract that could be bought, and only then decide how many. The first step has no decisions in it.",
            "Sorting needs the volatility several times, and `model.volatility` is slow. Work it out once for each contract and keep it with the contract: `private record Offer(Contract contract, double volatility, double vega, int ask, int size) {}`.",
            "`offers.sort(Comparator.comparingDouble(Offer::volatility))` keeps equal ones in the order they had. So if you go through `allowed` in order, ties are already right.",
            "Keep two running numbers while you go through the offers: the vega in total, and a `Map<Integer, Double>` with the vega of each expiry. Both start with what we own and grow with each order.",
            "How many fit: `double room = Math.min(target - total, maxPerExpiry - perExpiry.getOrDefault(expiry, 0.0));` and then `(int) Math.min(size, Math.floor(room / vega))`. If the room is below 0, this is below 1, so one check for `< 1` is enough.",
            "Remember each open order's contract in a `Map<Long, Contract>`, as in `LegWorker`. Fills add to a `Map<Contract, Integer>`.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("offers.sort(key=lambda o: o.vol)", "offers.sort(Comparator.comparingDouble(Offer::volatility));"),
            row("d[e] = d.get(e, 0.0) + x", "d.merge(e, x, Double::sum);"),
            row("n = int(min(size, room // one))", "int n = (int) Math.min(size, Math.floor(room / one));"),
            row("Offer = namedtuple(...)", "private record Offer(Contract contract, double vega) {}"));
    }

    @Override public Map<String, String> starter() {
        return Map.of("VegaBuyer", """
            import desk.*;
            import java.util.*;

            /** Buys options until a rise in volatility by one point earns us the target. */
            public class VegaBuyer {

                /**
                 * target: the vega we want in total, in dollars.
                 * limit: the most volatility we pay, in points.
                 * maxPerExpiry: the most vega from contracts with the same expiry.
                 */
                public VegaBuyer(Model model, Quotes quotes, List<Contract> allowed, double target, double limit, double maxPerExpiry, long firstId) {
                }

                /** The orders to send now, cheapest volatility first. Empty while an order isn't over yet. */
                public List<OptionOrder> next(int sharePrice) {
                    return List.of();
                }

                /** An answer about one of your orders. */
                public void on(OptionReport report) {
                }

                /** How many of this contract we've bought. */
                public int owned(Contract contract) {
                    return 0;
                }

                /** The vega of everything we've bought, at the newest quotes. */
                public double vega(int sharePrice) {
                    return 0;
                }
            }
            """);
    }

    private static final Contract A = call(30, 10000), B = call(30, 10500), D = call(58, 10000);
    private static final Map<Contract, Double> VOLS = Map.of(A, 24.0, B, 23.0, D, 25.0);

    private static Map<Contract, OptionQuote> open(Pricing m) {
        Map<Contract, OptionQuote> out = new LinkedHashMap<>();
        for (Contract c : List.of(A, B, D)) { int p = m.price(c, 10000, VOLS.get(c)); out.put(c, new OptionQuote(c, p - 4, 50, p, c == B ? 25 : 90)); }
        return out;
    }

    static String example() {
        Pricing m = new Pricing(1);
        Map<Contract, OptionQuote> q = open(m);
        Plain p = new Plain(m, q::get, List.of(A, B, D), 1000, 26, 600, 1);
        StringBuilder s = new StringBuilder("```example\nACME costs 100.00. Each contract has:\n");
        for (Contract c : q.keySet()) s.append(name(c)).append(": ask ").append(q.get(c).ask()).append(", ").append(q.get(c).askSize()).append(" for sale,\n   volatility ").append(String.format("%.2f", p.vol(c, 10000))).append(", vega ").append(String.format("%.2f", p.one(c, 10000))).append("\n");
        List<OptionOrder> o = p.next(10000);
        s.append("\nnext(10000)\n=> ").append(orders(o)).append("\nThe cheapest comes first, and we take all of it. Then day 30\nis full at 600, and day 58 gives the rest.\n");
        for (OptionOrder x : o) { if (x.id() != 2) p.on(new OptionReport.Fill(x.id(), x.price(), x.contracts())); p.on(new OptionReport.Done(x.id())); }
        s.append("\nOrders 1 and 3 trade in full, and order 2 not at all.\n\nvega(10000)\n=> ").append(String.format("%.1f", p.vega(10000))).append("\n\nnext(10000)\n=> ").append(orders(p.next(10000))).append("\n```");
        return s.toString();
    }

    @Override public List<exchange.core.Cases.Case> cases() { return VegaBuyerTests.all(); }

    @Override public void play(Day day) {
        Day.Goal send = day.goal("Buys the right contracts"), count = day.goal("Knows what it owns");
        Random r = day.random;
        Pricing m = new Pricing(1);
        Map<Contract, OptionQuote> q = new LinkedHashMap<>(open(m));
        List<Contract> all = List.of(A, B, D);
        View you = day.call(View.class, day.create("VegaBuyer", m, (Quotes) q::get, all, 1000.0, 26.0, 600.0, 1L));
        Plain real = new Plain(m, q::get, all, 1000, 26, 600, 1);
        day.chart("Vega we own", Day.Unit.NUMBER, "Vega", "Target");
        day.event("The desk opens");
        List<OptionOrder> a = real.next(10000), b = you.next(10000);
        day.line(Tone.FACT, "You sent " + orders(b).replace("\n   ", ""));
        if (!send.expect(a.equals(b), "next(10000) should return " + orders(a).replace("\n   ", ""))) return;
        day.event("Order 2 doesn't trade");
        for (OptionOrder x : a) { if (x.id() != 2) tell(day, you, real, new OptionReport.Fill(x.id(), x.price(), x.contracts())); tell(day, you, real, new OptionReport.Done(x.id())); }
        if (!same(day, you, real, 10000, 1000, count)) return;
        if (!round(day, you, real, r, 10000, 1000, 40, send, count)) return;

        all = new ArrayList<>();
        for (int e : new int[] {16, 44, 79, 170}) for (int k = 9000; k <= 11000; k += 500) all.add(k < 10000 ? put(e, k) : call(e, k));
        Collections.shuffle(all, r);
        q.clear();
        double target = 5000, perExpiry = 1400 + r.nextInt(500), limit = 26;
        day.event("The boss wants 5,000 dollars of vega");
        day.line(Tone.PLAIN, "At most 26 points, and at most " + Math.round(perExpiry) + " dollars from one expiry");
        day.chart("Vega we own", Day.Unit.NUMBER, "Vega", "Target");
        List<Contract> fixed = List.copyOf(all);
        you = day.call(View.class, day.create("VegaBuyer", m, (Quotes) q::get, fixed, target, limit, perExpiry, 100L));
        real = new Plain(m, q::get, fixed, target, limit, perExpiry, 100);
        int spot = 10000;
        for (int i = 0; i < 30; i++) {
            spot += r.nextInt(-60, 61);
            for (Contract c : fixed) {
                int p = Math.max(3, m.price(c, spot, 22 + r.nextInt(70) / 10.0));
                if (r.nextInt(12) == 0) q.remove(c); else q.put(c, new OptionQuote(c, p - 2, 5, r.nextInt(10) == 0 ? 0 : p, 1 + r.nextInt(25)));
            }
            if (!round(day, you, real, r, spot, target, 60, send, count)) return;
        }
    }

    private static boolean round(Day day, View you, Plain real, Random r, int spot, double target, int trades, Day.Goal send, Day.Goal count) {
        day.event("ACME costs " + Day.money(spot));
        List<OptionOrder> a = real.next(spot), b = you.next(spot);
        day.line(Tone.FACT, b == null || b.isEmpty() ? "You sent " + (b == null ? "null" : "nothing") : "You sent " + orders(b).replace("\n   ", ""));
        if (!send.expect(a.equals(b), "next(" + spot + ") should return " + orders(a).replace("\n   ", ""))) return false;
        for (OptionOrder o : a) {
            if (o != a.getFirst() && r.nextInt(8) == 0) { List<OptionOrder> w = you.next(spot); if (!send.expect(w != null && w.isEmpty(), "Order " + o.id() + " isn't over yet, so next should return []")) return false; }
            if (r.nextInt(12) == 0) { tell(day, you, real, new OptionReport.Refused(o.id(), "Too busy")); continue; }
            int n = r.nextInt(100) < trades ? o.contracts() : r.nextInt(o.contracts() + 1);
            if (n > 0) tell(day, you, real, new OptionReport.Fill(o.id(), o.price(), n));
            tell(day, you, real, new OptionReport.Done(o.id()));
        }
        return same(day, you, real, spot, target, count);
    }

    private static void tell(Day day, View you, Plain real, OptionReport r) {
        real.on(r);
        you.on(r);
        if (r instanceof OptionReport.Fill f) day.line(Tone.DEAL, "Order " + f.orderId() + " traded " + f.contracts());
        if (r instanceof OptionReport.Refused) day.line(Tone.BAD, "Order " + r.orderId() + " was refused");
    }

    private static boolean same(Day day, View you, Plain real, int spot, double target, Day.Goal g) {
        double a = you.vega(spot), b = real.vega(spot);
        day.led(Tone.PLAIN, "VEGA", String.format("$%,.0f", b));
        day.point("Vega", b);
        day.point("Target", target);
        TreeMap<Integer, Double> by = new TreeMap<>();
        for (Contract c : real.all) by.putIfAbsent(c.expiry(), real.sum(spot, c.expiry()));
        day.table("Vega by expiry", List.of("Day", "Vega", "At most"), by.entrySet().stream().map(e -> List.of("" + e.getKey(), String.format("%,.0f", e.getValue()), String.format("%,.0f", real.perExpiry))).toList());
        draw(day, real.q, real.all, spot, real::owned);
        for (Contract c : real.all) if (!g.expect(you.owned(c) == real.owned(c), "owned(" + name(c) + ") should be " + real.owned(c) + ", not " + you.owned(c))) return false;
        return g.expect(Math.abs(a - b) < 0.01, String.format("vega(%d) should be %.2f, not %.2f", spot, b, a));
    }
}
