package exchange.core;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Optional goals for a level that is already passed. The player works on a copy of the classes they wrote in that level, in
 * its own folder, so nothing here can touch their real system. Classes the level only uses are the game's own versions.
 * The same market days still have to pass. Each set lists its own in a class named Extras.
 */
public final class Extra extends Level {
    /**
     * Met when `count` is at most `most`. `one` and `many` name what is counted, such as "loop" and "loops". `why` says
     * what Java it's about, and `book` names the pages of the Java book that teach it.
     */
    public record Goal(String id, String name, Count count, int most, String one, String many, String why, List<String> book, List<String> hints) {}

    private final Level base;
    private final List<Goal> goals;

    public Extra(Level base, Goal... goals) { this.base = base; this.goals = List.of(goals); }

    public Level base() { return base; }
    public List<Goal> goals() { return goals; }

    @Override public String id() { return "x" + base.id(); }
    @Override public String title() { return base.title() + ", extra goals"; }
    @Override public String problem() { return base.problem(); }
    @Override public String brief() { return base.brief(); }
    @Override public List<String> skills() { return base.skills(); }
    @Override public List<String> hints() { return List.of(); }
    @Override public List<String[]> phrasebook() { return base.phrasebook(); }
    @Override public List<String> files() { return base.files(); }
    @Override public String folder() { return "extra-" + base.id(); }
    @Override public List<Cases.Case> cases() { return base.cases(); }
    @Override public long[] seeds() { return base.seeds(); }
    @Override public int limitSeconds() { return base.limitSeconds(); }
    @Override public void play(Day day) throws Exception { base.play(day); }

    /** Counts everything the goals need, in the player's JVM. */
    List<Object> measure(List<Path> sources) throws Throwable {
        var code = Count.read(sources);
        List<Object> out = new ArrayList<>();
        for (Goal g : goals) {
            long v = g.count.of(code);
            out.add(Day.map("id", g.id, "value", v, "met", v <= g.most));
        }
        return out;
    }
}
