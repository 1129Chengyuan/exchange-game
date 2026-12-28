package exchange.levels.jobs;

import desk.Tick;
import exchange.core.Day;
import exchange.core.Day.Tone;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;

final class OneTimeline extends Job {
    OneTimeline() { super(10, "One timeline", "FeedMerger"); }
    @Override public String problem() { return "Prices come from many exchanges, and a screen can only show them one at a time."; }
    @Override public List<String> skills() { return List.of("PriorityQueue", "Iterator", "k-way merge"); }

    /** The ticks of each feed in the example: time and price. */
    private static final int[][][] EXAMPLE = {{{100, 2410}, {400, 2412}}, {{200, 2408}, {400, 2409}}};

    private static List<Tick> exampleFeed(int f) { return java.util.Arrays.stream(EXAMPLE[f]).map(t -> new Tick(t[0], VENUES[f], t[1])).toList(); }

    private static List<Shown> shown() {
        List<Tick> all = new ArrayList<>();
        for (int f = 0; f < EXAMPLE.length; f++) all.addAll(exampleFeed(f));
        all.sort(Comparator.comparingLong(Tick::millis));
        String[] why = {"The first ticks are at 100 and 200.", "Feed 0's next tick is at 400, so 200 is the earliest.", "Both feeds have one at 400. Feed 0 goes first.", "Now feed 1's."};
        List<Shown> out = new ArrayList<>(List.of(new Shown("new FeedMerger(feeds)", null, "Feed 0 has ticks at 100 and 400. Feed 1 has ticks at 200 and 400.")));
        for (int i = 0; i < all.size(); i++) out.add(new Shown("next()", all.get(i), why[i]));
        out.add(new Shown("next()", "null", "Both feeds are finished."));
        return out;
    }

    @Override public String brief() {
        return """
            Uma's screen shows prices from many exchanges as one list, sorted by time. Each exchange sends its own feed. The feeds are live, so asking one for its next price may mean waiting for it.

            ## What to write
            Finish the class `FeedMerger`. The constructor is called once, with all the feeds. After that, `next()` is called again and again on the same object, so it has to remember where it is.

            ## FeedMerger(List<Iterator<Tick>> feeds)
            There's one iterator for each feed. `hasNext()` says whether the feed has more, and `next()` reads one `Tick` from it. You can't go back or look at a tick without reading it. In each feed, `tick.millis()` never gets smaller.

            ## Tick next()
            Returns the earliest tick that hasn't been returned yet, from all feeds together.
            1. The one with the smallest `millis()` goes first.
            2. If several feeds have one at the same time, the feed that's earlier in `feeds` goes first.
            3. Ticks from the same feed stay in the order you read them.
            4. When every tick of every feed has been returned, return `null`, and keep doing so.

            Return the same `Tick` objects you read, not copies.

            ## Don't read ahead
            From each feed, you may hold at most one tick that you've read and not returned yet. The game checks this after every call to `next()`. So you can't read everything first and sort it. Reading the first tick of every feed in the constructor is fine.

            ## Example
            All calls are on the same object, and they're the first events in the log.

            %s

            ## You can rely on
            - There's at least one feed. A feed can have no ticks at all.
            - With 20,000 feeds of 15 ticks each, returning all of them must take less than 3 seconds. Looking at every feed for each tick is too slow.
            """.formatted(example(shown()));
    }

    @Override public List<String> hints() {
        return List.of(
            "The next tick on the screen is always the first unread tick of some feed. So it's enough to hold one tick for each feed, and return the earliest of those.",
            "When you return a tick, only one thing changes: its feed needs a new first tick. Looking at all the others again is wasted work. What hands you the smallest of many things, and lets you add a new one cheaply?",
            "A `PriorityQueue`. You also need to know which feed a tick came from, both for ties and to read that feed's next one. Keep them together: `private record Head(Tick tick, int feed) {}`.",
            "Sort heads with `Comparator.comparingLong((Head h) -> h.tick().millis()).thenComparingInt(Head::feed)`.",
            "Write a helper `private void read(int feed)` that adds that feed's next tick to the queue, if `hasNext()`. The constructor calls it once for each feed. `next()` takes the front with `poll()`, which is null when the queue is empty, calls `read` for its feed, and returns its tick.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("heapq.merge(*feeds)", "nothing built in: keep the first of each in a PriorityQueue"),
            row("next(it, None)", "it.hasNext() ? it.next() : null"),
            row("heappush(h, (t.millis, i, t))", "h.offer(new Head(t, i));"),
            row("(tick, feed) tuple", "record Head(Tick tick, int feed) {}"));
    }

    @Override String code() {
        return """
            import desk.*;
            import java.util.*;

            public class FeedMerger {

                /** One iterator for each feed. Each gives its ticks in order of time, and may have none at all. */
                public FeedMerger(List<Iterator<Tick>> feeds) {
                }

                /** The earliest tick not returned yet, or null when there are no more. Ties go to the earlier feed. */
                public Tick next() {
                    return null;
                }
            }
            """;
    }

    interface Calls { Tick next(); }

    private static final String[] VENUES = {"NYSE", "Nasdaq", "Cboe", "IEX", "MEMX", "Chicago"};

    /** A feed that knows how many of its ticks were read. */
    private static final class Feed implements Iterator<Tick> {
        final List<Tick> ticks = new ArrayList<>();
        int read, returned;
        @Override public boolean hasNext() { return read < ticks.size(); }
        @Override public Tick next() {
            if (!hasNext()) throw new NoSuchElementException("this feed has no more ticks");
            return ticks.get(read++);
        }
        @Override public String toString() { return read + " read of " + ticks.size(); }
    }

    @Override public List<exchange.core.Cases.Case> cases() { return JobTests.feedMerger(); }

    @Override public void play(Day day) {
        Day.Goal right = day.goal("Every tick comes in order");
        Day.Goal ahead = day.goal("Never reads further ahead than it needs");
        for (int round = -1; round < 3; round++) if (!small(day, round, right, ahead)) return;
        if (day.seed != 1) return;
        Day.Goal fast = day.goal("Merges 20,000 feeds in under 3 seconds");
        List<Iterator<Tick>> feeds = new ArrayList<>();
        int n = 20_000, each = 15;
        for (int f = 0; f < n; f++) {
            Feed feed = new Feed();
            long t = 0;
            for (int k = 0; k < each; k++) feed.ticks.add(new Tick(t += 1 + day.random.nextInt(100_000), VENUES[f % VENUES.length], 2500));
            feeds.add(feed);
        }
        String wrong = big(day, fast, 3, "The archive: 20,000 recorded feeds with 15 ticks each", () -> {
            Calls you = day.call(Calls.class, day.create("FeedMerger", feeds));
            long last = 0;
            for (int i = 0; i < n * each; i++) {
                Tick t = you.next();
                if (t == null) return String.format("It returned null after %,d of %,d ticks", i, n * each);
                if (t.millis() < last) return String.format("A tick at %,d came after one at %,d", t.millis(), last);
                last = t.millis();
            }
            return you.next() == null ? "" : "It returned another tick after the last one";
        });
        if (wrong != null && !wrong.isEmpty()) right.fail(wrong);
    }

    private static String show(Tick t, Map<Tick, Integer> from) {
        if (t == null) return "null";
        Integer f = from.get(t);
        return Day.money(t.price()) + " from " + t.venue() + " at " + t.millis() + (f == null ? ", which isn't in any feed" : ", feed " + f);
    }

    private static boolean small(Day day, int round, Day.Goal right, Day.Goal ahead) {
        int n = Math.max(2, round + 2);
        List<Feed> feeds = new ArrayList<>();
        Map<Tick, Integer> from = new IdentityHashMap<>();
        List<Tick> all = new ArrayList<>();
        for (int f = 0; f < n; f++) {
            Feed feed = new Feed();
            long t = 0;
            for (Tick tick : round < 0 ? exampleFeed(f) : List.<Tick>of()) { feed.ticks.add(tick); from.put(tick, f); all.add(tick); }
            int size = round < 0 ? 0 : round == 0 ? 3 : round == 1 && f == 1 ? 0 : 5 + day.random.nextInt(4);
            for (int k = 0; k < size; k++) {
                Tick tick = new Tick(t += 100L * day.random.nextInt(k == 0 ? 1 : 0, 5), VENUES[f], 2400 + day.random.nextInt(100));
                feed.ticks.add(tick);
                from.put(tick, f);
                all.add(tick);
            }
            feeds.add(feed);
        }
        all.sort(Comparator.comparingLong(Tick::millis)); // stable, so equal times stay in order of feed
        day.event("Uma turns on " + n + " feeds");
        for (int f = 0; f < n; f++) day.line(Tone.DIM, "Feed " + f + ", " + VENUES[f] + ": " + (feeds.get(f).ticks.isEmpty() ? "no ticks today" : "ticks at " + list(feeds.get(f).ticks.stream().map(Tick::millis).toList())));
        Calls you = day.call(Calls.class, day.create("FeedMerger", new ArrayList<Iterator<Tick>>(feeds)));
        for (int i = 0; i <= all.size(); i++) {
            Tick want = i < all.size() ? all.get(i) : null;
            day.event(want == null ? "One more, after the last tick" : "Tick " + (i + 1) + " for the screen");
            day.led(Tone.PLAIN, want == null ? "THE END" : want.venue().toUpperCase(), want == null ? "" : want.millis() + "");
            Tick got = you.next();
            if (!answer(day, right, got == want, show(got, from), show(want, from))) return false;
            if (want != null) feeds.get(from.get(want)).returned++;
            for (int f = 0; f < n; f++) {
                int held = feeds.get(f).read - feeds.get(f).returned;
                if (!ahead.expect(held <= 1, "Feed " + f + " has had " + held + " ticks read that weren't returned yet. At most 1 is allowed")) return false;
            }
        }
        return true;
    }
}
