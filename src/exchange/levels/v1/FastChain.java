package exchange.levels.v1;

import exchange.core.Day;
import exchange.core.Level;
import java.util.List;

/** The class from the level before, with nothing new except that it has to be fast. */
public final class FastChain extends Level {
    @Override public String id() { return "v1-2"; }
    @Override public String title() { return "Forty thousand contracts"; }
    @Override public String problem() { return "The chain has grown to 40,000 contracts, and finding a few strikes means looking at all of them."; }
    @Override public List<String> skills() { return List.of("nested maps", "TreeMap", "floor and ceiling", "Big-O"); }
    @Override public List<String> files() { return List.of("Chain"); }
    @Override public String folder() { return "volatility"; }
    @Override public int limitSeconds() { return 10; }

    @Override public String brief() {
        return """
            Your chain gives the right answers, but `around` looks at every contract to find a few. This level is only about speed.

            ## What to change
            How `Chain` keeps its quotes. There are no new methods, and every method must return exactly what it does now. Only `around` is timed, but the others have to work with your new way of keeping quotes too.

            ## How fast
            With 40,000 listed contracts, one call of `around` must take less than 15 µs on average. A µs is a millionth of a second.

            ## You can rely on
            - Every quote is about the same stock.
            - `count` is at least 1, and days never go backwards.
            - Some strikes have only a call or only a put.
            """;
    }

    @Override public List<String> hints() {
        return List.of(
            "Which question is hard with one big `Map<Contract, OptionQuote>`? `quote` is easy, but `around` would have to look at every contract. Think about how you'd file 40,000 papers so that you could walk straight to one expiry, and then to one strike.",
            "Traders always name the expiry first, then ask about strikes in order. So keep the expiries sorted, and inside each one, keep the strikes sorted. A map can have another map as its value.",
            "Calls and puts need separate answers in `around`, so give them separate maps: `TreeMap<Integer, TreeMap<Integer, OptionQuote>> calls` and the same for `puts`. The outer key is the expiry and the inner key is the strike.",
            "In `on`, use `computeIfAbsent(expiry, e -> new TreeMap<>()).put(strike, quote)`. For `nearestStrike`, `floorKey(price)` gives the closest strike at or below and `ceilingKey(price)` the closest at or above. Each is `null` if there is none. Do that in both maps and keep the best.",
            "In `around`, `strikes.headMap(price, true).descendingMap().values()` walks down from `price`, and `strikes.tailMap(price, false).values()` walks up. Stop each after `count`. The first walk comes out backwards, so add each quote with `addFirst`.",
            "`today` is one line for each map: `calls.headMap(day).clear()`. A `headMap` is a view, so clearing it removes those entries from the real map. For `expiries`, put both key sets in a `TreeSet`.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("d = defaultdict(SortedDict)\nd[a][b] = x", "Map<Integer, TreeMap<Integer, X>> d = new TreeMap<>();\nd.computeIfAbsent(a, k -> new TreeMap<>()).put(b, x);"),
            row("d.get(a, {})", "d.getOrDefault(a, new TreeMap<>())"),
            row("keys[bisect_right(keys, x) - 1]", "map.floorKey(x)  // null if none"),
            row("keys[bisect_left(keys, x)]", "map.ceilingKey(x)  // null if none"),
            row("sorted(set(a) | set(b))", "Set<Integer> s = new TreeSet<>(a);\ns.addAll(b);\nnew ArrayList<>(s)"),
            row("q.appendleft(x)", "list.addFirst(x)"));
    }

    @Override public List<exchange.core.Cases.Case> cases() { return ChainTests.all(); }

    @Override public void play(Day day) {
        OptionChain.market(day);
        if (day.seed == 1 && day.ok()) OptionChain.speed(day);
    }
}
