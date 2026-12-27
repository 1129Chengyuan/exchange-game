package desk;

/**
 * Decides when to buy. An interface is a promise: a class that says "implements Strategy" must have
 * this method, and then the game can run it without knowing which class it is.
 */
public interface Strategy {
    /** Called once at the start of every minute. Returns how many shares to buy in it. */
    int next(MarketState now);
}
