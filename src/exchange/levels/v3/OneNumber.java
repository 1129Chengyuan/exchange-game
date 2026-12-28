package exchange.levels.v3;

import desk.*;
import exchange.core.Day;
import exchange.core.Day.Tone;
import exchange.core.Level;
import java.util.*;

public final class OneNumber extends Level {
    interface View {
        void position(Contract contract, int contracts);
        void shares(String stock, int shares);
        void sharePrice(String stock, int price);
        void volatility(Contract contract, double points);
        Greeks total(String stock);
        Greeks expiry(String stock, int expiry);
        double vega();
    }

    static final class Plain implements View {
        final Model m;
        final Map<Contract, Integer> own = new LinkedHashMap<>();
        final Map<Contract, Double> vol = new HashMap<>();
        final Map<String, Integer> shares = new HashMap<>(), price = new HashMap<>();
        Plain(Model m) { this.m = m; }
        public void position(Contract c, int n) { own.put(c, n); }
        public void shares(String s, int n) { shares.put(s, n); }
        public void sharePrice(String s, int p) { price.put(s, p); }
        public void volatility(Contract c, double v) { vol.put(c, v); }
        Greeks one(Contract c) { return own.getOrDefault(c, 0) == 0 || !vol.containsKey(c) || !price.containsKey(c.stock()) ? Greeks.ZERO : m.greeks(c, price.get(c.stock()), vol.get(c)).times(own.get(c)); }
        public Greeks total(String s) { return own.keySet().stream().filter(c -> c.stock().equals(s)).map(this::one).reduce(new Greeks(shares.getOrDefault(s, 0), 0, 0, 0), Greeks::plus); }
        public Greeks expiry(String s, int e) { return own.keySet().stream().filter(c -> c.stock().equals(s) && c.expiry() == e).map(this::one).reduce(Greeks.ZERO, Greeks::plus); }
        public double vega() { return own.keySet().stream().mapToDouble(c -> one(c).vega()).sum(); }
        long held(String s) { return own.entrySet().stream().filter(e -> e.getKey().stock().equals(s) && e.getValue() != 0).count(); }
    }

    @Override public String id() { return "v3-1"; }
    @Override public String title() { return "Risk in one number"; }
    @Override public String problem() { return "We own 5,000 different contracts. When the market moves, working out our risk takes so long that the answer is already old."; }
    @Override public List<String> skills() { return List.of("remembering results", "maps inside maps", "records with methods", "working only on what changed"); }
    @Override public List<String> files() { return List.of("Exposure"); }
    @Override public String folder() { return "volatility"; }
    @Override public int limitSeconds() { return 10; }

    @Override public String brief() {
        return """
            How much do we lose if ACME falls by 1.00? That depends on every option we hold. The game's `Model` answers it for one contract with four numbers, the `Greeks`:
            - **Delta:** our options act like owning this many shares.
            - **Gamma:** how much delta changes when the shares rise by 1.00.
            - **Vega:** the dollars we gain when volatility rises by one point. Volatility is how wildly the market expects a stock to move.
            - **Theta:** the dollars we gain, usually below 0, when a day passes.

            Greeks can be added up, so a thousand contracts become one set of four numbers.

            ## What to write
            Finish the class `Exposure`. It hears about every change and gives the totals at any time.

            ## Exposure(Model model)
            `model.greeks(contract, sharePrice, volatility)` gives the Greeks of **one** contract we own.

            ## What it hears
            - `void position(Contract contract, int contracts)`: we now have this many in total, below 0 if we're short. It replaces the earlier number.
            - `void shares(String stock, int shares)`: we now own this many shares in total. It replaces the earlier number.
            - `void sharePrice(String stock, int price)`: the newest share price, in cents.
            - `void volatility(Contract contract, double points)`: the newest volatility of this contract.

            These come in any order. A contract counts as `Greeks.ZERO` until its position, its volatility, and its stock's share price are all known.

            ## Greeks total(String stock)
            For each contract of this stock, its Greeks times its position, all added up. Each share we own adds 1 to delta and nothing else. Return zeros for a stock you've never heard of.

            ## Greeks expiry(String stock, int expiry)
            The same, for the contracts with this expiry only, and without shares.

            ## double vega()
            The vega of all contracts of all stocks together.

            ## Example
            The day opens with the same calls. `C100` is an ACME call.

            %s

            ## How fast
            `model.greeks` is slow, so the game counts how often you call it. Over the whole day, you may use:
            - 1 call for each `position` and each `volatility` you hear, and
            - for each `sharePrice` you hear, 1 call for every contract of that stock with a position that isn't 0.

            Asking for totals allows no extra calls. On the big day, there are 100 stocks with 50 contracts each, and the totals are asked for after every change.

            ## You can rely on
            - Volatility is above 0. The model gives the same answer for the same three values.
            - Answers only have to be right to a thousandth.
            """.formatted(example());
    }

    @Override public List<String> hints() {
        return List.of(
            "Asking for a total may not use the model at all. So the Greeks of each contract must already be there, worked out when something changed.",
            "When the volatility of one contract changes, the Greeks of all others stay the same. When a share price changes, only that stock's contracts change. Arrange your data so that you can find exactly those.",
            "Greeks for a different position don't need the model. If you remember the Greeks of one contract, `times(position)` gives the rest.",
            "A small class for each contract works well: position, volatility, and the Greeks of one. Keep them in a `Map<String, Map<Contract, Item>>`, by stock. Then `total` adds up one inner map, which is cheap because the model isn't involved.",
            "Mind contracts with position 0. After a share price they get no calls, so their remembered Greeks are out of date. Work them out again when the position becomes something else. That's what the 1 call for `position` is for.",
            "Use `Double` or a value like 0 for a volatility you haven't heard yet, and `sharePrices.get(stock)` can be `null`. Write one method `update(contract, item)` that checks all three and then calls the model, or sets `Greeks.ZERO`.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("total = sum(greeks, start=ZERO)", "Greeks total = Greeks.ZERO;\nfor (...) total = total.plus(g);"),
            row("cache[c] = model.greeks(...)", "item.greeks = model.greeks(...);"),
            row("d.get(stock, {}).values()", "d.getOrDefault(stock, Map.of()).values()"),
            row("total.plus(g)  # result unused", "total = total.plus(g);  // records never change"));
    }

    @Override public Map<String, String> starter() {
        return Map.of("Exposure", """
            import desk.*;
            import java.util.*;

            /** How everything we hold reacts to the market, always up to date. */
            public class Exposure {

                /** model works out the Greeks of one contract. It's slow, so call it only when you must. */
                public Exposure(Model model) {
                }

                /** We now have this many contracts in total. Below 0 if we're short. */
                public void position(Contract contract, int contracts) {
                }

                /** We now own this many shares in total. */
                public void shares(String stock, int shares) {
                }

                /** The newest price of one share, in cents. */
                public void sharePrice(String stock, int price) {
                }

                /** The newest volatility of this contract, in points. */
                public void volatility(Contract contract, double points) {
                }

                /** Everything we hold in this stock, options and shares. */
                public Greeks total(String stock) {
                    return Greeks.ZERO;
                }

                /** Only the options of this stock with this expiry. */
                public Greeks expiry(String stock, int expiry) {
                    return Greeks.ZERO;
                }

                /** The vega of all options of all stocks. */
                public double vega() {
                    return 0;
                }
            }
            """);
    }

    private static final Contract A = new Contract("ACME", 30, 10000, Right.CALL);

    static String say(Greeks g) { return g == null ? "null" : String.format("delta %.1f, gamma %.2f, vega %.1f, theta %.1f", g.delta(), g.gamma(), g.vega(), g.theta()); }

    static String example() {
        Plain p = new Plain(new Pricing0());
        StringBuilder s = new StringBuilder("```example\nposition(C100, 10)\nsharePrice(\"ACME\", 10000)\n\n");
        p.position(A, 10);
        p.sharePrice("ACME", 10000);
        s.append("total(\"ACME\")\n=> all zeros\nIts volatility isn't known yet.\n\nvolatility(C100, 25.0)\n\n");
        p.volatility(A, 25);
        s.append("total(\"ACME\")\n=> ").append(say(p.total("ACME")).replace(", vega", ",\n   vega")).append("\n10 calls act like owning ").append(Math.round(p.total("ACME").delta())).append(" shares.\n\nshares(\"ACME\", -500)\n\n");
        p.shares("ACME", -500);
        s.append("total(\"ACME\")\n=> ").append(say(p.total("ACME")).replace(", vega", ",\n   vega")).append("\nOnly delta changed.\n```");
        return s.toString();
    }

    /** The calculator on day 1. */
    static final class Pricing0 implements Model {
        final exchange.levels.v1.Pricing p = new exchange.levels.v1.Pricing(1);
        public int price(Contract c, int s, double v) { return p.price(c, s, v); }
        public Greeks greeks(Contract c, int s, double v) { return p.greeks(c, s, v); }
        public double volatility(Contract c, int s, int x) { return p.volatility(c, s, x); }
    }

    @Override public List<exchange.core.Cases.Case> cases() { return ExposureTests.all(); }

    @Override public void play(Day day) {
        Day.Goal right = day.goal("The right totals"), few = day.goal("Few calls to the model");
        Counting m = new Counting(1);
        View you = day.call(View.class, day.create("Exposure", m));
        Plain real = new Plain(m.real);
        long[] may = {0};
        day.chart("Delta of ACME", Day.Unit.SHARES, "Delta");
        Random r = day.random;
        change(day, "We now have 10 ACME C 30 100.00", you, real, v -> v.position(A, 10), 1, may, m, right, few, "ACME", 30);
        change(day, "ACME costs 100.00", you, real, v -> v.sharePrice("ACME", 10000), 1, may, m, right, few, "ACME", 30);
        change(day, "Its volatility is 25", you, real, v -> v.volatility(A, 25), 1, may, m, right, few, "ACME", 30);
        change(day, "We sell 500 ACME shares we don't have", you, real, v -> v.shares("ACME", -500), 0, may, m, right, few, "ACME", 30);
        String[] stocks = {"ACME", "ZETA", "ORBT"};
        int[] spot = {10000, 5000, 7500};
        List<Contract> all = new ArrayList<>(List.of(A));
        for (int i = 0; i < 14; i++) { int s = r.nextInt(3); all.add(new Contract(stocks[s], 9 + 21 * r.nextInt(3), spot[s] + 250 * r.nextInt(-3, 4), r.nextBoolean() ? Right.CALL : Right.PUT)); }
        for (int i = 0; i < 60; i++) {
            Contract c = all.get(r.nextInt(all.size()));
            int s = List.of(stocks).indexOf(c.stock());
            String name = c.stock() + " " + (c.right() == Right.CALL ? "C " : "P ") + c.expiry() + " " + Day.money(c.strike());
            switch (r.nextInt(4)) {
                case 0 -> { int n = r.nextInt(4) == 0 ? 0 : r.nextInt(-40, 41); change(day, "We now have " + n + " " + name, you, real, v -> v.position(c, n), 1, may, m, right, few, c.stock(), c.expiry()); }
                case 1 -> { double x = 15 + r.nextInt(300) / 10.0; change(day, name + " has volatility " + x, you, real, v -> v.volatility(c, x), 1, may, m, right, few, c.stock(), c.expiry()); }
                case 2 -> { spot[s] += r.nextInt(-150, 151); int p = spot[s]; change(day, c.stock() + " costs " + Day.money(p), you, real, v -> v.sharePrice(c.stock(), p), real.held(c.stock()), may, m, right, few, c.stock(), c.expiry()); }
                default -> { int n = 100 * r.nextInt(-20, 21); change(day, "We own " + n + " " + c.stock() + " shares", you, real, v -> v.shares(c.stock(), n), 0, may, m, right, few, c.stock(), c.expiry()); }
            }
        }
        day.event("Someone asks about a stock we've never heard of");
        same(right, you.total("NOPE"), Greeks.ZERO, "total(NOPE)");
        if (day.seed == 1 && day.ok()) big(day, few, right);
    }

    private static void change(Day day, String what, View you, Plain real, java.util.function.Consumer<View> c, long may, long[] sum, Counting m, Day.Goal right, Day.Goal few, String stock, int e) {
        day.event(what);
        c.accept(real);
        c.accept(you);
        sum[0] += may;
        Greeks a = you.total(stock), b = real.total(stock);
        day.line(Tone.FACT, "Your total for " + stock + ": " + say(a));
        day.led(Tone.PLAIN, stock, String.format("DELTA %.0f", b.delta()));
        same(right, a, b, "total(" + stock + ")");
        same(right, you.expiry(stock, e), real.expiry(stock, e), "expiry(" + stock + ", " + e + ")");
        right.expect(near(you.vega(), real.vega()), String.format("vega() should be %.3f, not %.3f", real.vega(), you.vega()));
        few.expect(m.calls <= sum[0], "You've called the model " + m.calls + " times. So far, " + sum[0] + " are allowed");
        if (stock.equals("ACME")) day.point("Delta", b.delta());
        day.table("Risk", List.of("Stock", "Delta", "Gamma", "Vega", "Theta"), java.util.stream.Stream.of("ACME", "ZETA", "ORBT").map(s -> { Greeks g = real.total(s); return List.of(s, String.format("%.0f", g.delta()), String.format("%.1f", g.gamma()), String.format("%.0f", g.vega()), String.format("%.0f", g.theta())); }).toList());
    }

    static boolean near(double a, double b) { return Math.abs(a - b) <= 0.001 + 1e-9 * Math.abs(b); }
    private static void same(Day.Goal g, Greeks a, Greeks b, String what) {
        g.expect(a != null && near(a.delta(), b.delta()) && near(a.gamma(), b.gamma()) && near(a.vega(), b.vega()) && near(a.theta(), b.theta()), what + " should be " + say(b) + ", not " + say(a));
    }

    private static void big(Day day, Day.Goal few, Day.Goal right) {
        day.event("The big day: 100 stocks with 50 contracts each, and 2,000 changes");
        Counting m = new Counting(1);
        View you = day.call(View.class, day.create("Exposure", m));
        day.unwatch("Exposure");
        Plain real = new Plain(m.real);
        long may = 0;
        List<Contract> all = new ArrayList<>();
        for (int s = 0; s < 100; s++) for (int k = 0; k < 50; k++) all.add(new Contract("S" + s, 9 + 7 * (k % 5), 9000 + 40 * k, k % 2 == 0 ? Right.CALL : Right.PUT));
        for (int s = 0; s < 100; s++) { you.sharePrice("S" + s, 10000); real.sharePrice("S" + s, 10000); }
        for (Contract c : all) { you.position(c, 5); real.position(c, 5); you.volatility(c, 25); real.volatility(c, 25); may += 2; }
        // Half of them are sold again. They stay in the player's maps, but shouldn't cost calls any more.
        for (int i = 0; i < all.size(); i++) if (i % 50 >= 25) { you.position(all.get(i), 0); real.position(all.get(i), 0); may++; }
        for (int i = 0; i < 2000; i++) {
            Contract c = all.get(day.random.nextInt(all.size()));
            if (i % 4 == 0) { int p = 10000 + day.random.nextInt(-300, 301); you.sharePrice(c.stock(), p); real.sharePrice(c.stock(), p); may += 25; }
            else { double v = 20 + day.random.nextInt(100) / 10.0; you.volatility(c, v); real.volatility(c, v); may++; }
            you.total(c.stock());
        }
        Greeks a = you.total("S7");
        same(right, a, real.total("S7"), "total(S7)");
        day.line(Tone.FACT, String.format("You called the model %,d times, and %,d are allowed", m.calls, may));
        few.expect(m.calls <= may, String.format("You called the model %,d times, and %,d are allowed", m.calls, may));
    }
}
