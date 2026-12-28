package exchange.levels.s6;

import exchange.core.Day;
import exchange.core.Level;
import java.util.List;
import java.util.Map;

public final class CrashRecovery extends Level {
    @Override public String id() { return "6-3"; }
    @Override public String title() { return "Crash recovery"; }
    @Override public String problem() { return "The program dies in the middle of sending an order. Everything it knew is gone."; }
    @Override public List<String> skills() { return List.of("files", "checked exceptions", "try-with-resources", "static methods", "overloading", "parsing"); }
    @Override public List<String> files() { return List.of("Journal", "Recovery", "OrderTracker"); }

    @Override public String brief() {
        return """
            Your program keeps everything in memory, so when it dies, it forgets every order. Trading systems solve this with a journal: a file that gets one line for each event, at the moment it happens. After a crash, the program reads the file and works out where it was.

            ## What to write
            Two classes. `Journal` looks after the file and knows nothing about orders. `Recovery` turns orders and reports into lines of text, and turns those lines back into an `OrderTracker`, the class you wrote in set 2.

            The game writes the program around them. It does this all day:
            1. Start: `new Journal(file)`, then `readAll()`, then `new Recovery(lines)` with what it got.
            2. Before sending an order: `append(line(order))`. Then it sends the order.
            3. When a report arrives: `append(line(report))`. Then it tells the tracker.
            4. At some moment the program dies, without calling `close`. Then it begins again at step 1.

            Get `Journal` working first. It's tested first, and the crashes only begin once it works.

            ## Journal(Path file)
            Opens the journal.
            - If the file or the folder it's in doesn't exist, create them.
            - Keep the lines that are already in the file.
            - The program may have died halfway through writing a line. Then the file ends with text that has no line break after it. Remove that text from the file, back to the last line break. If there is no line break at all, the file becomes empty.

            ## void append(String line)
            Adds `line` and one line break, `\\n`, to the end of the file.
            - When `append` returns, the text must already be in the file. The program could die right after.
            - If `line` contains `\\n` or `\\r`, throw an `IllegalArgumentException` and write nothing.
            - An empty line is allowed.
            - After `close()`, throw an `IOException`.

            ## List<String> readAll()
            Returns every line in the file, oldest first, without line breaks. It's called while the journal is open, and it includes lines from before the program started. Returns an empty list if there are none.

            ## void close()
            Releases the file. Calling it a second time does nothing.

            ## Example: Journal
            The day opens with the same calls.

            %s

            ## static String line(Order order) and static String line(Report report)
            Each returns one line of text. You choose the format, because only your own `Recovery` reads it. All of the order's or report's values must be in it. Traders and reasons can contain spaces and commas, but never tabs or line breaks, and they're never empty.

            ## Recovery(List<String> lines)
            Gets every line from the journal, oldest first. Each one was made by one of your `line` methods, and all of them are whole. The list can be empty.

            ## OrderTracker tracker()
            Returns a tracker that has been told everything in the journal, in the same order: `sent` for each order and `on` for each report. With no lines, it's an empty tracker. Never return null.

            ## List<Order> unsure()
            Returns the orders that have no report of any kind in the journal, oldest first. Each must equal the original order. Returns an empty list if there are none.

            These are the dangerous ones. The program died just before sending them or just after, and the journal can't tell which. The game asks the exchange about each. If you leave one out, it could be lost. If you list one that was answered, it could be sent twice.

            ## long lastId()
            Returns the highest order id in the journal, or 0 if it has no orders. New orders continue from there.

            ## Example: Recovery

            %s

            ## You can rely on
            - A report can arrive twice, and a fill can arrive before its order is accepted. Your tracker from set 2 already handles both.
            - Every report in the journal is about an order that comes earlier in the journal.
            - The files are in a temporary folder that the game deletes afterwards.
            - Methods marked `throws IOException` may let it out. You don't have to catch it.
            """.formatted(JournalDay.example(), CrashDay.example());
    }

    @Override public List<String> hints() {
        return List.of(
            "`Files.createDirectories(file.getParent())` makes the folder, and doesn't mind if it's there. `Files.newBufferedWriter(file, StandardOpenOption.CREATE, StandardOpenOption.APPEND)` opens the file for adding at the end. Keep that writer in a field.",
            "A writer collects text in memory first. In `append`, write the line and the line break, then call `out.flush()`, which moves the text to the file. A `BufferedWriter` already throws an IOException after closing, and closing it twice does nothing. `Files.readAllLines(file)` does the work of `readAll`.",
            "To remove a half line before opening the writer: read `byte[] all = Files.readAllBytes(file)`, and count back from the end until the byte before is a line break. Then `try (FileChannel c = FileChannel.open(file, StandardOpenOption.WRITE)) { c.truncate(end); }`. The try closes the channel by itself, like Python's with.",
            "For the format, separate the values with something that can't appear in them: a tab. Start each line with a word for its kind, such as ORDER or FILL. `String.join(\"\\t\", ...)` builds a line, and `line.split(\"\\t\")` takes it apart.",
            "`line(report)` is a switch on the type of report, as in set 2. Reading is a switch on the first word: `case \"ACCEPTED\" -> tracker.on(new Report.Accepted(id));`. Use `Long.parseLong`, `Integer.parseInt`, and `Side.valueOf` to turn text back into values.",
            "For `unsure`, keep a `LinkedHashMap<Long, Order>`, which remembers the order things were added in. Add each order when you read it, and remove it when you read any report about it. What's left is the answer.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("with open(path) as f:", "try (var in = Files.newBufferedReader(path)) { ... }"),
            row("open(path, \"a\")", "Files.newBufferedWriter(path, StandardOpenOption.CREATE, StandardOpenOption.APPEND)"),
            row("path.read_text().splitlines()", "Files.readAllLines(path)"),
            row("path.read_bytes()", "Files.readAllBytes(path)"),
            row("raise ValueError(\"...\")", "throw new IllegalArgumentException(\"...\");"),
            row("\"\\t\".join([a, b])", "String.join(\"\\t\", a, b)"),
            row("line.split(\"\\t\")", "String[] parts = line.split(\"\\t\");"),
            row("int(s)", "Integer.parseInt(s)  // or Long.parseLong(s)"),
            row("str(n)", "String.valueOf(n)"),
            row("Side[\"BUY\"]", "Side.valueOf(\"BUY\")"),
            row("@staticmethod\ndef line(order):", "static String line(Order order) { ... }"));
    }

    @Override public Map<String, String> starter() {
        return Map.of("Journal", """
            import java.io.*;
            import java.nio.channels.*;
            import java.nio.file.*;
            import java.util.*;

            /** A file with one line for each thing that happened. It survives when the program doesn't. */
            public class Journal implements AutoCloseable {

                /**
                 * Opens the journal, creating the file and its folder if needed. Lines already there are kept.
                 * If the file ends with text that has no line break after it, that text is removed.
                 */
                public Journal(Path file) throws IOException {
                }

                /**
                 * Adds one line. It is in the file by the time this returns.
                 * Throws IllegalArgumentException if it contains \\n or \\r, and IOException after close.
                 */
                public void append(String line) throws IOException {
                }

                /** Every line in the file, oldest first. */
                public List<String> readAll() throws IOException {
                    return List.of();
                }

                /** Releases the file. Closing again does nothing. */
                @Override
                public void close() throws IOException {
                }
            }
            """, "Recovery", """
            import desk.*;
            import java.util.*;

            /** Works out what was going on before the program died, from the lines in its journal. */
            public class Recovery {

                /** Reads the journal's lines, oldest first. Each was made by one of the line methods. */
                public Recovery(List<String> lines) {
                }

                /** One line of text for an order we're about to send. */
                public static String line(Order order) {
                    return "";
                }

                /** One line of text for a report from an exchange. */
                public static String line(Report report) {
                    return "";
                }

                /** A tracker that knows everything in the journal. Empty if there were no lines, never null. */
                public OrderTracker tracker() {
                    return new OrderTracker();
                }

                /** Orders with no report of any kind, oldest first. */
                public List<Order> unsure() {
                    return List.of();
                }

                /** The highest order id in the journal, or 0 if it has no orders. */
                public long lastId() {
                    return 0;
                }
            }
            """);
    }


    @Override public List<exchange.core.Cases.Case> cases() {
        List<exchange.core.Cases.Case> all = new java.util.ArrayList<>(JournalTests.all());
        all.addAll(RecoveryTests.all());
        return all;
    }

    @Override public void play(Day day) throws Exception {
        JournalDay.play(day);
        if (day.ok()) CrashDay.play(day);
    }
}
