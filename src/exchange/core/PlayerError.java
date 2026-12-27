package exchange.core;

/** Something thrown by the player's code. Levels should let it pass through. */
public final class PlayerError extends RuntimeException {
    public PlayerError(Throwable cause) { super(cause); }
}
