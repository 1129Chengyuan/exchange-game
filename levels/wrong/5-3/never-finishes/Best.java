import desk.*;

public class Best implements Strategy {
    private int first;
    public Best(int[] typical) {}

    @Override
    public int next(MarketState now) {
        if (first == 0) first = now.ask();
        return now.ask() <= first ? Math.min(2000, now.left()) : 0;
    }
}
