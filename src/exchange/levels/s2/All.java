package exchange.levels.s2;

import exchange.core.Levels;
import java.util.List;

public final class All {
    public static final Levels.Chapter SET = new Levels.Chapter("2", "The order tracker",
        "Know the true state of every order you've sent, even when the messages about them are late, lost, or repeated.",
        List.of(new OrdersAndPositions(), new OutOfOrder()));
}
