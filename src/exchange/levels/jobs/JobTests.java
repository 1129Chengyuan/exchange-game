package exchange.levels.jobs;

import static exchange.core.Script.call;
import static exchange.core.Script.callAs;

import desk.Amendment;
import desk.Company;
import desk.Order;
import desk.Side;
import desk.Tick;
import exchange.core.Cases.Case;
import exchange.core.Day;
import exchange.core.Script;
import exchange.core.Script.Call;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

/** The small tests for each client job, in the order of the jobs. Calls are written the way the briefs write them. */
final class JobTests {
    private JobTests() {}

    // ---------------------------------------------------------------- 1, TopStocks

    private static Order order(long id, String stock, Side side, int price, int shares) { return new Order(id, Job.NAMES[(int) id % Job.NAMES.length], stock, side, price, shares); }

    /** Orders are written "ACME 300", or "BUY ACME 300 at 2500" when the side and the price are part of the case. */
    private static Call top(int count, String... orders) {
        List<Order> all = new ArrayList<>();
        for (String o : orders) {
            String[] w = o.split(" ");
            all.add(w.length == 2 ? order(all.size() + 1, w[0], Side.BUY, 2500, Integer.parseInt(w[1]))
                : order(all.size() + 1, w[1], Side.valueOf(w[0]), Integer.parseInt(w[4]), Integer.parseInt(w[2])));
        }
        return callAs("top([" + String.join(", ", orders) + "], " + count + ")", "top", all, count);
    }

    static List<Case> topStocks() {
        Script s = Script.of("TopStocks");
        return List.of(
            s.test("top", "Nothing traded", top(3)),
            s.test("top", "The biggest goes first", top(3, "ACME 100", "NOVA 300", "PINE 200")),
            s.test("top", "Orders for one stock are added up", top(2, "NOVA 500", "ACME 300", "ACME 400")),
            s.test("top", "Buys and sells both count", top(2, "BUY NOVA 300 at 2500", "SELL ACME 200 at 2500", "BUY ACME 200 at 2500")),
            s.test("top", "The price doesn't matter", top(2, "BUY NOVA 100 at 9000", "BUY ACME 200 at 1000")),
            s.test("top", "Equal totals go by name", top(4, "PINE 200", "NOVA 200", "WILLOW 200", "ACME 200")),
            s.test("top", "Only as many as asked for", top(2, "ACME 100", "NOVA 300", "PINE 200", "TIDAL 400")),
            s.test("top", "A tie for the last place", top(2, "PINE 200", "TIDAL 500", "NOVA 200")),
            s.test("top", "Each evening starts at zero", top(1, "ACME 500"), top(1, "NOVA 100")));
    }

    // ---------------------------------------------------------------- 2, RuleChecker

    private static Call rule(String rule) { return call("firstMistake", rule); }

    static List<Case> ruleChecker() {
        Script s = Script.of("RuleChecker");
        return List.of(
            s.test("firstMistake", "No brackets at all", rule(""), rule("price > 5")),
            s.test("firstMistake", "One pair", rule("(price > 5)")),
            s.test("firstMistake", "All three kinds, side by side and nested", rule("(a) [b] {c}"), rule("{[()]}")),
            s.test("firstMistake", "Closed but never opened", rule("a) b")),
            s.test("firstMistake", "Closed by the wrong kind", rule("(size < 3]")),
            s.test("firstMistake", "Brackets that cross", rule("(a [b) c]")),
            s.test("firstMistake", "Opened but never closed", rule("a (b")),
            s.test("firstMistake", "Several are never closed", rule("(a) [b {c")),
            s.test("firstMistake", "A wrong closing bracket is the mistake", rule("[a (b}")));
    }

    // ---------------------------------------------------------------- 3, PairFinder

    /** Orders are numbered from 1. */
    private static Call find(int shares, int... sizes) {
        List<Order> all = new ArrayList<>();
        for (int n : sizes) all.add(order(all.size() + 1, "ACME", Side.SELL, 2500, n));
        return find(shares, all);
    }

    private static Call find(int shares, List<Order> orders) {
        return callAs("find([" + String.join(", ", orders.stream().map(o -> "#" + o.id() + " " + o.shares()).toList()) + "], " + shares + ")", "find", orders, shares);
    }

    static List<Case> pairFinder() {
        Script s = Script.of("PairFinder");
        return List.of(
            s.test("find", "Two that fit", find(1700, 500, 1200)),
            s.test("find", "No two fit", find(1000, 500, 300, 400)),
            s.test("find", "Only one order", find(1000, 1000)),
            s.test("find", "An order can't be used twice", find(1000, 500, 300)),
            s.test("find", "Two orders of the same size", find(1000, 500, 300, 500)),
            s.test("find", "The pair that's complete first", find(1000, 200, 900, 300, 100, 800)),
            s.test("find", "Several earlier orders fit", find(1000, 600, 200, 600, 400)),
            s.test("find", "Ids aren't positions", find(1000, new ArrayList<>(List.of(order(70, "ACME", Side.SELL, 2500, 200), order(40, "ACME", Side.SELL, 2500, 600), order(55, "ACME", Side.SELL, 2500, 400))))),
            s.test("find", "Each call stands alone", find(1000, 600, 300), find(1000, 400, 200)));
    }

    // ---------------------------------------------------------------- 4, Halts

    private static String rows(int[][] halts) {
        return halts == null ? "null" : "{" + String.join(", ", Arrays.stream(halts).map(h -> h == null ? "null" : Arrays.toString(h).replace('[', '{').replace(']', '}')).toList()) + "}";
    }

    /** merge may change the rows it gets, so your code and the reference each need their own. */
    private static Case merge(UnaryOperator<int[][]> right, String name, int[]... halts) {
        return new Case("merge", name, log -> {
            Day day = Day.forTests();
            TradingHalts.Calls you = day.call(TradingHalts.Calls.class, day.create("Halts"));
            log.call("merge", "merge(" + rows(halts) + ")", () -> rows(you.merge(copy(halts))), rows(right.apply(copy(halts))));
        });
    }

    private static int[][] copy(int[][] halts) { return Arrays.stream(halts).map(int[]::clone).toArray(int[][]::new); }

    private static int[] halt(int start, int end) { return new int[] {start, end}; }

    static List<Case> halts(UnaryOperator<int[][]> right) {
        return List.of(
            merge(right, "No records"),
            merge(right, "One record", halt(600, 630)),
            merge(right, "Two that are apart, sorted by start", halt(700, 710), halt(600, 630)),
            merge(right, "Two that overlap", halt(600, 630), halt(620, 645)),
            merge(right, "Two that touch", halt(630, 640), halt(600, 630)),
            merge(right, "One lies inside another", halt(600, 700), halt(620, 630)),
            merge(right, "The same record twice", halt(600, 630), halt(600, 630)),
            merge(right, "A late record joins two others", halt(600, 620), halt(640, 660), halt(610, 650)),
            merge(right, "Some join and some don't", halt(700, 720), halt(600, 610), halt(715, 730), halt(605, 620), halt(800, 810)));
    }

    // ---------------------------------------------------------------- 5, BusiestWindow

    private static long[] times(long... t) { return t; }
    private static int[] shares(int... n) { return n; }

    private static Call busiest(long[] times, int[] shares, long window) {
        return callAs(("busiest(" + Arrays.toString(times) + ", " + Arrays.toString(shares) + ", " + window + ")").replace('[', '{').replace(']', '}'), "busiest", times, shares, window);
    }

    static List<Case> busiestWindow() {
        Script s = Script.of("BusiestWindow");
        return List.of(
            s.test("busiest", "No trades", busiest(times(), shares(), 1000)),
            s.test("busiest", "One trade", busiest(times(500), shares(200), 1000)),
            s.test("busiest", "All of them fit", busiest(times(100, 200, 300), shares(10, 20, 30), 1000)),
            s.test("busiest", "Exactly one window apart doesn't fit", busiest(times(0, 1000), shares(200, 300), 1000)),
            s.test("busiest", "One millisecond less does", busiest(times(0, 999), shares(200, 300), 1000)),
            s.test("busiest", "Several trades at the same time", busiest(times(500, 500, 700), shares(100, 200, 250), 100)),
            s.test("busiest", "The busiest stretch is in the middle", busiest(times(0, 1000, 1050, 1090, 2000), shares(100, 200, 300, 400, 100), 100)),
            s.test("busiest", "One big trade beats many small ones", busiest(times(0, 10, 20, 500), shares(100, 100, 100, 900), 100)),
            s.test("busiest", "Numbers too big for an int", busiest(times(0, 10), shares(2_000_000_000, 1_000_000_000), 100)));
    }

    // ---------------------------------------------------------------- 6, PaperTrail

    /** A chain numbered from n down to 1, as in the brief. */
    private static List<Amendment> chain(int n) {
        List<Amendment> all = new ArrayList<>();
        for (int i = n; i > 0; i--) all.add(new Amendment(i, "price up"));
        for (int i = 0; i + 1 < n; i++) all.get(i).next = all.get(i + 1);
        return all;
    }

    private static Amendment first(List<Amendment> all) { return all.isEmpty() ? null : all.getFirst(); }

    /** "#2 -> #1 -> null". Follows a chain until it ends or has shown `most` amendments. */
    private static String arrows(Amendment a, int most) {
        StringBuilder out = new StringBuilder();
        for (int i = 0; a != null && i < most; i++, a = a.next) out.append('#').append(a.number).append(" -> ");
        return out + (a == null ? "null" : "#" + a.number + " ...");
    }

    private static PaperTrail.Calls paperTrail() {
        Day day = Day.forTests();
        return day.call(PaperTrail.Calls.class, day.create("PaperTrail"));
    }

    /** Has a new chain of each size turned around. */
    private static Case reverse(String name, int... sizes) {
        return new Case("reverse", name, log -> {
            PaperTrail.Calls you = paperTrail();
            for (int n : sizes) {
                List<Amendment> all = chain(n);
                String right = String.join("", all.reversed().stream().map(a -> "#" + a.number + " -> ").toList()) + "null";
                if (!log.call("reverse", "reverse(" + arrows(first(all), n) + ")", () -> {
                    Amendment got = you.reverse(first(all));
                    String shown = arrows(got, n + 1);
                    for (int i = 0; got != null && i <= n; i++, got = got.next) {
                        Amendment a = got;
                        if (all.stream().noneMatch(x -> x == a)) return shown + ", but these aren't the original objects";
                    }
                    return shown;
                }, right)) return;
            }
        });
    }

    /** back is the position the last amendment points to, or -1 if the chain ends. */
    private static Case goesRound(String name, int n, int back) {
        return new Case("goesRound", name, log -> {
            List<Amendment> all = chain(n);
            if (back >= 0) all.getLast().next = all.get(back);
            PaperTrail.Calls you = paperTrail();
            log.call("goesRound", "goesRound(" + arrows(first(all), n) + ")", () -> you.goesRound(first(all)), back >= 0);
        });
    }

    /** Looks at the chain again after the call. */
    private static Case unchanged(String name, int n, int back) {
        return new Case("goesRound", name, log -> {
            List<Amendment> all = chain(n);
            if (back >= 0) all.getLast().next = all.get(back);
            String before = arrows(first(all), n);
            PaperTrail.Calls you = paperTrail();
            if (log.call("goesRound", "goesRound(" + before + ")", () -> you.goesRound(first(all)), back >= 0))
                log.call("goesRound", "The chain after that", () -> arrows(first(all), n), before);
        });
    }

    static List<Case> trail() {
        return List.of(
            reverse("An empty chain", 0),
            reverse("One amendment", 1),
            reverse("Two amendments", 2),
            reverse("A longer chain", 4),
            reverse("One chain after another", 3, 2),
            goesRound("An empty chain", 0, -1),
            goesRound("One amendment that ends", 1, -1),
            goesRound("A chain that ends", 4, -1),
            goesRound("One that points to itself", 1, 0),
            goesRound("Back to the first", 3, 0),
            goesRound("Back to the middle", 5, 2),
            goesRound("The last one points to itself", 4, 3),
            unchanged("A chain that ends stays as it was", 3, -1),
            unchanged("A chain that goes round stays as it was", 4, 1));
    }

    // ---------------------------------------------------------------- 7, Holdings

    private static Company company(String name, int shares, Company... owns) { return new Company(name, shares, List.of(owns)); }

    private static String text(Company c) { return c.name() + " " + c.shares() + (c.owns().isEmpty() ? "" : " " + c.owns().stream().map(JobTests::text).toList()); }

    private static Call totals(Company top) { return callAs("totals(" + text(top) + ")", "totals", top); }

    static List<Case> holdings() {
        Script s = Script.of("Holdings");
        return List.of(
            s.test("totals", "A company that owns nothing", totals(company("Oak", 100))),
            s.test("totals", "It owns one company", totals(company("Oak", 100, company("Elm", 50)))),
            s.test("totals", "It owns several", totals(company("Oak", 100, company("Elm", 50), company("Ash", 20), company("Fir", 5)))),
            s.test("totals", "A company inside a company inside a company", totals(company("Oak", 100, company("Elm", 20, company("Ash", 3))))),
            s.test("totals", "One in between holds nothing itself", totals(company("Oak", 0, company("Elm", 0, company("Ash", 30))))),
            s.test("totals", "Companies with 0 are in the map too", totals(company("Oak", 0, company("Elm", 10), company("Ash", 0)))),
            s.test("totals", "Two branches", totals(company("Oak", 1, company("Elm", 10, company("Ash", 20)), company("Fir", 100, company("Yew", 200), company("Birch", 300))))),
            s.test("totals", "Each call stands alone", totals(company("Oak", 100, company("Elm", 50))), totals(company("Fir", 5))));
    }

    // ---------------------------------------------------------------- 8, PriceHistory

    private static Call record(long millis, int price) { return call("record", millis, price); }
    private static Call priceAt(long millis) { return call("priceAt", millis); }

    static List<Case> priceHistory() {
        Script s = Script.of("PriceHistory");
        return List.of(
            s.test("priceAt", "Nothing recorded yet", priceAt(1000)),
            s.test("priceAt", "Exactly this time", record(1000, 2410), priceAt(1000)),
            s.test("priceAt", "The latest one before counts", record(1000, 2410), record(5000, 2450), priceAt(3000), priceAt(9000)),
            s.test("priceAt", "0 before the first price", record(1000, 2410), priceAt(999)),
            s.test("priceAt", "Just before and just after a change", record(1000, 2410), record(5000, 2450), priceAt(4999), priceAt(5000), priceAt(5001)),
            s.test("priceAt", "A price that arrives late", record(1000, 2410), record(5000, 2450), record(3000, 2430), priceAt(2000), priceAt(4000), priceAt(6000)),
            s.test("priceAt", "The same time again replaces the price", record(1000, 2410), record(1000, 2460), priceAt(1000), priceAt(2000)),
            s.test("priceAt", "Prices can go down", record(1000, 2450), record(2000, 2410), priceAt(3000)),
            s.test("priceAt", "The answer can change later", record(1000, 2410), priceAt(4000), record(3000, 2430), priceAt(4000)));
    }

    // ---------------------------------------------------------------- 9, QuoteCache

    /** Calls on a cache with this much room. The first call says how much, because the constructor isn't shown. */
    private static Case cache(int room, String name, Call... calls) {
        Call c = calls[0];
        calls[0] = callAs(c.text() + "  // room for " + room, c.method(), c.args());
        return Script.of("QuoteCache", room).test("get", name, calls);
    }

    private static Call put(String stock, int price) { return call("put", stock, price); }
    private static Call get(String stock) { return call("get", stock); }

    static List<Case> quoteCache() {
        return List.of(
            cache(2, "Nothing remembered yet", get("ACME")),
            cache(2, "It remembers a price", put("ACME", 2410), get("ACME"), get("NOVA")),
            cache(2, "As many as there's room for", put("ACME", 2410), put("NOVA", 2450), get("ACME"), get("NOVA")),
            cache(2, "One too many, so the oldest goes", put("ACME", 2410), put("NOVA", 2450), put("PINE", 2400), get("ACME"), get("NOVA"), get("PINE")),
            cache(2, "Asking for a price counts as using it", put("ACME", 2410), put("NOVA", 2450), get("ACME"), put("PINE", 2400), get("NOVA"), get("ACME")),
            cache(2, "Replacing a price removes nothing", put("ACME", 2410), put("NOVA", 2450), put("NOVA", 2460), get("ACME"), get("NOVA")),
            cache(2, "Replacing a price counts as using it", put("ACME", 2410), put("NOVA", 2450), put("ACME", 2420), put("PINE", 2400), get("NOVA"), get("ACME")),
            cache(2, "Asking for an unknown stock changes nothing", put("ACME", 2410), put("NOVA", 2450), get("PINE"), get("ACME"), get("NOVA")),
            cache(1, "Room for only one", put("ACME", 2410), put("NOVA", 2450), get("ACME"), get("NOVA")));
    }

    // ---------------------------------------------------------------- 10, FeedMerger

    private static final String[] VENUES = {"NYSE", "Nasdaq", "Cboe"};

    /** One feed for each row of times. Every tick has its own price: 2400, 2401, and so on. */
    private static List<List<Tick>> feeds(long[]... times) {
        List<List<Tick>> out = new ArrayList<>();
        int price = 2400;
        for (long[] feed : times) {
            List<Tick> ticks = new ArrayList<>();
            for (long t : feed) ticks.add(new Tick(t, VENUES[out.size()], price++));
            out.add(ticks);
        }
        return out;
    }

    /** The first call shows what's in the feeds. */
    private static String withFeeds(List<List<Tick>> feeds) {
        StringBuilder out = new StringBuilder();
        for (int f = 0; f < feeds.size(); f++) out.append("// feed ").append(f).append(", ").append(VENUES[f]).append(": ")
            .append(feeds.get(f).isEmpty() ? "no ticks" : "ticks at " + String.join(", ", feeds.get(f).stream().map(t -> "" + t.millis()).toList())).append('\n');
        return out + "next()";
    }

    private static Case merged(String name, int calls, long[]... times) {
        List<List<Tick>> feeds = feeds(times);
        Set<Object> originals = Collections.newSetFromMap(new IdentityHashMap<>());
        feeds.forEach(originals::addAll);
        Call[] all = new Call[calls];
        Arrays.fill(all, call("next"));
        all[0] = callAs(withFeeds(feeds), "next");
        return Script.fresh("FeedMerger", () -> new Object[] {new ArrayList<>(feeds.stream().map(List::iterator).toList())})
            .compare("next", t -> originals.contains(t) ? t : t + ", but it isn't the object from the feed").test("next", name, all);
    }

    /** Counts the ticks that were read and not returned yet. The brief allows one for each feed. */
    private static Case notAhead(String name, long[]... times) {
        return new Case("next", name, log -> {
            List<List<Tick>> feeds = feeds(times);
            int[] held = new int[feeds.size()];
            List<Iterator<Tick>> counted = new ArrayList<>();
            for (int f = 0; f < feeds.size(); f++) {
                int me = f;
                Iterator<Tick> ticks = feeds.get(f).iterator();
                counted.add(new Iterator<>() {
                    @Override public boolean hasNext() { return ticks.hasNext(); }
                    @Override public Tick next() { Tick t = ticks.next(); held[me]++; return t; }
                });
            }
            Day day = Day.forTests();
            OneTimeline.Calls you = day.call(OneTimeline.Calls.class, day.create("FeedMerger", counted));
            // One feed is enough to see it, so the right order is simply the order of that feed.
            for (Tick right : feeds.getFirst()) {
                if (!log.call("next", right == feeds.getFirst().getFirst() ? withFeeds(feeds) : "next()", you::next, right)) return;
                held[0]--;
                if (!log.call("next", "Ticks read from feed 0 and not returned yet", () -> held[0] <= 1 ? "at most 1" : "" + held[0], "at most 1")) return;
            }
        });
    }

    private static long[] at(long... millis) { return millis; }

    static List<Case> feedMerger() {
        return List.of(
            merged("One feed", 2, at(100, 200)),
            merged("Two feeds take turns", 4, at(100, 300), at(200, 400)),
            merged("The later feed can go first", 3, at(500), at(100, 200)),
            merged("At the same time, the earlier feed goes first", 3, at(400), at(400), at(400)),
            merged("Several ticks at one time in two feeds", 4, at(100, 100), at(100, 100)),
            merged("Null after the last tick, every time", 3, at(100)),
            merged("A feed without ticks", 3, at(), at(100, 200)),
            merged("All feeds are empty", 1, at(), at()),
            notAhead("It doesn't read ahead", at(100, 200, 300, 400)));
    }

    // ---------------------------------------------------------------- 11, MedianPrice

    private static final Call MEDIAN = call("median");
    private static Call add(int price) { return call("add", price); }

    static List<Case> medianPrice() {
        Script s = Script.of("MedianPrice");
        return List.of(
            s.test("median", "No prices yet", MEDIAN),
            s.test("median", "One price", add(2410), MEDIAN),
            s.test("median", "Halfway between two", add(2400), add(2500), MEDIAN),
            s.test("median", "It keeps the half cent", add(2410), add(2411), MEDIAN),
            s.test("median", "The middle of three, in no order", add(2500), add(2400), add(2410), MEDIAN),
            s.test("median", "The prices keep falling", add(50), add(40), add(30), add(20), add(10), MEDIAN),
            s.test("median", "The same price counts each time", add(10), add(10), add(10), add(50), add(60), MEDIAN),
            s.test("median", "A typing mistake hardly matters", add(2400), add(2410), add(999_900), MEDIAN),
            s.test("median", "Asking after each price, and twice", add(30), MEDIAN, add(10), MEDIAN, add(20), MEDIAN, MEDIAN));
    }

    // ---------------------------------------------------------------- 12, LinkedAccounts

    /** Accounts are written "Ada 555-1 555-2". The map keeps this order, so the text shows them in the order the player's loop sees. */
    private static Call groups(String... accounts) {
        Map<String, List<String>> phones = new LinkedHashMap<>();
        for (String a : accounts) {
            List<String> words = new ArrayList<>(List.of(a.split(" ")));
            phones.put(words.removeFirst(), words);
        }
        return callAs("groups(" + phones + ")", "groups", phones);
    }

    static List<Case> linkedAccounts() {
        Script s = Script.of("LinkedAccounts");
        return List.of(
            s.test("groups", "One account", groups("Ada 555-1")),
            s.test("groups", "Two that share a number", groups("Ada 555-1", "Bo 555-1")),
            s.test("groups", "Two that share nothing", groups("Ada 555-1", "Bo 555-2")),
            s.test("groups", "Accounts without a phone stay alone", groups("Ada", "Bo", "Cy 555-1")),
            s.test("groups", "Linked through someone else", groups("Ada 555-1", "Bo 555-1 555-2", "Cy 555-2")),
            s.test("groups", "A longer chain", groups("Ada 555-1", "Bo 555-3", "Cy 555-2 555-3", "Di 555-1 555-2")),
            s.test("groups", "Names in a group are sorted", groups("Di 555-1", "Cy 555-1", "Ada 555-1", "Bo 555-1")),
            s.test("groups", "Groups are sorted by their first name", groups("Di 555-2", "Cy 555-1", "Bo 555-2", "Ada 555-1")),
            s.test("groups", "Each call stands alone", groups("Ada 555-1", "Bo 555-2"), groups("Cy 555-1")));
    }
}
