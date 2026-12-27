import java.util.*;

public class PriceHistory {

    /** The price became this many cents at that time. Times come in any order. The same time again replaces it. */
    public void record(long millis, int price) {
    }

    /** The price recorded for that time, or else for the latest time before it. 0 if there is none. */
    public int priceAt(long millis) {
        return 0;
    }
}
