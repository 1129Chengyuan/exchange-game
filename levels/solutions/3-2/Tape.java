import java.util.*;

/** Remembers every trade, and adds up the ones from the last minute. */
public class Tape {

    private static final long MINUTE = 60_000;

    private record Print(long millis, int price, int shares) {}

    private final List<Print> trades = new ArrayList<>();

    public void trade(long millis, int price, int shares) {
        trades.add(new Print(millis, price, shares));
    }

    public long volume(long now) {
        long shares = 0;
        for (Print p : trades) {
            if (now - p.millis() < MINUTE) shares += p.shares();
        }
        return shares;
    }

    public double averagePrice(long now) {
        long money = 0;
        for (Print p : trades) {
            if (now - p.millis() < MINUTE) money += (long) p.price() * p.shares(); // too big for an int
        }
        long shares = volume(now);
        return shares == 0 ? 0 : (double) money / shares;
    }
}
