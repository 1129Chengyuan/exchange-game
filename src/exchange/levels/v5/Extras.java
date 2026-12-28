package exchange.levels.v5;

import com.sun.source.tree.*;
import desk.*;
import exchange.core.Count;
import exchange.core.Extra;
import exchange.core.Extra.Goal;
import exchange.levels.v1.Pricing;
import java.util.*;

public final class Extras {
    public static final List<Extra> ALL = List.of(
        new Extra(new WholeDesk(),
            new Goal("unchanged", "Skip what didn't change", Extras::repeats, 0, "wasted or missing call to the model", "wasted or missing calls to the model",
                "The game sends the same 30 quotes again while the share price stays the same. There's nothing new to work out, so every call to the model counts as wasted. Then the share price moves and the same quotes come once more: now each volatility has to be worked out again, and one that isn't counts as missing.",
                List.of("HashMap", "Records", "equals and hashCode"),
                List.of("Remember the newest quote of each contract. Two records with equal values are equal, so `quote.equals(old)` compares everything at once.",
                    "`put` returns the value it replaced, or `null` the first time. So one line can store the new one and compare it with the old one: `if (quote.equals(seen.put(contract, quote))) return;`.",
                    "Careful: the volatility also depends on the share price. The same quote after a move of the shares isn't old news.",
                    "Put both into a record, `private record Seen(OptionQuote quote, int sharePrice) {}`, and keep a `Map<Contract, Seen>`."))),
        new Extra(new Spike(),
            new Goal("all-cases", "Let Java check the cases", Extras::unchecked, 0, "unchecked case", "unchecked cases",
                "Handle reports with a `switch` over every kind, without `instanceof` or `default` in any class you wrote for this level. Today refusals are new. If a kind is missing from such a `switch`, your code doesn't compile, but an `if` with `instanceof` says nothing.",
                List.of("Interfaces", "Conditions"),
                List.of("`OptionReport` is `sealed`, so Java knows every kind there is: `Fill`, `Done`, and `Refused`.",
                    "Each kind gets a `case` with a name for the value: `case OptionReport.Fill f -> { ... }`. Inside, `f.price()` works without a cast.",
                    "A kind that needs nothing still gets its own line: `case Report.Accepted a -> { }`. That shows you thought of it.",
                    "Leave out `default`. It would also catch a kind that's added next year, and then Java can't warn you."))),
        new Extra(new MorningAfter(),
            new Goal("one-writer", "One place writes the log", Extras::writers, 1, "place that writes", "places that write",
                "Only one place in your code may call `add` on the log. That's one method that writes an event down and then carries it out, so nobody can do one without the other. If a method does nothing except write, the places that call it are counted instead.",
                List.of("Removing repetition", "Interfaces", "Methods"),
                List.of("All seven events are a `DeskEvent`, so one method can take any of them: `private void record(DeskEvent event)`.",
                    "Give the replay's `switch` a method of its own, such as `apply(DeskEvent event)`. Then `record` is two lines: `log.add(event);` and `apply(event);`.",
                    "`start` calls only `apply` for each event of the log. If it called `record`, the log would grow with each restart.",
                    "On the real day, the worker already knows an order it just made. That's fine if `resume` can hear about the same order twice: `put` with the same key only replaces the entry."))));

    /** The game's calculator, which counts and remembers which volatilities it was asked for. */
    private static final class Watched implements Model {
        final Pricing real = new Pricing(1);
        long calls;
        final Set<Contract> asked = new HashSet<>();

        @Override public int price(Contract c, int spot, double vol) { calls++; return real.price(c, spot, vol); }
        @Override public Greeks greeks(Contract c, int spot, double vol) { calls++; return real.greeks(c, spot, vol); }
        @Override public double volatility(Contract c, int spot, int price) { calls++; asked.add(c); return real.volatility(c, spot, price); }
    }

    /** Calls for a round of quotes that brings nothing new, plus volatilities not worked out again after the shares moved. */
    private static long repeats(Object code) throws Throwable {
        Watched model = new Watched();
        Object desk = Count.create("VolatilityDesk", DeskDay.RULES, model);
        var onShares = Count.method(desk, "onShares", int.class, int.class);
        var onQuote = Count.method(desk, "onQuote", OptionQuote.class);
        onShares.invoke(desk, 9997, 10003);
        List<OptionQuote> quotes = new ArrayList<>();
        for (int expiry : new int[] {9, 30, 58}) for (int strike = 9000; strike <= 11000; strike += 500) for (Right right : Right.values()) {
            Contract c = new Contract("ACME", expiry, strike, right);
            int price = Math.max(5, model.real.price(c, 10000, 25));
            quotes.add(new OptionQuote(c, price - 2, 50, price + 2, 50));
        }
        for (OptionQuote q : quotes) onQuote.invoke(desk, (Object) q);
        Contract owned = new Contract("ACME", 30, 10000, Right.CALL);
        buy(desk, owned);
        for (OptionQuote q : quotes) onQuote.invoke(desk, (Object) q); // time to catch up after the trade
        long before = model.calls;
        for (OptionQuote q : quotes) onQuote.invoke(desk, (Object) q);
        long wasted = model.calls - before;

        model.asked.clear();
        onShares.invoke(desk, 10017, 10023);
        for (OptionQuote q : quotes) onQuote.invoke(desk, (Object) q);
        // A desk may also wait until it needs a volatility. So make it need all of them.
        var request = Count.method(desk, "request", OptionPackage.class);
        for (OptionQuote q : quotes) if (!q.contract().equals(owned)) {
            Object answer = request.invoke(desk, (Object) new OptionPackage(List.of(new Leg(q.contract(), Side.BUY, 1)), 1, 100_000));
        }
        Object hedge = Count.method(desk, "hedge").invoke(desk);
        return wasted + quotes.stream().filter(q -> !model.asked.contains(q.contract())).count();
    }

    /** One request that trades in full. */
    private static void buy(Object desk, Contract c) throws Throwable {
        Object answer = Count.method(desk, "request", OptionPackage.class).invoke(desk, (Object) new OptionPackage(List.of(new Leg(c, Side.BUY, 1)), 5, 100_000));
        List<?> orders = (List<?>) (Object) Count.method(desk, "options").invoke(desk);
        var onOption = Count.method(desk, "onOption", OptionReport.class);
        if (orders != null) for (Object x : List.copyOf(orders)) if (x instanceof OptionOrder o) {
            onOption.invoke(desk, (Object) new OptionReport.Fill(o.id(), o.price(), o.contracts()));
            onOption.invoke(desk, (Object) new OptionReport.Done(o.id()));
        }
    }

    /** Each instanceof and each default in a switch. */
    private static long unchecked(List<CompilationUnitTree> code) throws Throwable {
        return Count.trees(t -> t instanceof InstanceOfTree || t instanceof DefaultCaseLabelTree).of(code);
    }

    /** Places that write to the log. For a method that does nothing else, the places that call it. */
    private static long writers(List<CompilationUnitTree> code) throws Throwable {
        Set<String> logs = new HashSet<>(), onlyWrite = new HashSet<>();
        Count.trees(t -> {
            if (t instanceof VariableTree v && v.getType() != null && v.getType().toString().endsWith("DeskLog")) logs.add(v.getName().toString());
            return false;
        }).of(code);
        Count.trees(t -> {
            if (t instanceof MethodTree m && m.getBody() != null && m.getBody().getStatements().size() == 1 && !m.getParameters().isEmpty()
                && m.getBody().getStatements().getFirst() instanceof ExpressionStatementTree e && e.getExpression() instanceof MethodInvocationTree call
                && writes(call.getMethodSelect(), logs) && call.getArguments().getFirst() instanceof IdentifierTree) onlyWrite.add(m.getName().toString());
            return false;
        }).of(code);
        long direct = Count.trees(t -> t instanceof ExpressionTree e && writes(e, logs)).of(code);
        return direct - onlyWrite.size() + Count.trees(t -> t instanceof MethodInvocationTree call && switch (call.getMethodSelect()) {
            case IdentifierTree i -> onlyWrite.contains(i.getName().toString());
            // Another object's method can share its name with something else, such as add, so look at what it's given.
            case MemberSelectTree m -> onlyWrite.contains(m.getIdentifier().toString()) && !writes(m, logs)
                && call.getArguments().size() == 1 && call.getArguments().getFirst() instanceof NewClassTree n && n.getIdentifier().toString().contains("DeskEvent");
            default -> false;
        }).of(code);
    }

    /** log.add or log::add */
    private static boolean writes(ExpressionTree t, Set<String> logs) {
        return switch (t) {
            case MemberSelectTree m -> m.getIdentifier().contentEquals("add") && isLog(m.getExpression(), logs);
            case MemberReferenceTree m -> m.getName().contentEquals("add") && isLog(m.getQualifierExpression(), logs);
            default -> false;
        };
    }

    private static boolean isLog(Tree t, Set<String> logs) {
        return switch (t) {
            case IdentifierTree i -> logs.contains(i.getName().toString());
            case MemberSelectTree m -> logs.contains(m.getIdentifier().toString()); // this.log, desk.log
            default -> false;
        };
    }
}
