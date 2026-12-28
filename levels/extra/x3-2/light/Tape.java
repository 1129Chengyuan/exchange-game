import java.util.*;

/** Remembers what traded in the last minute, in arrays that are used again and again. */
public class Tape {

    private static final long MINUTE = 60_000;

    // Each trade has the same position in all three arrays. After the last position comes position 0 again.
    private long[] times = new long[1024];
    private int[] prices = new int[1024];
    private int[] sizes = new int[1024];

    /** Where the oldest trade is, and how many there are. The totals always match them. */
    private int first = 0;
    private int count = 0;
    private long shares = 0;
    private long money = 0;

    public void trade(long millis, int price, int shares) {
        dropOld(millis);
        if (count == times.length) grow();
        int free = (first + count) % times.length;
        times[free] = millis;
        prices[free] = price;
        sizes[free] = shares;
        count++;
        this.shares += shares;
        this.money += (long) price * shares;
    }

    public long volume(long now) {
        dropOld(now);
        return shares;
    }

    public double averagePrice(long now) {
        dropOld(now);
        return shares == 0 ? 0 : (double) money / shares;
    }

    private void dropOld(long now) {
        while (count > 0 && now - times[first] >= MINUTE) {
            shares -= sizes[first];
            money -= (long) prices[first] * sizes[first];
            first = (first + 1) % times.length;
            count--;
        }
    }

    /** Twice the room, with the oldest trade at position 0. */
    private void grow() {
        long[] newTimes = new long[count * 2];
        int[] newPrices = new int[count * 2];
        int[] newSizes = new int[count * 2];
        for (int i = 0; i < count; i++) {
            int from = (first + i) % count;
            newTimes[i] = times[from];
            newPrices[i] = prices[from];
            newSizes[i] = sizes[from];
        }
        times = newTimes;
        prices = newPrices;
        sizes = newSizes;
        first = 0;
    }
}
