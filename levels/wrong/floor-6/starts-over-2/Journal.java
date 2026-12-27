import java.io.*;
import java.nio.channels.*;
import java.nio.file.*;
import java.util.*;

/** A file with one line for each thing that happened. It survives when the program doesn't. */
public class Journal implements AutoCloseable {

    private final Path file;
    private final BufferedWriter out;

    /**
     * Opens the journal, creating the file and its folder if needed. Lines already there are kept.
     * If the file ends with a piece of a line that has no line break, that piece is cut off.
     */
    public Journal(Path file) throws IOException {
        this.file = file;
        Files.createDirectories(file.toAbsolutePath().getParent());
        if (Files.exists(file)) cutHalfLine(file);
        out = Files.newBufferedWriter(file, StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING);
    }

    private static void cutHalfLine(Path file) throws IOException {
        byte[] all = Files.readAllBytes(file);
        int end = all.length;
        while (end > 0 && all[end - 1] != '\n') end--;
        if (end == all.length) return;
        try (FileChannel channel = FileChannel.open(file, StandardOpenOption.WRITE)) {
            channel.truncate(end);
        }
    }

    /** Adds one line. It is in the file by the time this returns. */
    public void append(String line) throws IOException {
        if (line.contains("\n") || line.contains("\r")) throw new IllegalArgumentException("one line at a time");
        out.write(line + "\n");
        out.flush();
    }

    /** Every line in the file, oldest first. */
    public List<String> readAll() throws IOException {
        return Files.readAllLines(file);
    }

    /** Releases the file. Closing again does nothing. */
    @Override
    public void close() throws IOException {
        out.close();
    }
}
