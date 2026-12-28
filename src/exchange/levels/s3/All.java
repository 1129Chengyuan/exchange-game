package exchange.levels.s3;

import exchange.core.Levels;
import java.util.List;

public final class All {
    public static final Levels.Chapter SET = new Levels.Chapter("3", "The market view",
        "Exchanges only tell you what changed. Build a live picture of the market from it.",
        List.of(new LivePrices(), new LastMinute(), new FastTape()));
}
