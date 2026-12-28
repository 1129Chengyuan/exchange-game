import exchange.core.Extra;
import exchange.core.Level;
import exchange.core.Levels;
import exchange.core.Runner;
import exchange.server.Workspace;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Each extra goal is met by its own solution, which still passes the level, and not by the plain solution. Every page of
 * the Java book it names exists. Arguments limit it to levels starting with them, such as "3-" or "v1-2".
 */
public class ExtraTest {
    static int bad;

    public static void main(String[] args) throws Exception {
        Path root = Path.of("").toAbsolutePath();
        Runner runner = new Runner(root.resolve(System.getProperty("classes", "build/classes")));
        Path solutions = root.resolve("levels/solutions");
        List<String> pages = Files.readAllLines(root.resolve("web/book.txt")).stream().filter(l -> l.startsWith("# ")).map(l -> l.substring(2)).toList();
        Workspace names = new Workspace(copyOfSolutions(root));
        for (Extra e : Levels.extras()) {
            if (args.length > 0 && Stream.of(args).noneMatch(e.base().id()::startsWith)) continue;
            List<Path> lent = new ArrayList<>(), plain = new ArrayList<>();
            for (String f : e.files()) if (names.writes(e, f)) plain.add(solutions.resolve(e.base().id() + "/" + f + ".java")); else lent.add(Workspace.official(solutions, e, f));
            Path own = Files.createTempDirectory("exchange-plain"); // files in levels/solutions are never counted
            for (Path p : plain) Files.copy(p, own.resolve(p.getFileName()));
            for (int i = 0; i < 2; i++) {
                Runner.Outcome o = runner.run(e, all(lent, own, own));
                if (!o.passed()) problem(e.id() + " the plain solution fails: " + start(o));
                for (Extra.Goal g : e.goals()) want(e.id() + " plain, " + g.id(), o.json(), g, false, i == 0);
            }
            for (Extra.Goal g : e.goals()) {
                for (String b : g.book()) if (!pages.contains(b)) problem(e.id() + " " + g.id() + ": no page called " + b);
                Path dir = root.resolve("levels/extra/" + e.id() + "/" + g.id());
                Runner.Outcome o = runner.run(e, all(lent, own, dir));
                if (!o.passed()) problem(e.id() + " " + g.id() + " doesn't pass the level: " + start(o));
                want(e.id() + " solution, " + g.id(), o.json(), g, true, true);
            }
            Runner.deleteTree(own);
        }
        copying();
        System.out.println(bad == 0 ? "extra goals, all good" : bad + " problem(s)");
        System.exit(bad == 0 ? 0 : 1);
    }

    /** The files in dir, any class it doesn't have from `own`, and the game's own versions. */
    static List<Path> all(List<Path> lent, Path own, Path dir) throws Exception {
        List<Path> a = new ArrayList<>(), b = new ArrayList<>();
        try (Stream<Path> s = Files.list(own)) { s.forEach(a::add); }
        try (Stream<Path> s = Files.list(dir)) { s.forEach(b::add); }
        return Workspace.join(List.of(lent, a, b));
    }

    static Path copyOfSolutions(Path root) throws Exception {
        Path t = Files.createTempDirectory("exchange-names");
        Files.createDirectories(t.resolve("levels"));
        Files.createSymbolicLink(t.resolve("levels/solutions"), root.resolve("levels/solutions"));
        return t;
    }

    static String start(Runner.Outcome o) {
        String j = o.json();
        int i = Math.max(0, j.indexOf("\"goals\""));
        return o.status() + " " + j.substring(i, Math.min(j.length(), i + 700));
    }

    /** The copy is the code from when the level passed, even if the player has changed it since. */
    static void copying() throws Exception {
        Path temp = Files.createTempDirectory("exchange-extra");
        Workspace w = new Workspace(temp);
        w.save("system", "Exchange", "passed", "");
        w.checkpoint("system", "Exchange");
        Thread.sleep(20);
        Instant then = Instant.now();
        Thread.sleep(20);
        w.save("system", "Exchange", "later", w.read("system", "Exchange").version());
        w.checkpoint("system", "Exchange");
        w.save("system", "Mine", "helper", "");
        Extra first = Levels.extras().getFirst();
        w.copyPassed(first, then);
        check("copies the passed code", w.read("extra-1-1", "Exchange").code().equals("passed"));
        check("copies helper classes", w.read("extra-1-1", "Mine").code().equals("helper"));
        check("leaves the real code alone", w.read("system", "Exchange").code().equals("later"));
        w.save("extra-1-1", "Exchange", "better", w.read("extra-1-1", "Exchange").version());
        w.copyPassed(first, then);
        check("keeps work already started", w.read("extra-1-1", "Exchange").code().equals("better"));
        check("compiles each file once", w.sources(first, Set.of()).size() == 2);
        Runner.deleteTree(temp);
    }

    static void want(String name, String json, Extra.Goal g, boolean met, boolean say) {
        var m = Pattern.compile("\\{\"id\":\"" + g.id() + "\",\"value\":(\\d+),\"met\":(\\w+)").matcher(json);
        boolean ok = m.find() && Boolean.parseBoolean(m.group(2)) == met;
        if (!ok) bad++;
        if (!ok || say) System.out.println((ok ? "ok      " : "PROBLEM ") + name + ": " + (m.reset().find() ? m.group(1) + ", at most " + g.most() : "not counted"));
    }

    static void problem(String what) { bad++; System.out.println("PROBLEM " + what); }
    static void check(String name, boolean ok) { if (!ok) problem(name); }
}
