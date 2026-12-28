package exchange.levels.s7;

import static exchange.core.Script.call;

import exchange.core.Cases.Case;
import exchange.core.Day;
import exchange.core.PlayerError;
import exchange.core.Script;
import exchange.core.Script.Call;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** The small tests for each method of Positions: the plain logic first, then a few with four threads. */
final class PositionsTests {
    private PositionsTests() {}

    private static Call add(String stock, int change) { return call("add", stock, change); }
    private static Call position(String stock) { return call("position", stock); }
    private static Call traded() { return call("traded"); }
    private static Call tryBuy(String stock, int shares, int limit) { return call("tryBuy", stock, shares, limit); }

    static List<Case> all() {
        Script p = Script.of("Positions");
        return List.of(
            p.test("position", "A stock we never traded", position("ACME")),
            p.test("position", "Bought twice", add("ACME", 300), add("ACME", 100), position("ACME")),
            p.test("position", "Bought, then sold some", add("ACME", 300), add("ACME", -200), position("ACME")),
            p.test("position", "Sold more than we had", add("ACME", 100), add("ACME", -300), position("ACME")),
            p.test("position", "Each stock on its own", add("ACME", 300), add("NOVA", 50), position("ACME"), position("NOVA"), position("PINE")),
            race("position", "Four threads add to the same stock", 100_000, s -> "ACME", LostShares.Calls::position),
            p.test("traded", "Nothing has traded", traded()),
            p.test("traded", "Buying and selling both count", add("ACME", 300), add("ACME", -200), traded()),
            p.test("traded", "All stocks together", add("ACME", 300), add("NOVA", -100), add("PINE", 50), traded()),
            p.test("traded", "More shares than an int can hold", add("ACME", 2_000_000_000), add("ACME", -2_000_000_000), traded()),
            race("traded", "Four threads, each with its own stock", 100_000, s -> "STOCK " + s, (you, stock) -> you.traded()),
            p.test("tryBuy", "Exactly up to the limit", tryBuy("ACME", 100, 100), position("ACME")),
            p.test("tryBuy", "One share too many", tryBuy("ACME", 101, 100), position("ACME")),
            p.test("tryBuy", "Shares we already have count", add("ACME", 300), tryBuy("ACME", 200, 400), tryBuy("ACME", 100, 400), position("ACME")),
            p.test("tryBuy", "Room again after selling", tryBuy("ACME", 100, 100), tryBuy("ACME", 50, 100), add("ACME", -60), tryBuy("ACME", 50, 100), position("ACME")),
            p.test("tryBuy", "A position below 0 leaves more room", add("ACME", -200), tryBuy("ACME", 300, 100), position("ACME")),
            p.test("tryBuy", "Other stocks don't matter", add("NOVA", 500), tryBuy("ACME", 100, 100), position("NOVA")),
            p.test("tryBuy", "Only shares we got count as traded", tryBuy("ACME", 100, 100), traded(), tryBuy("ACME", 100, 100), traded()),
            lastShares());
    }

    // ---------------------------------------------------------------- four threads

    private static final int THREADS = 4;
    /** Races are repeated until this many nanoseconds are over, so a slow computer only makes fewer of them. */
    private static final long BUDGET = 400_000_000L;

    private interface Task { void run(int thread, int turn) throws Exception; }

    /**
     * Runs task on four threads, all starting each turn together, for `turns` turns or until the time is up. Returns how many
     * turns there were, or -1 if the threads didn't finish, as when a lock is never released.
     */
    private static int together(int turns, Task task) throws Exception {
        AtomicInteger ready = new AtomicInteger();
        AtomicInteger last = new AtomicInteger(turns);
        AtomicReference<Throwable> broke = new AtomicReference<>();
        long stop = System.nanoTime() + BUDGET;
        List<Thread> all = new ArrayList<>();
        for (int t = 0; t < THREADS; t++) {
            int me = t;
            Thread th = new Thread(() -> {
                try {
                    for (int turn = 0; ; turn++) {
                        if (me == 0 && turn > 0 && System.nanoTime() > stop) last.set(Math.min(turn, turns)); // before the others can start this turn
                        ready.incrementAndGet();
                        for (int spins = 0; ready.get() < (turn + 1) * THREADS; spins++) {
                            if (broke.get() != null) return;
                            if (spins > 300) Thread.yield(); else Thread.onSpinWait();
                        }
                        if (turn >= last.get()) return;
                        task.run(me, turn);
                    }
                } catch (Throwable e) {
                    broke.compareAndSet(null, e);
                }
            }, "desk " + (t + 1));
            th.setDaemon(true);
            all.add(th);
        }
        all.forEach(Thread::start);
        long end = stop + 1_200_000_000L;
        for (Thread t : all) t.join(Math.max(1, (end - System.nanoTime()) / 1_000_000));
        if (broke.get() != null) throw broke.get() instanceof Exception e ? e : new PlayerError(broke.get());
        return all.stream().anyMatch(Thread::isAlive) ? -1 : last.get();
    }

    private static LostShares.Calls create() { Day day = Day.forTests(); return day.call(LostShares.Calls.class, day.create("Positions")); }

    /** Each thread adds 100 shares over and over. The first question afterwards that has a wrong answer ends the case. */
    private static Case race(String method, String name, int shares, java.util.function.IntFunction<String> stock, java.util.function.BiFunction<LostShares.Calls, String, Object> ask) {
        int times = shares / 100;
        return new Case(method, name, log -> {
            String text = stock.apply(1).equals(stock.apply(2)) ? "add(\"" + stock.apply(1) + "\", 100)" : "add(its own stock, 100)";
            LostShares.Calls[] you = new LostShares.Calls[1];
            int right = THREADS * shares;
            if (!log.call("add", String.format("%s  // %,d times on each of 4 threads", text, times), () -> {
                // Several tries, each on a new object. The last one is kept, or the first that went wrong.
                long stop = System.nanoTime() + BUDGET;
                for (int i = 0; i < 20 && System.nanoTime() < stop; i++) {
                    LostShares.Calls now = you[0] = create();
                    if (together(1, (t, turn) -> { for (int k = 0; k < times; k++) now.add(stock.apply(t), 100); }) < 0) return "nothing, the threads are stuck";
                    if (((Number) ask.apply(now, stock.apply(1))).longValue() != right) break;
                }
                return "nothing";
            }, "nothing")) return;
            log.call(method, method.equals("traded") ? "traded()" : "position(\"" + stock.apply(1) + "\")", () -> ask.apply(you[0], stock.apply(1)), method.equals("traded") ? (Object) (long) right : (Object) right);
        });
    }

    private static Case lastShares() {
        return new Case("tryBuy", "Four threads want the last 100 shares", log -> log.call("tryBuy", "tryBuy(stock, 100, 100)  // once on each of 4 threads, again and again with a new stock", () -> {
            LostShares.Calls you = create();
            int most = 4000;
            AtomicInteger[] yes = new AtomicInteger[most];
            for (int i = 0; i < most; i++) yes[i] = new AtomicInteger();
            int turns = together(most, (t, turn) -> { if (you.tryBuy("STOCK " + turn, 100, 100)) yes[turn].incrementAndGet(); });
            if (turns < 0) return "nothing, the threads are stuck";
            for (int i = 0; i < turns; i++) {
                int got = yes[i].get(), p = you.position("STOCK " + i);
                if (got != 1) return String.format("true on %d threads, in try %,d", got, i + 1);
                if (p != 100) return String.format("true on 1 thread, but the position is %d, in try %,d", p, i + 1);
            }
            return "true on exactly 1 thread, every time";
        }, "true on exactly 1 thread, every time"));
    }
}
