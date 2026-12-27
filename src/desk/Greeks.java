package desk;

/**
 * How much money one contract gains or loses when the market changes. The game works these out for you.
 * They have Greek names, so traders call them "the Greeks".
 */
public record Greeks(
        double delta,  // acts like owning this many shares. Below 0 means it gains when the shares fall
        double gamma,  // how much delta changes when the share price rises by 1.00
        double vega,   // dollars gained when volatility rises by one point
        double theta   // dollars gained by one day passing. Usually below 0 for options you own
) {
    public static final Greeks ZERO = new Greeks(0, 0, 0, 0);

    /** Both added together, as a new Greeks. */
    public Greeks plus(Greeks o) {
        return new Greeks(delta + o.delta, gamma + o.gamma, vega + o.vega, theta + o.theta);
    }

    /** Each value times n, as a new Greeks. Use a number below 0 for contracts you sold. */
    public Greeks times(double n) {
        return new Greeks(delta * n, gamma * n, vega * n, theta * n);
    }
}
