package desk;

/**
 * One order from one trader.
 * Read a value by calling it like a method: order.price(), order.side(), order.id().
 */
public record Order(
        long id,        // its number. No two orders share one
        String trader,  // who sent it, such as "Mara"
        String stock,   // what they want to trade, such as "ACME"
        Side side,      // Side.BUY or Side.SELL
        int price,      // in cents: the most a BUY pays, or the least a SELL accepts
        int shares      // how many shares they want to trade
) {
    /** Records can't change, so this makes a copy with new shares. */
    public Order withShares(int shares) {
        return new Order(id, trader, stock, side, price, shares);
    }
}
