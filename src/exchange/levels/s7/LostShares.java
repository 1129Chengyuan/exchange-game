package exchange.levels.s7;

import exchange.core.Day;
import exchange.core.Day.Tone;
import exchange.core.Level;
import exchange.core.PlayerError;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.TreeMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

public final class LostShares extends Level {
    @Override public String id() { return "7-2"; }
    @Override public String title() { return "Shared data"; }
    @Override public String problem() { return "Four threads count the same trades, and the totals come out wrong."; }
    @Override public List<String> skills() { return List.of("race conditions", "synchronized", "thread-safe classes"); }
    @Override public List<String> files() { return List.of("Positions"); }
    @Override public int limitSeconds() { return 10; }

    /** One call in the brief's example. The day opens with the same calls. */
    private record Step(String method, String stock, int n, int limit, String note) {
        String text() {
            return switch (method) {
                case "add" -> "add(\"" + stock + "\", " + n + ")";
                case "tryBuy" -> "tryBuy(\"" + stock + "\", " + n + ", " + limit + ")";
                case "position" -> "position(\"" + stock + "\")";
                default -> "traded()";
            };
        }
    }

    private static final List<Step> EXAMPLE = List.of(
        new Step("add", "ACME", 300, 0, "We bought 300."),
        new Step("add", "ACME", -200, 0, "We sold 200."),
        new Step("position", "ACME", 0, 0, "300 - 200."),
        new Step("traded", "", 0, 0, "300 + 200. Buying and selling both count."),
        new Step("tryBuy", "ACME", 300, 400, "The position becomes 400, which is exactly the limit."),
        new Step("tryBuy", "ACME", 100, 400, "It would become 500, so nothing changes."),
        new Step("traded", "", 0, 0, "The 300 that were bought are added. The refused 100 aren't."),
        new Step("position", "PINE", 0, 0, "Never traded."));

    /** The right answers, for one thread. */
    private static final class Reference implements Calls {
        private final Map<String, Integer> have = new HashMap<>();
        private long traded;
        @Override public void add(String stock, int change) { have.merge(stock, change, Integer::sum); traded += Math.abs(change); }
        @Override public int position(String stock) { return have.getOrDefault(stock, 0); }
        @Override public long traded() { return traded; }
        @Override public boolean tryBuy(String stock, int shares, int limit) {
            if (position(stock) + shares > limit) return false;
            add(stock, shares);
            return true;
        }
    }

    private static Object ask(Calls c, Step s) {
        return switch (s.method) {
            case "add" -> { c.add(s.stock, s.n); yield null; }
            case "tryBuy" -> c.tryBuy(s.stock, s.n, s.limit);
            case "position" -> c.position(s.stock);
            default -> c.traded();
        };
    }

    private static String example() {
        Reference ref = new Reference();
        StringBuilder out = new StringBuilder("```example");
        for (Step s : EXAMPLE) {
            Object result = ask(ref, s);
            out.append("\n").append(s.text()).append("\n").append(result == null ? "" : "=> " + result + "\n").append(s.note).append("\n");
        }
        return out.append("```").toString();
    }

    @Override public String brief() {
        return """
            Several threads now handle trades at the same time, and they all update the same positions. A position is how many shares of a stock we own. It's below 0 if we sold shares we don't have.

            Even `total = total + 100` is three steps: read, add, write. If two threads both read 500, both write 600, and 100 shares are gone. That's a race condition: the result depends on which thread gets there first.

            ## What to write
            Finish the class `Positions`. The game creates one object and shares it between four threads. Any of them can call any method at any moment, also while another thread is in the middle of one. The class has to remember the position of every stock, and the number of shares ever traded.

            ## void add(String stock, int change)
            Adds `change` to the stock's position. `change` is above 0 when we bought and below 0 when we sold. A stock we've never traded starts at 0.

            ## int position(String stock)
            Returns the stock's position now. Returns 0 for a stock we've never traded.

            ## long traded()
            Returns how many shares were ever traded, in all stocks together. Buying 300 and then selling 200 makes 500. It counts shares from `add`, and from every `tryBuy` that returned `true`.

            ## boolean tryBuy(String stock, int shares, int limit)
            1. If the position plus `shares` is less than or equal to `limit`, add `shares` to the position and return `true`.
            2. Otherwise change nothing and return `false`.

            The check and the change must act as one step. If the position is 0 and two threads both call `tryBuy("ACME", 100, 100)`, exactly one of them may get `true`.

            ## What must be true with four threads
            - No change is ever lost. When all threads are done, every position and `traded()` are the same as if the calls had been made one after another.
            - `tryBuy` never takes a position above `limit`.

            ## Example
            This is with one thread, and the day opens with the same calls.

            %s

            ## What the game does
            1. First about 25 calls from one thread, so you can check the plain logic in the log.
            2. Then 12 rounds in which four threads call `add` 5,000 times each.
            3. Then 6 races, each repeated 1,000 times, in which four threads fight over the last 100 shares.

            A race doesn't show up every time. The game repeats each test to catch one, but passing is not proof. Proof is being able to say, for every field, why two threads can't get in each other's way.

            ## You can rely on
            - `shares` in `tryBuy` is always above 0, and `stock` is never null.
            - Positions fit in an `int`.
            """.formatted(example());
    }

    @Override public List<String> hints() {
        return List.of(
            "Write it for one thread first, with a `HashMap` and a `long`. Then ask of every line that touches them: what if another thread runs between reading and writing?",
            "The simple cure is `synchronized` on every method that touches the fields. Then only one thread at a time is inside any of them. Leaving it off one method, even one that only reads, breaks the promise for all of them. This is enough to pass.",
            "The faster way lets different stocks change at the same time: a `ConcurrentHashMap`. `map.merge(stock, change, Integer::sum)` reads, adds, and writes in one step. A separate `get` and `put` don't become one step just because the map is concurrent.",
            "`LongAdder` is a counter made for many threads: `traded.add(n)` and `traded.sum()`. A plain `long` loses updates, and `volatile` doesn't help, because `+=` still has separate steps.",
            "For `tryBuy` with a `ConcurrentHashMap`, do the check inside `map.compute(stock, (k, old) -> ...)`, which holds that stock until your function returns. `old` is null for a new stock. A lambda can't change a local variable, so let a one-element `boolean[]` carry the answer out.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("with self.lock:", "synchronized (this) { ... }"),
            row("d[k] = d.get(k, 0) + n", "map.merge(k, n, Integer::sum);"),
            row("d.get(k, 0)", "map.getOrDefault(k, 0)"),
            row("d[k] = f(d.get(k))", "map.compute(k, (key, old) -> ...);  // old is null if missing"),
            row("abs(n)", "Math.abs(n)"));
    }

    @Override public Map<String, String> starter() {
        return Map.of("Positions", """
            import java.util.*;
            import java.util.concurrent.*;
            import java.util.concurrent.atomic.*;

            /** How many shares we own of each stock. Any thread can call any method at any time. */
            public class Positions {

                /** Changes a position. A negative change means we sold. */
                public void add(String stock, int change) {
                }

                /** Shares we own now: below zero if we owe some, and 0 for a stock we never traded. */
                public int position(String stock) {
                    return 0;
                }

                /** All shares ever traded, by add and tryBuy. Buys and sells both count as positive numbers. */
                public long traded() {
                    return 0;
                }

                /**
                 * Buys the shares if the position would then be at most limit, and returns true.
                 * Otherwise returns false and changes nothing.
                 */
                public boolean tryBuy(String stock, int shares, int limit) {
                    return false;
                }
            }
            """);
    }

    interface Calls {
        void add(String stock, int change);
        int position(String stock);
        long traded();
        boolean tryBuy(String stock, int shares, int limit);
    }

    private static final int THREADS = 4;

    @Override public List<exchange.core.Cases.Case> cases() { return PositionsTests.all(); }

    @Override public void play(Day day) {
        Floor.catchCrashes();
        Day.Goal alone = day.goal("Right with one thread");
        Day.Goal lost = day.goal("No shares go missing with four threads");
        Day.Goal limit = day.goal("Nobody buys past the limit");
        Calls you = day.call(Calls.class, day.create("Positions"));
        oneThread(day, you, alone);
        if (!day.ok()) return;
        day.event("Now four threads at once");
        day.line(Tone.DIM, "The rounds below start from empty positions");
        day.watch(false);
        day.mute(true);
        try {
            for (int round = 1; round <= 12; round++) fills(day, round, lost);
            if (day.ok()) for (int round = 1; round <= 6; round++) lastShares(day, round, limit);
            if (day.ok()) {
                day.event("The day is over");
                day.line(Tone.FACT, "No race showed up in this run. Can you say why none ever could?");
            }
        } catch (Floor.Stop e) {
            // The reason is in the log.
        } finally {
            day.mute(false);
        }
    }

    private static void oneThread(Day day, Calls you, Day.Goal alone) {
        Reference ref = new Reference();
        for (Step s : EXAMPLE) {
            day.event(s.text());
            Object got = ask(you, s), want = ask(ref, s);
            if (want == null) day.line(Tone.DIM, s.n > 0 ? "We bought " + s.n : "We sold " + -s.n);
            else {
                day.line(Tone.PLAIN, "Your code returns " + got);
                alone.expect(want.equals(got), "It should be " + want);
            }
            day.led(Tone.PLAIN, s.method.toUpperCase(), want == null ? "" + s.n : "" + got);
        }
        if (alone.failed()) return;
        Map<String, Integer> right = ref.have;
        long traded = ref.traded;
        String[] stocks = {"ACME", "NOVA", "UMBRA"};
        for (int i = 0; i < 18; i++) {
            String s = stocks[day.random.nextInt(3)];
            int had = right.getOrDefault(s, 0), n = 100 * day.random.nextInt(1, 6);
            if (i % 3 == 2) {
                int max = had + 100 * day.random.nextInt(0, 6);
                boolean ok = had + n <= max;
                day.event("Try to buy " + n + " " + s + ", owning at most " + max);
                day.led(ok ? Tone.BUY : Tone.DIM, "TRY " + s, n + "");
                boolean said = you.tryBuy(s, n, max);
                day.line(said ? Tone.DEAL : Tone.DIM, said ? "Your code bought them" : "Your code said no");
                alone.expect(said == ok, "We own " + had + ", so " + n + " more makes " + (had + n) + ". tryBuy should return " + ok);
                if (ok) { right.put(s, had + n); traded += n; }
            } else {
                boolean buy = day.random.nextInt(3) > 0;
                day.event((buy ? "We bought " : "We sold ") + n + " " + s);
                day.led(buy ? Tone.BUY : Tone.SELL, (buy ? "BUY " : "SELL ") + s, n + "");
                you.add(s, buy ? n : -n);
                right.put(s, had + (buy ? n : -n));
                traded += n;
            }
            int p = you.position(s), want = right.getOrDefault(s, 0);
            long t = you.traded();
            day.line(Tone.PLAIN, "You say we own " + p + " " + s + ", and " + t + " shares have traded");
            alone.expect(p == want, "We own " + want + " " + s);
            alone.expect(t == traded, traded + " shares have traded");
            if (alone.failed()) return;
        }
        alone.expect(you.position("PINE") == 0, "We never traded PINE, so its position is 0");
    }

    private interface Task { void run(int thread, int turn); }

    /** Runs task on all threads at once, `turns` times, with everyone starting each turn together. */
    private static void together(Day day, Day.Goal goal, int turns, Task task) {
        AtomicInteger ready = new AtomicInteger();
        AtomicReference<Throwable> broke = new AtomicReference<>();
        List<Thread> all = new ArrayList<>();
        for (int t = 0; t < THREADS; t++) {
            int me = t;
            Thread th = new Thread(() -> {
                try {
                    for (int turn = 0; turn < turns; turn++) {
                        ready.incrementAndGet();
                        for (int spins = 0; ready.get() < (turn + 1) * THREADS; spins++) {
                            if (broke.get() != null) return;
                            if (spins > 300) Thread.yield(); else Thread.onSpinWait();
                        }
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
        long end = System.currentTimeMillis() + 6000;
        for (Thread t : all) {
            try { t.join(Math.max(1, end - System.currentTimeMillis())); } catch (InterruptedException e) { throw new IllegalStateException(e); }
        }
        if (broke.get() != null) {
            day.line(Tone.PLAIN, "This happened while four threads were calling your code at the same time");
            throw broke.get() instanceof PlayerError p ? p : new PlayerError(broke.get());
        }
        if (all.stream().anyMatch(Thread::isAlive)) {
            List<String> at = Floor.whereabouts();
            goal.fail("The four threads were still not done after 6 seconds");
            for (String s : at) day.line(Tone.FACT, s);
            throw new Floor.Stop();
        }
    }

    private static void fills(Day day, int round, Day.Goal lost) {
        if (round == 1) day.chart("Shares missing or made up", Day.Unit.SHARES, "position", "traded");
        int each = 5000;
        String[] stocks = {"ACME", "NOVA", "UMBRA"};
        int[][] change = new int[THREADS][each];
        Map<String, Integer> right = new TreeMap<>();
        long traded = 0;
        Random r = new Random(day.seed * 100 + round);
        for (int[] mine : change) for (int i = 0; i < each; i++) {
            mine[i] = (r.nextInt(3) > 0 ? 100 : -100) * r.nextInt(1, 4);
            right.merge(stocks[i % 3], mine[i], Integer::sum);
            traded += Math.abs(mine[i]);
        }
        day.event("Round " + round + ": four threads report 5,000 trades each");
        Calls you = day.call(Calls.class, day.createNamed("round", "Positions"));
        day.unwatch("round");
        together(day, lost, 1, (t, turn) -> { for (int i = 0; i < each; i++) you.add(stocks[i % 3], change[t][i]); });
        long off = 0;
        List<List<String>> rows = new ArrayList<>();
        for (String s : stocks) {
            int p = you.position(s), want = right.get(s);
            off += Math.abs((long) p - want);
            rows.add(List.of(s, String.format("%,d", want), String.format("%,d", p)));
            if (p != want) lost.fail(String.format("We own %,d %s, but you say %,d", want, s, p));
        }
        long t = you.traded();
        rows.add(List.of("traded", String.format("%,d", traded), String.format("%,d", t)));
        if (t != traded) lost.fail(String.format("%,d shares traded, but you say %,d", traded, t));
        day.table("After the round", List.of("", "Should be", "Yours"), rows);
        day.point("position", off);
        day.point("traded", Math.abs(t - traded));
        boolean clean = off == 0 && t == traded;
        day.led(clean ? Tone.DEAL : Tone.BAD, "ROUND " + round, clean ? "ALL THERE" : "WRONG");
        if (clean) day.line(Tone.DEAL, String.format("All %,d shares are accounted for", traded));
    }

    private static void lastShares(Day day, int round, Day.Goal limit) {
        int turns = 1000;
        boolean mixed = round % 2 == 0;
        day.event(String.format(mixed
            ? "Race %d: three threads want the last 100 shares while a fourth sells 100, %,d times"
            : "Race %d: four threads want the same last 100 shares, %,d times", round, turns));
        Calls you = day.call(Calls.class, day.createNamed("race", "Positions"));
        day.unwatch("race");
        String[] stock = new String[turns];
        AtomicInteger[] yes = new AtomicInteger[turns];
        for (int i = 0; i < turns; i++) { stock[i] = "S" + i; yes[i] = new AtomicInteger(); }
        together(day, limit, turns, (t, turn) -> {
            if (mixed && t == turn % THREADS) you.add(stock[turn], -100);
            else if (you.tryBuy(stock[turn], 100, 100)) yes[turn].incrementAndGet();
        });
        int wrong = 0;
        for (int i = 0; i < turns; i++) {
            int bought = yes[i].get(), p = you.position(stock[i]), should = 100 * bought - (mixed ? 100 : 0);
            // Selling first makes room for a second buyer, so both 1 and 2 are right in a mixed race.
            if (bought >= 1 && bought <= (mixed ? 2 : 1) && p == should) continue;
            if (wrong++ > 0) continue;
            limit.fail(String.format("The limit was 100. In try %,d, %s. The position ended at %d", i + 1,
                (bought == 0 ? "nobody was allowed to buy" : bought + (bought == 1 ? " thread was" : " threads were") + " allowed to buy 100") + (mixed ? " and one sold 100" : ""), p));
        }
        if (wrong > 0) day.line(Tone.FACT, String.format("It went wrong in %,d of %,d tries", wrong, turns));
        else day.line(Tone.DEAL, "Never past the limit");
        day.led(wrong > 0 ? Tone.BAD : Tone.DEAL, "RACE " + round, wrong > 0 ? wrong + " WRONG" : "FAIR");
    }
}
