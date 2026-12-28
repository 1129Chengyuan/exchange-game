package exchange.levels.jobs;

import desk.Company;
import exchange.core.Day;
import exchange.core.Day.Tone;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

final class WhoOwnsWhat extends Job {
    WhoOwnsWhat() { super(7, "Who owns what", "Holdings"); }
    @Override public String problem() { return "One owner hides behind twelve companies, and the law wants one number."; }
    @Override public List<String> skills() { return List.of("tree", "recursion", "records"); }

    private static final Company TREE = new Company("Oak", 100, List.of(new Company("Elm", 50, List.of()), new Company("Ash", 20, List.of(new Company("Fir", 5, List.of())))));
    private static final Company ALONE = new Company("Oak", 0, List.of());

    private static List<Shown> shown() {
        return List.of(
            new Shown("totals(" + text(TREE) + ")", new TreeMap<>(right(TREE)), "Fir and Elm own nothing, so they keep 5 and 50. Ash controls 20 + 5 = 25. Oak controls 100 + 50 + 25 = 175."),
            new Shown("totals(" + text(ALONE) + ")", right(ALONE), "One company with nothing is still in the map."));
    }

    private static String text(Company c) { return c.name() + " " + c.shares() + (c.owns().isEmpty() ? "" : " " + c.owns().stream().map(WhoOwnsWhat::text).toList()); }

    /** Adds each company's shares to itself and to everyone above it. */
    private static Map<String, Integer> right(Company top) {
        Map<String, Integer> out = new HashMap<>();
        spread(top, List.of(), out);
        return out;
    }

    private static void spread(Company c, List<String> above, Map<String, Integer> out) {
        List<String> line = new ArrayList<>(above);
        line.add(c.name());
        for (String name : line) out.merge(name, c.shares(), Integer::sum);
        for (Company child : c.owns()) spread(child, line, out);
    }

    @Override public String brief() {
        return """
            The law wants to know who controls how many shares of a stock. Some owners hide them in companies that own companies that own companies. Work out how many shares each company really controls.

            ## What to write
            Finish `totals(top)` in the class `Holdings`. Each call stands alone.

            `top` is a `Company`. `top.shares()` is how many shares it holds itself, and `top.owns()` is the list of companies it owns directly. Each of those can own companies too, and so on, to any depth.

            ## The rules
            The shares a company controls are the shares it holds itself, plus all the shares controlled by each company in its `owns()` list. For a company that owns nothing, that's just its own `shares()`.

            ## What to return
            A map from `company.name()` to the shares that company controls. It has one entry for every company: `top`, the ones it owns, the ones those own, and so on down. Companies that control 0 shares are in it too. The order of the map doesn't matter.

            ## Example
            Each call stands alone. These are also the first two in the log. `Elm 50` is a company called Elm that holds 50 shares itself, and the brackets after it hold what it owns.

            %s

            ## You can rely on
            - `top` is never null, and neither is any `owns()` list. A company that owns nothing has an empty list.
            - Every company has a different name, and is owned by at most one other. No company owns itself, not even through others.
            - There are at most 20 companies. Shares are 0 or more, and every total fits in an `int`.
            """.formatted(example(shown()));
    }

    @Override public List<String> hints() {
        return List.of(
            "You can't know Oak's total until you know the totals of the companies it owns, and the same is true for each of those. Which companies can you answer straight away?",
            "The question is the same for every company, only smaller each time. That calls for a method that calls itself.",
            "`totals` has to return the map, so put the work in a private helper. It handles one company: it puts that company's total in the map, and also returns it to whoever asked. `private int add(Company company, Map<String, Integer> totals)`.",
            "In the helper: start with `int total = company.shares();`, then `for (Company owned : company.owns()) total += add(owned, totals);`, then `totals.put(company.name(), total);`, and return `total`. A company that owns nothing just skips the loop.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("def visit(node):", "private int visit(Company node) { ... }"),
            row("for child in node.owns:", "for (Company child : node.owns()) { ... }"),
            row("totals[name] = n", "totals.put(name, n);"));
    }

    @Override String code() {
        return """
            import desk.*;
            import java.util.*;

            public class Holdings {

                /** For top and every company below it, by name: its own shares plus those of all companies below. */
                public Map<String, Integer> totals(Company top) {
                    return new HashMap<>();
                }
            }
            """;
    }

    interface Calls { Map<String, Integer> totals(Company top); }

    private static final String[] TREES = {"Oak", "Elm", "Ash", "Fir", "Yew", "Birch", "Cedar", "Maple", "Hazel", "Alder", "Larch", "Rowan", "Beech", "Aspen", "Holly", "Laurel", "Olive", "Willow", "Poplar", "Linden"};

    @Override public List<exchange.core.Cases.Case> cases() { return JobTests.holdings(); }

    @Override public void play(Day day) {
        Calls you = start(day, Calls.class);
        Day.Goal right = day.goal("Every company's total is right");
        for (int i = 0; i < 40; i++) {
            Company top = i == 0 ? TREE : i == 1 ? ALONE : random(day.random, Math.min(TREES.length, 2 + i / 2));
            Map<String, Integer> want = right(top);
            int n = want.size();
            day.event(top.name() + ", with " + (n == 1 ? "nobody" : n == 2 ? "one company" : (n - 1) + " companies") + " below it");
            day.led(Tone.PLAIN, "OAK", n - 1 + " BELOW");
            draw(day, top, 0);
            Map<String, Integer> got = you.totals(top);
            boolean same = want.equals(got);
            if (same || got == null || !got.keySet().equals(want.keySet())) {
                if (!answer(day, right, same, show(got), show(want))) return;
                continue;
            }
            day.line(Tone.PLAIN, "You: " + show(got));
            for (String name : new TreeMap<>(want).keySet())
                if (!want.get(name).equals(got.get(name))) right.fail(name + " controls " + want.get(name) + ", but you say " + got.get(name));
            return;
        }
    }

    private static Company random(java.util.Random r, int n) {
        // Everyone's owner comes earlier, so building from the end finds children finished.
        List<List<Company>> owned = new ArrayList<>();
        int[] owner = new int[n];
        for (int k = 0; k < n; k++) {
            owner[k] = k == 0 ? 0 : r.nextInt(4) == 0 ? k - 1 : r.nextInt(k);
            owned.add(new ArrayList<>());
        }
        for (int k = n - 1; k > 0; k--) owned.get(owner[k]).addFirst(new Company(TREES[k], 10 * r.nextInt(0, 30), List.copyOf(owned.get(k))));
        return new Company(TREES[0], 10 * r.nextInt(0, 30), List.copyOf(owned.getFirst()));
    }

    private static void draw(Day day, Company c, int depth) {
        day.line(Tone.DIM, (depth == 0 ? "" : "\u00a0\u00a0\u00a0\u00a0".repeat(depth - 1) + "owns ") + c.name() + ", holding " + c.shares());
        for (Company child : c.owns()) draw(day, child, depth + 1);
    }

    private static String show(Map<String, Integer> m) {
        if (m == null) return "null";
        List<String> out = new ArrayList<>();
        m.entrySet().stream().sorted((a, b) -> String.valueOf(a.getKey()).compareTo(String.valueOf(b.getKey()))).forEach(e -> out.add(e.getKey() + " " + e.getValue()));
        return out.size() > 25 ? list(out) : out.isEmpty() ? "nothing" : String.join(", ", out);
    }
}
