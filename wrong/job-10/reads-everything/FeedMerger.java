import desk.*;
import java.util.*;

public class FeedMerger {

    private final List<Tick> all = new ArrayList<>();
    private int at;

    public FeedMerger(List<Iterator<Tick>> feeds) {
        for (Iterator<Tick> feed : feeds) feed.forEachRemaining(all::add);
        all.sort(Comparator.comparingLong(Tick::millis));
    }

    public Tick next() {
        return at < all.size() ? all.get(at++) : null;
    }
}
