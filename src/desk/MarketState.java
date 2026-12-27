package desk;

/** What a strategy can see at the start of one minute. */
public record MarketState(
        int minute,       // this minute, counting from 0
        int minutes,      // how many minutes the whole order has
        int done,         // shares bought so far
        int target,       // shares the client wants in total
        int bid,          // the highest price a waiting buyer will pay, in cents
        int ask,          // the lowest price a waiting seller will take, in cents. You buy at this price
        int askShares,    // shares for sale in this minute
        int marketVolume  // shares everyone else traded in the minute that just ended
) {
    /** Shares still to buy. */
    public int left() { return target - done; }

    /** Minutes left, counting this one. It's 1 in the last minute. */
    public int minutesLeft() { return minutes - minute; }
}
