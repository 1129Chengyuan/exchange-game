package exchange.levels.v2;

import exchange.core.Levels;
import java.util.List;

public final class All {
    public static final Levels.Chapter SET = new Levels.Chapter("v2", "Packages",
        "Good option trades have several parts. Get all of them, or none.",
        List.of(new OnePrice(), new LegByLeg(), new MissingLeg()));
}
