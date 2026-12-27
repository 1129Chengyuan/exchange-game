package exchange.levels.s5;

import exchange.core.Levels;
import java.util.List;

public final class All {
    public static final Levels.Chapter SET = new Levels.Chapter("5", "Trading strategies",
        "Buy 50,000 shares without pushing the price up against yourself.",
        List.of(new EvenPieces(), new FollowVolume(), new BeatTheDesk()));
}
