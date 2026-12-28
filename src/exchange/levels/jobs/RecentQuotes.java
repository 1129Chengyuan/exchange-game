package exchange.levels.jobs;

import exchange.core.Day;
import exchange.core.Day.Tone;
import java.util.ArrayList;
import java.util.List;

final class RecentQuotes extends Job {
    RecentQuotes() { super(9, "Room for a few", "QuoteCache"); }
    @Override public String problem() { return "Every price costs money to look up, and the same ones get looked up all day."; }
    @Override public List<String> skills() { return List.of("LRU cache", "LinkedHashMap", "linked list"); }

    /** One call. A price of -1 means it's a get. */
    private record Step(String stock, int price, String why) {}

    private static final List<Step> EXAMPLE = List.of(
        new Step("ACME", 2410, "Now it remembers ACME."),
        new Step("NOVA", 2450, "ACME and NOVA. It's full."),
        new Step("ACME", -1, "ACME is remembered. NOVA is now the one used longest ago."),
        new Step("PINE", 2400, "That's one too many, so NOVA is forgotten."),
        new Step("NOVA", -1, "NOVA is gone."),
        new Step("ACME", -1, "ACME is still here. Now PINE was used longest ago."),
        new Step("PINE", 2405, "PINE was already here, so its price is replaced and nothing has to go. ACME is now the one used longest ago."),
        new Step("NOVA", 2460, "One too many again, so ACME is forgotten."),
        new Step("ACME", -1, "ACME is gone."),
        new Step("PINE", -1, "The new price."));

    /** A plain list of stocks, with the one used longest ago in front. */
    private static final class Reference {
        final int room;
        final List<String> used = new ArrayList<>();
        final List<Integer> prices = new ArrayList<>();
        Reference(int room) { this.room = room; }

        int get(String stock) {
            int at = used.indexOf(stock);
            if (at < 0) return -1;
            used.add(used.remove(at));
            prices.add(prices.remove(at));
            return prices.getLast();
        }

        /** Returns the stock that had to go, or null. */
        String put(String stock, int price) {
            int at = used.indexOf(stock);
            if (at >= 0) { used.remove(at); prices.remove(at); }
            used.add(stock);
            prices.add(price);
            if (used.size() <= room) return null;
            prices.removeFirst();
            return used.removeFirst();
        }
    }

    private static List<Shown> shown() {
        Reference ref = new Reference(2);
        List<Shown> out = new ArrayList<>(List.of(new Shown("new QuoteCache(2)", null, "Room for 2 stocks.")));
        for (Step s : EXAMPLE) {
            if (s.price < 0) { out.add(new Shown("get(\"" + s.stock + "\")", ref.get(s.stock), s.why)); continue; }
            ref.put(s.stock, s.price);
            out.add(new Shown("put(\"" + s.stock + "\", " + s.price + ")", null, s.why));
        }
        return out;
    }

    @Override public String brief() {
        return """
            Omar's app pays a small fee each time it looks up a price, and most people ask for the same few stocks. So the app should remember some prices. It only has room for a few, and when it's full, the stock that nobody has used for the longest time has to go.

            ## What to write
            Finish the class `QuoteCache`. Many calls to `get` and `put` are made on the same object, in any order.

            ## QuoteCache(int capacity)
            Starts empty, with room for `capacity` stocks.

            ## int get(String stock)
            - If the stock is remembered, return its price. This counts as using the stock.
            - If it isn't, return `-1`. This changes nothing.

            ## void put(String stock, int price)
            1. If the stock is already remembered, replace its price. This counts as using it, and nothing has to go.
            2. If it isn't, remember it with this price. This counts as using it.
            3. If more than `capacity` stocks are now remembered, forget the one that was used longest ago.

            ## Example
            These calls happen one after another on the same object, and they're the first events in the log.

            %s

            ## You can rely on
            - `capacity` is at least 1.
            - Prices are 0 or more, in cents, so `-1` is never a price.
            - With room for 50,000 stocks, 550,000 calls must take less than 3 seconds in total. Searching through all stocks on each call is too slow.
            """.formatted(example(shown()));
    }

    @Override public List<String> hints() {
        return List.of(
            "You need two things at once: finding the price for a stock, and knowing which stock was used longest ago. The first is a map. The second is an order that changes with every use.",
            "Keep the stocks in order of use, with the latest at the end. Using a stock moves it to the end. Then the one that has to go is always the first. The hard part is moving one out of the middle without searching.",
            "Java's `LinkedHashMap` is a map that also remembers the order in which things were added, and it can remove from anywhere quickly. If you remove a stock and put it back, it moves to the end. `map.pollFirstEntry()` removes the first.",
            "It can even do the moving for you. With `new LinkedHashMap<String, Integer>(16, 0.75f, true)`, every `get` and `put` moves that stock to the end. The `true` turns that on, and the first two numbers are the usual defaults.",
            "Then `get` is `return prices.getOrDefault(stock, -1);`, and `put` is a normal `put` followed by `if (prices.size() > capacity) prices.pollFirstEntry();`. If you'd like more practice, build it from a `HashMap` and your own doubly linked list.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("OrderedDict()", "new LinkedHashMap<>()"),
            row("d.move_to_end(k)", "map.put(k, map.remove(k));  // when k is there"),
            row("d.popitem(last=False)", "map.pollFirstEntry();"),
            row("next(iter(d))", "map.keySet().iterator().next()"));
    }

    @Override String code() {
        return """
            import java.util.*;

            public class QuoteCache {

                /** Starts empty, with room for this many stocks, at least 1. */
                public QuoteCache(int capacity) {
                }

                /** The remembered price in cents, which counts as using the stock. -1 if it isn't remembered. */
                public int get(String stock) {
                    return -1;
                }

                /** Remembers or replaces a price. If that's one stock too many, forgets the one used longest ago. */
                public void put(String stock, int price) {
                }
            }
            """;
    }

    interface Calls {
        int get(String stock);
        void put(String stock, int price);
    }

    @Override public List<exchange.core.Cases.Case> cases() { return JobTests.quoteCache(); }

    @Override public void play(Day day) {
        Day.Goal right = day.goal("Remembers the right prices");
        if (!small(day, right, 2, 28, EXAMPLE) || !small(day, right, 1, 10, List.of()) || !small(day, right, 5, 60, List.of())) return;
        if (day.seed != 1) return;
        Day.Goal fast = day.goal("With room for 50,000, handles 400,000 requests in under 3 seconds");
        int room = 50_000, n = 400_000;
        String[] names = new String[room * 2];
        for (int i = 0; i < names.length; i++) names[i] = "S" + i;
        Calls you = start(day, Calls.class, room);
        // First fill it, then use everything again in the same order, so each request needs the one used longest ago.
        Integer wrong = big(day, fast, 3, "Every stock in the world, with room for 50,000", () -> {
            int bad = 0;
            for (int i = 0; i < room; i++) you.put(names[i], i);
            for (int k = 0; k < n; k++) if (you.get(names[k % room]) != k % room) bad++;
            for (int i = room; i < 2 * room; i++) you.put(names[i], i);
            for (int i = 0; i < room; i++) if (you.get(names[i]) != -1) bad++;
            return bad;
        });
        if (wrong != null) right.expect(wrong == 0, String.format("%,d of the answers were wrong", wrong));
    }

    private boolean small(Day day, Day.Goal right, int room, int requests, List<Step> known) {
        day.event("A new cache, with room for " + room);
        Calls you = start(day, Calls.class, room);
        Reference ref = new Reference(room);
        for (int i = 0; i < requests; i++) {
            Step step = i < known.size() ? known.get(i) : null;
            String s = step != null ? step.stock : STOCKS[day.random.nextInt(room + 2)];
            int price = step != null ? step.price : i < room || day.random.nextInt(5) < 2 ? 2400 + day.random.nextInt(100) : -1;
            if (price >= 0) {
                day.event("put " + s + " at " + Day.money(price));
                day.led(Tone.DEAL, "PUT " + s, Day.money(price));
                you.put(s, price);
                String gone = ref.put(s, price);
                if (gone != null) day.line(Tone.DIM, gone + " was used longest ago, so it has to go");
            } else {
                int want = ref.get(s);
                day.event("get " + s);
                day.led(Tone.PLAIN, "GET " + s, want < 0 ? "NOT HERE" : Day.money(want));
                int got = you.get(s);
                if (!answer(day, right, got == want, got == -1 ? "-1, not here" : Day.money(got), want == -1 ? "-1, not here" : Day.money(want))) {
                    day.line(Tone.FACT, "From longest ago to just now, these should be remembered: " + list(ref.used));
                    return false;
                }
            }
        }
        return true;
    }
}
