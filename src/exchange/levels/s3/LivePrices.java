package exchange.levels.s3;

import desk.PriceLevel;
import desk.Side;
import desk.Snapshot;
import desk.Update;
import exchange.core.Day;
import exchange.core.Day.Tone;
import exchange.core.Level;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

public final class LivePrices extends Level {
    @Override public String id() { return "3-1"; }
    @Override public String title() { return "Live prices"; }
    @Override public String problem() { return "The exchange only sends changes, and some of them get lost on the way."; }
    @Override public List<String> skills() { return List.of("choosing data structures", "Comparator", "state between calls"); }
    @Override public List<String> files() { return List.of("MarketView"); }

    /**
     * One step of the worked example. The brief shows it with the answer from Reference, and the trading day opens
     * with the same updates, so the two can't disagree. A lost update isn't a call, so the brief only mentions it.
     */
    private record Step(Update update, boolean lost, Snapshot snapshot, String call, Function<Reference, Object> question, String note) {
        static Step on(long seq, Side side, int price, int shares, String note) {
            return new Step(new Update(seq, side, price, shares), false, null,
                "on(seq=" + seq + ", side=" + side + ", price=" + price + ", shares=" + shares + ")", null, note);
        }
        static Step lost(long seq, Side side, int price, int shares) { return new Step(new Update(seq, side, price, shares), true, null, null, null, null); }
        static Step reset(Snapshot s, String call, String note) { return new Step(null, false, s, call, null, note); }
        static Step ask(String call, Function<Reference, Object> question, String note) { return new Step(null, false, null, call, question, note); }
    }

    private static final List<Step> EXAMPLE = List.of(
        Step.on(1, Side.BUY, 2498, 300, "Buyers want 300 shares at 24.98."),
        Step.on(2, Side.SELL, 2502, 200, "Sellers offer 200 at 25.02."),
        Step.on(3, Side.BUY, 2499, 100, "A better buying price."),
        Step.on(4, Side.BUY, 2498, 120, "There are now 120 shares at 2498, not 420."),
        Step.ask("depth(BUY, 5)", r -> r.book.depth(Side.BUY, 5), "Highest price first. There are only two."),
        Step.on(5, Side.BUY, 2499, 0, "Nobody is left at 2499."),
        Step.ask("bestBid()", r -> r.book.bestBid(), "2499 is gone, so 2498 is the best again."),
        Step.lost(6, Side.SELL, 2502, 90),
        Step.on(7, Side.SELL, 2501, 50, "Number 6 never arrived. This one is kept, and the book doesn't change."),
        Step.ask("stale()", Reference::stale, "Number 6 is missing."),
        Step.ask("bestAsk()", r -> r.book.bestAsk(), "Still the book after update 5."),
        Step.reset(new Snapshot(6, List.of(new PriceLevel(2498, 120)), List.of(new PriceLevel(2502, 90))),
            "reset(seq=6, bids=[120 at 2498], asks=[90 at 2502])", "The book becomes the snapshot. Then the kept update 7 fits right after it, so it's applied too."),
        Step.ask("stale()", Reference::stale, "Nothing is missing any more."),
        Step.ask("bestAsk()", r -> r.book.bestAsk(), "From update 7."),
        Step.on(7, Side.SELL, 2501, 50, "Number 7 again. It's already applied, so nothing changes."),
        Step.reset(new Snapshot(5, List.of(new PriceLevel(2498, 120)), List.of(new PriceLevel(2502, 200))),
            "reset(seq=5, bids=[120 at 2498], asks=[200 at 2502])", "Older than update 7, so it's ignored."),
        Step.ask("bestAsk()", r -> r.book.bestAsk(), "Unchanged."));

    private static String example() {
        Reference ref = new Reference();
        StringBuilder out = new StringBuilder("```example");
        for (Step s : EXAMPLE) {
            if (s.lost) continue;
            out.append('\n').append(s.call).append('\n');
            if (s.update != null) ref.on(s.update);
            else if (s.snapshot != null) ref.reset(s.snapshot);
            else out.append("=> ").append(s.question.apply(ref)).append('\n');
            out.append(s.note).append('\n');
        }
        return out.append("```").toString();
    }

    @Override public String brief() {
        return """
            Before you can trade, you need to see prices. An exchange won't send you its whole order book, the list of everyone waiting to buy and sell, each time something moves. It sends small updates, and you keep your own copy. Some updates get lost on the way, and trading on a wrong copy costs money.

            ## What to write
            Finish the class `MarketView`, your copy of one exchange's book. A new one is empty, and the last update it applied is number 0. The game calls:
            - `on(update)` for every `Update` that arrives.
            - `reset(snapshot)` when a `Snapshot` arrives. That's the exchange's whole book, sent so you can repair yours.
            - The other four methods after each of those, to see what your copy says. They never change anything.

            ## Applying an update
            An update says how many shares are waiting at one price, on one side, from now on.
            - `update.shares()` replaces the number that was there. It isn't added to it.
            - If it's `0`, that price is removed. If you didn't have the price, nothing changes.
            - The update's number is now the last one applied.

            ## void on(Update update)
            Updates are numbered 1, 2, 3, and so on, but they can be lost, repeated, or arrive in the wrong order. Compare `update.seq()` with the last number applied:
            1. The same or lower: ignore it.
            2. Exactly one higher, and the view isn't stale: apply it.
            3. Anything else: don't apply it. Keep it for `reset`. The view is now stale, if it wasn't already.

            While the view is stale, `on` never changes the book. That's true even if the missing update turns up late: it's kept like the others.

            ## void reset(Snapshot snapshot)
            The snapshot is the book as it was right after update number `snapshot.seq()`. Newer updates may already have arrived, and you've kept them. Do this whether the view is stale or not:
            1. If `snapshot.seq()` is lower than the last number applied, ignore the snapshot and stop.
            2. Replace the whole book with the snapshot. Prices that aren't in it are gone. `snapshot.seq()` is now the last number applied.
            3. Forget every kept update with that number or a lower one.
            4. If you've kept the update that is exactly one higher than the last number applied, apply it and stop keeping it. Repeat until you don't have the next number.
            5. If you're still keeping updates, another one is missing between them. Keep them, and stay stale until the next snapshot. If you aren't keeping any, the view is no longer stale.

            ## The questions
            - `stale()`: `true` while you're keeping any updates, otherwise `false`. It means an update was missed, and the book can't be trusted.
            - `bestBid()`: the highest price in the book on the `BUY` side, or `0` if that side is empty.
            - `bestAsk()`: the lowest price in the book on the `SELL` side, or `0` if that side is empty.
            - `depth(side, levels)`: the best prices on that side with their shares, best first. That's highest first for `BUY` and lowest first for `SELL`. Return at most `levels` of them, or fewer if there aren't that many.

            A stale view still answers the last three, from the book as it is.

            ## Example
            These calls happen one after another on the same view. The trading day opens with the same updates and snapshots.

            %s

            ## You can rely on
            - Prices and share counts are never negative. `levels` is at least 1.
            - A repeated update is exactly the same as the first one.
            - A side can become completely empty, and fill up again later.
            - There are about 80 updates, and fewer than 50 prices on a side. Speed doesn't matter.
            """.formatted(example());
    }

    @Override public List<String> hints() {
        return List.of(
            "Forget lost updates at first, and get `on`, the best prices, and `depth` right for updates that arrive in order. You need shares by price for each side, and the prices in sorted order. Java has a map that keeps its keys sorted: `TreeMap`.",
            "Sellers sort lowest first, which is the default. Buyers need the highest first: `new TreeMap<>(Comparator.reverseOrder())`. Now the best price is always the first key. `firstKey()` throws an exception on an empty map, so check `isEmpty()`.",
            "For `depth`, loop with `for (Map.Entry<Integer, Integer> e : map.entrySet())`, add `new PriceLevel(e.getKey(), e.getValue())`, and stop when the list has `levels` entries.",
            "Now the gaps. Add two fields: `private long last = 0;` and `private final TreeMap<Long, Update> kept = new TreeMap<>();`, from number to update. A map drops repeats for free. `stale()` is just `return !kept.isEmpty();`.",
            "Move the code that changes the book into `private void apply(Update update)`, which also sets `last`. Both `on` and `reset` need it.",
            "In `reset`, after replacing both sides: `kept.headMap(last, true).clear();` forgets the old ones, and `while (kept.containsKey(last + 1)) apply(kept.remove(last + 1));` catches up.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("SortedDict()", "new TreeMap<Integer, Integer>()"),
            row("d.pop(k, None)", "map.remove(k);"),
            row("d.peekitem(0)[0]", "map.firstKey()  // throws when empty"),
            row("for k, v in d.items():", "for (Map.Entry<Integer, Integer> e : map.entrySet()) { ... }"),
            row("d.clear()", "map.clear();"),
            row("u = d.pop(seq)", "Update u = map.remove(seq);"),
            row("for l in snapshot.bids:", "for (PriceLevel l : snapshot.bids()) { ... }"));
    }

    @Override public Map<String, String> starter() {
        return Map.of("MarketView", """
            import desk.*;
            import java.util.*;

            /** Our own copy of one exchange's order book, built from its updates. */
            public class MarketView {

                /** An update arrived. Apply it, ignore it, or keep it for reset. */
                public void on(Update update) {
                }

                /** The exchange sent its whole book. Start again from it, then catch up. */
                public void reset(Snapshot snapshot) {
                }

                /** True from the moment an update is missed until a snapshot repairs the book. */
                public boolean stale() {
                    return false;
                }

                /** The highest price a buyer is waiting at, or 0 if there are no buyers. */
                public int bestBid() {
                    return 0;
                }

                /** The lowest price a seller is waiting at, or 0 if there are no sellers. */
                public int bestAsk() {
                    return 0;
                }

                /** At most this many prices on one side, best first: highest for BUY, lowest for SELL. */
                public List<PriceLevel> depth(Side side, int levels) {
                    return List.of();
                }
            }
            """);
    }

    /** Slow and simple: keeps everything that came too early in a list and searches it. */
    private static final class Reference {
        final Feed.Book book = new Feed.Book();
        final List<Update> kept = new ArrayList<>();
        long last;

        void on(Update u) {
            if (u.seq() <= last) return;
            kept.add(u);
            if (kept.size() == 1) catchUp();
        }
        void reset(Snapshot s) {
            if (s.seq() < last) return;
            book.load(s);
            last = s.seq();
            catchUp();
        }
        private void catchUp() {
            for (int i = 0; i < kept.size(); i++) {
                Update u = kept.get(i);
                if (u.seq() != last + 1) continue;
                book.set(u.side(), u.price(), u.shares());
                last++;
                i = -1;
            }
            kept.removeIf(u -> u.seq() <= last);
        }
        boolean stale() { return !kept.isEmpty(); }
    }

    /** One day, so the scenes below don't have to pass everything around. */
    private static final class Session {
        final Day day;
        final Feed feed;
        final Feed.View you;
        final Reference ref = new Reference();
        final Day.Goal noticed, steady, repaired;

        Session(Day day) {
            this.day = day;
            you = day.call(Feed.View.class, day.create("MarketView"));
            feed = new Feed(day.random);
            noticed = day.goal("stale() is true from a gap until a snapshot repairs it");
            steady = day.goal("Prices and depth are right after every update");
            repaired = day.goal("Every snapshot repairs the book");
            day.chart("Price", Day.Unit.MONEY, "best buyer", "best seller");
        }

        Update arrive() { Update u = feed.next(); arrive(u, ""); return u; }

        void arrive(Update u, String note) {
            day.event(Feed.show(u) + note);
            feed.draw(day);
            you.on(u);
            ref.on(u);
            check(steady);
        }

        Update lose() { return lose(feed.next()); }

        Update lose(Update u) {
            day.event("Update " + u.seq() + " gets lost on the way to you");
            feed.draw(day);
            day.led(Tone.BAD, "LOST", "" + u.seq());
            day.line(Tone.DIM, "Your code isn't called");
            return u;
        }

        void repair(Snapshot s) {
            day.event("A snapshot arrives. It includes everything up to update " + s.seq());
            boolean waiting = ref.stale();
            long before = ref.last;
            you.reset(s);
            ref.reset(s);
            if (s.seq() < before) day.line(Tone.FACT, "You had already applied update " + before + ", so this one is too old to use");
            else {
                if (ref.last > s.seq()) day.line(Tone.FACT, "Updates you kept bring the book up to number " + ref.last);
                if (waiting && ref.stale()) day.line(Tone.FACT, "Update " + (ref.last + 1) + " is missing too");
            }
            check(repaired);
        }

        void check(Day.Goal book) {
            boolean yours = you.stale(), right = ref.stale();
            day.led(yours ? Tone.BAD : Tone.PLAIN, yours ? "STALE" : "LIVE", "" + ref.last);
            if (yours) day.line(Tone.DIM, "Your view says it's stale");
            boolean late = ref.kept.stream().anyMatch(u -> u.seq() == ref.last + 1);
            noticed.expect(yours == right, right ? "Update " + (ref.last + 1) + (late ? " came late, but only a snapshot ends the wait" : " is missing") + ", so stale() should be true" : "Nothing is missing after update " + ref.last + ", so stale() should be false");
            if (!Feed.compare(day, you, ref.book, day.random.nextInt(1, 7), book, book)) day.line(Tone.DIM, "The right book here is the one after update " + ref.last);
        }
    }

    @Override public List<exchange.core.Cases.Case> cases() { return ViewTests.all(); }

    @Override public void play(Day day) {
        Session s = new Session(day);
        day.event("The market is about to open. The book is empty");
        s.feed.draw(day);
        s.check(s.steady);
        example(s);
        for (int i = 0; i < 18; i++) s.arrive();
        leave(s, day.random.nextBoolean() ? Side.BUY : Side.SELL);
        for (int i = 0; i < 6; i++) s.arrive();

        // Updates overtake the snapshot.
        s.lose();
        s.arrive();
        Snapshot shot = s.feed.snapshot();
        s.arrive();
        s.arrive();
        s.repair(shot);
        s.arrive();

        for (int i = 0; i < 7; i++) {
            for (int n = day.random.nextInt(1, 4); n > 0; n--) s.arrive();
            switch ((i + (int) day.seed) % 5) {
                case 0 -> outOfOrder(s);
                case 1 -> lostTwice(s);
                case 2 -> tooOld(s);
                case 3 -> ahead(s);
                default -> cameLate(s);
            }
        }
        s.arrive();
        s.arrive();
    }

    private static void example(Session s) {
        for (Step x : EXAMPLE) {
            Update u = x.update();
            if (u != null && u.seq() > s.feed.seq) s.feed.set(u.side(), u.price(), u.shares());
            if (x.lost()) s.lose(u);
            else if (u != null) s.arrive(u, u.seq() <= s.ref.last ? ", for the second time" : "");
            else if (x.snapshot() != null) s.repair(x.snapshot());
        }
    }

    /** One side empties completely, price by price. */
    private static void leave(Session s, Side side) {
        s.day.event("Bad news about ACME. " + (side == Side.BUY ? "Buyers" : "Sellers") + " start to leave");
        while (!s.feed.book.side(side).isEmpty())
            s.arrive(s.feed.set(side, side == Side.BUY ? s.feed.book.bestBid() : s.feed.book.bestAsk(), 0), "");
    }

    /** The kept updates arrive in the wrong order, one of them twice. */
    private static void outOfOrder(Session s) {
        s.lose();
        s.arrive();
        Snapshot shot = s.feed.snapshot();
        Update a = s.feed.next(), b = s.feed.next(), c = s.feed.next();
        s.arrive(c, ", ahead of the others");
        s.arrive(a, "");
        s.arrive(c, ", for the second time");
        s.arrive(b, "");
        s.repair(shot);
    }

    /** Another update goes missing after the snapshot was taken, so one snapshot isn't enough. */
    private static void lostTwice(Session s) {
        s.lose();
        s.arrive();
        Snapshot shot = s.feed.snapshot();
        s.arrive();
        s.lose();
        s.arrive();
        s.repair(shot);
        Snapshot next = s.feed.snapshot();
        s.arrive();
        s.repair(next);
    }

    /** A snapshot that was slow to arrive describes a book you've already moved past. */
    private static void tooOld(Session s) {
        Snapshot shot = s.feed.snapshot();
        s.arrive();
        s.arrive();
        s.repair(shot);
        s.arrive();
    }

    /** The snapshot is faster than the updates it includes. */
    private static void ahead(Session s) {
        Update a = s.feed.next(), b = s.feed.next();
        s.repair(s.feed.snapshot());
        s.arrive(a, ", late");
        s.arrive(b, ", late");
        s.arrive();
    }

    /** The missing update turns up after all, but only a snapshot ends the wait. */
    private static void cameLate(Session s) {
        Update late = s.feed.next();
        s.arrive();
        s.arrive(late, ", late");
        Snapshot shot = s.feed.snapshot();
        s.arrive();
        s.repair(shot);
    }
}
