import desk.*;
import java.util.*;

/**
 * Follows the usual volume, then buys more when the minute looks busy and when the price is
 * below its recent average. Working from what's left keeps it on time after any detour.
 */
public class Best implements Strategy {

    /** Follows a number slowly. The first number it sees is where it starts. */
    private static class Average {
        private final double memory; // how fast it follows, from 0 to 1
        private double value;
        private boolean started;

        Average(double memory) {
            this.memory = memory;
        }

        /** Takes in one more number and returns the new average. */
        double add(double x) {
            value = started ? value + memory * (x - value) : x;
            started = true;
            return value;
        }
    }

    private static final double EAGERNESS = 0.1; // change in pace per cent of price difference

    private final int[] typical;
    private final Average price = new Average(0.07);
    private final Average supply = new Average(0.07); // shares for sale compared with usual volume

    public Best(int[] typical) {
        this.typical = typical;
    }

    @Override
    public int next(MarketState now) {
        int usual = typical[now.minute()];
        int usualLeft = Arrays.stream(typical, now.minute(), typical.length).sum();
        double pace = (double) now.left() * usual / usualLeft;
        double wanted = pace * busyness(now, usual) * bargain(now);
        if (now.minutesLeft() == 1) return now.left();
        return (int) Math.min(wanted, now.left());
    }

    /** Above 1 when more shares are for sale than this day has led us to expect. */
    private double busyness(MarketState now, int usual) {
        double ratio = (double) now.askShares() / usual;
        return Math.clamp(ratio / supply.add(ratio), 0.3, 3);
    }

    /** Above 1 when the price is lower than normal, below 1 when it's higher. */
    private double bargain(MarketState now) {
        return Math.clamp(1 - EAGERNESS * (now.ask() - price.add(now.ask())), 0, 3);
    }
}
