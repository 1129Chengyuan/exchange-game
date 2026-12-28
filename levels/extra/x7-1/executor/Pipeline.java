import desk.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.Consumer;

/** Takes orders in on one thread and handles them on another. */
public class Pipeline {

    /** One worker thread, with a queue of tasks in front of it. */
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final AtomicInteger failed = new AtomicInteger();
    private final Consumer<Order> handler;

    public Pipeline(Consumer<Order> handler) {
        this.handler = handler;
    }

    /** The work for one order. A class and not a lambda, so stopNow can ask which order it was for. */
    private class Job implements Runnable {
        private final Order order;

        Job(Order order) {
            this.order = order;
        }

        @Override
        public void run() {
            try {
                handler.accept(order);
            } catch (RuntimeException e) {
                failed.incrementAndGet();
            }
        }
    }

    /** A new order. Returns at once, without waiting for the order to be handled. */
    public void submit(Order order) {
        worker.execute(new Job(order));
    }

    /** How many orders the handler threw an exception for. */
    public int failed() {
        return failed.get();
    }

    /** No more orders are coming. Returns when every order is handled and the worker has ended. */
    public void close() {
        worker.close();
    }

    /**
     * Emergency stop. The order being handled may finish, but no other is started.
     * Returns when the worker has ended, with the orders that were never handled, oldest first.
     */
    public List<Order> stopNow() {
        List<Runnable> left = worker.shutdownNow();
        worker.close(); // waits for the order being handled
        return left.stream().map(job -> ((Job) job).order).toList();
    }
}
