package exchange.levels.v2;

import static exchange.levels.v2.Parts.*;

import desk.*;
import exchange.core.Day;
import exchange.core.Day.Tone;
import exchange.core.Level;
import java.util.*;

public final class OnePrice extends Level {
    interface View {
        Integer cost(List<Leg> legs);
        Double middle(List<Leg> legs);
        int available(List<Leg> legs);
        int affordable(OptionPackage wanted);
        List<Leg> combine(List<Leg> first, List<Leg> second);
    }

    @Override public String id() { return "v2-1"; }
    @Override public String title() { return "One price for many legs"; }
    @Override public String problem() { return "A trader wants four options as one trade, and asks for one price. The market only has prices for single options."; }
    @Override public List<String> skills() { return List.of("interfaces as parameters", "Integer and null", "LinkedHashMap", "signed amounts"); }
    @Override public List<String> files() { return List.of("PackagePricer"); }
    @Override public String folder() { return "volatility"; }

    @Override public String brief() {
        return """
            Traders rarely buy a single option. Buying a call at 100.00 and selling one at 105.00 costs less than the first call alone, and limits what we can win or lose. A trade like that is a **package**, and each part is a **leg**. We want one price for the whole thing.

            ## What to write
            Finish the class `PackagePricer`. It answers questions about packages with the newest quotes. The market changes between calls, so ask `quotes` again each time.

            ## PackagePricer(Quotes quotes)
            `quotes.quote(contract)` gives a contract's newest quote, or `null` if it isn't listed.

            A leg can **trade now** if its contract has a quote and someone is on the side we need. To BUY we need an ask above 0, and we pay `ask`. To SELL we need a bid above 0, and we get `bid`.

            ## Integer cost(List<Leg> legs)
            What one package costs now, in cents for one share. Each BUY leg adds its ask × `ratio()`, and each SELL leg takes away its bid × `ratio()`. Below 0 means that we get money. Return `null` if any leg can't trade now.

            ## Double middle(List<Leg> legs)
            Like `cost`, but every leg uses the middle of its quote, (bid + ask) / 2, with halves kept. Return `null` if any leg has no quote, or if its bid or its ask is 0.

            ## int available(List<Leg> legs)
            How many whole packages we could trade now with the sizes shown. A BUY leg uses up `askSize()` and a SELL leg `bidSize()`, and each package needs `ratio()` contracts. Return 0 if any leg can't trade now.

            ## int affordable(OptionPackage wanted)
            How many packages to trade right now: at most `wanted.count()`, at most what's available, and 0 if one package costs more than `wanted.limit()` or a leg can't trade now. A cost exactly at the limit is fine. With a limit of -200, we must get at least 200, so a cost of -210 is fine and -190 isn't.

            ## List<Leg> combine(List<Leg> first, List<Leg> second)
            The legs of a package that does both. If both contain the same contract, it becomes one leg: BUY 3 and SELL 1 make BUY 2. A contract that ends at 0 is left out. Contracts stay in the order in which they first appear, going through `first` and then `second`.

            ## Example
            The day opens with the same calls. `C100` is a call with strike 100.00.

            %s

            ## You can rely on
            - Lists of legs have at least one leg, and no contract twice in the same list.
            - Quotes with a price above 0 have a size of at least 1.
            """.formatted(example());
    }

    @Override public List<String> hints() {
        return List.of(
            "Three of the methods need the same two facts for a leg: which price applies, and which size. Write a small private method for each, with the BUY or SELL choice in one place.",
            "`Integer` can be `null` and `int` can't. Return `null` as soon as one leg can't trade. When you use the result, check for `null` before you compare it, or Java throws a `NullPointerException`.",
            "For `available`, one leg allows `size / ratio` packages, and whole-number division rounds down as you need. The package gets the smallest of those.",
            "For `middle`, divide by `2.0`, not `2`, or halves are lost.",
            "For `combine`, count signed contracts in a map: a BUY adds its ratio and a SELL subtracts it. `merge(contract, signed, Integer::sum)` does it. A `LinkedHashMap` remembers the order in which keys were first added, and a `HashMap` doesn't.",
            "Don't let `merge` remove a contract on the way: it could come back later in the wrong place. Skip the zeros at the end, when you turn the map back into legs.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("return None", "return null;  // needs Integer, not int"),
            row("min(size // ratio for ...)", "int least = Integer.MAX_VALUE;\nfor (...) least = Math.min(least, size / ratio);"),
            row("(a + b) / 2", "(a + b) / 2.0  // 2 would drop the half"),
            row("d = {}  # keeps order", "Map<K, V> d = new LinkedHashMap<>();"),
            row("for k, v in d.items():", "for (Map.Entry<K, V> e : d.entrySet()) {\n    e.getKey(); e.getValue();\n}"));
    }

    @Override public Map<String, String> starter() {
        return Map.of("PackagePricer", """
            import desk.*;
            import java.util.*;

            /** Turns the prices of single options into one price for a package. */
            public class PackagePricer {

                /** quotes gives the newest quote of a contract, or null if it isn't listed. */
                public PackagePricer(Quotes quotes) {
                }

                /** What one package costs now. Below 0 if we get money. null if a leg can't trade now. */
                public Integer cost(List<Leg> legs) {
                    return null;
                }

                /** The cost with every leg at the middle of its quote. null if a leg has no bid or no ask. */
                public Double middle(List<Leg> legs) {
                    return null;
                }

                /** How many whole packages the shown sizes allow. 0 if a leg can't trade now. */
                public int available(List<Leg> legs) {
                    return 0;
                }

                /** How many packages to trade now, within the count and the limit. */
                public int affordable(OptionPackage wanted) {
                    return 0;
                }

                /** The legs of a package that does both. Contracts that end at 0 are left out. */
                public List<Leg> combine(List<Leg> first, List<Leg> second) {
                    return List.of();
                }
            }
            """);
    }

    static final class Plain implements View {
        final Quotes q;
        Plain(Quotes q) { this.q = q; }
        public Integer cost(List<Leg> l) { return Parts.cost(q, l); }
        public Double middle(List<Leg> legs) {
            double s = 0;
            for (Leg l : legs) {
                OptionQuote x = q.quote(l.contract());
                if (x == null || x.bid() == 0 || x.ask() == 0) return null;
                s += (x.bid() + x.ask()) * (l.side() == Side.BUY ? 0.5 : -0.5) * l.ratio();
            }
            return s;
        }
        public int available(List<Leg> l) { return Parts.available(q, l); }
        public int affordable(OptionPackage p) { Integer c = cost(p.legs()); return c == null || c > p.limit() ? 0 : Math.min(p.count(), available(p.legs())); }
        public List<Leg> combine(List<Leg> a, List<Leg> b) {
            List<Leg> all = new ArrayList<>(a), out = new ArrayList<>();
            all.addAll(b);
            for (Contract c : all.stream().map(Leg::contract).distinct().toList()) {
                int n = all.stream().filter(l -> l.contract().equals(c)).mapToInt(l -> l.side() == Side.BUY ? l.ratio() : -l.ratio()).sum();
                if (n != 0) out.add(new Leg(c, n > 0 ? Side.BUY : Side.SELL, Math.abs(n)));
            }
            return out;
        }
    }

    private static final Contract A = call(9, 10000), B = call(9, 10500), D = call(9, 11000);
    private static final List<OptionQuote> FIRST = List.of(new OptionQuote(A, 240, 12, 250, 9), new OptionQuote(B, 65, 30, 70, 20), new OptionQuote(D, 10, 7, 15, 40));
    private static final List<Leg> SPREAD = List.of(buy(A, 1), sell(B, 1)), FLY = List.of(buy(A, 1), sell(B, 2), buy(D, 1));

    private static String shortName(String s) { return s.replace("C 9 100.00", "C100").replace("C 9 105.00", "C105").replace("C 9 110.00", "C110"); }

    static String example() {
        Map<Contract, OptionQuote> m = new HashMap<>();
        for (OptionQuote q : FIRST) m.put(q.contract(), q);
        View v = new Plain(m::get);
        StringBuilder s = new StringBuilder("```example\n");
        s.append("C100: 12 wanted at 240, 9 for sale at 250\nC105: 30 wanted at 65, 20 for sale at 70\nC110: 7 wanted at 10, 40 for sale at 15\n");
        s.append("\ncost([BUY 1 C100, SELL 2 C105, BUY 1 C110])\n=> ").append(v.cost(FLY)).append("\n250 - 2 × 65 + 15.\n");
        s.append("\nmiddle([BUY 1 C100, SELL 2 C105, BUY 1 C110])\n=> ").append(v.middle(FLY)).append("\n245 - 2 × 67.5 + 12.5.\n");
        s.append("\navailable([BUY 1 C100, SELL 2 C105, BUY 1 C110])\n=> ").append(v.available(FLY)).append("\n9 for C100, 30 / 2 = 15 for C105, 40 for C110.\n");
        s.append("\naffordable(the same legs, count=5, limit=130)\n=> ").append(v.affordable(new OptionPackage(FLY, 5, 130))).append("\nOne costs 135, which is over the limit.\n");
        s.append("\ncombine([BUY 1 C100, SELL 1 C105],\n        [BUY 1 C105, SELL 1 C110])\n=> ").append(shortName(legs(v.combine(SPREAD, List.of(buy(B, 1), sell(D, 1)))))).append("\nC105 is sold once and bought once, so it's gone.\n```");
        return s.toString();
    }

    @Override public List<exchange.core.Cases.Case> cases() { return PricerTests.all(); }

    @Override public void play(Day day) {
        Random r = day.random;
        List<Contract> all = new ArrayList<>();
        for (int e : new int[] {9, 37}) for (int k = 9500; k <= 11000; k += 500) { all.add(call(e, k)); all.add(put(e, k)); }
        Floor f = new Floor(r, all);
        f.empty = 5;
        View you = day.call(View.class, day.create("PackagePricer", f)), real = new Plain(f);
        Day.Goal price = day.goal("One price for a package"), size = day.goal("How many we can trade"), join = day.goal("Combines two packages");
        for (OptionQuote q : FIRST) f.now.put(q.contract(), q);
        look(day, you, real, f, all, FLY, 5, 130, price, size);
        look(day, you, real, f, all, FLY, 5, 135, price, size);
        both(day, you, real, SPREAD, List.of(buy(B, 1), sell(D, 1)), join);
        for (int i = 0; i < 40; i++) {
            f.tick(60);
            if (r.nextInt(6) == 0) f.now.remove(all.get(r.nextInt(all.size())));
            List<Leg> legs = random(r, all);
            Integer c = real.cost(legs);
            look(day, you, real, f, all, legs, 1 + r.nextInt(12), c == null ? 100 : c + r.nextInt(-2, 3), price, size);
            if (i % 3 == 0) both(day, you, real, legs, i % 2 == 0 ? legs.stream().map(l -> new Leg(l.contract(), other(l.side()), 1 + r.nextInt(l.ratio() + 1))).toList() : random(r, all), join);
        }
    }

    private static List<Leg> random(Random r, List<Contract> all) {
        List<Contract> pick = new ArrayList<>(all);
        Collections.shuffle(pick, r);
        return pick.subList(0, 1 + r.nextInt(4)).stream().map(c -> new Leg(c, r.nextBoolean() ? Side.BUY : Side.SELL, 1 + r.nextInt(3))).toList();
    }

    private static void look(Day day, View you, View real, Floor f, List<Contract> all, List<Leg> legs, int count, int limit, Day.Goal price, Day.Goal size) {
        day.event("A trader wants " + String.join(", ", legs.stream().map(Parts::name).toList()));
        day.line(Tone.PLAIN, count + " packages, for at most " + Day.money(limit) + " each");
        Integer c = you.cost(legs), c2 = real.cost(legs);
        Double m = you.middle(legs), m2 = real.middle(legs);
        int a = you.available(legs), a2 = real.available(legs), n = you.affordable(new OptionPackage(legs, count, limit)), n2 = real.affordable(new OptionPackage(legs, count, limit));
        day.line(Tone.FACT, "You said it costs " + c + ", with " + a + " available, and to trade " + n);
        day.led(Tone.PLAIN, c2 == null ? "NO PRICE" : Day.money(c2), "x " + n2);
        price.expect(Objects.equals(c, c2), "cost should be " + c2 + ", not " + c);
        price.expect(m == null ? m2 == null : m2 != null && Math.abs(m - m2) < 0.001, "middle should be " + m2 + ", not " + m);
        size.expect(a == a2, "available should be " + a2 + ", not " + a);
        size.expect(n == n2, "affordable should be " + n2 + ", not " + n);
        int e = legs.getFirst().contract().expiry();
        for (Leg l : legs) if (l.contract().expiry() != e) e = 0;
        int only = e;
        draw(day, f, all.stream().filter(x -> only == 0 || x.expiry() == only).toList(), f.spot, x -> 0);
    }

    private static void both(Day day, View you, View real, List<Leg> a, List<Leg> b, Day.Goal g) {
        day.event("Two packages become one");
        day.line(Tone.PLAIN, legs(a) + " and " + legs(b));
        List<Leg> x = you.combine(a, b), y = real.combine(a, b);
        day.line(Tone.FACT, "You returned " + legs(x));
        g.expect(y.equals(x), "combine should return " + legs(y));
    }
}
