package desk;

/** One part of a package of options. */
public record Leg(
        Contract contract,
        Side side,  // what we do with it: Side.BUY or Side.SELL
        int ratio   // how many of these contracts go into one package, at least 1
) {
    /** How it looks when you print it. */
    @Override public String toString() {
        return side + " " + ratio + " " + contract;
    }
}
