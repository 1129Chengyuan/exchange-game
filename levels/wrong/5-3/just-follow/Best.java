import desk.*;

public class Best implements Strategy {
    private final Strategy follow;

    public Best(int[] typical) { follow = new Follow(typical); }

    @Override public int next(MarketState now) { return follow.next(now); }
}
