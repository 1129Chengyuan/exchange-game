package exchange.levels.s7;

import desk.Order;
import exchange.core.Day;
import exchange.core.Day.Tone;
import exchange.core.Level;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;

public final class WorkerPerStock extends Level {
    @Override public String id() { return "7-3"; }
    @Override public String title() { return "One worker per stock"; }
    @Override public String problem() { return "One worker is too slow, and four of them get the orders in the wrong sequence."; }
    @Override public List<String> skills() { return List.of("worker threads", "hashCode", "Math.floorMod", "locks and waiting"); }
    @Override public List<String> files() { return List.of("Workers", "Pipeline"); }

    @Override public String brief() {
        return """
            One worker handles one order at a time, and each takes a few milliseconds. More workers would get through them sooner. But orders for the same stock must be handled in the order they arrived: if you buy 500 ACME and then sell them, doing the sale first means selling shares you don't have.

            ## What to write
            Finish the class `Workers`. The game creates it, and one thread, the market thread, makes every call to it: `submit` once for each order, then `close` once. Your `Pipeline` is open beside it, and you can use it.

            ## Workers(int count, Consumer<Order> handler)
            Starts `count` worker threads and returns. Never use more threads than that to handle orders, even if there are more stocks than workers. As before, `handler.accept(order)` handles one order and returns when it's done.

            ## void submit(Order order)
            Hands the order to one of the workers and returns right away, however many orders are waiting. It must never call the handler itself.

            ## What the workers do
            1. Each order is handled exactly once, on a worker thread.
            2. Two orders for the same stock are never handled at the same time, and always in the order they were submitted.
            3. Orders for different stocks can be handled at the same time, in any order.

            ## void close()
            1. The workers handle every order that was submitted.
            2. All worker threads end.
            3. Only then does `close` return.

            ## How fast
            In the rush, 64 orders for 8 stocks arrive at once, for 4 workers. You must finish at least 1.4 times as fast as handling one order at a time. How the 8 stocks are divided over the workers is up to you, as long as it reaches that.

            ## Example
            Two workers, and every order takes 3 ms.
            1. At 0 ms, the market thread submits order 1 for ACME, order 2 for ACME, and order 3 for NOVA.
            2. From 0 to 3 ms, one worker handles order 1. If NOVA belongs to the other worker, order 3 is handled at the same time.
            3. Order 2 waits, even if the other worker has nothing to do, because order 1 is for the same stock and isn't finished.
            4. From 3 to 6 ms, order 2 is handled. A `close()` called at 1 ms returns just after 6 ms.

            ## What you'll see
            The game shows what each thread was doing: running, waiting for a lock, or idle. For comparison, it first runs four threads that share one big lock. They're always in the right order, and three of them are always waiting.

            ## You can rely on
            - `count` is at least 1.
            - There are 8 stocks, but you don't know their names in advance.
            - The handler never throws in this level.
            - No order is submitted after `close`.
            """;
    }

    @Override public List<String> hints() {
        return List.of(
            "If all orders for one stock go to the same worker, and that worker handles them one at a time in the order they arrive, rule 2 is always true and you need no locks. A `Pipeline` is exactly such a worker.",
            "So keep a list or an array of `count` pipelines. `submit` picks one and passes the order on. The pick must always be the same for the same stock.",
            "You could remember which stock went where in a map. Simpler: turn the name into a number that's always the same, `order.stock().hashCode()`, and bring it into the range 0 to `count - 1`.",
            "`hashCode()` can be negative, and in Java `-7 % 4` is -3, not 1 as in Python. `Math.floorMod(-7, 4)` gives 1.",
            "`close` calls `close()` on every pipeline. Each call waits for one worker, and the others keep working meanwhile.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("hash(s) % n", "Math.floorMod(s.hashCode(), n)"),
            row("[None] * n", "new Pipeline[n]"),
            row("[Pipeline(h) for _ in range(n)]", "for (int i = 0; i < n; i++) list.add(new Pipeline(h));"),
            row("for w in workers: w.close()", "workers.forEach(Pipeline::close);"));
    }

    @Override public Map<String, String> starter() {
        return Map.of("Workers", """
            import desk.*;
            import java.util.*;
            import java.util.concurrent.*;
            import java.util.function.Consumer;

            /** Several workers. Orders for one stock stay in sequence, and different stocks run at the same time. */
            public class Workers {

                /** Starts count worker threads, at least 1. They pass each order to handler.accept. */
                public Workers(int count, Consumer<Order> handler) {
                }

                /** A new order. Returns at once. Only one thread ever calls this. */
                public void submit(Order order) {
                }

                /** No more orders are coming. Returns when every order is handled and all workers have ended. */
                public void close() {
                }
            }
            """);
    }

    interface Calls {
        void submit(Order order);
        void close();
    }

    /** Routed by hashCode these are two stocks for each of four workers. Half the hash codes are negative. */
    private static final String[] STOCKS = {"ACME", "NOVA", "UMBRA", "COBALT", "WILLOW", "VELVET", "SUMMIT", "JUNIPER"};
    private static final int COUNT = 4, RUSH = 64;

    @Override public List<exchange.core.Cases.Case> cases() { return WorkersTests.all(); }

    @Override public void play(Day day) {
        day.watch(false);
        Floor.catchCrashes();
        Day.Goal all = day.goal("Every order is handled once, before close() returns");
        Day.Goal sequence = day.goal("Orders for one stock are never out of sequence");
        Day.Goal threads = day.goal("No more than four workers, and submit doesn't wait");
        try {
            Work work = new Work(1, 4);
            Floor.Caller market = new Floor.Caller(day);
            day.event("You start four workers");
            Calls you = market.get("new Workers(4, handler)", all, () -> day.call(Calls.class, day.create("Workers", COUNT, (Consumer<Order>) work)));
            oneByOne(day, you, market, work, all, threads);
            if (day.ok()) rush(day, you, market, work, all, sequence, threads);
        } catch (Floor.Stop e) {
            // The reason is in the log.
        }
    }

    private static void oneByOne(Day day, Calls you, Floor.Caller market, Work work, Day.Goal all, Day.Goal threads) {
        for (int id = 1; id <= 10; id++) {
            Order now = Floor.order(id, STOCKS[id <= 8 ? id - 1 : day.random.nextInt(8)], day.random);
            day.event("Order " + id + ": " + Floor.show(now));
            day.led(side(now), now.stock(), now.shares() + "");
            market.run("submit", threads, () -> you.submit(now));
            int want = id;
            boolean arrived = Floor.until(() -> work.done.size() >= want);
            Floor.crashes(null);
            if (!arrived) { all.fail("Two seconds later, order " + id + " still hadn't been handled"); throw new Floor.Stop(); }
            Work.Done d = work.done.stream().skip(id - 1).findFirst().orElseThrow();
            if (d.thread() == market.thread()) threads.fail("The handler ran on the thread that called submit. It should run on a worker");
            else day.line(Tone.DEAL, "Handled by your thread \"" + d.thread().getName() + "\", number " + d.thread().threadId());
            if (!all.expect(d.order().equals(now), "The handler got order " + d.order().id() + " instead of order " + id)) throw new Floor.Stop();
            if (threads.failed()) return;
        }
    }

    private static void rush(Day day, Calls you, Floor.Caller market, Work work, Day.Goal all, Day.Goal sequence, Day.Goal threads) {
        List<String> stocks = new ArrayList<>();
        for (int i = 0; i < RUSH; i++) stocks.add(STOCKS[i % STOCKS.length]);
        Collections.shuffle(stocks, day.random);
        List<Order> orders = new ArrayList<>();
        for (int i = 0; i < RUSH; i++) orders.add(Floor.order(11 + i, stocks.get(i), day.random));

        day.event("For comparison: 64 orders, four threads, and one big lock");
        Work locked = new Work(1, 4);
        Work.Sampler lockedLanes = locked.new Sampler();
        double slow = oneBigLock(locked, orders);
        int samples = lockedLanes.end(), every = Math.max(1, (samples + 59) / 60);
        day.lanes("One big lock", List.of("thread 1", "thread 2", "thread 3", "thread 4"), List.copyOf(lockedLanes.lanes(every, 60).values()));
        day.line(Tone.FACT, "All done after " + Floor.ms(slow) + ". Only the thread holding the lock could work");

        int before = work.done.size();
        day.event("The same 64 orders arrive for your workers, all at once");
        day.led(Tone.BUY, "RUSH", RUSH + " ORDERS");
        Work.Sampler sampler = work.new Sampler();
        long from = System.nanoTime();
        long submits = market.get("submit", threads, () -> { long t = System.nanoTime(); orders.forEach(you::submit); return System.nanoTime() - t; });
        market.run("close()", all, you::close);
        double took = System.nanoTime() - from;
        int finished = work.done.size();
        boolean stillBusy = !work.busy.isEmpty();
        sampler.end();
        Floor.pause(5);
        Floor.crashes(null);
        day.line(Tone.PLAIN, "submit took " + Floor.ms(submits) + " for all of them. close() returned after " + Floor.ms(took));
        long workTime = orders.stream().mapToLong(work::cost).sum();
        threads.expect(submits < workTime / 3, "The market had to wait " + Floor.ms(submits) + " for submit to return");
        all.expect(!stillBusy && finished == before + RUSH, "close() returned when " + Math.min(RUSH, finished - before) + " of " + RUSH + " orders had been handled");

        Map<Thread, Integer> numbers = new HashMap<>();
        work.done.forEach(d -> numbers.putIfAbsent(d.thread(), numbers.size() + 1));
        List<Work.Done> rush = work.done.stream().skip(before).sorted(Comparator.comparingLong(Work.Done::start)).toList();
        replay(day, orders, rush, numbers, from, all, sequence);

        day.event("The rush is over");
        threads.expect(numbers.size() <= COUNT, numbers.size() + " different threads handled orders. There should be at most " + COUNT);
        boolean ended = numbers.keySet().stream().allMatch(Floor::ends);
        all.expect(ended, "Some worker threads were still alive after close()");
        List<String> names = new ArrayList<>(), states = new ArrayList<>();
        sampler.lanes(every, 60).entrySet().stream().sorted(Comparator.comparingInt(e -> numbers.getOrDefault(e.getKey(), 99))).limit(8)
            .forEach(e -> { names.add("worker " + numbers.getOrDefault(e.getKey(), 0)); states.add(e.getValue()); });
        day.lanes("Your workers", names, states);
        // Against the time the orders need, not the lock's stopwatch time: a busy laptop can't stretch it, so one worker never gets above 1.
        double times = workTime / took;
        day.line(Tone.FACT, String.format("One at a time, these orders need %s. Yours took %s, which is %.1f times as fast", Floor.ms(workTime), Floor.ms(took), times));
        day.led(Tone.DEAL, "SPEED", String.format("%.1f X", times));
        if (day.seed != 1 || !day.ok()) return;
        Day.Goal fast = day.goal("At least 1.4 times as fast as one order at a time");
        fast.expect(times >= 1.4, String.format("It was %.1f times as fast", times));
        day.score("Times as fast as one at a time", times, Day.Unit.NUMBER, false, 1.4, 2, 2.6);
    }

    /** Tells what happened during the rush, one order at a time, and finds orders that jumped ahead. */
    private static void replay(Day day, List<Order> orders, List<Work.Done> rush, Map<Thread, Integer> numbers, long from, Day.Goal all, Day.Goal sequence) {
        Map<String, List<Order>> waiting = new HashMap<>();
        for (Order o : orders) waiting.computeIfAbsent(o.stock(), k -> new ArrayList<>()).add(o);
        Map<String, Work.Done> last = new HashMap<>();
        for (Work.Done d : rush) {
            Order o = d.order();
            int w = numbers.get(d.thread());
            day.event("Worker " + w + " starts order " + o.id() + ", " + Floor.show(o));
            day.led(side(o), o.stock(), "WORKER " + w);
            day.line(Tone.DIM, Floor.ms(d.start() - from) + " into the rush, and it took " + Floor.ms(d.end() - d.start()));
            List<Order> queue = waiting.getOrDefault(o.stock(), List.of());
            if (!queue.contains(o)) { all.fail("Order " + o.id() + " was handled twice"); continue; }
            if (!queue.getFirst().equals(o)) sequence.fail("Order " + queue.getFirst().id() + " for " + o.stock() + " came first and hadn't started yet");
            Work.Done previous = last.get(o.stock());
            if (previous != null && previous.end() > d.start()) sequence.fail("Order " + previous.order().id() + " for " + o.stock() + " wasn't finished yet");
            queue.remove(o);
            last.put(o.stock(), d);
        }
        waiting.values().stream().flatMap(List::stream).findFirst().ifPresent(o -> all.fail("Order " + o.id() + " for " + o.stock() + " was never handled"));
    }

    private static Tone side(Order o) { return o.side() == desk.Side.BUY ? Tone.BUY : Tone.SELL; }

    /** What the player is measured against. Returns nanoseconds. */
    private static double oneBigLock(Work work, List<Order> orders) {
        var queue = new LinkedBlockingQueue<>(orders);
        ReentrantLock lock = new ReentrantLock(true);
        List<Thread> all = new ArrayList<>();
        for (int i = 0; i < COUNT; i++) {
            Thread t = new Thread(() -> {
                while (true) {
                    lock.lock();
                    try {
                        Order o = queue.poll();
                        if (o == null) return;
                        work.accept(o);
                    } finally { lock.unlock(); }
                }
            }, "one lock " + (i + 1));
            t.setDaemon(true);
            work.watch(t);
            all.add(t);
        }
        long from = System.nanoTime();
        all.forEach(Thread::start);
        for (Thread t : all) try { t.join(); } catch (InterruptedException e) { throw new IllegalStateException(e); }
        return System.nanoTime() - from;
    }
}
