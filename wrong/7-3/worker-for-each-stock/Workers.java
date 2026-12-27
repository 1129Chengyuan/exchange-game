import desk.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Several workers. Orders for one stock stay in sequence, and different stocks run at the same time. */
public class Workers {

    private final Map<String, Pipeline> pipelines = new HashMap<>();

    /** Starts count worker threads, at least 1. They pass each order to handler.accept. */
    private final Consumer<Order> handler;

    public Workers(int count, Consumer<Order> handler) {
        this.handler = handler;
    }

    /** A new order. Returns at once. Only one thread ever calls this. */
    public void submit(Order order) {
        pipelines.computeIfAbsent(order.stock(), s -> new Pipeline(handler)).submit(order);
    }

    /** No more orders are coming. Returns when every order is handled and all workers have ended. */
    public void close() {
        pipelines.values().forEach(Pipeline::close);
    }
}
