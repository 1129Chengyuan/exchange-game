package desk;

/**
 * A message from an exchange about one of your orders. It's always one of the four
 * records below, and a switch can tell them apart. All four have orderId().
 */
public sealed interface Report {
    /** The id of the order this is about, the same as order.id(). */
    long orderId();

    /** The exchange has your order. It's waiting there and can trade. */
    record Accepted(long orderId) implements Report {}

    /** Some or all of your order's shares traded. One order can get many fills. */
    record Fill(
            long orderId,
            long fillId,  // this fill's own number. No two different fills share one
            int price,    // cents paid for each share
            int shares    // how many shares traded in this fill, not in total
    ) implements Report {}

    /** The rest of the order is gone. Shares that already traded stay traded. */
    record Cancelled(long orderId) implements Report {}

    /** The exchange refused the order, so none of it trades. */
    record Rejected(
            long orderId,
            String reason // in words, such as "Market is paused"
    ) implements Report {}
}
