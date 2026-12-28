import desk.*;

/**
 * Spreads whatever is left evenly over the minutes that are left. Asks for whole multiples of lot,
 * except for a smaller last piece. As a record, it gets the field and the constructor for lot by itself.
 */
public record Steady(int lot) implements Strategy {

    /** Without a lot size, any number of shares is fine. */
    public Steady() {
        this(1);
    }

    @Override
    public int next(MarketState now) {
        int lots = divideUp(now.left(), now.minutesLeft() * lot);
        return Math.min(lots * lot, now.left());
    }

    /** a / b, rounded up instead of down. */
    private static int divideUp(int a, int b) {
        return (a + b - 1) / b;
    }
}
