import exchange.core.Level;
import exchange.core.Levels;
import exchange.core.Runner;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.stream.Stream;

/**
 * Every solution must pass, every starter must compile and fail without crashing the game, and every
 * file in levels/wrong/ must fail. Arguments limit it to level ids starting with them, such as "2-" or "3-1".
 */
public class Check {
    static final Path ROOT = Path.of("").toAbsolutePath();
    static int bad;

    public static void main(String[] args) throws Exception {
        Runner runner = new Runner(ROOT.resolve(System.getProperty("classes", "build/classes")));
        // Few at once: speed levels are measured, and a crowded machine makes them unreliable.
        try (var pool = Executors.newFixedThreadPool(2)) {
            List<Future<?>> all = new ArrayList<>();
            for (Level l : Levels.all()) {
                if (args.length > 0 && Stream.of(args).noneMatch(l.id()::startsWith)) continue;
                all.add(pool.submit(() -> { one(runner, l); return null; }));
            }
            for (Future<?> f : all) f.get();
        }
        System.out.println(bad == 0 ? "All good" : bad + " problem(s)");
        System.exit(bad == 0 ? 0 : 1);
    }

    static void one(Runner runner, Level l) throws Exception {
        StringBuilder log = new StringBuilder(l.id() + " " + l.title() + "\n");
        l.brief(); l.hints(); l.phrasebook(); // a stray % in a brief throws, and then the game can't start
        expect(log, runner, l, "solution", files(l, ROOT.resolve("levels/solutions/" + l.id())), true);
        Path start = Files.createTempDirectory("exchange-start");
        List<Path> begin = new ArrayList<>();
        for (String f : l.files()) {
            String code = l.starter().get(f);
            Path from = before(l, f);
            if (code == null && from == null) { problem(log, "no starter for " + f); continue; }
            if (code == null) code = Files.readString(from);
            code = exchange.server.Workspace.withAdds(code, l.adds().getOrDefault(f, List.of()));
            begin.add(Files.writeString(start.resolve(f + ".java"), code));
        }
        expect(log, runner, l, "starter", begin, false);
        Runner.deleteTree(start);
        Path wrong = ROOT.resolve("levels/wrong/" + l.id());
        if (Files.isDirectory(wrong)) try (Stream<Path> s = Files.list(wrong)) {
            for (Path w : s.filter(Files::isDirectory).sorted().toList()) expect(log, runner, l, "wrong/" + w.getFileName(), files(l, w), false);
        }
        synchronized (Check.class) { System.out.print(log); }
    }

    /** Files from dir, filling in any it doesn't have from the solution. */
    static List<Path> files(Level l, Path dir) {
        List<Path> out = new ArrayList<>();
        for (String f : l.files()) {
            Path p = dir.resolve(f + ".java");
            if (!Files.exists(p)) p = ROOT.resolve("levels/solutions/" + l.id() + "/" + f + ".java");
            if (!Files.exists(p)) p = before(l, f);
            if (p != null) out.add(p);
        }
        return out;
    }

    static Path before(Level l, String file) { return exchange.server.Workspace.official(ROOT.resolve("levels/solutions"), l, file); }

    static void expect(StringBuilder log, Runner runner, Level l, String name, List<Path> src, boolean pass) throws Exception {
        long t = System.nanoTime();
        Runner.Outcome o = runner.run(l, src);
        String about = String.format("  %-34s %-8s %5d ms %5d KB", name, o.passed() ? "passed" : o.status().equals("ran") ? "failed" : o.status(), (System.nanoTime() - t) / 1_000_000, o.json().length() / 1024);
        log.append(about);
        var medals = java.util.regex.Pattern.compile("\"name\":\"([^\"]*)\",\"value\":([-\\d.]+),\"unit\":\"\\w+\",\"lower\":\\w+,\"medal\":\"(\\w*)\"").matcher(o.json());
        while (medals.find()) log.append("  ").append(medals.group(1)).append(' ').append(medals.group(2)).append(' ').append(medals.group(3));
        log.append('\n');
        boolean compiles = !o.status().equals("compile");
        if (!compiles && !name.startsWith("wrong") || o.status().equals("game") || o.passed() != pass) {
            problem(log, name + " should " + (pass ? "pass" : "fail"));
            log.append("    ").append(o.json(), 0, Math.min(700, o.json().length())).append('\n');
            int at = o.json().indexOf("\"ok\":false");
            if (at > 0) log.append("    …").append(o.json(), Math.max(0, at - 80), Math.min(o.json().length(), at + 200)).append('\n');
        } else if (!pass && o.status().equals("ran")) {
            var why = java.util.regex.Pattern.compile("\"ok\":false,\"detail\":\"((?:[^\"\\\\]|\\\\.)*)\"").matcher(o.json());
            if (why.find()) log.append("      says: ").append(why.group(1)).append('\n');
        }
    }

    static void problem(StringBuilder log, String s) { log.append("  PROBLEM: ").append(s).append('\n'); synchronized (Check.class) { bad++; } }
}
