package exchange.levels.s4;

import exchange.core.Levels;
import java.util.List;

public final class All {
    public static final Levels.Chapter SET = new Levels.Chapter("4", "The router",
        "The same stock trades on many exchanges. Decide where each share goes.",
        List.of(new BestPrice(), new FastRouter(), new Unreliable(), new Outages()));
}
