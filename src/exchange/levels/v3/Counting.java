package exchange.levels.v3;

import desk.*;
import exchange.levels.v1.Pricing;

/** The calculator the player gets, which counts how often it's used. A count doesn't depend on how busy the computer is. */
public final class Counting implements Model {
    public final Pricing real;
    public long calls;

    public Counting(int day) { real = new Pricing(day); }

    @Override public int price(Contract c, int spot, double vol) { calls++; return real.price(c, spot, vol); }
    @Override public Greeks greeks(Contract c, int spot, double vol) { calls++; return real.greeks(c, spot, vol); }
    @Override public double volatility(Contract c, int spot, int price) { calls++; return real.volatility(c, spot, price); }
}
