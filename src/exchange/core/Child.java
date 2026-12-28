package exchange.core;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

/** Runs one level against the player's code in its own JVM. Args: level id, output file, optional single seed. */
public final class Child {
    public static void main(String[] args) throws Exception {
        Level level = Levels.find(args[0]);
        Path out = Path.of(args[1]);
        long[] seeds = args.length > 2 ? new long[] {Long.parseLong(args[2])} : level.seeds();
        Day[] days = new Day[2]; // the first day, and the one now running
        Throwable[] broken = new Throwable[1];
        Thread worker = new Thread(() -> {
            for (long seed : seeds) {
                Day d = new Day(seed);
                System.setOut(d.out());
                System.setErr(System.out);
                days[1] = d;
                if (days[0] == null) days[0] = d;
                try {
                    level.play(d);
                } catch (PlayerError e) {
                    d.crash(e.getCause());
                } catch (Throwable e) {
                    // Player code can also run inside our calls, such as a comparator used by a sort.
                    if (Explain.frame(e.getStackTrace()) != null) d.crash(e);
                    else { broken[0] = e; return; }
                }
                if (!d.passed()) return;
            }
            String code = System.getProperty("exchange.source", "");
            if (level instanceof Extra e && !code.isEmpty()) try {
                days[0].extras = e.measure(java.util.Arrays.stream(code.split(java.io.File.pathSeparator)).map(Path::of).toList());
            } catch (Throwable t) { if (Explain.frame(t.getStackTrace()) != null) days[0].crash(t); else broken[0] = t; }
        }, "market");
        worker.setDaemon(true);
        worker.start();
        int limit = Integer.getInteger("exchange.trace", -1) >= 0 ? 60 : level.limitSeconds();
        // Stopped only when nothing new has happened for `limit` seconds, so a busy laptop doesn't fail good code.
        long started = System.nanoTime(), moved = started;
        for (int seen = -1; worker.isAlive(); worker.join(100)) {
            Day d = days[1];
            int now = d == null ? 0 : System.identityHashCode(d) * 31 + d.progress;
            long t = System.nanoTime();
            if (now != seen) { seen = now; moved = t; }
            if (t - moved > limit * 1_000_000_000L || t - started > Runner.HARD_LIMIT * limit * 1_000_000_000L) break;
        }
        if (worker.isAlive() && days[1] != null) {
            StackTraceElement[] at = worker.getStackTrace();
            if (Explain.frame(at) == null) // the market may be waiting for the player's own threads
                for (StackTraceElement[] s : Thread.getAllStackTraces().values()) if (Explain.frame(s) != null) at = s;
            days[1].stuck(at, limit);
        }
        Map<String, Object> r;
        if (broken[0] != null) {
            java.io.StringWriter w = new java.io.StringWriter();
            broken[0].printStackTrace(new java.io.PrintWriter(w));
            r = Day.map("status", "game", "passed", false, "goals", java.util.List.of(), "scores", java.util.List.of(), "events", java.util.List.of(),
                "problem", Day.map("file", "", "line", 0, "message", "The game itself hit a bug. This isn't your code.", "explain", w.toString()));
        } else {
            boolean ok = days[1].passed();
            r = (ok ? days[0] : days[1]).result();
            r.put("days", seeds.length);
            r.put("firstDay", ok || days[0] == days[1]);
        }
        Files.writeString(out, Json.write(r));
        Runtime.getRuntime().halt(0);
    }
}
