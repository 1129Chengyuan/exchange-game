package exchange.levels.v4;

import exchange.core.Levels;
import java.util.List;

public final class All {
    public static final Levels.Chapter SET = new Levels.Chapter("v4", "Trading volatility",
        "Give orders in volatility instead of dollars, reach a risk target, and find out what paid off.",
        List.of(new InVolatility(), new BuyingVega(), new WhereFrom()));
}
