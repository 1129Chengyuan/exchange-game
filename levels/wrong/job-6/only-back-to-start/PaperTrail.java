import desk.*;
import java.util.*;

public class PaperTrail {

    /** Turns the chain around, using the same amendments, and returns the new first one. */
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

    /** True if the chain leads back into itself, so it never ends. */
    public boolean goesRound(Amendment first) {
        Amendment slow = first, fast = first;
        while (fast != null && fast.next != null) {
            fast = fast.next;
            if (fast == first) return true;
        }
        return false;
    }
}
