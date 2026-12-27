package exchange.levels.s8;

import desk.ChildOrder;
import desk.ClientOrder;
import desk.Order;
import desk.PriceLevel;
import desk.Report;
import desk.Side;
import desk.Snapshot;
import desk.Update;
import exchange.core.Day;
import exchange.core.Day.Tone;
import exchange.levels.s5.PriceWorld;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.TreeMap;

/** Three exchanges and one client order, minute by minute. The player's whole system trades here. */
final class Street {
    /** The player's ExecutionSystem, as the game sees it. */
    interface Calls {
        void onUpdate(String venue, Update update);
        List<ChildOrder> onMinute(int minute, int marketVolume);
        void onReport(Report report);
        int done();
        List<String> stale();
        void onSnapshot(String venue, Snapshot snapshot);
        void onDown(String venue);
        void onUp(String venue);
        void stop();
        List<Long> unanswered();
    }

    /** What goes wrong today. */
    record Trouble(boolean messy, boolean stops, boolean dies) {}

    static final Map<String, Integer> FEES = fees();
    private static final int MINUTES = 40, TARGET = 20_000;

    private static Map<String, Integer> fees() {
        Map<String, Integer> m = new LinkedHashMap<>();
        m.put("NORTH", 3);
        m.put("EAST", 1);
        m.put("HARBOR", 6);
        return Collections.unmodifiableMap(m);
    }

    private static final class Venue {
        final String name;
        final int fee;
        final TreeMap<Integer, Integer> asks = new TreeMap<>(), bids = new TreeMap<>(Collections.reverseOrder());
        /** What has been announced, which lags behind while we trade. */
        final Map<Side, Map<Integer, Integer>> told = Map.of(Side.BUY, new TreeMap<>(), Side.SELL, new TreeMap<>());
        long seq;
        boolean down;

        Venue(String name, int fee) { this.name = name; this.fee = fee; }

        TreeMap<Integer, Integer> side(Side s) { return s == Side.BUY ? bids : asks; }

        Snapshot snapshot() { return new Snapshot(seq, levels(bids), levels(asks)); }

        private static List<PriceLevel> levels(TreeMap<Integer, Integer> m) {
            return m.entrySet().stream().map(e -> new PriceLevel(e.getKey(), e.getValue())).toList();
        }
    }

    private final long seed;
    /** Troubles only. The market itself uses its own numbers each minute, so everyone trades the same one. */
    private final Random r;
    private final int outage, back;
    private final String broken;
    private final PriceWorld world;
    private final Trouble trouble;
    private final Map<String, Venue> venues = new LinkedHashMap<>();
    final ClientOrder client;
    private final Set<Long> usedIds = new HashSet<>();
    private double pushed, cost;
    private long fillId = 1;
    /** The last minute. Nothing is rejected in it, so an order can always be finished. */
    private boolean closing;
    int bought;

    Street(long seed, Trouble trouble) {
        this.trouble = trouble;
        this.seed = seed;
        r = new Random(seed * 31 + 5);
        world = new PriceWorld(seed, 120, MINUTES, TARGET).walk(1.5).wobble(3);
        if (trouble.messy) world.crash(12 + r.nextInt(6), 3, 45 + r.nextInt(40));
        outage = trouble.messy ? 8 + r.nextInt(12) : -1;
        back = trouble.messy ? outage + 5 + r.nextInt(5) : -1;
        broken = new ArrayList<>(FEES.keySet()).get(r.nextInt(3));
        FEES.forEach((n, fee) -> venues.put(n, new Venue(n, fee)));
        client = new ClientOrder("ACME", TARGET, world.arrival() + 60, MINUTES, world.typical());
    }

    double slippage() { return bought == 0 ? 0 : cost / bought - world.arrival(); }

    /** Fresh books for this minute, and the updates that announce them, in the order they happened. */
    private Map<String, List<Update>> open(int minute) {
        Map<String, List<Update>> out = new LinkedHashMap<>();
        closing = minute == MINUTES - 1;
        Random r = new Random(seed * 1009 + minute);
        if (minute == outage || minute == back) venues.get(broken).down = minute == outage;
        int usual = client.typicalVolume()[minute];
        for (Venue v : venues.values()) {
            int ask = (int) Math.round(world.withoutYou(minute) + pushed) + r.nextInt(3);
            v.asks.clear();
            v.bids.clear();
            for (int i = 0; i < 5; i++) {
                v.asks.put(ask + i, 10 * Math.max(1, (int) (usual * (0.03 + 0.05 * r.nextDouble()) * (1 + i * 0.5) / 10)));
                v.bids.put(ask - 2 - i, 10 * Math.max(1, (int) (usual * (0.03 + 0.05 * r.nextDouble()) / 10)));
            }
            if (minute == MINUTES - 1) v.asks.merge(ask + 5, TARGET, Integer::sum); // so the order can always be finished
            List<Update> updates = new ArrayList<>();
            for (Side s : Side.values()) {
                Map<Integer, Integer> now = v.side(s), told = v.told.get(s);
                Set<Integer> prices = new java.util.TreeSet<>(told.keySet());
                prices.addAll(now.keySet());
                for (int p : prices) if (!now.getOrDefault(p, 0).equals(told.getOrDefault(p, 0))) updates.add(new Update(0, s, p, now.getOrDefault(p, 0)));
                told.clear();
                told.putAll(now);
            }
            Collections.shuffle(updates, r);
            updates.replaceAll(u -> new Update(++v.seq, u.side(), u.price(), u.shares()));
            out.put(v.name, updates);
        }
        return out;
    }

    /** Trades what it can at once and cancels the rest. Returns the reports in the order they're sent. */
    private List<Report> execute(ChildOrder c) {
        Venue v = venues.get(c.venue());
        Order o = c.order();
        List<Report> out = new ArrayList<>();
        if (v.down) return List.of(new Report.Rejected(o.id(), "closed"));
        if (trouble.messy && !closing && r.nextInt(100) < 5) return List.of(new Report.Rejected(o.id(), "too busy"));
        out.add(new Report.Accepted(o.id()));
        int left = o.shares();
        while (left > 0 && !v.asks.isEmpty() && v.asks.firstKey() <= o.price()) {
            int price = v.asks.firstKey(), has = v.asks.get(price), n = Math.min(left, has);
            out.add(new Report.Fill(o.id(), fillId++, price, n));
            left -= n;
            bought += n;
            cost += (price + v.fee / 10.0) * n;
            if (n == has) v.asks.remove(price); else v.asks.put(price, has - n);
        }
        if (left > 0) out.add(new Report.Cancelled(o.id()));
        pushed += 0.35 * (o.shares() - left) / client.typicalVolume()[0];
        if (trouble.messy) {
            List<Report> fills = out.stream().filter(x -> x instanceof Report.Fill).toList();
            if (!fills.isEmpty() && r.nextInt(100) < 25) out.add(fills.get(r.nextInt(fills.size()))); // the same fill twice
            if (r.nextInt(100) < 20) Collections.shuffle(out, r); // the network mixes them up
        }
        return out;
    }

    /** Runs the whole order against a system the game trusts, and returns its slippage. */
    static double house(long seed, Trouble t) {
        Street s = new Street(seed, new Trouble(t.messy, false, false));
        long id = 1;
        for (int m = 0; m < MINUTES; m++) {
            s.open(m);
            int want = (TARGET - s.bought) / (MINUTES - m);
            while (want > 0) {
                Venue best = null;
                for (Venue v : s.venues.values()) if (!v.down && !v.asks.isEmpty() && v.asks.firstKey() <= s.client.limit()
                    && (best == null || v.asks.firstKey() * 10 + v.fee < best.asks.firstKey() * 10 + best.fee)) best = v;
                if (best == null) break;
                int n = Math.min(want, best.asks.firstEntry().getValue());
                int before = s.bought;
                s.execute(new ChildOrder(best.name, new Order(id++, "house", "ACME", Side.BUY, best.asks.firstKey(), n)));
                want -= n;
                if (s.bought == before && s.trouble.messy) want -= n;
            }
        }
        return s.slippage();
    }

    // ---------------------------------------------------------------- the player's day

    static Street play(Day day, long seed, Trouble trouble) throws Exception {
        Street s = new Street(seed, trouble);
        Path file = trouble.dies ? Files.createTempDirectory("exchange-journal").resolve("journal.txt") : null;
        s.run(day, file);
        return s;
    }

    private Calls start(Day day, Path file) {
        Object o;
        if (file == null) o = day.create("ExecutionSystem", client, FEES);
        else {
            o = day.callStatic("ExecutionSystem", "start", new Class<?>[] {ClientOrder.class, Map.class, Path.class}, client, FEES, file);
            if (o == null) return null;
            day.show("ExecutionSystem", o);
        }
        return day.call(Calls.class, o);
    }

    private void run(Day day, Path file) throws Exception {
        Day.Goal legal = day.goal("Every order it sends makes sense");
        Day.Goal amount = day.goal("Never risks buying more than the client asked for");
        Day.Goal count = day.goal("Always knows how much it has bought");
        Day.Goal views = trouble.messy ? day.goal("Notices missing updates, and avoids closed exchanges") : null;
        Day.Goal stopping = trouble.stops ? day.goal("Sends nothing after the stop button") : null;
        Day.Goal memory = trouble.dies ? day.goal("Remembers its open orders after a crash") : null;
        Day.Goal complete = trouble.stops ? null : day.goal("Finishes the whole order in time");
        day.chart("Price", Day.Unit.MONEY, "your average", "best price for sale", "price when the order arrived");

        day.event(String.format("A client wants %,d ACME in %d minutes, for %s at most", TARGET, MINUTES, Day.money(client.limit())));
        day.led(Tone.PLAIN, "BUY " + String.format("%,d", TARGET), Day.money(world.arrival()));
        day.line(Tone.FACT, "The price right now is " + Day.money(world.arrival()) + ". That's what you'll be measured against");
        Calls you = start(day, file);
        if (you == null) { legal.fail("start returned null"); return; }

        int stopAt = trouble.stops ? 22 + r.nextInt(8) : -1;
        Set<Integer> deaths = trouble.dies ? new HashSet<>(List.of(6 + r.nextInt(5), 16 + r.nextInt(6), 28 + r.nextInt(8))) : Set.of();
        boolean stopped = false;
        for (int minute = 0; minute < MINUTES; minute++) {
            Map<String, List<Update>> news = open(minute);
            if (minute == outage || minute == back) {
                Venue v = venues.get(broken);
                day.event(v.down ? broken + " goes down" : broken + " is back");
                day.led(v.down ? Tone.BAD : Tone.BUY, broken, v.down ? "DOWN" : "BACK");
                day.line(Tone.FACT, v.down ? "Orders sent there will be rejected" : "It accepts orders again");
                if (v.down) you.onDown(broken); else you.onUp(broken);
            }
            if (minute == stopAt) {
                day.event("Someone presses the stop button");
                day.led(Tone.BAD, "STOP", "");
                you.stop();
                stopped = true;
            }
            int best = venues.values().stream().filter(v -> !v.down).mapToInt(v -> v.asks.firstKey()).min().orElse(0);
            day.event(String.format("%s. The best price for sale is %s", world.clock(minute), Day.money(best)));
            day.point("best price for sale", best);
            day.point("price when the order arrived", world.arrival());

            for (Venue v : venues.values()) {
                List<Update> u = news.get(v.name);
                int lose = trouble.messy && u.size() > 3 && r.nextInt(100) < 7 ? r.nextInt(u.size() - 2) : -1;
                for (int i = 0; i < u.size(); i++) if (i != lose) you.onUpdate(v.name, u.get(i));
                if (lose >= 0) {
                    day.line(Tone.FACT, "One update from " + v.name + " got lost on the way");
                    List<String> stale = you.stale();
                    if (views.expect(stale != null && stale.contains(v.name), "stale() should include " + v.name)) you.onSnapshot(v.name, v.snapshot());
                }
            }
            List<ChildOrder> orders = you.onMinute(minute, minute == 0 ? client.typicalVolume()[0] : client.typicalVolume()[minute - 1]);
            if (orders == null) { legal.fail("onMinute returned null. When there's nothing to send, return an empty list"); return; }
            if (stopped && !stopping.expect(orders.isEmpty(), "It still sent " + orders.size() + " order(s) after the stop button")) return;
            if (!check(orders, legal, amount, views)) return;

            boolean dies = deaths.contains(minute), lost = dies && !orders.isEmpty();
            int before = bought;
            Map<Long, List<Report>> unheard = new LinkedHashMap<>();
            for (ChildOrder c : orders) {
                List<Report> reports = execute(c);
                int got = reports.stream().distinct().mapToInt(x -> x instanceof Report.Fill f ? f.shares() : 0).sum();
                String why = reports.getFirst() instanceof Report.Rejected x ? ", rejected: " + x.reason() : "";
                day.line(got > 0 ? Tone.DEAL : Tone.DIM, String.format("%s: %,d of %,d at %s%s", c.venue(), got, c.order().shares(), Day.money(c.order().price()), why));
                if (lost) unheard.put(c.order().id(), reports);
                else for (Report x : reports) you.onReport(x);
            }
            if (orders.isEmpty() && !stopped) day.line(Tone.DIM, "Your system sends nothing");
            if (bought > 0) day.point("your average", cost / bought);
            day.led(bought > before ? Tone.DEAL : Tone.DIM, "+" + String.format("%,d", bought - before), bought * 100 / TARGET + "%");

            if (dies) {
                day.event("Your program dies" + (lost ? " before it hears what happened to those orders" : ""));
                day.led(Tone.BAD, "CRASH", "");
                if (r.nextBoolean()) Files.write(file, "FILL\t12".getBytes(StandardCharsets.UTF_8), StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                day.event("It starts again, with only its journal");
                day.led(Tone.PLAIN, "RESTART", "");
                you = start(day, file);
                if (you == null) { memory.fail("start returned null"); return; }
                List<Long> open = you.unanswered();
                if (open == null) { memory.fail("unanswered returned null"); return; }
                for (long id : unheard.keySet()) if (!memory.expect(open.contains(id), "Order " + id + " was sent and never answered, but unanswered() doesn't list it")) return;
                for (long id : open) if (unheard.containsKey(id)) {
                    day.line(Tone.FACT, "The exchange repeats its reports for order " + id);
                    for (Report x : unheard.get(id)) you.onReport(x);
                }
                for (Venue v : venues.values()) { you.onSnapshot(v.name, v.snapshot()); if (v.down) you.onDown(v.name); }
            }
            int says = you.done();
            if (!count.expect(says == bought, String.format("done() says %,d, but it really bought %,d", says, bought))) return;
            table(day);
        }
        day.event("Time is up");
        day.led(bought == TARGET ? Tone.BUY : Tone.PLAIN, bought == TARGET ? "DONE" : bought * 100 / TARGET + "%", String.format("%.1f", slippage()));
        if (complete != null) complete.expect(bought == TARGET, String.format("%,d shares were never bought", TARGET - bought));
        if (bought > 0) day.line(Tone.FACT, String.format("With fees you paid %s on average, %.1f cents %s than when the order arrived",
            Day.money(cost / bought), Math.abs(slippage()), slippage() > 0 ? "worse" : "better"));
    }

    /** The orders must be possible before the exchanges see them. False stops the day. */
    private boolean check(List<ChildOrder> orders, Day.Goal legal, Day.Goal amount, Day.Goal views) {
        long asked = 0;
        for (ChildOrder c : orders) {
            if (c == null || c.order() == null) { legal.fail("One of the orders is null"); return false; }
            Order o = c.order();
            Venue v = venues.get(c.venue());
            if (!legal.expect(v != null, "There is no exchange called " + c.venue())) return false;
            if (!legal.expect(o.side() == Side.BUY && "ACME".equals(o.stock()), "The client wants to buy ACME, but this order is " + o.side() + " " + o.stock())) return false;
            if (!legal.expect(o.shares() > 0, "An order for " + o.shares() + " shares")) return false;
            if (!legal.expect(o.price() <= client.limit(), "An order at " + Day.money(o.price()) + " is over the client's limit of " + Day.money(client.limit()))) return false;
            if (!legal.expect(usedIds.add(o.id()), "Order id " + o.id() + " was used before")) return false;
            if (v.down && views != null) views.fail("It sent an order to " + v.name + ", which is down");
            asked += o.shares();
        }
        return amount.expect(bought + asked <= TARGET, String.format("It has %,d and asked for %,d more, but the client wants %,d", bought, asked, TARGET));
    }

    private void table(Day day) {
        List<List<String>> rows = new ArrayList<>();
        for (Venue v : venues.values()) rows.add(List.of(v.name, v.down ? "down" : v.asks.isEmpty() ? "sold out" : Day.money(v.asks.firstKey()),
            v.asks.isEmpty() ? "" : String.format("%,d", v.asks.firstEntry().getValue()), v.fee / 10.0 + "¢"));
        day.table("What the exchanges have left", List.of("Exchange", "Best", "Shares", "Fee"), rows);
    }
}
