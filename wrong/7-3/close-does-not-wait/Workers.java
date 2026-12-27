import desk.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.Consumer;

/** Several workers. Orders for one stock stay in sequence, and different stocks run at the same time. */
public class Workers {

    /** The last thing in every queue. It tells that worker to end. */
    private static final Order LAST = new Order(-1, "", "", Side.BUY, 0, 0);

    private final List<BlockingQueue<Order>> queues = new ArrayList<>();
    private final List<Thread> threads = new ArrayList<>();
    private final AtomicInteger failed = new AtomicInteger();

    public Workers(int count, Consumer<Order> handler) {
        for (int i = 0; i < count; i++) {
            BlockingQueue<Order> queue = new LinkedBlockingQueue<>();
            Thread thread = new Thread(() -> work(queue, handler), "worker " + (i + 1));
            queues.add(queue);
            threads.add(thread);
            thread.start();
        }
    }

    private void work(BlockingQueue<Order> queue, Consumer<Order> handler) {
        try {
            for (Order order = queue.take(); order != LAST; order = queue.take()) {
                try {
                    handler.accept(order);
                } catch (RuntimeException e) {
                    failed.incrementAndGet();
                }
            }
        } catch (InterruptedException e) {
            // Somebody wants this thread to end, so let it.
        }
    }

    public void submit(Order order) {
        queues.get(Math.floorMod(order.stock().hashCode(), queues.size())).add(order);
    }

    public int failed() {
        return failed.get();
    }

    public void close() {
        for (BlockingQueue<Order> queue : queues) queue.add(LAST);
        try {
            if (threads.isEmpty()) Thread.sleep(1);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
