package desk;

/** The best prices for one contract right now. Prices are in cents for one share, and a contract covers 100. */
public record OptionQuote(
        Contract contract,
        int bid,      // the most a buyer pays. 0 if nobody is buying
        int bidSize,  // how many contracts they want
        int ask,      // the least a seller accepts. 0 if nobody is selling
        int askSize   // how many contracts they have
) {
    /** How it looks when you print it. */
    @Override public String toString() {
        return contract + ": " + bidSize + " wanted at " + bid + ", " + askSize + " for sale at " + ask;
    }
}
