package exchange.levels.v3;

import exchange.core.Levels;
import java.util.List;

public final class All {
    public static final Levels.Chapter SET = new Levels.Chapter("v3", "Risk",
        "Know what the whole book does when the market moves, and act on it before it hurts.",
        List.of(new OneNumber(), new StayingNeutral(), new WhatIf()));
}
