import desk.*;

public class Best implements Strategy {
    public Best(int[] typical) {}
    @Override public int next(MarketState now) { return now.minute() % 2 == 0 ? 100 : 0; }
}
