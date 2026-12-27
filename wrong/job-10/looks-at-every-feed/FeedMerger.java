import desk.*;
import java.util.*;

public class FeedMerger {

    private final List<Iterator<Tick>> feeds;
    private final List<Tick> heads = new ArrayList<>();

    public FeedMerger(List<Iterator<Tick>> feeds) {
        this.feeds = feeds;
        for (Iterator<Tick> feed : feeds) heads.add(feed.hasNext() ? feed.next() : null);
    }

    public Tick next() {
        int best = -1;
        for (int i = 0; i < heads.size(); i++)
            if (heads.get(i) != null && (best < 0 || heads.get(i).millis() < heads.get(best).millis())) best = i;
        if (best < 0) return null;
        Tick tick = heads.get(best);
        heads.set(best, feeds.get(best).hasNext() ? feeds.get(best).next() : null);
        return tick;
    }
}
