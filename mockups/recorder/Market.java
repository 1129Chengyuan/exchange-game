/** What the recorder needs from an exchange. It knows nothing else about your code. */
public interface Market {
    void buy(Order order);
    Trade sell(Order order);
    /** Which thread should handle this order. Always 0 means one thread. */
    default int worker(Order order) { return 0; }
}
