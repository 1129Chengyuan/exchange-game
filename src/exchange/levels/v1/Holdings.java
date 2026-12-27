package exchange.levels.v1;

import desk.*;
import exchange.core.Day;
import java.util.*;

/** What v1-2 and v1-3 share: the player's OptionBook, and a trusted one that remembers every trade and starts over each time. */
final class Holdings {
    private Holdings() {}

    interface Trading {
        void trade(Contract contract, Side side, int price, int contracts);
        void mark(Contract contract, int price);
        int position(Contract contract);
        double averagePrice(Contract contract);
        long cash();
        double realized();
        long profit();
        List<Contract> held();
    }

    interface Expiring extends Trading {
        void sharePrice(String stock, int price);
        List<Delivery> expire(String stock, int day, int close);
        int shares(String stock);
    }

    static final Comparator<Contract> ORDER = Comparator.comparing(Contract::stock).thenComparingInt(Contract::expiry).thenComparingInt(Contract::strike).thenComparing(Contract::right);

    static final class Plain implements Expiring {
        record Lot(int sign, double price) {}
        final Map<Contract, List<Lot>> lots = new HashMap<>();
        final Map<Contract, Integer> marks = new HashMap<>();
        final Map<String, Integer> shares = new TreeMap<>(), sharePrices = new HashMap<>();
        long cash;
        double realized;

        public void trade(Contract c, Side side, int price, int n) {
            int s = side == Side.BUY ? 1 : -1;
            cash -= (long) s * price * n * 100;
            close(c, s, price, n);
            marks.put(c, price);
        }

        /** One contract at a time: it either closes an opposite one at the average price, or opens a new one. */
        private void close(Contract c, int s, int price, int n) {
            List<Lot> l = lots.computeIfAbsent(c, k -> new ArrayList<>());
            double avg = l.stream().mapToDouble(Lot::price).average().orElse(0);
            if (!l.isEmpty() && l.getFirst().sign != s) l.replaceAll(x -> new Lot(x.sign, avg));
            for (int i = 0; i < n; i++) {
                if (l.isEmpty() || l.getFirst().sign == s) { l.add(new Lot(s, price)); continue; }
                realized += (price - avg) * l.getFirst().sign * 100;
                l.removeLast();
            }
        }

        public void mark(Contract c, int price) { marks.put(c, price); }
        public int position(Contract c) { return lots.getOrDefault(c, List.of()).stream().mapToInt(Lot::sign).sum(); }
        public double averagePrice(Contract c) { return lots.getOrDefault(c, List.of()).stream().mapToDouble(Lot::price).average().orElse(0); }
        public long cash() { return cash; }
        public double realized() { return realized; }
        public long profit() {
            long p = cash;
            for (Contract c : lots.keySet()) p += (long) position(c) * marks.get(c) * 100;
            for (var e : shares.entrySet()) p += (long) e.getValue() * sharePrices.getOrDefault(e.getKey(), 0);
            return p;
        }
        public List<Contract> held() { return lots.keySet().stream().filter(c -> position(c) != 0).sorted(ORDER).toList(); }

        public void sharePrice(String stock, int price) { sharePrices.put(stock, price); }
        public int shares(String stock) { return shares.getOrDefault(stock, 0); }
        public List<Delivery> expire(String stock, int day, int close) {
            List<Delivery> out = new ArrayList<>();
            sharePrices.put(stock, close);
            for (Contract c : held()) {
                if (!c.stock().equals(stock) || c.expiry() > day) continue;
                int n = position(c), worth = Math.max(0, c.right() == Right.CALL ? close - c.strike() : c.strike() - close);
                close(c, n > 0 ? -1 : 1, worth, Math.abs(n));
                if (worth == 0) continue;
                boolean buy = (c.right() == Right.CALL) == (n > 0);
                int k = Math.abs(n) * 100;
                shares.merge(stock, buy ? k : -k, Integer::sum);
                cash += (buy ? -1L : 1L) * k * c.strike();
                out.add(new Delivery(stock, buy ? Side.BUY : Side.SELL, c.strike(), k));
            }
            return out;
        }
    }

    static String name(Contract c) { return c == null ? "null" : c.stock() + " " + (c.right() == Right.CALL ? "C " : "P ") + c.expiry() + " " + Day.money(c.strike()); }
    static String names(List<Contract> l) { return l == null ? "null" : "[" + String.join(", ", l.stream().map(Holdings::name).toList()) + "]"; }
    static String side(Side s) { return s == Side.BUY ? "BUY" : "SELL"; }
    static String cents(double v) { return v == Math.rint(v) ? String.valueOf((long) v) : String.format("%.2f", v); }
    static boolean near(double a, double b) { return Math.abs(a - b) <= 0.01 + Math.abs(b) * 1e-9; }

    /** Every number both books can give, compared. */
    static void compare(Day day, Trading you, Plain real, Contract c, Day.Goal owns, Day.Goal money, Day.Goal profit) {
        int p = you.position(c), p2 = real.position(c);
        day.line(Day.Tone.FACT, "You own " + p + " at " + cents(you.averagePrice(c)) + " on average. Profit so far " + Day.money(you.profit()));
        owns.expect(p == p2, "position(" + name(c) + ") should be " + p2 + ", not " + p);
        owns.expect(near(you.averagePrice(c), real.averagePrice(c)), "averagePrice(" + name(c) + ") should be " + cents(real.averagePrice(c)) + ", not " + cents(you.averagePrice(c)));
        List<Contract> h = you.held(), h2 = real.held();
        owns.expect(h2.equals(h), "held() should be " + names(h2) + ", not " + names(h));
        money.expect(you.cash() == real.cash(), "cash() should be " + real.cash() + ", not " + you.cash());
        profit.expect(near(you.realized(), real.realized()), "realized() should be " + cents(real.realized()) + ", not " + cents(you.realized()));
        profit.expect(you.profit() == real.profit(), "profit() should be " + real.profit() + ", not " + you.profit());
        day.point("Profit", real.profit());
        day.table("What we own", List.of("Contract", "Own", "Average", "Worth now"), h2.stream().map(x -> List.of(name(x), "" + real.position(x), Day.money(Math.round(real.averagePrice(x))), Day.money(real.marks.get(x)))).toList());
    }
}
