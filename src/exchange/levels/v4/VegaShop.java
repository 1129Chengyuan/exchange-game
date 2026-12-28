package exchange.levels.v4;

import desk.*;
import exchange.core.Day;
import exchange.core.PlayerError;
import exchange.levels.v3.EasyModel;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;

/**
 * A VegaBuyer together with the quotes it looks at, because its tests have to change them. Script makes two of these:
 * one with the player's class, and one with the trusted answers of the level. Both hear the same calls.
 */
public final class VegaShop {
    static final Contract FIRST = new Contract("ACME", 30, 10000, Right.CALL), SECOND = new Contract("ACME", 30, 10500, Right.CALL), LATER = new Contract("ACME", 58, 10000, Right.CALL);

    /** An ask of 240 means 24 points. At 20 points, one contract has a vega of 10, or 20 if it ends on day 58. */
    static final Model MODEL = new EasyModel() {
        @Override public double volatility(Contract c, int spot, int price) { return price / 10.0; }
        @Override public Greeks greeks(Contract c, int spot, double vol) { return new Greeks(50, 2, (c.expiry() == 58 ? 1 : 0.5) * vol * spot / 10000, -5); }
    };

    private final Map<Contract, OptionQuote> quotes = new HashMap<>();
    private final BuyingVega.View buyer;

    VegaShop(boolean player, double target, double perExpiry) {
        List<Contract> allowed = List.of(FIRST, SECOND, LATER);
        Quotes q = quotes::get;
        buyer = player ? player(() -> { Day day = Day.forTests(); return day.call(BuyingVega.View.class, day.create("VegaBuyer", MODEL, q, allowed, target, 26.0, perExpiry, 1L)); })
            : new BuyingVega.Plain(MODEL, q, allowed, target, 26, perExpiry, 1);
    }

    void quote(OptionQuote q) { quotes.put(q.contract(), q); }
    void unlist(Contract c) { quotes.remove(c); }
    List<OptionOrder> next(int sharePrice) { return player(() -> buyer.next(sharePrice)); }
    void on(OptionReport r) { player(() -> { buyer.on(r); return null; }); }
    int owned(Contract c) { return player(() -> buyer.owned(c)); }
    double vega(int sharePrice) { return player(() -> buyer.vega(sharePrice)); }

    /** Script wraps what the player's code throws, so it has to come out of here as it was. */
    private static <T> T player(Supplier<T> call) {
        try { return call.get(); } catch (PlayerError e) { throw VegaShop.<RuntimeException>as(e.getCause()); }
    }

    @SuppressWarnings("unchecked") private static <E extends Throwable> E as(Throwable t) throws E { throw (E) t; }
}
