package desk;

/** A completed trade between one BUY order and one SELL order. */
public record Trade(
        long buyId,   // the id of the BUY order
        long sellId,  // the id of the SELL order
        int price,    // cents paid for each share
        int shares    // how many shares changed hands
) {}
