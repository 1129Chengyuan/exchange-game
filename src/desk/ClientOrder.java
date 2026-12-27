package desk;

/** What a client wants bought, and by when. */
public record ClientOrder(
        String stock,        // what to buy, such as "ACME"
        int shares,          // how many shares to buy in total
        int limit,           // in cents: never send an order with a higher price than this
        int minutes,         // how long you have. Minutes are numbered 0 to minutes - 1
        int[] typicalVolume  // shares the whole market usually trades in each of those minutes
) {}
