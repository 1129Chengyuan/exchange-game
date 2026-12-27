import desk.*;

public class Best implements Strategy {

    public Best(int[] typical) {}

    @Override
    public int next(MarketState now) {
        return -1;
    }
}
