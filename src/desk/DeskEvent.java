package desk;

/** Something worth writing down. A log of these is all that survives when the program dies. */
public sealed interface DeskEvent {
    /** We said yes to this request. */
    record Requested(OptionPackage wanted) implements DeskEvent {}

    /** We're sending this option order, for the request with this number. The first request is 0. */
    record Sent(int request, OptionOrder order) implements DeskEvent {}

    /** We heard this about an option order. */
    record Heard(OptionReport report) implements DeskEvent {}

    /** We're sending this order for shares. */
    record Hedged(Order order) implements DeskEvent {}

    /** We heard this about an order for shares. */
    record HedgeHeard(Report report) implements DeskEvent {}

    /** Someone pressed the red button. */
    record Stopped() implements DeskEvent {}

    /** Options expired on this day, with the shares at this price. */
    record Expired(int day, int close) implements DeskEvent {}
}
