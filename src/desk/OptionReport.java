package desk;

/** A message from the exchange about one of your option orders. */
public sealed interface OptionReport {
    long orderId();

    /** Some contracts traded. An order can get several of these, or none. */
    record Fill(
            long orderId,
            int price,      // cents for one share
            int contracts   // how many traded in this fill, not in total
    ) implements OptionReport {}

    /** Always the last message about an order that was accepted. Nothing more will trade. */
    record Done(long orderId) implements OptionReport {}

    /** The exchange didn't take the order at all. It's the only message about that order. */
    record Refused(long orderId, String reason) implements OptionReport {}
}
