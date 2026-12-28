package exchange.server;

import exchange.core.Extra;
import exchange.core.Level;
import exchange.core.Levels;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/** The player's files. The copy on disk is the real one, and every overwrite is kept in history first. */
public final class Workspace {
    private static final Pattern NAME = Pattern.compile("[A-Z]\\w{0,60}"), FOLDER = Pattern.compile("[a-z][a-z0-9-]{0,40}");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");
    private static final int KEEP = 300;

    private final Path code, history, solutions;
    private final Map<Path, String> known = new HashMap<>();
    private final Map<Path, Long> lastKept = new HashMap<>();

    public record Copy(String code, String version) {}

    public Workspace(Path root) throws IOException {
        code = root.resolve("my-code");
        history = root.resolve("save/history");
        solutions = root.resolve("levels/solutions");
        Files.createDirectories(code);
    }

    public Path path(String folder, String file) {
        if (folder == null || file == null || !FOLDER.matcher(folder).matches() || !NAME.matcher(file).matches())
            throw new IllegalArgumentException("Bad file name");
        return code.resolve(folder).resolve(file + ".java");
    }

    public synchronized Copy read(String folder, String file) throws IOException {
        Path p = path(folder, file);
        if (!Files.exists(p)) return null;
        String s = new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
        known.put(p, version(s));
        return new Copy(s, version(s));
    }

    /** Saves and returns the new version, or null if the file changed on disk since `base`. */
    public synchronized String save(String folder, String file, String text, String base) throws IOException {
        Path p = path(folder, file);
        String next = version(text);
        if (Files.exists(p)) {
            String old = new String(Files.readAllBytes(p), StandardCharsets.UTF_8);
            if (version(old).equals(next)) return next;
            if (!version(old).equals(base)) return null;
            // Autosave runs all the time, so history keeps at most one copy every two minutes, plus one per run.
            if (System.currentTimeMillis() - lastKept.getOrDefault(p, 0L) > 120_000) keep(p, old);
        } else if (base != null && !base.isEmpty()) return null;
        write(p, text);
        return next;
    }

    /** Written beside the file and moved into place, so a crash can't leave half a file. */
    private void write(Path p, String text) throws IOException {
        Files.createDirectories(p.getParent());
        Path temp = p.resolveSibling("." + p.getFileName() + ".saving");
        Files.writeString(temp, text);
        Files.move(temp, p, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        known.put(p, version(text));
    }

    /** Remembers the file as it is now. */
    public synchronized void checkpoint(String folder, String file) throws IOException {
        Path p = path(folder, file);
        if (Files.exists(p)) keep(p, Files.readString(p));
    }

    private void keep(Path p, String text) throws IOException {
        Path dir = historyDir(p);
        Files.createDirectories(dir);
        List<Path> all = list(dir);
        lastKept.put(p, System.currentTimeMillis());
        if (!all.isEmpty() && Files.readString(all.getLast()).equals(text)) return;
        Files.writeString(dir.resolve(LocalDateTime.now().format(STAMP) + ".java"), text);
        for (int i = 0; i < all.size() - KEEP; i++) Files.delete(all.get(i));
    }

    private Path historyDir(Path p) {
        String n = p.getFileName().toString();
        return history.resolve(p.getParent().getFileName()).resolve(n.substring(0, n.length() - 5));
    }

    private static List<Path> list(Path dir) throws IOException {
        if (!Files.isDirectory(dir)) return List.of();
        try (Stream<Path> s = Files.list(dir)) { return s.filter(f -> f.toString().endsWith(".java")).sorted().toList(); }
    }

    /** Names of the saved versions, newest first. */
    public synchronized List<String> versions(String folder, String file) throws IOException {
        List<String> out = new ArrayList<>();
        for (Path p : list(historyDir(path(folder, file)))) out.addFirst(p.getFileName().toString().replace(".java", ""));
        return out;
    }

    public synchronized String version(String folder, String file, String stamp) throws IOException {
        if (!stamp.matches("[\\d-]+")) throw new IllegalArgumentException("Bad version");
        return Files.readString(historyDir(path(folder, file)).resolve(stamp + ".java"));
    }

    /** Files in a folder, sorted by name. */
    public synchronized List<String> files(String folder) throws IOException {
        List<String> out = new ArrayList<>();
        for (Path p : list(path(folder, "X").getParent())) {
            String n = p.getFileName().toString().replace(".java", "");
            if (NAME.matcher(n).matches()) out.add(n);
        }
        return out;
    }

    public synchronized void delete(String folder, String file) throws IOException {
        checkpoint(folder, file);
        Files.deleteIfExists(path(folder, file));
        known.remove(path(folder, file));
    }

    /** Whether this level asks the player to write or change this class, rather than only use it. */
    public boolean writes(Level l, String file) {
        if (l instanceof Extra e) return writes(e.base(), file);
        return l.starter().containsKey(file) || l.adds().containsKey(file) || Files.exists(solutions.resolve(l.id()).resolve(file + ".java"));
    }

    /**
     * Classes this level only uses, and the player hasn't got working yet, with the level that gets them working.
     * The game compiles its own versions instead. They're never written to my-code, and the page never gets their code.
     */
    public synchronized Map<String, Level> lent(Level l, Set<String> passed) throws IOException {
        Map<String, Level> out = new LinkedHashMap<>();
        for (String f : l.files()) {
            if (writes(l, f)) continue;
            Level by = null;
            for (Level x : before(l)) if (writes(x, f)) by = x;
            if (by == null) continue;
            if (l instanceof Extra) { out.put(f, by); continue; } // only the player's class from this level is measured
            Path p = path(l.folder(), f);
            if (!passed.contains(by.id()) || !Files.exists(p) || !withAdds(Files.readString(p), added(l, f)).equals(Files.readString(p))) out.put(f, by);
        }
        return out;
    }

    /** What the player may see of a lent class: its methods, without what's in them. */
    public String outline(Level l, String file, Level by) {
        String s = "";
        for (Level x : before(l)) if (x.starter().containsKey(file)) s = x.starter().get(file);
        return (l instanceof Extra ? "// The game's own version is used here, so that only your class from this level counts.\n" : "// The game's own version is used until you pass " + by.id() + ", " + by.title() + ".\n") + "// These are the methods you can call.\n" + withAdds(s, added(l, file));
    }

    private static List<Level> before(Level l) {
        if (l instanceof Extra e) return before(e.base());
        return Levels.all().stream().takeWhile(x -> !x.id().equals(l.id())).filter(x -> x.folder().equals(l.folder())).toList();
    }

    private static List<Level.Add> added(Level l, String file) {
        return before(l).stream().flatMap(x -> x.adds().getOrDefault(file, List.of()).stream()).toList();
    }

    private static final Pattern LOAN = Pattern.compile("\\A// On loan(?: for ([\\w-]+))?:");

    /** True if this copy was lent for a later level, so it holds the answer to this one. */
    private static boolean givesAway(String code, Level l) {
        var m = LOAN.matcher(code);
        return m.find() && (m.group(1) == null || before(l).stream().noneMatch(x -> x.id().equals(m.group(1))) && !l.id().equals(m.group(1)));
    }

    /** Creates what the player writes in this level. Existing code is only ever added to. Returns notes for the player. */
    public synchronized List<String> enter(Level l) throws IOException {
        List<String> notes = new ArrayList<>();
        for (String f : l.files()) {
            if (!writes(l, f)) continue;
            Path p = path(l.folder(), f);
            if (Files.exists(p) && givesAway(Files.readString(p), l)) {
                delete(l.folder(), f);
                notes.add(f + ".java was on loan and held this level's answer. It's in History now, and you start fresh.");
            }
            if (!Files.exists(p)) {
                String s = l.starter().get(f);
                if (s == null) {
                    Path lent = official(solutions, l, f);
                    if (lent == null) continue;
                    s = "// On loan for " + l.id() + ": the game wrote this class so far, because you haven't yet.\n" + Files.readString(lent);
                    notes.add("The game wrote " + f + ".java so far, because you haven't yet.");
                }
                write(p, s);
            }
            String now = Files.readString(p), then = withAdds(now, l.adds().getOrDefault(f, List.of()));
            if (!then.equals(now)) {
                keep(p, now);
                write(p, then);
                notes.add("New methods were added at the end of " + f + ".java.");
            }
        }
        return notes;
    }

    /** Starts extra goals from the code as it was at `at`, when the level passed, or as it is now if that's gone. */
    public synchronized void copyPassed(Extra l, java.time.Instant at) throws IOException {
        Level base = l.base();
        String stamp = LocalDateTime.ofInstant(at, java.time.ZoneId.systemDefault()).format(STAMP);
        List<String> owned = Levels.all().stream().filter(x -> x.folder().equals(base.folder())).flatMap(x -> x.files().stream()).toList();
        for (String f : files(base.folder())) if (!owned.contains(f) && !Files.exists(path(l.folder(), f))) write(path(l.folder(), f), Files.readString(path(base.folder(), f)));
        for (String f : l.files()) {
            if (!writes(l, f)) continue;
            Path to = path(l.folder(), f), from = path(base.folder(), f);
            if (Files.exists(to)) continue;
            for (Path p : list(historyDir(from))) if (p.getFileName().toString().compareTo(stamp + ".java") <= 0) from = p;
            write(to, Files.readString(from));
        }
    }

    /** Everything to compile: the level's files, lent ones included, plus helper classes the player added. */
    public synchronized List<Path> sources(Level l, Set<String> passed) throws IOException {
        List<Path> out = new ArrayList<>();
        Map<String, Level> lent = lent(l, passed);
        for (String f : l.files()) out.add(lent.containsKey(f) ? official(solutions, l, f) : path(l.folder(), f));
        List<String> owned = Levels.all().stream().filter(x -> x.folder().equals(l.folder())).flatMap(x -> x.files().stream()).toList();
        for (String f : files(l.folder())) if (!owned.contains(f) && !l.files().contains(f)) out.add(path(l.folder(), f));
        return out;
    }

    /** The official version of a file as it stood just before this level, or null. */
    public static Path official(Path solutions, Level l, String file) {
        if (l instanceof Extra e) return official(solutions, e.base(), file);
        Path best = null;
        for (Level x : Levels.all()) {
            if (x.id().equals(l.id())) break;
            Path p = solutions.resolve(x.id()).resolve(file + ".java");
            if (x.folder().equals(l.folder()) && Files.exists(p)) best = p;
        }
        return best;
    }

    /** Joins file lists. When two have a file of the same name, the one from the later list is kept. */
    public static List<Path> join(List<List<Path>> lists) {
        Map<String, Path> out = new LinkedHashMap<>();
        for (List<Path> l : lists) for (Path p : l) out.put(p.getFileName().toString(), p);
        return List.copyOf(out.values());
    }

    /** The official version of every class a level uses, once that level is done. */
    public static List<Path> officials(Path solutions, Level l) {
        List<Path> out = new ArrayList<>();
        for (String f : l.files()) {
            Path p = solutions.resolve(l.id()).resolve(f + ".java");
            if (!Files.exists(p)) p = official(solutions, l, f);
            if (p != null) out.add(p);
        }
        return out;
    }

    /** Puts each missing method before the class's last brace. */
    public static String withAdds(String code, List<Level.Add> adds) {
        StringBuilder more = new StringBuilder();
        String bare = code.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", "");
        for (Level.Add a : adds) {
            // A declaration: a type before the name, and an opening brace after the parameters.
            if (Pattern.compile("[\\w>\\]]\\s+" + a.methodName() + "\\s*\\([^;{}]*\\)[^;{}]*\\{").matcher(bare).find()) continue;
            more.append('\n').append(a.code().stripTrailing().indent(0).lines().map(s -> s.isBlank() ? "" : "    " + s).reduce("", (x, y) -> x + y + "\n"));
        }
        if (more.isEmpty()) return code;
        int end = code.lastIndexOf('}');
        return end < 0 ? code + more : code.substring(0, end).stripTrailing() + "\n" + more + code.substring(end);
    }

    /** Finds files changed by something other than the game, such as another editor. Keys are "folder/File". */
    public synchronized Map<String, Copy> changedOutside() throws IOException {
        Map<String, Copy> out = new TreeMap<>();
        for (Map.Entry<Path, String> e : known.entrySet()) {
            Path p = e.getKey();
            if (!Files.exists(p)) continue;
            String s = new String(Files.readAllBytes(p), StandardCharsets.UTF_8), v = version(s);
            if (v.equals(e.getValue())) continue;
            e.setValue(v);
            out.put(p.getParent().getFileName() + "/" + p.getFileName().toString().replace(".java", ""), new Copy(s, v));
        }
        return out;
    }

    static String version(String s) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.UTF_8)), 0, 8);
        } catch (java.security.NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
