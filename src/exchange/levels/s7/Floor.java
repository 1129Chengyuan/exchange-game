package exchange.levels.s7;

import desk.Order;
import desk.Side;
import exchange.core.Day;
import exchange.core.Day.Tone;
import exchange.core.PlayerError;
import java.util.ArrayList;
import java.util.List;
import java.util.Queue;
import java.util.Random;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.locks.AbstractOwnableSynchronizer;
import java.util.concurrent.locks.LockSupport;

/** What set 7 shares: calling code that may get stuck, and noticing what happens on the player's threads. */
final class Floor {
    private Floor() {}

    static final String[] NAMES = {"Mara", "Theo", "June", "Ivo", "Sol", "Kit", "Ada", "Noor", "Finn", "Lena"};

    /** The level can't go on. The reason is already in the log. */
    static final class Stop extends RuntimeException {
        Stop() { super(null, null, false, false); }
    }

    static Order order(long id, String stock, Random r) {
        return new Order(id, NAMES[(int) (id % NAMES.length)], stock, r.nextBoolean() ? Side.BUY : Side.SELL, 2400 + r.nextInt(200), 100 * r.nextInt(1, 10));
    }

    static String show(Order o) {
        return o.trader() + (o.side() == Side.BUY ? " buys " : " sells ") + o.shares() + " " + o.stock();
    }

    static String ms(double nanos) { return String.format(nanos < 100_000 ? "%.3f ms" : "%.1f ms", nanos / 1e6); }

    // ---------------------------------------------------------------- things thrown on the player's own threads

    private static final Queue<Throwable> thrown = new ConcurrentLinkedQueue<>();

    static void catchCrashes() {
        thrown.clear();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> thrown.add(e));
    }

    /** Reports whatever ended one of the player's threads. */
    static void crashes(Day.Goal bad) {
        Throwable t = thrown.poll();
        if (t == null) return;
        if (t instanceof Work.BadOrder && bad != null) {
            bad.fail("The handler threw, because " + t.getMessage() + ". Nothing caught it, so it ended the worker thread");
            throw new Stop();
        }
        throw new PlayerError(t);
    }

    // ---------------------------------------------------------------- calls that might never return

    /** One thread that makes every call to the player's object, so a call that hangs can be reported. */
    static final class Caller {
        private final Day day;
        private volatile Thread thread;
        private final ExecutorService one = Executors.newSingleThreadExecutor(r -> {
            Thread t = new Thread(r, "market data");
            t.setDaemon(true);
            thread = t;
            return t;
        });

        Caller(Day day) { this.day = day; }

        Thread thread() { return thread; }

        <T> T get(String what, Day.Goal goal, Callable<T> call) {
            Future<T> f = one.submit(call);
            try {
                return f.get(2, TimeUnit.SECONDS);
            } catch (TimeoutException e) {
                List<String> at = whereabouts();
                crashes(null);
                goal.fail(what + " was still running after 2 seconds");
                for (String s : at) day.line(Tone.FACT, s);
                throw new Stop();
            } catch (ExecutionException e) {
                if (e.getCause() instanceof RuntimeException r) throw r;
                if (e.getCause() instanceof Error r) throw r;
                throw new IllegalStateException(e.getCause());
            } catch (InterruptedException e) {
                throw new IllegalStateException(e);
            }
        }

        void run(String what, Day.Goal goal, Runnable call) { get(what, goal, () -> { call.run(); return null; }); }
    }

    /** What each thread inside the player's code is doing: The thread "Thread-2" was waiting at Pipeline.java line 31. */
    static List<String> whereabouts() {
        List<String> out = new ArrayList<>();
        Thread.getAllStackTraces().forEach((t, trace) -> {
            for (StackTraceElement e : trace) {
                if (e.getClassName().indexOf('.') >= 0 || e.getFileName() == null) continue;
                String doing = switch (t.getState()) {
                    case BLOCKED -> "waiting for a lock";
                    case WAITING, TIMED_WAITING -> blockedByLock(t) ? "waiting for a lock" : "waiting";
                    default -> "running";
                };
                if (out.size() < 6) out.add("The thread \"" + t.getName() + "\" was " + doing + " at " + e.getFileName() + " line " + e.getLineNumber());
                break;
            }
        });
        return out;
    }

    static boolean blockedByLock(Thread t) { return LockSupport.getBlocker(t) instanceof AbstractOwnableSynchronizer; }

    /** Waits up to two seconds for something other threads are working on. Gives up early if one of them crashed. */
    static boolean until(java.util.function.BooleanSupplier done) {
        long end = System.nanoTime() + 2_000_000_000L;
        while (!done.getAsBoolean()) {
            if (System.nanoTime() > end) return false;
            if (!thrown.isEmpty()) { pause(5); return done.getAsBoolean(); }
            LockSupport.parkNanos(50_000);
        }
        return true;
    }

    static void pause(int millis) {
        try { Thread.sleep(millis); } catch (InterruptedException e) { throw new IllegalStateException(e); }
    }

    /** True if the thread ends within half a second. */
    static boolean ends(Thread t) {
        try { t.join(500); } catch (InterruptedException e) { throw new IllegalStateException(e); }
        return !t.isAlive();
    }
}
