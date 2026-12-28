package exchange.levels.s6;

import exchange.core.Levels;
import java.util.List;

public final class All {
    public static final Levels.Chapter SET = new Levels.Chapter("6", "Safety and recovery",
        "Stop dangerous orders before they leave, and lose nothing when the program dies.",
        List.of(new RiskLimits(), new FastGate(), new CrashRecovery()));
}
