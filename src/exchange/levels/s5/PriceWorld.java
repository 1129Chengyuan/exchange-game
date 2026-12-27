package exchange.levels.s5;

import desk.MarketState;
import desk.Strategy;
import java.util.Random;
import java.util.function.LongFunction;
import java.util.function.Supplier;

/**
 * A made-up market for one stock while one buy order is worked, minute by minute. The same seed gives the same day.
 *
 * The price wanders at random. Buying pushes the price up for that minute, and the bigger your share of the
 * minute's trading, the bigger the push. A small part of every push stays, so whatever you buy later costs more.
 *
 * Create one, change any settings, then loop: while (!over()) trade(strategy.next(now())).
 * Prices are in cents. Settings can't change once the day has started.
 */
public final class PriceWorld {
    /** Minutes from 9:30 to 16:00. */
    public static final int FULL_DAY = 390;

    /** What one minute's buying came to. averagePrice is 0 if nothing traded. ask is the price before you bought. */
    public record Fill(int minute, int asked, int shares, double averagePrice, int ask, int marketVolume) {}

    private final long seed;
    private final int start, minutes, target;
    private double price = 2500, volume = 5000, walk = 1, wobble, push = 60, lasting = 0.3, thin, quiet = 1, crash, burst = 1;
    private int crashAt = -1, crashOver = 1, burstAt = -1, burstFor;
    private boolean mirrored;

    private double[] path;
    private int[] volumes, offered;
    private int before, minute, done, arrival;
    private double pushed, cost;

    /** start is minutes after 9:30, so 240 is 13:30. The order must be finished `minutes` minutes later. */
    public PriceWorld(long seed, int start, int minutes, int target) {
        if (start < 0 || minutes < 1 || start + minutes > FULL_DAY || target < 1) throw new IllegalArgumentException("Bad window or target");
        this.seed = seed;
        this.start = start;
        this.minutes = minutes;
        this.target = target;
    }

    // ---------------------------------------------------------------- settings

    /** Starting price in cents. */
    public PriceWorld price(double cents) { fresh(); price = cents; return this; }
    /** Shares everyone else trades in an average minute of the whole day. */
    public PriceWorld volume(double shares) { fresh(); volume = shares; return this; }
    /** How far the price wanders in a typical minute, in cents. These moves last. */
    public PriceWorld walk(double cents) { fresh(); walk = cents; return this; }
    /** Size of short dips and spikes in cents. These fade away again over several minutes. */
    public PriceWorld wobble(double cents) { fresh(); wobble = cents; return this; }
    /** Cents above the ask you would pay if you were all of a minute's trading. A tenth of the trading pays a tenth of it. */
    public PriceWorld push(double cents) { fresh(); push = cents; return this; }
    /** Cents the price rises for good each time you buy one average minute's volume. */
    public PriceWorld lasting(double cents) { fresh(); lasting = cents; return this; }
    /** Chance from 0 to 1 that a minute has very few shares for sale. The last minute never does. */
    public PriceWorld thin(double chance) { fresh(); thin = chance; return this; }
    /** Multiplies the whole day's volume, so 0.4 is a quiet day. typical() doesn't know about it. */
    public PriceWorld busy(double times) { fresh(); quiet = times; return this; }
    /** News: volume is multiplied for some minutes, counted from the start of the order. typical() doesn't know. */
    public PriceWorld burst(int atMinute, int forMinutes, double times) { fresh(); burstAt = atMinute; burstFor = forMinutes; burst = times; return this; }
    /** A sell-off: the price falls this many cents over some minutes and stays down. A negative number is a jump up. */
    public PriceWorld crash(int atMinute, int overMinutes, double cents) { fresh(); crashAt = atMinute; crashOver = Math.max(1, overMinutes); crash = cents; return this; }
    /** Flips every random price move. Averaging a day with its mirror cancels out luck. */
    public PriceWorld mirrored(boolean on) { fresh(); mirrored = on; return this; }

    private void fresh() { if (path != null) throw new IllegalStateException("The day has already started"); }

    // ---------------------------------------------------------------- the day

    private void open() {
        if (path != null) return;
        Random v = new Random(seed * 7919 + 1), p = new Random(seed * 104729 + 2);
        volumes = new int[minutes];
        offered = new int[minutes];
        double today = quiet * Math.exp(0.25 * v.nextGaussian()), mood = 0;
        before = start == 0 ? 0 : (int) (usual(start - 1) * today);
        for (int i = 0; i < minutes; i++) {
            mood = 0.93 * mood + 0.12 * v.nextGaussian();
            double x = usual(start + i) * today * Math.exp(mood + 0.35 * v.nextGaussian());
            if (i >= burstAt && i < burstAt + burstFor) x *= burst;
            volumes[i] = Math.max(1, (int) x);
            double some = v.nextDouble();
            boolean few = v.nextDouble() < thin;
            offered[i] = Math.max(1, (int) (x * (few ? 0.02 + 0.05 * some : 15 + 10 * some)));
        }
        offered[minutes - 1] = Math.max(offered[minutes - 1], target); // so an order can always be finished
        double[] made = new double[minutes];
        double far = 0, dip = wobble * p.nextGaussian(), sign = mirrored ? -1 : 1;
        for (int i = 0; i < minutes; i++) {
            if (i > 0) {
                far += walk * p.nextGaussian();
                dip = 0.85 * dip + wobble * Math.sqrt(1 - 0.85 * 0.85) * p.nextGaussian();
            }
            double fallen = crashAt < 0 || i < crashAt ? 0 : crash * Math.min(1, (i - crashAt + 1) / (double) crashOver);
            made[i] = price + sign * (far + dip) - fallen;
        }
        path = made;
        arrival = ask();
    }

    /** Busy after the open, quiet at midday, busiest at the close: a U shape. Averages about `volume`. */
    private double usual(int minuteOfDay) {
        return volume * (0.55 + 1.7 * Math.exp(-minuteOfDay / 40.0) + 2.6 * Math.exp(-(FULL_DAY - 1 - minuteOfDay) / 40.0));
    }

    /** Volume on an ordinary day for each minute of the order. Always at least 1. */
    public int[] typical() {
        int[] out = new int[minutes];
        for (int i = 0; i < minutes; i++) out[i] = Math.max(1, (int) usual(start + i));
        return out;
    }

    private int ask() { return Math.max(2, (int) Math.round(path[minute] + pushed + 1)); }

    /** What the strategy sees at the start of this minute. */
    public MarketState now() {
        open();
        if (over()) throw new IllegalStateException("The time is up");
        int ask = ask();
        return new MarketState(minute, minutes, done, target, Math.max(1, ask - 2), ask, offered[minute], minute == 0 ? before : volumes[minute - 1]);
    }

    /** Buys up to this many shares, then moves to the next minute. Check the number with wrongWith first. */
    public Fill trade(int asked) {
        MarketState now = now();
        String wrong = wrongWith(asked, now);
        if (wrong != null) throw new IllegalArgumentException(wrong);
        int n = Math.min(asked, offered[minute]), others = volumes[minute];
        double each = n == 0 ? 0 : now.ask() + push * n / ((double) n + others);
        cost += each * n;
        done += n;
        pushed += lasting * n / volume;
        return new Fill(minute++, asked, n, each, now.ask(), others);
    }

    /** Why this answer can't be used, or null if it's fine. */
    public static String wrongWith(int asked, MarketState now) {
        if (asked < 0) return String.format("next returned %,d. You can't buy fewer than 0 shares", asked);
        if (asked > now.left()) return String.format("next returned %,d, but only %,d are left to buy", asked, now.left());
        return null;
    }

    /** True at the deadline. A finished order keeps running until then, with 0 left. */
    public boolean over() { return minute >= minutes; }
    public boolean finished() { return done == target; }
    public int minute() { return minute; }
    public int minutes() { return minutes; }
    public int done() { return done; }
    public int target() { return target; }
    /** The ask when the order arrived, in cents. */
    public int arrival() { open(); return arrival; }
    /** What this minute's ask would be if you had never traded. */
    public double withoutYou(int atMinute) { open(); return path[atMinute] + 1; }
    /** Average price paid so far in cents, or 0 before the first fill. */
    public double averagePrice() { return done == 0 ? 0 : cost / done; }
    /** Cents per share worse than the arrival price. Lower is better, and below zero means cheaper. */
    public double slippage() { return done == 0 ? 0 : averagePrice() - arrival(); }

    /** Time of day at the start of a minute of the order, such as 13:30. */
    public String clock(int atMinute) {
        int t = 9 * 60 + 30 + start + atMinute;
        return String.format("%d:%02d", t / 60, t % 60);
    }

    // ---------------------------------------------------------------- many days

    /** The result of the same order on many days. problem is null if every order was finished properly. */
    public record Average(double slippage, String problem) {}

    /**
     * Average slippage over `days` days, each played as it is and again mirrored, so luck with the price cancels.
     * world must return a new PriceWorld for each seed. A new strategy is made for every day.
     */
    public static Average average(LongFunction<PriceWorld> world, long firstSeed, int days, Supplier<Strategy> strategy) {
        double total = 0;
        for (int i = 0; i < days * 2; i++) {
            PriceWorld w = world.apply(firstSeed + i / 2).mirrored(i % 2 == 1);
            Strategy s = strategy.get();
            while (!w.over()) {
                MarketState now = w.now();
                int n = s.next(now);
                String wrong = wrongWith(n, now);
                if (wrong != null) return new Average(0, String.format("On day %d at %s, %s", i / 2 + 1, w.clock(now.minute()), wrong));
                w.trade(n);
            }
            if (!w.finished()) return new Average(0, String.format("Day %d ended with %,d shares not bought", i / 2 + 1, w.target() - w.done()));
            total += w.slippage();
        }
        return new Average(total / (days * 2), null);
    }
}
