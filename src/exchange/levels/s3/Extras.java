package exchange.levels.s3;

import com.sun.source.tree.BinaryTree;
import com.sun.source.tree.CaseTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.IdentifierTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.ParenthesizedTree;
import com.sun.source.tree.SwitchExpressionTree;
import com.sun.source.tree.SwitchTree;
import com.sun.source.tree.Tree;
import exchange.core.Count;
import exchange.core.Extra;
import exchange.core.Extra.Goal;
import java.lang.invoke.MethodHandle;
import java.util.List;

public final class Extras {
    public static final List<Extra> ALL = List.of(
        new Extra(new LivePrices(),
            new Goal("no-sides", "Look up the side", Count.trees(Extras::asksSide), 0, "check of a side", "checks of a side",
                "Never compare anything with `Side.BUY` or `Side.SELL`, and never `switch` on a side. Keep both halves of the book in one map with the side as the key, so Java finds the right half and you can't mix them up.",
                List.of("Enums", "TreeMap", "HashMap"),
                List.of("An `if` on the side chooses between two maps. A map from a side to its half of the book makes the same choice with `get`.",
                    "`EnumMap` is Java's map for enum keys. Its type here is `Map<Side, TreeMap<Integer, Integer>>`, and you create it with `new EnumMap<>(Side.class)`.",
                    "Fill it once, in the constructor: `Side.BUY` gets a `TreeMap` with `Comparator.reverseOrder()`, and `Side.SELL` gets a normal one. After that, `books.get(update.side())` is all you need.")),
            new Goal("one-loop", "One loop left", Count.LOOPS, 1, "loop", "loops",
                "At most one `for`, `while`, or `do` in the whole class. Catching up with kept updates needs a real one. Loading a side and answering `depth` do the same thing to every element, and `forEach` and streams do that for you.",
                List.of("Streams", "Loops", "TreeMap"),
                List.of("Both sides of a snapshot load the same way, so one method can do it for either. Inside, `levels.forEach(...)` takes a lambda that puts one level into the map.",
                    "A map has no `stream()`, but its `entrySet()` does. A `TreeMap` hands out its entries in its own order, so the best price comes first.",
                    "`limit(levels)` stops after that many, and it's fine if there are fewer. Then `map` turns each entry into a `PriceLevel`, and `toList()` ends the chain."))),
        new Extra(new LastMinute(),
            new Goal("light", "Leave no garbage", Extras::busyTape, 0, "byte for each trade", "bytes for each trade",
                "On a busy tape, one `trade` and both questions must create 0 bytes of new objects. Java has to clean up every object, and arrays of plain numbers can hold the same facts and be used again.",
                List.of("Arrays", "Creating objects", "ArrayDeque"),
                List.of("A `Print` is a new object for every trade. Three arrays can hold the same numbers: a `long[]` for the times, and an `int[]` each for prices and shares. Trade number `i` is at position `i` in all three.",
                    "Remember where the oldest trade is and how many there are. Dropping the oldest moves the start one place on and creates nothing.",
                    "Use the array as a circle, like `ArrayDeque` does inside. The next free place is `(first + count) % times.length`, and moving on is `first = (first + 1) % times.length`.",
                    "When `count == times.length`, the arrays are full. Make new ones twice as long and copy the trades over, oldest first, so that `first` is 0 again. This happens so rarely that it doesn't count here."))));

    // ---------------------------------------------------------------- 3-1

    /** A comparison with BUY or SELL, or a switch that has them as cases. */
    private static boolean asksSide(Tree t) {
        return switch (t) {
            case BinaryTree b when b.getKind() == Tree.Kind.EQUAL_TO || b.getKind() == Tree.Kind.NOT_EQUAL_TO -> isSide(b.getLeftOperand()) || isSide(b.getRightOperand());
            case MethodInvocationTree m when m.getMethodSelect() instanceof MemberSelectTree s && s.getIdentifier().contentEquals("equals") ->
                isSide(s.getExpression()) || m.getArguments().stream().anyMatch(Extras::isSide);
            case SwitchTree s -> hasSide(s.getCases());
            case SwitchExpressionTree s -> hasSide(s.getCases());
            default -> false;
        };
    }

    private static boolean hasSide(List<? extends CaseTree> cases) {
        return cases.stream().flatMap(c -> c.getExpressions().stream()).anyMatch(Extras::isSide);
    }

    /** Side.BUY, or BUY alone, as in a case or after a static import. */
    private static boolean isSide(ExpressionTree e) {
        String name = switch (e) {
            case ParenthesizedTree p -> isSide(p.getExpression()) ? "BUY" : "";
            case MemberSelectTree m -> m.getIdentifier().toString();
            case IdentifierTree i -> i.getName().toString();
            default -> "";
        };
        return name.equals("BUY") || name.equals("SELL");
    }

    // ---------------------------------------------------------------- 3-2

    /** What a trade and two questions leave behind when every new trade pushes an old one out. */
    private static long busyTape(Object code) throws Throwable {
        Object tape = Count.create("Tape");
        MethodHandle trade = Count.method(tape, "trade", long.class, int.class, int.class);
        MethodHandle record = trade.asType(trade.type().changeReturnType(void.class)); // the level lets it return something
        var volume = Count.method(tape, "volume", long.class);
        var average = Count.method(tape, "averagePrice", long.class);
        int busy = 1000;
        long apart = 60_000 / busy;
        // Two full minutes first, so that the tape has stopped growing.
        Count.Step step = i -> {
            long now = i * apart;
            record.invokeExact(tape, now, 2500 + i % 7, 100);
            long shares = (long) volume.invokeExact(tape, now);
            double price = (double) average.invokeExact(tape, now);
        };
        return Count.bytes(2 * busy, 400, step);
    }
}
