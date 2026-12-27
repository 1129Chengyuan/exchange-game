package exchange.levels.s7;

import desk.Order;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;

/** The handler given to the player. Each order waits a moment for an answer from "the risk server". */
final class Work implements Consumer<Order> {
    record Done(Thread thread, Order order, long start, long end) {}

    /** What the handler throws for an order it can't deal with. */
    static final class BadOrder extends RuntimeException {
        BadOrder(Order o) { super("order " + o.id() + " is for " + o.shares() + " shares"); }
    }

    final Queue<Done> done = new ConcurrentLinkedQueue<>();
    final AtomicInteger started = new AtomicInteger();
    final Set<Thread> busy = ConcurrentHashMap.newKeySet();
    private final Map<Thread, StringBuilder> lanes = new ConcurrentHashMap<>();
    private final long least, most;

    Work(double leastMs, double mostMs) { least = (long) (leastMs * 1e6); most = (long) (mostMs * 1e6); }

    /** Watch a thread from the start, not only from its first order. */
    void watch(Thread t) { lanes.put(t, new StringBuilder()); }

    @Override public void accept(Order o) {
        Objects.requireNonNull(o, "the handler was given null instead of an order");
        Thread me = Thread.currentThread();
        lanes.computeIfAbsent(me, t -> new StringBuilder());
        busy.add(me);
        started.incrementAndGet();
        long start = System.nanoTime(), until = start + cost(o);
        while (System.nanoTime() < until) LockSupport.parkNanos(until - System.nanoTime());
        busy.remove(me);
        done.add(new Done(me, o, start, System.nanoTime()));
        if (o.shares() <= 0) throw new BadOrder(o);
    }

    long cost(Order o) { return least + (most - least) * (o.id() * 37 % 50) / 50; }

    @Override public String toString() { return "the work to do for each order"; }

    List<Long> ids() { return done.stream().map(d -> d.order().id()).toList(); }

    /** Looks at every worker about once a millisecond, and remembers what it was doing. */
    final class Sampler extends Thread {
        private volatile boolean stop;
        private volatile int samples;

        Sampler() { super("sampler"); setDaemon(true); start(); }

        @Override public void run() {
            for (int n = 0; !stop; samples = ++n) {
                for (Map.Entry<Thread, StringBuilder> e : lanes.entrySet()) {
                    StringBuilder s = e.getValue();
                    while (s.length() < n) s.append('i'); // it showed up after we started
                    s.append(state(e.getKey()));
                }
                LockSupport.parkNanos(800_000);
            }
        }

        private char state(Thread t) {
            if (busy.contains(t)) return 'r';
            return switch (t.getState()) {
                case BLOCKED -> 'w';
                case WAITING, TIMED_WAITING -> Floor.blockedByLock(t) ? 'w' : 'i';
                case RUNNABLE -> 'r';
                default -> 'i';
            };
        }

        /** Stops looking, and returns how many samples there are. */
        int end() {
            stop = true;
            try { join(1000); } catch (InterruptedException e) { throw new IllegalStateException(e); }
            return samples;
        }

        /** After end: one string per thread, all of the same length, keeping one sample out of every `every`. */
        Map<Thread, String> lanes(int every, int length) {
            Map<Thread, String> out = new LinkedHashMap<>();
            lanes.forEach((t, s) -> {
                StringBuilder b = new StringBuilder();
                for (int i = 0; i < s.length() && b.length() < length; i += every) b.append(s.charAt(i));
                while (b.length() < length) b.append('i');
                out.put(t, b.toString());
            });
            return out;
        }
    }
}
