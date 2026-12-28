package exchange.levels.s8;

import exchange.core.Day;
import exchange.core.Level;
import java.util.List;
import java.util.Map;

public final class CrashDay extends Level {
    @Override public String id() { return "8-3"; }
    @Override public String title() { return "When your program dies"; }
    @Override public String problem() { return "Your program dies three times today, and each time it forgets everything."; }
    @Override public List<String> skills() { return List.of("static factory methods", "checked exceptions", "files", "recovery", "defensive code"); }
    @Override public List<String> files() { return List.of("ExecutionSystem", "OrderTracker", "MarketView", "Router", "RiskGate", "Journal", "Recovery", "Steady", "Follow", "Best"); }

    @Override public String brief() {
        return """
            This is the last piece. The market is as rough as it was yesterday, and now your own program dies in the middle of the day. The client still wants 20,000 shares in 40 minutes.

            ## What to write
            Two new methods in `ExecutionSystem`: `start` and `unanswered`. Everything you wrote for the last two levels keeps its meaning. You wrote `Journal` and `Recovery` in set 6, and here is where they go to work.

            ## Crashes: static ExecutionSystem start(client, fees, journal)
            Your program dies three times in the middle of the day. Everything in memory is lost. Only the journal file survives.
            - The game now calls `start` and never your constructor. It calls it once in the morning, and again after each crash, with the same three values.
            - If the file doesn't exist or is empty, it's a new day.
            - If it has lines, return a system that knows everything they say: every order that was sent, and every report that arrived. `done()` must be right straight away.
            - The last line may be cut off in the middle, because the program died while writing it. Ignore that line.
            - Ids from before the crash must not be used again.

            You decide what to write in the journal and when. Remember that the program can die right after you return from `onMinute`, before any report arrives.

            ## After a crash: List<Long> unanswered()
            Returns the ids of the orders that aren't finished as far as you know, oldest first. The game calls it right after `start`, and the exchanges then send their reports for those orders again. An order that's missing from the list is one you never hear about.

            Next, every exchange sends a fresh `onSnapshot`, and `onDown` if it's closed.

            ## To pass
            - Everything that had to be true in the last level.
            - `unanswered()` lists every order you sent and heard nothing about.
            - `done()` is right after every minute.
            - All 20,000 shares are bought when the last minute ends.

            ## You can rely on
            - The last update of a minute is never the one that's lost, so a gap always shows before `stale()` is called.
            - Nothing is rejected in the last minute, except by an exchange that's down, and there are enough shares for sale to finish.
            """;
    }

    @Override public List<String> hints() {
        return List.of(
            "Write first, then act. In `onMinute`, append the order to the journal before you return it. In `onReport`, append the report before you tell the tracker. If you do it the other way round, a crash in between loses it.",
            "Your `Recovery` class rebuilds most of this. In `start`: open the `Journal`, read its lines, give them to a new `Recovery`, and pass both to a private constructor. The tracker is `recovery.tracker()`, and the next id is `recovery.lastId() + 1`.",
            "`journal.append` throws `IOException`, which the callers of `onMinute` don't expect. Wrap it: `catch (IOException e) { throw new UncheckedIOException(e); }`.",
            "`unanswered()` is `tracker.open()`. An order that was accepted but never finished counts too, so `Recovery.unsure()` alone isn't enough.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(row("@staticmethod", "public static ExecutionSystem start(...)"),
            row("raise RuntimeError(...) from e", "throw new UncheckedIOException(e);"),
            row("def __init__(self, a, b=None)", "Two constructors, where one calls the other with this(a, null);"));
    }


    @Override public Map<String, List<Add>> adds() {
        return Map.of("ExecutionSystem", List.of(
            new Add("start", """
                /**
                 * Starts the system, or starts it again after a crash. The journal file may not exist yet,
                 * may be empty, or may hold everything that happened before.
                 */
                public static ExecutionSystem start(ClientOrder client, Map<String, Integer> fees, java.nio.file.Path journal)
                        throws java.io.IOException {
                    return new ExecutionSystem(client, fees);
                }
                """),
            new Add("unanswered", """
                /** Ids of the orders that aren't finished as far as you know, oldest first. */
                public List<Long> unanswered() {
                    return List.of();
                }
                """)));
    }

    @Override public List<exchange.core.Cases.Case> cases() { return SystemTests.third(); }

    @Override public void play(Day day) throws Exception {
        Street.Trouble trouble = new Street.Trouble(true, false, true);
        Street.play(day, day.seed, trouble);
    }
}
