package exchange.levels.v5;

import exchange.core.Levels;
import java.util.List;

public final class All {
    public static final Levels.Chapter SET = new Levels.Chapter("v5", "The desk",
        "Put it all together, and keep it standing on the worst day of the year.",
        List.of(new WholeDesk(), new Spike(), new MorningAfter()));
}
