package exchange.levels.v1;

import exchange.core.Levels;
import java.util.List;

public final class All {
    public static final Levels.Chapter SET = new Levels.Chapter("v1", "Options",
        "You've joined a hedge fund that trades options. Learn what they are by keeping track of them.",
        List.of(new OptionChain(), new FastChain(), new WhatWeOwn(), new ExpiryDay()));
}
