package exchange.levels.v3;

import desk.*;
import exchange.core.Day;
import exchange.core.Day.Tone;
import exchange.core.Level;
import exchange.levels.v1.Pricing;
import java.util.*;

public final class StayingNeutral extends Level {
    interface View {
        Order hedge(double optionDelta, int bid, int ask);
        void on(Report report);
        int shares();
        int onTheWay();
    }

    static final class Plain implements View {
        final String stock; final int band, lot, max;
        long id;
        int shares;
        final Map<Long, int[]> open = new HashMap<>(); // sign, shares left, 1 while it can still be cancelled
        final Set<Long> seen = new HashSet<>(), gone = new HashSet<>();
        Plain(String stock, int band, int lot, int max, long first) { this.stock = stock; this.band = band; this.lot = lot; this.max = max; id = first; }
        public int shares() { return shares; }
        public int onTheWay() { return open.entrySet().stream().filter(e -> !gone.contains(e.getKey())).mapToInt(e -> e.getValue()[0] * e.getValue()[1]).sum(); }
        public Order hedge(double d, int bid, int ask) {
            double all = d + shares + onTheWay();
            if (Math.abs(all) <= band) return null;
            Side s = all > 0 ? Side.SELL : Side.BUY;
            int price = s == Side.BUY ? ask : bid, n = Math.min(max, (int) (Math.abs(all) / lot) * lot);
            if (price == 0 || n == 0) return null;
            open.put(id, new int[] {s == Side.BUY ? 1 : -1, n});
            return new Order(id++, "Desk", stock, s, price, n);
        }
        public void on(Report r) {
            if (r instanceof Report.Fill f) {
                if (!seen.add(f.fillId())) return;
                int[] o = open.get(f.orderId());
                shares += o[0] * f.shares();
                o[1] -= f.shares();
            } else if (!(r instanceof Report.Accepted)) gone.add(r.orderId());
        }
    }

    @Override public String id() { return "v3-2"; }
    @Override public String title() { return "Staying neutral"; }
    @Override public String problem() { return "The hedger sent the same order five times while it waited for an answer, and now we're short 4,000 shares."; }
    @Override public List<String> skills() { return List.of("state for orders on their way", "Set.add", "records in maps", "rounding with care"); }
    @Override public List<String> files() { return List.of("Hedger"); }
    @Override public String folder() { return "volatility"; }

    @Override public String brief() {
        return """
            We trade options because we have an opinion about volatility, not about whether ACME goes up or down. If our options have a delta of 500, they act like 500 shares. Selling 500 shares cancels that out, and we're **neutral**. This is called hedging. But delta changes with every move of the market, so it never ends.

            ## What to write
            Finish the class `Hedger`, one for each stock. The program calls `hedge` whenever the market moves, sends the order you return, and passes the answers to `on`. Answers take time, and `hedge` is called again before they arrive.

            ## Hedger(String stock, int band, int lot, int maxShares, long firstId)
            Your first order has the id `firstId`, the next one `firstId + 1`, and so on.

            ## Order hedge(double optionDelta, int bid, int ask)
            `optionDelta` is the delta of our options alone. Your class keeps track of the shares.

            1. Add up `optionDelta`, `shares()`, and `onTheWay()`. This is our delta once everything on its way has traded.
            2. If it's between `-band` and `band`, including both, return `null`. Hedging every tiny move would only cost money.
            3. Otherwise trade towards 0: SELL if it's above 0, BUY if it's below. The number of shares is the distance to 0, rounded **down** to a multiple of `lot`, but at most `maxShares`. If that's 0, return `null`.
            4. The price is `ask` for a BUY and `bid` for a SELL. If it's 0, nobody is there, so return `null`.

            The order's trader is `"Desk"`, and its stock is the hedger's.

            ## void on(Report report)
            Uses the same `Report` messages as in the main game.
            - `Accepted`: nothing changes.
            - `Fill`: these shares traded. **The same fill can arrive twice**, with the same `fillId()`. Count it once.
            - `Cancelled` and `Rejected`: what hasn't traded of that order isn't on its way any more. A fill that happened just before a cancel can still arrive after it, and it counts.

            ## int shares()
            The shares we own from all fills, below 0 if we sold more than we bought.

            ## int onTheWay()
            Shares that were ordered and haven't traded, for all orders that aren't cancelled or rejected. Shares to buy count above 0 and shares to sell below 0.

            ## Example
            The day opens with the same calls, on `new Hedger("ACME", 200, 100, 1000, 1)`.

            %s

            ## You can rely on
            - Reports are only about orders you returned.
            - An order never gets more fills than it has shares.
            - `maxShares` is a multiple of `lot`.
            """.formatted(example());
    }

    @Override public List<String> hints() {
        return List.of(
            "There are two numbers to keep apart: shares that traded, and shares that are still on their way. An order moves shares from the second to the first, fill by fill. A cancel only takes from the second.",
            "For each order, remember whether it buys or sells and how many shares are left. You can add up `onTheWay` from those, or keep a running number.",
            "`Set.add` returns `false` if the value was already there. So `if (!fills.add(f.fillId())) return;` handles repeats in one line.",
            "A fill after a cancel changes `shares`, but its order must not change `onTheWay` any more: that part was already taken away. If you remove the order on a cancel, you no longer know whether it was a BUY or a SELL. Keep the side somewhere else, or set the shares left to 0 instead.",
            "With \"shares left\" set to 0 on a cancel, a late fill does `left = Math.max(0, left - f.shares())`, which stays 0.",
            "To round down to a multiple: `(int) (distance / lot) * lot`. The cast cuts off the fraction, so it has to happen before you multiply again. `(int) (distance / lot * lot)` doesn't round to lots at all.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("if x in seen: return\nseen.add(x)", "if (!seen.add(x)) return;"),
            row("n = int(d // lot) * lot", "int n = (int) (d / lot) * lot;"),
            row("-band <= d <= band", "Math.abs(d) <= band"),
            row("sign = 1 if side == BUY else -1", "int sign = side == Side.BUY ? 1 : -1;"));
    }

    @Override public Map<String, String> starter() {
        return Map.of("Hedger", """
            import desk.*;
            import java.util.*;

            /** Trades shares of one stock so that our options don't care where its price goes. */
            public class Hedger {

                /**
                 * band: how far from 0 our delta may be before we trade.
                 * lot: orders are for a multiple of this many shares.
                 * maxShares: the most shares in one order.
                 */
                public Hedger(String stock, int band, int lot, int maxShares, long firstId) {
                }

                /** The market moved. Returns the order to send, or null if there's nothing to do. */
                public Order hedge(double optionDelta, int bid, int ask) {
                    return null;
                }

                /** News about one of your orders. The same fill can arrive twice, and a fill can come after a cancel. */
                public void on(Report report) {
                }

                /** Shares we own from fills. Below 0 if we sold more than we bought. */
                public int shares() {
                    return 0;
                }

                /** Shares ordered but not traded yet: above 0 to buy, below 0 to sell. */
                public int onTheWay() {
                    return 0;
                }
            }
            """);
    }

    static String say(Order o) { return o == null ? "null" : o.side() + " " + o.shares() + " at " + o.price() + " (id " + o.id() + ")"; }

    private record Call(double delta, Report report, String why) {}
    private static final List<Call> FIRST = List.of(
        new Call(650.4, null, "650 is outside the band. Round down to 600."),
        new Call(780.0, null, "780 - 600 on their way leaves 180, inside the band."),
        new Call(0, new Report.Fill(1, 51, 9990, 400), "400 traded, 200 are still on their way."),
        new Call(0, new Report.Cancelled(1), "The other 200 won't come."),
        new Call(780.0, null, "780 - 400 leaves 380."),
        new Call(0, new Report.Fill(1, 52, 9990, 100), "It happened before the cancel, so it counts."),
        new Call(0, new Report.Fill(1, 52, 9990, 100), "The same fill again, so nothing changes."));

    private static String say(Report r) {
        return switch (r) {
            case Report.Fill f -> "Fill(order " + f.orderId() + ", fill " + f.fillId() + ", shares " + f.shares() + ")";
            case Report.Cancelled c -> "Cancelled(order " + c.orderId() + ")";
            case Report.Rejected c -> "Rejected(order " + c.orderId() + ")";
            case Report.Accepted c -> "Accepted(order " + c.orderId() + ")";
        };
    }

    static String example() {
        Plain p = new Plain("ACME", 200, 100, 1000, 1);
        StringBuilder s = new StringBuilder("```example\n");
        for (Call c : FIRST) {
            if (c.report == null) s.append("hedge(").append(c.delta).append(", 9990, 10000)\n=> ").append(say(p.hedge(c.delta, 9990, 10000))).append("\n");
            else { p.on(c.report); s.append("on(").append(say(c.report)).append(")\n=> shares ").append(p.shares()).append(", on the way ").append(p.onTheWay()).append("\n"); }
            s.append(c.why).append("\n\n");
        }
        return s.toString().stripTrailing() + "\n```";
    }

    @Override public List<exchange.core.Cases.Case> cases() { return HedgerTests.all(); }

    @Override public void play(Day day) {
        Day.Goal order = day.goal("Sends the right hedges"), count = day.goal("Keeps count of its shares");
        Plain real = new Plain("ACME", 200, 100, 1000, 1);
        View you = day.call(View.class, day.create("Hedger", "ACME", 200, 100, 1000, 1L));
        day.chart("Delta", Day.Unit.SHARES, "Options", "With hedges");
        for (Call c : FIRST) if (!(c.report == null ? hedge(day, you, real, c.delta, 9990, 10000, order, count) : on(day, you, real, c.report, count))) return;

        Random r = day.random;
        Pricing m = new Pricing(1);
        Contract call = new Contract("ACME", 12, 10000, Right.CALL), put = new Contract("ACME", 12, 10000, Right.PUT);
        int spot = 10000, fill = 100;
        double vol = 25;
        List<Report> later = new ArrayList<>();
        for (int i = 0; i < 40; i++) {
            spot += r.nextInt(-90, 91);
            if (i == 20) spot -= 500;
            double d = m.greeks(call, spot, vol).plus(m.greeks(put, spot, vol)).delta() * 40;
            d = Math.round(d * 10) / 10.0;
            boolean nobody = r.nextInt(12) == 0;
            long before = real.id;
            if (!hedge(day, you, real, d, nobody ? 0 : spot - 5, nobody ? 0 : spot + 5, order, count)) return;
            if (real.id > before) { // decide this order's fate now, and deliver it later
                int n = real.open.get(before)[1], a = r.nextInt(3) == 0 ? n : 100 * r.nextInt(n / 100 + 1);
                List<Report> mine = new ArrayList<>();
                if (r.nextInt(10) == 0) mine.add(new Report.Rejected(before, "Too busy"));
                else {
                    mine.add(new Report.Accepted(before));
                    if (a > 0) mine.add(new Report.Fill(before, ++fill, spot, a));
                    if (a < n) { if (r.nextBoolean()) mine.add(new Report.Fill(before, ++fill, spot, n - a)); else mine.add(mine.size() - (a > 0 && r.nextBoolean() ? 1 : 0), new Report.Cancelled(before)); }
                    if (r.nextInt(4) == 0) mine.add(mine.get(r.nextInt(mine.size())));
                }
                later.addAll(mine);
            }
            for (int k = r.nextInt(4); k > 0 && !later.isEmpty(); k--) if (!on(day, you, real, later.removeFirst(), count)) return;
        }
        while (!later.isEmpty()) if (!on(day, you, real, later.removeFirst(), count)) return;
    }

    private static boolean hedge(Day day, View you, Plain real, double d, int bid, int ask, Day.Goal order, Day.Goal count) {
        day.event(bid == 0 ? "Nobody is trading ACME right now" : "ACME moves to " + Day.money((bid + ask) / 2));
        day.line(Tone.PLAIN, "Our options have a delta of " + d);
        day.point("Options", d);
        day.point("With hedges", d + real.shares());
        Order a = real.hedge(d, bid, ask), b = you.hedge(d, bid, ask);
        day.line(Tone.FACT, "You returned " + say(b));
        day.led(a == null ? Tone.PLAIN : a.side() == Side.BUY ? Tone.BUY : Tone.SELL, a == null ? "NO HEDGE" : a.side() + " " + a.shares(), a == null ? "" : Day.money(a.price()));
        return order.expect(Objects.equals(a, b), "hedge(" + d + ", " + bid + ", " + ask + ") should return " + say(a) + (b != null && a != null && say(a).equals(say(b)) ? " from \"Desk\" for ACME" : "")) & counts(you, real, count);
    }

    private static boolean on(Day day, View you, Plain real, Report r, Day.Goal count) {
        day.event(switch (r) {
            case Report.Fill f -> (real.seen.contains(f.fillId()) ? "Again: order " : "Order ") + f.orderId() + " traded " + f.shares() + " (fill " + f.fillId() + ")";
            case Report.Cancelled c -> "The rest of order " + c.orderId() + " is cancelled";
            case Report.Rejected c -> "Order " + c.orderId() + " was rejected";
            case Report.Accepted c -> "Order " + c.orderId() + " arrived";
        });
        real.on(r);
        you.on(r);
        day.line(Tone.FACT, "You have " + you.shares() + " shares and " + you.onTheWay() + " on the way");
        return counts(you, real, count);
    }

    private static boolean counts(View you, Plain real, Day.Goal g) {
        int a = you.shares(), b = you.onTheWay();
        return g.expect(a == real.shares(), "shares() should be " + real.shares() + ", not " + a) & g.expect(b == real.onTheWay(), "onTheWay() should be " + real.onTheWay() + ", not " + b);
    }
}
