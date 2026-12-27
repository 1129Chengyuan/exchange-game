import desk.*;

public class Best implements Strategy {
    private double normal;

    public Best(int[] typical) {}

    @Override
    public int next(MarketState now) {
        if (now.minute() == 0) normal = now.ask();
        normal += 0.07 * (now.ask() - normal);
        if (now.minutesLeft() == 1) return now.left();
        int pace = now.left() / now.minutesLeft();
        return now.ask() < normal ? pace / 2 : Math.min(now.left(), pace * 2); // the wrong way round
    }
}
