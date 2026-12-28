package exchange.core;

import java.util.List;
import java.util.Map;

/** One level: what the player reads, what files they write, and the market day that tests them. See docs/levels.md. */
public abstract class Level {
    /** "2-3" is set 2, level 3. Client jobs are "job-1", "job-2"... */
    public abstract String id();
    public abstract String title();
    /** One sentence for the level map: what goes wrong in the market. */
    public abstract String problem();
    /** The brief. Blank lines separate paragraphs; lines starting "- " are bullets; `code` in backticks. */
    public abstract String brief();
    /** Short names of the Java ideas practiced, such as "PriorityQueue". */
    public abstract List<String> skills();
    /** From gentle nudge to nearly the answer. Three or four. */
    public abstract List<String> hints();
    /** Python idiom on the left, Java on the right. */
    public List<String[]> phrasebook() { return List.of(); }

    /** Files compiled for this level, main file first, without ".java". */
    public abstract List<String> files();
    /** Folder in my-code. "system" is the player's one growing codebase. Use another name for stand-alone work. */
    public String folder() { return "system"; }
    /** Full text of files this level introduces, by class name. Written only if the file doesn't exist. */
    public Map<String, String> starter() { return Map.of(); }
    /** Methods this level adds to files that already exist, by class name. Skipped when the method is there. */
    public Map<String, List<Add>> adds() { return Map.of(); }

    public record Add(String methodName, String code) {}

    /** Small tests for each method, in the order the player should write them. Empty if the level has none yet. */
    public List<Cases.Case> cases() { return List.of(); }

    /** Each seed is a different market day. All must pass; the player watches the first one that fails. */
    public long[] seeds() { return new long[] {1, 2, 3}; }
    /** The run is stopped when no new event has started for this long, or after three times this in total. */
    public int limitSeconds() { return 6; }

    /** Send orders to the player's code and record what happens. */
    public abstract void play(Day day) throws Exception;

    protected static String[] row(String python, String java) { return new String[] {python, java}; }
}
