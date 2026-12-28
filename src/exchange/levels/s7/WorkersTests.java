package exchange.levels.s7;

import desk.Order;
import exchange.core.Cases.Case;
import java.util.List;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;

/** The small tests for each method of Workers. How stocks are divided is up to the player, so no case depends on it. */
final class WorkersTests {
    private WorkersTests() {}

    /** The same names as in the day, so whoever divides these well there also does here. */
    private static final String[] STOCKS = {"ACME", "NOVA", "UMBRA", "COBALT", "WILLOW", "VELVET", "SUMMIT", "JUNIPER"};

    interface Calls {
        void submit(Order order);
        void close();
    }

    private record Desk(Bench<Calls> b, Calls you) {
        void submit(long id, String stock) throws Exception { Order o = Bench.order(id, stock); b.submit(o, "", () -> you.submit(o)); }
        void eight() throws Exception { for (int i = 0; i < 8; i++) submit(i + 1, STOCKS[i]); }
        void close(long... ids) throws Exception { b.close(true, you::close, ids); }

        /** Nothing else may start while order 1 isn't finished. Wrong code gets a moment to do so, and right code never does. */
        void onlyFirst() throws Exception {
            b.check("submit", "the orders started while order 1 isn't finished", () -> {
                b.until(() -> !b.started.isEmpty());
                for (long end = System.nanoTime() + 100_000_000; b.started.size() < 2 && System.nanoTime() < end; ) LockSupport.parkNanos(100_000);
                return Bench.ids(b.started);
            }, "[1]");
        }
        void allHandled() throws Exception {
            b.check("submit", "the orders handled, sorted", () -> {
                b.until(() -> b.done.size() >= 8);
                return Bench.ids(b.done.stream().sorted(java.util.Comparator.comparingLong(Order::id)).toList());
            }, "[1, 2, 3, 4, 5, 6, 7, 8]");
        }
    }

    private interface Steps { void run(Desk d) throws Exception; }

    private static Case test(String method, String name, int count, boolean held, Steps steps) {
        return Bench.test(method, name + (count == 1 ? ", with 1 worker" : ", with " + count + " workers"), held, Calls.class, "new Workers(" + count + ", handler)", b -> new Object[] {count, (Consumer<Order>) b}, (b, you) -> steps.run(new Desk(b, you)));
    }

    static List<Case> all() {
        return List.of(
            test("submit", "One order", 2, false, d -> { d.submit(1, "ACME"); d.b.handled(1); }),
            test("submit", "The handler is still busy", 1, true, d -> { d.submit(1, "ACME"); d.onlyFirst(); d.submit(2, "NOVA"); d.submit(3, "ACME"); }),
            test("submit", "Eight different stocks", 3, false, d -> { d.eight(); d.allHandled(); }),
            test("submit", "One stock, one order at a time", 2, true, d -> {
                d.submit(1, "ACME"); d.submit(2, "ACME"); d.submit(3, "ACME");
                d.onlyFirst();
                d.b.open();
                d.b.handled(1, 2, 3);
            }),
            test("submit", "Different stocks at the same time", 4, true, d -> {
                d.eight();
                d.b.check("submit", "orders being handled at the same time", () -> d.b.until(() -> d.b.busy.get() >= 2) ? "2 or more" : d.b.busy.get(), "2 or more");
            }),
            test("submit", "No extra threads", 2, false, d -> {
                d.eight();
                d.allHandled();
                d.b.check("submit", "the number of threads that handled them", () -> d.b.threads.size() <= 2 ? "2 at most" : d.b.threads.size(), "2 at most");
            }),
            test("close", "Nothing was submitted", 2, false, d -> d.close()),
            test("close", "The last order isn't finished yet", 2, true, d -> { d.submit(1, "ACME"); d.close(1); }),
            test("close", "Waiting orders are handled first", 2, true, d -> {
                d.submit(1, "ACME"); d.submit(2, "NOVA"); d.submit(3, "ACME"); d.submit(4, "UMBRA");
                d.close(1, 2, 3, 4);
            }),
            test("close", "All worker threads end", 4, false, d -> {
                d.submit(1, "ACME"); d.submit(2, "NOVA"); d.submit(3, "UMBRA");
                d.close(1, 2, 3);
                d.b.ended("the worker threads");
            }));
    }
}
