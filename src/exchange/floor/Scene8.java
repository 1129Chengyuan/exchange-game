package exchange.floor;

import desk.ChildOrder;
import desk.ClientOrder;
import desk.Order;
import desk.PriceLevel;
import desk.Report;
import desk.Side;
import desk.Snapshot;
import desk.Update;
import exchange.core.Day.Tone;
import exchange.core.Day.Unit;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.IntConsumer;

/**
 * The whole system at work: one client order, three exchanges, and everything that can go wrong with them.
 * The market never reacts to the player, so every version of the code meets the same one. Each minute's buying is
 * compared with what buying an even piece at the cheapest real prices cost at that moment, so timing luck can't pay or cost.
 */
public final class Scene8 extends Scene {
    private static final int MINUTES = 40, TARGET = 20_000, PIECE = TARGET / MINUTES, MOST_ORDERS = 200;
    private static final double END = 24, FIRST = 1, STEP = .55, NEWS = 13;
    /** Dollars. */
    private static final double FEE = .02, PENALTY = .5, FINE = 25;
    /** Updates a second on screen, and times slower than real life. */
    private static final double[] RATE = {40, 45, 55, 60, 75}, SLOWER = {1_000, 2_000, 4_000, 8_000, 14_000};
    private static final List<String> NAMES = List.of("NORTH", "EAST", "HARBOR");
    private static final int[] FEES = {3, 1, 6}; // tenths of a cent a share

    interface Prices { void onUpdate(String venue, Update update); }
    /** The levels add these a few at a time, so check with has() before calling the later ones. */
    interface Works {
        void onUpdate(String venue, Update update);
        List<ChildOrder> onMinute(int minute, int marketVolume);
        void onReport(Report report);
        int done();
        List<String> stale();
        void onSnapshot(String venue, Snapshot snapshot);
        void onDown(String venue);
        void onUp(String venue);
        List<Long> unanswered();
    }

    @Override public String set() { return "8"; }
    @Override public String station() { return "The whole firm"; }
    @Override public String title() { return "Everything at once"; }
    @Override public String about() { return "Your whole system buys 20,000 ACME for one client, on three exchanges at once. It has to finish on time, buy no share twice, and stay close to the best price."; }
    @Override public String file() { return "ExecutionSystem"; }
    @Override public List<String> levels() { return List.of("8-1", "8-2", "8-3"); }
    @Override public String struggle() { return "second-level-3"; }
    @Override public int struggleDay() { return 4; }
    @Override public List<String> days() {
        return List.of("Nothing goes wrong.", "Messages about your orders arrive twice or mixed up.", "Price updates get lost too, and an exchange closes for a while.",
            "Mixed-up messages, and your program dies three times. Only its journal is left.", "All of that, on the day of a big headline.");
    }

    // ---------------------------------------------------------------- the market

    private record Change(double t, int venue, Update update) {}

    /** One exchange's sellers and buyers. */
    private static final class Book {
        final TreeMap<Integer, Integer> asks = new TreeMap<>(), bids = new TreeMap<>();
        long seq;

        void on(Update u) {
            TreeMap<Integer, Integer> side = u.side() == Side.SELL ? asks : bids;
            if (u.shares() == 0) side.remove(u.price()); else side.put(u.price(), u.shares());
            seq = u.seq();
        }
        Snapshot snapshot() { return new Snapshot(seq, levels(bids.descendingMap()), levels(asks)); }
        private static List<PriceLevel> levels(Map<Integer, Integer> m) { return m.entrySet().stream().map(e -> new PriceLevel(e.getKey(), e.getValue())).toList(); }
    }

    /** The books at some moment, replayed from the changes. */
    private static final class Tape {
        final List<Change> changes;
        final Book[] books = {new Book(), new Book(), new Book()};
        int next;

        Tape(List<Change> before, List<Change> changes) { this.changes = changes; for (Change c : before) books[c.venue].on(c.update); }
        Change step() { Change c = changes.get(next++); books[c.venue].on(c.update); return c; }
    }

    private static double at(int minute) { return FIRST + minute * STEP; }

    /** The price in the middle of everything, in cents. */
    private static double price(int day, double t) {
        double jump = day < 5 || t < NEWS ? 0 : 140 * (1 - Math.exp(-(t - NEWS) / 1.6));
        return 2500 + Math.sin(t * 1.9) * 2 + Math.sin(t * .7) * 3 + t * 2.2 + jump;
    }

    /** Everything that happened today, the same for everyone. */
    private static final class Today {
        final List<Change> before = new ArrayList<>(), changes = new ArrayList<>();
        final Set<Integer> lost = new HashSet<>(), deaths;
        final int closed, closes, opens;
        final boolean messy;

        Today(int day) {
            messy = day >= 2;
            closed = day == 5 ? 0 : 1;
            closes = day == 3 ? 11 : day == 5 ? 9 : -1;
            opens = day == 3 ? 24 : day == 5 ? 18 : -1;
            deaths = day == 4 ? Set.of(9, 18, 29) : day == 5 ? Set.of(14, 26, 33) : Set.of();
            Random r = new Random(day * 131L);
            Tape tape = new Tape(List.of(), changes);
            Book[] b = tape.books;
            for (int v = 0; v < 3; v++) for (int i = 0; i < 200; i++) {
                put(before, b, 0, v, Side.SELL, 2502 + i, size(r));
                put(before, b, 0, v, Side.BUY, 2499 - i, size(r));
            }
            for (double t = .1; t < END - 1; t += 1 / (RATE[day - 1] * (day == 5 && t > NEWS && t < NEWS + 4 ? 4.5 : 1))) {
                int v = r.nextInt(3);
                if (v == closed && isClosed(t)) continue; // silent until it opens again
                Side side = r.nextInt(5) == 0 ? Side.BUY : Side.SELL;
                int want = (int) Math.round(price(day, t)) + 1 + (int) Math.floorMod(Math.round(t * .8 + v * 1.7), 3L);
                while (!b[v].asks.isEmpty() && b[v].asks.firstKey() < want) put(changes, b, t, v, Side.SELL, b[v].asks.firstKey(), 0);
                while (b[v].bids.lastKey() >= want - 1) put(changes, b, t, v, Side.BUY, b[v].bids.lastKey(), 0);
                if (!b[v].asks.containsKey(want)) put(changes, b, t, v, Side.SELL, want, size(r));
                else if (side == Side.BUY) put(changes, b, t, v, side, want - 2 - r.nextInt(5), size(r));
                else put(changes, b, t, v, side, want + r.nextInt(6), size(r));
            }
            if (closes >= 0 || day == 5) {
                double[] when = day == 3 ? new double[] {4.2, 9, 15.5} : new double[] {3.6, 11.2, 14.4, 17};
                for (int k = 0; k < when.length; k++) {
                    int v = (k + 2) % 3;
                    if (v == closed && isClosed(when[k])) v = (v + 1) % 3;
                    for (int i = 0; i < changes.size(); i++) if (changes.get(i).t >= when[k] && changes.get(i).venue == v) { lost.add(i); break; }
                }
            }
        }
        boolean isClosed(double t) { return closes >= 0 && t >= at(closes) - .01 && t < at(opens) - .01; }
        boolean open(int venue, double t) { return venue != closed || !isClosed(t); }

        private static int size(Random r) { return 200 + 100 * r.nextInt(7); }
        private static void put(List<Change> out, Book[] b, double t, int v, Side side, int price, int shares) {
            Update u = new Update(b[v].seq + 1, side, price, shares);
            b[v].on(u);
            out.add(new Change(t, v, u));
        }
    }

    /** Buys at the cheapest prices after fees, which nobody can do better. Returns cents a share. */
    private static double fairPrice(Book[] books, Today today, double t, int shares) {
        List<int[]> all = new ArrayList<>();
        for (int v = 0; v < 3; v++) if (today.open(v, t)) for (var e : books[v].asks.entrySet()) all.add(new int[] {e.getKey() * 10 + FEES[v], e.getValue()});
        all.sort((a, b) -> Integer.compare(a[0], b[0]));
        double cost = 0;
        int left = shares;
        for (int[] x : all) { int n = Math.min(left, x[1]); cost += n * x[0] / 10.0; left -= n; if (left == 0) break; }
        return left == shares ? 0 : cost / (shares - left);
    }

    // ---------------------------------------------------------------- the player's system

    private static boolean has(String method) {
        try {
            return Arrays.stream(Class.forName("ExecutionSystem").getDeclaredMethods()).anyMatch(m -> m.getName().equals(method));
        } catch (ClassNotFoundException e) {
            return false;
        }
    }

    @Override public void play(Shift s) throws Exception {
        Path folder = Files.createTempDirectory("exchange-floor");
        try {
            new Firm(s, folder.resolve("journal.txt")).work();
        } finally {
            try (var files = Files.list(folder)) { for (Path p : files.toList()) Files.deleteIfExists(p); }
            Files.deleteIfExists(folder);
        }
    }

    /** One day of the player's system. */
    private static final class Firm {
        final Shift s;
        final Path file;
        final Today today;
        final boolean snapshots = has("stale") && has("onSnapshot"), outages = has("onDown") && has("onUp"), remembers = has("start") && has("unanswered");
        final Map<String, Integer> fees = new LinkedHashMap<>();
        final ClientOrder client;
        final Set<Long> used = new HashSet<>();
        final Random trouble;
        /** What the exchanges look like now, and what the system has been told, which lags when it's slow. */
        final Tape real, told;
        final boolean[] gap = new boolean[3];
        /** Added to an exchange's update numbers after rebuild, which starts them again at 1. */
        final long[] shift = new long[3];
        final int[] bought = new int[3];
        double[] in, out;
        Works you;
        long fillId = 1;
        int total, dead, refused, extra, forgotten, blind;
        double cost;

        Firm(Shift s, Path file) {
            this.s = s;
            this.file = file;
            today = new Today(s.day);
            real = new Tape(today.before, today.changes);
            told = new Tape(today.before, today.changes);
            trouble = new Random(s.day * 977L);
            for (int v = 0; v < 3; v++) fees.put(NAMES.get(v), FEES[v]);
            int[] usual = new int[MINUTES];
            Arrays.fill(usual, 4 * PIECE);
            client = new ClientOrder("ACME", TARGET, 3000, MINUTES, usual);
        }

        void work() throws IOException {
            List<Change> changes = today.changes;
            int count = changes.size();
            double slower = SLOWER[s.day - 1];
            double[] took = s.time(count, () -> {
                Prices p = s.create(Prices.class, "ExecutionSystem", client, fees);
                for (Change c : today.before) p.onUpdate(NAMES.get(c.venue), c.update);
                return (IntConsumer) i -> p.onUpdate(NAMES.get(changes.get(i).venue), changes.get(i).update);
            });
            in = changes.stream().mapToDouble(Change::t).toArray();
            out = Shift.through(in, took, slower);
            scenery(took, slower);

            start();
            for (Change c : today.before) you.onUpdate(NAMES.get(c.venue), c.update);
            for (int m = 0; m < MINUTES; m++) minute(m);
            finish(took);
        }

        /** Morning, or after a crash. A class without start() begins with nothing, which is all it can do. */
        private void start() {
            if (s.day < 4 || !remembers) { you = s.create(Works.class, "ExecutionSystem", client, fees); used.clear(); return; }
            Object o = s.callStatic("ExecutionSystem", "start", new Class<?>[] {ClientOrder.class, Map.class, Path.class}, client, fees, file);
            if (o == null) throw new exchange.core.PlayerError(new NullPointerException("start returned null"));
            you = s.view(Works.class, o);
        }

        private void minute(int m) throws IOException {
            double t = at(m);
            while (real.next < in.length && in[real.next] <= t) real.step();
            // The system only knows the updates it has worked through by now.
            while (told.next < in.length && out[told.next] <= t) {
                boolean lost = today.lost.contains(told.next);
                Change c = told.step();
                if (lost) gap[c.venue] = true; else tell(c.venue, c.update);
            }
            if (outages && m == today.closes) you.onDown(NAMES.get(today.closed));
            if (outages && m == today.opens) you.onUp(NAMES.get(today.closed));
            if (snapshots) {
                List<String> stale = you.stale();
                if (stale != null) for (String name : new LinkedHashSet<>(stale)) {
                    int v = NAMES.indexOf(name);
                    if (v < 0) continue;
                    you.onSnapshot(name, told.books[v].snapshot());
                    gap[v] = false;
                }
            }
            for (int v = 0; v < 3; v++) if (gap[v] && today.open(v, t)) { blind++; break; }
            if (m == MINUTES - 1) for (int v = 0; v < 3; v++) if (today.open(v, t)) { // one seller for whatever is left, so an order can always be finished
                int p = real.books[v].asks.firstKey() + 9;
                Update u = new Update(told.books[v].seq + 1, Side.SELL, p, TARGET);
                real.books[v].asks.put(p, TARGET);
                told.books[v].asks.put(p, TARGET);
                if (told.next == real.next) tell(v, u);
            }

            List<ChildOrder> orders = you.onMinute(m, 4 * PIECE);
            if (orders == null) orders = List.of();
            double fair = fairPrice(real.books, today, t, PIECE), before = cost;
            int had = total;
            Map<Long, List<Report>> reports = new LinkedHashMap<>();
            int sent = 0;
            int[] asked = new int[3], were = bought.clone();
            boolean[] missed = gap.clone();
            int lost = dead;
            List<Map<Integer, Integer>> taken = List.of(new HashMap<>(), new HashMap<>(), new HashMap<>());
            for (ChildOrder c : orders) {
                if (c == null || c.order() == null || sent++ >= MOST_ORDERS) { refused++; continue; }
                int to = NAMES.indexOf(c.venue());
                if (to >= 0) asked[to] = (int) Math.min(1_000_000L, asked[to] + (long) Math.max(0, c.order().shares()));
                reports.computeIfAbsent(c.order().id(), k -> new ArrayList<>()).addAll(trade(c, m, t, taken));
            }
            boolean dies = today.deaths.contains(m);
            if (!dies) for (List<Report> l : reports.values()) for (Report r : l) you.onReport(r);
            earn(t, fair, total - had, cost - before);
            if (dies) crash(t, reports);
            show(m, t, dies);
            List<Object> places = new ArrayList<>();
            for (int v = 0; v < 3; v++) places.add(exchange.core.Day.map("open", today.open(v, t), "price", real.books[v].asks.firstKey(), "sent", asked[v], "got", bought[v] - were[v], "missed", missed[v] && today.open(v, t)));
            frames.add(exchange.core.Day.map("t", Shift.round(t), "places", places, "says", you.done(), "really", total, "dies", dies, "dead", dead - lost));
        }

        private void tell(int v, Update u) { you.onUpdate(NAMES.get(v), new Update(u.seq() + shift[v], u.side(), u.price(), u.shares())); }

        /** Trades what it can at once and cancels the rest. The reports are in the order they arrive. */
        private List<Report> trade(ChildOrder c, int m, double t, List<Map<Integer, Integer>> taken) {
            Order o = c.order();
            int v = NAMES.indexOf(c.venue());
            boolean busy = trouble.nextInt(100) < 6, twice = trouble.nextInt(100) < 40, mixed = trouble.nextInt(100) < 40;
            if (v < 0 || o.side() != Side.BUY || !"ACME".equals(o.stock()) || o.shares() <= 0 || o.price() > client.limit() || !used.add(o.id())) {
                refused++;
                return List.of(new Report.Rejected(o.id(), "not a usable order"));
            }
            if (!today.open(v, t)) {
                dead++;
                s.money(t, -FINE * s.day, "Sent to a closed exchange");
                return List.of(new Report.Rejected(o.id(), "closed"));
            }
            if (today.messy && busy && m < MINUTES - 1) return List.of(new Report.Rejected(o.id(), "too busy"));
            List<Report> out = new ArrayList<>(List.of(new Report.Accepted(o.id())));
            int left = o.shares();
            for (var e : real.books[v].asks.entrySet()) {
                int gone = taken.get(v).getOrDefault(e.getKey(), 0), n = Math.min(left, e.getValue() - gone);
                if (left == 0 || e.getKey() > o.price()) break;
                if (n <= 0) continue;
                taken.get(v).put(e.getKey(), gone + n);
                out.add(new Report.Fill(o.id(), fillId++, e.getKey(), n));
                left -= n;
                bought[v] += n;
                total += n;
                cost += n * (e.getKey() + FEES[v] / 10.0);
            }
            if (left > 0) out.add(new Report.Cancelled(o.id()));
            if (today.messy) {
                if (twice) for (Report r : List.copyOf(out)) if (r instanceof Report.Fill) { out.add(r); break; }
                if (mixed) Collections.shuffle(out, trouble);
            }
            return out;
        }

        /** Pays for this minute's shares. The client only wants 20,000, and pays what an even piece really cost right then. */
        private void earn(double t, double fair, int shares, double paid) {
            if (shares == 0) return;
            int over = Math.min(shares, Math.max(0, total - TARGET)), wanted = shares - over;
            double each = paid / shares;
            if (wanted > 0) {
                s.money(t, wanted * FEE * s.day, "Fees");
                double worse = (each - fair) * wanted / 100;
                if (Math.abs(worse) >= .01) s.money(t, -worse, "Your price against the best one");
            }
            if (over > 0) { extra += over; s.money(t, -over * PENALTY * s.day, "Shares nobody ordered"); }
            s.dot(t, fair, each, over > 0 ? Tone.BAD : each > fair + 1 ? Tone.SELL : Tone.BUY);
        }

        private void crash(double t, Map<Long, List<Report>> reports) throws IOException {
            if (remembers) Files.writeString(file, "FILL\t12", StandardOpenOption.CREATE, StandardOpenOption.APPEND); // it died halfway through a line
            start();
            if (remembers) {
                List<Long> open = you.unanswered();
                if (open != null) for (long id : new LinkedHashSet<>(open)) for (Report r : reports.getOrDefault(id, List.of())) you.onReport(r);
            }
            for (int v = 0; v < 3; v++) {
                if (snapshots) you.onSnapshot(NAMES.get(v), told.books[v].snapshot());
                else rebuild(v);
                gap[v] = false;
                if (outages && !today.open(v, t)) you.onDown(NAMES.get(v));
            }
            forgotten = Math.max(forgotten, total - you.done());
        }
        /** For a class that can't take a snapshot: the whole book again as updates, like in the morning. */
        private void rebuild(int v) {
            Book b = told.books[v];
            long seq = 0;
            for (var e : b.asks.entrySet()) you.onUpdate(NAMES.get(v), new Update(++seq, Side.SELL, e.getKey(), e.getValue()));
            for (var e : b.bids.entrySet()) you.onUpdate(NAMES.get(v), new Update(++seq, Side.BUY, e.getKey(), e.getValue()));
            shift[v] = seq - b.seq;
        }

        // ---------------------------------------------------------------- what the page shows

        private void scenery(double[] took, double slower) {
            s.end = END;
            s.clock = String.format("Each minute of the day takes half a second here. Your code's real times are shown %,.0f times slower.", slower);
            s.client("Juniper wants 20,000 shares of ACME in 40 minutes", "Not one share more, not one less, and close to the best price on the market.");
            s.chart("Price of ACME", Unit.MONEY, false);
            int count = in.length;
            double[] best = new double[count];
            Tape tape = new Tape(today.before, today.changes);
            for (int i = 0; i < count; i++) {
                tape.step();
                int low = Integer.MAX_VALUE;
                for (int v = 0; v < 3; v++) if (today.open(v, in[i])) low = Math.min(low, tape.books[v].asks.firstKey());
                best[i] = low;
            }
            s.line("best price for sale", Tone.PLAIN, in, best);
            for (int v = 0; v < 3; v++) {
                int venue = v;
                int[] mine = java.util.stream.IntStream.range(0, count).filter(i -> today.changes.get(i).venue == venue && !today.lost.contains(i)).toArray();
                s.queue("Price updates from " + NAMES.get(v), "Your system", Arrays.stream(mine).mapToDouble(i -> in[i]).toArray(), Arrays.stream(mine).mapToDouble(i -> out[i]).toArray(), null);
            }
            s.wall(0, "Buy ACME", "20,000", Tone.PLAIN);
            String shut = NAMES.get(today.closed);
            if (today.closes >= 0) {
                s.mark(at(today.closes), shut + " closes", Tone.BAD);
                s.wall(at(today.closes) - .05, shut + " closed", "", Tone.BAD);
                s.wall(at(today.opens) - .05, shut + " is back", "", Tone.BUY);
                if (s.day == 3) s.mark(at(today.opens), shut + " is back", Tone.BUY);
            }
            if (s.day == 5) {
                s.mark(NEWS, "ACME wins a giant chip deal", Tone.FACT);
                s.wall(NEWS, "ACME chip deal", "News", Tone.FACT);
            }
            for (int m : today.deaths) {
                s.mark(at(m), s.day == 5 ? "Crash" : "Your program dies", Tone.BAD);
                s.wall(at(m), "Crash", "Restarting", Tone.BAD);
            }
        }

        private final List<Object> frames = new ArrayList<>();
        private final List<Double> times = new ArrayList<>(), averages = new ArrayList<>();

        private void show(int m, double t, boolean dies) {
            if (total > 0) { times.add(t); averages.add(cost / total); }
            s.progress(t, Math.min(1, total / (double) TARGET), String.format("%,d bought", total));
            s.score(t, "Shares still to buy", String.format("%,d", Math.max(0, TARGET - total)), total >= TARGET ? Tone.BUY : Tone.PLAIN);
            s.score(t, "Shares nobody ordered", String.format("%,d", extra), extra > 0 ? Tone.BAD : Tone.BUY);
            List<List<String>> rows = new ArrayList<>();
            for (int v = 0; v < 3; v++) rows.add(List.of(NAMES.get(v), today.open(v, t) ? String.format("%.2f", real.books[v].asks.firstKey() / 100.0) : "closed", String.format("%,d bought", bought[v])));
            s.table(t, "The exchanges", rows);
            int says = you.done();
            s.table(t, "Shares bought", List.of(List.of("Your system says", String.format("%,d", says)), List.of("Really", String.format("%,d", total))));
            boolean special = dies || m == today.closes || m == today.opens || s.day == 5 && t >= NEWS && t < NEWS + 1.2;
            if (!special) s.wall(t, extra > 0 ? "Too many" : total >= TARGET ? "All bought" : String.format("ACME %.2f", real.books[2].asks.firstKey() / 100.0),
                extra > 0 ? String.format("+%,d", extra) : total * 100 / TARGET + "%", extra > 0 ? Tone.BAD : total >= TARGET ? Tone.BUY : Tone.PLAIN);
        }

        private void finish(double[] took) {
            double t = at(MINUTES - 1) + .4;
            int missing = Math.max(0, TARGET - total);
            s.view("system", "names", NAMES, "minutes", frames, "target", TARGET, "journal", s.day >= 4, "remembers", remembers);
            s.score(t, "Shares still to buy", String.format("%,d", missing), missing > 0 ? Tone.BAD : Tone.BUY);
            if (missing > 0) s.money(t, -missing * PENALTY * s.day, "Never bought");
            s.line("your average", Tone.BUY, times.stream().mapToDouble(x -> x).toArray(), averages.stream().mapToDouble(x -> x).toArray());
            s.wall(t, missing > 0 ? "Not finished" : extra > 0 ? "Too many" : "All bought", missing > 0 ? String.format("%,d", missing) : extra > 0 ? String.format("+%,d", extra) : "20,000", s.profit() > 0 ? Tone.BUY : Tone.BAD);
            int most = 0;
            double sum = 0;
            for (int i = 0; i < in.length; i++) { most = Math.max(most, i - Shift.last(out, in[i])); sum += took[i]; }
            s.number("Shares bought", String.format("%,d of %,d", total, TARGET));
            s.number("Time for one price update", String.format("%,.0f billionths of a second", sum / in.length));
            s.number("Most updates waiting", String.format("%,d", most));
            if (!today.deaths.isEmpty()) s.number("Most shares forgotten after a crash", String.format("%,d", forgotten));
            if (today.closes >= 0) s.number("Orders sent to a closed exchange", String.format("%,d", dead));

            List<String> facts = new ArrayList<>();
            if (!today.deaths.isEmpty() && !remembers) facts.add("Your class has no start and unanswered methods yet, so each new copy of the program began the client's order again from zero.");
            else if (forgotten > 0) facts.add(String.format("After a crash your system had forgotten up to %,d shares it had already bought.", forgotten));
            if (most > 60) facts.add(String.format("At its worst %,d price updates were waiting, so it was working with old prices.", most));
            if (extra > 0) facts.add(String.format("It bought %,d shares nobody ordered.", extra));
            if (missing > 0) facts.add(String.format("%,d shares were never bought.", missing));
            if (dead > 0) facts.add(String.format("%d orders went to %s while it was closed.", dead, NAMES.get(today.closed)));
            if (blind > 0) facts.add(String.format("For %d minutes it worked with the prices of an exchange that it had missed an update from.", blind));
            if (refused > 0) facts.add(String.format("The exchanges refused %d orders that broke a rule, such as a used id or a price over the limit.", refused));
            if (facts.isEmpty()) facts.add("Every share was bought once, on time, and close to the best price on the market. The whole day ran on your code.");
            s.verdict(String.join(" ", facts.subList(0, Math.min(3, facts.size()))));
        }
    }
}
