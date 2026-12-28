package exchange.levels.v3;

import desk.*;
import exchange.core.Script.Call;

/**
 * A calculator for the small tests, with numbers that can be checked by hand: an option costs 10 cents for each point of
 * volatility, plus what its owner would gain by using it now. The Greeks are always the same.
 */
public class EasyModel implements Model {
    static int gain(Contract c, int spot) { return Math.max(0, c.right() == Right.CALL ? spot - c.strike() : c.strike() - spot); }

    @Override public int price(Contract c, int spot, double vol) { return gain(c, spot) + (int) Math.round(10 * vol); }
    @Override public Greeks greeks(Contract c, int spot, double vol) { return new Greeks(c.right() == Right.CALL ? 50 : -50, 2, 10, -5); }
    @Override public double volatility(Contract c, int spot, int price) { return (price - gain(c, spot)) / 10.0; }

    /** The same call with a remark behind it, for what the player couldn't know otherwise. */
    public static Call note(String remark, Call c) { return new Call(c.method(), c.text() + "  // " + remark, c.args()); }

    /** 50 instead of 50.0. */
    public static String plain(double x) { return x == Math.rint(x) ? "" + (long) x : "" + x; }
    public static String plain(Greeks g) { return "delta " + plain(g.delta()) + ", gamma " + plain(g.gamma()) + ", vega " + plain(g.vega()) + ", theta " + plain(g.theta()); }
}
