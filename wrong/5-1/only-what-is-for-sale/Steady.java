import desk.*;

/** Spreads whatever is left evenly over the minutes that are left. */
public class Steady implements Strategy {

    private final int lot;

    /** Without a lot size, any number of shares is fine. */
    public Steady() {
        this(1);
    }

    /** Asks for whole multiples of lot, except for a smaller last piece. */
    public Steady(int lot) {
        this.lot = lot;
    }

    @Override
    public int next(MarketState now) {
        int lots = divideUp(now.left(), now.minutesLeft() * lot);
        return Math.min(Math.min(lots * lot, now.left()), now.askShares());
    }

    /** a / b, rounded up instead of down. */
    private static int divideUp(int a, int b) {
        return (a + b - 1) / b;
    }
}
