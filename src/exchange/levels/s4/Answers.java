package exchange.levels.s4;

import desk.PriceLevel;
import desk.Side;
import desk.Slice;
import desk.VenueBook;
import exchange.core.Day;
import exchange.core.Day.Tone;
import exchange.core.Level;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Exchanges that answer late, partly, or not at all. The two levels about them share this. */
final class Answers {
    private Answers() {}

    static final VenueBook HARBOR = new VenueBook("Harbor", 0, List.of(new PriceLevel(2484, 200)), List.of(new PriceLevel(2486, 200)));
    static final VenueBook NORTH = new VenueBook("North", 0, List.of(new PriceLevel(2483, 500)), List.of(new PriceLevel(2488, 500)));
    static final List<VenueBook> BOOKS = List.of(HARBOR, NORTH);

    /** One call in the worked example. The brief and the trading day both go through these. */
    sealed interface Step {
        String note();
        record Route(int shares, String note) implements Step {}
        record Reroute(String note) implements Step {}
        record Result(Slice asked, int filled, String note) implements Step {}
        record Down(String venue, String note) implements Step {}
        record Up(String venue, String note) implements Step {}
    }
    static Slice at(VenueBook b, int shares) { return new Slice(b.venue(), b.asks().getFirst().price(), shares); }

    static String example(List<Step> steps) {
        Venues.Reference ref = new Venues.Reference();
        StringBuilder out = new StringBuilder("```example");
        for (Step s : steps) {
            out.append("\n");
            switch (s) {
                case Step.Route r -> out.append(Venues.routeCall(Side.BUY, r.shares, 2490)).append("\n=> ").append(ref.route(Side.BUY, r.shares, 2490, BOOKS));
                case Step.Reroute r -> out.append("reroute(books)\n=> ").append(ref.reroute(BOOKS));
                case Step.Result r -> { out.append("result(" + r.asked + ", " + r.filled + ")"); ref.result(r.asked, r.filled); }
                case Step.Down d -> { out.append("down(\"" + d.venue + "\")"); ref.down(d.venue); }
                case Step.Up u -> { out.append("up(\"" + u.venue + "\")"); ref.up(u.venue); }
            }
            out.append("\n").append(s.note()).append("\n");
        }
        return out.append("```").toString();
    }

    static final int[] FEES = {2, 0, 3, -1};

    static final class Session {
        final Day day;
        final Venues.Calls you;
        final Venues.Reference ref = new Venues.Reference();
        final Day.Goal best, safe, off;
        /** Slices without a result. */
        final List<Slice> waiting = new ArrayList<>();
        Side side;
        int shares, limit, filled;
        double mid = 2490;

        Session(Day day, boolean outages) {
            this.day = day;
            you = day.call(Venues.Calls.class, day.create("Router"));
            best = day.goal("The right shares go to the right exchanges");
            safe = day.goal("Never more than the order needs, never past the limit");
            off = outages ? day.goal("Nothing goes to an exchange that's down") : null;
        }

        List<VenueBook> books() {
            mid += day.random.nextGaussian();
            return Venues.books(day.random, (int) mid, FEES, false);
        }

        /** A new order of random size. */
        void route() {
            Side s = day.random.nextBoolean() ? Side.BUY : Side.SELL;
            route(s, 10 * day.random.nextInt(50, 160), (int) mid + (s == Side.BUY ? 1 : -1) * day.random.nextInt(5, 13), books());
        }

        List<Slice> route(Side side, int shares, int limit, List<VenueBook> books) {
            this.side = side;
            this.shares = shares;
            this.limit = limit;
            filled = 0;
            day.event("New order: " + Venues.wants(side, shares, limit).toLowerCase());
            Venues.table(day, side, books, ref, true, true);
            List<Slice> right = ref.route(side, shares, limit, books);
            sent(you.route(side, shares, limit, books), right, shares);
            return right;
        }

        void reroute() { reroute(books()); }

        void reroute(List<VenueBook> books) {
            int need = ref.need;
            day.event("Find a place for the rest of the order");
            if (side != null) {
                Venues.table(day, side, books, ref, true, true);
                day.line(Tone.FACT, "Of " + shares + " shares, " + filled + " are filled and " + Venues.total(waiting) + " are on their way, so " + need + " need a place");
            }
            sent(you.reroute(books), ref.reroute(books), need);
        }

        private void sent(List<Slice> yours, List<Slice> right, int need) {
            if (!Venues.compare(day, yours, right, side == null ? Side.BUY : side, need, limit, best, safe))
                day.line(Tone.DIM, "Any results that follow are for the slices that should have been sent");
            if (yours != null) for (Slice s : yours) if (s != null && ref.down.contains(s.venue())) { off.fail(s.venue() + " is down, so that slice goes nowhere"); break; }
            waiting.addAll(right);
            points();
        }

        void result(Slice s) {
            result(s, day.random.nextInt(3) > 0 ? s.shares() : day.random.nextInt(0, s.shares() + 1));
        }

        void result(Slice s, int got) {
            waiting.remove(s);
            filled += got;
            day.line(got == s.shares() ? Tone.PLAIN : Tone.FACT, s.venue() + (got == s.shares() ? " fills all " : got == 0 ? " fills none of the " : " fills only " + got + " of the ") + s.shares());
            you.result(s, got);
            ref.result(s, got);
        }

        /** Results from every exchange that works. */
        void results() {
            List<Slice> now = waiting.stream().filter(s -> !ref.down.contains(s.venue())).toList();
            if (now.isEmpty()) return;
            day.event("Results come back");
            for (Slice s : now) result(s);
            day.led(Tone.DEAL, "FILLED " + filled, "OF " + shares);
            points();
        }

        void down(String venue) {
            boolean already = ref.down.contains(venue);
            long there = Venues.total(waiting.stream().filter(s -> s.venue().equals(venue)).toList());
            day.event(venue + (already ? " is still down" : " goes down") + (there > 0 ? ", with " + there + " of your shares on their way to it" : ""));
            day.led(Tone.BAD, venue.toUpperCase(), "DOWN");
            you.down(venue);
            ref.down.add(venue);
        }

        void late(String venue) {
            List<Slice> now = waiting.stream().filter(s -> s.venue().equals(venue)).toList();
            if (now.isEmpty()) return;
            day.event("At last, " + venue + " says what happened to your shares");
            for (Slice s : now) result(s);
            day.led(Tone.DEAL, "FILLED " + filled, "OF " + shares);
            points();
        }

        void up(String venue) {
            day.event(venue + (ref.down.contains(venue) ? " works again" : " says it's fine, but it was never down"));
            day.led(Tone.PLAIN, venue.toUpperCase(), "UP");
            you.up(venue);
            ref.down.remove(venue);
        }

        void points() {
            if (side == null) return;
            day.point("filled", filled);
            day.point("on the way", Venues.total(waiting));
            day.point("ordered", shares);
        }

        /** An exchange that has some of the order, so its failure matters. */
        String busy() { return waiting.isEmpty() ? Venues.NAMES[day.random.nextInt(4)] : waiting.get(day.random.nextInt(waiting.size())).venue(); }

        void play(Step step) {
            switch (step) {
                case Step.Route r -> route(Side.BUY, r.shares, 2490, BOOKS);
                case Step.Reroute r -> reroute(BOOKS);
                case Step.Result r -> { day.event(r.asked.venue() + " answers"); result(r.asked, r.filled); }
                case Step.Down d -> down(d.venue);
                case Step.Up u -> up(u.venue);
            }
        }

        /** Every slice gets its result, so the next order can start. */
        void finish() { results(); for (String v : Venues.NAMES) late(v); }
    }
}
