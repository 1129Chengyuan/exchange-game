package exchange.levels.s6;

import exchange.core.Day;
import exchange.core.Day.Tone;
import exchange.core.PlayerError;
import exchange.core.Runner;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.List;

/** Writes to the player's Journal, looks at the real file, and stops the program in rude ways. */
final class JournalDay {
    /** The player's Journal, as the game sees it. */
    interface Calls {
        void append(String line) throws IOException;
        List<String> readAll() throws IOException;
        void close() throws IOException;
    }

    private static final String[] CLIENTS = {"Juniper Fund", "Zoë", "City Pension, London", "Théo"};

    /** The brief's example. The first day opens with the same lines and the same crash. */
    private static final String FIRST = "SENT 1", SECOND = "FILL 1", TORN = "SE";

    static String example() {
        return """
            ```example
            new Journal(file)
            The file doesn't exist yet, so it's created, empty.

            append("%1$s")
            The file is now "%1$s\\n".

            append("%2$s")
            The file is now "%1$s\\n%2$s\\n".

            readAll()
            => %3$s
            Oldest first, without the line breaks.

            new Journal(file)
            The program died while writing a third line, so the file ended with "%4$s". That piece is cut off.

            readAll()
            => %3$s
            The two whole lines are still there.
            ```""".formatted(FIRST, SECOND, List.of(FIRST, SECOND), TORN);
    }

    private final Day day;
    private final Path file;
    private final List<String> lines = new ArrayList<>();
    private final Day.Goal disk, read, restart, mistakes;
    private Calls journal;
    private int id = 1;

    private JournalDay(Day day, Path file) {
        this.day = day;
        this.file = file;
        disk = day.goal("Each line is in the file as soon as append returns");
        read = day.goal("readAll gives every whole line, oldest first");
        restart = day.goal("After a crash, whole lines are kept and half lines are gone");
        mistakes = day.goal("Mistakes are refused with an exception");
    }

    static void play(Day day) throws IOException {
        Path dir = Files.createTempDirectory("exchange-journal");
        try {
            new JournalDay(day, dir.resolve("today").resolve("journal.txt")).run();
        } finally {
            Runner.deleteTree(dir);
        }
    }

    private void run() throws IOException {
        day.event("The program starts for the first time. There is no journal yet");
        day.led(Tone.PLAIN, "START", "");
        open(restart);
        append(FIRST);
        append(SECOND);
        if (!day.ok()) return;
        die(TORN);
        day.event("The program starts again");
        open(restart);
        id = 2;
        for (int i = 0; i < 3; i++) append(next());
        append("");
        refuse("a line break in the middle", "SENT 99\nFILL 99");
        refuse("a carriage return at the end", "SENT 99\r");
        if (!day.ok()) return;

        closeAndUse();
        day.event("The program starts again");
        open(restart);
        for (int i = 0; i < 2; i++) append(next());
        if (!day.ok()) return;

        for (int i = 0; i < 2; i++) {
            String cut = next();
            die(cut.substring(0, 1 + day.random.nextInt(8)));
            day.event("The program starts again");
            open(restart);
            append(next());
            if (!day.ok()) return;
        }

        day.event("The program dies between two lines, without closing the journal");
        day.led(Tone.BAD, "CRASH", "");
        day.event("The program starts again");
        open(restart);
        append(next());
        if (!day.ok()) return;

        day.event("The program stops, and the file is deleted overnight");
        journal.close();
        Files.deleteIfExists(file);
        lines.clear();
        day.event("The next day, the program dies while writing its very first line");
        day.led(Tone.BAD, "CRASH", "");
        Files.writeString(file, "SENT 1 bu");
        show("SENT 1 bu");
        day.event("The program starts again");
        open(restart);
        append(next());
        closeAndUse();
    }

    private String next() {
        String client = CLIENTS[id % CLIENTS.length];
        return switch (day.random.nextInt(3)) {
            case 0 -> "FILL " + id++ + " 100 at 24.86";
            case 1 -> "ACCEPTED " + id++;
            default -> "SENT " + id++ + " buy 300 ACME at 24.91 for " + client;
        };
    }

    private void open(Day.Goal goal) throws IOException {
        journal = day.call(Calls.class, day.create("Journal", file));
        if (!goal.expect(Files.exists(file), "The file doesn't exist after opening the journal")) return;
        checkFile(goal, "After opening, ");
        checkRead(goal);
    }

    private void append(String line) throws IOException {
        day.event(line.isEmpty() ? "append is called with an empty line" : "append \"" + line + "\"");
        day.led(Tone.PLAIN, "WRITE", "LINE " + (lines.size() + 1));
        journal.append(line);
        lines.add(line);
        checkFile(disk, "");
        checkRead(read);
    }

    private void refuse(String what, String line) throws IOException {
        day.event("append is called with " + what);
        expectThrow(IllegalArgumentException.class, () -> journal.append(line));
        checkFile(mistakes, "");
    }

    private void closeAndUse() throws IOException {
        day.event("The program stops properly and closes the journal, twice to be sure");
        day.led(Tone.DIM, "CLOSED", "");
        journal.close();
        journal.close();
        checkFile(restart, "After closing, ");
        day.event("Something still calls append on the closed journal");
        expectThrow(IOException.class, () -> journal.append("TOO LATE"));
        checkFile(mistakes, "");
    }

    private void die(String cut) throws IOException {
        day.event("The program dies while writing a line");
        day.led(Tone.BAD, "CRASH", "");
        day.line(Tone.FACT, "Only \"" + cut + "\" reached the file, without a line break");
        Files.writeString(file, cut, StandardOpenOption.APPEND);
        show(cut);
    }

    private interface Risky { void run() throws IOException; }

    private void expectThrow(Class<? extends Exception> type, Risky call) throws IOException {
        try {
            call.run();
            mistakes.fail("append should have thrown an " + type.getSimpleName() + ", but it returned normally");
        } catch (PlayerError e) {
            if (type.isInstance(e.getCause())) day.line(Tone.DIM, "Your code throws " + e.getCause().getClass().getSimpleName() + ": " + e.getCause().getMessage());
            else mistakes.fail("append threw " + e.getCause().getClass().getSimpleName() + ". It should be an " + type.getSimpleName());
        }
    }

    private void checkFile(Day.Goal goal, String when) throws IOException {
        String right = String.join("", lines.stream().map(s -> s + "\n").toList());
        String real = Files.exists(file) ? new String(Files.readAllBytes(file), StandardCharsets.UTF_8) : "";
        show(null);
        if (real.equals(right)) return;
        List<String> have = real.lines().toList();
        String why;
        if (have.equals(lines)) why = "the text is right, but the last line doesn't end with a line break";
        else {
            int at = 0;
            while (at < have.size() && at < lines.size() && have.get(at).equals(lines.get(at))) at++;
            why = "line " + (at + 1) + " of the file is " + (at < have.size() ? "\"" + have.get(at) + "\"" : "missing")
                + (at < lines.size() ? ". It should be \"" + lines.get(at) + "\"" : ". There should be " + lines.size() + " lines");
        }
        goal.fail(when.isEmpty() ? Character.toUpperCase(why.charAt(0)) + why.substring(1) : when + why);
    }

    private void checkRead(Day.Goal goal) throws IOException {
        List<String> got = journal.readAll();
        if (lines.equals(got)) { day.line(Tone.DIM, "readAll gives " + lines.size() + (lines.size() == 1 ? " line" : " lines")); return; }
        if (got == null) { goal.fail("readAll returned null"); return; }
        int at = 0;
        while (at < got.size() && at < lines.size() && lines.get(at).equals(got.get(at))) at++;
        goal.fail("readAll gave " + got.size() + " lines, and there should be " + lines.size() + ". The first difference is line " + (at + 1)
            + (at < got.size() ? ": \"" + got.get(at) + "\"" : ", which is missing"));
    }

    /** The real file, as an editor would show it. */
    private void show(String cut) throws IOException { showFile(day, file, cut); }

    static void showFile(Day day, Path file, String cut) throws IOException {
        List<String> all = Files.exists(file) ? new String(Files.readAllBytes(file), StandardCharsets.UTF_8).lines().toList() : List.of();
        List<List<String>> rows = new ArrayList<>();
        for (int i = Math.max(0, all.size() - 12); i < all.size(); i++) {
            boolean torn = cut != null && i == all.size() - 1;
            rows.add(List.of("" + (i + 1), all.get(i).replace('\t', ' ') + (torn ? "   (cut off)" : "")));
        }
        day.table("The journal file", List.of("Line", "Text"), rows);
    }
}
