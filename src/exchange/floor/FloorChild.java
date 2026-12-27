package exchange.floor;

import exchange.core.Explain;
import exchange.core.PlayerError;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.file.Files;
import java.nio.file.Path;

/** Runs one station's day in its own JVM. Args: set, day, output file. */
public final class FloorChild {
    static final int LIMIT_SECONDS = 25;

    public static void main(String[] args) throws Exception {
        Scene scene = Floor.find(args[0]);
        Shift shift = new Shift(Integer.parseInt(args[1]), args[0]);
        System.setOut(new PrintStream(OutputStream.nullOutputStream()));
        Throwable[] broken = new Throwable[1];
        Thread worker = new Thread(() -> {
            try {
                scene.play(shift);
            } catch (PlayerError e) {
                shift.crash(e.getCause());
            } catch (Throwable e) {
                if (Explain.frame(e.getStackTrace()) != null) shift.crash(e); else broken[0] = e;
            }
        }, "floor");
        worker.setDaemon(true);
        worker.start();
        worker.join(LIMIT_SECONDS * 1000L);
        if (worker.isAlive()) {
            StackTraceElement f = Explain.frame(worker.getStackTrace());
            if (f == null) for (StackTraceElement[] s : Thread.getAllStackTraces().values()) if (f == null) f = Explain.frame(s);
            Shift late = new Shift(shift.day, args[0]); // the other thread may still be writing to the first one
            late.stuck(f);
            Files.writeString(Path.of(args[2]), late.json(args[0]));
        } else if (broken[0] != null) {
            broken[0].printStackTrace();
            System.err.flush();
            Runtime.getRuntime().halt(3);
        } else Files.writeString(Path.of(args[2]), shift.json(args[0]));
        Runtime.getRuntime().halt(0);
    }
}
