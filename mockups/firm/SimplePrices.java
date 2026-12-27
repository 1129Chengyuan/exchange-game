import desk.*;
import java.util.*;

/** A first try at 3-1: correct, but it keeps every price in one list and sorts it to answer. */
public class SimplePrices {
    private final List<int[]> levels = new ArrayList<>(); // side, price, shares

    public void on(Update u) {
        int s = u.side() == Side.BUY ? 0 : 1;
        levels.removeIf(l -> l[0] == s && l[1] == u.price());
        if (u.shares() > 0) levels.add(new int[] {s, u.price(), u.shares()});
    }

    public List<PriceLevel> depth(Side side, int n) {
        int s = side == Side.BUY ? 0 : 1;
        List<PriceLevel> all = new ArrayList<>();
        for (int[] l : levels) if (l[0] == s) all.add(new PriceLevel(l[1], l[2]));
        all.sort(Comparator.comparingInt(PriceLevel::price));
        if (s == 0) Collections.reverse(all);
        return new ArrayList<>(all.subList(0, Math.min(n, all.size())));
    }
}
