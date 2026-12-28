package exchange.levels.jobs;

import exchange.core.Day;
import exchange.core.Day.Tone;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;

final class SharedPhones extends Job {
    SharedPhones() { super(12, "Same phone, new name", "LinkedAccounts"); }
    @Override public String problem() { return "One person trades with themselves through nine accounts, to make a stock look busy."; }
    @Override public List<String> skills() { return List.of("graph search", "union-find", "ArrayDeque"); }

    private static final Map<String, List<String>> EXAMPLE = new TreeMap<>(Map.of(
        "Ada", List.of("555-1"), "Bo", List.of("555-1", "555-2"), "Cy", List.of("555-2"), "Di", List.of("555-9"), "Eli", List.of()));

    private static List<Shown> shown() {
        return List.of(new Shown("groups(" + EXAMPLE + ")", right(EXAMPLE), "Ada and Bo share 555-1, and Bo and Cy share 555-2, so all three belong together. Nobody else has 555-9, and Eli has no phone."));
    }

    @Override public String brief() {
        return """
            Buying from yourself makes a stock look popular, and it's illegal. People who do it open several accounts, but they rarely buy several phones. Find out which accounts belong together.

            ## What to write
            Finish `groups(phones)` in the class `LinkedAccounts`. Each call stands alone.

            `phones` is a map. Each key is the name of an account, and its value is the list of that account's phone numbers. The list is empty if an account has none.

            ## The rules
            1. Two accounts that have a phone number in common belong to the same group.
            2. This carries on. If A shares a number with B, and B shares another with C, then A, B, and C are one group, even if A and C share nothing.
            3. An account that shares no number with anyone is a group of its own. So is an account without a phone.

            ## What to return
            A list of groups, where each group is a list of account names. Every account is in exactly one group.
            - Inside a group, sort the names alphabetically.
            - Sort the groups by their first name.

            ## Example
            This is also the first case in the log.

            %s

            ## You can rely on
            - There's at least one account, and no account lists the same number twice.
            - The map is in no particular order. Compare names as strings, which is alphabetical here. Don't change the map or its lists.
            - With 50,000 accounts, it must take less than 3 seconds. In that case 25,000 accounts share one number, and another 25,000 form a chain, each linked only to the next. Comparing every pair is too slow, and a method that calls itself for each account runs out of stack.
            """.formatted(example(shown()));
    }

    @Override public List<String> hints() {
        return List.of(
            "Picture each account as a dot, with a line between two that share a number. A group is everything you can reach from one dot by following lines.",
            "To follow the lines from an account, you need to know who else has its numbers. Turn the map around first, from phone number to the accounts that have it: `byPhone.computeIfAbsent(phone, p -> new ArrayList<>()).add(account)`.",
            "Then go through the accounts. For each one you haven't seen, collect its group: keep a list of accounts still to look at, starting with this one. Take one out, add it to the group, and add everyone who shares one of its numbers and hasn't been seen.",
            "Use an `ArrayDeque` for the ones still to look at, and a `HashSet` for the ones you've seen. `seen.add(name)` returns false if it was there already. Mark an account as seen when you put it in the queue, not when you take it out, or it can get in twice.",
            "Look at each phone number only once, or a number shared by thousands gets slow: `byPhone.remove(phone)` gives you the list the first time and null after that. If you go through the accounts with `new TreeSet<>(phones.keySet())`, the groups come out sorted by first name. Sort each group with `Collections.sort`.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("defaultdict(list)[k].append(x)", "map.computeIfAbsent(k, key -> new ArrayList<>()).add(x);"),
            row("if x not in seen: seen.add(x)", "if (seen.add(x)) { ... }  // add returns false if it was there"),
            row("deque.popleft()", "queue.poll()"),
            row("sorted(names)", "new TreeSet<>(names)  // or Collections.sort(list)"));
    }

    @Override String code() {
        return """
            import java.util.*;

            public class LinkedAccounts {

                /** Every account, grouped with those it shares a number with, directly or through others. All sorted. */
                public List<List<String>> groups(Map<String, List<String>> phones) {
                    return List.of();
                }
            }
            """;
    }

    interface Calls { List<List<String>> groups(Map<String, List<String>> phones); }

    private static final String[] PEOPLE = {"Ada", "Bo", "Cy", "Di", "Eli", "Fay", "Gus", "Hal", "Ida", "Jo", "Kai", "Lou", "Mo", "Nan", "Oz", "Pam", "Quin", "Ray", "Sue", "Ty"};

    @Override public List<exchange.core.Cases.Case> cases() { return JobTests.linkedAccounts(); }

    @Override public void play(Day day) {
        Calls you = start(day, Calls.class);
        Day.Goal right = day.goal("Every account is in the right group");
        for (int i = 0; i < 40; i++) {
            Map<String, List<String>> phones = new TreeMap<>();
            int n = i == 0 ? 0 : Math.min(PEOPLE.length, 1 + i / 2);
            for (int k = 0; k < n; k++) {
                TreeSet<String> own = new TreeSet<>();
                for (int c = day.random.nextInt(4); c > 0; c--) own.add("555-" + day.random.nextInt(1, n * 3 / 2 + 3));
                phones.put(PEOPLE[k], new ArrayList<>(own));
            }
            if (i == 0) { phones.putAll(EXAMPLE); n = EXAMPLE.size(); }
            List<List<String>> want = right(phones);
            day.event("Case " + (i + 1) + ": " + count(n, "account"));
            day.led(Tone.PLAIN, "CASE " + (i + 1), count(n, "account").toUpperCase());
            day.line(Tone.DIM, String.join(". ", phones.entrySet().stream().map(e -> e.getKey() + ": " + (e.getValue().isEmpty() ? "no phone" : String.join(" ", e.getValue()))).toList()));
            // The player gets the accounts in no particular order.
            List<List<String>> got = you.groups(new java.util.HashMap<>(phones));
            if (!answer(day, right, want.equals(got), show(got), show(want))) return;
        }
        if (day.seed != 1) return;
        Day.Goal fast = day.goal("Sorts out 50,000 accounts in under 3 seconds");
        int n = 50_000;
        Map<String, List<String>> phones = new java.util.HashMap<>();
        List<String> chain = new ArrayList<>();
        for (int k = 0; k < n; k++) { // the first half is one long chain, and the rest share one number
            String name = String.format("A%05d", k);
            chain.add(name);
            phones.put(name, k < n / 2 ? List.of("p" + k, "p" + (k + 1)) : List.of("shop", "q" + k));
        }
        List<List<String>> want = List.of(chain.subList(0, n / 2), chain.subList(n / 2, n));
        List<List<String>> got = big(day, fast, 3, "Every account at the bank: 50,000", () -> you.groups(phones));
        if (!fast.failed()) answer(day, right, want.equals(got), got == null ? "null" : count(got.size(), "group"), "2 groups of 25,000, sorted");
    }

    /** Gives every account its own label, then keeps copying the smaller label until nothing changes. */
    private static List<List<String>> right(Map<String, List<String>> phones) {
        String[] names = phones.keySet().toArray(new String[0]);
        int[] label = new int[names.length];
        Arrays.setAll(label, i -> i);
        for (boolean changed = true; changed;) {
            changed = false;
            for (int a = 0; a < names.length; a++) for (int b = 0; b < names.length; b++)
                if (label[a] < label[b] && phones.get(names[a]).stream().anyMatch(phones.get(names[b])::contains)) { label[b] = label[a]; changed = true; }
        }
        Map<Integer, List<String>> out = new TreeMap<>();
        for (int i = 0; i < names.length; i++) out.computeIfAbsent(label[i], k -> new ArrayList<>()).add(names[i]);
        return List.copyOf(out.values());
    }

    private static String show(List<List<String>> groups) {
        if (groups == null) return "null";
        if (groups.isEmpty()) return "no groups";
        return String.join(" | ", groups.stream().map(g -> g == null ? "null" : g.isEmpty() ? "an empty group" : String.join(", ", g.stream().map(String::valueOf).toList())).toList());
    }
}
