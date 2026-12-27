package desk;

/** Where to look up prices. The answers change whenever the market does, so ask again each time. */
public interface Quotes {
    /** The newest quote of this contract, or null if it isn't listed. */
    OptionQuote quote(Contract contract);
}
