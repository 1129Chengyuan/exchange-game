import desk.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Several workers. Orders for one stock stay in sequence, and different stocks run at the same time. */
public class Workers {

    private final List<Pipeline> pipelines = new ArrayList<>();

    /** Starts count worker threads, at least 1. They pass each order to handler.accept. */
    public Workers(int count, Consumer<Order> handler) {
        for (int i = 0; i < count; i++) pipelines.add(new Pipeline(this::one));
        this.handler = handler;
    }

    private final Consumer<Order> handler;

    private synchronized void one(Order order) {
        handler.accept(order);
    }

    /** A new order. Returns at once. Only one thread ever calls this. */
    public void submit(Order order) {
        // The same name always has the same hash code. It can be negative, which floorMod handles.
        int i = Math.floorMod(order.stock().hashCode(), pipelines.size());
        pipelines.get(i).submit(order);
    }

    /** No more orders are coming. Returns when every order is handled and all workers have ended. */
    public void close() {
        pipelines.forEach(Pipeline::close);
    }
}
