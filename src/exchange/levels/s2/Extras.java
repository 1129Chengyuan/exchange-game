package exchange.levels.s2;

import com.sun.source.tree.*;
import com.sun.source.util.TreePathScanner;
import exchange.core.Count;
import exchange.core.Extra;
import exchange.core.Extra.Goal;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import javax.lang.model.element.Modifier;

public final class Extras {
    public static final List<Extra> ALL = List.of(
        new Extra(new OrdersAndPositions(),
            new Goal("one-map", "Only the map changes", Extras::changing, 1, "field that can change", "fields that can change",
                "Only one field may change: the map of your orders. What counts is every field that isn't `final`, and every field that holds a map, list, set, or array. So what you know about one order goes in a record, and a report makes a new record that replaces the old one. Nobody who holds a record can have it change under them, which matters once several threads share it.",
                List.of("Records", "HashMap", "Interfaces"),
                List.of("Turn your small class into a record: `private record Tracked(Order order, OrderState state, int filled, long money) {}`. Code that read `t.filled` now calls `t.filled()`.",
                    "A record can have methods. Give it one that takes a `Report` and returns the next `Tracked`. In it, `return switch (report) { ... };` gives one value for each kind of report.",
                    "`orders.put(id, next)` replaces the old record. In a `LinkedHashMap`, a key that's already there keeps its place, so `open` still gives the right order.",
                    "`orders.computeIfPresent(report.orderId(), (id, t) -> t.after(report))` finds the record, makes the next one, and stores it.")),
            new Goal("one-null", "Null in one place", Count.NULLS, 1, "null", "nulls",
                "Write `null` only once. `state` has to return it for an unknown id, but the other questions don't need it. An `Optional` can carry an order that may be missing through each question, and the default comes at the end.",
                List.of("Optional", "Lambdas"),
                List.of("Write one private method that looks up an id and returns an `Optional<Tracked>`. `Optional.ofNullable(orders.get(id))` is empty when the id is unknown.",
                    "`find(id).map(t -> t.filled).orElse(0)` reads a value if there is an order, and gives 0 if not. `orElse(null)` works too, for `state`.",
                    "`filter` empties an `Optional` when its test is false. That covers the orders that are done in `left`, and the ones with nothing filled in `averagePrice`.",
                    "For a `double`, the default has to be `0.0`. With `orElse(0)` it doesn't compile, because 0 is an `int`."))),
        new Extra(new OutOfOrder(),
            new Goal("one-answer", "One line sets the state", Extras::storing, 1, "place that sets a state", "places that set a state",
                "After an order is sent, only one line in your code may store a new state. A `switch` can give a value, like Python's `a if ok else b` but with many cases. Then all the rules are in one spot, and Java won't compile it if a kind of report has no answer.",
                List.of("Interfaces", "Conditions", "Enums"),
                List.of("Write `t.state = switch (report) { ... };`. Each case has only a value after the arrow, such as `case Report.Cancelled c -> OrderState.CANCELLED;`. Note the `;` after the last brace.",
                    "Every case must give a value, even when nothing should change. Then the value is the state it already has.",
                    "Cases are tried from top to bottom. `case Report r when t.state.done() -> t.state;` at the top covers every finished order at once.",
                    "The switch can also be a method that returns the next state. Count a fill's shares before you ask for it.")),
            new Goal("no-loops", "No loops", Count.LOOPS, 0, "loop", "loops",
                "Answer `position`, `open`, and `missing` with streams: no `for`, `while`, or `do` anywhere. Each one is a question about many things, and a stream reads almost like the question.",
                List.of("Streams", "Lambdas"),
                List.of("`orders.values().stream()` goes through all your orders. In a `LinkedHashMap`, that's from the oldest to the newest.",
                    "What a loop skips becomes `filter`. What it adds to a list becomes `map` and then `toList()`.",
                    "To add numbers up, use `mapToInt` and then `sum()`. The lambda can give a number below zero for a SELL.",
                    "For `missing`, `distinct()` drops repeats and keeps the first of each. It works because two records with equal values are equal."))));

    // ---------------------------------------------------------------- fields that can change

    /** Fields that aren't final, and final ones that hold something with changing contents. Constants don't count. */
    private static long changing(List<CompilationUnitTree> code) {
        long[] n = new long[1];
        for (CompilationUnitTree unit : code) new TreePathScanner<Void, Void>() {
            @Override public Void visitVariable(VariableTree v, Void p) {
                if (getCurrentPath().getParentPath().getLeaf() instanceof ClassTree in && changes(v, in)) n[0]++;
                return super.visitVariable(v, p);
            }
        }.scan(unit, null);
        return n[0];
    }

    private static boolean changes(VariableTree field, ClassTree in) {
        Set<Modifier> m = field.getModifiers().getFlags();
        boolean fixed = m.contains(Modifier.FINAL) || in.getKind() == Tree.Kind.INTERFACE || in.getKind() == Tree.Kind.RECORD && !m.contains(Modifier.STATIC);
        return !fixed || !m.contains(Modifier.STATIC) && in.getKind() != Tree.Kind.INTERFACE && holdsMore(field.getType());
    }

    /** By its name, a collection, an array, or one of the classes that wrap a changing value. */
    private static boolean holdsMore(Tree type) {
        return type instanceof ArrayTypeTree
            || name(type).matches(".*(Map|Table|List|Set|Collection|Deque|Queue|Stack|Vector|Builder|Buffer|Adder|Accumulator)|Atomic.*|Properties");
    }

    /** Map for java.util.Map<Long, Order>. */
    private static String name(Tree t) {
        return switch (t) {
            case null -> "";
            case ParameterizedTypeTree p -> name(p.getType());
            case AnnotatedTypeTree a -> name(a.getUnderlyingType());
            case MemberSelectTree s -> s.getIdentifier().toString();
            case IdentifierTree i -> i.getName().toString();
            default -> "";
        };
    }

    // ---------------------------------------------------------------- places that set a state

    /**
     * Assignments to anything declared as an OrderState, and states handed to a method or constructor that isn't
     * comparing them. SENT is where every order starts, so it doesn't count, and neither does what a constructor stores.
     */
    private static long storing(List<CompilationUnitTree> code) {
        Set<String> states = new HashSet<>();
        for (CompilationUnitTree unit : code) new TreePathScanner<Void, Void>() {
            @Override public Void visitVariable(VariableTree v, Void p) {
                if (name(v.getType()).equals("OrderState")) states.add(v.getName().toString());
                return super.visitVariable(v, p);
            }
        }.scan(unit, null);
        long[] n = new long[1];
        for (CompilationUnitTree unit : code) new TreePathScanner<Void, Void>() {
            @Override public Void visitMethod(MethodTree m, Void p) {
                return m.getReturnType() == null ? null : super.visitMethod(m, p); // a constructor
            }
            @Override public Void visitAssignment(AssignmentTree a, Void p) {
                if (states.contains(name(a.getVariable())) && !name(a.getExpression()).equals("SENT")) n[0]++;
                return super.visitAssignment(a, p);
            }
            @Override public Void visitMethodInvocation(MethodInvocationTree c, Void p) {
                if (!name(c.getMethodSelect()).matches("equals|compareTo|contains|of|range|complementOf|println|print")) given(c.getArguments());
                return super.visitMethodInvocation(c, p);
            }
            @Override public Void visitNewClass(NewClassTree c, Void p) {
                given(c.getArguments());
                return super.visitNewClass(c, p);
            }
            private void given(List<? extends ExpressionTree> values) {
                for (ExpressionTree v : values) if (name(v).matches("ACCEPTED|PARTLY_FILLED|FILLED|CANCELLED|REJECTED")) n[0]++;
            }
        }.scan(unit, null);
        return n[0];
    }
}
