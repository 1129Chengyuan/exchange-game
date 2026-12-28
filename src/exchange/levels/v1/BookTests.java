package exchange.levels.v1;

import static desk.Right.*;
import static desk.Side.*;
import static exchange.core.Script.call;

import desk.Contract;
import desk.Right;
import desk.Side;
import exchange.core.Cases.Case;
import exchange.core.Script;
import exchange.core.Script.Call;
import java.util.ArrayList;
import java.util.List;

/** The small tests for each method of OptionBook, for v1-3 and v1-4. */
final class BookTests {
    private BookTests() {}

    private static final Contract C = c("ACME", 9, 10000, CALL), P = c("ACME", 9, 10000, PUT), C30 = c("ACME", 30, 10000, CALL), Z = c("ZETA", 9, 5000, CALL);

    private static Contract c(String stock, int expiry, int strike, Right right) { return new Contract(stock, expiry, strike, right); }
    private static Call trade(Contract c, Side side, int price, int contracts) { return call("trade", c, side, price, contracts); }
    private static Call mark(Contract c, int price) { return call("mark", c, price); }
    private static Call position(Contract c) { return call("position", c); }
    private static Call average(Contract c) { return call("averagePrice", c); }
    private static Call cash() { return call("cash"); }
    private static Call realized() { return call("realized"); }
    private static Call profit() { return call("profit"); }
    private static Call held() { return call("held"); }
    private static Call sharePrice(String stock, int price) { return call("sharePrice", stock, price); }
    private static Call shares(String stock) { return call("shares", stock); }
    private static Call expire(String stock, int day, int close) { return call("expire", stock, day, close); }

    // The averages have at most two decimals and the profits none: a day accepts anything within a hundredth of a cent.
    static List<Case> trading() {
        Script book = Script.of("OptionBook");
        return List.of(
            book.test("position", "Never traded", position(C)),
            book.test("position", "Buying adds up", trade(C, BUY, 200, 2), trade(C, BUY, 210, 3), position(C)),
            book.test("position", "Selling what we don't have", trade(C, SELL, 200, 3), position(C)),
            book.test("position", "From long through 0 to short", trade(C, BUY, 200, 2), trade(C, SELL, 200, 2), position(C), trade(C, SELL, 200, 3), position(C)),
            book.test("position", "Each contract has its own", trade(C, BUY, 200, 2), trade(P, SELL, 200, 1), position(C), position(P)),
            book.test("position", "A new price isn't a trade", trade(C, BUY, 200, 2), mark(C, 250), mark(P, 150), position(C), position(P)),
            book.test("averagePrice", "Never traded", average(C)),
            book.test("averagePrice", "Bigger trades count for more", trade(C, BUY, 200, 2), trade(C, BUY, 260, 1), average(C)),
            book.test("averagePrice", "A growing short position", trade(C, SELL, 300, 1), trade(C, SELL, 200, 3), average(C)),
            book.test("averagePrice", "It keeps the fraction", trade(C, BUY, 200, 1), trade(C, BUY, 201, 1), average(C)),
            book.test("averagePrice", "Shrinking doesn't change it", trade(C, BUY, 200, 3), trade(C, SELL, 260, 1), average(C)),
            book.test("averagePrice", "0 when all is closed", trade(C, BUY, 200, 3), trade(C, SELL, 260, 3), average(C)),
            book.test("averagePrice", "Crossing 0 starts a new position", trade(C, BUY, 200, 2), trade(C, SELL, 240, 5), average(C), trade(C, BUY, 210, 4), average(C)),
            book.test("averagePrice", "A new price isn't a trade", trade(C, BUY, 200, 2), mark(C, 250), average(C)),
            book.test("cash", "Nothing has traded", cash()),
            book.test("cash", "Buying costs money", trade(C, BUY, 250, 2), cash()),
            book.test("cash", "Selling brings money", trade(C, SELL, 250, 2), cash()),
            book.test("cash", "All contracts together", trade(C, BUY, 200, 1), trade(P, SELL, 300, 1), cash()),
            book.test("cash", "A new price moves no money", trade(C, BUY, 200, 1), mark(C, 250), cash()),
            book.test("cash", "Numbers too big for an int", trade(C, SELL, 1000, 30_000), cash()),
            book.test("realized", "Nothing is closed yet", trade(C, BUY, 200, 2), mark(C, 250), realized()),
            book.test("realized", "Bought, then sold for more", trade(C, BUY, 200, 1), trade(C, SELL, 250, 1), realized()),
            book.test("realized", "Sold first, then bought back for less", trade(C, SELL, 250, 1), trade(C, BUY, 200, 1), realized()),
            book.test("realized", "Only the closed ones count", trade(C, BUY, 200, 3), trade(C, SELL, 250, 1), realized()),
            book.test("realized", "It uses the average price", trade(C, BUY, 200, 1), trade(C, BUY, 220, 1), trade(C, SELL, 250, 1), realized()),
            book.test("realized", "Crossing 0 closes only the old position", trade(C, BUY, 200, 2), trade(C, SELL, 250, 5), realized()),
            book.test("realized", "Profits and losses add up", trade(C, BUY, 200, 1), trade(C, SELL, 250, 1), trade(P, BUY, 300, 1), trade(P, SELL, 280, 1), realized()),
            book.test("profit", "Nothing has traded", profit()),
            book.test("profit", "Right after a trade", trade(C, BUY, 200, 2), profit()),
            book.test("profit", "What we own rises", trade(C, BUY, 200, 2), mark(C, 250), profit()),
            book.test("profit", "We're short and it rises", trade(C, SELL, 200, 2), mark(C, 250), profit()),
            book.test("profit", "A trade also sets the newest price", trade(C, BUY, 200, 1), mark(C, 230), trade(C, BUY, 210, 1), profit()),
            book.test("profit", "Several contracts", trade(C, BUY, 200, 1), trade(P, SELL, 300, 1), mark(C, 250), mark(P, 310), profit()),
            book.test("profit", "All closed, so new prices don't matter", trade(C, BUY, 200, 1), trade(C, SELL, 250, 1), mark(C, 900), profit()),
            book.test("profit", "Numbers too big for an int", trade(C, BUY, 1000, 30_000), mark(C, 2000), profit()),
            book.test("held", "Nothing has traded", held()),
            book.test("held", "Long and short both count", trade(C, BUY, 200, 1), trade(C30, SELL, 300, 1), held()),
            book.test("held", "Closed, or never traded", trade(C, BUY, 200, 1), trade(C, SELL, 200, 1), mark(P, 150), held()),
            book.test("held", "The lowest strike first", trade(c("ACME", 9, 10500, CALL), BUY, 70, 1), trade(c("ACME", 9, 9500, CALL), BUY, 600, 1), trade(C, BUY, 200, 1), held()),
            book.test("held", "The call before the put", trade(P, BUY, 200, 1), trade(C, BUY, 200, 1), held()),
            book.test("held", "Expiry comes before strike", trade(c("ACME", 30, 9500, CALL), BUY, 700, 1), trade(P, BUY, 200, 1), held()),
            book.test("held", "Stock comes first", trade(Z, BUY, 200, 1), trade(C30, BUY, 300, 1), held()));
    }

    static List<Case> expiring() {
        Script book = Script.of("OptionBook");
        Contract c95 = c("ACME", 9, 9500, CALL), p105 = c("ACME", 9, 10500, PUT);
        List<Case> all = new ArrayList<>(trading());
        all.addAll(List.of(
            book.test("expire", "We hold nothing", expire("ACME", 9, 10300)),
            book.test("expire", "A call we own, above the strike", trade(C, BUY, 200, 2), expire("ACME", 9, 10300)),
            book.test("expire", "A call we sold, above the strike", trade(C, SELL, 200, 2), expire("ACME", 9, 10300)),
            book.test("expire", "A put we own, below the strike", trade(P, BUY, 200, 1), expire("ACME", 9, 9800)),
            book.test("expire", "A put we sold, below the strike", trade(P, SELL, 200, 1), expire("ACME", 9, 9800)),
            book.test("expire", "On the wrong side of the strike", trade(C, BUY, 200, 1), expire("ACME", 9, 9800), held()),
            book.test("expire", "Exactly at the strike", trade(C, BUY, 200, 1), trade(P, SELL, 200, 1), expire("ACME", 9, 10000), held()),
            book.test("expire", "Several, in the order of held", trade(p105, BUY, 400, 1), trade(C, SELL, 200, 1), trade(c95, BUY, 600, 1), expire("ACME", 9, 10300)),
            book.test("expire", "Later expiries stay", trade(C, BUY, 200, 1), trade(C30, BUY, 300, 1), expire("ACME", 9, 10300), held()),
            book.test("expire", "Earlier expiries are settled too", trade(C, BUY, 200, 1), expire("ACME", 16, 10300), held()),
            book.test("expire", "Other stocks stay", trade(C, BUY, 200, 1), trade(Z, BUY, 200, 1), expire("ZETA", 9, 5100), held()),
            book.test("expire", "A second time for the same day", trade(C, BUY, 200, 1), expire("ACME", 9, 10300), expire("ACME", 9, 10300)),
            book.test("shares", "None yet", trade(C, BUY, 200, 1), shares("ACME")),
            book.test("shares", "We bought some", trade(C, BUY, 200, 2), expire("ACME", 9, 10300), shares("ACME")),
            book.test("shares", "We gave shares we didn't have", trade(C, SELL, 200, 2), expire("ACME", 9, 10300), shares("ACME")),
            book.test("shares", "Bought and sold", trade(c95, BUY, 600, 3), trade(C, SELL, 200, 1), expire("ACME", 9, 10300), shares("ACME")),
            book.test("shares", "An option worth nothing gives none", trade(C, BUY, 200, 1), expire("ACME", 9, 9800), shares("ACME")),
            book.test("shares", "Each stock has its own", trade(C, BUY, 200, 1), trade(Z, SELL, 200, 1), expire("ACME", 9, 10300), expire("ZETA", 9, 5100), shares("ACME"), shares("ZETA")),
            book.test("position", "0 after it expired", trade(C, SELL, 200, 2), expire("ACME", 9, 10300), position(C)),
            book.test("averagePrice", "0 after it expired", trade(C, BUY, 200, 2), expire("ACME", 9, 10300), average(C)),
            book.test("cash", "Settling pays only for the shares", trade(C, BUY, 200, 1), cash(), expire("ACME", 9, 10300), cash()),
            book.test("cash", "Settling can bring money", trade(C, SELL, 200, 1), cash(), expire("ACME", 9, 10300), cash()),
            book.test("cash", "Expired worth nothing", trade(C, BUY, 200, 1), expire("ACME", 9, 9800), cash()),
            book.test("cash", "Shares cost too much for an int", trade(C, BUY, 200, 3000), expire("ACME", 9, 10300), cash()),
            book.test("realized", "Closed at what it's worth", trade(C, BUY, 200, 1), expire("ACME", 9, 10300), realized()),
            book.test("realized", "We sold it, and it's worth something", trade(C, SELL, 200, 1), expire("ACME", 9, 10300), realized()),
            book.test("realized", "We sold it, and it's worth nothing", trade(C, SELL, 200, 1), expire("ACME", 9, 9800), realized()),
            book.test("profit", "Shares count at the closing price", trade(C, BUY, 200, 1), expire("ACME", 9, 10300), profit()),
            book.test("profit", "Then the share price moves", trade(C, BUY, 200, 1), expire("ACME", 9, 10300), sharePrice("ACME", 10500), profit()),
            book.test("profit", "We owe shares and they rise", trade(C, SELL, 200, 1), expire("ACME", 9, 10300), sharePrice("ACME", 10500), profit()),
            book.test("profit", "Shares of two stocks", trade(C, BUY, 200, 1), trade(Z, BUY, 200, 1), expire("ACME", 9, 10300), expire("ZETA", 9, 5100), profit()),
            book.test("profit", "Options and shares together", trade(C, BUY, 200, 1), trade(C30, BUY, 300, 1), expire("ACME", 9, 10300), mark(C30, 350), profit())));
        return all;
    }
}
