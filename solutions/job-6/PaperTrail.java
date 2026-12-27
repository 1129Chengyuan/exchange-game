import desk.*;
import java.util.*;

public class PaperTrail {

    /**
     * Turns the chain around by changing each next, and returns the amendment that is now first.
     * first is null for an empty chain, and then so is the answer.
     */
    public Amendment reverse(Amendment first) {
        Amendment before = null, now = first;
        while (now != null) {
            Amendment after = now.next;
            now.next = before;
            before = now;
            now = after;
        }
        return before;
    }

    /** True if following next never ends. False if it reaches null. Changes nothing. */
    public boolean goesRound(Amendment first) {
        Amendment slow = first, fast = first;
        while (fast != null && fast.next != null) {
            slow = slow.next;
            fast = fast.next.next;
            if (slow == fast) return true; // only possible in a loop
        }
        return false;
    }
}
