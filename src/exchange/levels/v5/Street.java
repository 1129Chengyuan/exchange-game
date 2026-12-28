package exchange.levels.v5;

import desk.*;
import exchange.levels.v3.EasyModel;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.*;

/**
 * A VolatilityDesk with a small market around it, for its small tests. The player decides which orders to send, so there are
 * no fixed answers. The market trades what the player really ordered, keeps its own count, and knows which orders are allowed.
 *
 * Script makes two of these and calls both, first the one that says what's right. That one has no desk: it moves the
 * market, and answers from its own count. The other one passes the call to the player's desk. They share one Market.
 */
public final class Street {
    /** What the player returned, and the first promise it breaks, or null. It equals a Rule if it breaks none. */
    static final class Seen {
        final String text, problem;
        Seen(String text, String problem) { this.text = text; this.problem = problem; }
        @Override public boolean equals(Object o) { return o instanceof Rule && problem == null; }
        @Override public int hashCode() { return 0; }
        @Override public String toString() { return problem == null ? text : text + "\n" + problem; }
    }

    /** What the player has to return, in words, when there are several right answers. */
    record Rule(String text) { @Override public String toString() { return text; } }

    /** One accepted request, and what we have of each leg. */
    private static final class Wish {
        final OptionPackage p;
        final int[] has;
        boolean undone;
        int uneven;
        Wish(OptionPackage p) { this.p = p; has = new int[p.legs().size()]; }
        int ratio(int i) { return p.legs().get(i).ratio(); }
        int complete() { int m = Integer.MAX_VALUE; for (int i = 0; i < has.length; i++) m = Math.min(m, has[i] / ratio(i)); return m; }
        int begun() { int m = 0; for (int i = 0; i < has.length; i++) m = Math.max(m, (has[i] + ratio(i) - 1) / ratio(i)); return m; }
        int find(Contract c) { for (int i = 0; i < has.length; i++) if (p.legs().get(i).contract().equals(c)) return i; return -1; }
        boolean over() { return begun() == complete() && (undone || complete() == p.count()); }
    }

    private static final class Hedge { final Order o; int left; boolean answered; Hedge(Order o) { this.o = o; left = o.shares(); } int sign() { return o.side() == Side.BUY ? 1 : -1; } }

    static final class Market {
        final DeskRules rules;
        final boolean rough, crashes;
        final Model model = new EasyModel();
        final List<DeskEvent> log = new ArrayList<>();
        final Map<Contract, OptionQuote> quotes = new LinkedHashMap<>(), full = new LinkedHashMap<>();
        final Map<Contract, Double> vol = new HashMap<>();
        final Map<Contract, Integer> own = new HashMap<>(), promised = new HashMap<>();
        final List<Wish> wishes = new ArrayList<>();
        final Map<Long, OptionOrder> open = new TreeMap<>();
        final Map<Long, Hedge> hedges = new LinkedHashMap<>();
        final Set<Long> ids = new HashSet<>(), hedgeIds = new HashSet<>();
        int bid, ask, shares, fills;
        long cash;
        boolean stopped;

        /** level is 1 to 3, for v5-1 to v5-3. */
        Market(int level, DeskRules rules) { this.rules = rules; rough = level > 1; crashes = level > 2; }

        int mid() { return (bid + ask) / 2; }
        static int middle(OptionQuote q) { return (q.bid() + q.ask()) / 2; }
        void quote(OptionQuote q) {
            quotes.put(q.contract(), q);
            if (q.bid() == 0 || q.ask() == 0) return;
            full.put(q.contract(), q);
            vol.put(q.contract(), model.volatility(q.contract(), mid(), middle(q)));
        }
        int price(Contract c, Side s) { OptionQuote q = quotes.get(c); return q == null ? 0 : s == Side.BUY ? q.ask() : q.bid(); }

        long worst(Map<Contract, Integer> book) {
            return rules.scenarios().stream().mapToLong(s -> book.entrySet().stream().filter(e -> e.getValue() != 0).mapToLong(e -> {
                double v = vol.get(e.getKey());
                return 100L * e.getValue() * (model.price(e.getKey(), (int) Math.round(mid() * (1 + s.sharesPercent() / 100)), Math.max(1, v + s.volatilityPoints())) - model.price(e.getKey(), mid(), v));
            }).sum()).min().orElse(0);
        }

        boolean request(OptionPackage p) {
            if (stopped || p.legs().stream().anyMatch(l -> !vol.containsKey(l.contract()))) return false;
            Map<Contract, Integer> then = new HashMap<>(promised);
            for (Leg l : p.legs()) then.merge(l.contract(), (l.side() == Side.BUY ? 1 : -1) * l.ratio() * p.count(), Integer::sum);
            long after = worst(then);
            if (after < -rules.maxLoss() && after <= worst(promised)) return false;
            promised.putAll(then);
            wishes.add(new Wish(p));
            return true;
        }

        /** What one package costs now, or null if a leg can't trade. */
        Integer cost(OptionPackage p) {
            int sum = 0;
            for (Leg l : p.legs()) { int x = price(l.contract(), l.side()); if (x == 0) return null; sum += (l.side() == Side.BUY ? x : -x) * l.ratio(); }
            return sum;
        }

        /** The first promise that these new orders break, or null. */
        String problem(List<OptionOrder> orders) {
            Set<Contract> busy = new HashSet<>();
            open.values().forEach(o -> busy.add(o.contract()));
            for (OptionOrder o : orders) {
                if (o == null) return "One of them is null";
                String name = "Order " + o.id();
                Wish w = wishes.stream().filter(x -> x.find(o.contract()) >= 0).findFirst().orElse(null);
                if (w == null) return name + " is for a contract that no request needs";
                int i = w.find(o.contract()), r = w.ratio(i);
                if (!ids.add(o.id())) return "The id " + o.id() + " was used before";
                if (!busy.add(o.contract())) return "There's already an order for " + o.contract() + " that isn't over";
                if (o.contracts() < 1 || o.price() < 1) return name + " needs a price and contracts above 0";
                if (o.side() != w.p.legs().get(i).side()) {
                    if (!rough) return name + " is on the wrong side";
                    if (o.contracts() > w.has[i]) return name + " gives back more than the " + w.has[i] + " we have";
                    w.undone = true;
                    continue;
                }
                if (w.has[i] + o.contracts() > w.p.count() * r) return name + " is for more than the request needs";
                int before = w.begun();
                w.has[i] += o.contracts();
                int begun = w.begun(), loose = begun - w.complete();
                w.has[i] -= o.contracts();
                if (loose > Math.max(rules.maxLoose(), before - w.complete())) return "If only order " + o.id() + " trades, " + loose + " packages are begun but not complete";
                if (begun == before) continue;
                Integer cost = cost(w.p);
                if (stopped) return name + " begins new packages after stop()";
                if (cost == null || cost > w.p.limit()) return name + " begins new packages, but one " + (cost == null ? "can't be traded in full now" : "costs " + cost + " now, and the limit is " + w.p.limit());
            }
            return null;
        }

        /** Can every missing leg be traded now, or every extra one be given back? */
        boolean way(Wish w, boolean finish) {
            for (int i = 0; i < w.has.length; i++) {
                Leg l = w.p.legs().get(i);
                if ((finish ? w.has[i] < w.begun() * l.ratio() : w.has[i] > w.complete() * l.ratio()) && price(l.contract(), finish ? l.side() : l.side().other()) == 0) return false;
            }
            return true;
        }

        double delta() { return own.entrySet().stream().mapToDouble(e -> e.getValue() * model.greeks(e.getKey(), mid(), vol.getOrDefault(e.getKey(), 0.0)).delta()).sum() + shares + hedges.values().stream().mapToInt(h -> h.sign() * h.left).sum(); }

        String problem(Order o) {
            double d = delta();
            if (o == null) return Math.abs(d) <= rules.band() ? null : "Our delta is " + EasyModel.plain(d) + ", so a hedge is needed";
            if (Math.abs(d) <= rules.band()) return "Our delta is " + EasyModel.plain(d) + ", which is inside the band";
            if (o.side() == null || !rules.stock().equals(o.stock()) || o.shares() < 1 || o.shares() % rules.lot() != 0 || o.shares() > rules.maxShares()) return "It has to be for " + rules.stock() + ", and for a multiple of " + rules.lot() + " shares, up to " + rules.maxShares();
            if (hedgeIds.contains(o.id())) return "The id " + o.id() + " was used before";
            if (o.price() != (o.side() == Side.BUY ? ask : bid)) return "The price has to be " + (o.side() == Side.BUY ? ask : bid);
            double after = d + (o.side() == Side.BUY ? 1 : -1) * o.shares();
            return Math.abs(after) <= rules.band() || o.shares() == rules.maxShares() && Math.abs(after) < Math.abs(d) ? null : "Our delta would be " + EasyModel.plain(after);
        }

        long profit() {
            long sum = cash + (long) shares * mid();
            for (var e : own.entrySet()) if (e.getValue() != 0) sum += 100L * e.getValue() * middle(full.get(e.getKey()));
            return sum;
        }

        List<Delivery> expire(int day, int close) {
            List<Delivery> out = new ArrayList<>();
            for (Contract c : own.keySet().stream().sorted(Comparator.comparingInt(Contract::expiry).thenComparingInt(Contract::strike).thenComparing(Contract::right)).toList()) {
                int n = own.get(c), count = 100 * Math.abs(n);
                if (n == 0 || c.expiry() > day) continue;
                own.put(c, 0);
                if (c.right() == Right.CALL ? close <= c.strike() : close >= c.strike()) continue;
                boolean buy = (c.right() == Right.CALL) == (n > 0);
                shares += buy ? count : -count;
                cash += (buy ? -1L : 1L) * count * c.strike();
                out.add(new Delivery(c.stock(), buy ? Side.BUY : Side.SELL, c.strike(), count));
            }
            promised.keySet().removeIf(c -> c.expiry() <= day);
            quotes.keySet().removeIf(c -> c.expiry() <= day);
            full.keySet().removeIf(c -> c.expiry() <= day);
            wishes.removeIf(w -> w.p.legs().stream().allMatch(l -> l.contract().expiry() <= day));
            return out;
        }
    }

    private final Market m;
    private Object desk; // null in the one that knows what's right

    Street(Market m, boolean player) { this.m = m; if (player) create(); }

    private void create() {
        try {
            Class<?> c = Class.forName("VolatilityDesk");
            if (!m.crashes) { var k = c.getDeclaredConstructor(DeskRules.class, Model.class); k.setAccessible(true); desk = k.newInstance(m.rules, m.model); return; }
            Method start = c.getDeclaredMethod("start", DeskRules.class, Model.class, DeskLog.class);
            start.setAccessible(true);
            desk = Objects.requireNonNull(start.invoke(null, m.rules, m.model, new DeskLog() {
                public void add(DeskEvent e) { m.log.add(Objects.requireNonNull(e)); }
                public List<DeskEvent> all() { return List.copyOf(m.log); }
            }), "start returned null");
        } catch (InvocationTargetException e) { throw Street.<RuntimeException>as(e.getCause()); } catch (ReflectiveOperationException e) { throw Street.<RuntimeException>as(e); }
    }

    /** Calls the player's method. What it throws comes out as it was. */
    private Object desk(String name, Object... args) {
        try {
            for (Method x : desk.getClass().getDeclaredMethods()) if (x.getName().equals(name) && x.getParameterCount() == args.length && !x.isBridge()) { x.setAccessible(true); return x.invoke(desk, args); }
            throw new NoSuchMethodException("VolatilityDesk needs a method " + name + " taking " + args.length + " value(s)");
        } catch (InvocationTargetException e) { throw Street.<RuntimeException>as(e.getCause()); } catch (ReflectiveOperationException e) { throw Street.<RuntimeException>as(e); }
    }

    @SuppressWarnings("unchecked") private static <E extends Throwable> E as(Throwable t) throws E { throw (E) t; }

    // ---------------------------------------------------------------- the calls in the tests, named like the player's methods

    void onShares(int bid, int ask) { if (desk == null) { m.bid = bid; m.ask = ask; } else desk("onShares", bid, ask); }
    void onQuote(OptionQuote q) { if (desk == null) m.quote(q); else desk("onQuote", q); }

    /** After a crash: the last full quotes, and then the newest ones. */
    void onQuote() { if (desk == null) return; desk("onShares", m.bid, m.ask); for (OptionQuote q : List.copyOf(m.full.values())) desk("onQuote", q); again(); }
    private void again() { for (OptionQuote q : List.copyOf(m.quotes.values())) desk("onQuote", q); }

    /** Everyone who trades the legs that a request still misses goes away. Which legs that is depends on the player. */
    void onQuote(String missing) {
        if (desk == null) return;
        for (Wish w : m.wishes) for (int i = 0; i < w.has.length; i++) if (w.has[i] < w.begun() * w.ratio(i)) {
            Leg l = w.p.legs().get(i);
            OptionQuote q = m.quotes.get(l.contract());
            q = l.side() == Side.BUY ? new OptionQuote(q.contract(), q.bid(), q.bidSize(), 0, 0) : new OptionQuote(q.contract(), 0, 0, q.ask(), q.askSize());
            m.quote(q);
            desk("onQuote", q);
        }
    }

    Verdict request(OptionPackage p) { return desk == null ? m.request(p) ? Verdict.OK : Verdict.no("Too much") : (Verdict) desk("request", p); }

    /** One call of options(). */
    Object options() {
        if (desk != null) { List<OptionOrder> out = new ArrayList<>(); String problem = send(out); return new Seen(show(out), problem); }
        return new Rule(m.wishes.stream().allMatch(w -> w.begun() == w.complete() && (m.stopped || w.complete() == w.p.count() || m.cost(w.p) == null || m.cost(w.p) > w.p.limit())) ? "[]" : "Orders that keep the rules of options()");
    }

    private String send(List<OptionOrder> out) {
        for (Wish w : m.wishes) {
            boolean waits = m.open.values().stream().anyMatch(o -> w.find(o.contract()) >= 0);
            if (w.begun() == w.complete()) w.uneven = 0; else if (!waits && (m.way(w, true) || m.way(w, false))) w.uneven++;
        }
        List<?> got = (List<?>) desk("options");
        if (got == null) return "options() returned null";
        for (Object o : got) out.add((OptionOrder) o);
        String problem = m.problem(out);
        if (problem != null) return problem;
        for (OptionOrder o : out) m.open.put(o.id(), o);
        return m.rough && m.wishes.stream().anyMatch(w -> w.uneven >= 14) ? "The legs have been uneven for 14 moments" : null;
    }

    private static String show(List<OptionOrder> l) {
        StringBuilder out = new StringBuilder("[");
        for (int i = 0; i < Math.min(l.size(), 8); i++) out.append(i > 0 ? ",\n " : "").append(l.get(i));
        return out.append(l.size() > 8 ? ",\n … and " + (l.size() - 8) + " more]" : "]").toString();
    }

    /** Whole moments, one after the other, in which every order trades in full, until no request is left to work on. */
    Object options(int moments) {
        if (desk == null) return new Rule(m.stopped ? "Orders that make all legs even" : m.wishes.stream().map(w -> w.p.count() + " complete").reduce((a, b) -> a + ", and " + b).orElse("[]") + ", never too many loose");
        List<OptionOrder> all = new ArrayList<>();
        for (int k = 0; k < moments && !over(); k++) {
            if (k > 0) { hedgeQuietly(); desk("onShares", m.bid, m.ask); again(); }
            List<OptionOrder> now = new ArrayList<>();
            String problem = send(now);
            all.addAll(now);
            if (problem != null) return new Seen(show(all), problem);
            answer("all");
        }
        return new Seen(show(all), over() ? null : "After " + moments + " moments, " + String.join(", ", m.wishes.stream().filter(w -> !w.over()).map(w -> w.complete() + " of " + w.p.count() + " are complete" + (w.begun() > w.complete() ? " and " + (w.begun() - w.complete()) + " more begun" : "")).toList()));
    }

    private boolean over() { return m.wishes.stream().allMatch(w -> w.over() || m.stopped && w.begun() == w.complete()); }

    /** In between, hedge() gets its turn as on the real day. If it goes wrong, that's for its own tests to say. */
    private void hedgeQuietly() {
        Order o;
        try { o = (Order) desk("hedge"); } catch (RuntimeException e) { return; }
        if (m.problem(o) != null || o == null) return;
        m.hedgeIds.add(o.id());
        m.hedges.put(o.id(), new Hedge(o));
        onHedge("all");
    }

    /** How the exchange answers every open order: all, one (contract), none, refused, first (only the first trades), or begun (one contract, and not over). */
    void onOption(String how) { if (desk != null) answer(how); }

    private void answer(String how) {
        boolean first = true;
        for (OptionOrder o : List.copyOf(m.open.values())) {
            int p = m.price(o.contract(), o.side()), n = p == 0 || (o.side() == Side.BUY ? o.price() < p : o.price() > p) ? 0 : switch (how) { case "all" -> o.contracts(); case "one", "begun" -> 1; case "first" -> first ? o.contracts() : 0; default -> 0; };
            first = false;
            if (how.equals("refused")) { m.open.remove(o.id()); desk("onOption", new OptionReport.Refused(o.id(), "Too busy")); continue; }
            if (n > 0) {
                Wish w = m.wishes.stream().filter(x -> x.find(o.contract()) >= 0).findFirst().orElseThrow();
                int i = w.find(o.contract()), change = o.side() == Side.BUY ? n : -n;
                w.has[i] += o.side() == w.p.legs().get(i).side() ? n : -n;
                m.own.merge(o.contract(), change, Integer::sum);
                m.cash -= 100L * change * p;
                desk("onOption", new OptionReport.Fill(o.id(), p, n));
            }
            if (how.equals("begun") && n < o.contracts()) { m.open.put(o.id(), new OptionOrder(o.id(), o.contract(), o.side(), o.price(), o.contracts() - n)); continue; }
            if (how.equals("begun")) continue;
            m.open.remove(o.id());
            desk("onOption", new OptionReport.Done(o.id()));
        }
    }

    Object hedge() {
        if (desk == null) { double d = m.delta(); return new Rule(Math.abs(d) <= m.rules.band() ? "null" : (d > 0 ? "SELL" : "BUY") + " shares, so that our delta of " + EasyModel.plain(d) + " ends inside the band"); }
        Order o = (Order) desk("hedge");
        String problem = m.problem(o);
        if (problem == null && o != null) { m.hedgeIds.add(o.id()); m.hedges.put(o.id(), new Hedge(o)); }
        return new Seen("" + o, problem);
    }

    /** What we hear about every hedge that isn't answered: all (it trades), twice (and the fill is repeated), cancelled, late (100 trade, but we hear of the cancel first). */
    void onHedge(String how) {
        if (desk == null) return;
        for (Hedge h : List.copyOf(m.hedges.values())) {
            if (h.answered) continue;
            h.answered = true;
            desk("onHedge", new Report.Accepted(h.o.id()));
            if (how.equals("cancelled") || how.equals("late")) { h.left = 0; desk("onHedge", new Report.Cancelled(h.o.id())); }
            if (how.equals("cancelled")) continue;
            int n = how.equals("late") ? 100 : h.o.shares();
            Report fill = new Report.Fill(h.o.id(), ++m.fills, h.o.price(), n);
            h.left = Math.max(0, h.left - n);
            m.shares += h.sign() * n;
            m.cash -= (long) h.sign() * n * h.o.price();
            desk("onHedge", fill);
            if (how.equals("twice")) desk("onHedge", fill);
        }
    }

    int position(Contract c) { return desk == null ? m.own.getOrDefault(c, 0) : (int) desk("position", c); }
    int shares() { return desk == null ? m.shares : (int) desk("shares"); }
    long profit() { return desk == null ? m.profit() : (long) desk("profit"); }
    void stop() { if (desk == null) m.stopped = true; else desk("stop"); }
    Object expire(int day, int close) { return desk == null ? m.expire(day, close) : desk("expire", day, close); }

    /** The program dies. A new one gets the same log. */
    void start() { if (desk != null) create(); }
    Object unanswered() { return desk == null ? List.copyOf(m.open.keySet()) : desk("unanswered"); }
}
