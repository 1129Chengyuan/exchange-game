package desk;

/** Something bad that could happen, to see what it would cost us. */
public record Scenario(
        String name,            // such as "Crash"
        double sharesPercent,   // how far every share price moves, in percent. -20 means it falls by a fifth
        double volatilityPoints // how much every volatility rises, in points. Below 0 means it falls
) {
    /** How it looks when you print it. */
    @Override public String toString() {
        return name;
    }
}
