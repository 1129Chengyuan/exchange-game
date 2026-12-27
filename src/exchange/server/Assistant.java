package exchange.server;

import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The Ask tab's language model, in a process of its own. It takes about 5 GB of memory, so it only starts when
 * it's needed and ends when nobody has asked anything for a while. macOS blocks its access to the network.
 */
final class Assistant {
    private static final long IDLE_MS = Long.getLong("exchange.assistant.idle", 10 * 60_000);
    private static final Pattern ID = Pattern.compile("^\\{\"id\": (\\d+)");
    private static final String GONE = "{\"done\":true,\"error\":\"The assistant stopped. Ask again to restart it.\"}";

    private final Path folder;
    private final Map<String, BlockingQueue<String>> waiting = new ConcurrentHashMap<>();
    private Process process;
    private Writer in;
    private long lastUsed;
    private volatile CountDownLatch quiet = new CountDownLatch(0);
    private boolean frozen;

    Assistant(Path folder) { this.folder = folder; }

    /** Where the model is, from assistant/model.txt. Null if the engine or the model isn't there. */
    private Path model() {
        try {
            Path file = folder.resolve("model.txt");
            if (!Files.exists(file) || !Files.isExecutable(folder.resolve("engine/bin/python"))) return null;
            Path p = Path.of(Files.readString(file).strip().replaceFirst("^~", Matcher.quoteReplacement(System.getProperty("user.home"))));
            return Files.exists(p.resolve("config.json")) ? p : null;
        } catch (IOException e) {
            return null;
        }
    }

    boolean available() { return model() != null; }

    private synchronized void start() throws IOException {
        if (process != null && process.isAlive()) return;
        Path model = model();
        if (model == null) throw new IllegalArgumentException("The assistant isn't installed");
        ProcessBuilder b = new ProcessBuilder("/usr/bin/sandbox-exec", "-p", "(version 1)(allow default)(deny network*)",
            folder.resolve("engine/bin/python").toString(), folder.resolve("serve.py").toString(), model.toString());
        File log = folder.resolve("assistant.log").toFile();
        Process p = b.redirectError(log).start();
        process = p;
        in = p.outputWriter(StandardCharsets.UTF_8);
        Thread.ofVirtual().start(() -> listen(p));
    }

    private void listen(Process p) {
        try (BufferedReader r = p.inputReader(StandardCharsets.UTF_8)) {
            for (String line; (line = r.readLine()) != null; ) {
                if (line.startsWith("{\"quiet\"")) { quiet.countDown(); continue; }
                Matcher m = ID.matcher(line);
                BlockingQueue<String> q = m.find() ? waiting.get(m.group(1)) : null;
                if (q != null) q.add(line);
            }
        } catch (IOException e) {
            // It ended.
        }
        for (BlockingQueue<String> q : waiting.values()) q.add(GONE);
    }

    /** Passes one line of JSON on. Only warm and ask may start the process. */
    synchronized void tell(String json, boolean start) throws IOException {
        if (json.indexOf('\n') >= 0 || json.indexOf('\r') >= 0) throw new IllegalArgumentException("One line of JSON, please");
        if (start) start();
        if (process == null || !process.isAlive()) return;
        lastUsed = System.currentTimeMillis();
        in.write(json + "\n");
        in.flush();
    }

    /** Sends a question and copies the answer to out as it's written, one line of JSON at a time. */
    void ask(String id, String json, OutputStream out) throws IOException, InterruptedException {
        BlockingQueue<String> q = new LinkedBlockingQueue<>();
        waiting.put(id, q);
        boolean finished = false;
        try {
            tell(json, true);
            while (!finished) {
                String line = q.poll(5, TimeUnit.SECONDS);
                out.write(((line == null ? "{}" : line) + "\n").getBytes(StandardCharsets.UTF_8)); // {} finds out if the page went away
                out.flush();
                finished = line != null && line.contains("\"done\":") ;
            }
        } finally {
            waiting.remove(id);
            if (!finished) tell("{\"do\":\"stop\"}", false);
            synchronized (this) { lastUsed = System.currentTimeMillis(); }
        }
    }

    /** The player's code is about to be timed. Returns once the model is quiet, which takes at most a few seconds. */
    void pause() throws InterruptedException {
        Process p;
        synchronized (this) { p = process; }
        if (p == null || !p.isAlive()) return;
        CountDownLatch q = quiet = new CountDownLatch(1);
        try { tell("{\"do\":\"pause\"}", false); } catch (IOException e) { return; } // it ended, which is quiet too
        if (!q.await(4, TimeUnit.SECONDS)) frozen = signal(p, "-STOP"); // still loading, so it can't listen yet
    }

    void resume() {
        Process p;
        synchronized (this) { p = process; }
        if (p == null || !p.isAlive()) return;
        if (frozen) { signal(p, "-CONT"); frozen = false; }
        try { tell("{\"do\":\"resume\"}", false); } catch (IOException e) { /* it ended */ }
    }

    private static boolean signal(Process p, String what) {
        try { return new ProcessBuilder("/bin/kill", what, String.valueOf(p.pid())).start().waitFor() == 0; }
        catch (IOException e) { return false; }
        catch (InterruptedException e) { Thread.currentThread().interrupt(); return false; }
    }

    synchronized void stopIfIdle() {
        if (process != null && process.isAlive() && waiting.isEmpty() && System.currentTimeMillis() - lastUsed > IDLE_MS) stop();
    }

    synchronized void stop() {
        if (process != null) process.descendants().forEach(ProcessHandle::destroy);
        if (process != null) { if (frozen) signal(process, "-CONT"); process.destroy(); }
        process = null;
    }

}
