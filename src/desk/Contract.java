package desk;

/**
 * One kind of option. Owning one contract gives you the right, but not the duty, to trade
 * 100 shares at a fixed price. Two contracts with the same four values are equal, so this works as a map key.
 */
public record Contract(
        String stock,  // whose shares it's about, such as "ACME"
        int expiry,    // the last day it exists, as a day number. Day 30 comes after day 9
        int strike,    // the fixed price for each share, in cents
        Right right    // Right.CALL to buy the shares, Right.PUT to sell them
) {
    /** How it looks when you print it. */
    @Override public String toString() {
        return stock + (right == Right.CALL ? " C " : " P ") + expiry + " " + String.format("%.2f", strike / 100.0);
    }
}
