import java.util.*;

public class RuleChecker {

    private static final String OPENING = "([{", CLOSING = ")]}";

    /** The index of the first mistake, or -1 if all brackets are right. */
    public int firstMistake(String rule) {
        Deque<Integer> open = new ArrayDeque<>(); // indexes of brackets not closed yet, latest on top
        for (int i = 0; i < rule.length(); i++) {
            char c = rule.charAt(i);
            if (OPENING.indexOf(c) >= 0) open.push(i);
            int kind = CLOSING.indexOf(c);
            if (kind < 0) continue;
            if (open.isEmpty()) return i;
            int opener = open.pop();
            if (rule.charAt(opener) != OPENING.charAt(kind)) return opener;
        }
        return open.isEmpty() ? -1 : open.peekLast();
    }
}
