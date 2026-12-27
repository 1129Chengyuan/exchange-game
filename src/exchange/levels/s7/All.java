package exchange.levels.s7;

import exchange.core.Levels;
import java.util.List;

public final class All {
    public static final Levels.Chapter SET = new Levels.Chapter("7", "Speed",
        "Use several threads at once, without a single wrong trade.",
        List.of(new MarketWontWait(), new LostShares(), new WorkerPerStock()));
}
