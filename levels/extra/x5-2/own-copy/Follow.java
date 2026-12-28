import desk.*;

/** Buys in step with the market's volume, on usual days and on days with news. */
public class Follow implements Strategy {

    private final int[] typical;
    private long traded; // what really traded since the order began
    private long rest;   // usual volume from this minute to the end

    public Follow(int[] typical) {
        this.typical = typical.clone(); // the caller may change its own array later
        for (int volume : typical) rest += volume;
    }

    @Override
    public int next(MarketState now) {
        if (now.minute() > 0) traded += now.marketVolume(); // the first one was before the order
        int soon = typical[now.minute()];
        int goal = (int) (now.target() * (traded + soon) / (traded + rest)); // multiply first, as a long
        rest -= soon;
        return Math.max(0, goal - now.done());
    }
}
