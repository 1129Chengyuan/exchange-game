import java.util.*;

/** Remembers what traded in the last minute. */
public class Tape {

    private static final long MINUTE = 60_000;

    private record Print(long millis, int price, int shares) {
        long money() { return (long) price * shares; }
    }

    /** Oldest first. The totals always match what's in here. */
    private final Deque<Print> recent = new ArrayDeque<>();
    private long shares = 0;
    private long money = 0;

    public void trade(long millis, int price, int shares) {
        Print print = new Print(millis, price, shares);
        recent.addLast(print);
        this.shares += shares;
        this.money += print.money();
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
        while (!recent.isEmpty() && now - recent.peekFirst().millis() >= MINUTE) {
            Print old = recent.pollFirst();
            shares -= old.shares();
            money -= old.money();
        }
    }
}
