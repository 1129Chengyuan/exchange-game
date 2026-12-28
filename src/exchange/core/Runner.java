package exchange.core;

import java.io.IOException;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

/** Compiles the player's files and runs a level in a separate JVM. */
public final class Runner {
    /** A run may take this many times a level's limit in total, as long as it keeps moving. */
    static final int HARD_LIMIT = 3;

    private final Path classes;

    public Runner(Path classes) { this.classes = classes.toAbsolutePath(); }

    public record Outcome(String status, boolean passed, String json, String errorCodes) {}

    public Outcome run(Level level, List<Path> sources) throws IOException, InterruptedException {
        return run(sources, level.limitSeconds() * HARD_LIMIT + 5L, (work, out) -> {
            List<String> c = command(classes, work, level, out);
            if (level instanceof Extra) c.add(1, "-Dexchange.source=" + String.join(java.io.File.pathSeparator, own(sources).stream().map(p -> p.toAbsolutePath().toString()).toList()));
            return c;
        });
    }

    /** The player's files, without the game's own versions, which don't count toward a goal. */
    private static List<Path> own(List<Path> sources) {
        return sources.stream().filter(p -> !p.toString().contains("/levels/solutions/")).toList();
    }

    /** One station's day on the trading floor. */
    public Outcome floor(String set, int day, List<Path> sources) throws IOException, InterruptedException {
        return run(sources, 35, (work, out) -> command(classes, work, "exchange.floor.FloorChild", set, String.valueOf(day), out.toString()));
    }

    private interface Command { List<String> make(Path work, Path out); }

    private Outcome run(List<Path> sources, long seconds, Command command) throws IOException, InterruptedException {
        Path work = Files.createTempDirectory("exchange-run");
        try {
            StringBuilder codes = new StringBuilder();
            List<Object> errors = compile(sources, work, codes);
            if (!errors.isEmpty()) return new Outcome("compile", false,
                Json.write(Day.map("status", "compile", "passed", false, "errors", errors)), codes.toString());
            Path out = work.resolve("result.json"), said = work.resolve("said.txt");
            Process p = new ProcessBuilder(command.make(work, out)).directory(work.toFile())
                .redirectErrorStream(true).redirectOutput(said.toFile()).start();
            try {
                if (!p.waitFor(seconds, TimeUnit.SECONDS))
                    return failure("hung", "Your code didn't finish in time.", "Look for a loop that never ends.");
            } finally {
                p.destroyForcibly().waitFor();
            }
            if (!Files.exists(out)) {
                String s = Files.readString(said);
                if (p.exitValue() == 3) return failure("game", "The game itself hit a bug. This isn't your code.", s);
                return s.contains("OutOfMemory")
                    ? failure("crash", "Your code used up its memory.", "Look for a collection that keeps growing.")
                    : failure("exit", "Your code ended the whole program.", "Remove any call to System.exit. Use return to leave a method.");
            }
            String json = Files.readString(out);
            // Quotes inside the player's text are always escaped, so these can only match our own fields.
            String status = json.substring(11, json.indexOf('"', 11));
            return new Outcome(status, json.startsWith("\"passed\":true", json.indexOf(',') + 1), json, "");
        } finally {
            deleteTree(work);
        }
    }

    public static List<String> command(Path classes, Path work, Level level, Path out) {
        return command(classes, work, "exchange.core.Child", level.id(), out.toString());
    }

    private static List<String> command(Path classes, Path work, String main, String... args) {
        List<String> c = new ArrayList<>(List.of(Path.of(System.getProperty("java.home"), "bin", "java").toString(),
            "-Xmx1g", "-Djava.awt.headless=true", "-XX:-OmitStackTraceInFastThrow", "-Dfile.encoding=UTF-8",
            "-cp", classes.toAbsolutePath() + java.io.File.pathSeparator + work, main));
        c.addAll(List.of(args));
        return c;
    }

    /** Compiles into work. An empty list means success. */
    public List<Object> compile(List<Path> sources, Path work, StringBuilder codes) throws IOException {
        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> found = new DiagnosticCollector<>();
        List<Object> errors = new ArrayList<>();
        try (StandardJavaFileManager files = javac.getStandardFileManager(found, null, StandardCharsets.UTF_8)) {
            boolean ok = javac.getTask(new StringWriter(), files, found,
                List.of("-g", "-parameters", "-proc:none", "-Xlint:none", "-implicit:none", "-cp", classes.toString(), "-d", work.toString()),
                null, files.getJavaFileObjectsFromPaths(sources)).call();
            for (Diagnostic<? extends JavaFileObject> d : found.getDiagnostics()) {
                if (d.getKind() != Diagnostic.Kind.ERROR || errors.size() == 12) continue;
                errors.add(error(d));
                codes.append(codes.isEmpty() ? "" : ",").append(d.getCode());
            }
            if (!ok && errors.isEmpty()) errors.add(Day.map("file", "", "line", 0, "col", 0, "end", 0, "message", "Java couldn't compile this.", "explain", ""));
        }
        return errors;
    }

    public static Map<String, Object> error(Diagnostic<? extends JavaFileObject> d) {
        String name = d.getSource() == null ? "" : Path.of(d.getSource().getName()).getFileName().toString();
        long col = Math.max(1, d.getColumnNumber()), len = d.getStartPosition() < 0 ? 1 : Math.max(1, d.getEndPosition() - d.getPosition());
        return Day.map("file", name, "line", Math.max(0, d.getLineNumber()), "col", col, "end", col + len,
            "message", d.getMessage(Locale.ENGLISH), "explain", Explain.compile(d));
    }

    private static Outcome failure(String status, String message, String explain) {
        return new Outcome(status, false, Json.write(Day.map("status", status, "passed", false, "goals", List.of(),
            "scores", List.of(), "events", List.of(), "problem", Day.map("file", "", "line", 0, "message", message, "explain", explain))), "");
    }

    public static void deleteTree(Path dir) throws IOException {
        try (Stream<Path> s = Files.walk(dir)) {
            for (Path p : s.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(p);
        }
    }
}
