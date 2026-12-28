package exchange.levels.s7;

import desk.Order;
import exchange.core.Cases.Case;
import java.util.List;
import java.util.function.Consumer;

/** The small tests for each method of Pipeline. */
final class PipelineTests {
    private PipelineTests() {}

    interface Calls {
        void submit(Order order);
        int failed();
        void close();
        List<Order> stopNow();
    }

    /** One pipeline, with short names for what a market thread does. */
    private record Desk(Bench<Calls> b, Calls you) {
        void submit(long... ids) throws Exception { for (long id : ids) send(good(id), ""); }
        void broken(long id) throws Exception { send(good(id).withShares(0), "the handler throws"); }
        private void send(Order o, String note) throws Exception { b.submit(o, note, () -> you.submit(o)); }

        /** Waits for the right count first, because the worker may still be adding to it. */
        void failed(int right) throws Exception {
            b.check("failed", "failed()", () -> { b.until(() -> you.failed() == right); return you.failed(); }, right);
        }
        void close(long... ids) throws Exception { b.close(false, you::close, ids); }

        /** The worker must be busy with the first order, or there may be nobody to finish it. */
        void busy(long id) throws Exception {
            b.check("submit", "the orders the worker has started", () -> { b.until(() -> !b.started.isEmpty()); return Bench.ids(b.started); }, "[" + id + "]");
        }
        void stopNow(long... left) throws Exception {
            b.check("stopNow", "stopNow()", () -> b.whileHeld(() -> { List<Order> back = you.stopNow(); return back == null ? null : name(back); }), name(java.util.Arrays.stream(left).mapToObj(Desk::good).toList()));
        }
        private static String name(List<Order> all) { return all.stream().map(o -> o == null ? "null" : "order " + o.id()).toList().toString(); }
        void asleep() throws Exception {
            b.check("submit", "the worker, when nothing is left to do", () -> {
                int[] seen = {0};
                return b.until(() -> b.threads.stream().allMatch(t -> switch (t.getState()) { case WAITING, TIMED_WAITING -> true; default -> false; }) ? ++seen[0] >= 3 : (seen[0] = 0) > 0)
                    ? "asleep" : "keeps running";
            }, "asleep");
        }
        private static Order good(long id) { return Bench.order(id, "ACME"); }
    }

    private interface Steps { void run(Desk d) throws Exception; }

    private static Case test(String method, String name, Steps steps) { return make(method, name, false, steps); }
    /** The handler doesn't finish any order until close or stopNow is waiting. */
    private static Case held(String method, String name, Steps steps) { return make(method, name, true, steps); }
    private static Case make(String method, String name, boolean held, Steps steps) {
        return Bench.test(method, name, held, Calls.class, "new Pipeline(handler)", b -> new Object[] {(Consumer<Order>) b}, (b, you) -> steps.run(new Desk(b, you)));
    }

    static List<Case> all() {
        return List.of(
            test("submit", "One order reaches the handler", d -> { d.submit(1); d.b.handled(1); }),
            test("submit", "First come, first served", d -> { d.submit(1, 2, 3, 4, 5); d.b.handled(1, 2, 3, 4, 5); }),
            held("submit", "The handler is still busy with the first order", d -> { d.submit(1); d.busy(1); d.submit(2, 3); }),
            test("submit", "One worker handles everything", d -> {
                d.submit(1, 2, 3);
                d.b.handled(1, 2, 3);
                d.b.check("submit", "the number of threads that handled them", d.b.threads::size, 1);
            }),
            test("submit", "A broken order doesn't stop the next one", d -> { d.submit(1); d.broken(2); d.submit(3); d.b.handled(1, 2, 3); }),
            test("submit", "The worker sleeps when there's nothing to do", d -> { d.submit(1); d.b.handled(1); d.asleep(); }),
            test("submit", "A sleeping worker wakes up for an order", d -> { d.submit(1); d.b.handled(1); d.asleep(); d.submit(2); d.b.handled(1, 2); }),
            test("failed", "0 before the first order", d -> d.failed(0)),
            test("failed", "0 when all goes well", d -> { d.submit(1, 2); d.b.handled(1, 2); d.failed(0); }),
            test("failed", "One broken order", d -> { d.broken(1); d.failed(1); }),
            test("failed", "Only broken orders count", d -> { d.broken(1); d.submit(2); d.broken(3); d.submit(4); d.b.handled(1, 2, 3, 4); d.failed(2); }),
            test("failed", "After the end of the day", d -> { d.submit(1); d.broken(2); d.close(1, 2); d.failed(1); }),
            test("close", "Nothing was ever submitted", d -> d.close()),
            test("close", "Everything is done already", d -> { d.submit(1); d.b.handled(1); d.close(1); }),
            held("close", "The last order isn't finished yet", d -> { d.submit(1); d.busy(1); d.close(1); }),
            held("close", "Waiting orders are handled first", d -> { d.submit(1, 2, 3, 4); d.close(1, 2, 3, 4); }),
            held("close", "A broken order is waiting too", d -> { d.submit(1); d.broken(2); d.submit(3); d.close(1, 2, 3); }),
            test("close", "The worker thread ends", d -> { d.submit(1); d.close(1); d.b.ended("the worker thread"); }),
            test("stopNow", "Nothing was ever submitted", d -> d.stopNow()),
            test("stopNow", "A sleeping worker has to end too", d -> { d.submit(1); d.b.handled(1); d.asleep(); d.stopNow(); d.b.ended("the worker thread"); }),
            held("stopNow", "The order being handled may finish", d -> { d.submit(1); d.busy(1); d.stopNow(); d.b.handled(1); }),
            held("stopNow", "The rest comes back, oldest first", d -> { d.submit(1); d.busy(1); d.submit(2, 3, 4); d.stopNow(2, 3, 4); d.b.handled(1); }),
            held("stopNow", "The order being handled is broken", d -> { d.broken(1); d.busy(1); d.submit(2, 3); d.stopNow(2, 3); d.failed(1); }));
    }
}
