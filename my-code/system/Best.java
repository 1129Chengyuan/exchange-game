import desk.*;
import java.util.*;

/** Your own strategy. How it works is up to you. */
public class Best implements Strategy {

    /** typical[i] is the usual volume in minute i of the order. Each is at least 1. */
    public Best(int[] typical) {
    }

    /**
     * Called exactly once a minute. Returns how many shares to buy in this minute,
     * from 0 to now.left(). Everything must be bought by the end of the last minute.
     */
    @Override
    public int next(MarketState now) {
        return 0;
    }
}
