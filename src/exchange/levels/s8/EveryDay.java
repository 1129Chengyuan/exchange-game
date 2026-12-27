package exchange.levels.s8;

import exchange.core.Day;
import exchange.core.Level;
import java.util.List;

public final class EveryDay extends Level {
    @Override public String id() { return "daily"; }
    @Override public String title() { return "Every day"; }
    @Override public String problem() { return "A new market every morning. How good is your system really?"; }
    @Override public List<String> skills() { return List.of("everything", "measuring", "your own ideas"); }
    @Override public List<String> files() { return List.of("ExecutionSystem", "OrderTracker", "MarketView", "Router", "RiskGate", "Journal", "Recovery", "Steady", "Follow", "Best"); }

    @Override public String brief() {
        return """
            Your system works. How good is it?

            There's a new market every calendar day, with the same kinds of trouble as in the last two levels, crashes included. The game's own desk trades it too. Each minute it buys an equal share of what's left, always at the cheapest price after fees.

            ## What to write
            Nothing new. Improve `ExecutionSystem` and the parts it uses, in any way you like. A new strategy class works too.

            ## Your score
            How many cents per share cheaper you bought than the desk, fees included. It's the average of ten different markets, so one lucky day won't do it. You see the first one in full.

            ## To pass
            - All ten markets follow every rule from When your program dies.
            - Your average price is better than the desk's.

            Come back tomorrow for the next one.
            """;
    }

    @Override public List<String> hints() {
        return List.of(
            "Swap the strategy first. It's one line in ExecutionSystem, and it makes the biggest difference.",
            "Your router learns which exchanges to trust, but only if someone calls `result` for every slice. Does your system?",
            "Read the log of a bad market. When did you pay too much, and what did you know at that moment?",
            "Best was built for a calmer market. Look at how it reacts when the price falls hard and stays down.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of();
    }

    @Override public long[] seeds() { return new long[] {java.time.LocalDate.now().toEpochDay()}; }
    @Override public int limitSeconds() { return 10; }

    @Override public void play(Day day) throws Exception {
        Street.Trouble trouble = new Street.Trouble(true, false, true);
        Street first = Street.play(day, day.seed * 100, trouble);
        if (!day.ok()) return;
        double you = first.slippage(), desk = Street.house(day.seed * 100, trouble);
        day.event("Nine more markets, without the details");
        Day quiet = Day.offscreen(day.seed);
        for (int i = 1; i < 10; i++) {
            Street s = Street.play(quiet, day.seed * 100 + i, trouble);
            String wrong = quiet.firstFailure();
            if (wrong != null) { day.goal("The other nine markets go well too").fail("Market " + (i + 1) + ": " + wrong); return; }
            you += s.slippage();
            desk += Street.house(day.seed * 100 + i, trouble);
        }
        you /= 10;
        desk /= 10;
        day.goal("Beats the desk on average").expect(desk > you, String.format("The desk paid %.2f cents per share less than you", you - desk));
        day.led(desk > you ? Day.Tone.BUY : Day.Tone.BAD, desk > you ? "BEAT THE DESK" : "DESK WINS", String.format("%.1f", Math.abs(desk - you)));
        day.line(Day.Tone.FACT, String.format("On average you were %.2f cents off the arrival price, and the desk was %.2f", you, desk));
        day.score("Cents saved per share against the desk", desk - you, Day.Unit.NUMBER, false, 0, 1.5, 4);
    }
}
