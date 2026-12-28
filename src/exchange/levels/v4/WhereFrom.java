package exchange.levels.v4;

import desk.*;
import exchange.core.Day;
import exchange.core.Day.Tone;
import exchange.core.Level;
import exchange.levels.v1.Pricing;
import java.util.*;

public final class WhereFrom extends Level {
    interface View {
        void trade(Contract contract, Side side, int price, int contracts);
        Causes explain(Contract contract, MarketMoment close);
        Map<String, Causes> byStock(MarketMoment close);
        List<Contract> surprises(MarketMoment close, double dollars);
    }

    static final Comparator<Contract> ORDER = Comparator.comparing(Contract::stock).thenComparingInt(Contract::expiry).thenComparingInt(Contract::strike).thenComparing(Contract::right);

    static final class Plain implements View {
        record Trade(Contract c, int n, int price) {}
        final Model m; final MarketMoment open; final Map<Contract, Integer> held;
        final List<Trade> trades = new ArrayList<>();
        Plain(Model m, MarketMoment open, Map<Contract, Integer> held) { this.m = m; this.open = open; this.held = held; }
        public void trade(Contract c, Side s, int price, int n) { trades.add(new Trade(c, s == Side.BUY ? n : -n, price)); }
        public Causes explain(Contract c, MarketMoment close) {
            int n = held.getOrDefault(c, 0);
            double t = trades.stream().filter(x -> x.c.equals(c)).mapToDouble(x -> x.n * (close.prices().get(c) - x.price)).sum();
            if (n == 0) return new Causes(0, 0, 0, 0, t, 0);
            double v = open.volatilities().get(c), move = (close.sharePrices().get(c.stock()) - open.sharePrices().get(c.stock())) / 100.0;
            Greeks g = m.greeks(c, open.sharePrices().get(c.stock()), v);
            double d = n * g.delta() * move, ga = n * g.gamma() * move * move / 2, ve = n * g.vega() * (close.volatilities().get(c) - v), th = n * g.theta() * (close.day() - open.day());
            return new Causes(d, ga, ve, th, t, (double) n * (close.prices().get(c) - open.prices().get(c)) - d - ga - ve - th);
        }
        Set<Contract> all() { Set<Contract> s = new TreeSet<>(ORDER); held.forEach((c, n) -> { if (n != 0) s.add(c); }); trades.forEach(t -> s.add(t.c)); return s; }
        public Map<String, Causes> byStock(MarketMoment close) { Map<String, Causes> out = new TreeMap<>(); for (Contract c : all()) out.merge(c.stock(), explain(c, close), Causes::plus); return out; }
        public List<Contract> surprises(MarketMoment close, double d) {
            return all().stream().filter(c -> Math.abs(explain(c, close).rest()) > d).sorted(Comparator.comparingDouble((Contract c) -> -Math.abs(explain(c, close).rest())).thenComparing(ORDER)).toList();
        }
    }

    @Override public String id() { return "v4-3"; }
    @Override public String title() { return "Where the money came from"; }
    @Override public String problem() { return "The fund made 40,000 dollars today. The boss asks if we were right about volatility, or just lucky that ACME went up."; }
    @Override public List<String> skills() { return List.of("adding up records", "TreeMap and merge", "Comparator reversed", "breaking up a calculation"); }
    @Override public List<String> files() { return List.of("ProfitReport"); }
    @Override public String folder() { return "volatility"; }

    @Override public String brief() {
        return """
            A profit alone says little. If we bet on volatility and made money because the shares went up, we were lucky, and next time we may not be. So every evening the profit is split up by cause. What's left over is a warning: a wrong price, a wrong position, or something we don't understand.

            ## What to write
            Finish the class `ProfitReport`, one for each day. All results are in dollars, but prices are in cents for one share, and a contract covers 100 shares. The two cancel out: one contract whose price rises by 1 cent makes exactly 1 dollar.

            ## ProfitReport(Model model, MarketMoment open, Map<Contract, Integer> held)
            The market when the day began, and what we held then. Below 0 means that we were short.

            ## void trade(Contract contract, Side side, int price, int contracts)
            We bought or sold during the day.

            ## Causes explain(Contract contract, MarketMoment close)
            Why this contract made or lost money, if the day ends with `close`. `position` is what we held when the day began, without today's trades. The Greeks come from `model.greeks` with the share price and volatility of `open`. `move` is how much the share price changed from `open` to `close`, in **dollars**.

            | Cause | Dollars |
            |---|---|
            | `delta` | position × delta × move |
            | `gamma` | position × gamma × move × move / 2 |
            | `vega` | position × vega × change in volatility |
            | `theta` | position × theta × days from open to close |
            | `trades` | for each trade: contracts × (price at the close - trade price). A SELL counts its contracts below 0 |
            | `rest` | what the position really made, minus the first four |

            What the position really made is position × (price at the close - price at the open).

            A contract that we didn't hold in the morning has only `trades`. One that we neither held nor traded has `Causes.ZERO`.

            ## Map<String, Causes> byStock(MarketMoment close)
            For each stock, the causes of all its contracts added up. Include each stock where we held or traded something. The map lists stocks from A to Z.

            ## List<Contract> surprises(MarketMoment close, double dollars)
            The contracts whose `rest` is more than `dollars` away from 0, in either direction. The one that's furthest away comes first. If two are equal, sort by stock, expiry, strike, and call before put.

            ## Example
            The day opens with the same calls. In the morning we hold 10 `C100`.

            %s

            ## You can rely on
            - `open` has the share price, volatility, and price of each contract in `held`. It may have no entry for contracts that we only traded.
            - `close` has everything for contracts that we held or traded.
            - The methods can be asked several times, with different values for `close`.
            - `held` can contain contracts with a position of 0. Treat them as not held.
            - Results only have to be right to a hundredth.
            """.formatted(example());
    }

    @Override public List<String> hints() {
        return List.of(
            "Write `explain` first. The other two methods only call it and collect the answers. Give each cause its own local variable with the same name, so you can compare your code with the table line by line.",
            "Share prices are whole cents, and `move` is in dollars. Divide by `100.0`, because `/ 100` with whole numbers drops the cents.",
            "`open.volatilities().get(contract)` is `null` for a contract we only traded, and turning `null` into a `double` throws a `NullPointerException`. So deal with position 0 before you look anything up.",
            "You don't need to keep each trade. For all trades of a contract together, contracts × close price - contracts × trade price only needs two sums. Keeping a list of trades is fine too.",
            "`byStock` in one line inside a loop: `out.merge(contract.stock(), explain(contract, close), Causes::plus);`. A `TreeMap` keeps the stocks sorted. The loop has to go over held and traded contracts, each once, so collect them in a `Set`.",
            "For `surprises`, work out each `rest` once and keep it in a `Map<Contract, Double>` with its distance from 0. Sort with `Comparator.comparingDouble((Contract c) -> distance.get(c)).reversed().thenComparing(...)`. The type in front of `c` is needed, because Java can't guess it through `reversed()`.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("cents / 100", "cents / 100.0  // / 100 drops the cents"),
            row("d[k] = d[k] + v if k in d else v", "d.merge(k, v, Causes::plus);"),
            row("sorted(d.items())", "Map<String, Causes> d = new TreeMap<>();  // always sorted"),
            row("xs.sort(key=lambda c: -dist[c])", "xs.sort(Comparator.comparingDouble((Contract c) -> dist.get(c)).reversed());"),
            row("set(held) | set(traded)", "Set<Contract> all = new HashSet<>(held.keySet());\nall.addAll(traded.keySet());"));
    }

    @Override public Map<String, String> starter() {
        return Map.of("ProfitReport", """
            import desk.*;
            import java.util.*;

            /** Splits one day's profit into its causes. All results are in dollars. */
            public class ProfitReport {

                /** The market when the day began, and what we held then. */
                public ProfitReport(Model model, MarketMoment open, Map<Contract, Integer> held) {
                }

                /** We bought or sold during the day. */
                public void trade(Contract contract, Side side, int price, int contracts) {
                }

                /** Why this contract made or lost money, if the day ends like this. */
                public Causes explain(Contract contract, MarketMoment close) {
                    return Causes.ZERO;
                }

                /** The causes for each stock, from A to Z. */
                public Map<String, Causes> byStock(MarketMoment close) {
                    return Map.of();
                }

                /** Contracts whose rest is more than this many dollars away from 0, furthest first. */
                public List<Contract> surprises(MarketMoment close, double dollars) {
                    return List.of();
                }
            }
            """);
    }

    private static final Contract C = new Contract("ACME", 30, 10000, Right.CALL);

    static String say(Causes c) { return c == null ? "null" : String.format("delta %.2f, gamma %.2f, vega %.2f, theta %.2f, trades %.2f, rest %.2f", c.delta(), c.gamma(), c.vega(), c.theta(), c.trades(), c.rest()); }
    static String name(Contract c) { return c == null ? "null" : c.stock() + " " + (c.right() == Right.CALL ? "C " : "P ") + c.expiry() + " " + Day.money(c.strike()); }

    private static MarketMoment moment(int d, Map<String, Integer> spots, Map<Contract, Double> vols) {
        Pricing m = new Pricing(d);
        Map<Contract, Integer> prices = new HashMap<>();
        vols.forEach((c, v) -> prices.put(c, m.price(c, spots.get(c.stock()), v)));
        return new MarketMoment(d, spots, vols, prices);
    }

    private static final MarketMoment OPEN = moment(1, Map.of("ACME", 10000), Map.of(C, 25.0)), CLOSE = moment(2, Map.of("ACME", 10150), Map.of(C, 26.5));

    static String example() {
        Plain p = new Plain(new Pricing(1), OPEN, Map.of(C, 10));
        StringBuilder s = new StringBuilder("```example\nopen:  day 1, ACME 10000, C100 " + OPEN.prices().get(C) + " at 25.0 points\nclose: day 2, ACME 10150, C100 " + CLOSE.prices().get(C) + " at 26.5 points\n");
        s.append("\nexplain(C100, close)\n=> ").append(say(p.explain(C, CLOSE)).replace(", vega", ",\n   vega").replace(", trades", ",\n   trades")).append("\nIt made 10 × ").append(CLOSE.prices().get(C) - OPEN.prices().get(C)).append(" dollars. The move is 1.50.\n");
        p.trade(C, Side.SELL, CLOSE.prices().get(C) - 20, 4);
        return s.append("\ntrade(C100, SELL, ").append(CLOSE.prices().get(C) - 20).append(", 4)\n\nexplain(C100, close)\n=> ").append(say(p.explain(C, CLOSE)).replace(", vega", ",\n   vega").replace(", trades", ",\n   trades")).append("\nWe sold 4 for 20 less than they cost in the evening.\n```").toString();
    }

    @Override public List<exchange.core.Cases.Case> cases() { return ProfitReportTests.all(); }

    @Override public void play(Day day) {
        Day.Goal why = day.goal("Explains every contract"), stock = day.goal("Adds up each stock"), odd = day.goal("Finds the surprises");
        Pricing m = new Pricing(1);
        day.event("The first day begins with 10 " + name(C));
        View you = day.call(View.class, day.create("ProfitReport", m, OPEN, Map.of(C, 10)));
        Plain real = new Plain(m, OPEN, Map.of(C, 10));
        if (!evening(day, you, real, CLOSE, 5, why, stock, odd)) return;
        trade(day, you, real, C, Side.SELL, CLOSE.prices().get(C) - 20, 4);
        if (!evening(day, you, real, CLOSE, 5, why, stock, odd)) return;

        Random r = day.random;
        String[] stocks = {"ZETA", "ACME", "ORBT"};
        Map<String, Integer> spot = new HashMap<>(Map.of("ACME", 10000, "ZETA", 5000, "ORBT", 7500));
        int d = 3;
        for (int k = 0; k < 7; k++) {
            m = new Pricing(d);
            Map<Contract, Double> vols = new HashMap<>();
            Map<Contract, Integer> held = new HashMap<>();
            for (int i = 0; i < 6; i++) {
                String s = stocks[r.nextInt(3)];
                Contract c = new Contract(s, d + 7 + 14 * r.nextInt(4), Math.round(spot.get(s) * (0.9f + 0.05f * r.nextInt(5))), r.nextBoolean() ? Right.CALL : Right.PUT);
                vols.put(c, 20.0 + r.nextInt(120) / 10.0);
                held.put(c, r.nextInt(-20, 21));
            }
            MarketMoment open = moment(d, Map.copyOf(spot), Map.copyOf(vols));
            day.event("Day " + d + " begins with " + held.values().stream().filter(n -> n != 0).count() + " different contracts");
            day.led(Tone.PLAIN, "DAY " + d, "");
            you = day.call(View.class, day.create("ProfitReport", m, open, Map.copyOf(held)));
            real = new Plain(m, open, Map.copyOf(held));
            List<Contract> known = new ArrayList<>(vols.keySet());
            known.sort(ORDER);
            for (int i = 0; i < 4; i++) {
                Contract c = r.nextInt(3) > 0 ? known.get(r.nextInt(known.size())) : new Contract("ACME", d + 20 + i, 10000 + 100 * i, Right.PUT);
                vols.putIfAbsent(c, 22.0);
                trade(day, you, real, c, r.nextBoolean() ? Side.BUY : Side.SELL, Math.max(1, m.price(c, spot.get(c.stock()), vols.get(c)) + r.nextInt(-9, 10)), 1 + r.nextInt(12));
            }
            for (String s : stocks) spot.merge(s, spot.get(s) * r.nextInt(-5, 6) / 100 + r.nextInt(-20, 21), Integer::sum);
            vols.replaceAll((c, v) -> Math.max(8, v + r.nextInt(-40, 41) / 10.0));
            d += r.nextInt(3) == 0 ? 3 : 1; // a weekend
            if (!evening(day, you, real, moment(d, Map.copyOf(spot), Map.copyOf(vols)), r.nextInt(40), why, stock, odd)) return;
        }
    }

    private static void trade(Day day, View you, Plain real, Contract c, Side side, int price, int n) {
        day.event("We " + (side == Side.BUY ? "buy " : "sell ") + n + " " + name(c) + " at " + Day.money(price));
        day.led(side == Side.BUY ? Tone.BUY : Tone.SELL, side + " " + n, Day.money(price));
        real.trade(c, side, price, n);
        you.trade(c, side, price, n);
    }

    private static boolean near(Causes a, Causes b) {
        return a != null && Math.abs(a.delta() - b.delta()) < 0.01 && Math.abs(a.gamma() - b.gamma()) < 0.01 && Math.abs(a.vega() - b.vega()) < 0.01 && Math.abs(a.theta() - b.theta()) < 0.01 && Math.abs(a.trades() - b.trades()) < 0.01 && Math.abs(a.rest() - b.rest()) < 0.01;
    }

    private static boolean evening(Day day, View you, Plain real, MarketMoment close, double dollars, Day.Goal why, Day.Goal stock, Day.Goal odd) {
        day.event("The market closes on day " + close.day());
        Map<String, Causes> b = real.byStock(close);
        Causes all = b.values().stream().reduce(Causes.ZERO, Causes::plus);
        day.led(all.total() < 0 ? Tone.BAD : Tone.DEAL, all.total() < 0 ? "LOST" : "MADE", String.format("$%,.0f", Math.abs(all.total())));
        List<List<String>> rows = new ArrayList<>();
        b.forEach((s, c) -> rows.add(java.util.stream.Stream.concat(java.util.stream.Stream.of(s), java.util.stream.DoubleStream.of(c.delta(), c.gamma(), c.vega(), c.theta(), c.trades(), c.rest()).mapToObj(x -> String.format("%,.0f", x))).toList()));
        day.table("Profit by cause", List.of("Stock", "Delta", "Gamma", "Vega", "Theta", "Trades", "Rest"), rows);
        for (Contract c : real.all()) { Causes x = you.explain(c, close); if (!why.expect(near(x, real.explain(c, close)), "explain(" + name(c) + ") should be " + say(real.explain(c, close)) + ", not " + say(x))) return false; }
        Contract never = new Contract("NOPE", 30, 100, Right.CALL);
        if (!why.expect(near(you.explain(never, close), Causes.ZERO), "We never had " + name(never) + ", so explain should return Causes.ZERO")) return false;
        Map<String, Causes> a = you.byStock(close);
        day.line(Tone.FACT, "You found causes for " + (a == null ? "null" : a.keySet()));
        if (!stock.expect(a != null && List.copyOf(a.keySet()).equals(List.copyOf(b.keySet())), "byStock should list " + b.keySet() + ", in this order")) return false;
        for (String s : b.keySet()) if (!stock.expect(near(a.get(s), b.get(s)), "For " + s + ", byStock should say " + say(b.get(s)) + ", not " + say(a.get(s)))) return false;
        List<Contract> x = you.surprises(close, dollars), y = real.surprises(close, dollars);
        day.line(Tone.FACT, "More than " + Math.round(dollars) + " dollars unexplained, you say: " + (x == null ? "null" : x.stream().map(WhereFrom::name).toList()));
        return odd.expect(y.equals(x), "surprises should be " + y.stream().map(WhereFrom::name).toList());
    }
}
