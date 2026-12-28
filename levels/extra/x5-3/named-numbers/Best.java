import desk.*;

/**
 * Follows the usual volume, then buys more when the minute looks busy and when the price is
 * below its recent average. Working from what's left keeps it on time after any detour.
 */
public class Best implements Strategy {

    private static final double MEMORY = 0.07; // how fast the average follows the price
    private static final double EAGERNESS = 0.1; // change in pace per cent of price difference
    private static final double QUIETEST = 0.3; // never slow down more than this for a quiet minute
    private static final double FASTEST = 3; // never go faster than this many times the pace

    private final int[] typical;
    private long usualLeft; // usual volume from this minute to the end
    private double normalPrice;
    private double supplySum; // shares for sale compared with usual volume, added up over the minutes

    public Best(int[] typical) {
        this.typical = typical;
        for (int volume : typical) usualLeft += volume;
    }

    @Override
    public int next(MarketState now) {
        int usual = typical[now.minute()];
        double pace = (double) now.left() * usual / usualLeft;
        usualLeft -= usual;
        double wanted = pace * busyness(now, usual) * bargain(now);
        if (now.minutesLeft() == 1) return now.left();
        return (int) Math.min(wanted, now.left());
    }

    /** Above 1 when more shares are for sale than this day has led us to expect. */
    private double busyness(MarketState now, int usual) {
        double supply = (double) now.askShares() / usual;
        supplySum += supply;
        double average = supplySum / (now.minute() + 1);
        return Math.clamp(supply / average, QUIETEST, FASTEST);
    }

    /** Above 1 when the price is lower than normal, below 1 when it's higher. */
    private double bargain(MarketState now) {
        if (now.minute() == 0) normalPrice = now.ask();
        normalPrice += MEMORY * (now.ask() - normalPrice);
        return Math.clamp(1 - EAGERNESS * (now.ask() - normalPrice), 0, FASTEST);
    }
}
