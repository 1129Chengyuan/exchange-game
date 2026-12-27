package exchange.levels.v5;

import static exchange.levels.v2.Parts.*;

import desk.*;
import exchange.core.Day;
import exchange.core.Day.Tone;
import exchange.levels.v1.Pricing;
import exchange.levels.v2.Parts;
import java.util.*;

/**
 * A day at the desk. The player decides how to trade. The game only keeps its own count of what happened,
 * and checks facts that must hold whatever the design.
 */
final class DeskDay {
    interface Calm {
        void onShares(int bid, int ask);
        void onQuote(OptionQuote quote);
        Verdict request(OptionPackage wanted);
        List<OptionOrder> options();
        void onOption(OptionReport report);
        Order hedge();
        void onHedge(Report report);
        int position(Contract contract);
        int shares();
        long profit();
    }

    interface Rough extends Calm {
        void stop();
        List<Delivery> expire(int day, int close);
    }

    interface Reborn extends Rough { List<Long> unanswered(); }

    static final List<Scenario> SCENARIOS = List.of(new Scenario("Crash", -20, 20), new Scenario("Drop", -8, 6), new Scenario("Sleepy", 0, -6), new Scenario("Jump", 8, 2), new Scenario("Boom", 20, 10));
    static final DeskRules RULES = new DeskRules("ACME", 5, 300, 100, 2000, SCENARIOS, 3_000_000);

    /** One accepted request: how many of each leg we have, by the game's count. */
    private static final class Request {
        final OptionPackage p;
        final int[] has;
        int uneven;
        boolean undone;
        Request(OptionPackage p) { this.p = p; has = new int[p.legs().size()]; }
        int ratio(int i) { return p.legs().get(i).ratio(); }
        int complete() { int m = Integer.MAX_VALUE; for (int i = 0; i < has.length; i++) m = Math.min(m, has[i] / ratio(i)); return m; }
        int begun() { int m = 0; for (int i = 0; i < has.length; i++) m = Math.max(m, (has[i] + ratio(i) - 1) / ratio(i)); return m; }
        int find(Contract c) { for (int i = 0; i < has.length; i++) if (p.legs().get(i).contract().equals(c)) return i; return -1; }
    }

    private static final class Hedge { final int sign; int left; Hedge(int sign, int left) { this.sign = sign; this.left = left; } }

    static final class Log implements DeskLog {
        final List<DeskEvent> all = new ArrayList<>();
        public void add(DeskEvent e) { all.add(Objects.requireNonNull(e)); }
        public List<DeskEvent> all() { return List.copyOf(all); }
    }

    final Day day;
    final boolean rough, crashes;
    final Random r;
    final Pricing model = new Pricing(1);
    final Floor floor;
    final List<Contract> all = new ArrayList<>();
    final Day.Goal ask, legs, hedge, count, end;
    final Log log = new Log();
    Calm you;

    final List<Request> requests = new ArrayList<>();
    final Map<Contract, Integer> own = new LinkedHashMap<>();
    final Map<Contract, Integer> promised = new HashMap<>(); // as if every accepted request were complete
    final Map<Contract, Double> vol = new HashMap<>();
    final Map<Contract, OptionQuote> lastGood = new LinkedHashMap<>();
    final Set<Long> optionIds = new HashSet<>(), hedgeIds = new HashSet<>(), fills = new HashSet<>();
    final Map<Long, OptionOrder> open = new LinkedHashMap<>();
    final Map<Long, Hedge> hedges = new LinkedHashMap<>();
    final Map<Long, List<Report>> late = new LinkedHashMap<>();
    int shares, bid, ask1, lastFill;
    long cash;
    boolean stopped;
    /** A leg that nobody will trade with us until the storm is over, on the side we need. */
    private Leg gone;

    private DeskDay(Day day, boolean rough, boolean crashes) {
        this.day = day; this.rough = rough; this.crashes = crashes; r = day.random;
        for (int e : new int[] {9, 30, 58}) for (int k = 9000; k <= 11000; k += 500) { all.add(call(e, k)); all.add(put(e, k)); }
        floor = new Floor(r, all);
        ask = day.goal("Says yes and no to the right requests");
        legs = day.goal("Never holds too many loose legs");
        hedge = day.goal("Stays close to neutral");
        count = day.goal("Knows its positions and profit");
        end = day.goal(rough ? "Leaves nothing half done" : "Completes every request");
    }

    static void play(Day day, boolean rough, boolean crashes) { new DeskDay(day, rough, crashes).run(); }

    private int mid() { return (bid + ask1) / 2; }

    private void start() {
        if (crashes) {
            Object o = day.callStatic("VolatilityDesk", "start", new Class<?>[] {DeskRules.class, Model.class, DeskLog.class}, RULES, model, log);
            day.show("VolatilityDesk", o);
            if (o == null) { count.fail("start returned null"); return; }
            you = day.call(Reborn.class, o);
        } else {
            Object desk = day.create("VolatilityDesk", RULES, model);
            you = rough ? day.call(Rough.class, desk) : day.call(Calm.class, desk);
        }
    }

    // ---------------------------------------------------------------- the market

    private void market(int moment) {
        boolean storm = rough && moment >= 16 && moment < 32;
        if (rough && moment == 16) { floor.spot -= 700; floor.vol = 42; floor.empty = 12; }
        if (rough && moment == 32) { floor.empty = 0; floor.vol = 25; floor.spot = 10000; }
        floor.refuse = storm ? 15 : 0;
        if (moment >= 32) floor.spot = 10000; // calm at last: every price is back where the requests were made
        floor.tick(moment < 32 ? storm ? 120 : 45 : 0);
        if (gone != null && moment < 32) {
            OptionQuote q = floor.quote(gone.contract());
            boolean buy = gone.side() == Side.BUY;
            floor.now.put(gone.contract(), new OptionQuote(q.contract(), buy ? q.bid() : 0, q.bidSize(), buy ? 0 : q.ask(), q.askSize()));
        }
        day.event(rough && moment == 16 ? "Bad news. ACME falls and volatility jumps" : "Moment " + moment + ": ACME costs " + Day.money(floor.spot));
        day.led(storm ? Tone.BAD : Tone.PLAIN, "ACME", Day.money(floor.spot));
        send();
    }

    private void send() {
        bid = floor.spot - 3;
        ask1 = floor.spot + 3;
        you.onShares(bid, ask1);
        for (Contract c : all) quote(floor.quote(c));
    }

    private void quote(OptionQuote q) {
        if (q.bid() > 0 && q.ask() > 0) { lastGood.put(q.contract(), q); vol.put(q.contract(), model.volatility(q.contract(), mid(), (q.bid() + q.ask()) / 2)); }
        you.onQuote(q);
    }

    // ---------------------------------------------------------------- requests

    private long worst(Map<Contract, Integer> book) {
        long worst = Long.MAX_VALUE;
        for (Scenario s : SCENARIOS) {
            long sum = 0;
            for (var e : book.entrySet()) {
                if (e.getValue() == 0) continue;
                Contract c = e.getKey();
                double v = vol.get(c);
                sum += 100L * e.getValue() * (model.price(c, (int) Math.round(mid() * (1 + s.sharesPercent() / 100)), Math.max(1, v + s.volatilityPoints())) - model.price(c, mid(), v));
            }
            worst = Math.min(worst, sum);
        }
        return worst;
    }

    private boolean request(List<Leg> l, int n) {
        int limit = 2;
        for (Leg x : l) { int p = Math.max(5, new Pricing(1).price(x.contract(), 10000, 25)); limit += x.ratio() * (x.side() == Side.BUY ? p + 5 : -p + 5); }
        OptionPackage p = new OptionPackage(l, n, limit);
        day.event("The boss wants " + n + " of " + String.join(", ", l.stream().map(Parts::name).toList()));
        day.line(Tone.PLAIN, "For at most " + Day.money(limit) + " each");
        Map<Contract, Integer> then = new HashMap<>(promised);
        for (Leg x : l) then.merge(x.contract(), (x.side() == Side.BUY ? 1 : -1) * x.ratio() * n, Integer::sum);
        long now = worst(promised.isEmpty() ? Map.of() : promised), after = worst(then);
        if (promised.values().stream().allMatch(x -> x == 0)) now = 0;
        boolean yes = !stopped && (after >= -RULES.maxLoss() || after > now), close = Math.abs(after + RULES.maxLoss()) < RULES.maxLoss() / 50;
        Verdict v = you.request(p);
        day.line(Tone.PLAIN, (stopped ? "The red button was pressed. " : "") + "The worst case would be " + Day.money(after) + ", and " + Day.money(-RULES.maxLoss()) + " is allowed");
        day.line(Tone.FACT, v == null ? "You returned null" : v.allowed() ? "You said yes" : "You said no: " + v.reason());
        if (!ask.expect(v != null && (v.allowed() == yes || close && !stopped), "request should " + (yes ? "allow" : "refuse") + " this")) return false;
        if (v.allowed()) { requests.add(new Request(p)); promised.clear(); promised.putAll(then); }
        return true;
    }

    /** Fine alone, but too much with what we already promised. */
    private boolean tooMuchTogether() {
        Contract c = put(58, 10000);
        for (int n = 1; n < 2000; n++) {
            Map<Contract, Integer> then = new HashMap<>(promised);
            then.merge(c, -n, Integer::sum);
            if (worst(then) < -RULES.maxLoss() * 1.05) return request(List.of(sell(c, 1)), n);
        }
        return true;
    }

    // ---------------------------------------------------------------- options

    private Request owner(Contract c) { return requests.stream().filter(q -> q.find(c) >= 0).findFirst().orElse(null); }

    private boolean options() {
        for (Request q : requests) {
            boolean waiting = open.values().stream().anyMatch(o -> q.find(o.contract()) >= 0);
            if (q.begun() == q.complete()) q.uneven = 0; else if (!waiting && (possible(q, true) || possible(q, false))) q.uneven++;
        }
        List<OptionOrder> out = you.options();
        if (!legs.expect(out != null && !out.contains(null), "options() returned null")) return false;
        day.line(Tone.FACT, out.isEmpty() ? "You sent no option orders" : "You sent " + String.join(", ", out.stream().map(Parts::name).toList()));
        Set<Contract> busy = new HashSet<>();
        open.values().forEach(o -> busy.add(o.contract()));
        for (OptionOrder o : out) {
            Request q = owner(o.contract());
            if (!legs.expect(optionIds.add(o.id()), "Order id " + o.id() + " was used before")) return false;
            if (!legs.expect(q != null && o.contracts() > 0 && o.price() > 0, "Nobody asked for " + name(o))) return false;
            if (!legs.expect(busy.add(o.contract()), "There's already an order for " + name(o.contract()) + " that isn't over")) return false;
            int i = q.find(o.contract());
            Leg l = q.p.legs().get(i);
            if (o.side() != l.side()) {
                if (!legs.expect(rough, "Leg " + name(l) + " got an order for the other side")) return false;
                if (!legs.expect(o.contracts() <= q.has[i], "You can't give back " + o.contracts() + " of " + name(o.contract()) + ", because you have " + q.has[i])) return false;
                q.undone = true;
                continue;
            }
            if (!legs.expect(q.has[i] + o.contracts() <= q.p.count() * l.ratio(), name(o) + " would make " + (q.has[i] + o.contracts()) + ", but the request only needs " + q.p.count() * l.ratio())) return false;
            boolean starts = (q.has[i] + o.contracts() + l.ratio() - 1) / l.ratio() > q.begun();
            Integer c = cost(floor, q.p.legs());
            if (starts && !legs.expect(c != null && c <= q.p.limit(), "One package costs " + (c == null ? "more than anyone can say" : Day.money(c)) + ", and the limit is " + Day.money(q.p.limit()) + ", so don't start new ones")) return false;
            if (starts && !legs.expect(!stopped, "The red button was pressed, so don't start new packages")) return false;
            int could = (q.has[i] + o.contracts() + l.ratio() - 1) / l.ratio() - q.complete();
            if (!legs.expect(could <= RULES.maxLoose(), "If only " + name(o) + " trades, " + could + " packages are begun but not complete. The most is " + RULES.maxLoose())) return false;
        }
        for (OptionOrder o : out) open.put(o.id(), o);
        for (Request q : requests) if (rough && !legs.expect(q.uneven < 14, "The legs of " + legs(q.p.legs()) + " have been uneven for 14 moments in which you could finish or undo them")) return false;
        return true;
    }

    /** Could all missing legs be bought now, or all extra ones be given back? */
    private boolean possible(Request q, boolean finish) {
        for (int i = 0; i < q.has.length; i++) {
            Leg l = q.p.legs().get(i);
            OptionQuote x = floor.quote(l.contract());
            boolean need = finish ? q.has[i] < q.begun() * l.ratio() : q.has[i] > q.complete() * l.ratio();
            if (need && ((l.side() == Side.BUY) == finish ? x.ask() : x.bid()) == 0) return false;
        }
        return true;
    }

    private void answers() {
        for (OptionOrder o : List.copyOf(open.values())) {
            for (OptionReport x : floor.send(o)) {
                switch (x) {
                    case OptionReport.Fill f -> {
                        int n = o.side() == Side.BUY ? f.contracts() : -f.contracts();
                        Request q = owner(o.contract());
                        int i = q.find(o.contract());
                        q.has[i] += o.side() == q.p.legs().get(i).side() ? f.contracts() : -f.contracts();
                        own.merge(o.contract(), n, Integer::sum);
                        cash -= 100L * n * f.price();
                        day.line(Tone.DEAL, "Order " + o.id() + " traded " + f.contracts() + " at " + Day.money(f.price()));
                    }
                    case OptionReport.Done d -> open.remove(d.orderId());
                    case OptionReport.Refused n -> { open.remove(n.orderId()); day.line(Tone.BAD, "Order " + n.orderId() + " was refused"); }
                }
                you.onOption(x);
            }
        }
    }

    // ---------------------------------------------------------------- hedging

    private int onTheWay() { return hedges.values().stream().mapToInt(h -> h.sign * h.left).sum(); }
    private double optionDelta() { double d = 0; for (var e : own.entrySet()) if (e.getValue() != 0) d += e.getValue() * model.greeks(e.getKey(), mid(), vol.get(e.getKey())).delta(); return d; }

    private boolean hedge() {
        double before = optionDelta() + shares + onTheWay();
        Order o = you.hedge();
        day.line(Tone.FACT, "Our delta is " + Math.round(before) + " with hedges on their way. You " + (o == null ? "sent no hedge" : "sent " + o.side() + " " + o.shares() + " shares"));
        if (o == null) return hedge.expect(Math.abs(before) <= RULES.band() + 1, "Our delta is " + Math.round(before) + ", so a hedge is needed");
        if (!hedge.expect(o.side() != null && o.shares() > 0 && o.shares() <= RULES.maxShares() && o.shares() % RULES.lot() == 0 && RULES.stock().equals(o.stock()), "A hedge must be for ACME, and for a multiple of " + RULES.lot() + " shares, up to " + RULES.maxShares())) return false;
        if (!hedge.expect(hedgeIds.add(o.id()), "Hedge id " + o.id() + " was used before")) return false;
        if (!hedge.expect(Math.abs(before) > RULES.band() - 1, "Our delta is " + Math.round(before) + ", which is inside the band, so no hedge is needed")) return false;
        if (!hedge.expect(o.price() == (o.side() == Side.BUY ? ask1 : bid), "A " + o.side() + " costs " + Day.money(o.side() == Side.BUY ? ask1 : bid) + " now, not " + Day.money(o.price()))) return false;
        int sign = o.side() == Side.BUY ? 1 : -1;
        double after = before + sign * o.shares();
        if (!hedge.expect(Math.abs(after) <= RULES.band() + 1 || o.shares() == RULES.maxShares() && Math.abs(after) < Math.abs(before), "After this hedge, our delta would be " + Math.round(after))) return false;
        hedges.put(o.id(), new Hedge(sign, o.shares()));
        List<Report> l = new ArrayList<>(List.of(new Report.Accepted(o.id())));
        if (!rough || r.nextInt(3) > 0) l.add(new Report.Fill(o.id(), ++lastFill, o.price(), o.shares()));
        else {
            int n = r.nextInt(o.shares() + 1);
            if (n > 0) l.add(new Report.Fill(o.id(), ++lastFill, o.price(), n));
            if (n < o.shares()) l.add(r.nextInt(l.size()) + 1, new Report.Cancelled(o.id()));
            if (n > 0 && r.nextBoolean()) l.add(l.stream().filter(x -> x instanceof Report.Fill).findFirst().orElseThrow());
        }
        late.put(o.id(), l);
        return true;
    }

    private void hedgeAnswers(boolean everything) {
        for (long id : List.copyOf(late.keySet())) {
            List<Report> l = late.get(id);
            for (int n = everything || !rough ? l.size() : r.nextInt(l.size() + 1); n > 0; n--) {
                Report x = l.removeFirst();
                Hedge h = hedges.get(id);
                if (x instanceof Report.Fill f && fills.add(f.fillId())) {
                    shares += h.sign * f.shares();
                    h.left = Math.max(0, h.left - f.shares());
                    cash -= (long) h.sign * f.shares() * f.price();
                    day.line(Tone.DEAL, "Hedge " + id + " traded " + f.shares() + " shares");
                } else if (x instanceof Report.Cancelled) { h.left = 0; day.line(Tone.DIM, "The rest of hedge " + id + " is cancelled"); }
                you.onHedge(x);
            }
            if (l.isEmpty()) late.remove(id);
        }
    }

    // ---------------------------------------------------------------- checks

    private boolean check() {
        long profit = cash + (long) shares * mid();
        for (var e : own.entrySet()) if (e.getValue() != 0) { OptionQuote q = lastGood.get(e.getKey()); profit += 100L * e.getValue() * ((q.bid() + q.ask()) / 2); }
        for (Contract c : own.keySet()) if (!count.expect(you.position(c) == own.get(c), "position(" + name(c) + ") should be " + own.get(c) + ", not " + you.position(c))) return false;
        if (!count.expect(you.shares() == shares, "shares() should be " + shares + ", not " + you.shares())) return false;
        long p = you.profit();
        day.point("Profit", profit);
        List<List<String>> rows = new ArrayList<>();
        for (Request q : requests) rows.add(List.of(String.join(", ", q.p.legs().stream().map(Parts::name).toList()), q.complete() + " of " + q.p.count(), "" + (q.begun() - q.complete())));
        if (!rows.isEmpty()) day.table("Requests", List.of("Package", "Complete", "Loose"), rows);
        double[][] grid = new double[1][SCENARIOS.size()];
        for (int i = 0; i < SCENARIOS.size(); i++) {
            Scenario s = SCENARIOS.get(i);
            for (var e : own.entrySet()) if (e.getValue() != 0) { double v = vol.get(e.getKey()); grid[0][i] += e.getValue() * (model.price(e.getKey(), (int) Math.round(mid() * (1 + s.sharesPercent() / 100)), Math.max(1, v + s.volatilityPoints())) - model.price(e.getKey(), mid(), v)); }
            grid[0][i] += shares * mid() / 100.0 * s.sharesPercent() / 100;
        }
        day.heat("What if", SCENARIOS.stream().map(Scenario::name).toList(), List.of("Dollars"), grid);
        return count.expect(p == profit, "profit() should be " + profit + ", not " + p);
    }

    private boolean crash() {
        day.event("Your program dies, and starts again");
        day.led(Tone.BAD, "PROGRAM", "DIED");
        start();
        if (you == null) return false;
        day.line(Tone.PLAIN, "The log has " + log.all.size() + " events");
        Set<Long> want = new TreeSet<>(open.keySet());
        List<Long> got = ((Reborn) you).unanswered();
        day.line(Tone.FACT, "You say these option orders aren't over: " + got);
        if (!count.expect(got != null && List.copyOf(want).equals(got), "unanswered() should be " + want)) return false;
        for (Contract c : own.keySet()) if (!count.expect(you.position(c) == own.get(c), "After the crash, position(" + name(c) + ") should still be " + own.get(c) + ", not " + you.position(c))) return false;
        if (!count.expect(you.shares() == shares, "After the crash, shares() should still be " + shares + ", not " + you.shares())) return false;
        you.onShares(bid, ask1);
        for (OptionQuote q : List.copyOf(lastGood.values())) quote(q);
        for (Contract c : all) quote(floor.quote(c));
        return true;
    }

    // ---------------------------------------------------------------- the day

    private void run() {
        day.chart("Profit", Day.Unit.MONEY, "Profit");
        day.event("The desk opens");
        start();
        if (you == null) return;
        List<List<Leg>> wishes = new ArrayList<>(List.of(
            List.of(buy(call(30, 10000), 1), sell(call(30, 10500), 1)),
            List.of(sell(put(30, 9500), 2), buy(put(30, 10000), 1)),
            List.of(sell(call(9, 10500), 1), sell(put(9, 9500), 1)),
            List.of(sell(call(58, 10500), 1), buy(call(58, 11000), 1), sell(put(58, 9500), 1), buy(put(58, 9000), 1)),
            List.of(buy(call(9, 9500), 1), sell(call(9, 10000), 2), buy(call(9, 11000), 1))));
        Collections.shuffle(wishes, r);
        Set<Integer> dies = crashes ? Set.of(5 + r.nextInt(6), 17 + r.nextInt(8), 30 + r.nextInt(8)) : Set.of();
        int[] when = {0, 2, 6, 10, 14};
        for (int m = 0; m < 58; m++) {
            market(m);
            for (int i = 0; i < when.length; i++) if (when[i] == m && !request(wishes.get(i), 8 + r.nextInt(12))) return;
            if (m == 3 && !request(List.of(sell(put(30, 9000), 1)), 400)) return; // far too big
            if (m == 15 && !tooMuchTogether()) return;
            if (m > when[4] && !rough && requests.stream().allMatch(q -> q.complete() == q.p.count())) { if (m > 20) break; }
            if (!options()) return;
            if (dies.contains(m) && !crash()) return;
            answers();
            if (!hedge()) return;
            if (dies.contains(m + 1) && r.nextBoolean() && !crash()) return;
            hedgeAnswers(false);
            if (!check()) return;
            if (rough && gone == null && m >= 5 && m < 14) for (Request q : requests) for (int i = 0; i < q.has.length && gone == null; i++) if (q.has[i] < q.begun() * q.ratio(i)) gone = q.p.legs().get(i);
            if (rough && m == 46) {
                day.event("Someone presses the red button");
                ((Rough) you).stop();
                stopped = true;
                if (!request(List.of(buy(call(58, 10000), 1)), 1)) return;
            }
        }
        day.event("The market closes");
        hedgeAnswers(true);
        if (!check()) return;
        for (Request q : requests) {
            if (!end.expect(q.begun() == q.complete(), "The legs of " + legs(q.p.legs()) + " aren't even: " + q.complete() + " packages are complete and " + q.begun() + " begun")) return;
            if (!q.undone && !end.expect(q.complete() == q.p.count(), "Only " + q.complete() + " of " + q.p.count() + " packages are complete: " + legs(q.p.legs()))) return;
        }
        day.led(Tone.DEAL, "DAY 1", "DONE");
        if (rough) expiry();
    }

    private void expiry() {
        int close = 9730;
        day.event("A week later: day 9 ends with ACME at " + Day.money(close));
        day.led(Tone.DEAL, "EXPIRY", Day.money(close));
        List<Delivery> want = new ArrayList<>();
        for (Contract c : own.keySet().stream().sorted(Comparator.comparingInt(Contract::expiry).thenComparingInt(Contract::strike).thenComparing(Contract::right)).toList()) {
            int n = own.get(c), worth = Math.max(0, c.right() == Right.CALL ? close - c.strike() : c.strike() - close);
            if (n == 0 || c.expiry() > 9) continue;
            own.put(c, 0);
            if (worth == 0) continue;
            boolean buy = (c.right() == Right.CALL) == (n > 0);
            int k = 100 * Math.abs(n);
            shares += buy ? k : -k;
            cash += (buy ? -1L : 1L) * k * c.strike();
            want.add(new Delivery("ACME", buy ? Side.BUY : Side.SELL, c.strike(), k));
        }
        List<Delivery> got = ((Rough) you).expire(9, close);
        day.line(Tone.FACT, "You returned " + (got == null ? "null" : got.size() + " deliveries"));
        if (!count.expect(want.equals(got), "expire should return " + want.stream().map(d -> d.side() + " " + d.shares() + " at " + d.price()).toList())) return;
        if (!count.expect(you.shares() == shares, "shares() should be " + shares + " after the deliveries, not " + you.shares())) return;
        model.day = 10;
        floor.spot = close;
        all.removeIf(c -> c.expiry() <= 9);
        for (int m = 0; m < 8; m++) {
            floor.now.clear();
            for (Contract c : all) { int p = Math.max(5, model.price(c, floor.spot, 25)); floor.now.put(c, new OptionQuote(c, p - 2, 9, p + 2, 9)); }
            day.event("Day 10, moment " + m + ": ACME costs " + Day.money(floor.spot));
            send();
            if (crashes && m == 2 && !crash()) return;
            if (!options()) return;
            answers();
            if (!hedge()) return;
            hedgeAnswers(false);
            if (!check()) return;
            floor.spot += r.nextInt(-60, 61);
        }
        day.event("The desk is safe");
        day.led(Tone.DEAL, "DESK", "SAFE");
        hedgeAnswers(true);
        check();
    }
}
