package exchange.levels.v1;

import desk.*;
import exchange.core.Day;
import exchange.core.Day.Tone;
import exchange.core.Level;
import java.util.*;

public final class OptionChain extends Level {
    interface View {
        void on(OptionQuote quote);
        OptionQuote quote(Contract contract);
        List<Integer> expiries();
        int nearestStrike(int expiry, int price);
        List<OptionQuote> around(int expiry, Right right, int price, int count);
        void today(int day);
    }

    /** The trusted answer, written as plainly as possible: look at every contract, every time. */
    static final class Plain implements View {
        final Map<Contract, OptionQuote> all = new HashMap<>();
        public void on(OptionQuote q) { all.put(q.contract(), q); }
        public OptionQuote quote(Contract c) { return all.get(c); }
        public List<Integer> expiries() { return all.keySet().stream().map(Contract::expiry).distinct().sorted().toList(); }
        public int nearestStrike(int expiry, int price) {
            return all.keySet().stream().filter(c -> c.expiry() == expiry).map(Contract::strike)
                .min(Comparator.<Integer>comparingInt(k -> Math.abs(k - price)).thenComparingInt(k -> k)).orElse(0);
        }
        public List<OptionQuote> around(int expiry, Right right, int price, int count) {
            List<OptionQuote> all = this.all.values().stream().filter(q -> q.contract().expiry() == expiry && q.contract().right() == right)
                .sorted(Comparator.comparingInt(q -> q.contract().strike())).toList();
            int above = 0;
            while (above < all.size() && all.get(above).contract().strike() <= price) above++;
            return all.subList(Math.max(0, above - count), Math.min(all.size(), above + count));
        }
        public void today(int day) { all.keySet().removeIf(c -> c.expiry() < day); }
    }

    @Override public String id() { return "v1-1"; }
    @Override public String title() { return "The option chain"; }
    @Override public String problem() { return "One stock has thousands of options, their prices change all day, and the traders can't find the one they need."; }
    @Override public List<String> skills() { return List.of("nested maps", "TreeMap", "records as keys", "floor and ceiling"); }
    @Override public List<String> files() { return List.of("Chain"); }
    @Override public String folder() { return "volatility"; }
    @Override public int limitSeconds() { return 10; }

    @Override public String brief() {
        return """
            An option is a deal about shares. A **call** lets its owner buy 100 shares at a fixed price, called the **strike**, until a last day, called the **expiry**. A **put** lets its owner sell 100 shares at the strike. Each mix of expiry, strike, and call or put is its own `Contract` with its own price. All the contracts of one stock together are its option chain.

            ## What to write
            Finish the class `Chain`. It holds the chain of one stock. The market calls `on` each time a contract's prices change, and traders ask the other methods questions in between, in any order.

            ## void on(OptionQuote quote)
            The newest prices of `quote.contract()`. They replace that contract's earlier ones. A contract is **listed** from its first quote on, even if the quote's bid and ask are 0.

            ## OptionQuote quote(Contract contract)
            The newest quote of that contract, or `null` if it isn't listed.

            ## List<Integer> expiries()
            Each expiry that has at least one listed contract, once, earliest first.

            ## int nearestStrike(int expiry, int price)
            The strike closest to `price` among the contracts with this expiry, calls and puts together. If two strikes are equally close, return the lower one. Return 0 if nothing is listed for this expiry.

            ## List<OptionQuote> around(int expiry, Right right, int price, int count)
            Look only at listed contracts with this `expiry` and `right`. Return the newest quotes of:
            1. the `count` highest strikes that are less than or equal to `price`, and
            2. the `count` lowest strikes that are more than `price`.

            The lowest strike comes first in the list. If one side has fewer than `count` strikes, return those it has, and don't fill up from the other side. Return an empty list if there are none.

            ## void today(int day)
            A new day starts. Contracts whose `expiry()` is less than `day` are no longer listed. A contract still trades on its expiry day itself.

            ## Example
            The day opens with the same calls. `C` is a call and `P` a put, written with expiry and strike.

            %s

            ## How fast
            With 40,000 listed contracts, one call of `around` must take less than 15 µs on average. A µs is a millionth of a second.

            ## You can rely on
            - Every quote is about the same stock.
            - `count` is at least 1, and days never go backwards.
            - Some strikes have only a call or only a put.
            """.formatted(example());
    }

    @Override public List<String> hints() {
        return List.of(
            "Which question is hard with one big `Map<Contract, OptionQuote>`? `quote` is easy, but `around` would have to look at every contract. Think about how you'd file 40,000 papers so that you could walk straight to one expiry, and then to one strike.",
            "Traders always name the expiry first, then ask about strikes in order. So keep the expiries sorted, and inside each one, keep the strikes sorted. A map can have another map as its value.",
            "Calls and puts need separate answers in `around`, so give them separate maps: `TreeMap<Integer, TreeMap<Integer, OptionQuote>> calls` and the same for `puts`. The outer key is the expiry and the inner key is the strike.",
            "In `on`, use `computeIfAbsent(expiry, e -> new TreeMap<>()).put(strike, quote)`. For `nearestStrike`, `floorKey(price)` gives the closest strike at or below and `ceilingKey(price)` the closest at or above. Each is `null` if there is none. Do that in both maps and keep the best.",
            "In `around`, `strikes.headMap(price, true).descendingMap().values()` walks down from `price`, and `strikes.tailMap(price, false).values()` walks up. Stop each after `count`. The first walk comes out backwards, so add each quote with `addFirst`.",
            "`today` is one line for each map: `calls.headMap(day).clear()`. A `headMap` is a view, so clearing it removes those entries from the real map. For `expiries`, put both key sets in a `TreeSet`.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("d = defaultdict(SortedDict)\nd[a][b] = x", "Map<Integer, TreeMap<Integer, X>> d = new TreeMap<>();\nd.computeIfAbsent(a, k -> new TreeMap<>()).put(b, x);"),
            row("d.get(a, {})", "d.getOrDefault(a, new TreeMap<>())"),
            row("keys[bisect_right(keys, x) - 1]", "map.floorKey(x)  // null if none"),
            row("keys[bisect_left(keys, x)]", "map.ceilingKey(x)  // null if none"),
            row("sorted(set(a) | set(b))", "Set<Integer> s = new TreeSet<>(a);\ns.addAll(b);\nnew ArrayList<>(s)"),
            row("q.appendleft(x)", "list.addFirst(x)"));
    }

    @Override public Map<String, String> starter() {
        return Map.of("Chain", """
            import desk.*;
            import java.util.*;

            /** Every option on one stock, with its newest prices. */
            public class Chain {

                /** New prices for quote.contract(). They replace its earlier ones. */
                public void on(OptionQuote quote) {
                }

                /** The newest quote of this contract, or null if it isn't listed. */
                public OptionQuote quote(Contract contract) {
                    return null;
                }

                /** Each expiry with at least one listed contract, once, earliest first. */
                public List<Integer> expiries() {
                    return List.of();
                }

                /** The strike closest to price, among calls and puts. The lower one if two are equally close. 0 if none. */
                public int nearestStrike(int expiry, int price) {
                    return 0;
                }

                /**
                 * Quotes for up to count strikes at or below price, and up to count strikes above it.
                 * Only this expiry and this right. Lowest strike first.
                 */
                public List<OptionQuote> around(int expiry, Right right, int price, int count) {
                    return List.of();
                }

                /** A new day. Contracts that expired before it are no longer listed. */
                public void today(int day) {
                }
            }
            """);
    }

    // ---------------------------------------------------------------- the day

    static OptionQuote q(int expiry, int strike, Right r, int bid, int ask) { return new OptionQuote(new Contract("ACME", expiry, strike, r), bid, 10, ask, 10); }

    static String name(Contract c) { return (c.right() == Right.CALL ? "C " : "P ") + c.expiry() + " " + Day.money(c.strike()); }

    static String names(List<OptionQuote> l) {
        if (l == null) return "null";
        return "[" + String.join(", ", l.stream().map(q -> q == null ? "null" : q.contract() == null ? "a quote without a contract" : name(q.contract())).toList()) + "]";
    }

    private static final OptionQuote[] FIRST = {q(9, 9500, Right.CALL, 610, 630), q(9, 10000, Right.CALL, 240, 255), q(9, 10000, Right.PUT, 235, 250), q(9, 10500, Right.CALL, 60, 70), q(30, 10000, Right.PUT, 480, 500)};

    static String example() {
        View v = new Plain();
        StringBuilder s = new StringBuilder("```example\n");
        for (OptionQuote q : FIRST) { v.on(q); s.append("on(").append(name(q.contract())).append(", bid=").append(q.bid()).append(", ask=").append(q.ask()).append(")\n"); }
        s.append("\nexpiries()\n=> ").append(v.expiries()).append("\nTwo contracts expire on day 30 or 9 more than once,\nbut each day is listed once.\n");
        s.append("\nnearestStrike(9, 10250)\n=> ").append(v.nearestStrike(9, 10250)).append("\n100.00 and 105.00 are equally close, so the lower.\n");
        s.append("\naround(9, CALL, 10000, 1)\n=> ").append(names(v.around(9, Right.CALL, 10000, 1))).append("\n100.00 is at the price, 105.00 is the next above.\n");
        v.today(10);
        s.append("\ntoday(10)\n\nexpiries()\n=> ").append(v.expiries()).append("\nDay 9 is over, so its contracts are gone.\n```");
        return s.toString().replace("Two contracts expire on day 30 or 9 more than once,\nbut each day is listed once.", "Four contracts share day 9, but it's listed once.");
    }

    @Override public void play(Day day) {
        View you = day.call(View.class, day.create("Chain")), real = new Plain();
        Day.Goal quotes = day.goal("The newest price of every contract"), find = day.goal("Finds expiries and strikes"), list = day.goal("Lists the strikes around a price"), old = day.goal("Drops expired contracts");
        Random r = day.random;
        for (OptionQuote q : FIRST) quote(day, you, real, q);
        check(day, you, real, find, list, 9, 10250, Right.CALL, 1);
        check(day, you, real, find, list, 9, 10000, Right.CALL, 1);
        newDay(day, you, real, old, 10);

        Pricing model = new Pricing(10);
        int spot = 10000;
        int[] expiries = {12, 17, 24, 45, 73};
        List<Contract> known = new ArrayList<>();
        for (int round = 0; round < 14; round++) {
            spot += r.nextInt(-180, 181);
            for (int i = 0; i < 4; i++) {
                int e = expiries[r.nextInt(expiries.length)];
                if (e < model.day) continue;
                Contract c = !known.isEmpty() && r.nextInt(3) == 0 ? known.get(r.nextInt(known.size())) : new Contract("ACME", e, 10000 + 250 * r.nextInt(-8, 9), r.nextBoolean() ? Right.CALL : Right.PUT);
                if (c.expiry() < model.day) continue;
                known.add(c);
                int p = model.price(c, spot, 24 + r.nextInt(6));
                boolean nobody = r.nextInt(9) == 0;
                quote(day, you, real, nobody ? new OptionQuote(c, 0, 0, 0, 0) : new OptionQuote(c, Math.max(0, p - 5), 1 + r.nextInt(40), p + 5, 1 + r.nextInt(40)));
            }
            int e = expiries[r.nextInt(expiries.length)], at = r.nextBoolean() ? spot : 10000 + 125 * r.nextInt(-20, 21);
            check(day, you, real, find, list, e, at, r.nextBoolean() ? Right.CALL : Right.PUT, 1 + r.nextInt(3));
            Contract c = known.get(r.nextInt(known.size()));
            ask(day, you, real, quotes, c);
            if (round % 4 == 3) { model.day += r.nextInt(2, 8); newDay(day, you, real, old, model.day); ask(day, you, real, quotes, known.get(0)); }
        }
        ask(day, you, real, quotes, new Contract("ACME", 400, 10000, Right.CALL));
        if (day.seed == 1 && day.ok()) speed(day);
    }

    private static void quote(Day day, View you, View real, OptionQuote q) {
        day.event("New prices for " + name(q.contract()));
        day.line(Tone.PLAIN, q.bid() == 0 && q.ask() == 0 ? "Nobody is buying or selling it right now" : "Buyers pay " + Day.money(q.bid()) + ", sellers want " + Day.money(q.ask()));
        day.led(Tone.PLAIN, name(q.contract()), Day.money(q.ask()));
        real.on(q);
        you.on(q);
        draw(day, (Plain) real, q.contract().expiry());
    }

    private static void draw(Day day, Plain real, int expiry) {
        TreeMap<Integer, int[]> rows = new TreeMap<>();
        real.all.forEach((c, q) -> {
            if (c.expiry() != expiry) return;
            int[] row = rows.computeIfAbsent(c.strike(), k -> new int[] {0, 0, k, 0, 0, 0, 0});
            int at = c.right() == Right.CALL ? 0 : 3;
            row[at] = q.bid();
            row[at + 1] = q.ask();
        });
        day.chain("Options that end on one day", 0, List.copyOf(rows.values()));
    }

    private static void ask(Day day, View you, View real, Day.Goal g, Contract c) {
        day.event("What does " + name(c) + " cost?");
        day.led(Tone.PLAIN, name(c), "");
        OptionQuote a = you.quote(c), b = real.quote(c);
        day.line(Tone.FACT, "You said " + say(a));
        g.expect(Objects.equals(a, b), "quote(" + name(c) + ") should be " + say(b));
    }

    private static String say(OptionQuote q) { return q == null ? "null" : "bid " + Day.money(q.bid()) + ", ask " + Day.money(q.ask()); }

    private static void check(Day day, View you, View real, Day.Goal find, Day.Goal list, int e, int price, Right right, int count) {
        day.event("A trader looks at day " + e + ", around " + Day.money(price));
        day.led(Tone.PLAIN, "DAY " + e, Day.money(price));
        int k = you.nearestStrike(e, price), k2 = real.nearestStrike(e, price);
        day.line(Tone.FACT, "Your nearest strike is " + (k == 0 ? "0" : Day.money(k)));
        find.expect(k == k2, "nearestStrike(" + e + ", " + price + ") should be " + k2 + ", not " + k);
        List<Integer> x = you.expiries(), x2 = real.expiries();
        find.expect(x2.equals(x), "expiries() should be " + x2 + ", not " + x);
        List<OptionQuote> l = you.around(e, right, price, count), l2 = real.around(e, right, price, count);
        day.line(Tone.FACT, "Your " + (right == Right.CALL ? "calls" : "puts") + ": " + names(l));
        list.expect(l2.equals(l), "around(" + e + ", " + right + ", " + price + ", " + count + ") should be " + names(l2) + (names(l2).equals(names(l)) ? " with their newest prices" : ""));
        draw(day, (Plain) real, e);
    }

    private static void newDay(Day day, View you, View real, Day.Goal old, int d) {
        day.event("Day " + d + " begins");
        day.led(Tone.PLAIN, "DAY " + d, "");
        real.today(d);
        you.today(d);
        List<Integer> x = you.expiries(), x2 = real.expiries();
        day.line(Tone.FACT, "Your expiries are " + x);
        old.expect(x2.equals(x), "After today(" + d + "), expiries() should be " + x2 + ", not " + x);
    }

    private static void speed(Day day) {
        Day.Goal fast = day.goal("around takes less than 15 µs");
        day.event("A big chain: 50 expiries with 400 strikes each");
        View you = day.call(View.class, day.create("Chain"));
        day.unwatch("Chain");
        for (int e = 1; e <= 50; e++) for (int k = 1; k <= 400; k++) for (Right r : Right.values()) you.on(q(e, k * 100, r, 10, 12));
        int n = 300;
        double t = day.nanosPerOp(n, 7, () -> () -> { for (int i = 0; i < n; i++) you.around(1 + i % 50, i % 2 == 0 ? Right.CALL : Right.PUT, 100 + i * 131 % 39000, 5); });
        day.line(Tone.FACT, String.format("One call of around took %.1f µs", t / 1000));
        fast.expect(t < 15_000, String.format("around took %.1f µs, and it must take less than 15", t / 1000));
        day.score("Time per search", t, Day.Unit.NANOS, true, 15000, 8000, 4000);
    }
}
