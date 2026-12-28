package exchange.levels.v1;

import static exchange.levels.v1.Holdings.*;

import desk.*;
import exchange.core.Day;
import exchange.core.Day.Tone;
import exchange.core.Level;
import java.util.*;

public final class ExpiryDay extends Level {
    @Override public String id() { return "v1-4"; }
    @Override public String title() { return "Expiry day"; }
    @Override public String problem() { return "On Friday evening some options turn into thousands of shares and the rest into nothing, and the book still shows options."; }
    @Override public List<String> skills() { return List.of("changing a map while reading it", "extending your own class", "signed amounts"); }
    @Override public List<String> files() { return List.of("OptionBook"); }
    @Override public String folder() { return "volatility"; }

    @Override public String brief() {
        return """
            When the market closes on an option's expiry day, the option is settled. If using it is worth something, it's used, and shares change hands at the strike. If not, it disappears. The owner of a call uses it when the shares closed **above** the strike: buying at 100.00 is good when they cost 104.00. The owner of a put uses it when they closed **below** the strike.

            If we're short, someone else owns the option, and we must do our side of the deal whether we like it or not.

            ## What to write
            Three new methods in `OptionBook`, and a change to `profit()`. Everything from the last level must keep working.

            ## void sharePrice(String stock, int price)
            The newest price of one share of this stock, in cents.

            ## int shares(String stock)
            How many shares of the stock we own because of settled options. Below 0 if we gave shares we didn't have, and 0 if there were none.

            ## List<Delivery> expire(String stock, int day, int close)
            The market closed on `day`, and one share of `stock` costs `close`. That's now its newest share price too. Settle every contract we hold with this `stock` and an `expiry()` less than or equal to `day`:

            1. Work out what it's **worth** for each share. For a CALL that's `close - strike`, for a PUT `strike - close`, and never less than 0.
            2. The position becomes 0. For `realized()` and the average price, treat it as closed with a trade at the price `worth`. That's not a real trade, so it doesn't change `cash()`.
            3. If `worth` is 0, that's all. A close exactly at the strike is worth 0.
            4. If `worth` is more than 0, we trade 100 shares for each contract, at the strike:

            | We hold | We do |
            |---|---|
            | long CALL | BUY shares |
            | short CALL | SELL shares |
            | long PUT | SELL shares |
            | short PUT | BUY shares |

            Buying takes shares × strike out of `cash()`, and selling puts it in. `shares(stock)` changes too.

            Return one `Delivery` for each contract that ended in a share trade, in the same order as `held()`. Return an empty list if there are none.

            ## long profit()
            As before, plus shares × newest share price for every stock.

            ## Example
            The day opens with the same calls. All four contracts are ACME with expiry 9.

            %s

            ## You can rely on
            - `sharePrice` or `expire` is called for a stock before you need its share price.
            - After a contract expired, nobody trades or marks it again.
            - `expire` may be called for a stock where nothing expires, or a second time for the same day.
            """.formatted(example());
    }

    @Override public List<String> hints() {
        return List.of(
            "`held()` already gives you the right contracts in the right order. Go over that list and skip those with another stock or a later expiry.",
            "`held()` returns a new list, so you can change your map while you go over it. If you go over the map itself and remove entries, Java throws a `ConcurrentModificationException`.",
            "Your `trade` method does two jobs: it moves cash, and it changes the position, average, and realized profit. Settling needs only the second job. Move that part into a private method that both can call.",
            "The four rows of the table are one question. A long call and a short put both end in buying, so `boolean buy = (contract.right() == Right.CALL) == (position > 0);`. Read the position before you set it to 0.",
            "Keep shares and share prices in two `Map<String, Integer>`. `shares.merge(stock, change, Integer::sum)` adds to what's there. Work out the cash with `(long) contracts * 100 * strike`.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("for c in list(book):\n    del book[c]", "for (Contract c : held()) {  // a new list\n    book.remove(c);\n}"),
            row("shares[s] = shares.get(s, 0) + n", "shares.merge(s, n, Integer::sum);"),
            row("max(0, a - b)", "Math.max(0, a - b)"),
            row("(a == b) == (c > 0)", "(a == b) == (c > 0)  // the same in Java"));
    }

    @Override public Map<String, List<Add>> adds() {
        return Map.of("OptionBook", List.of(
            new Add("sharePrice", """
                    /** The newest price of one share of this stock, in cents. */
                    public void sharePrice(String stock, int price) {
                    }
                """),
            new Add("shares", """
                    /** Shares we own from settled options. Below 0 if we gave shares we didn't have. */
                    public int shares(String stock) {
                        return 0;
                    }
                """),
            new Add("expire", """
                    /**
                     * The market closed on this day at this share price. Settles what we hold in this stock with an
                     * expiry on or before the day. Returns the share trades it caused, in the order of held().
                     */
                    public List<Delivery> expire(String stock, int day, int close) {
                        return List.of();
                    }
                """)));
    }

    private static Contract c(String s, int e, int k, Right r) { return new Contract(s, e, k, r); }
    record Open(Contract c, Side side, int price, int n) {}
    private static final List<Open> FIRST = List.of(
        new Open(c("ACME", 9, 10000, Right.CALL), Side.BUY, 200, 2), new Open(c("ACME", 9, 10000, Right.PUT), Side.SELL, 180, 1),
        new Open(c("ACME", 9, 10300, Right.CALL), Side.SELL, 90, 3), new Open(c("ACME", 9, 10500, Right.PUT), Side.SELL, 400, 1));

    static String say(List<Delivery> l) {
        return l == null ? "null" : "[" + String.join(", ", l.stream().map(d -> d == null ? "null" : side(d.side()) + " " + d.shares() + " at " + d.price()).toList()) + "]";
    }

    static String example() {
        Plain p = new Plain();
        StringBuilder s = new StringBuilder("```example\n");
        for (Open o : FIRST) { p.trade(o.c, o.side, o.price, o.n); s.append("trade(").append(o.c.right()).append(' ').append(o.c.strike()).append(", ").append(o.side).append(", ").append(o.price).append(", ").append(o.n).append(")\n"); }
        s.append("\nexpire(\"ACME\", 9, 10300)\n=> ").append(say(p.expire("ACME", 9, 10300)).replace(", ", ",\n    "))
            .append("\nThe long call buys. The put at 100.00 and the call\nat 103.00 are worth 0. The short put at 105.00 buys.\n");
        return s.append("\nshares(\"ACME\")\n=> ").append(p.shares("ACME")).append("\n\ncash()\n=> ").append(p.cash()).append("\n\nrealized()\n=> ").append(cents(p.realized())).append("\n\nprofit()\n=> ").append(p.profit()).append("\nWe paid for the shares, but we still own them.\n```").toString();
    }

    @Override public List<exchange.core.Cases.Case> cases() { return BookTests.expiring(); }

    @Override public void play(Day day) {
        Expiring you = day.call(Expiring.class, day.create("OptionBook"));
        Plain real = new Plain();
        Day.Goal owns = day.goal("Position and average price"), money = day.goal("Cash"), profit = day.goal("Profit"), settle = day.goal("Settles every option that ends");
        Day.Goal[] g = {owns, money, profit};
        day.chart("Profit", Day.Unit.MONEY, "Profit");
        for (Open o : FIRST) WhatWeOwn.trade(day, you, real, o.c, o.side, o.price, o.n, g);
        expire(day, you, real, "ACME", 9, 10300, settle, g);
        expire(day, you, real, "ACME", 9, 10300, settle, g);

        Random r = day.random;
        Pricing model = new Pricing(10);
        String[] stocks = {"ACME", "ZETA"};
        int[] spot = {10300, 5000};
        for (int week = 0; week < 5; week++) {
            int friday = 16 + 7 * week;
            for (int i = 0; i < 8; i++) {
                int s = r.nextInt(2);
                Contract c = c(stocks[s], friday + 7 * r.nextInt(3), Math.round(spot[s] / 250f) * 250 + 250 * r.nextInt(-2, 3), r.nextBoolean() ? Right.CALL : Right.PUT);
                WhatWeOwn.trade(day, you, real, c, r.nextBoolean() ? Side.BUY : Side.SELL, model.price(c, spot[s], 25), 1 + r.nextInt(8), g);
            }
            for (int s = 0; s < 2; s++) {
                spot[s] += r.nextInt(-400, 401);
                if (r.nextInt(3) == 0) spot[s] = Math.round(spot[s] / 250f) * 250; // exactly at a strike
                String stock = stocks[s];
                int price = spot[s];
                day.event(stock + " shares cost " + Day.money(price));
                real.sharePrice(stock, price);
                you.sharePrice(stock, price);
                profit.expect(you.profit() == real.profit(), "profit() should be " + real.profit() + ", not " + you.profit());
                // Skipping a Friday means that two expiries settle together.
                if (week != 2 || s == 1) expire(day, you, real, stock, friday, price, settle, g);
            }
            model.day = friday + 1;
        }
    }

    private static void expire(Day day, Expiring you, Plain real, String stock, int d, int close, Day.Goal settle, Day.Goal[] g) {
        day.event("Day " + d + " ends with " + stock + " at " + Day.money(close));
        day.led(Tone.DEAL, "EXPIRY " + stock, Day.money(close));
        List<Contract> had = real.held().stream().filter(c -> c.stock().equals(stock) && c.expiry() <= d).toList();
        day.line(Tone.PLAIN, had.isEmpty() ? "None of our options end today" : had.size() + " of our contracts end: " + names(had));
        List<Delivery> a = real.expire(stock, d, close), b = you.expire(stock, d, close);
        day.line(Tone.FACT, "You returned " + say(b));
        settle.expect(a.equals(b), "expire should return " + say(a));
        settle.expect(you.shares(stock) == real.shares(stock), "shares(" + stock + ") should be " + real.shares(stock) + ", not " + you.shares(stock));
        for (Contract c : had) settle.expect(you.position(c) == 0, name(c) + " has expired, so its position should be 0, not " + you.position(c));
        compare(day, you, real, had.isEmpty() ? FIRST.getFirst().c : had.getFirst(), g[0], g[1], g[2]);
    }
}
