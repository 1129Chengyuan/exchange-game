package exchange.levels.s5;

import com.sun.source.tree.*;
import com.sun.source.util.TreePathScanner;
import desk.MarketState;
import desk.Strategy;
import exchange.core.Count;
import exchange.core.Extra;
import exchange.core.Extra.Goal;
import java.util.List;
import java.util.function.Predicate;
import javax.lang.model.element.Modifier;

public final class Extras {
    public static final List<Extra> ALL = List.of(
        new Extra(new EvenPieces(),
            new Goal("record", "Make it a record", Extras::ownFields, 0, "field", "fields",
                "Write no fields yourself. The lot size is set once and never changes, so `Steady` can be a record: Java then writes the field and the main constructor for you.",
                List.of("Records", "Interfaces"),
                List.of("The values of a record go in parentheses after its name, such as `record Greeter(String word)`. They become its fields, and nobody can change them.",
                    "A record can keep a promise like any class. `implements Strategy` goes after the parentheses, and `next` stays as it is.",
                    "Delete the field and the constructor that takes `lot`. Keep `public Steady() { this(1); }`, because a record can have extra constructors that call the main one.")),
            new Goal("round-up", "Let Java round up", Count.trees(Extras::divides), 0, "division", "divisions",
                "Don't write `/` or `%` anywhere. Java's `Math` class already has a method that divides and rounds up, and it can't overflow on big numbers the way `a + b - 1` can.",
                List.of("Numbers"),
                List.of("Look through the rows about dividing on the Numbers page. One of them rounds up.",
                    "`Math.ceilDiv(7, 2)` is 4, and `Math.ceilDiv(6, 2)` is 3. It takes whole numbers and gives a whole number, so you need no `double` and no cast.",
                    "Count in lots, not shares: divide what's left by `now.minutesLeft() * lot`, round up, and multiply by `lot` again."))),
        new Extra(new FollowVolume(),
            new Goal("own-copy", "Keep your own copy", code -> changedAnswers(), 0, "answer that changes", "answers that change",
                "The game creates two of your `Follow` with equal arrays, then overwrites one of the arrays, and counts how many of 10 answers differ. An array is shared, not copied, when you pass it, so whoever made it can still change it. `final` doesn't prevent that.",
                List.of("Arrays", "Variables and types"),
                List.of("`this.typical = typical;` doesn't copy anything. Your field and the caller's variable are then two names for one array.",
                    "`final` only means that the field always points at the same array. The numbers inside can still change.",
                    "Every array has a method `clone()`, which gives a new array with the same numbers. Call it in the constructor, where the array comes in.")),
            new Goal("no-int-casts", "No silent casts", Count.trees(Extras::cutsBits), 0, "cast to int", "casts to int",
                "Don't write `(int)`. If a `long` is too big, `(int)` gives you a wrong number and says nothing. Java has a method that throws an exception instead, so you find out right away. Casts to `long` are fine.",
                List.of("Numbers", "Exceptions"),
                List.of("The method is in `Math`, takes a `long`, and gives the same number as an `int`. The Numbers page has it.",
                    "`Math.toIntExact(5000L)` is 5000. With 5 billion it throws an `ArithmeticException`.",
                    "Keep the whole calculation in `long`, and convert once, at the end."))),
        new Extra(new BeatTheDesk(),
            new Goal("named-numbers", "Name your numbers", Extras::unnamedNumbers, 0, "number without a name", "numbers without a name",
                "Give every number except 0 and 1 a name, in a `static final` field at the top of a class. Then everything you tune is in one place, and `EAGERNESS` tells a reader more than `0.1`.",
                List.of("Classes", "Variables and types"),
                List.of("A constant looks like `private static final double SPEED = 2.5;`. By custom, its name is in capitals with underscores.",
                    "`static` means there's one for the whole class instead of one for each object. `final` means it can't be assigned again.",
                    "Limits count too. In `Math.clamp(x, 0, 3)`, the 3 needs a name, and the 0 doesn't.")),
            new Goal("only-final", "Only final fields", Extras::changingFields, 0, "field that isn't final", "fields that aren't final",
                "Every field written directly in `Best` must be `final`. Things that change, such as an average, go into small classes of their own, whose fields don't count. Each one then looks after its own numbers, and you can use it twice.",
                List.of("Classes", "Arrays"),
                List.of("A `final` field can hold an object that changes inside: `private final Average price = new Average();`. The field always points at the same object.",
                    "A running average needs its latest value and a way to add a number. That's a class with one or two fields and a short method. It can sit inside `Best` as a `private static class`.",
                    "The first price is special, because there's no average yet. Let the small class notice that by itself, so `Best` doesn't have to.",
                    "The usual volume that's still to come doesn't have to be remembered. `Arrays.stream(typical, now.minute(), typical.length).sum()` works it out."))));

    // ---------------------------------------------------------------- 5-1

    /** Fields of objects written by hand. The values of a record look like fields to the compiler, and a record can't have any others. */
    private static long ownFields(List<CompilationUnitTree> code) {
        return countFields(code, c -> c.getKind() == Tree.Kind.CLASS || c.getKind() == Tree.Kind.ENUM, f -> !f.getModifiers().getFlags().contains(Modifier.STATIC));
    }

    private static boolean divides(Tree t) {
        return switch (t.getKind()) {
            case DIVIDE, REMAINDER, DIVIDE_ASSIGNMENT, REMAINDER_ASSIGNMENT -> true;
            default -> false;
        };
    }

    // ---------------------------------------------------------------- 5-2

    private static boolean cutsBits(Tree t) {
        return t instanceof TypeCastTree c && c.getType() instanceof PrimitiveTypeTree p && switch (p.getPrimitiveTypeKind()) {
            case INT, SHORT, BYTE, CHAR -> true;
            default -> false;
        };
    }

    /** Two equal strategies see the same ten minutes. The array that one of them was given is overwritten first. */
    private static long changedAnswers() throws Throwable {
        int[] usual = {900, 700, 500, 300, 200, 200, 300, 500, 700, 900}, shared = usual.clone();
        Strategy calm = (Strategy) Count.create("Follow", (Object) usual), other = (Strategy) Count.create("Follow", (Object) shared);
        for (int i = 0; i < shared.length; i++) shared[i] = 50 + 400 * i;
        long changed = 0;
        for (int i = 0, done = 0; i < usual.length; i++) {
            MarketState now = new MarketState(i, usual.length, done, 10_000, 2498, 2500, 100_000, 600);
            int right = calm.next(now);
            try {
                if (other.next(now) != right) changed++;
            } catch (RuntimeException e) { changed++; } // the new numbers confused it
            done = Math.clamp((long) done + right, 0, now.target());
        }
        return changed;
    }

    // ---------------------------------------------------------------- 5-3

    private static long changingFields(List<CompilationUnitTree> code) {
        return countFields(code, c -> c.getSimpleName().contentEquals("Best"), f -> !f.getModifiers().getFlags().contains(Modifier.FINAL));
    }

    /** Numbers other than 0 and 1 that aren't part of a constant's value. */
    private static long unnamedNumbers(List<CompilationUnitTree> code) {
        long[] n = new long[1];
        for (CompilationUnitTree unit : code) new TreePathScanner<Void, Void>() {
            @Override public Void visitVariable(VariableTree v, Void x) {
                boolean constant = getCurrentPath().getParentPath().getLeaf() instanceof ClassTree
                    && v.getModifiers().getFlags().containsAll(List.of(Modifier.STATIC, Modifier.FINAL));
                return constant ? null : super.visitVariable(v, x);
            }
            @Override public Void visitLiteral(LiteralTree l, Void x) {
                if (l.getValue() instanceof Number v && v.doubleValue() != 0 && v.doubleValue() != 1) n[0]++;
                return null;
            }
        }.scan(unit, null);
        return n[0];
    }

    // ---------------------------------------------------------------- shared

    private static long countFields(List<CompilationUnitTree> code, Predicate<ClassTree> in, Predicate<VariableTree> which) {
        long[] n = new long[1];
        for (CompilationUnitTree unit : code) new TreePathScanner<Void, Void>() {
            @Override public Void visitClass(ClassTree c, Void x) {
                if (in.test(c)) for (Tree m : c.getMembers()) if (m instanceof VariableTree f && !enumValue(c, f) && which.test(f)) n[0]++;
                return super.visitClass(c, x);
            }
        }.scan(unit, null);
        return n[0];
    }

    /** RED in {@code enum Color { RED }} is a field to the compiler. */
    private static boolean enumValue(ClassTree c, VariableTree f) {
        return c.getKind() == Tree.Kind.ENUM && f.getType() != null && f.getType().toString().equals(c.getSimpleName().toString());
    }
}
