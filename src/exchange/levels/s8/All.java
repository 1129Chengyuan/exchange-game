package exchange.levels.s8;

import exchange.core.Levels;
import java.util.List;

public final class All {
    public static final Levels.Chapter SET = new Levels.Chapter("8", "Opening day",
        "Join everything into one system, and trade for real clients.",
        List.of(new OpeningDay(), new BadDay(), new CrashDay()));
}
