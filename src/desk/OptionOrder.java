package desk;

/** An order for one contract. The exchange trades what it can right away and cancels the rest. */
public record OptionOrder(
        long id,
        Contract contract,
        Side side,
        int price,      // the most we pay, or the least we accept, in cents for one share
        int contracts   // how many, at least 1
) {
    /** How it looks when you print it. */
    @Override public String toString() {
        return side + " " + contracts + " " + contract + " at " + price + " (id " + id + ")";
    }
}
