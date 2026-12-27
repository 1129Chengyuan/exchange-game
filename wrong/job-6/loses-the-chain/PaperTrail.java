import desk.*;
import java.util.*;

public class PaperTrail {

    /** Turns the chain around, using the same amendments, and returns the new first one. */
    public Amendment reverse(Amendment first) {
        Amendment before = null, now = first;
        while (now != null) {
            now.next = before;
            before = now;
            now = now.next;
        }
        return before;
    }

    /** True if the chain leads back into itself, so it never ends. */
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
