package exchange.levels.s1;

import exchange.core.Levels;
import java.util.List;

public final class All {
    public static final Levels.Chapter SET = new Levels.Chapter("1", "The exchange",
        "Build the place where buyers meet sellers, then open it for business.",
        List.of(new FirstTrades(), new PartialFills(), new NewMethods(), new RealBook()));
}
