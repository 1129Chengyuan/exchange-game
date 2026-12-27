package desk;

/** Where an order is in its life. */
public enum OrderState {
    SENT,           // you sent it, and the exchange hasn't answered
    ACCEPTED,       // the exchange has it, and nothing has traded
    PARTLY_FILLED,  // some of its shares have traded
    FILLED,         // all of its shares have traded
    CANCELLED,      // stopped before all of it traded
    REJECTED;       // the exchange refused it

    /** True for FILLED, CANCELLED and REJECTED. Nothing changes the state after that. */
    public boolean done() {
        return this == FILLED || this == CANCELLED || this == REJECTED;
    }
}
