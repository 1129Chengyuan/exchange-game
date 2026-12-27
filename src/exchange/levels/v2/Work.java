package exchange.levels.v2;

import static exchange.levels.v2.Parts.*;

import desk.*;
import exchange.core.Day;
import exchange.core.Day.Tone;
import java.util.*;

/** Runs a LegWorker of the player's beside the trusted one. Both hear the same reports. */
final class Work {
    interface View {
        List<OptionOrder> next(int step);
        void on(OptionReport report);
        int complete();
        long cash();
        boolean finished();
    }

    interface Repairing extends View { List<OptionOrder> repair(); }

    final Day day;
    final OptionPackage p;
    final Floor floor;
    final View you;
    final Worker real;
    final Day.Goal send, count, loose;
    final List<Contract> all;

    Work(Day day, OptionPackage p, Floor floor, Class<? extends View> view, Day.Goal send, Day.Goal count, Day.Goal loose) {
        this.day = day; this.p = p; this.floor = floor; this.send = send; this.count = count; this.loose = loose;
        all = p.legs().stream().map(Leg::contract).toList();
        day.event("New package: " + p.count() + " of " + String.join(", ", p.legs().stream().map(Parts::name).toList()));
        day.line(Tone.PLAIN, "We pay at most " + Day.money(p.limit()) + " for each");
        you = day.call(view, day.create("LegWorker", p, floor, 1L));
        real = new Worker(p, floor, 1);
    }

    /** One moment: ask for orders, trade them, report back. False once the two disagree. */
    boolean step(int size, boolean repair) {
        List<OptionOrder> a = repair ? real.repair() : real.next(size), b = repair ? ((Repairing) you).repair() : you.next(size);
        day.line(Tone.FACT, b == null || b.isEmpty() ? "You sent " + (b == null ? "null" : "nothing") : "You sent " + String.join(", ", b.stream().map(Parts::name).toList()));
        String call = repair ? "repair()" : "next(" + size + ")";
        if (!send.expect(a.equals(b), call + " should return " + orders(a).replace("\n   ", ""))) return false;
        List<OptionReport> back = new ArrayList<>();
        for (OptionOrder o : a) back.addAll(floor.send(o));
        // Messages from different exchanges arrive mixed, but each order's own stay in order.
        if (a.size() > 1 && floor.r.nextBoolean()) back.sort(Comparator.comparingInt(x -> x instanceof OptionReport.Fill ? 0 : 1));
        for (OptionReport x : back) report(x);
        return check();
    }

    void report(OptionReport x) {
        real.on(x);
        you.on(x);
        switch (x) {
            case OptionReport.Fill f -> { day.line(Tone.DEAL, "Order " + f.orderId() + " traded " + f.contracts() + " at " + Day.money(f.price())); day.led(Tone.DEAL, "FILL " + f.contracts(), Day.money(f.price())); }
            case OptionReport.Done d -> day.line(Tone.DIM, "Order " + d.orderId() + " is done");
            case OptionReport.Refused n -> { day.line(Tone.BAD, "Order " + n.orderId() + " was refused: " + n.reason()); day.led(Tone.BAD, "REFUSED", ""); }
        }
    }

    boolean check() {
        int c = you.complete();
        boolean ok = count.expect(c == real.complete(), "complete() should be " + real.complete() + ", not " + c);
        ok &= count.expect(you.cash() == real.cash, "cash() should be " + real.cash + ", not " + you.cash());
        ok &= loose.expect(you.finished() == real.finished(), "finished() should be " + real.finished());
        List<List<String>> rows = new ArrayList<>();
        for (int i = 0; i < real.filled.length; i++) rows.add(List.of(name(p.legs().get(i)), "" + real.filled[i], "" + p.count() * p.legs().get(i).ratio()));
        day.table("Legs", List.of("Leg", "Have", "Want"), rows);
        draw(day, floor, all, floor.spot, x -> { int i = all.indexOf(x); return p.legs().get(i).side() == Side.BUY ? real.filled[i] : -real.filled[i]; });
        return ok;
    }

    static final List<List<Leg>> SHAPES = List.of(
        List.of(buy(call(30, 10000), 1), sell(call(30, 10500), 1)),
        List.of(buy(put(30, 10000), 1), sell(put(30, 9500), 2)),
        List.of(buy(call(30, 9500), 1), sell(call(30, 10000), 2), buy(call(30, 10500), 1)),
        List.of(sell(call(30, 10500), 1), buy(call(30, 11000), 1), sell(put(30, 9500), 1), buy(put(30, 9000), 1)),
        List.of(sell(call(9, 10000), 2), buy(call(37, 10000), 3)));
}
