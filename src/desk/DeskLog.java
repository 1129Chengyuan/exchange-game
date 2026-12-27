package desk;

import java.util.List;

/** A log on disk. What was added is safe, even if the program dies right afterwards. */
public interface DeskLog {
    /** Writes down one event. */
    void add(DeskEvent event);

    /** Everything written so far, oldest first. Empty on a new day. */
    List<DeskEvent> all();
}
