package exchange.levels.s6;

import com.sun.source.tree.*;
import com.sun.source.util.TreePathScanner;
import desk.Order;
import desk.Side;
import exchange.core.Count;
import exchange.core.Extra;
import exchange.core.Extra.Goal;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class Extras {
    public static final List<Extra> ALL = List.of(
        new Extra(new RiskLimits(),
            new Goal("light", "No boxed numbers", Extras::letThrough, 0, "byte for each order let through", "bytes for each order let through",
                "An order that's let through must create 0 bytes of new objects. A `Deque<Long>` can't hold a plain `long`, so Java wraps nearly every time you add in a new `Long` object of 24 bytes. A `long[]` holds the numbers themselves.",
                List.of("Creating objects", "Arrays", "Numbers"),
                List.of("You never need more than the last `maxPerSecond` times, so an array of that length, made once in the constructor, is enough.",
                    "Use the array as a circle: when you get to the end, start again at position 0 and replace the oldest time. `count % sent.length` gives the position if `count` is how many orders you've let through.",
                    "The time you're about to replace is from exactly `maxPerSecond` orders ago. If that's less than 1000 ms ago, the limit is reached. You don't have to look at the others.",
                    "Until the array has been filled once, there's nothing to compare with, and the rate limit can't be reached yet."))),
        new Extra(new CrashRecovery(),
            new Goal("take-apart", "Take records apart", Extras::wholeRecords, 0, "type check that keeps the whole record", "type checks that keep the whole record",
                "Wherever you check the type of a report, take its values out in the same step, with a record pattern. `case Report.Fill f`, `instanceof Report.Fill f`, and casts such as `(Report.Fill) report` give you the whole record, so each one counts. With a record pattern you name the values once and need no `f.` in front.",
                List.of("Records", "Interfaces"),
                List.of("After `case`, write the record the way it's declared, with a type and a name for each value: `case Point(int x, int y) -> x + y`.",
                    "The values come in the order the record lists them, and you choose the names. `var` works instead of the types.",
                    "`Report.Accepted` has one value and `Report.Fill` has four, so the cases start with `case Report.Accepted(long id)` and `case Report.Fill(long id, long fillId, int price, int shares)`.")),
            new Goal("words-once", "Write each word once", Extras::repeatedWords, 0, "repeated word", "repeated words",
                "Each word in quotes, such as `\"FILL\"`, may appear only once in your code. One method writes these words and another reads them, and a typo in either breaks recovery without a compile error. With an enum, the compiler checks the names for you.",
                List.of("Enums", "Conditions"),
                List.of("Make an enum with one value for each kind of line. `name()` turns a value into text, and `valueOf` turns the text back.",
                    "`switch (Kind.valueOf(parts[0]))` can then use `case FILL ->`, without quotes.",
                    "`valueOf` already throws an `IllegalArgumentException` for a word it doesn't know."))));

    // ---------------------------------------------------------------- 6-1

    /** What an order that passes every rule leaves behind. Ten are in the last second at any time, and the limit is 50. */
    private static long letThrough(Object code) throws Throwable {
        Object gate = Count.create("RiskGate", 1000, 1_000_000, 10, 50);
        Count.method(gate, "lastPrice", String.class, int.class).invokeExact(gate, (Object) "ACME", 2500);
        var check = Count.method(gate, "check", Order.class, int.class, long.class);
        Order[] orders = new Order[300];
        for (int i = 0; i < orders.length; i++) orders[i] = new Order(i + 1, "Mara", "ACME", Side.BUY, 2500, 100);
        return Count.bytes(100, 200, i -> { Object verdict = (Object) check.invokeExact(gate, (Object) orders[i], 500, 34_200_000L + i * 100L); });
    }

    // ---------------------------------------------------------------- 6-2

    /** Type checks and casts that give the whole object: `case Fill f`, `x instanceof Fill f`, `x instanceof Fill`, and `(Fill) x`. */
    private static long wholeRecords(List<CompilationUnitTree> code) {
        long[] n = new long[1];
        for (CompilationUnitTree unit : code) new TreePathScanner<Void, Void>() {
            /** The names inside a record pattern are patterns too, and those are what we want. */
            @Override public Void visitBindingPattern(BindingPatternTree b, Void x) {
                if (!(getCurrentPath().getParentPath().getLeaf() instanceof DeconstructionPatternTree)) n[0]++;
                return super.visitBindingPattern(b, x);
            }
            @Override public Void visitInstanceOf(InstanceOfTree i, Void x) {
                if (i.getPattern() == null) n[0]++;
                return super.visitInstanceOf(i, x);
            }
            @Override public Void visitTypeCast(TypeCastTree c, Void x) {
                if (!(c.getType() instanceof PrimitiveTypeTree)) n[0]++;
                return super.visitTypeCast(c, x);
            }
        }.scan(unit, null);
        return n[0];
    }

    /** Words in quotes that were already there. "FILL", "FILL\t", and "FILL\t%d" all hold the word FILL. A text with spaces in it is one word. */
    private static long repeatedWords(List<CompilationUnitTree> code) {
        Set<String> seen = new HashSet<>();
        long[] n = new long[1];
        for (CompilationUnitTree unit : code) new TreePathScanner<Void, Void>() {
            @Override public Void visitLiteral(LiteralTree l, Void x) {
                if (l.getValue() instanceof String s)
                    for (String word : s.replaceAll("%[-0-9.,]*[a-zA-Z]", "\t").split("[^\\p{L}_ ]+"))
                        if (!word.isBlank() && !seen.add(word.strip())) n[0]++;
                return null;
            }
        }.scan(unit, null);
        return n[0];
    }
}
