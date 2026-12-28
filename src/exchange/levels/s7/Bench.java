package exchange.levels.s7;

import desk.Order;
import desk.Side;
import exchange.core.Cases.Case;
import exchange.core.Cases.Log;
import exchange.core.Day;
import exchange.core.PlayerError;
import java.lang.management.ManagementFactory;
import java.util.List;
import java.util.Objects;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/**
 * What the small tests of Pipeline and Workers share. It's the handler, which can hold every order until the test lets go,
 * and it makes the calls of the market thread. Nothing here depends on speed: right code only needs to get there before the limit.
 */
final class Bench<C> implements Consumer<Order> {
    /** A case may take 2 seconds in all. Once something got stuck, the cases after it wait less, so the player isn't kept waiting. */
    private static final long LIMIT = 1_600_000_000L, LATER = 400_000_000L;
    private static volatile boolean stuck;
    /** The threads there were before this case. What they do now isn't about this case. */
    private final Set<Thread> old = Set.copyOf(Thread.getAllStackTraces().keySet());

    interface Body<C> { void run(Bench<C> b, C you) throws Exception; }

    final Queue<Order> started = new ConcurrentLinkedQueue<>(), done = new ConcurrentLinkedQueue<>();
    final Set<Thread> threads = ConcurrentHashMap.newKeySet();
    final AtomicInteger busy = new AtomicInteger();
    private final CountDownLatch gate = new CountDownLatch(1);
    private final Queue<Throwable> crashed = new ConcurrentLinkedQueue<>();
    private final long end = System.nanoTime() + (stuck ? LATER : LIMIT);
    private final String method;
    private final Log log;
    private final boolean workers;
    private volatile Thread market;

    private Bench(String method, Log log, boolean workers) { this.method = method; this.log = log; this.workers = workers; }

    /** held: no order is finished until open or whileHeld. text and create make the player's object. */
    static <C> Case test(String method, String name, boolean held, Class<C> view, String text, java.util.function.Function<Bench<C>, Object[]> args, Body<C> body) {
        return new Case(method, name, log -> {
            Bench<C> b = new Bench<>(method, log, view == WorkersTests.Calls.class);
            Thread.setDefaultUncaughtExceptionHandler((t, e) -> { if (!b.old.contains(t)) b.crashed.add(e); });
            if (!held) b.open();
            try {
                Day day = Day.forTests();
                Object[] made = new Object[1];
                Object how = b.market(() -> { made[0] = day.create(b.workers ? "Workers" : "Pipeline", args.apply(b)); return "right away"; });
                if (made[0] == null) { log.call(method, text, () -> how, "right away"); return; }
                body.run(b, day.call(view, made[0]));
            } catch (Wrong e) {
                // The answer is in the log, and the case stops here.
            } finally {
                b.open();
                b.threads.forEach(Thread::interrupt);
            }
        });
    }

    /** An answer was wrong, so the rest of the case is skipped. */
    private static final class Wrong extends RuntimeException {
        Wrong() { super(null, null, false, false); }
    }

    static Order order(long id, String stock) { return new Order(id, Floor.NAMES[(int) (id % Floor.NAMES.length)], stock, Side.BUY, 2500, 100); }

    // ---------------------------------------------------------------- the handler

    @Override public void accept(Order o) {
        Objects.requireNonNull(o, "the handler was given null instead of an order");
        Thread me = Thread.currentThread();
        started.add(o);
        threads.add(me);
        busy.incrementAndGet();
        if (me != market) hold(); // on the market thread it would wait for itself
        busy.decrementAndGet();
        done.add(o);
        if (o.shares() <= 0) throw new Work.BadOrder(o);
    }

    /** As the brief says, an interrupt doesn't stop the handler, and the thread still knows about it afterwards. */
    private void hold() {
        boolean interrupted = false;
        while (true) try { gate.await(); break; } catch (InterruptedException e) { interrupted = true; }
        if (interrupted) Thread.currentThread().interrupt();
    }

    void open() { gate.countDown(); }

    @Override public String toString() { return "the work to do for each order"; }

    // ---------------------------------------------------------------- the calls

    /** Shows one answer. The case ends if it's wrong. */
    void check(String called, String text, Callable<Object> yours, Object right) throws Exception {
        if (!log.call(called, text, yours, right)) throw new Wrong();
    }

    /** A call of submit, which has to come back while the handler is still busy, and may not do the work itself. */
    void submit(Order o, String note, Runnable call) throws Exception {
        check("submit", "submit(" + name(o) + ")" + (note.isEmpty() ? "" : "  // " + note), () -> market(() -> {
            call.run();
            return threads.contains(Thread.currentThread()) ? "after calling the handler itself" : "right away";
        }), "right away");
    }

    /** Stocks only matter to Workers. */
    private String name(Order o) { return "order " + o.id() + (workers ? ", " + o.stock() : ""); }

    /** The orders that were handled, once there are enough of them. */
    void handled(long... ids) throws Exception {
        check(method, "the orders handled, in sequence", () -> {
            boolean all = until(() -> done.size() >= ids.length);
            return ids(done) + (all ? "" : ", and then nothing more");
        }, java.util.Arrays.toString(ids));
    }

    static String ids(java.util.Collection<Order> all) { return all.stream().map(o -> o == null ? "null" : "" + o.id()).toList().toString(); }

    /** Makes a call as the market thread. If it doesn't return in time, the answer says where every thread is. */
    Object market(Callable<Object> call) throws Exception {
        FutureTask<Object> f = new FutureTask<>(() -> { market = Thread.currentThread(); return call.call(); });
        Thread t = new Thread(f, "market data");
        t.setDaemon(true);
        t.start();
        try {
            return f.get(Math.max(1, end - System.nanoTime()), TimeUnit.NANOSECONDS);
        } catch (TimeoutException e) {
            crash();
            stuck = true;
            return "nothing, it's still waiting" + where();
        } catch (ExecutionException e) {
            throw e.getCause() instanceof Exception x ? x : new PlayerError(e.getCause());
        }
    }

    /**
     * Makes a call that has to wait for the workers, and lets the handler finish only once the caller really waits. So a call
     * that comes back too early always comes back before the work is done.
     */
    Object whileHeld(Callable<Object> call) throws Exception {
        Thread[] caller = new Thread[1];
        CountDownLatch calling = new CountDownLatch(1);
        Thread opener = new Thread(() -> {
            try { calling.await(); } catch (InterruptedException e) { return; }
            var times = ManagementFactory.getThreadMXBean();
            long before = Math.max(0, times.getThreadCpuTime(caller[0].threadId()));
            long from = System.nanoTime();
            for (int waits = 0; waits < 5 && caller[0].isAlive(); LockSupport.parkNanos(500_000)) {
                switch (caller[0].getState()) {
                    case WAITING, TIMED_WAITING, BLOCKED -> waits++;
                    default -> waits = 0;
                }
                // Or it waits by going round in a loop. On a busy computer such a loop gets little time, so after a while less is enough.
                long ran = times.getThreadCpuTime(caller[0].threadId()) - before;
                if (ran > 20_000_000L || ran > 3_000_000L && System.nanoTime() - from > 500_000_000L) break;
            }
            open();
        }, "opener");
        opener.setDaemon(true);
        opener.start();
        return market(() -> {
            caller[0] = Thread.currentThread();
            calling.countDown();
            return call.call();
        });
    }

    /** close, and which orders were handled when it returned. Sorted, if the sequence is up to the player. */
    void close(boolean sorted, Runnable call, long... ids) throws Exception {
        String right = "after handling " + java.util.Arrays.toString(ids);
        check("close", "close()", () -> whileHeld(() -> {
            call.run();
            List<Order> now = List.copyOf(done);
            return "after handling " + ids(sorted ? now.stream().sorted(java.util.Comparator.comparingLong(Order::id)).toList() : now);
        }), right);
    }

    /** Every thread that handled something ends. */
    void ended(String text) throws Exception {
        check(method, text, () -> until(() -> threads.stream().noneMatch(Thread::isAlive)) ? "ended" : "still alive", "ended");
    }

    /** Waits for something the workers do. False if it never happened. What ended one of the player's threads is shown instead. */
    boolean until(BooleanSupplier happened) {
        while (!happened.getAsBoolean()) {
            crash();
            if (System.nanoTime() > end) { stuck = true; return false; }
            LockSupport.parkNanos(100_000);
        }
        return true;
    }

    /** What the player's threads of this case are doing: The thread "Thread-2" is waiting at Pipeline.java line 31. */
    private String where() {
        StringBuilder out = new StringBuilder();
        Thread.getAllStackTraces().forEach((t, trace) -> {
            if (old.contains(t)) return;
            for (StackTraceElement e : trace) if (e.getClassName().indexOf('.') < 0 && e.getFileName() != null) {
                out.append("\nThe thread \"").append(t.getName()).append("\" is ").append(t.getState() == Thread.State.RUNNABLE ? "running" : "waiting")
                    .append(" at ").append(e.getFileName()).append(" line ").append(e.getLineNumber());
                break;
            }
        });
        return out.toString();
    }

    private void crash() {
        Throwable t = crashed.poll();
        if (t != null) throw new PlayerError(t);
    }
}
