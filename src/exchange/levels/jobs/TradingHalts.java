package exchange.levels.jobs;

import exchange.core.Day;
import exchange.core.Day.Tone;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class TradingHalts extends Job {
    TradingHalts() { super(4, "Closed again", "Halts"); }
    @Override public String problem() { return "Three departments report the same trading halts, and nobody knows when the market was really closed."; }
    @Override public List<String> skills() { return List.of("intervals", "sorting", "int[][]"); }

    private static final int[][][] EXAMPLES = {{{600, 630}, {700, 710}, {620, 645}}, {{630, 640}, {600, 630}}, {{600, 700}, {620, 630}}, {}};

    private static List<Shown> shown() {
        String[] why = {"600 to 630 and 620 to 645 overlap. 700 to 710 stands alone.", "One ends at 630 and the other starts at 630, so they touch.",
            "620 to 630 lies inside 600 to 700.", "No records, no halts."};
        List<Shown> out = new ArrayList<>();
        for (int i = 0; i < EXAMPLES.length; i++) out.add(new Shown("merge(" + rows(EXAMPLES[i]) + ")", rows(right(EXAMPLES[i], 24 * 60)), why[i]));
        return out;
    }

    private static String rows(int[][] halts) { return "{" + String.join(", ", Arrays.stream(halts).map(h -> "{" + h[0] + ", " + h[1] + "}").toList()) + "}"; }

    @Override public String brief() {
        return """
            A trading halt is a time when an exchange stops all trading in a stock, often because of news. Three departments wrote down the halts, so records overlap and come in no order. Work out when the market was really closed.

            ## What to write
            Finish `merge(halts)` in the class `Halts`. Each call stands alone.

            `halts` has one row for each record. In a row, `halt[0]` is the start and `halt[1]` is the end, both in minutes.

            ## The rules
            1. If two halts overlap, they're one halt, from the earlier start to the later end.
            2. If one ends exactly when another starts, such as 600 to 630 and 630 to 640, they're one halt too.
            3. This carries on: a joined halt can overlap or touch more halts, and then those are joined as well.
            4. A halt that lies completely inside another adds nothing.

            ## What to return
            The halts that are left, as rows of `{start, end}`, sorted by start. If `halts` is empty, return an empty array.

            ## Example
            Each call stands alone. These are also the first days in the log. The log shows the same minutes as times of day, so 600 is 10:00.

            %s

            ## You can rely on
            - The end is always later than the start, and no number is below 0.
            - The records are in no particular order, and the same one can appear twice.
            - You may change the array you were given, and use its rows in your answer.
            - With 200,000 records, it must take less than 2 seconds. Comparing every record with every other is too slow.
            """.formatted(example(shown()));
    }

    @Override public List<String> hints() {
        return List.of(
            "In the order they come, any record could overlap any other. What order would make sure a record can only overlap the ones just before it?",
            "Sort by start. `Arrays.sort(halts, Comparator.comparingInt(h -> h[0]))` sorts the rows by their first number. Now each halt either joins the last one in your result, or starts a new one.",
            "Build the result in a `List<int[]>`. If the list is empty, or `halt[0]` is greater than the last end, add the halt. Otherwise make the last end longer.",
            "When you make it longer, use `Math.max(last[1], halt[1])`, because a short halt can lie inside a long one. At the end, `list.toArray(new int[0][])` turns the list into an `int[][]`.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("halts.sort(key=lambda h: h[0])", "Arrays.sort(halts, Comparator.comparingInt(h -> h[0]));"),
            row("result[-1]", "result.getLast()"),
            row("result.append([a, b])", "result.add(new int[] {a, b});"),
            row("return result", "return result.toArray(new int[0][]);"));
    }

    @Override String code() {
        return """
            import java.util.*;

            public class Halts {

                /** Each row is {start, end}. Returns them joined where they overlap or touch, sorted by start. */
                public int[][] merge(int[][] halts) {
                    return new int[0][];
                }
            }
            """;
    }

    interface Calls { int[][] merge(int[][] halts); }

    @Override public List<exchange.core.Cases.Case> cases() { return JobTests.halts(halts -> right(halts, 24 * 60)); }

    @Override public void play(Day day) {
        Calls you = start(day, Calls.class);
        Day.Goal right = day.goal("Every halt is right");
        List<int[][]> first = new ArrayList<>(List.of(EXAMPLES));
        first.addAll(List.of(new int[][] {{600, 630}}, new int[][] {{640, 650}, {600, 610}}));
        for (int i = 0; i < 45; i++) {
            int[][] in = i < first.size() ? first.get(i) : new int[2 + i / 4][];
            if (i >= first.size()) for (int k = 0; k < in.length; k++) {
                int s = 570 + 5 * day.random.nextInt(78);
                in[k] = new int[] {s, s + 5 * day.random.nextInt(1, k % 5 == 0 ? 18 : 5)};
            }
            int[][] want = right(in, 24 * 60);
            day.event(in.length == 0 ? "A day without halts" : "Day " + (i + 1) + ": " + count(in.length, "record"));
            day.led(Tone.PLAIN, "HALTS", in.length + "");
            if (in.length > 0) day.line(Tone.DIM, "Records: " + show(in));
            int[][] copy = new int[in.length][];
            for (int k = 0; k < in.length; k++) copy[k] = in[k].clone();
            int[][] got = you.merge(copy);
            if (!answer(day, right, Arrays.deepEquals(got, want), show(got), show(want))) return;
        }
        if (day.seed != 1) return;
        Day.Goal fast = day.goal("Joins 200,000 records in under 2 seconds");
        int[][] many = new int[200_000][];
        for (int k = 0; k < many.length; k++) { int s = day.random.nextInt(9_000_000); many[k] = new int[] {s, s + 1 + day.random.nextInt(40)}; }
        int[][] want = right(many, 9_000_100);
        int[][] got = big(day, fast, 2, "The archive: 200,000 records", () -> you.merge(many));
        if (!fast.failed()) answer(day, right, Arrays.deepEquals(got, want), got == null ? "null" : count(got.length, "halt"), count(want.length, "halt") + ", first " + show(Arrays.copyOf(want, 3)));
    }

    /** Marks the minutes that were closed, and the borders between minutes that lie inside a halt. */
    private static int[][] right(int[][] halts, int end) {
        int[] change = new int[end * 2 + 4];
        for (int[] h : halts) { change[2 * h[0]]++; change[2 * h[1] + 1]--; }
        List<int[]> out = new ArrayList<>();
        for (int i = 0, open = 0, from = 0; i < change.length; i++) {
            if (change[i] == 0) continue;
            if (open == 0) from = i / 2;
            open += change[i];
            if (open == 0) out.add(new int[] {from, i / 2});
        }
        return out.toArray(new int[0][]);
    }

    private static String show(int[][] halts) {
        if (halts == null) return "null";
        return list(Arrays.stream(halts).map(h -> h == null || h.length != 2 ? Arrays.toString(h) : h[0] < 0 || h[1] >= 1440 ? h[0] + " to " + h[1] : clock(h[0]) + " to " + clock(h[1])).toList());
    }
}
