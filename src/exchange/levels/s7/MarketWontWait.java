package exchange.levels.s7;

import desk.Order;
import exchange.core.Day;
import exchange.core.Day.Tone;
import exchange.core.Level;
import exchange.core.PlayerError;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

public final class MarketWontWait extends Level {
    @Override public String id() { return "7-1"; }
    @Override public String title() { return "A queue between threads"; }
    @Override public String problem() { return "While you deal with one order, forty more arrive and nobody is listening."; }
    @Override public List<String> skills() { return List.of("Thread", "BlockingQueue", "InterruptedException", "producer and consumer"); }
    @Override public List<String> files() { return List.of("Pipeline"); }

    @Override public String brief() {
        return """
            One thread reads orders from the market. Handling an order takes about 3 ms, because a risk server has to answer first. If the reading thread does that waiting itself, every order behind it is late. So the reading thread should only hand each order over, and a second thread should do the slow part.

            ## What to write
            Finish the class `Pipeline`. The game creates it, and one thread, the market thread, makes every call to it: `submit` once for each order, and then either `close` or `stopNow`, once. `failed` can be called at any time, also after `close`.

            ## Pipeline(Consumer<Order> handler)
            Starts one new thread, your worker, and returns. The handler is the slow part, and you don't write it. Your worker calls `handler.accept(order)`, and that returns when the order has been handled.

            ## void submit(Order order)
            Hands the order to the worker and returns right away, however many orders are still waiting. It must never call the handler itself.

            ## What the worker does
            1. It calls `handler.accept` once for each order, one at a time, in the order they were submitted.
            2. For some broken orders, `handler.accept` throws a `RuntimeException`. Add 1 to the count of failed orders, and carry on with the next one.
            3. While there is nothing to handle, it sleeps. It must not go round in a loop checking for work, because that keeps a processor busy.

            ## int failed()
            Returns how many times the handler has thrown so far.

            ## void close()
            The normal end of a day.
            1. The worker handles every order that was submitted.
            2. The worker thread ends.
            3. Only then does `close` return. If nothing is waiting, that's right away.

            ## List<Order> stopNow()
            The emergency stop.
            1. If the worker is handling an order, it may finish that one. It starts no other.
            2. The worker thread ends. If it was asleep, it has to wake up for that.
            3. Then `stopNow` returns the orders that the handler was never called for, oldest first. Returns an empty list if there are none.

            ## Example
            Every order takes 3 ms to handle.
            1. At 0 ms, the market thread submits orders 1, 2, and 3. All three calls return at once.
            2. From 0 to 3 ms, the worker handles order 1. Orders 2 and 3 wait.
            3. From 3 to 6 ms, it handles order 2. The handler throws at the end, so `failed()` is now 1.
            4. If the market thread calls `close()` at 4 ms, it returns just after 9 ms, when order 3 is done.
            5. If it calls `stopNow()` at 4 ms instead, that returns just after 6 ms, with a list holding order 3.

            ## You can rely on
            - No order is submitted after `close` or `stopNow`.
            - No order is null, and there are at most about 50 waiting.
            - The handler never throws an `InterruptedException`, and it finishes normally if its thread is interrupted.
            """;
    }

    @Override public List<String> hints() {
        return List.of(
            "You need something that one thread can put orders into while another takes them out, and that lets the second one sleep when it's empty. Java has a class for exactly that: `LinkedBlockingQueue`. `add` puts an order in without waiting. `take` waits, asleep, until there's one to take out.",
            "The worker is a method that calls `take` in a `while (true)` loop. Start it in the constructor with `worker = new Thread(this::work); worker.start();`. Calling `run()` instead of `start()` would run the loop on the market thread, forever.",
            "Catch the handler's `RuntimeException` inside the loop, so the loop goes on. Catch the `InterruptedException` from `take` outside the loop, so an interrupt ends it. Two threads use the count of failed orders, so make it an `AtomicInteger`.",
            "For `close`, put one special order in the queue that means \"go home\". It's behind all the real ones, so when the worker takes it out, everything else is done and it can return. Recognize it with `==`. Then `worker.join()` waits until the thread has ended.",
            "For `stopNow`, call `worker.interrupt()`. A thread asleep in `take()` wakes up with an `InterruptedException`, and a busy one gets it at its next `take()`. After `worker.join()`, whatever is still in the queue was never handled, and `queue.drainTo(list)` moves it into a list.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("q = queue.Queue()", "BlockingQueue<Order> q = new LinkedBlockingQueue<>();"),
            row("q.put(x)", "q.add(x);"),
            row("x = q.get()", "Order x = q.take();  // throws InterruptedException"),
            row("Thread(target=self.work).start()", "new Thread(this::work).start();"),
            row("t.join()", "t.join();  // throws InterruptedException"),
            row("handler(order)", "handler.accept(order);"),
            row("except ValueError as e:", "catch (IllegalArgumentException e) { ... }"));
    }

    @Override public Map<String, String> starter() {
        return Map.of("Pipeline", """
            import desk.*;
            import java.util.*;
            import java.util.concurrent.*;
            import java.util.concurrent.atomic.*;
            import java.util.function.Consumer;

            /** Takes orders in on one thread and handles them on another. */
            public class Pipeline {

                /** Starts one worker thread, which passes each order to handler.accept. */
                public Pipeline(Consumer<Order> handler) {
                }

                /** A new order. Returns at once, without waiting for the order to be handled. */
                public void submit(Order order) {
                }

                /** How many orders the handler threw an exception for. */
                public int failed() {
                    return 0;
                }

                /** No more orders are coming. Returns when every order is handled and the worker has ended. */
                public void close() {
                }

                /**
                 * Emergency stop. The order being handled may finish, but no other is started.
                 * Returns when the worker has ended, with the orders that were never handled, oldest first.
                 */
                public List<Order> stopNow() {
                    return List.of();
                }
            }
            """);
    }

    interface Calls {
        void submit(Order order);
        int failed();
        void close();
        List<Order> stopNow();
    }

    private static final int BURST = 40;

    @Override public List<exchange.core.Cases.Case> cases() { return PipelineTests.all(); }

    @Override public void play(Day day) {
        day.watch(false);
        Floor.catchCrashes();
        Day.Goal quick = day.goal("submit never keeps the market waiting");
        Day.Goal once = day.goal("Your worker handles every order once, in order");
        Day.Goal bad = day.goal("A broken order doesn't stop the ones behind it");
        Day.Goal idle = day.goal("The worker sleeps when there's nothing to do");
        Day.Goal closing = day.goal("close() finishes the queue and ends the worker");
        Day.Goal stopping = day.goal("stopNow() stops, and hands back the rest");
        try {
            normalDay(day, quick, once, bad, idle, closing);
            if (day.ok()) emergency(day, stopping);
        } catch (Floor.Stop e) {
            return;
        } catch (PlayerError e) {
            if (!(e.getCause() instanceof Work.BadOrder b)) throw e;
            bad.fail("The handler threw, because " + b.getMessage() + ", and the exception came out of submit into the thread that reads the market");
            return;
        }
        if (day.ok()) day.watch(true); // every thread has ended, so it's safe to look at the fields
    }

    private static long timed(Floor.Caller market, Day.Goal goal, String what, Runnable call) {
        return market.get(what, goal, () -> { long t = System.nanoTime(); call.run(); return System.nanoTime() - t; });
    }

    private static void normalDay(Day day, Day.Goal quick, Day.Goal once, Day.Goal bad, Day.Goal idle, Day.Goal closing) {
        Work work = new Work(2.5, 3.5);
        Floor.Caller market = new Floor.Caller(day);
        day.chart("Orders so far", Day.Unit.NUMBER, "arrived", "handled");
        day.event("You start the pipeline");
        Calls you = market.get("new Pipeline(handler)", once, () -> day.call(Calls.class, day.create("Pipeline", (Consumer<Order>) work)));
        List<Order> sent = new ArrayList<>();
        int broken = 0;

        for (int id = 1; id <= 8; id++) {
            boolean breaks = id == 4 || id == 6;
            Order o = Floor.order(id, "ACME", day.random);
            Order now = breaks ? o.withShares(0) : o;
            if (breaks) broken++;
            sent.add(now);
            day.event("Order " + id + ": " + Floor.show(now) + (breaks ? ", which makes the handler throw" : ""));
            day.led(breaks ? Tone.BAD : Tone.BUY, "ORDER " + id, breaks ? "BROKEN" : now.shares() + "");
            long took = timed(market, quick, "submit", () -> you.submit(now));
            day.point("arrived", id);
            day.line(Tone.PLAIN, "submit returned after " + Floor.ms(took));
            int want = id;
            boolean arrived = Floor.until(() -> work.done.size() >= want);
            Floor.crashes(bad);
            if (!arrived) { once.fail("Two seconds later, order " + id + " still hadn't been handled"); throw new Floor.Stop(); }
            Work.Done d = work.done.stream().skip(id - 1).findFirst().orElseThrow();
            day.point("handled", work.done.size());
            if (d.thread() == market.thread()) once.fail("The handler ran on the thread that called submit. It should run on your worker");
            else if (breaks) day.line(Tone.PLAIN, "The handler threw after " + Floor.ms(d.end() - d.start()) + ", on your thread \"" + d.thread().getName() + "\"");
            else day.line(Tone.DEAL, "Handled in " + Floor.ms(d.end() - d.start()) + " by your thread \"" + d.thread().getName() + "\"");
            once.expect(d.order().equals(now), "The handler got order " + d.order().id() + ", but the next one was order " + id);
            if (!day.ok()) return;
        }
        Floor.pause(5); // the last exception, if there was one, has been dealt with by now
        Floor.crashes(bad);

        day.event("The market is quiet for a tenth of a second");
        var threads = ManagementFactory.getThreadMXBean();
        long worker = work.done.peek().thread().threadId(), before = threads.getThreadCpuTime(worker);
        Floor.pause(100);
        double used = Math.max(0, threads.getThreadCpuTime(worker) - before) / 1e6;
        day.line(Tone.DIM, String.format("Your worker used the processor for %.1f of 100 ms", used));
        idle.expect(used <= 25, "It kept a processor busy while there was nothing to do");
        int failed = market.get("failed()", bad, you::failed);
        day.line(Tone.PLAIN, "failed() says " + failed);
        bad.expect(failed == broken, "The handler threw " + broken + " times so far");
        if (!day.ok()) return;

        Work.Sampler sampler = work.new Sampler();
        long total = 0, workTime = 0;
        for (int i = 1; i <= BURST; i++) {
            Order o = Floor.order(sent.size() + 1, "ACME", day.random);
            Order now = i == 20 ? o.withShares(0) : o;
            if (i == 20) broken++;
            int waiting = sent.size() - work.done.size();
            day.event("Order " + now.id() + " arrives while " + (waiting == 0 ? "nothing is" : waiting == 1 ? "1 is" : waiting + " are") + " waiting or being handled");
            day.led(Tone.BUY, "ORDER " + now.id(), waiting + " WAITING");
            sent.add(now);
            workTime += work.cost(now);
            long took = timed(market, quick, "submit", () -> you.submit(now));
            total += took;
            day.point("arrived", sent.size());
            day.point("handled", work.done.size());
            day.line(Tone.DIM, Floor.show(now) + ". submit returned after " + Floor.ms(took));
        }
        quick.expect(total < workTime / 3, "The market spent " + Floor.ms(total) + " of this rush waiting for submit to return");

        int left = sent.size() - work.done.size();
        day.event("Closing time, with " + left + " orders not finished");
        day.led(Tone.PLAIN, "CLOSING", left + " LEFT");
        Thread thread = work.done.peek().thread();
        long took = timed(market, closing, "close()", you::close);
        List<Long> ids = work.ids(), all = sent.stream().map(Order::id).toList();
        day.line(Tone.PLAIN, "close() returned after " + Floor.ms(took) + ", when " + ids.size() + " of " + all.size() + " orders had been handled");
        Floor.crashes(bad);
        closing.expect(ids.size() >= all.size(), "All " + all.size() + " should be handled before close() returns");
        closing.expect(Floor.ends(thread), "The worker thread was still alive after close()");
        day.point("arrived", all.size());
        day.point("handled", ids.size());
        for (int i = 0; i < Math.min(ids.size(), all.size()); i++) {
            if (ids.get(i).equals(all.get(i))) continue;
            once.fail("Order " + ids.get(i) + " was handled when it was order " + all.get(i) + "'s turn");
            break;
        }
        once.expect(ids.size() <= all.size(), "The handler was called " + ids.size() + " times for " + all.size() + " orders");
        long workers = work.done.stream().map(Work.Done::thread).distinct().count();
        once.expect(workers == 1, "Orders were handled by " + workers + " different threads. There should be one worker");
        int f = market.get("failed()", bad, you::failed);
        bad.expect(f == broken, "failed() says " + f + ", but the handler threw " + broken + " times");
        int every = Math.max(1, sampler.end() / 60);
        List<String> lanes = List.copyOf(sampler.lanes(every, 60).values());
        if (lanes.size() == 1) day.lanes("The rush and closing time", List.of("your worker"), lanes);
    }

    private static void emergency(Day day, Day.Goal stopping) {
        day.event("The next day, a second pipeline starts and gets 40 orders at once");
        Work work = new Work(2.5, 3.5);
        Floor.Caller market = new Floor.Caller(day);
        Calls you = market.get("new Pipeline(handler)", stopping, () -> day.call(Calls.class, day.createNamed("Pipeline 2", "Pipeline", (Consumer<Order>) work)));
        List<Order> sent = new ArrayList<>();
        for (int id = 1; id <= BURST; id++) sent.add(Floor.order(id, "NOVA", day.random));
        market.run("submit", stopping, () -> sent.forEach(you::submit));
        Floor.until(() -> work.done.size() >= 5);
        Floor.crashes(null);
        List<Long> all = sent.stream().map(Order::id).toList();

        int before = work.done.size();
        day.event("Something is wrong. Emergency stop, after " + before + " orders");
        day.led(Tone.BAD, "STOP", (BURST - before) + " LEFT");
        List<Order> back = market.get("stopNow()", stopping, you::stopNow);
        int began = work.started.get();
        boolean busy = !work.busy.isEmpty();
        Floor.pause(8);
        Floor.crashes(null);
        if (back == null) { stopping.fail("stopNow() returned null. With nothing left, return an empty list"); return; }
        List<Long> handled = work.ids();
        List<Long> given = back.stream().map(o -> o == null ? Long.valueOf(-1) : Long.valueOf(o.id())).toList();
        day.line(Tone.PLAIN, handled.size() + " orders were handled, and stopNow() handed back " + given.size());
        stopping.expect(!busy && began == work.started.get(), "Your worker was still handling orders after stopNow() returned");
        if (!stopping.expect(handled.size() < BURST / 2, "It kept working through the queue instead of stopping")) return;
        List<Long> should = all.subList(handled.size(), all.size()), lost = new ArrayList<>(all);
        lost.removeAll(handled);
        lost.removeAll(given);
        if (!lost.isEmpty()) stopping.fail("Order " + lost.getFirst() + " was never handled and never handed back" + (lost.size() > 1 ? ", and neither were " + (lost.size() - 1) + " more" : ""));
        else stopping.expect(given.equals(should), "It should hand back orders " + should.getFirst() + " to " + should.getLast() + ", oldest first, but it gave " + given);
        stopping.expect(Floor.ends(work.done.peek().thread()), "The worker thread was still alive after stopNow()");
        if (!day.ok()) return;

        day.event("Another emergency stop, with nothing to do");
        day.led(Tone.BAD, "STOP", "0 LEFT");
        Floor.Caller other = new Floor.Caller(day);
        Calls empty = other.get("new Pipeline(handler)", stopping, () -> day.call(Calls.class, day.createNamed("Pipeline 3", "Pipeline", (Consumer<Order>) new Work(1, 1))));
        day.unwatch("Pipeline 3");
        Floor.pause(5); // now the worker is asleep, waiting for its first order
        List<Order> none = other.get("stopNow()", stopping, empty::stopNow);
        Floor.crashes(null);
        if (stopping.expect(none != null && none.isEmpty(), "There were no orders, so stopNow() should return an empty list"))
            day.line(Tone.DEAL, "The sleeping worker woke up and ended");
    }
}
