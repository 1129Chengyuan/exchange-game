package exchange.levels.v4;

import com.sun.source.tree.*;
import desk.*;
import exchange.core.Count;
import exchange.core.Extra;
import exchange.core.Extra.Goal;
import java.util.List;
import javax.lang.model.element.Modifier;

public final class Extras {
    public static final List<Extra> ALL = List.of(
        new Extra(new InVolatility(),
            new Goal("share", "Share the answer", Extras::nothing, 0, "byte when nothing happens", "bytes when nothing happens",
                "Calling `next` when the answer is `Nothing` must create 0 bytes of new objects. A record never changes, so everyone can be given the same one. This answer comes again and again while a price stands still.",
                List.of("Creating objects", "Classes", "Records"),
                List.of("How many different `Nothing` objects does a program need? They have no values, so one is like any other.",
                    "A `static final` field is made once, when the class is first used: `private static final OrderAction NOTHING = new OrderAction.Nothing();`.",
                    "Return that field everywhere. If there are still bytes left, look for a `new` or a for-each loop that runs before the answer is known.")),
            new Goal("no-boxes", "No boxed numbers", Extras::change, 16, "byte for each change", "bytes for each change",
                "A `next` that answers `Change` may create 16 bytes, which is the `Change` itself. Java's collections can't hold a plain `long`, so each number you add to a `Deque<Long>` becomes an object of its own, called a boxed number. An array holds the numbers themselves.",
                List.of("Arrays", "Creating objects", "Numbers"),
                List.of("No more than `maxPerSecond` messages are ever recent. So you only need to remember that many times, and the number never changes: `new long[maxPerSecond]`.",
                    "Keep a counter of all messages. `times[count % times.length] = millis; count++;` always writes over the oldest one.",
                    "To find how many are recent, go through the array and count those with `millis - times[i] < 1000`. Their order doesn't matter.",
                    "A new array is full of zeros, which look like messages sent at 0 ms. Fill it with -1000 in the constructor. `Long.MIN_VALUE` doesn't work, because `millis - Long.MIN_VALUE` overflows and comes out negative."))),
        new Extra(new BuyingVega(),
            new Goal("one-loop", "One loop at most", Count.LOOPS, 1, "loop", "loops",
                "At most one `for`, `while`, or `do` in the whole class. Adding up, grouping, filtering, and sorting are what streams are good at. Choosing how much to buy depends on what you chose before, so that's the loop to keep.",
                List.of("Streams", "Comparator", "Lambdas"),
                List.of("Which of your loops only collect or add up? Each of those can become a stream. Make a list of offers for all allowed contracts first, and the others can start from it.",
                    "A total: `offers.stream().mapToDouble(o -> owned(o.contract()) * o.vega()).sum()`.",
                    "A total for each expiry: `collect(Collectors.groupingBy(o -> o.contract().expiry(), HashMap::new, Collectors.summingDouble(...)))`. It needs `import java.util.stream.*;`.",
                    "The offers to go through: `filter` those you may buy, then `sorted(Comparator.comparingDouble(Offer::volatility))`. Equal ones keep their order.")),
            new Goal("no-null", "No null", Count.NULLS, 0, "null", "nulls",
                "Don't write `null` anywhere. `quotes.quote` can return it, so turn its answer into an `Optional` right where you get it. The rest of the class then has only one kind of \"nobody sells this\".",
                List.of("Optional"),
                List.of("`Optional.ofNullable(quotes.quote(contract))` is empty if the contract isn't listed.",
                    "An ask of 0 means the same as no quote. Add `.filter(q -> q.ask() > 0)`, and both cases are the same empty `Optional`.",
                    "`quote.map(q -> model.volatility(contract, sharePrice, q.ask())).orElse(limit)` is the rule from the brief in one line. The ask and the size work the same way, with 0 at the end."))),
        new Extra(new WhereFrom(),
            new Goal("final", "Nothing changes", Extras::changing, 0, "field that can change", "fields that can change",
                "Every field of your classes has to be `final`. A record's fields always are, and constants count as final too. Objects that never change are easier to trust: nobody can be halfway through updating one, and no other code can change it while you use it.",
                List.of("Records", "HashMap", "Variables and types"),
                List.of("Some fields may only need the word `final` in front, if they're set once in the constructor. A `final` map can still get new entries.",
                    "What about a small class that adds up the trades of one contract? Make it a record, with a method `plus` that returns a new one, just like `Causes`.",
                    "`traded.merge(contract, new Traded(change, paid), Traded::plus);` stores the first one and adds later ones to it.")),
            new Goal("no-loops", "No loops", Count.LOOPS, 0, "loop", "loops",
                "No `for`, `while`, or `do` anywhere. `byStock` and `surprises` each go through all contracts once, and a stream says what should come out in the same words as the brief.",
                List.of("Streams", "Comparator", "Records"),
                List.of("`byStock` is one chain that ends in `collect(Collectors.toMap(...))`. It needs `import java.util.stream.*;`.",
                    "`Collectors.toMap` takes four things: the key, the value, what to do when a key comes twice, and which map to make. Here the last two are `Causes::plus` and `TreeMap::new`.",
                    "For `surprises`, first `map` each contract to a small record with the contract and its distance from 0. Then `filter`, `sorted`, and `map` back to the contract.",
                    "`sorted(Comparator.comparingDouble(Surprise::distance).reversed().thenComparing(Surprise::contract, ORDER))` puts the furthest first and uses your order of contracts for ties."))));

    /** An option that costs a tenth of the share price at a volatility of 25. It makes no objects, so only the player's count. */
    private static final Model SIMPLE = new Model() {
        @Override public int price(Contract c, int spot, double vol) { return (int) Math.round(spot / 10.0 + vol - 25); }
        @Override public Greeks greeks(Contract c, int spot, double vol) { return Greeks.ZERO; }
        @Override public double volatility(Contract c, int spot, int price) { return price - spot / 10.0 + 25; }
    };

    private static Object order() throws Throwable {
        return Count.create("VolatilityOrder", new Contract("ACME", 30, 10000, Right.CALL), Side.BUY, 1000, 25.0, SIMPLE, 3, 3);
    }

    /** The order already waits at the right price. */
    private static long nothing(Object code) throws Throwable {
        Object order = order();
        var next = Count.method(order, "next", int.class, long.class);
        Object first = (Object) next.invokeExact(order, 10000, 5000L);
        return Count.bytes(20, 41, i -> { Object action = (Object) next.invokeExact(order, 10000, 6000L + i * 10L); });
    }

    /** The shares rise, and no message is recent. */
    private static long change(Object code) throws Throwable {
        Object order = order();
        var next = Count.method(order, "next", int.class, long.class);
        Object first = (Object) next.invokeExact(order, 10000, 5000L);
        return Count.bytes(20, 41, i -> { Object action = (Object) next.invokeExact(order, 10100 + i * 100, 7000L + i * 2000L); });
    }

    private static long changing(List<CompilationUnitTree> code) throws Throwable {
        long[] n = new long[1];
        Count.trees(t -> {
            // What an interface declares is always final.
            if (t instanceof ClassTree c && c.getKind() != Tree.Kind.INTERFACE) n[0] += c.getMembers().stream()
                .filter(m -> m instanceof VariableTree v && !v.getModifiers().getFlags().contains(Modifier.FINAL) && !constant(c, v)).count();
            return false;
        }).of(code);
        return n[0];
    }

    /** One of an enum's values. The compiler writes them as fields. */
    private static boolean constant(ClassTree c, VariableTree v) {
        return c.getKind() == Tree.Kind.ENUM && v.getType() instanceof IdentifierTree i && i.getName().equals(c.getSimpleName()) && v.getModifiers().getFlags().contains(Modifier.STATIC);
    }
}
