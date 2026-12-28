package exchange.core;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Runs a level's test cases in their own JVM. Args: level id, output file, first case, methods that aren't written yet.
 * It writes one line for each case. After a case that never ends it stops, because Java can't stop that thread, and
 * Runner starts another JVM for the rest.
 */
public final class CaseChild {
    static final int LIMIT_MS = 2000;

    public static void main(String[] args) throws Exception {
        List<Cases.Case> all = Levels.find(args[0]).cases();
        Path out = Path.of(args[1]);
        Set<String> skip = Set.of(args.length > 3 ? args[3].split(",") : new String[0]);
        for (int i = Integer.parseInt(args[2]); i < all.size(); i++) {
            Cases.Case c = all.get(i);
            if (skip.contains(c.method())) { write(out, Cases.result(c, "unwritten", List.of(), null, "")); continue; }
            var prints = new ByteArrayOutputStream();
            System.setOut(new PrintStream(prints, true, StandardCharsets.UTF_8));
            System.setErr(System.out);
            Cases.Log log = new Cases.Log(c.method(), skip);
            Throwable[] thrown = new Throwable[1];
            Thread t = new Thread(() -> { try { c.body().run(log); } catch (Throwable e) { thrown[0] = e; } }, "test");
            t.setDaemon(true);
            t.start();
            t.join(LIMIT_MS);
            boolean hung = t.isAlive();
            Object problem = null;
            String state = log.state;
            if (hung || thrown[0] != null) {
                state = log.stopped();
                Throwable e = thrown[0] instanceof PlayerError p ? p.getCause() : thrown[0];
                StackTraceElement at = Explain.frame(hung ? t.getStackTrace() : e.getStackTrace());
                problem = Day.map("call", log.now, "file", at == null ? "" : at.getFileName(), "line", at == null ? 0 : at.getLineNumber(),
                    "message", hung ? "Still running after 2 seconds" : Explain.name(e),
                    "explain", hung ? "Look for a loop that never ends." : Explain.exception(e));
            }
            String said = prints.toString(StandardCharsets.UTF_8);
            write(out, Cases.result(c, state, new ArrayList<>(log.calls), problem, said.length() > 2000 ? said.substring(0, 2000) + "\n…" : said));
            if (hung) break;
        }
        Runtime.getRuntime().halt(0);
    }

    private static void write(Path out, Object line) throws java.io.IOException {
        Files.writeString(out, Json.write(line) + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }
}
