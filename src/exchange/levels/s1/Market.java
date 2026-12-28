package exchange.levels.s1;

import desk.Order;
import desk.PriceLevel;
import desk.Side;
import desk.Trade;
import exchange.core.Cases;
import exchange.core.Day;
import exchange.core.Day.Tone;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/** What set 1 shares: how to call the player's Exchange, a trusted copy to compare with, and a day of trading. */
final class Market {
    private Market() {}

    /** The player's Exchange, as the game sees it. */
    interface Calls {
        List<Trade> submit(Order order);
        boolean cancel(long id);
        int bestBid();
        int bestAsk();
        List<Trade> submitMarket(Order order);
        boolean change(long id, int shares);
        List<PriceLevel> depth(Side side, int levels);
    }

    /** Slow and simple on purpose, so it's easy to trust. */
    static final class Reference implements Calls {
        private static final Comparator<Order> BIDS = Comparator.comparingInt(Order::price).reversed(), ASKS = Comparator.comparingInt(Order::price);
        private final List<Order> bids = new ArrayList<>(), asks = new ArrayList<>();

        @Override public List<Trade> submit(Order o) {
            List<Trade> out = new ArrayList<>();
            int left = trade(o, o.price(), out);
            if (left > 0) add(o.withShares(left));
            return out;
        }

        @Override public List<Trade> submitMarket(Order o) {
            List<Trade> out = new ArrayList<>();
            trade(o, o.side() == Side.BUY ? Integer.MAX_VALUE : 0, out);
            return out;
        }

        private int trade(Order o, int limit, List<Trade> out) {
            List<Order> others = side(o.side().other());
            int left = o.shares();
            while (left > 0 && !others.isEmpty()) {
                Order best = others.getFirst();
                if (o.side() == Side.BUY ? best.price() > limit : best.price() < limit) break;
                int n = Math.min(left, best.shares());
                out.add(o.side() == Side.BUY ? new Trade(o.id(), best.id(), best.price(), n) : new Trade(best.id(), o.id(), best.price(), n));
                left -= n;
                if (n == best.shares()) others.removeFirst(); else others.set(0, best.withShares(best.shares() - n));
            }
            return left;
        }

        private List<Order> side(Side s) { return s == Side.BUY ? bids : asks; }

        private void add(Order o) {
            side(o.side()).add(o);
            side(o.side()).sort(o.side() == Side.BUY ? BIDS : ASKS); // stable, so ties stay in order of arrival
        }

        Order find(long id) {
            for (Side s : Side.values()) for (Order o : side(s)) if (o.id() == id) return o;
            return null;
        }

        @Override public boolean cancel(long id) { return bids.removeIf(o -> o.id() == id) | asks.removeIf(o -> o.id() == id); }

        @Override public boolean change(long id, int shares) {
            Order o = find(id);
            if (o == null) return false;
            List<Order> mine = side(o.side());
            if (shares <= o.shares()) mine.set(mine.indexOf(o), o.withShares(shares));
            else { mine.remove(o); add(o.withShares(shares)); }
            return true;
        }

        @Override public int bestBid() { return bids.isEmpty() ? 0 : bids.getFirst().price(); }
        @Override public int bestAsk() { return asks.isEmpty() ? 0 : asks.getFirst().price(); }

        @Override public List<PriceLevel> depth(Side side, int levels) {
            List<PriceLevel> out = new ArrayList<>();
            for (Order o : side(side)) {
                if (!out.isEmpty() && out.getLast().price() == o.price()) out.set(out.size() - 1, new PriceLevel(o.price(), out.getLast().shares() + o.shares()));
                else if (out.size() == levels) break;
                else out.add(new PriceLevel(o.price(), o.shares()));
            }
            return out;
        }
    }

    enum Kind { SUBMIT, MARKET, CANCEL, CHANGE, BID, ASK, DEPTH }

    /** One call to the exchange. The brief shows it as text, and the trading day makes the same call. */
    record Step(Kind kind, Order order, long id, int n, Side side, String note) {
        static Step submit(long id, Side side, int price, int shares, String note) { return new Step(Kind.SUBMIT, new Order(id, trader(id), "ACME", side, price, shares), id, 0, side, note); }
        static Step market(long id, Side side, int shares, String note) { return new Step(Kind.MARKET, new Order(id, trader(id), "ACME", side, 0, shares), id, 0, side, note); }
        static Step cancel(long id, String note) { return new Step(Kind.CANCEL, null, id, 0, null, note); }
        static Step change(long id, int shares, String note) { return new Step(Kind.CHANGE, null, id, shares, null, note); }
        static Step bid(String note) { return new Step(Kind.BID, null, 0, 0, null, note); }
        static Step ask(String note) { return new Step(Kind.ASK, null, 0, 0, null, note); }
        static Step depth(Side side, int levels, String note) { return new Step(Kind.DEPTH, null, 0, levels, side, note); }

        String text() {
            return switch (kind) {
                case SUBMIT -> "submit(id=" + id + ", side=" + side + ", price=" + order.price() + ", shares=" + order.shares() + ")";
                case MARKET -> "submitMarket(id=" + id + ", side=" + side + ", shares=" + order.shares() + ")";
                case CANCEL -> "cancel(" + id + ")";
                case CHANGE -> "change(" + id + ", " + n + ")";
                case BID -> "bestBid()";
                case ASK -> "bestAsk()";
                case DEPTH -> "depth(Side." + side + ", " + n + ")";
            };
        }

        /** The method this step calls. */
        String method() { return text().substring(0, text().indexOf('(')); }

        Object on(Calls x) {
            return switch (kind) {
                case SUBMIT -> x.submit(order);
                case MARKET -> x.submitMarket(order);
                case CANCEL -> x.cancel(id);
                case CHANGE -> x.change(id, n);
                case BID -> x.bestBid();
                case ASK -> x.bestAsk();
                case DEPTH -> x.depth(side, n);
            };
        }
    }

    /** One small test: these calls on a new exchange, each compared with Reference. */
    static Cases.Case test(String method, String name, Step... steps) {
        return new Cases.Case(method, name, log -> {
            Day day = Day.forTests();
            Calls you = day.call(Calls.class, day.create("Exchange"));
            Reference ref = new Reference();
            for (Step s : steps) if (!log.call(s.method(), s.text(), () -> s.on(you), s.on(ref))) return;
        });
    }

    /** The example as text for a brief, with answers from Reference, so the text can't be wrong. */
    static String example(List<Step> steps) {
        Reference ref = new Reference();
        StringBuilder out = new StringBuilder("```example");
        for (Step s : steps) out.append("\n").append(s.text()).append("\n=> ").append(s.on(ref)).append("\n").append(s.note).append("\n");
        return out.append("```").toString();
    }

    private static final String[] NAMES = {"Mara", "Theo", "June", "Ivo", "Sol", "Kit", "Ada", "Noor", "Finn", "Lena", "Nils", "Omar", "Rae", "Zed", "Uma", "Pia"};
    static String trader(long id) { return NAMES[(int) (id % NAMES.length)]; }

    /** A day on the player's exchange, checked call by call. stage is the level: each one checks more. */
    static final class Session {
        private final Day day;
        private final Calls you;
        private final Reference ref = new Reference();
        private final List<Order> seen = new ArrayList<>();
        private final int stage;
        private final Day.Goal orders, details, waiting, view;
        private double mid = 2500;

        Session(Day day, int stage) {
            this.day = day;
            this.stage = stage;
            you = day.call(Calls.class, day.create("Exchange"));
            orders = day.goal("Every order meets the right ones, in the right order");
            details = day.goal("Trades have the right price and shares");
            waiting = stage < 2 ? null : day.goal(stage == 2 ? "Cancelled orders leave the market" : "Cancels and changes do what they should");
            view = stage < 2 ? null : day.goal(stage == 2 ? "Best prices are right after every call" : "Best prices and depth are right after every call");
            day.chart("Price", Day.Unit.MONEY, "your trades", "best buyer", "best seller");
        }

        void play(List<Step> example, int calls) {
            for (Step s : example) play(s);
            for (long id = seen.size() + 1; calls > 0; calls--) {
                Step s = random(id);
                if (s.order != null) id++;
                play(s);
            }
        }

        private Step random(long id) {
            Random r = day.random;
            mid += r.nextGaussian() * 3;
            int what = stage == 1 ? 0 : r.nextInt(100);
            Order old = seen.get(Math.max(0, seen.size() - 1 - r.nextInt(14))); // mostly recent, some already gone
            if (stage == 2 && what >= 65 || stage == 3 && what >= 80) return Step.cancel(old.id(), "");
            if (stage == 3 && what >= 60) return Step.change(ref.find(old.id()) == null && r.nextInt(3) > 0 && ref.bids.size() > 0 ? ref.bids.get(r.nextInt(ref.bids.size())).id() : old.id(), 10 * r.nextInt(1, 21), "");
            Side side = r.nextBoolean() ? Side.BUY : Side.SELL;
            int shares = stage == 1 ? 100 : 10 * r.nextInt(1, 21);
            if (stage == 3 && what >= 48) return Step.market(id, side, shares * 2, "");
            int away = r.nextInt(-9, 25); // mostly patient orders, with some that trade at once
            int price = (int) mid + (side == Side.BUY ? -away : away);
            return Step.submit(id, side, stage == 3 ? price - price % 5 : price, shares, ""); // shared prices make the line matter
        }

        private void play(Step s) {
            switch (s.kind) {
                case SUBMIT, MARKET -> trade(s);
                case CANCEL -> cancel(s);
                case CHANGE -> change(s);
                default -> { return; } // prices and depth are checked after every call anyway
            }
            // After this call. 0 means nobody is waiting on that side, and the line stops there.
            day.point("best buyer", ref.bestBid());
            day.point("best seller", ref.bestAsk());
            if (stage < 2) return;
            int bid = you.bestBid(), ask = you.bestAsk();
            view.expect(bid == ref.bestBid(), "bestBid() returned " + bid + ". It should be " + ref.bestBid());
            view.expect(ask == ref.bestAsk(), "bestAsk() returned " + ask + ". It should be " + ref.bestAsk());
            if (stage < 3) return;
            for (Side side : Side.values()) {
                List<PriceLevel> yours = you.depth(side, 3), right = ref.depth(side, 3);
                view.expect(right.equals(yours), "depth(Side." + side + ", 3) returned " + show(yours) + ". It should be " + show(right));
            }
            day.ladder("What should be waiting", pairs(ref.depth(Side.BUY, 6)), pairs(ref.depth(Side.SELL, 6)));
        }

        private static List<int[]> pairs(List<PriceLevel> all) { return all.stream().map(p -> new int[] {p.price(), p.shares()}).toList(); }

        private static String show(List<PriceLevel> all) {
            if (all == null) return "null";
            if (all.isEmpty()) return "an empty list";
            return String.join(", ", all.stream().map(p -> p == null ? "null" : p.shares() + " at " + Day.money(p.price())).toList());
        }

        private void trade(Step s) {
            Order o = s.order;
            boolean buy = o.side() == Side.BUY, market = s.kind == Kind.MARKET;
            seen.add(o);
            day.event(o.trader() + (buy ? " wants to buy " : " wants to sell ") + o.shares() + (market ? " now, at any price" : (buy ? " for up to " : " for at least ") + Day.money(o.price())));
            day.led(buy ? Tone.BUY : Tone.SELL, o.trader() + " WANTS", (buy ? "BUY " : "SELL ") + (market ? "NOW" : Day.money(o.price())));
            @SuppressWarnings("unchecked") List<Trade> yours = (List<Trade>) s.on(you), right = (List<Trade>) s.on(ref);
            String name = market ? "submitMarket" : "submit";
            if (yours == null) { orders.fail(name + " returned null. When nothing trades, return an empty list"); return; }
            if (yours.stream().anyMatch(java.util.Objects::isNull)) { orders.fail(name + " returned a list with null in it"); return; }
            for (Trade t : yours) day.line(Tone.DEAL, show(t));
            int left = o.shares() - right.stream().mapToInt(Trade::shares).sum();
            if (!yours.isEmpty()) {
                day.led(Tone.DEAL, "TRADE " + Day.money(yours.getFirst().price()), yours.stream().mapToInt(Trade::shares).sum() + "");
                day.point("your trades", yours.getFirst().price());
            } else if (!right.isEmpty()) day.line(Tone.DIM, "Your code made no trade");
            if (yours.equals(right)) {
                if (left > 0) day.line(Tone.DIM, market ? "Nobody is left to trade with, so " + left + " are dropped" : right.isEmpty() ? "No match, so the order should wait" : "The other " + left + " should wait");
                return;
            }
            // Which order was chosen comes first. Price and size are details of the trade.
            String should = right.isEmpty() ? "Nothing should have traded" : "Should have been: " + String.join(", then ", right.stream().map(this::show).toList());
            (ids(yours).equals(ids(right)) ? details : orders).fail(should);
        }

        private static List<String> ids(List<Trade> all) { return all.stream().map(t -> t.buyId() + ":" + t.sellId()).toList(); }

        private void cancel(Step s) {
            Order o = known(s.id);
            day.event(o == null ? "Someone cancels order " + s.id + ", which never existed" : o.trader() + " cancels order " + s.id + ", " + about(o));
            day.led(Tone.DIM, (o == null ? "SOMEONE" : o.trader()) + " CANCELS", "" + s.id);
            answer(s, "cancel", "it's cancelled");
        }

        private void change(Step s) {
            Order o = known(s.id), now = ref.find(s.id);
            day.event(o.trader() + " changes order " + s.id + ", " + about(o) + ", to " + s.n + " shares");
            day.led(Tone.FACT, o.trader() + " CHANGES", s.n + "");
            day.line(Tone.DIM, now == null ? "It isn't waiting any more" : "It has " + now.shares() + " left" + (s.n > now.shares() ? ", so it grows and goes to the back of the line" : ", so it keeps its place"));
            answer(s, "change", "it's changed");
        }

        private void answer(Step s, String method, String yes) {
            boolean yours = (Boolean) s.on(you), right = (Boolean) s.on(ref);
            day.line(Tone.PLAIN, yours ? "Your code says " + yes : "Your code says it wasn't waiting");
            waiting.expect(yours == right, right ? "It was still waiting, so " + method + " should return true" : "It wasn't waiting, so " + method + " should return false");
        }

        private static String about(Order o) { return (o.side() == Side.BUY ? "a buy" : "a sell") + (o.price() == 0 ? " at any price" : " at " + Day.money(o.price())); }
        private Order known(long id) { return seen.stream().filter(o -> o.id() == id).findFirst().orElse(null); }
        private String name(long id) { Order o = known(id); return o == null ? "unknown order " + id : o.trader(); }
        private String show(Trade t) { return name(t.buyId()) + " buys " + t.shares() + " from " + name(t.sellId()) + " at " + Day.money(t.price()); }
    }
}
