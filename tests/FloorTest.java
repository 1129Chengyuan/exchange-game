import exchange.core.Levels;
import exchange.core.Runner;
import exchange.floor.Floor;
import exchange.floor.Scene;
import exchange.server.Workspace;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Plays the week at each station. The official class must win every day. Classes in levels/wrong/floor-<set>/<name>/ replace files of the same
 * name; a name ending in -1 to -4 must win exactly up to that day, -0 must win none, and any other must not break the scene.
 */
public class FloorTest {
    public static void main(String[] a) throws Exception {
        Path classes = Path.of(System.getProperty("classes", "build/classes")), solutions = Path.of("levels/solutions");
        boolean ok = true;
        for (Scene s : Floor.SCENES) {
            if (a.length > 0 && !List.of(a).contains(s.set())) continue;
            List<Path> good = Workspace.join(s.levels().stream().map(x -> Workspace.officials(solutions, Levels.find(x))).toList());
            ok &= week(classes, s, "official", good, 5);
            Path wrong = Path.of("levels/wrong/floor-" + s.set());
            if (Files.isDirectory(wrong)) try (var dirs = Files.list(wrong)) {
                for (Path d : dirs.filter(Files::isDirectory).sorted().toList()) {
                    List<Path> mix = new ArrayList<>();
                    for (Path p : good) mix.add(Files.exists(d.resolve(p.getFileName())) ? d.resolve(p.getFileName()) : p);
                    String n = d.getFileName().toString();
                    var m = Pattern.compile("-([0-4])$").matcher(n);
                    ok &= week(classes, s, n, mix, m.find() ? Integer.parseInt(m.group(1)) : -1);
                }
            }
        }
        System.out.println(ok ? "All good" : "PROBLEMS");
        System.exit(ok ? 0 : 1);
    }

    private static boolean week(Path classes, Scene s, String name, List<Path> sources, int wins) throws Exception {
        StringBuilder line = new StringBuilder(String.format("%s %-22s", s.set(), name));
        boolean ok = true;
        String last = "";
        for (int day = 1; day <= 5; day++) {
            long t = System.nanoTime();
            String j = new Runner(classes).floor(s.set(), day, sources).json();
            double profit = Double.parseDouble(find(j, "\"profit\":([-\\d.E]+)"));
            String status = find(j, "\"status\":\"(\\w+)\"");
            line.append(String.format("  %s%,.0f (%.1fs)", status.equals("ran") ? "$" : status + " ", profit, (System.nanoTime() - t) / 1e9));
            if (day == 5) last = find(j, "\"numbers\":(\\[.*?\\]\\]|\\[\\])") + " speed " + find(j, "\"speed\":([\\d.E]+)");
            if (day == 5 && System.getProperty("say") != null) line.append(" ").append(last);
            if (status.equals("game") || status.equals("compile") || wins >= 0 && (profit > 0) != (day <= wins)) { ok = false; line.append(" <-- "); last = j; }
        }
        System.out.println(line + (ok ? "" : "   NOT RIGHT, expected " + wins + " wins " + (last.length() < 1500 ? last : "")));
        return ok;
    }
    private static String find(String s, String re) { var m = Pattern.compile(re).matcher(s); return m.find() ? m.group(1) : "0"; }
}
