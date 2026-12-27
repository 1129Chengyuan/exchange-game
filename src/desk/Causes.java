package desk;

/** Where a profit came from. All in dollars, and below 0 for a loss. */
public record Causes(
        double delta,   // share prices moved
        double gamma,   // delta itself changed while they moved
        double vega,    // volatility changed
        double theta,   // time passed
        double trades,  // we traded at better or worse prices than at the end of the day
        double rest     // what's left over and can't be explained
) {
    public static final Causes ZERO = new Causes(0, 0, 0, 0, 0, 0);

    /** Both added together, as a new Causes. */
    public Causes plus(Causes o) {
        return new Causes(delta + o.delta, gamma + o.gamma, vega + o.vega, theta + o.theta, trades + o.trades, rest + o.rest);
    }

    /** The whole profit. */
    public double total() { return delta + gamma + vega + theta + trades + rest; }
}
