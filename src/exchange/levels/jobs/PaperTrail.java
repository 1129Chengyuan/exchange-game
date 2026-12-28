package exchange.levels.jobs;

import desk.Amendment;
import exchange.core.Day;
import exchange.core.Day.Tone;
import java.util.ArrayList;
import java.util.List;

final class PaperTrail extends Job {
    PaperTrail() { super(6, "The paper trail", "PaperTrail"); }
    @Override public String problem() { return "An auditor reads the history of an order backwards, and one history never ends."; }
    @Override public List<String> skills() { return List.of("linked list", "references", "null"); }

    /** back is the position the last amendment points to, or -1 if the chain ends. */
    private record Try(boolean turn, int size, int back, String why) {}

    private static final List<Try> EXAMPLES = List.of(
        new Try(true, 3, -1, "The same three objects, in the other order. Return #1."),
        new Try(true, 0, -1, "An empty chain stays empty."),
        new Try(false, 3, -1, "It reaches null."),
        new Try(false, 4, 1, "After #1 it's back at #3, and then it goes on forever."),
        new Try(false, 1, 0, "#1 points to itself."));

    private static List<Shown> shown() {
        return EXAMPLES.stream().map(t -> {
            List<Amendment> all = chain(t.size);
            String in = arrows(all) + (t.back < 0 ? "null" : "#" + all.get(t.back).number + " ...");
            return new Shown((t.turn ? "reverse(" : "goesRound(") + in + ")", t.turn ? arrows(all.reversed()) + "null" : t.back >= 0, t.why);
        }).toList();
    }

    private static String arrows(List<Amendment> all) { return String.join("", all.stream().map(a -> "#" + a.number + " -> ").toList()); }

    @Override public String brief() {
        return """
            Every change to an order is stored as an `Amendment`. Each one points to the next through its field `next`, so together they form a chain. You're given the first one, and the last one's `next` is `null`. Lena, who checks these records, has two problems with them.

            ## What to write
            Finish the two methods in the class `PaperTrail`. Each call stands alone, and they have nothing to do with each other.

            ## Amendment reverse(Amendment first)
            The chain is in the wrong order. Turn it around, so the last amendment becomes the first.
            - Do it by changing the `next` fields. Lena needs the original objects, so don't create any amendments.
            - Return the amendment that is now first. The one that used to be first is now last, so its `next` must be `null`.
            - If `first` is `null`, the chain is empty. Return `null`.
            - This chain always ends.

            ## boolean goesRound(Amendment first)
            Some chains are damaged: the last amendment points back to an earlier one, so reading never ends.
            - Return `true` if following `next` from `first` never ends. It can lead back to the first amendment, to one in the middle, or to the last one itself.
            - Return `false` if it reaches `null`, or if `first` is `null`.
            - Don't change the chain.

            ## Example
            Each call stands alone. These are also the first chains in the log. Amendments are shortened to their number, and `->` is `next`.

            %s

            ## You can rely on
            - In a chain, every amendment is a different object.
            - Chains can have 300,000 amendments, and each method must take less than 2 seconds. A method that calls itself once for each amendment runs out of stack.
            """.formatted(example(shown()));
    }

    @Override public List<String> hints() {
        return List.of(
            "For `reverse`, walk along the chain once. At each amendment, make it point to the one you just came from.",
            "As soon as you change `now.next`, you've lost the rest of the chain. So save it in a variable first. You need three variables: the one before, the current one, and the one after.",
            "Start with `before = null` and `now = first`. While `now` isn't null: `after = now.next; now.next = before; before = now; now = after;`. At the end, `before` is the new first one.",
            "For `goesRound`, the simple way is to remember every amendment you've seen in a `HashSet`. If you meet one again, it goes round.",
            "It also works without remembering anything. Send two walkers along the chain, one taking single steps and one taking double steps. In a loop, the fast one catches up with the slow one, so `slow == fast`. Without a loop, `fast` or `fast.next` becomes null.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("while node is not None:", "while (node != null) { ... }"),
            row("a.next, b = b, a.next", "Amendment after = a.next;  a.next = b;  b = after;"),
            row("a is b", "a == b  // the very same object"),
            row("a == b", "a.equals(b)"));
    }

    @Override String code() {
        return """
            import desk.*;
            import java.util.*;

            public class PaperTrail {

                /**
                 * Turns the chain around by changing each next, and returns the amendment that is now first.
                 * first is null for an empty chain, and then so is the answer.
                 */
                public Amendment reverse(Amendment first) {
                    return first;
                }

                /** True if following next never ends. False if it reaches null. Changes nothing. */
                public boolean goesRound(Amendment first) {
                    return false;
                }
            }
            """;
    }

    interface Calls {
        Amendment reverse(Amendment first);
        boolean goesRound(Amendment first);
    }

    /** A chain numbered from n down to 1. */
    private static List<Amendment> chain(int n) {
        String[] what = {"price up", "price down", "more shares", "fewer shares", "new trader"};
        List<Amendment> all = new ArrayList<>();
        for (int i = n; i > 0; i--) all.add(new Amendment(i, what[i % what.length]));
        for (int i = 0; i + 1 < n; i++) all.get(i).next = all.get(i + 1);
        return all;
    }

    /** Follows a chain, but not forever. */
    private static List<Amendment> walk(Amendment a, int most) {
        List<Amendment> out = new ArrayList<>();
        for (; a != null && out.size() < most; a = a.next) out.add(a);
        return out;
    }

    private static String show(List<Amendment> all) { return all.isEmpty() ? "null, an empty chain" : list(all.stream().map(a -> "#" + a.number).toList()); }

    /** Has one chain turned around. Returns false if it went wrong. */
    private static boolean turn(Day day, Calls you, Day.Goal turned, int n) {
        List<Amendment> all = chain(n);
        day.event(n == 0 ? "Turn around an empty chain" : "Turn around a chain of " + n);
        day.led(Tone.PLAIN, "REVERSE", n + "");
        if (n > 0) day.line(Tone.DIM, "Chain: " + show(all));
        List<Amendment> got = walk(you.reverse(n == 0 ? null : all.getFirst()), n + 5);
        List<Amendment> want = all.reversed();
        boolean same = got.size() == n;
        for (int k = 0; same && k < n; k++) same = got.get(k) == want.get(k);
        boolean copies = !same && show(got).equals(show(want));
        return answer(day, turned, same, show(got), copies ? "the same amendments, but these are new ones" : show(want));
    }

    /** Asks about one chain. back is where the last one points, or -1 if it ends. Returns false if it went wrong. */
    private static boolean follow(Day day, Calls you, Day.Goal ends, int n, int back) {
        List<Amendment> all = chain(n);
        boolean round = back >= 0;
        if (round) all.getLast().next = all.get(back);
        day.event(n == 0 ? "Does an empty chain ever end?" : "Does this chain of " + n + " ever end?");
        day.led(round ? Tone.BAD : Tone.PLAIN, "GOES ROUND?", n + "");
        if (n > 0) day.line(Tone.DIM, "Chain: " + show(all) + (round ? ", then back to #" + all.get(back).number : ", then null"));
        boolean got = you.goesRound(n == 0 ? null : all.getFirst());
        if (!answer(day, ends, got == round, got ? "it goes round" : "it ends", round ? "it goes round" : "it ends")) return false;
        List<Amendment> after = walk(n == 0 ? null : all.getFirst(), n);
        return ends.expect(after.equals(all) && (n == 0 || all.getLast().next == (round ? all.get(back) : null)), "goesRound changed the chain");
    }

    @Override public List<exchange.core.Cases.Case> cases() { return JobTests.trail(); }

    @Override public void play(Day day) {
        Calls you = start(day, Calls.class);
        Day.Goal turned = day.goal("Chains are turned around");
        Day.Goal ends = day.goal("Finds the chains that never end");
        for (Try t : EXAMPLES) if (!(t.turn ? turn(day, you, turned, t.size) : follow(day, you, ends, t.size, t.back))) return;
        for (int i = 0; i < 22; i++) if (!turn(day, you, turned, i < 2 ? i + 1 : 2 + day.random.nextInt(i + 2))) return;
        for (int i = 0; i < 22; i++) {
            int n = i == 0 ? 0 : i == 1 ? 3 : 1 + day.random.nextInt(i + 3);
            if (!follow(day, you, ends, n, i == 0 ? -1 : i == 1 ? 0 : day.random.nextBoolean() ? day.random.nextInt(n) : -1)) return;
        }
        if (day.seed != 1) return;
        Day.Goal fast = day.goal("Copes with 300,000 amendments in under 2 seconds");
        List<Amendment> all = chain(300_000);
        Amendment got = big(day, fast, 2, "Turn around a chain of 300,000", () -> you.reverse(all.getFirst()));
        if (fast.failed()) return;
        List<Amendment> back = walk(got, 300_005);
        if (!answer(day, turned, back.size() == 300_000 && back.getFirst() == all.getLast() && back.getLast() == all.getFirst(), count(back.size(), "amendment"), "300,000 amendments, starting with #1")) return;
        List<Amendment> loop = chain(300_000);
        loop.getLast().next = loop.get(100_000);
        Boolean round = big(day, fast, 2, "Does this chain of 300,000 ever end?", () -> you.goesRound(loop.getFirst()));
        if (round != null) answer(day, ends, round, round ? "it goes round" : "it ends", "it goes round, back to #" + loop.get(100_000).number);
    }
}
