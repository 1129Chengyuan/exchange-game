package desk;

import java.util.List;

/** An exchange's whole order book at one moment. */
public record Snapshot(
        long seq,               // it includes every update up to and including this one
        List<PriceLevel> bids,  // waiting buyers, highest price first. Can be empty
        List<PriceLevel> asks   // waiting sellers, lowest price first. Can be empty
) {}
