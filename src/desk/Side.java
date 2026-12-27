package desk;

/** Which way an order goes. Compare with ==, as in order.side() == Side.BUY */
public enum Side {
    BUY, SELL;

    /** SELL for BUY, and BUY for SELL. */
    public Side other() { return this == BUY ? SELL : BUY; }
}
