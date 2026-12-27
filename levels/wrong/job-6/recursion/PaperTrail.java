import desk.*;
import java.util.*;

public class PaperTrail {

    /** Turns the chain around, using the same amendments, and returns the new first one. */
    public Amendment reverse(Amendment first) {
        if (first == null || first.next == null) return first;
        Amendment last = reverse(first.next);
        first.next.next = first;
        first.next = null;
        return last;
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
