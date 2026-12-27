import exchange.core.Level;
import exchange.core.Levels;
import exchange.server.Workspace;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Opening levels in any order must never put a level's answer in the player's files. */
public class LendTest {
    static int bad;

    public static void main(String[] args) throws Exception {
        Path solutions = Path.of("levels/solutions").toAbsolutePath();
        List<Level> all = Levels.all();
        Path root = Files.createTempDirectory("exchange-lend");
        Files.createSymbolicLink(Files.createDirectories(root.resolve("levels")).resolve("solutions"), solutions);
        Workspace w = new Workspace(root);

        // Last to first, so that every class is needed before its level has been opened.
        for (Level l : all.reversed()) {
            w.enter(l);
            fresh(w, l);
            for (Path p : w.sources(l, Set.of())) want(l.id() + " has " + p.getFileName(), Files.exists(p));
            w.lent(l, Set.of()).forEach((f, by) -> {
                String seen = w.outline(l, f, by);
                want(l.id() + " shows " + f + "'s methods", seen.contains("class " + f));
                want(l.id() + " doesn't show " + f + "'s code", seen.length() < 60_000 && !answered(solutions, l, f, seen));
            });
        }
        for (Level l : all) { w.enter(l); fresh(w, l); }

        // Passed classes are the player's own, and using them lends nothing.
        Set<String> passed = new HashSet<>();
        Path mine = Files.createTempDirectory("exchange-mine");
        Files.createSymbolicLink(Files.createDirectories(mine.resolve("levels")).resolve("solutions"), solutions);
        Workspace own = new Workspace(mine);
        for (Level l : all) {
            own.enter(l);
            want(l.id() + " in order lends nothing", own.lent(l, passed).isEmpty());
            for (String f : l.files()) want(l.id() + " in order has no loan in " + f, !own.read(l.folder(), f).code().startsWith("// On loan"));
            for (String f : l.files()) {
                Path p = solutions.resolve(l.id()).resolve(f + ".java");
                if (Files.exists(p)) own.save(l.folder(), f, Files.readString(p), own.read(l.folder(), f).version());
            }
            passed.add(l.id());
        }

        // A copy from the first version of lending had no level in its first line.
        Path old = w.path("system", "OrderTracker");
        Files.writeString(old, "// On loan: you haven't written this class yet, so the game lent you one.\n" + Files.readString(solutions.resolve("2-2/OrderTracker.java")));
        w.enter(Levels.find("2-1"));
        fresh(w, Levels.find("2-1"));
        want("the old copy is in History", w.versions("system", "OrderTracker").stream().anyMatch(v -> { try { return w.version("system", "OrderTracker", v).startsWith("// On loan:"); } catch (Exception e) { return false; } }));
        System.out.println(bad == 0 ? "lending, all good" : bad + " problem(s)");
        System.exit(bad == 0 ? 0 : 1);
    }

    /** What the player writes here isn't already the official answer. */
    static void fresh(Workspace w, Level l) throws Exception {
        for (String f : l.files()) if (l.starter().containsKey(f))
            want(l.id() + " starts " + f + " from its starter", w.read(l.folder(), f).code().startsWith(l.starter().get(f).substring(0, l.starter().get(f).lastIndexOf('}')).stripTrailing()));
    }

    static boolean answered(Path solutions, Level l, String f, String seen) {
        try { return seen.contains(Files.readString(Workspace.official(solutions, l, f)).strip()); } catch (Exception e) { return true; }
    }

    static void want(String what, boolean ok) { if (!ok) { bad++; System.out.println("PROBLEM: " + what); } }
}
