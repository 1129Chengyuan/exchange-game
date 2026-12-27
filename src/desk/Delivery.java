package desk;

/** Shares that changed hands because an option was used on its last day. */
public record Delivery(
        String stock,
        Side side,   // what we did: Side.BUY if we got shares, Side.SELL if we gave them
        int price,   // the strike, in cents for each share
        int shares   // always above 0, and 100 for each contract
) {}
