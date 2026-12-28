package exchange.levels.s7;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.MemberReferenceTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.ModifiersTree;
import com.sun.source.tree.NewClassTree;
import com.sun.source.tree.SynchronizedTree;
import com.sun.source.tree.Tree;
import desk.Order;
import desk.Side;
import exchange.core.Count;
import exchange.core.Extra;
import exchange.core.Extra.Goal;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import javax.lang.model.element.Modifier;

/** Threads make many things differ from run to run. These counts only look at the code, or at one thread while the others are held still. */
public final class Extras {
    public static final List<Extra> ALL = List.of(
        new Extra(new MarketWontWait(),
            new Goal("executor", "Let Java run it", Count.trees(Extras::handMade), 0, "thread or queue of your own", "threads and queues of your own",
                "Don't create a `Thread` or a queue yourself. An `ExecutorService` has both inside: you give it tasks, and it runs them. Most Java programs use one instead of starting their own threads.",
                List.of("Threads", "Classes", "Interfaces"),
                List.of("`Executors.newSingleThreadExecutor()` is one worker with a queue. `execute(task)` puts a task in line and returns at once.",
                    "A task is a `Runnable`, an object with a `run` method. If `run` throws, that thread ends and another takes its place, so catch the handler's exception inside `run`.",
                    "`close()` on the executor finishes the queue, and returns when the worker has ended. `shutdownNow()` interrupts the worker and returns the tasks that never started.",
                    "`stopNow` needs orders, not tasks. Write a small class `Job implements Runnable` that keeps its order in a field, and turn each `Runnable` you get back into a `Job` with a cast. This only works with `execute`, because `submit` wraps your task in another object.")),
            new Goal("light", "Leave no garbage", Extras::submitting, 0, "byte for each submit", "bytes for each submit",
                "`submit` must create 0 bytes of new objects. It's measured while the worker is busy and the orders wait. Java pauses now and then to clean up objects, and the thread that reads the market shouldn't be the one causing that.",
                List.of("BlockingQueue", "Creating objects"),
                List.of("A `LinkedBlockingQueue` makes a small object for each element, to link it to the next one.",
                    "Another `BlockingQueue` keeps its elements in one array, made at the start. You have to say how many fit.",
                    "The brief says at most about 50 orders wait. `new ArrayBlockingQueue<>(1000)` leaves plenty of room. `add` throws if it's ever full."))),
        new Extra(new LostShares(),
            new Goal("no-waiting", "Nobody waits", Count.trees(Extras::waits), 0, "place where a thread may wait", "places where a thread may wait",
                "No `synchronized`, no lock, and no `merge`, `compute`, `put`, `replace`, or `remove` on a map: a `ConcurrentHashMap` locks a small part of itself for each of those. An atomic number can change safely with no lock at all. The code must still be safe with four threads, and low counts don't prove that.",
                List.of("Atomics", "ConcurrentHashMap"),
                List.of("Give each stock its own `AtomicInteger` in the map. Then a trade changes the number, and the map itself changes only when a stock is new.",
                    "`computeIfAbsent(stock, s -> new AtomicInteger())` adds a new stock and isn't counted. Try `get` first, because `get` never locks.",
                    "In `tryBuy`, checking with `get()` and then calling `addAndGet` is two steps, and another thread can come in between. `compareAndSet(old, next)` changes the number only if it's still `old`.",
                    "When `compareAndSet` returns false, someone else was faster. Go round a loop: read the number again, check the limit again, and try again."))),
        new Extra(new WorkerPerStock(),
            new Goal("every-worker", "Use every worker", Extras::stuck, 0, "stuck order", "stuck orders",
                "Three of four workers are kept busy by three stocks, and then nine other stocks get one order each. An order is stuck if the free worker never starts it. If every stock belongs to one worker, a slow stock holds up others for no reason. A `CompletableFuture` can say \"after that one, on any free worker\".",
                List.of("CompletableFuture", "Threads", "HashMap"),
                List.of("The four workers can be one pool, `Executors.newFixedThreadPool(count)`. What must wait is an order whose stock still has an earlier one unfinished.",
                    "Keep a map from each stock to the `CompletableFuture<Void>` of its last order. A new order runs after that one, and then takes its place in the map.",
                    "`before.thenRunAsync(() -> handler.accept(order), pool)` runs it on the pool once `before` is done, and returns a new future. For a new stock, start from `CompletableFuture.completedFuture(null)`.",
                    "In `close`, first `join()` the last future of every stock, and only then close the pool. A closed pool takes no more tasks, not even ones that were already planned."))));

    // ---------------------------------------------------------------- 7-1

    /** A thread or a queue the player makes, in any of the ways Java has. */
    private static boolean handMade(Tree t) {
        return switch (t) {
            case NewClassTree n -> name(n.getIdentifier()).matches(".*(Thread|Queue|Deque)");
            case ClassTree c -> c.getExtendsClause() != null && name(c.getExtendsClause()).equals("Thread");
            case MemberReferenceTree r -> r.getMode() == MemberReferenceTree.ReferenceMode.NEW && name(r.getQualifierExpression()).matches(".*(Thread|Queue|Deque)");
            case MemberSelectTree s -> name(s.getExpression()).equals("Thread") && Set.of("ofPlatform", "ofVirtual", "startVirtualThread").contains(s.getIdentifier().toString());
            default -> false;
        };
    }

    /** The last part of a type's name: LinkedBlockingQueue for java.util.concurrent.LinkedBlockingQueue&lt;Order&gt;. */
    private static String name(Tree type) {
        String s = type.toString().replaceAll("<.*", "");
        return s.substring(s.lastIndexOf('.') + 1);
    }

    /**
     * What one submit creates on the thread that calls it. The handler holds the worker still, so the two never meet at a
     * lock, which would create objects of its own. Fewer orders wait than in the level, so any queue that passed is big enough.
     */
    private static long submitting(List<CompilationUnitTree> code) throws Throwable {
        CountDownLatch busy = new CountDownLatch(1), go = new CountDownLatch(1);
        Consumer<Order> handler = o -> { busy.countDown(); hold(go); };
        Object pipeline = Count.create("Pipeline", handler);
        var submit = Count.method(pipeline, "submit", Order.class);
        Order[] orders = new Order[30];
        for (int i = 0; i < orders.length; i++) orders[i] = order(i + 2, "ACME");
        try {
            submit.invokeExact(pipeline, (Object) order(1, "ACME"));
            busy.await(3, TimeUnit.SECONDS);
            return Count.bytes(10, 20, i -> { submit.invokeExact(pipeline, (Object) orders[i]); });
        } finally { go.countDown(); }
    }

    // ---------------------------------------------------------------- 7-2

    /** Methods of a map that lock part of a ConcurrentHashMap, with how many values they take, and those of locks. */
    private static final Set<String> LOCKING = Set.of("merge 3", "compute 2", "computeIfPresent 2", "put 2", "replace 2", "replace 3", "replaceAll 1", "remove 1", "remove 2",
        "lock 0", "tryLock 0", "tryLock 2", "lockInterruptibly 0", "acquire 0", "acquire 1", "tryAcquire 0", "writeLock 0", "readLock 0");

    private static boolean waits(Tree t) {
        return switch (t) {
            case SynchronizedTree s -> true;
            case ModifiersTree m -> m.getFlags().contains(Modifier.SYNCHRONIZED);
            case MethodInvocationTree c when c.getMethodSelect() instanceof MemberSelectTree s && !s.getExpression().toString().equals("this") -> {
                String called = s.getIdentifier().toString();
                yield LOCKING.contains(called + " " + c.getArguments().size()) || called.startsWith("synchronized");
            }
            default -> false;
        };
    }

    // ---------------------------------------------------------------- 7-3

    /**
     * Orders that never start although a worker is free. Three stocks hold on to their workers until the end, so an order
     * behind them is stuck however long we wait, and how fast this Mac is makes no difference.
     */
    private static long stuck(List<CompilationUnitTree> code) throws Throwable {
        int slow = 3, all = 12;
        CountDownLatch go = new CountDownLatch(1);
        AtomicInteger started = new AtomicInteger();
        Consumer<Order> handler = o -> {
            started.incrementAndGet();
            if (o.id() <= slow) hold(go);
        };
        Object workers = Count.create("Workers", 4, handler);
        var submit = Count.method(workers, "submit", Order.class);
        try {
            for (int i = 1; i <= all; i++) {
                int before = started.get();
                submit.invokeExact(workers, (Object) order(i, "S" + i));
                until(() -> started.get() > before, i <= slow ? 600 : 100);
            }
            // Those that aren't stuck may still be on their way on a busy laptop. Wait as long as any of them moves.
            for (int seen = -1; seen != started.get() && started.get() < all; ) {
                int now = seen = started.get();
                until(() -> started.get() > now, 1000);
            }
            return all - started.get();
        } finally { go.countDown(); }
    }

    private static void until(BooleanSupplier done, long millis) {
        long end = System.nanoTime() + millis * 1_000_000;
        while (!done.getAsBoolean() && System.nanoTime() < end) LockSupport.parkNanos(200_000);
    }

    /** Keeps a worker busy, but never for longer than any count takes. */
    private static void hold(CountDownLatch go) {
        try { go.await(30, TimeUnit.SECONDS); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    private static Order order(long id, String stock) { return new Order(id, "Mara", stock, Side.BUY, 2500, 100); }
}
