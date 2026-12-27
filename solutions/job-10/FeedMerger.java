import desk.*;
import java.util.*;

public class FeedMerger {

    /** The first unread tick of a feed, and which feed that was. */
    private record Head(Tick tick, int feed) {}

    private final List<Iterator<Tick>> feeds;
    private final PriorityQueue<Head> heads = new PriorityQueue<>(
            Comparator.comparingLong((Head h) -> h.tick().millis()).thenComparingInt(Head::feed));

    /** One iterator for each feed. Each gives its ticks in order of time, and may have none at all. */
    public FeedMerger(List<Iterator<Tick>> feeds) {
        this.feeds = feeds;
        for (int i = 0; i < feeds.size(); i++) read(i);
    }

    /** The earliest tick not returned yet, or null when there are no more. Ties go to the earlier feed. */
    public Tick next() {
        Head first = heads.poll();
        if (first == null) return null;
        read(first.feed());
        return first.tick();
    }

    private void read(int feed) {
        Iterator<Tick> ticks = feeds.get(feed);
        if (ticks.hasNext()) heads.offer(new Head(ticks.next(), feed));
    }
}
