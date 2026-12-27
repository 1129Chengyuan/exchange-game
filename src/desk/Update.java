package desk;

/** One change to an exchange's order book, the list of everyone waiting there. */
public record Update(
        long seq,   // the exchange numbers its updates 1, 2, 3, ... with no gaps
        Side side,  // Side.BUY: waiting buyers changed. Side.SELL: waiting sellers changed
        int price,  // in cents
        int shares  // how many shares wait at this price now. 0 means none are left
) {}
