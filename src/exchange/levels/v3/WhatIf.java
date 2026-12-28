package exchange.levels.v3;

import desk.*;
import exchange.core.Day;
import exchange.core.Day.Tone;
import exchange.core.Level;
import java.util.*;

public final class WhatIf extends Level {
    interface View {
        void sharePrice(String stock, int price);
        void volatility(Contract contract, double points);
        void traded(Contract contract, Side side, int contracts);
        long result(Scenario scenario);
        Scenario worst();
        Verdict check(OptionPackage wanted);
    }

    static final class Plain implements View {
        final Model m; final List<Scenario> all; final long max;
        final Map<Contract, Integer> own = new LinkedHashMap<>();
        final Map<Contract, Double> vol = new HashMap<>();
        final Map<String, Integer> price = new HashMap<>();
        Plain(Model m, List<Scenario> all, long max) { this.m = m; this.all = all; this.max = max; }
        public void sharePrice(String s, int p) { price.put(s, p); }
        public void volatility(Contract c, double v) { vol.put(c, v); }
        public void traded(Contract c, Side s, int n) { own.merge(c, s == Side.BUY ? n : -n, Integer::sum); }
        long one(Contract c, Scenario s) {
            int p = price.get(c.stock());
            double v = vol.get(c);
            return 100L * (m.price(c, (int) Math.round(p * (1 + s.sharesPercent() / 100)), Math.max(1, v + s.volatilityPoints())) - m.price(c, p, v));
        }
        public long result(Scenario s) { return own.entrySet().stream().filter(e -> e.getValue() != 0).mapToLong(e -> e.getValue() * one(e.getKey(), s)).sum(); }
        public Scenario worst() { return all.stream().min(Comparator.comparingLong(this::result)).orElseThrow(); }
        long after(OptionPackage p) {
            Plain x = new Plain(m, all, max);
            x.own.putAll(own); x.vol.putAll(vol); x.price.putAll(price);
            for (Leg l : p.legs()) x.traded(l.contract(), l.side(), l.ratio() * p.count());
            return x.result(x.worst());
        }
        boolean known(OptionPackage p) { return p.legs().stream().allMatch(l -> vol.containsKey(l.contract()) && price.containsKey(l.contract().stock())); }
        public Verdict check(OptionPackage p) {
            if (!known(p)) return Verdict.no("No price yet");
            long a = after(p);
            return a >= -max || a > result(worst()) ? Verdict.OK : Verdict.no("Could lose " + Day.money(-a));
        }
    }

    @Override public String id() { return "v3-3"; }
    @Override public String title() { return "What if"; }
    @Override public String problem() { return "The book looks calm today. A 20% crash would lose more than the whole fund has, and nobody checked."; }
    @Override public List<String> skills() { return List.of("arrays", "remembering results", "long amounts", "small private methods"); }
    @Override public List<String> files() { return List.of("ScenarioGate"); }
    @Override public String folder() { return "volatility"; }
    @Override public int limitSeconds() { return 10; }

    @Override public String brief() {
        return """
            The Greeks describe small moves. In a crash they're wrong, because everything changes at once. So risk teams also ask "what if?": they imagine a list of bad days and work out what each would do to us. A trade that makes the worst of them too bad isn't allowed.

            ## What to write
            Finish the class `ScenarioGate`. All results are in cents.

            ## ScenarioGate(Model model, List<Scenario> scenarios, long maxLoss)
            The bad days to imagine, and the most we may lose in any of them.

            ## What it hears
            - `void sharePrice(String stock, int price)`: the newest share price.
            - `void volatility(Contract contract, double points)`: the newest volatility of this contract.
            - `void traded(Contract contract, Side side, int contracts)`: we bought or sold this many more. Our position starts at 0.

            ## long result(Scenario scenario)
            What we'd gain, or lose if it's below 0, if this happened right now. For one contract that we own:
            1. The price now is `model.price(contract, sharePrice, volatility)`.
            2. The price then uses the share price `(int) Math.round(sharePrice * (1 + scenario.sharesPercent() / 100))` and the volatility `Math.max(1, volatility + scenario.volatilityPoints())`.
            3. One contract makes (then - now) × 100.

            Multiply by our position, and add up all contracts. With no positions, the result is 0.

            ## Scenario worst()
            The scenario from the list with the lowest result. If several are equal, the first of them.

            ## Verdict check(OptionPackage wanted)
            May we trade all `wanted.count()` packages? Nothing is traded yet, so `check` must not change our positions. Imagine that we also had `ratio()` × `count()` contracts of each leg, and take the lowest result of all scenarios.
            1. If the volatility or the share price of any leg isn't known, refuse.
            2. If the lowest result is `-maxLoss` or higher, allow it.
            3. If the lowest result is higher than our lowest result without the package, allow it too. It's a step out of danger.
            4. Otherwise refuse.

            Return `Verdict.OK`, or `Verdict.no("your reason")` with any reason that isn't blank. `wanted.limit()` plays no role.

            ## Example
            The day opens with the same calls, with `maxLoss` = 2,000,000, which is 20,000 dollars. We have sold 10 `P100`, ACME puts.

            %s

            ## How fast
            `model.price` is slow, so the game counts your calls. One `check` may use at most (scenarios + 1) calls for each leg of the package. The other methods together may use at most (scenarios + 1) calls:
            - for each `volatility` and each `traded` you hear, and
            - for each contract with a position that isn't 0, for each `sharePrice` of its stock.

            ## You can rely on
            - When `traded` is called, the contract's volatility and share price are known.
            - `result` is only asked for scenarios from the list. The list has at least one.
            """.formatted(example());
    }

    @Override public List<String> hints() {
        return List.of(
            "Start without the speed rule. Write one method that gives the result of one contract in one scenario, and build everything on it. Then look at which answers you keep working out again.",
            "The results of one contract only change with its volatility or its share price, not with our position. So for each contract, keep a `long[]` with one number for each scenario, for a position of 1.",
            "Our total is then only adding and multiplying: for each contract, position × its number. No model needed, so `worst` can do it as often as it likes.",
            "For `check`, get the `long[]` of each leg. For scenario `i`, the new result is the total for `i`, plus or minus `ratio * count` × the leg's number. You never have to touch the positions.",
            "When the share price changes, work out the arrays of that stock's held contracts again. For contracts with position 0, throw the array away, and make it when it's needed.",
            "\"Get the array, or make it now\" is `values.computeIfAbsent(contract, this::valuesOf)`. Removing an entry from `values` marks it as out of date. With that, `sharePrice` and `volatility` only remove things, and nothing is worked out twice.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("vals = [0] * n", "long[] vals = new long[n];"),
            row("if k not in cache:\n    cache[k] = f(k)\nreturn cache[k]", "return cache.computeIfAbsent(k, this::f);"),
            row("cache = {k: v for k, v in cache.items() if keep(k)}", "cache.keySet().removeIf(k -> !keep(k));"),
            row("min(range(n), key=lambda i: v[i])", "int best = 0;\nfor (int i = 1; i < n; i++) if (v[i] < v[best]) best = i;"),
            row("round(x)", "(int) Math.round(x)  // it returns a long"));
    }

    @Override public Map<String, String> starter() {
        return Map.of("ScenarioGate", """
            import desk.*;
            import java.util.*;

            /** Imagines bad days, and refuses trades that would make them too bad. Results are in cents. */
            public class ScenarioGate {

                /** maxLoss is the most we may lose in any scenario, as a number above 0. */
                public ScenarioGate(Model model, List<Scenario> scenarios, long maxLoss) {
                }

                /** The newest price of one share, in cents. */
                public void sharePrice(String stock, int price) {
                }

                /** The newest volatility of this contract, in points. */
                public void volatility(Contract contract, double points) {
                }

                /** We bought or sold this many more contracts. */
                public void traded(Contract contract, Side side, int contracts) {
                }

                /** What we'd gain if this happened right now. Below 0 for a loss. */
                public long result(Scenario scenario) {
                    return 0;
                }

                /** The scenario with the lowest result, or the first of them if several are equal. */
                public Scenario worst() {
                    return null;
                }

                /** May we trade these packages? Changes nothing. */
                public Verdict check(OptionPackage wanted) {
                    return Verdict.OK;
                }
            }
            """);
    }

    static final int[] MOVES = {-20, -10, 0, 10, 20}, VOLS = {-5, 0, 15};
    static final List<Scenario> LIST = list();
    static List<Scenario> list() {
        List<Scenario> out = new ArrayList<>();
        for (int v : VOLS) for (int m : MOVES) if (m != 0 || v != 0) out.add(new Scenario((m > 0 ? "+" : "") + m + "%, " + (v > 0 ? "+" : "") + v + " points", m, v));
        return List.copyOf(out);
    }

    private static final Contract P = new Contract("ACME", 30, 10000, Right.PUT), LOW = new Contract("ACME", 30, 9000, Right.PUT);

    static OptionPackage pack(int count, Leg... legs) { return new OptionPackage(List.of(legs), count, 0); }

    static String example() {
        Plain p = new Plain(new exchange.levels.v1.Pricing(1), LIST, 2_000_000);
        p.sharePrice("ACME", 10000); p.volatility(P, 25); p.volatility(LOW, 30); p.traded(P, Side.SELL, 10);
        Scenario w = p.worst();
        OptionPackage more = pack(5, new Leg(P, Side.SELL, 1)), safe = pack(10, new Leg(LOW, Side.BUY, 1)), spread = pack(10, new Leg(P, Side.SELL, 1), new Leg(LOW, Side.BUY, 2));
        return "```example\nworst()\n=> \"" + w.name() + "\"\n\nresult(that scenario)\n=> " + p.result(w) + "\nThe puts let others sell us shares at 100.00 when they\ncost 80.00.\n"
            + "\ncheck(5 packages of [SELL 1 P100])\n=> " + (p.check(more).allowed() ? "allowed" : "refused") + "\nThe worst result would be " + p.after(more) + ".\n"
            + "\ncheck(10 packages of [BUY 1 P90])\n=> " + (p.check(safe).allowed() ? "allowed" : "refused") + "\nThe worst result would be " + p.after(safe) + ". Puts we own\ngain in a crash.\n"
            + "\ncheck(10 packages of [SELL 1 P100, BUY 2 P90])\n=> " + (p.check(spread).allowed() ? "allowed" : "refused") + "\nThe worst result would be " + p.after(spread) + ".\n```";
    }

    @Override public List<exchange.core.Cases.Case> cases() { return ScenarioGateTests.all(); }

    @Override public void play(Day day) {
        Day.Goal result = day.goal("The right result for every scenario"), gate = day.goal("Allows and refuses the right trades"), few = day.goal("Few calls to the model");
        Counting m = new Counting(1);
        int k = LIST.size() + 1;
        View you = day.call(View.class, day.create("ScenarioGate", m, LIST, 2_000_000L));
        Plain real = new Plain(m.real, LIST, 2_000_000);
        Random r = day.random;
        String[] stocks = {"ACME", "ZETA"};
        int[] spot = {10000, 5000};
        long may = 0;
        List<Contract> all = new ArrayList<>(List.of(P, LOW));
        for (int i = 0; i < 9; i++) { int s = r.nextInt(2); Contract c = new Contract(stocks[s], 30 + 28 * r.nextInt(2), Math.round(spot[s] * (0.8f + r.nextInt(9) * 0.05f)), r.nextBoolean() ? Right.CALL : Right.PUT); if (!all.contains(c)) all.add(c); }
        day.event("The market opens");
        for (int s = 0; s < 2; s++) { real.sharePrice(stocks[s], spot[s]); you.sharePrice(stocks[s], spot[s]); }
        for (Contract c : all) { double v = c == P ? 25 : c == LOW ? 30 : 20 + r.nextInt(15); real.volatility(c, v); you.volatility(c, v); may += k; }
        day.event("We sell 10 ACME P 30 100.00");
        real.traded(P, Side.SELL, 10); you.traded(P, Side.SELL, 10); may += k;
        if (!look(day, you, real, result)) return;
        if (!check(day, you, real, pack(5, new Leg(P, Side.SELL, 1)), gate, false)) return;
        if (!check(day, you, real, pack(10, new Leg(LOW, Side.BUY, 1)), gate, false)) return;
        if (!check(day, you, real, pack(10, new Leg(P, Side.SELL, 1), new Leg(LOW, Side.BUY, 2)), gate, false)) return;
        may += 4L * k;
        for (int i = 0; i < 45; i++) {
            Contract c = all.get(r.nextInt(all.size()));
            int s = c.stock().equals("ACME") ? 0 : 1;
            switch (r.nextInt(5)) {
                case 0 -> { spot[s] += spot[s] * r.nextInt(-4, 5) / 100; day.event(c.stock() + " moves to " + Day.money(spot[s])); real.sharePrice(c.stock(), spot[s]); you.sharePrice(c.stock(), spot[s]);
                    may += k * real.own.entrySet().stream().filter(e -> e.getValue() != 0 && e.getKey().stock().equals(c.stock())).count(); if (!look(day, you, real, result)) return; }
                case 1 -> { double v = 15 + r.nextInt(30); day.event(exchangeName(c) + " has volatility " + v); real.volatility(c, v); you.volatility(c, v); may += k; if (!look(day, you, real, result)) return; }
                default -> {
                    List<Contract> pick = new ArrayList<>(all);
                    Collections.shuffle(pick, r);
                    Leg[] legs = pick.subList(0, 1 + r.nextInt(3)).stream().map(x -> new Leg(x, r.nextBoolean() ? Side.BUY : Side.SELL, 1 + r.nextInt(2))).toArray(Leg[]::new);
                    if (r.nextInt(4) == 0) legs = real.own.entrySet().stream().filter(e -> e.getValue() != 0).limit(1).map(e -> new Leg(e.getKey(), e.getValue() > 0 ? Side.SELL : Side.BUY, 1)).toArray(Leg[]::new);
                    if (legs.length == 0) continue;
                    may += (long) k * legs.length;
                    OptionPackage p = pack(1 + r.nextInt(12), legs);
                    if (!check(day, you, real, p, gate, true)) return;
                    if (real.check(p).allowed() || r.nextInt(3) == 0) {
                        day.event(real.check(p).allowed() ? "We trade it" : "Another desk had already traded it");
                        for (Leg l : p.legs()) { real.traded(l.contract(), l.side(), l.ratio() * p.count()); you.traded(l.contract(), l.side(), l.ratio() * p.count()); may += k; }
                        if (!look(day, you, real, result)) return;
                    }
                }
            }
            few.expect(m.calls <= may, "You've called the model " + m.calls + " times. So far, " + may + " are allowed");
        }
        day.event("A trader wants a contract without a price");
        Verdict v = you.check(pack(1, new Leg(new Contract("ACME", 99, 10000, Right.CALL), Side.BUY, 1)));
        gate.expect(v != null && !v.allowed(), "Its volatility isn't known, so check should refuse it");
        if (day.seed == 1 && day.ok()) big(day, few);
    }

    private static String exchangeName(Contract c) { return c.stock() + " " + (c.right() == Right.CALL ? "C " : "P ") + c.expiry() + " " + Day.money(c.strike()); }

    private static boolean look(Day day, View you, Plain real, Day.Goal g) {
        boolean ok = true;
        for (Scenario s : LIST) { long a = you.result(s), b = real.result(s); ok &= a == b; if (a != b) { g.fail("result(\"" + s.name() + "\") should be " + b + ", not " + a); break; } }
        Scenario a = you.worst(), b = real.worst();
        day.line(Tone.FACT, "Your worst case is " + (a == null ? "null" : "\"" + a.name() + "\", with " + Day.money(you.result(a))));
        ok &= g.expect(b.equals(a), "worst() should be \"" + b.name() + "\"");
        long w = real.result(b);
        day.led(w < -real.max ? Tone.BAD : Tone.PLAIN, "WORST", String.format("%s$%,d", w < 0 ? "-" : "", Math.abs(w) / 100));
        double[][] grid = new double[VOLS.length][MOVES.length];
        for (int i = 0; i < VOLS.length; i++) for (int j = 0; j < MOVES.length; j++) grid[i][j] = real.result(new Scenario("", MOVES[j], VOLS[i])) / 100.0;
        day.heat("What if (down: volatility, across: shares)", Arrays.stream(MOVES).mapToObj(x -> (x > 0 ? "+" : "") + x + "%").toList(), Arrays.stream(VOLS).mapToObj(x -> (x > 0 ? "+" : "") + x).toList(), grid);
        return ok;
    }

    private static boolean check(Day day, View you, Plain real, OptionPackage p, Day.Goal g, boolean random) {
        day.event("May we trade " + p.count() + " of " + String.join(", ", p.legs().stream().map(l -> l.side() + " " + l.ratio() + " " + exchangeName(l.contract())).toList()) + "?");
        Verdict a = you.check(p), b = real.check(p);
        long now = real.result(real.worst()), then = real.after(p);
        day.line(Tone.PLAIN, "Worst result now " + Day.money(now) + ", with this trade " + Day.money(then) + ", limit " + Day.money(-real.max));
        day.line(Tone.FACT, a == null ? "You returned null" : a.allowed() ? "You allowed it" : "You refused it: " + a.reason());
        if (!g.expect(a != null && a.allowed() == b.allowed(), "check should " + (b.allowed() ? "allow" : "refuse") + " this")) return false;
        return g.expect(a.allowed() || a.reason() != null && !a.reason().isBlank(), "A refusal needs a reason");
    }

    private static void big(Day day, Day.Goal few) {
        day.event("The big day: 2,000 contracts, and 500 traders asking");
        Counting m = new Counting(1);
        View you = day.call(View.class, day.create("ScenarioGate", m, LIST, 1L << 50));
        day.unwatch("ScenarioGate");
        you.sharePrice("ACME", 10000);
        List<Contract> all = new ArrayList<>();
        for (int i = 0; i < 2000; i++) { Contract c = new Contract("ACME", 10 + i % 20, 8000 + 40 * (i / 20), i % 2 == 0 ? Right.CALL : Right.PUT); all.add(c); you.volatility(c, 25); you.traded(c, i % 3 == 0 ? Side.SELL : Side.BUY, 1 + i % 7); }
        long may = (4000L + 500) * (LIST.size() + 1);
        for (int i = 0; i < 500; i++) you.check(pack(3, new Leg(all.get(i * 3), Side.SELL, 1)));
        day.line(Tone.FACT, String.format("You called the model %,d times, and %,d are allowed", m.calls, may));
        few.expect(m.calls <= may, String.format("You called the model %,d times, and %,d are allowed", m.calls, may));
    }
}
