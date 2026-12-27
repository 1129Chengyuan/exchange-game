package desk;

/** All the shares waiting at one price, added up over everyone who waits there. */
public record PriceLevel(
        int price,  // in cents
        int shares  // how many shares wait at this price
) {}
