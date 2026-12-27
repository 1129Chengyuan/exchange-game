package desk;

/**
 * The game's option calculator. All the math is in here, so you never have to write it.
 * volatility is in points: 24.5 means the shares are expected to move about 24.5% in a year.
 */
public interface Model {
    /** What one share's worth of this contract should cost, in cents. */
    int price(Contract contract, int sharePrice, double volatility);

    /** The Greeks of one contract you own. */
    Greeks greeks(Contract contract, int sharePrice, double volatility);

    /** The other way round: the volatility that makes the contract cost this many cents. */
    double volatility(Contract contract, int sharePrice, int price);
}
