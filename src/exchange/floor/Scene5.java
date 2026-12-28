package exchange.floor;

import desk.MarketState;
import desk.Strategy;
import exchange.core.Day.Tone;
import exchange.core.Day.Unit;
import exchange.levels.s5.PriceWorld;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * One big order at a price agreed beforehand. What the strategy pays above that price is its own loss.
 * The graph shows one day. The money is the average of many days like it, each also played with its price moves flipped, so luck cancels.
 */
public final class Scene5 extends Scene {
    private static final double END = 21, OPEN = 1, CLOSE = 20;
    private static final int PAIRS = 150, BLOCK = 500;
    private static final double FEE = 0.5; // cents a share
    /** Cents a share above the first price that the client agrees to pay. The next best desk's offer, sharper every day. */
    private static final double[] ALLOWED = {12, 18, 14.5, 25, 12};

    @Override public String set() { return "5"; }
    @Override public String station() { return "Strategy"; }
    @Override public String title() { return "The big order"; }
    @Override public String about() { return "A client agrees on a price for a very big order, and your strategy buys it minute by minute. Buy too much at once and you push the price up against yourself. On average you have to stay below the agreed price."; }
    @Override public String file() { return "Best"; }
    @Override public List<String> levels() { return List.of("5-1", "5-2", "5-3"); }
    @Override public String struggle() { return "first-steady-2"; }
    @Override public int struggleDay() { return 5; }
    @Override public List<String> days() {
        return List.of("A calm afternoon and a fair price.", "Twice the shares.", "All afternoon until the close, with quiet and busy hours.",
            "Twice Wednesday's shares, and news makes 15 minutes extra busy.", "The price swings wildly, and the client pays far less extra.");
    }

    private PriceWorld world(int day, long seed) {
        return switch (day) {
            case 1 -> new PriceWorld(seed, 150, 90, 30_000);
            case 2 -> new PriceWorld(seed, 150, 90, 60_000).thin(0.1);
            case 3 -> new PriceWorld(seed, 240, 150, 100_000).lasting(0.1).push(120);
            case 4 -> new PriceWorld(seed, 240, 150, 200_000).lasting(0.1).push(120).burst(60, 15, 2.5);
            default -> new PriceWorld(seed, 240, 150, 200_000).lasting(0.1).push(60).wobble(16).walk(0.8).thin(0.1);
        };
    }

    private static Strategy yours(Shift s, int[] typical) {
        for (String name : List.of("Best", "Follow", "Steady")) {
            try {
                Class.forName(name);
            } catch (ClassNotFoundException e) {
                continue;
            }
            return name.equals("Steady") ? s.create(Strategy.class, name) : s.create(Strategy.class, name, (Object) typical.clone());
        }
        throw new IllegalStateException("No strategy was compiled");
    }

    /** One day's order: what was bought in each minute, and its average price in cents. The rest is bought at the bell. */
    private record Played(int[] shares, double[] price, int forced, double forcedPrice, int odd, PriceWorld world, int[] others) {}

    private static Played run(Shift s, PriceWorld w) {
        Strategy you = yours(s, w.typical());
        int minutes = w.minutes(), odd = 0, ask = w.arrival();
        int[] shares = new int[minutes];
        int[] others = new int[minutes];
        double[] price = new double[minutes];
        while (!w.over()) {
            MarketState now = w.now();
            int n = you.next(now), can = Math.clamp(n, 0, now.left());
            if (n != can) odd++;
            PriceWorld.Fill f = w.trade(can);
            shares[f.minute()] = f.shares();
            others[f.minute()] = f.marketVolume();
            price[f.minute()] = f.shares() == 0 ? f.ask() : f.averagePrice();
            ask = f.ask();
        }
        int left = w.target() - w.done();
        return new Played(shares, price, left, ask + 60, odd, w, others); // everyone knows you must buy now
    }

    @Override public void play(Shift s) {
        Played shown = run(s, world(s.day, 41));
        PriceWorld w = shown.world;
        int minutes = w.minutes(), target = w.target();
        double allowed = ALLOWED[s.day - 1], agreed = w.arrival() + allowed;

        double[] made = new double[minutes]; // average dollars in each minute
        double forced = 0, missing = 0, slipped = 0;
        int odd = 0, days = PAIRS * 2;
        for (int d = 0; d < days; d++) {
            Played p = run(s, world(s.day, 1000 + d / 2).mirrored(d % 2 == 1));
            double fair = p.world.arrival() + allowed, paid = 0;
            for (int m = 0; m < minutes; m++) {
                made[m] += p.shares[m] * (fair - p.price[m]) / 100 / days;
                paid += p.shares[m] * (p.price[m] - p.world.arrival());
            }
            forced += p.forced * (fair - p.forcedPrice) / 100 / days;
            missing += p.forced / (double) days;
            slipped += (paid + p.forced * (p.forcedPrice - p.world.arrival())) / target / days;
            odd += p.odd;
        }

        double step = (CLOSE - OPEN) / minutes;
        double[] at = new double[minutes + 1], alone = new double[minutes + 1], you = new double[minutes + 1];
        List<Double> out = new ArrayList<>();
        s.end = END;
        s.clock = String.format("One second here is about %.0f minutes. The graph is one day, and the result is the average of %d days like it.", 1 / step, days);
        s.client(String.format("Juniper wants %,d ACME by %s", target, w.clock(minutes)),
            String.format("They pay %.2f a share: the price now plus %s cents, what the next best desk asks.", agreed / 100, allowed == (int) allowed ? "" + (int) allowed : "" + allowed));
        s.chart("Price of ACME", Unit.MONEY, true);
        s.wall(0, "BUY ACME", String.format("%,d", target), Tone.PLAIN);
        int done = 0;
        double most = 0, share = 0, spent = 0;
        for (int m = 0; m < minutes; m++) {
            double t = OPEN + m * step;
            at[m] = t;
            alone[m] = w.withoutYou(m);
            you[m] = shown.price[m];
            int was = done;
            done += shown.shares[m];
            spent += shown.shares[m] * you[m];
            if (done > 0) s.score(t, "Your average price so far", String.format("%.2f", spent / done / 100), spent / done > agreed ? Tone.BAD : Tone.BUY);
            for (int k = was / BLOCK; k < done / BLOCK; k++) out.add(t + step * (k - was / BLOCK) / Math.max(1, done / BLOCK - was / BLOCK));
            if (you[m] - alone[m] > most && shown.shares[m] > 0) { most = you[m] - alone[m]; share = shown.shares[m]; }
            double fee = (double) target / minutes * FEE / 100;
            s.money(t, fee, "Fees");
            if (made[m] != 0) s.money(t, made[m], "Agreed price minus what you paid");
            s.progress(t, done / (double) target, String.format("%,d bought", done));
            if (m % 6 == 0) {
                s.table(t, "Right now", List.of(List.of("Time", w.clock(m)), List.of("Price without you", String.format("%.2f", alone[m] / 100)),
                    List.of("You pay", String.format("%.2f", you[m] / 100)), List.of("Agreed price", String.format("%.2f", agreed / 100))));
                if (m > 0) s.wall(t, String.format("ACME %.2f", you[m] / 100), done * 100L / target + "%", you[m] > agreed ? Tone.BAD : Tone.PLAIN);
            }
        }
        at[minutes] = CLOSE;
        alone[minutes] = alone[minutes - 1];
        you[minutes] = shown.forced > 0 ? shown.forcedPrice : you[minutes - 1];
        s.line("price without you", Tone.PLAIN, at, alone);
        s.line("you pay", Tone.BUY, at, you);
        s.limit("agreed price", Tone.FACT, agreed);
        if (s.day == 4) s.mark(OPEN + 60 * step, "News: everyone trades", Tone.FACT);
        if (shown.forced > 0) s.mark(CLOSE - .1, String.format("%,d left at the bell", shown.forced), Tone.BAD);
        if (missing > 0) s.money(CLOSE, forced, "Bought in a panic at the bell");
        s.progress(CLOSE, 1, String.format("%,d bought", target));

        int blocks = target / BLOCK;
        double[] in = new double[blocks], gone = new double[blocks];
        for (int i = 0; i < blocks; i++) { in[i] = .8 * i / blocks; gone[i] = i < out.size() ? Math.max(out.get(i), in[i]) : CLOSE + .5; }
        Arrays.sort(gone);
        s.calm = true;
        int[] usual = w.typical();
        List<Object> bars = new ArrayList<>();
        for (int m = 0; m < minutes; m++) bars.add(List.of(shown.others[m], shown.shares[m], usual[m], Shift.round(shown.shares[m] == 0 ? 0 : Math.max(0, you[m] - alone[m]))));
        s.view("volume", "from", OPEN, "to", CLOSE, "bars", bars, "target", target, "open", w.clock(0), "close", w.clock(minutes));
        s.queue("Shares still to buy, in blocks of 500", "The market", in, gone, null);

        s.number("You paid, above the first price", String.format("%.1f cents a share", slipped));
        s.number("The client pays, above the first price", String.format("%.1f cents a share", allowed));
        s.number("Most you pushed the price up", String.format("%.1f cents, buying %,.0f in a minute", most, share));
        if (missing > 0) s.number("Not bought in time", String.format("%,.0f shares on an average day", missing));
        if (odd > 0) s.number("Answers that couldn't be used", String.format("%,d", odd));
        s.verdict(missing >= 1 ? String.format("On an average day %,.0f shares weren't bought in time. Sellers saw you had to buy, and asked 60 cents more.", missing)
            : String.format("Over %d days like this one, you paid %.1f cents a share above the first price. The client pays %.1f and your fee adds %.1f.", days, slipped, allowed, FEE));
    }
}
