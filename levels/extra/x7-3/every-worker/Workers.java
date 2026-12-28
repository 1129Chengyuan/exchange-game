import desk.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.Consumer;

/** Several workers. Orders for one stock stay in sequence, and any free worker can take the next one. */
public class Workers {

    private final ExecutorService pool;
    private final Consumer<Order> handler;
    /** For each stock, its newest order. It's done when that order has been handled. Only the market thread uses this map. */
    private final Map<String, CompletableFuture<Void>> last = new HashMap<>();

    /** Starts count worker threads, at least 1. They pass each order to handler.accept. */
    public Workers(int count, Consumer<Order> handler) {
        this.pool = Executors.newFixedThreadPool(count);
        this.handler = handler;
    }

    /** A new order. Returns at once. Only one thread ever calls this. */
    public void submit(Order order) {
        CompletableFuture<Void> before = last.getOrDefault(order.stock(), CompletableFuture.completedFuture(null));
        // Joins the pool's queue only when the order before it is done, so it never keeps a worker waiting.
        last.put(order.stock(), before.thenRunAsync(() -> handler.accept(order), pool));
    }

    /** No more orders are coming. Returns when every order is handled and all workers have ended. */
    public void close() {
        last.values().forEach(CompletableFuture::join); // orders still waiting for another aren't in the pool yet
        pool.close();
    }
}
