import java.util.*;

public class MedianPrice {

    /** The lower half with its biggest in front, and the upper half with its smallest in front. */
    private final PriorityQueue<Integer> low = new PriorityQueue<>(Comparator.reverseOrder());
    private final PriorityQueue<Integer> high = new PriorityQueue<>();

    /** Adds a price in cents. */
    public void add(int price) {
        // Passing it through the lower half makes sure the biggest one moves up.
        low.offer(price);
        high.offer(low.poll());
        if (high.size() > low.size()) low.offer(high.poll());
    }

    /** The middle of all prices so far. Halfway between the middle two for an even number, 0 for none. */
    public double median() {
        if (low.isEmpty()) return 0;
        return low.size() > high.size() ? low.peek() : (low.peek() + high.peek()) / 2.0;
    }
}
