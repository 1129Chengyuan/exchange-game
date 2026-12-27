import java.util.*;

public class BusiestWindow {

    /** The most shares traded within any stretch of time that is window milliseconds long. */
    public long busiest(long[] times, int[] shares, long window) {
        long best = 0;
        for (int first = 0; first < times.length; first++) {
            long total = 0;
            for (int i = first; i < times.length && times[i] - times[first] < window; i++) total += shares[i];
            best = Math.max(best, total);
        }
        return best;
    }
}
