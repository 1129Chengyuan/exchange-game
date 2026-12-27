package desk;

/** Part of an order, to be sent to one exchange. */
public record Slice(
        String venue,  // the exchange's name, the same as book.venue()
        int price,     // the price that exchange lists, in cents, without its fee
        int shares     // how many shares to trade there, at least 1
) {}
