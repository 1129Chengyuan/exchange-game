package exchange.levels.v1;

import static exchange.levels.v1.Holdings.*;

import desk.*;
import exchange.core.Day;
import exchange.core.Day.Tone;
import exchange.core.Level;
import java.util.*;

public final class WhatWeOwn extends Level {
    @Override public String id() { return "v1-3"; }
    @Override public String title() { return "What we own"; }
    @Override public String problem() { return "The fund sells options it doesn't have, buys them back, and nobody can say whether that made money."; }
    @Override public List<String> skills() { return List.of("class design", "small private classes", "long and double", "Comparator"); }
    @Override public List<String> files() { return List.of("OptionBook"); }
    @Override public String folder() { return "volatility"; }

    @Override public String brief() {
        return """
            With options, selling something you don't own is normal. If we sell 3 contracts we don't have, our position is -3, and we're **short**. We got money now, and we owe someone the option. Buying 3 back brings us to 0. If we own them, we're **long**.

            ## What to write
            Finish the class `OptionBook`. The program creates one and tells it about every trade the fund makes. It has to know what we own and how much we've made.

            Prices are in cents for one share, and **one contract covers 100 shares**. So buying 2 contracts at a price of 250 costs 2 × 250 × 100 = 50,000 cents. All amounts of money you return are in cents.

            ## void trade(Contract contract, Side side, int price, int contracts)
            We bought or sold this many contracts at `price`. A BUY adds `contracts` to our position in it, and a SELL subtracts them. This price is also the contract's newest price, as if `mark` was called.

            ## void mark(Contract contract, int price)
            The contract's newest price in the market. Nothing was traded. It may be a contract we never traded.

            ## int position(Contract contract)
            How many we own, below 0 if we're short, and 0 for a contract we never traded.

            ## double averagePrice(Contract contract)
            The average price of the contracts in the position we have now. It changes like this:
            1. A trade that **opens or grows** the position, long or short, is averaged in, weighted by contracts.
            2. A trade that **shrinks** the position doesn't change the average.
            3. A trade that **crosses 0** closes the whole old position first. What's left is a new position, and its average is this trade's `price`.
            4. At position 0, the average is 0.

            ## long cash()
            All the money that came in from selling, minus all the money that went out for buying.

            ## double realized()
            The profit from contracts that were closed. Each closed contract that we had bought made (`price` - average) × 100. Each closed contract that we had sold made (average - `price`) × 100. `price` is the closing trade's price, and the average is the one before that trade.

            ## long profit()
            What we'd have if we closed everything at the newest prices: `cash()`, plus position × newest price × 100 for every contract. A short position makes this smaller.

            ## List<Contract> held()
            Every contract with a position that isn't 0. Sort by stock, then expiry, then strike, each from low to high, with the call before the put.

            ## Example
            The day opens with the same calls. `C9` is the ACME call with expiry 9 and strike 100.00.

            %s

            ## You can rely on
            - `price` is 0 or more and `contracts` is at least 1.
            - Amounts can be larger than an `int` holds.
            - Doubles only have to be right to a hundredth of a cent.
            """.formatted(example());
    }

    @Override public List<String> hints() {
        return List.of(
            "For each contract you need to remember three things: the position, the average, and the newest price. Three maps work, but one map to a small class of your own is easier to keep right: `private static class Holding { int position; double average; int mark; }`.",
            "`cash` never depends on the position, so do it first and forget about it. Turn the side into a signed number once: `int change = side == Side.BUY ? contracts : -contracts;`. Then cash goes down by `(long) change * price * 100`.",
            "There are only two cases to think about: the trade goes the same way as the position (or the position is 0), or it goes against it. `(long) position * change >= 0` tells you which.",
            "Going the same way: the new average is the old total plus the new total, divided by all contracts. Going against: `int closed = Math.min(Math.abs(position), contracts)`. Those make `(price - average) * 100 * closed`, with the sign flipped if we were short.",
            "After closing, look at the new position. If it's 0, the average is 0. If its sign is different from the old one, the average is `price`. Otherwise the average stays.",
            "For `held`, chain the comparator: `Comparator.comparing(Contract::stock).thenComparingInt(Contract::expiry).thenComparingInt(Contract::strike).thenComparing(Contract::right)`. Enums sort in the order they're written, so CALL is first.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("@dataclass\nclass Holding:\n    position: int = 0", "private static class Holding {\n    int position;\n}"),
            row("h = book.setdefault(c, Holding())", "Holding h = book.computeIfAbsent(c, k -> new Holding());"),
            row("sign = 1 if x > 0 else -1", "int sign = Integer.signum(x);  // 0 for 0"),
            row("sorted(cs, key=lambda c: (c.stock, c.expiry))", "cs.sort(Comparator.comparing(Contract::stock)\n    .thenComparingInt(Contract::expiry));"),
            row("a * b * 100  # never overflows", "(long) a * b * 100  // an int would overflow"));
    }

    @Override public Map<String, String> starter() {
        return Map.of("OptionBook", """
            import desk.*;
            import java.util.*;

            /** What the fund owns and owes, and how much it has made. Money is in cents. */
            public class OptionBook {

                /** We bought or sold this many contracts. price is for one share, and a contract covers 100. */
                public void trade(Contract contract, Side side, int price, int contracts) {
                }

                /** The contract's newest price. Nothing was traded. */
                public void mark(Contract contract, int price) {
                }

                /** How many we own. Below 0 if we're short, 0 if we never traded it. */
                public int position(Contract contract) {
                    return 0;
                }

                /** The average price of the position we have now. 0 if there is none. */
                public double averagePrice(Contract contract) {
                    return 0;
                }

                /** Money that came in minus money that went out, in cents. */
                public long cash() {
                    return 0;
                }

                /** Profit from contracts that were closed, in cents. */
                public double realized() {
                    return 0;
                }

                /** cash() plus what everything we own is worth at the newest prices, in cents. */
                public long profit() {
                    return 0;
                }

                /** Contracts with a position, by stock, expiry, strike, then call before put. */
                public List<Contract> held() {
                    return List.of();
                }
            }
            """);
    }

    private static final Contract C9 = new Contract("ACME", 9, 10000, Right.CALL);
    record Step(Side side, int price, int n, String why) {}
    private static final List<Step> FIRST = List.of(
        new Step(Side.BUY, 200, 2, "Two contracts for 200 each."),
        new Step(Side.BUY, 260, 1, "The position grows, so the average moves: (2 × 200 + 1 × 260) / 3."),
        new Step(Side.SELL, 250, 1, "It shrinks, so the average stays. One contract made (250 - 220) × 100."),
        new Step(Side.SELL, 240, 5, "This closes the 2 we have. The other 3 open a short position at 240."));

    static String example() {
        Plain p = new Plain();
        StringBuilder s = new StringBuilder("```example\n");
        for (Step x : FIRST) {
            p.trade(C9, x.side, x.price, x.n);
            s.append("trade(C9, ").append(x.side).append(", ").append(x.price).append(", ").append(x.n).append(")\n=> position ").append(p.position(C9)).append(", average ").append(cents(p.averagePrice(C9)))
                .append("\n   cash ").append(p.cash()).append(", realized ").append(cents(p.realized())).append("\n").append(x.why).append("\n\n");
        }
        p.mark(C9, 210);
        return s.append("mark(C9, 210)\n\nprofit()\n=> ").append(p.profit()).append("\nCash, minus 3 × 210 × 100 to buy the short ones back.\n```").toString();
    }

    @Override public List<exchange.core.Cases.Case> cases() { return BookTests.trading(); }

    @Override public void play(Day day) {
        Trading you = day.call(Trading.class, day.create("OptionBook"));
        Plain real = new Plain();
        Day.Goal owns = day.goal("Position and average price"), money = day.goal("Cash"), profit = day.goal("Profit");
        day.chart("Profit", Day.Unit.MONEY, "Profit");
        day.event("The book is empty");
        compare(day, you, real, C9, owns, money, profit);
        for (Step x : FIRST) trade(day, you, real, C9, x.side, x.price, x.n, owns, money, profit);
        mark(day, you, real, C9, 210, owns, money, profit);
        Random r = day.random;
        Pricing model = new Pricing(1);
        int[] spot = {10000, 5000};
        String[] stocks = {"ACME", "ZETA"};
        List<Contract> all = new ArrayList<>(List.of(C9));
        for (int i = 0; i < 7; i++) { int s = r.nextInt(2); all.add(new Contract(stocks[s], 9 + 7 * r.nextInt(4), spot[s] + 250 * r.nextInt(-3, 4), r.nextBoolean() ? Right.CALL : Right.PUT)); }
        for (int i = 0; i < 55; i++) {
            Contract c = all.get(r.nextInt(all.size()));
            int s = c.stock().equals("ACME") ? 0 : 1;
            spot[s] += r.nextInt(-60, 61);
            int price = model.price(c, spot[s], 22 + r.nextInt(12)), have = real.position(c);
            if (r.nextInt(4) == 0) { mark(day, you, real, c, price, owns, money, profit); continue; }
            // Often close exactly, or go through 0.
            int n = have != 0 && r.nextInt(3) == 0 ? Math.abs(have) + r.nextInt(2) * (1 + r.nextInt(6)) : 1 + r.nextInt(12);
            Side side = have != 0 && n >= Math.abs(have) ? have > 0 ? Side.SELL : Side.BUY : r.nextBoolean() ? Side.BUY : Side.SELL;
            trade(day, you, real, c, side, price, n, owns, money, profit);
        }
        // Too much money for an int.
        trade(day, you, real, C9, Side.SELL, 900, 30_000, owns, money, profit);
        mark(day, you, real, C9, 1100, owns, money, profit);
        trade(day, you, real, C9, Side.BUY, 1000, 30_000, owns, money, profit);
    }

    static void trade(Day day, Trading you, Plain real, Contract c, Side side, int price, int n, Day.Goal... g) {
        day.event("We " + (side == Side.BUY ? "buy " : "sell ") + n + " " + name(c) + " at " + Day.money(price));
        day.led(side == Side.BUY ? Tone.BUY : Tone.SELL, side(side) + " " + n, Day.money(price));
        real.trade(c, side, price, n);
        you.trade(c, side, price, n);
        compare(day, you, real, c, g[0], g[1], g[2]);
    }

    static void mark(Day day, Trading you, Plain real, Contract c, int price, Day.Goal... g) {
        day.event(name(c) + " now costs " + Day.money(price));
        real.mark(c, price);
        you.mark(c, price);
        compare(day, you, real, c, g[0], g[1], g[2]);
    }
}
