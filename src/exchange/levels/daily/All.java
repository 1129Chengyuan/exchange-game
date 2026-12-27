package exchange.levels.daily;

import exchange.core.Levels;
import java.util.List;

public final class All {
    public static final Levels.Chapter SET = new Levels.Chapter("daily", "Every day",
        "Optional. A new market each morning, for a system that already works.",
        List.of(new exchange.levels.s8.EveryDay()));
}
