package exchange.server;

import exchange.core.Day;
import exchange.core.Json;
import exchange.core.Level;
import exchange.core.Cases;
import exchange.core.Extra;
import exchange.core.Levels;
import exchange.core.Runner;
import exchange.floor.Floor;
import exchange.floor.Scene;
import exchange.ide.Ide;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.BindException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/** The local website. It runs code, so it only listens on this machine and only trusts its own page. */
public final class Main {
    private static final int PORT = 4750, MAX_BODY = 400_000;
    private static final Map<String, String> TYPES = Map.of("html", "text/html; charset=utf-8",
        "css", "text/css; charset=utf-8", "js", "text/javascript; charset=utf-8", "txt", "text/plain; charset=utf-8", "svg", "image/svg+xml", "json", "application/json");

    private final Path root, classes;
    private final Workspace work;
    private final Runner runner;
    private final Ide ide;
    private final Assistant assistant;
    private final String token;
    private final Set<String> passed = ConcurrentHashMap.newKeySet(); // level ids
    private final List<BlockingQueue<String>> listeners = new CopyOnWriteArrayList<>();
    private final Object running = new Object();
    private int port;

    private Main(Path root, Path classes) throws IOException {
        this.root = root;
        this.classes = classes;
        this.work = new Workspace(root);
        this.runner = new Runner(classes);
        this.ide = new Ide(classes);
        this.assistant = new Assistant(root.resolve("assistant"));
        Runtime.getRuntime().addShutdownHook(new Thread(assistant::stop));
        byte[] b = new byte[24];
        new SecureRandom().nextBytes(b);
        this.token = HexFormat.of().formatHex(b);
        Files.createDirectories(root.resolve("save"));
        Path runs = root.resolve("save/runs.tsv");
        if (Files.exists(runs)) for (String line : Files.readAllLines(runs)) {
            String[] c = line.split("\t", -1);
            if (c.length > 3 && c[3].equals("true")) passed.add(c[1]);
        }
    }

    public static void main(String[] args) throws Exception {
        List<String> a = List.of(args);
        Path classes = Path.of(System.getProperty("java.class.path").split(java.io.File.pathSeparator)[0]).toAbsolutePath();
        Path root = Path.of(System.getProperty("exchange.root", "")).toAbsolutePath();
        new Main(root, classes).start(a.contains("--no-open"));
    }

    private void start(boolean quiet) throws Exception {
        HttpServer server = null;
        int first = Integer.getInteger("exchange.port", PORT);
        for (port = first; server == null; port++) {
            try {
                server = HttpServer.create(new InetSocketAddress(InetAddress.getByName("127.0.0.1"), port), 0);
            } catch (BindException e) {
                if (port == first && alreadyRunning(port)) { // two copies would fight over the same files
                    System.out.println("Exchange is already running, so this opened it.");
                    if (!quiet) open("http://127.0.0.1:" + port + "/");
                    System.exit(0);
                }
                if (port > first + 20) throw e;
            }
        }
        port = server.getAddress().getPort();
        server.createContext("/", this::handle);
        server.setExecutor(Executors.newCachedThreadPool());
        server.start();
        Executors.newSingleThreadScheduledExecutor().scheduleWithFixedDelay(this::watch, 1000, 500, TimeUnit.MILLISECONDS);
        String url = "http://127.0.0.1:" + port + "/";
        System.out.println("\n  Exchange is running at " + url + "\n  Your code is in " + root.resolve("my-code") + "\n  Press Ctrl+C to stop.\n");
        if (!quiet) open(url);
    }

    private static boolean alreadyRunning(int port) {
        try {
            var c = (java.net.HttpURLConnection) java.net.URI.create("http://127.0.0.1:" + port + "/").toURL().openConnection();
            c.setConnectTimeout(800);
            c.setReadTimeout(1500);
            return new String(c.getInputStream().readAllBytes(), StandardCharsets.UTF_8).contains("<title>Exchange</title>");
        } catch (IOException e) {
            return false;
        }
    }

    /** Started from the app there is no terminal to stop it from, so it stops itself once every window has been closed for a while. */
    private long lastSeen = System.currentTimeMillis();
    private void stopIfForgotten() {
        if (!listeners.isEmpty()) lastSeen = System.currentTimeMillis();
        else if (System.currentTimeMillis() - lastSeen > 10 * 60_000) System.exit(0);
    }

    /** A window of its own if Chrome is installed, otherwise a normal browser tab. */
    private static void open(String url) throws IOException {
        if (Files.isDirectory(Path.of("/Applications/Google Chrome.app")))
            new ProcessBuilder("open", "-na", "Google Chrome", "--args", "--app=" + url, "--window-size=1440,900").start();
        else new ProcessBuilder("open", url).start();
    }

    private void watch() {
        if (Boolean.getBoolean("exchange.app")) stopIfForgotten();
        assistant.stopIfIdle();
        try {
            work.changedOutside().forEach((name, c) -> {
                String msg = Json.write(Day.map("file", name, "code", c.code(), "version", c.version()));
                for (BlockingQueue<String> q : listeners) q.offer(msg);
            });
        } catch (IOException | RuntimeException e) {
            System.err.println("Could not check your files: " + e.getMessage());
        }
    }

    private void handle(HttpExchange x) throws IOException {
        try (x) { answer(x); } // closed only after any error message has been sent
    }

    private void answer(HttpExchange x) throws IOException {
        try {
            String path = x.getRequestURI().getPath();
            Map<String, String> q = query(x.getRequestURI().getRawQuery());
            if (!trusted(x, path, q)) {
                send(x, 403, "text/plain", "Not allowed. If you restarted the game, reload the page.");
                return;
            }
            boolean writes = switch (path) {
                case "/api/state", "/api/events", "/api/folder", "/api/history", "/api/solution" -> false;
                default -> path.startsWith("/api/");
            };
            if (writes && !x.getRequestMethod().equals("POST")) { send(x, 405, "text/plain", "Use POST"); return; }
            String body = "";
            if (writes) {
                byte[] b = x.getRequestBody().readNBytes(MAX_BODY + 1);
                if (b.length > MAX_BODY) { send(x, 413, "text/plain", "That file is too large"); return; }
                body = new String(b, StandardCharsets.UTF_8);
            }
            if (path.equals("/api/events")) { events(x); return; }
            if (!path.startsWith("/api/")) { file(x, path); return; }
            if (path.equals("/api/ask")) { ask(x, q.get("id"), body); return; }
            Object reply = api(path.substring(5), q, body);
            if (reply == null) send(x, 404, "text/plain", "Not found");
            else if (reply instanceof Conflict c) send(x, 409, "application/json", c.json());
            else send(x, 200, "application/json", reply instanceof String s ? s : Json.write(reply));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IllegalArgumentException e) {
            send(x, 400, "text/plain", String.valueOf(e.getMessage()));
        } catch (IOException e) {
            throw e;
        } catch (Exception e) {
            e.printStackTrace();
            send(x, 500, "text/plain", String.valueOf(e));
        }
    }

    private record Conflict(String json) {}

    private Object api(String action, Map<String, String> q, String body) throws Exception {
        String folder = q.get("folder"), file = q.get("file");
        if (action.startsWith("ide/")) return ide.handle(action.substring(4), sources(q, body), file, q);
        switch (action) {
            case "state": return state();
            case "folder": return folder(folder);
            case "save": {
                String v = work.save(folder, file, body, q.get("base"));
                if (v != null) return Day.map("version", v);
                Workspace.Copy c = work.read(folder, file);
                return new Conflict(Json.write(Day.map("code", c == null ? "" : c.code(), "version", c == null ? "" : c.version())));
            }
            case "delete": work.delete(folder, file); return folder(folder);
            case "history": return q.containsKey("version") ? Day.map("code", work.version(folder, file, q.get("version")))
                : Day.map("versions", work.versions(folder, file));
            case "session": {
                write("session.json", body);
                return Map.of();
            }
            case "assistant":
                if (body.equals("{\"do\":\"unload\"}")) assistant.stop(); else assistant.tell(body, true);
                return Map.of();
            case "quit": {
                Executors.newSingleThreadScheduledExecutor().schedule(() -> System.exit(0), 300, TimeUnit.MILLISECONDS);
                return Map.of();
            }
            case "floor": return floor(q.get("set"), Integer.parseInt(q.get("day")), q.getOrDefault("demo", ""));
            default:
        }
        Level l = Levels.find(q.get("level"));
        if (l == null) return null;
        return switch (action) {
            case "enter" -> {
                if (l instanceof Extra e) {
                    if (!passed.contains(e.base().id())) throw new IllegalArgumentException("Pass " + e.base().title() + " first");
                    work.copyPassed(e, passedAt(e.base().id()));
                }
                List<String> notes = work.enter(l);
                Map<String, Object> r = folder(l.folder());
                r.put("notes", notes);
                Map<String, Object> lent = new LinkedHashMap<>();
                work.lent(l, passed).forEach((f, by) -> lent.put(f, work.outline(l, f, by)));
                r.put("lent", lent);
                yield r;
            }
            case "solution" -> {
                Map<String, Object> files = new LinkedHashMap<>();
                String where = "levels/solutions/" + l.id();
                if (l instanceof Extra e) {
                    if (e.goals().stream().noneMatch(g -> g.id().equals(q.get("goal")))) yield null;
                    where = "levels/extra/" + l.id() + "/" + q.get("goal");
                }
                for (String f : l.files()) {
                    Path p = root.resolve(where + "/" + f + ".java");
                    if (Files.exists(p)) files.put(f, Files.readString(p));
                }
                yield files;
            }
            case "run" -> run(l);
            case "test" -> {
                synchronized (running) {
                    for (String f : l.files()) if (work.writes(l, f)) work.checkpoint(l.folder(), f);
                    yield runner.test(l, work.sources(l, passed), Workspace.officials(root.resolve("levels/solutions"), l instanceof Extra e ? e.base() : l));
                }
            }
            case "trace" -> {
                synchronized (running) {
                    yield ide.trace(l, work.sources(l, passed), work.lent(l, passed).keySet(), Long.parseLong(q.get("seed")), Integer.parseInt(q.get("event")));
                }
            }
            default -> null;
        };
    }

    /** What the open file compiles with, using the unsaved text sent by the page. */
    private Map<String, String> sources(Map<String, String> q, String body) throws IOException {
        Map<String, String> out = new LinkedHashMap<>();
        Level l = Levels.find(q.get("level"));
        if (l != null) for (Path p : work.sources(l, passed)) if (Files.exists(p)) out.put(p.getFileName().toString().replace(".java", ""), Files.readString(p));
        out.put(q.get("file"), body);
        return out;
    }

    private Map<String, Object> folder(String folder) throws IOException {
        List<Object> files = new ArrayList<>();
        for (String f : work.files(folder)) {
            Workspace.Copy c = work.read(folder, f);
            files.add(Day.map("name", f, "code", c.code(), "version", c.version()));
        }
        return Day.map("folder", folder, "files", files);
    }

    private Object run(Level l) throws Exception {
        synchronized (running) {
            for (String f : l.files()) work.checkpoint(l.folder(), f);
            Runner.Outcome o;
            assistant.pause();
            try { o = runner.run(l, work.sources(l, passed)); } finally { assistant.resume(); }
            log(l, o);
            return o.json();
        }
    }

    /** The levels the player has passed whose code can run this station, earliest first. Empty means it isn't built. */
    private List<Level> built(Scene s) { return s.levels().stream().filter(passed::contains).map(Levels::find).toList(); }

    /** One day at a station. A demo runs the game's own classes, "good" or "weak", and never counts. */
    private Object floor(String set, int day, String which) throws Exception {
        Scene s = Floor.find(set);
        if (s == null || day < 1 || day > 5) return null;
        boolean demo = !which.isEmpty();
        List<Level> from = demo ? s.levels().stream().map(Levels::find).toList() : built(s);
        if (from.isEmpty()) throw new IllegalArgumentException("Pass " + Levels.find(s.levels().getFirst()).title() + " to build this station first");
        synchronized (running) {
            List<List<Path>> lists = new ArrayList<>();
            for (Level l : from) lists.add(demo ? Workspace.officials(root.resolve("levels/solutions"), l) : work.sources(l, passed));
            if (which.equals("weak")) try (var weak = Files.list(root.resolve("levels/wrong/floor-" + set).resolve(s.struggle()))) {
                lists.add(weak.filter(p -> p.toString().endsWith(".java")).toList());
            }
            List<Path> code = Workspace.join(lists);
            for (Path p : code) if (!Files.exists(p)) throw new IllegalArgumentException(p.getFileName() + " is missing. Open " + from.getLast().title() + " to start it again");
            Runner.Outcome o;
            assistant.pause();
            try { o = runner.floor(set, day, code); } finally { assistant.resume(); }
            var m = java.util.regex.Pattern.compile("^\\{\"status\":\"ran\",\"profit\":([-\\d.E]+)").matcher(o.json());
            if (!demo && m.find()) Files.writeString(root.resolve("save/floor.tsv"), String.join("\t", Instant.now().toString(), set, "" + day, m.group(1), from.getLast().id()) + "\n",
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            return o.json();
        }
    }

    /** Every station, with the best profit so far on each day. */
    private List<Object> stations() throws IOException {
        Map<String, Map<String, Object>> best = new HashMap<>();
        Path file = root.resolve("save/floor.tsv");
        if (Files.exists(file)) for (String line : Files.readAllLines(file)) {
            String[] c = line.split("\t", -1);
            if (c.length >= 4) best.computeIfAbsent(c[1], k -> new LinkedHashMap<>()).merge(c[2], Double.parseDouble(c[3]), (a, b) -> Math.max((Double) a, (Double) b));
        }
        List<Object> out = new ArrayList<>();
        for (Scene s : Floor.SCENES) {
            // The class to open when it goes badly, and a passed level that has it.
            List<Level> from = built(s);
            Level l = from.reversed().stream().filter(x -> x.files().contains(s.file())).findFirst().orElse(from.isEmpty() ? null : from.getLast());
            out.add(Day.map("set", s.set(), "station", s.station(), "title", s.title(), "about", s.about(), "file", l == null || l.files().contains(s.file()) ? s.file() : l.files().getFirst(), "needs", s.levels().getFirst(),
                "level", l == null ? null : l.id(), "levels", s.levels(), "days", s.days(), "struggleDay", s.struggleDay(), "best", best.getOrDefault(s.set(), Map.of())));
        }
        return out;
    }

    /** One line per run. Progress is worked out from this, so it can't disagree with what happened. */
    private synchronized void log(Level l, Runner.Outcome o) throws IOException {
        List<String> scores = new ArrayList<>();
        if (o.passed()) {
            passed.add(l.id());
            var m = java.util.regex.Pattern.compile("\\{\"name\":\"([^\"]*)\",\"value\":([-\\d.E]+),\"unit\":\"(\\w+)\",\"lower\":(\\w+),\"medal\":\"(\\w*)\"").matcher(o.json());
            while (m.find()) scores.add(m.group(1) + "=" + m.group(2) + "=" + m.group(4) + "=" + m.group(5) + "=" + m.group(3));
        }
        List<String> met = new ArrayList<>();
        if (o.passed() && l instanceof Extra) {
            var m = java.util.regex.Pattern.compile("\\{\"id\":\"([\\w-]+)\",\"value\":\\d+,\"met\":true").matcher(o.json());
            while (m.find()) met.add(m.group(1));
        }
        Files.writeString(root.resolve("save/runs.tsv"), String.join("\t", Instant.now().toString(), l.id(), o.status(),
            String.valueOf(o.passed()), String.join(";", scores), o.errorCodes()) + (l instanceof Extra ? "\t" + String.join(";", met) : "") + "\n", StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    private Map<String, Object> extra(Level l, Map<String, Map<String, Object>> done) {
        Extra e = Levels.extra(l);
        if (e == null) return null;
        Map<String, Object> d = done.get(e.id());
        return Day.map("id", e.id(), "title", l.title(), "folder", e.folder(), "progress", d, "met", d != null && d.get("met") instanceof java.util.Set<?> s ? List.copyOf(s) : List.of(),
            "goals", e.goals().stream().map(g -> Day.map("id", g.id(), "one", g.one(), "many", g.many(), "most", g.most(), "name", g.name(), "why", g.why(), "book", g.book(), "hints", g.hints())).toList());
    }

    /** When a level was last passed before the player went on to pass another one, so its code is still about this level. */
    private Instant passedAt(String id) throws IOException {
        Instant at = Instant.now();
        boolean found = false;
        for (String line : Files.readAllLines(root.resolve("save/runs.tsv"))) {
            String[] c = line.split("\t", -1);
            if (c.length < 5 || !c[3].equals("true")) continue;
            if (c[1].equals(id)) { at = Instant.parse(c[0]); found = true; }
            else if (found && !c[1].startsWith("x")) break;
        }
        return at;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> state() throws IOException {
        Map<String, Map<String, Object>> done = new LinkedHashMap<>();
        Path runs = root.resolve("save/runs.tsv");
        if (Files.exists(runs)) for (String line : Files.readAllLines(runs)) {
            String[] c = line.split("\t", -1);
            if (c.length < 5) continue;
            Map<String, Object> d = done.computeIfAbsent(c[1], k -> Day.map("runs", 0, "passed", false, "at", "", "first", "", "best", new LinkedHashMap<String, Object>()));
            d.merge("runs", 1, (a, b) -> (Integer) a + (Integer) b);
            d.put("at", c[0]);
            if (!c[3].equals("true")) continue;
            if (d.get("passed").equals(false)) d.put("first", c[0]);
            d.put("passed", true);
            // An extra goal stays done once it's been met, whatever the code looks like later.
            if (c.length > 6) for (String s : c[6].split(";")) if (!s.isEmpty()) ((java.util.Set<Object>) d.computeIfAbsent("met", k -> new java.util.LinkedHashSet<Object>())).add(s);
            @SuppressWarnings("unchecked") Map<String, Object> best = (Map<String, Object>) d.get("best");
            for (String s : c[4].split(";")) {
                String[] p = s.split("=");
                if (p.length < 3) continue;
                double v = Double.parseDouble(p[1]);
                boolean lower = p[2].equals("true");
                @SuppressWarnings("unchecked") Map<String, Object> old = (Map<String, Object>) best.get(p[0]);
                if (old == null || (lower ? v < (double) old.get("value") : v > (double) old.get("value")))
                    best.put(p[0], Day.map("value", v, "medal", p.length > 3 ? p[3] : "", "unit", p.length > 4 ? p[4] : "number"));
            }
        }
        List<Object> sets = new ArrayList<>();
        for (Levels.Chapter s : Levels.SETS) {
            List<Object> levels = new ArrayList<>();
            for (Level l : s.levels()) levels.add(Day.map("id", l.id(), "title", l.title(), "problem", l.problem(), "brief", l.brief(),
                "skills", l.skills(), "hints", l.hints(), "phrasebook", l.phrasebook().stream().map(List::of).toList(),
                "files", l.files(), "writes", l.files().stream().filter(f -> work.writes(l, f)).toList(), "folder", l.folder(), "tested", l.cases().stream().map(Cases.Case::method).distinct().toList(), "progress", done.get(l.id()), "extra", extra(l, done)));
            sets.add(Day.map("id", s.id(), "title", s.title(), "about", s.about(), "levels", levels));
        }
        Path session = root.resolve("save/session.json");
        String saved = Files.exists(session) ? Files.readString(session) : "{}";
        Map<String, Object> types = new LinkedHashMap<>();
        try (var list = Files.list(root.resolve("src/desk"))) {
            for (Path p : list.sorted().toList()) types.put(p.getFileName().toString().replace(".java", ""), Files.readString(p));
        }
        return Day.map("sets", sets, "floor", stations(), "types", types, "assistant", assistant.available(), "session", new Json.Raw(saved.isBlank() ? "{}" : saved), "where", root.resolve("my-code").toString());
    }

    private synchronized void write(String name, String text) throws IOException {
        Path p = root.resolve("save").resolve(name), t = p.resolveSibling(name + ".saving");
        Files.writeString(t, text);
        Files.move(t, p, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
    }

    /** Host check stops DNS rebinding; Origin and the token stop other sites from running code here. */
    private boolean trusted(HttpExchange x, String path, Map<String, String> q) {
        String host = x.getRequestHeaders().getFirst("Host");
        if (!("127.0.0.1:" + port).equals(host) && !("localhost:" + port).equals(host)) return false;
        String origin = x.getRequestHeaders().getFirst("Origin");
        if (origin != null && !origin.equals("http://" + host)) return false;
        if (!path.startsWith("/api/")) return true;
        String given = x.getRequestHeaders().getFirst("X-Exchange-Token");
        if (given == null) given = q.getOrDefault("token", "");
        return MessageDigest.isEqual(given.getBytes(StandardCharsets.UTF_8), token.getBytes(StandardCharsets.UTF_8));
    }

    private void ask(HttpExchange x, String id, String body) throws IOException, InterruptedException {
        if (id == null || !id.matches("\\d{1,18}")) throw new IllegalArgumentException("A question needs a number");
        if (!assistant.available()) throw new IllegalArgumentException("The assistant isn't installed");
        x.getResponseHeaders().set("Content-Type", "application/x-ndjson");
        x.getResponseHeaders().set("Cache-Control", "no-store");
        x.sendResponseHeaders(200, 0);
        try { assistant.ask(id, body, x.getResponseBody()); } catch (IOException gone) { /* the page stopped listening */ }
    }

    private void events(HttpExchange x) throws IOException, InterruptedException {
        BlockingQueue<String> q = new LinkedBlockingQueue<>();
        listeners.add(q);
        try {
            x.getResponseHeaders().set("Content-Type", "text/event-stream");
            x.getResponseHeaders().set("Cache-Control", "no-store");
            x.sendResponseHeaders(200, 0);
            var out = x.getResponseBody();
            while (true) {
                String msg = q.poll(10, TimeUnit.SECONDS);
                out.write((msg == null ? ":\n\n" : "data: " + msg + "\n\n").getBytes(StandardCharsets.UTF_8));
                out.flush();
            }
        } catch (IOException closed) {
            // The page went away.
        } finally {
            listeners.remove(q);
        }
    }

    private void file(HttpExchange x, String path) throws IOException {
        Path web = root.resolve("web");
        Path f = web.resolve(path.equals("/") ? "index.html" : path.substring(1)).normalize();
        String name = f.getFileName().toString();
        String type = TYPES.get(name.substring(name.lastIndexOf('.') + 1));
        if (!f.startsWith(web) || type == null || !Files.isRegularFile(f)) {
            send(x, 404, "text/plain", "Not found");
            return;
        }
        String text = Files.readString(f);
        if (name.equals("index.html")) text = text.replace("{{token}}", token);
        send(x, 200, type, text);
    }

    private static void send(HttpExchange x, int status, String type, String text) throws IOException {
        byte[] b = text.getBytes(StandardCharsets.UTF_8);
        var h = x.getResponseHeaders();
        h.set("Content-Type", type);
        h.set("Cache-Control", "no-store");
        h.set("X-Content-Type-Options", "nosniff");
        h.set("X-Frame-Options", "DENY");
        x.sendResponseHeaders(status, b.length == 0 ? -1 : b.length);
        x.getResponseBody().write(b);
    }

    private static Map<String, String> query(String raw) {
        Map<String, String> q = new HashMap<>();
        if (raw == null) return q;
        for (String part : raw.split("&")) {
            int i = part.indexOf('=');
            if (i > 0) q.put(part.substring(0, i), URLDecoder.decode(part.substring(i + 1), StandardCharsets.UTF_8));
        }
        return q;
    }
}
