package exchange.levels.s6;

import exchange.core.Cases.Case;
import exchange.core.Cases.Log;
import exchange.core.PlayerError;
import exchange.core.Runner;
import java.io.IOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.Callable;

/** The small tests for each part of Journal, for 6-3. They look at the real file, in a temporary folder of their own. */
final class JournalTests {
    private JournalTests() {}

    /** One step of a case. It returns false if the case should stop. */
    private interface Step { boolean run(Desk desk) throws Exception; }

    /** The file, and the player's journal that has it open. right is what the file should contain. */
    private static final class Desk {
        final Log log;
        final String method;
        final Path file;
        String right;
        Object journal;

        Desk(Log log, String method, Path file) { this.log = log; this.method = method; this.file = file; }

        /** Makes a call that returns nothing. If it should throw, type says what. */
        boolean nothing(String called, String text, Class<? extends Exception> type, Callable<Object> call) throws Exception {
            return log.call(called, text, () -> {
                try { call.call(); }
                catch (PlayerError e) {
                    // A crash in the tested method is shown with its line. One in an earlier step is blamed on that step.
                    if (type == null && called.equals(method)) throw e;
                    return threw(type != null && type.isInstance(e.getCause()) ? type : e.getCause().getClass());
                }
                return "nothing";
            }, type == null ? "nothing" : threw(type));
        }

        private static String threw(Class<?> type) { return "nothing, because it threw " + type.getSimpleName(); }

        /** Looks at the file after a step. An earlier step's file is only shown if it's wrong, which keeps the cases short. */
        boolean checkFile(String called) throws Exception {
            if (!called.equals(method) && Files.exists(file) && Files.readString(file).equals(right)) return true;
            return log.call(called, "Files.readString(file)", () -> Files.exists(file) ? quoted(Files.readString(file)) : "nothing, because there is no file", quoted(right));
        }
    }

    private static String quoted(String s) { return '"' + s.replace("\n", "\\n").replace("\r", "\\r") + '"'; }

    // ---------------------------------------------------------------- the steps

    /** Puts text in the file, as an earlier program left it. */
    private static Step found(String text) {
        return d -> {
            Files.createDirectories(d.file.getParent());
            return d.log.call("file", "Files.writeString(file, " + quoted(text) + ")", () -> { Files.writeString(d.file, text); return "file"; }, "file");
        };
    }

    /** Opens the journal, on what's left of the file after an earlier program. */
    private static Step open(String right) {
        return d -> {
            d.right = right;
            return d.nothing("Journal", "new Journal(file)", null, () -> d.journal = create(d.file)) && d.checkFile("Journal");
        };
    }

    private static Step append(String line) {
        return d -> {
            d.right += line + "\n";
            return d.nothing("append", "append(" + quoted(line) + ")", null, () -> call(d.journal, "append", line)) && d.checkFile("append");
        };
    }

    private static Step refused(String line, Class<? extends Exception> type) {
        return d -> d.nothing("append", "append(" + quoted(line) + ")", type, () -> call(d.journal, "append", line)) && d.checkFile(d.method);
    }

    private static Step readAll() {
        return d -> d.log.call("readAll", "readAll()", () -> call(d.journal, "readAll"), d.right.lines().toList());
    }

    private static Step close() { return d -> d.nothing("close", "close()", null, () -> call(d.journal, "close")) && d.checkFile("close"); }

    private static Case test(String method, String name, Step... steps) {
        return new Case(method, name, log -> {
            // Tests run in a folder that's deleted afterwards, so this one goes too if a test never ends.
            Path dir = Files.createTempDirectory(Path.of("").toAbsolutePath(), "journal");
            Desk desk = new Desk(log, method, dir.resolve("today").resolve("journal.txt"));
            try {
                for (Step s : steps) if (!s.run(desk)) return;
            } finally {
                // The journal isn't closed first: a close that goes wrong would spoil the tests of other methods.
                Runner.deleteTree(dir);
            }
        });
    }

    // ---------------------------------------------------------------- the player's class

    private static Object create(Path file) throws Exception {
        Class<?> c = Class.forName("Journal");
        Constructor<?> k;
        try { k = c.getDeclaredConstructor(Path.class); }
        catch (NoSuchMethodException e) { throw new PlayerError(new NoSuchMethodException("Journal needs a constructor taking a Path")); }
        k.setAccessible(true);
        try { return k.newInstance(file); } catch (InvocationTargetException e) { throw new PlayerError(e.getCause()); }
    }

    private static Object call(Object target, String name, Object... args) throws Exception {
        for (Method m : target.getClass().getDeclaredMethods()) if (m.getName().equals(name) && !m.isBridge() && m.getParameterCount() == args.length && (args.length == 0 || m.getParameterTypes()[0] == String.class)) {
            m.setAccessible(true);
            try { return m.invoke(target, args); } catch (InvocationTargetException e) { throw new PlayerError(e.getCause()); }
        }
        throw new PlayerError(new NoSuchMethodException("Journal needs a method " + name + " taking " + args.length + " value(s)"));
    }

    static List<Case> all() {
        return List.of(
            test("Journal", "No file and no folder yet", open("")),
            test("Journal", "Lines already there are kept", found("SENT 1\nFILL 1\n"), open("SENT 1\nFILL 1\n")),
            test("Journal", "Half a line at the end is removed", found("SENT 1\nFILL 1\nSE"), open("SENT 1\nFILL 1\n")),
            test("Journal", "Nothing but half a line", found("SEN"), open("")),
            test("append", "The first line", open(""), append("SENT 1")),
            test("append", "Each line is in the file right away", open(""), append("SENT 1"), append("FILL 1")),
            test("append", "An empty line", open(""), append("SENT 1"), append(""), append("FILL 1")),
            test("append", "After lines from before", found("SENT 1\n"), open("SENT 1\n"), append("FILL 1")),
            test("append", "After half a line was removed", found("SENT 1\nFI"), open("SENT 1\n"), append("FILL 1")),
            test("append", "A line break inside is refused", open(""), append("SENT 1"), refused("SENT 2\nSENT 3", IllegalArgumentException.class), append("SENT 4")),
            test("append", "\\r is refused too", open(""), append("SENT 1"), refused("SENT 2\r", IllegalArgumentException.class)),
            test("readAll", "An empty journal", open(""), readAll()),
            test("readAll", "Oldest first", open(""), append("SENT 1"), append("FILL 1"), readAll()),
            test("readAll", "Again after another line", open(""), append("SENT 1"), readAll(), append("FILL 1"), readAll()),
            test("readAll", "An empty line counts", open(""), append("SENT 1"), append(""), append("FILL 1"), readAll()),
            test("readAll", "Lines from before the program started", found("SENT 1\nFILL 1\n"), open("SENT 1\nFILL 1\n"), append("SENT 2"), readAll()),
            test("readAll", "Without the half line", found("SENT 1\nFILL 1\nSE"), open("SENT 1\nFILL 1\n"), readAll()),
            test("close", "The lines stay in the file", open(""), append("SENT 1"), close()),
            test("close", "A second time does nothing", open(""), append("SENT 1"), close(), close()),
            test("close", "Then append throws an IOException", open(""), append("SENT 1"), close(), refused("SENT 2", IOException.class)));
    }
}
