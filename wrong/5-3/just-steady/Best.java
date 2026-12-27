import desk.*;

public class Best implements Strategy {
    private final Strategy steady = new Steady();

    public Best(int[] typical) {}

    @Override public int next(MarketState now) { return steady.next(now); }
}
