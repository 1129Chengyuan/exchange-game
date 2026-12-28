import exchange.core.Level;
import exchange.core.Levels;
import exchange.core.Runner;
import exchange.server.Workspace;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import java.util.stream.Stream;

/** The small tests behind "Compile and test": the official solutions pass them all, and code with typical problems gets a clear answer. */
public class CaseTest {
    static final Path ROOT = Path.of("").toAbsolutePath();
    static int bad;

    public static void main(String[] args) throws Exception {
        Runner runner = new Runner(ROOT.resolve(System.getProperty("classes", "build/classes")));
        for (Level l : Levels.all()) {
            if (l.cases().isEmpty() || args.length > 0 && Stream.of(args).noneMatch(l.id()::startsWith)) continue;
            Path temp = Files.createTempDirectory("exchange-cases");
            List<Path> good = new ArrayList<>();
            for (Path p : Workspace.officials(ROOT.resolve("levels/solutions"), l)) good.add(Files.copy(p, temp.resolve(p.getFileName())));
            String r = summary(runner.test(l, good, Workspace.officials(ROOT.resolve("levels/solutions"), l)));
            want(l.id() + " solution", r, r.matches("(\\w+ ok \\d+; )+"));
            Path wrong = ROOT.resolve("levels/wrong/" + l.id());
            if (Files.isDirectory(wrong)) try (Stream<Path> s = Files.list(wrong)) {
                for (Path w : s.filter(Files::isDirectory).sorted().toList()) try (Stream<Path> files = Files.list(w)) {
                    System.out.println("        " + l.id() + " wrong/" + w.getFileName() + ": " + summary(runner.test(l, Workspace.join(List.of(good, files.toList())), Workspace.officials(ROOT.resolve("levels/solutions"), l))));
                }
            }
            Runner.deleteTree(temp);
        }
        if (args.length > 0) { System.out.println(bad == 0 ? "test cases, all good" : bad + " problem(s)"); System.exit(bad == 0 ? 0 : 1); }
        Level book = Levels.find("1-3");
        String s = Files.readString(ROOT.resolve("levels/solutions/1-2/Exchange.java"));
        s = Workspace.withAdds(s, book.adds().get("Exchange"));
        want("not written yet", s, book, runner, "submitMarket unwritten 7; .*change unwritten 8; depth unwritten 6; ", "submit ok 13; ");
        want("a loop that never ends", s.replaceFirst("(?s)public boolean cancel\\(long id\\) \\{.*?\\n    \\}", "public boolean cancel(long id) {\n        while (id > 0) id = 1;\n        return true;\n    }"), book, runner, ".*cancel bad \\d unchecked \\d; change unwritten 8; .*", "submit ok 13; ");
        want("System.exit", s.replaceFirst("(?s)public int bestBid\\(\\) \\{", "public int bestBid() {\n if (buyers.isEmpty()) System.exit(0);"), book, runner, ".*bestBid ok . bad 2; .*|.*bestBid bad . ok .; .*", "submit ok 13; ");
        want("a crash", s.replaceFirst("(?s)public int bestAsk\\(\\) \\{", "public int bestAsk() {\n sellers.getFirst();"), book, runner, ".*bestAsk bad 2 ok 2; .*", "submit ok 13; ");
        want("submit is broken", s.replaceFirst("(?s)public List<Trade> submit\\(Order order\\) \\{", "public List<Trade> submit(Order order) {\n if (order.id() > 0) return null;"), book, runner, ".*cancel blocked 6 ok 1; .*", "submit bad 13; ");
        System.out.println(bad == 0 ? "test cases, all good" : bad + " problem(s)");
        System.exit(bad == 0 ? 0 : 1);
    }

    static void want(String name, String code, Level l, Runner runner, String match, String start) throws Exception {
        if (match == null) return;
        Path dir = Files.createTempDirectory("exchange-cases");
        String r = summary(runner.test(l, List.of(Files.writeString(dir.resolve("Exchange.java"), code)), Workspace.officials(ROOT.resolve("levels/solutions"), l)));
        want(name, r, r.startsWith(start) && r.matches("(?:.*)" + match + "|" + match));
        Runner.deleteTree(dir);
    }

    static void want(String name, String got, boolean ok) { if (!ok) bad++; System.out.println((ok ? "ok      " : "PROBLEM ") + name + ": " + got); }

    /** "submit ok 9; cancel bad 2 ok 5; " */
    static String summary(String json) {
        var m = java.util.regex.Pattern.compile("\\{\"method\":\"(\\w+)\",\"name\":\"[^\"]*\",\"state\":\"(\\w+)").matcher(json);
        var out = new java.util.LinkedHashMap<String, TreeMap<String, Integer>>();
        while (m.find()) out.computeIfAbsent(m.group(1), k -> new TreeMap<>()).merge(m.group(2), 1, Integer::sum);
        if (out.isEmpty()) return json.substring(0, Math.min(400, json.length()));
        StringBuilder b = new StringBuilder();
        out.forEach((k, v) -> { b.append(k); v.forEach((s, n) -> b.append(" ").append(s).append(" ").append(n)); b.append("; "); });
        return b.toString();
    }
}
