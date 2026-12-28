package exchange.levels.v4;

import desk.*;
import exchange.core.Day;
import exchange.core.Day.Tone;
import exchange.core.Level;
import exchange.levels.v1.Pricing;
import java.util.*;

public final class InVolatility extends Level {
    interface View {
        int bestPrice(int sharePrice);
        OrderAction next(int sharePrice, long millis);
        void filled(int contracts);
        int left();
        int waitingAt();
    }

    static final class Plain implements View {
        final Contract c; final Side side; final double limit; final Model m; final int minMove, max;
        int left, at;
        final List<Long> sent = new ArrayList<>();
        Plain(Contract c, Side side, int n, double limit, Model m, int minMove, int max) { this.c = c; this.side = side; left = n; this.limit = limit; this.m = m; this.minMove = minMove; this.max = max; }
        boolean fine(int p, int spot) { double v = m.volatility(c, spot, p); return side == Side.BUY ? v <= limit : v >= limit; }
        public int bestPrice(int spot) {
            int p = m.price(c, spot, limit), step = side == Side.BUY ? 1 : -1;
            while (p >= 1 && !fine(p, spot)) p -= step;
            while (p + step >= 1 && fine(p + step, spot)) p += step;
            return Math.max(p, side == Side.BUY ? 0 : 1);
        }
        int used(long t) { return (int) sent.stream().filter(x -> t - x < 1000).count(); }
        public OrderAction next(int spot, long t) {
            if (left == 0) return new OrderAction.Nothing();
            int to = bestPrice(spot), used = used(t);
            if (at == 0) {
                if (to == 0 || used >= max) return new OrderAction.Nothing();
                sent.add(t); at = to;
                return new OrderAction.Place(to, left);
            }
            if (to == at) return new OrderAction.Nothing();
            boolean bad = side == Side.BUY ? at > to : at < to;
            if (bad && (to == 0 || used >= max)) { at = 0; return new OrderAction.Cancel(); }
            if (!bad && (Math.abs(to - at) < minMove || used >= max - 1)) return new OrderAction.Nothing();
            sent.add(t); at = to;
            return new OrderAction.Change(to);
        }
        public void filled(int n) { left -= n; if (left == 0) at = 0; }
        public int left() { return left; }
        public int waitingAt() { return at; }
    }

    @Override public String id() { return "v4-1"; }
    @Override public String title() { return "Orders in volatility"; }
    @Override public String problem() { return "Our order waited at an old price. The shares dropped, and a faster firm sold us options that were suddenly too expensive."; }
    @Override public List<String> skills() { return List.of("sealed types as answers", "order of rules", "sliding window", "careful rounding"); }
    @Override public List<String> files() { return List.of("VolatilityOrder"); }
    @Override public String folder() { return "volatility"; }

    @Override public String brief() {
        return """
            Option prices jump around all day just because the shares move. So traders don't say "buy at 2.50". They say "buy as long as the volatility is 25 or less". The price that means changes with every move of the shares, and an order that's waiting in the market has to follow it. If it follows too slowly, faster firms trade against the old price, and we lose.

            But exchanges only allow a few messages a second. We have to save one for when we really need it.

            ## What to write
            Finish the class `VolatilityOrder`. It looks after one order for one contract. The program calls `next` whenever the shares move, and does what you return right away.

            ## VolatilityOrder(Contract contract, Side side, int contracts, double limit, Model model, int minMove, int maxPerSecond)
            We want to trade this many contracts, buying at a volatility of at most `limit`, or selling at a volatility of at least `limit`.

            ## int bestPrice(int sharePrice)
            The keenest whole price that still respects the limit. `model.volatility(contract, sharePrice, price)` tells you which volatility a price means, and a higher price always means a higher one.
            - BUY: the **highest** price with a volatility less than or equal to `limit`. Return 0 if not even 1 respects it.
            - SELL: the **lowest** price, at least 1, with a volatility more than or equal to `limit`.

            `model.price(contract, sharePrice, limit)` is close, but it's rounded, so it can be on the wrong side of the limit.

            ## OrderAction next(int sharePrice, long millis)
            `millis` is the time now. Let `target` be `bestPrice(sharePrice)`. A `Place` or `Change` you returned counts as **recent** while `millis` minus its time is less than 1000. Use the first rule that fits:

            1. Nothing is left to trade: `Nothing`.
            2. No order is waiting: `Place(target, left())`. But if `target` is 0, or `maxPerSecond` messages are recent, `Nothing`.
            3. The order waits at `target`: `Nothing`.
            4. The order is **in danger**: a BUY waits above `target`, or a SELL waits below it. `Change(target)`. But if `target` is 0, or `maxPerSecond` messages are recent, `Cancel`. Exchanges always accept a cancel, and it doesn't count as a message.
            5. The order is **too shy**: a BUY waits below `target`, or a SELL above it. `Change(target)`, but only if they're at least `minMove` apart and fewer than `maxPerSecond - 1` messages are recent. Otherwise `Nothing`. This saves the last message for danger.

            ## void filled(int contracts)
            This many contracts of the waiting order traded. When nothing is left, no order is waiting any more.

            ## int left()
            Contracts still to trade.

            ## int waitingAt()
            The price of the waiting order, or 0 if there is none.

            ## Example
            The day opens with the same calls. We buy 20 `C100` with a limit of 25. `minMove` is 3 and `maxPerSecond` is 3.

            %s

            ## You can rely on
            - `millis` never goes backwards.
            - `filled` is only called while an order is waiting, and never for more than is left.
            - `maxPerSecond` is at least 2.
            """.formatted(example());
    }

    @Override public List<String> hints() {
        return List.of(
            "Write `bestPrice` first and test it alone. Start at `model.price(...)`. It's at most one cent away from the right answer, so a step in one direction or the other fixes it.",
            "For a BUY: `while (price > 0 && volatility(price) > limit) price--;` makes it respect the limit. Is `price + 1` maybe fine too? Check that as well.",
            "The five rules go in order, each with its own `return`. Once a rule has returned, the ones below can rely on it. So rule 5 needs no test for danger.",
            "\"In danger\" is the only place where BUY and SELL differ in `next`: `boolean danger = side == Side.BUY ? waiting > target : waiting < target;`.",
            "Recent messages are the sliding window from `RiskGate`: an `ArrayDeque<Long>` of times, with old ones dropped from the front. Remember to add the time for `Place` and `Change`, but not for `Cancel`.",
            "Write a private method `move(int price, long millis)` that remembers the time and the new price. Both `Place` and `Change` need it, and then it can't be forgotten in one of them.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("return Change(price)", "return new OrderAction.Change(price);"),
            row("while p > 0 and vol(p) > limit:\n    p -= 1", "while (p > 0 && vol(p) > limit) p--;"),
            row("bad = at > to if buy else at < to", "boolean bad = buy ? at > to : at < to;"),
            row("while q and now - q[0] >= 1000:\n    q.popleft()", "while (!q.isEmpty() && now - q.peekFirst() >= 1000) q.pollFirst();"));
    }

    @Override public Map<String, String> starter() {
        return Map.of("VolatilityOrder", """
            import desk.*;
            import java.util.*;

            /** Keeps one waiting order at the right price while the shares move. */
            public class VolatilityOrder {

                /**
                 * limit: the highest volatility we buy at, or the lowest we sell at.
                 * minMove: improving the price by less than this many cents isn't worth a message.
                 * maxPerSecond: the most Place and Change messages in any 1,000 ms.
                 */
                public VolatilityOrder(Contract contract, Side side, int contracts, double limit, Model model, int minMove, int maxPerSecond) {
                }

                /** The highest price to buy at, or the lowest to sell at, that respects the limit. */
                public int bestPrice(int sharePrice) {
                    return 0;
                }

                /** The shares moved. What should happen to our order? */
                public OrderAction next(int sharePrice, long millis) {
                    return new OrderAction.Nothing();
                }

                /** This many contracts of the waiting order traded. */
                public void filled(int contracts) {
                }

                /** Contracts still to trade. */
                public int left() {
                    return 0;
                }

                /** The price of the waiting order, or 0 if there is none. */
                public int waitingAt() {
                    return 0;
                }
            }
            """);
    }

    private static final Contract C = new Contract("ACME", 30, 10000, Right.CALL);
    private record Tick(int spot, long t, String why) {}
    private static final List<Tick> FIRST = List.of(new Tick(10000, 0, "No order is waiting yet."), new Tick(10003, 100, "Only a little too low. Not worth a message."), new Tick(10020, 200, "Now it is, and only 1 message is recent."),
        new Tick(10060, 300, "2 are recent. The last one is for danger."), new Tick(9990, 400, "We'd pay too much, so we use it."), new Tick(9960, 500, "Danger again, and no message is left."), new Tick(9960, 900, "Still 3 recent messages."), new Tick(9960, 1000, "The one from 0 ms isn't recent any more."));

    static String say(OrderAction a) {
        return switch (a) {
            case null -> "null";
            case OrderAction.Nothing n -> "Nothing";
            case OrderAction.Cancel c -> "Cancel";
            case OrderAction.Place p -> "Place(price=" + p.price() + ", contracts=" + p.contracts() + ")";
            case OrderAction.Change c -> "Change(price=" + c.price() + ")";
        };
    }

    static String example() {
        Plain p = new Plain(C, Side.BUY, 20, 25, new Pricing(1), 3, 3);
        StringBuilder s = new StringBuilder("```example\n");
        for (Tick t : FIRST) s.append("next(").append(t.spot).append(", ").append(t.t).append(")\n=> ").append(say(p.next(t.spot, t.t))).append("\n").append("The target is ").append(p.bestPrice(t.spot)).append(". ").append(t.why).append("\n\n");
        return s.toString().stripTrailing() + "\n```";
    }

    @Override public List<exchange.core.Cases.Case> cases() { return VolatilityOrderTests.all(); }

    @Override public void play(Day day) {
        Day.Goal price = day.goal("Prices that respect the limit"), act = day.goal("The right action every time"), count = day.goal("Keeps count");
        Random r = day.random;
        Pricing m = new Pricing(1);
        Plain real = new Plain(C, Side.BUY, 20, 25, m, 3, 3);
        View you = day.call(View.class, day.create("VolatilityOrder", C, Side.BUY, 20, 25.0, m, 3, 3));
        day.chart("Buying a call at 25 or less", Day.Unit.MONEY, "Limit", "Our order");
        for (Tick t : FIRST) if (!tick(day, you, real, t.spot, t.t, price, act, count)) return;
        for (int round = 0; round < 3; round++) {
            if (round > 0) {
                Contract c = new Contract("ACME", 9 + r.nextInt(40), 10000 + 250 * r.nextInt(-6, 7), r.nextBoolean() ? Right.CALL : Right.PUT);
                Side side = round == 1 ? Side.SELL : r.nextBoolean() ? Side.BUY : Side.SELL;
                double limit = 18 + r.nextInt(30) / 2.0;
                int n = 10 + r.nextInt(40), move = 2 + r.nextInt(4), max = 2 + r.nextInt(3);
                day.chart((side == Side.BUY ? "Buying" : "Selling") + " at volatility " + limit, Day.Unit.MONEY, "Limit", "Our order");
                day.event("New order: " + side + " " + n + " " + (c.right() == Right.CALL ? "C " : "P ") + c.expiry() + " " + Day.money(c.strike()));
                day.line(Tone.PLAIN, "Volatility " + limit + (side == Side.BUY ? " or less" : " or more") + ", minMove " + move + ", " + max + " messages a second");
                real = new Plain(c, side, n, limit, m, move, max);
                you = day.call(View.class, day.create("VolatilityOrder", c, side, n, limit, m, move, max));
            }
            int spot = 10000;
            long t = 2000;
            for (int i = 0; i < 26; i++) {
                spot += r.nextInt(-45, 46);
                t += r.nextInt(5) == 0 ? 1000 : r.nextInt(350);
                if (!tick(day, you, real, spot, t, price, act, count)) return;
                if (real.at > 0 && r.nextInt(6) == 0) {
                    int n = i > 22 ? real.left : 1 + r.nextInt(Math.min(6, real.left));
                    day.event(n + " contracts trade at " + Day.money(real.at));
                    day.led(Tone.DEAL, "FILL " + n, Day.money(real.at));
                    real.filled(n);
                    you.filled(n);
                    if (!same(you, real, count)) return;
                }
            }
        }
    }

    private static boolean tick(Day day, View you, Plain real, int spot, long t, Day.Goal price, Day.Goal act, Day.Goal count) {
        day.event("ACME costs " + Day.money(spot) + " at " + t + " ms");
        int a = you.bestPrice(spot), b = real.bestPrice(spot);
        if (!price.expect(a == b, "bestPrice(" + spot + ") should be " + b + ", not " + a)) return false;
        int before = real.at, used = real.used(t);
        OrderAction y = real.next(spot, t), x = you.next(spot, t);
        day.line(Tone.PLAIN, "The limit means " + Day.money(b) + (before == 0 ? ", and no order is waiting. " : ", and our order waits at " + Day.money(before) + ". ") + used + " recent messages");
        day.line(Tone.FACT, "You returned " + say(x));
        day.led(y instanceof OrderAction.Cancel ? Tone.BAD : Tone.PLAIN, say(y).replaceAll("\\(.*", "").toUpperCase(), real.at == 0 ? "" : Day.money(real.at));
        day.point("Limit", b);
        if (real.at > 0) day.point("Our order", real.at);
        return act.expect(y.equals(x), "next(" + spot + ", " + t + ") should return " + say(y)) && same(you, real, count);
    }

    private static boolean same(View you, Plain real, Day.Goal g) {
        return g.expect(you.left() == real.left, "left() should be " + real.left + ", not " + you.left()) & g.expect(you.waitingAt() == real.at, "waitingAt() should be " + real.at + ", not " + you.waitingAt());
    }
}
