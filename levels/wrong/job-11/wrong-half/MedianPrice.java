import java.util.*;

public class MedianPrice {

    /** The lower half with its biggest in front, and the upper half with its smallest in front. */
    private final PriorityQueue<Integer> low = new PriorityQueue<>(Comparator.reverseOrder());
    private final PriorityQueue<Integer> high = new PriorityQueue<>();

    /** Adds a price in cents. */
    public void add(int price) {
        // Passing it through the lower half makes sure the biggest one moves up.
        if (low.size() > high.size()) high.offer(price);
        else low.offer(price);
    }

    /** The middle price, halfway between the middle two for an even number, or 0 if there are none. */
    public double median() {
        if (low.isEmpty()) return 0;
        return low.size() > high.size() ? low.peek() : (low.peek() + high.peek()) / 2.0;
    }
}
