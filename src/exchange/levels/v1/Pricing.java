package exchange.levels.v1;

import desk.Contract;
import desk.Greeks;
import desk.Model;
import desk.Right;

/** Black-Scholes without interest. The only place in the game with option math. */
public final class Pricing implements Model {
    /** Today. An option on its last day still has half a day left. */
    public int day;

    public Pricing(int day) { this.day = day; }

    private double years(Contract c) { return Math.max(0.5, c.expiry() - day + 0.5) / 365.0; }

    public double exact(Contract c, double spot, double vol) {
        double s = Math.max(1e-4, Math.max(vol, 0.01) / 100 * Math.sqrt(years(c))), k = c.strike();
        double d1 = Math.log(Math.max(spot, 1) / k) / s + s / 2, d2 = d1 - s;
        return c.right() == Right.CALL ? spot * cdf(d1) - k * cdf(d2) : k * cdf(-d2) - spot * cdf(-d1);
    }

    @Override public int price(Contract c, int spot, double vol) { return (int) Math.round(exact(c, spot, vol)); }

    @Override public Greeks greeks(Contract c, int spot, double vol) {
        double t = years(c), v = Math.max(vol, 0.01) / 100, s = v * Math.sqrt(t), S = spot / 100.0;
        double d1 = Math.log((double) spot / c.strike()) / s + s / 2, pdf = Math.exp(-d1 * d1 / 2) / Math.sqrt(2 * Math.PI);
        double delta = c.right() == Right.CALL ? cdf(d1) : cdf(d1) - 1;
        return new Greeks(100 * delta, 100 * pdf / (S * s), S * pdf * Math.sqrt(t), -100 * S * pdf * v / (2 * Math.sqrt(t)) / 365);
    }

    @Override public double volatility(Contract c, int spot, int price) {
        double lo = 0.1, hi = 500;
        for (int i = 0; i < 60; i++) { double m = (lo + hi) / 2; if (exact(c, spot, m) < price) lo = m; else hi = m; }
        return (lo + hi) / 2;
    }

    /** Abramowitz and Stegun 7.1.26, good to about 1e-7. */
    static double cdf(double x) {
        double z = Math.abs(x) / Math.sqrt(2), t = 1 / (1 + 0.3275911 * z);
        double e = 1 - (((((1.061405429 * t - 1.453152027) * t) + 1.421413741) * t - 0.284496736) * t + 0.254829592) * t * Math.exp(-z * z);
        return x >= 0 ? (1 + e) / 2 : (1 - e) / 2;
    }
}
