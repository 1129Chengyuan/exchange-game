package desk;

/** What to do with an order that waits at an exchange. It's always one of these four. */
public sealed interface OrderAction {
    /** Leave everything as it is. */
    record Nothing() implements OrderAction {}

    /** Put a new order in the market. */
    record Place(int price, int contracts) implements OrderAction {}

    /** Move the waiting order to a new price. */
    record Change(int price) implements OrderAction {}

    /** Take the waiting order out of the market. */
    record Cancel() implements OrderAction {}
}
