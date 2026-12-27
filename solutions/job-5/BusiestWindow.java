import java.util.*;

public class BusiestWindow {

    /**
     * The most shares from trades that are all less than window milliseconds apart.
     * times is sorted. Returns 0 if there are no trades.
     */
    public long busiest(long[] times, int[] shares, long window) {
        long best = 0, total = 0;
        int first = 0; // the earliest trade that still fits in a window with the last one
        for (int last = 0; last < times.length; last++) {
            total += shares[last];
            while (times[last] - times[first] >= window) total -= shares[first++];
            best = Math.max(best, total);
        }
        return best;
    }
}
