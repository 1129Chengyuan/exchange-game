package exchange.levels.v2;

import static exchange.levels.v2.Parts.*;

import com.sun.source.tree.*;
import desk.*;
import exchange.core.Count;
import exchange.core.Extra;
import exchange.core.Extra.Goal;
import java.util.List;
import java.util.Set;

public final class Extras {
    /** Counting with a number: a for loop that starts one, reading an array by position, and IntStream.range. */
    private static final Count POSITIONS = Count.trees(t ->
        t instanceof ForLoopTree f && f.getInitializer().stream().anyMatch(s -> s instanceof VariableTree v && v.getType() instanceof PrimitiveTypeTree)
        || t instanceof ArrayAccessTree
        || t instanceof MethodInvocationTree m && Set.of("range", "rangeClosed").contains(called(m)));

    private static final Set<String> NULL_CHECKS = Set.of("isNull", "nonNull");
    /** The word itself, and the methods that check for it without writing it. */
    private static final Count NULLS = Count.trees(t -> t.getKind() == Tree.Kind.NULL_LITERAL
        || t instanceof MethodInvocationTree m && NULL_CHECKS.contains(called(m))
        || t instanceof MemberReferenceTree r && NULL_CHECKS.contains(r.getName().toString()));

    public static final List<Extra> ALL = List.of(
        new Extra(new OnePrice(),
            new Goal("one-look", "Look once", Extras::lookups, 4, "lookup", "lookups",
                "One call of `affordable` for a package with 4 legs may call `quotes.quote` at most 4 times, once for each leg. The market can move between two lookups, and then the cost and the size would come from different quotes.",
                List.of("Methods", "Records"),
                List.of("`cost` and `available` each look up every leg. Find a way to get both answers from one walk over the legs.",
                    "A method can only return one thing, but that can be a small record: `private record Deal(int cost, int packages) {}`.",
                    "Write one private method that looks up each leg once and returns a `Deal`, or `null` if a leg can't trade now. Then `cost`, `available`, and `affordable` each need only a line or two."))),
        new Extra(new LegByLeg(),
            new Goal("no-index", "No index numbers", POSITIONS, 0, "use of an index", "uses of an index",
                "Don't use a leg's number anywhere. Each `for (int i = ...)`, each `[i]`, and each `IntStream.range` counts as one. Keep what belongs to a leg together in an object, so that two lists can't get out of step.",
                List.of("Classes", "Streams", "Loops"),
                List.of("The number `i` is only there to connect a leg with its count. A small class can hold both: `private static class Part { final Leg leg; int has; ... }`.",
                    "Make a `List<Part>` in the constructor. The map of open orders can go from order id straight to the `Part`.",
                    "Give `Part` the methods that need only one leg, such as `int complete() { return has / leg.ratio(); }`.",
                    "Then the smallest over all legs is `parts.stream().mapToInt(Part::complete).min().orElse(0)`. For the hardest leg, `min` with a comparator keeps the first of equals, which is what you need."))),
        new Extra(new MissingLeg(),
            new Goal("no-null", "No null", NULLS, 0, "null", "nulls",
                "Don't write `null` anywhere in `LegWorker`, and don't use `Objects.isNull` or `nonNull` instead. A way out that's impossible becomes an empty `Optional`, and then choosing the best one takes a single line.",
                List.of("Optional", "Streams", "Records"),
                List.of("`quotes.quote(contract)` can still give you `null`. `Optional.ofNullable(...)` turns that into an empty `Optional` right away, and `map` and `filter` can then get a price above 0 out of it.",
                    "Put each way out in a record that holds its result and what to trade. One method can return an `Optional` of it, for finish and for undo.",
                    "`Stream.of(finish, undo).flatMap(Optional::stream)` leaves out the empty ones. It needs `import java.util.stream.*;` at the top.",
                    "End it with `.max(Comparator.comparingLong(...))`. On a tie, `max` keeps the first, so put finish first. If both are impossible, the answer is empty. That's all three rules."))));

    private static String called(MethodInvocationTree m) {
        return switch (m.getMethodSelect()) {
            case MemberSelectTree s -> s.getIdentifier().toString();
            case IdentifierTree i -> i.getName().toString();
            default -> "";
        };
    }

    /** How often `affordable` asks for a quote, for a package with four legs that can trade within its limit. */
    private static long lookups(Object code) throws Throwable {
        long[] n = new long[1];
        Quotes market = c -> { n[0]++; return new OptionQuote(c, 100, 50, 110, 50); };
        Object pricer = Count.create("PackagePricer", market);
        var affordable = Count.method(pricer, "affordable", OptionPackage.class);
        var wanted = new OptionPackage(List.of(buy(call(9, 9500), 1), sell(call(9, 10000), 2), buy(call(9, 10500), 1), sell(put(9, 9500), 1)), 5, 1000);
        n[0] = 0; // a constructor may ask too
        int packages = (int) affordable.invokeExact(pricer, (Object) wanted);
        return n[0];
    }
}
