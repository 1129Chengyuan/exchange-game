package exchange.levels.jobs;

import exchange.core.Day;
import exchange.core.Day.Tone;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

final class RuleBrackets extends Job {
    RuleBrackets() { super(2, "One bracket short", "RuleChecker"); }
    @Override public String problem() { return "A trader's rule had a bracket missing, and it bought all night."; }
    @Override public List<String> skills() { return List.of("stack", "ArrayDeque", "charAt"); }

    private static final String[] EXAMPLES = {"(price > 5)", "price > 5)", "(a [b)", "(a (b)", ""};

    private static List<Shown> shown() {
        String[] why = {"The only bracket is closed by the right kind.", "Nothing is open when `)` arrives at index 9.",
            "At index 5, `)` tries to close the `[` at index 3. That's the wrong kind.", "`)` closes the bracket at index 3. The one at index 0 is never closed.", "An empty rule has no mistakes."};
        List<Shown> out = new ArrayList<>();
        for (int i = 0; i < EXAMPLES.length; i++) out.add(new Shown("firstMistake(\"" + EXAMPLES[i] + "\")", right(EXAMPLES[i]), why[i]));
        return out;
    }

    @Override public String brief() {
        return """
            Ivo writes trading rules such as `(price > 5 and [size < 3 or {late}])`. One had a bracket missing, and the program bought all night. Find the first mistake in a rule before it's switched on.

            ## What to write
            Finish `firstMistake(rule)` in the class `RuleChecker`. It's called once for each rule, and rules have nothing to do with each other.

            There are three kinds of brackets: `()`, `[]`, and `{}`. Every other character is ignored.

            ## The rules
            Go through the rule from left to right.
            1. An opening bracket, `(`, `[`, or `{`, is open until something closes it.
            2. A closing bracket, `)`, `]`, or `}`, closes the most recent bracket that's still open.
            3. If nothing is open, or the most recent open bracket is of another kind, that's a mistake. Return the index of this closing bracket and stop.
            4. If you reach the end and some brackets are still open, return the index of the first of those, the one furthest to the left.
            5. If you reach the end and nothing is open, return `-1`.

            Indexes start at 0 and count every character, spaces too.

            ## Example
            Each call stands alone. These are also the first rules in the log.

            %s

            ## You can rely on
            - `rule` is never null. It can be empty, or have no brackets at all. Both return `-1`.
            - Most rules are short, but one written by a machine has 600,000 brackets, opened up to 300,000 deep. It must take less than 2 seconds.
            """.formatted(example(shown()));
    }

    @Override public List<String> hints() {
        return List.of(
            "When you reach a closing bracket, only one earlier bracket matters: the most recent one that's still open. Once that's closed, the one before it matters. What holds things so the last one in comes out first?",
            "That's a stack: `Deque<Integer> open = new ArrayDeque<>();`, with `push`, `pop`, and `isEmpty`. Put the index of each opening bracket on it, not the character. `rule.charAt(index)` gets the character back, and the index is what you may have to return.",
            "At a closing bracket: if `open.isEmpty()`, return `i`. Otherwise `open.pop()` gives the index of the bracket it closes. If the two aren't the same kind, return `i`.",
            "To compare kinds: with `\"([{\"` and `\")]}\"`, two brackets match when `\"([{\".indexOf(a)` equals `\")]}\".indexOf(b)`. `indexOf` gives -1 for any other character, which tells you what to ignore.",
            "At the end, the first bracket that was never closed is at the bottom of the stack: `open.isEmpty() ? -1 : open.peekLast()`.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("stack = []", "Deque<Integer> stack = new ArrayDeque<>();"),
            row("stack.append(i)", "stack.push(i);"),
            row("stack.pop()", "stack.pop()"),
            row("stack[0]", "stack.peekLast()  // push adds at the front"),
            row("for i, c in enumerate(s):", "for (int i = 0; i < s.length(); i++) { char c = s.charAt(i); ... }"),
            row("c in \"([{\"", "\"([{\".indexOf(c) >= 0"));
    }

    @Override String code() {
        return """
            import java.util.*;

            public class RuleChecker {

                /**
                 * The index of the first closing bracket that closes nothing or the wrong kind. If there is none,
                 * the index of the first bracket that's never closed. -1 if all brackets are right.
                 */
                public int firstMistake(String rule) {
                    return -1;
                }
            }
            """;
    }

    interface Calls { int firstMistake(String rule); }

    @Override public List<exchange.core.Cases.Case> cases() { return JobTests.ruleChecker(); }

    @Override public void play(Day day) {
        Calls you = start(day, Calls.class);
        Day.Goal right = day.goal("Every mistake is found where it is");
        List<String> first = new ArrayList<>(List.of(EXAMPLES));
        first.addAll(List.of("(price > 5", "(size < 3]", "(price > 5 and (size < 3))", "([late)]", "no brackets here", "{[()]}", "(()("));
        for (int i = 0; i < 60; i++) {
            String rule = i < first.size() ? first.get(i) : damage(rule(day.random, 1 + i / 12), day.random);
            int want = right(rule);
            day.event(rule.isEmpty() ? "An empty rule" : "Rule: " + rule);
            day.led(want < 0 ? Tone.DEAL : Tone.BAD, "RULE " + (i + 1), want < 0 ? "FINE" : "BROKEN");
            int got = you.firstMistake(rule);
            if (!answer(day, right, got == want, say(got, rule), say(want, rule))) return;
        }
        if (day.seed != 1) return;
        Day.Goal deep = day.goal("Copes with a very long rule");
        String longRule = "(".repeat(300_000) + ")".repeat(299_999) + "]";
        Integer got = big(day, deep, 2, "A rule written by a machine, with 600,000 brackets", () -> you.firstMistake(longRule));
        if (got != null) answer(day, right, got == 599_999, "" + got, "599999");
    }

    private static String say(int at, String rule) {
        return at == -1 ? "-1, no mistake" : at >= 0 && at < rule.length() ? at + ", the " + rule.charAt(at) : at + "";
    }

    private static int right(String rule) {
        int[] open = new int[rule.length()];
        int n = 0;
        for (int i = 0; i < rule.length(); i++) {
            int kind = "([{)]}".indexOf(rule.charAt(i));
            if (kind < 0) continue;
            if (kind < 3) open[n++] = i;
            else if (n == 0 || "([{".indexOf(rule.charAt(open[--n])) != kind - 3) return i;
        }
        return n == 0 ? -1 : open[0];
    }

    private static String rule(Random r, int depth) {
        String[] simple = {"price > 5", "size < 3", "late", "bid = ask", "volume > 900"};
        if (depth == 0) return simple[r.nextInt(simple.length)];
        String inside = rule(r, depth - 1) + (r.nextInt(3) > 0 ? (r.nextBoolean() ? " and " : " or ") + rule(r, r.nextInt(depth)) : "");
        int kind = r.nextInt(3);
        return "([{".charAt(kind) + inside + ")]}".charAt(kind);
    }

    /** Leaves out or changes one character in most rules. */
    private static String damage(String rule, Random r) {
        if (r.nextInt(4) == 0) return rule;
        while (true) {
            int at = r.nextInt(rule.length());
            if ("([{)]}".indexOf(rule.charAt(at)) < 0) continue;
            return rule.substring(0, at) + (r.nextBoolean() ? "" : "([{)]}".charAt(r.nextInt(6))) + rule.substring(at + 1);
        }
    }
}
