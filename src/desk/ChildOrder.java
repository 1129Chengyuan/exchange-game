package desk;

/** One of the smaller orders a big order is split into, and where to send it. */
public record ChildOrder(
        String venue,  // the exchange to send it to, such as "NORTH"
        Order order    // the order itself
) {}
