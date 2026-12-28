import desk.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.Consumer;

/** Takes orders in on one thread and handles them on another. */
public class Pipeline {

    /** Put in the queue behind the last real order. When the worker gets here, it's done. */
    private static final Order LAST = new Order(-1, "", "", Side.BUY, 0, 0);

    /** One array with room for far more orders than ever wait, made once. Adding an order only stores it there. */
    private final BlockingQueue<Order> inbox = new ArrayBlockingQueue<>(1000);
    private final AtomicInteger failed = new AtomicInteger();
    private final Consumer<Order> handler;
    private final Thread worker;

    /** Starts one worker thread, which passes each order to handler.accept. */
    public Pipeline(Consumer<Order> handler) {
        this.handler = handler;
        worker = new Thread(this::work, "pipeline");
        worker.start();
    }

    private void work() {
        try {
            while (true) {
                Order order = inbox.take();
                if (order == LAST) return;
                try {
                    handler.accept(order);
                } catch (RuntimeException e) {
                    failed.incrementAndGet();
                }
            }
        } catch (InterruptedException e) {
            // stopNow wants this thread to end, and leaving the loop does that.
        }
    }

    /** A new order. Returns at once, without waiting for the order to be handled. */
    public void submit(Order order) {
        inbox.add(order);
    }

    /** How many orders the handler threw an exception for. */
    public int failed() {
        return failed.get();
    }

    /** No more orders are coming. Returns when every order is handled and the worker has ended. */
    public void close() {
        inbox.add(LAST);
        waitForWorker();
    }

    /**
     * Emergency stop. The order being handled may finish, but no other is started.
     * Returns when the worker has ended, with the orders that were never handled, oldest first.
     */
    public List<Order> stopNow() {
        worker.interrupt();
        waitForWorker();
        List<Order> left = new ArrayList<>();
        inbox.drainTo(left);
        return left;
    }

    private void waitForWorker() {
        try {
            worker.join();
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt(); // pass it on, so our caller can see it too
        }
    }
}
