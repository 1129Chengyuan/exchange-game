package exchange.levels.s4;

import com.sun.source.tree.ArrayAccessTree;
import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.CompoundAssignmentTree;
import com.sun.source.tree.ExpressionTree;
import com.sun.source.tree.MemberSelectTree;
import com.sun.source.tree.MethodInvocationTree;
import com.sun.source.tree.ParenthesizedTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.UnaryTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreeScanner;
import exchange.core.Count;
import exchange.core.Extra;
import exchange.core.Extra.Goal;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import javax.lang.model.element.Modifier;

public final class Extras {
    public static final List<Extra> ALL = List.of(
        new Extra(new FastRouter(),
            new Goal("no-change", "Objects that never change", Extras::changing, 0, "thing that can change", "things that can change",
                "Each field that isn't `final` counts, and so does each line that writes into an array. Changing an object while it's in a `PriorityQueue` breaks the queue's order without any error, and an object that can't change can't cause that.",
                List.of("Records", "Classes", "PriorityQueue"),
                List.of("Write `final` in front of every field and compile. The errors show which ones really change, probably only how far you've got in an exchange's book. The variables inside a method don't count.",
                    "A record's fields are always final. `private record Cursor(VenueBook book, Side side, int place, int next)` holds everything, and it can have methods such as `cost()`.",
                    "Moving on makes a new one: `Cursor moved() { return new Cursor(book, side, place, next + 1); }`. Take the old one out with `poll()`, and `offer` the new one unless its book has ended."))),
        new Extra(new Unreliable(),
            new Goal("no-missing", "Never ask if it's there", Count.trees(Extras::asksIfThere), 0, "check", "checks",
                "Don't write `null` or call `containsKey` anywhere. `Map` has methods that say what to use when a key is missing, so you look it up once and can't forget the check.",
                List.of("HashMap", "ArrayDeque"),
                List.of("There are two cases. `result` wants a new queue to be stored if there is none. `route` only wants to look, and shouldn't store anything.",
                    "`computeIfAbsent` is for the first case, and always gives you a queue to add to. `getOrDefault` is for the second: its second argument is what you get when the key is missing.",
                    "The default can be an empty queue. Looping over it does nothing, so `asked` stays 0. That's how you know there are no results yet, and you have to handle it before you divide."))),
        new Extra(new Outages(),
            new Goal("small", "Small classes", Extras::mostFields, 4, "field in your largest class", "fields in your largest class",
                "No class may have more than 4 fields. The parts of a `record` count, and anything `static` doesn't. A class with many fields is often two things in one, and smaller classes are easier to change and test.",
                List.of("Classes", "Records", "HashMap"),
                List.of("The side, the limit, and the shares that need a place always start together, in `route`. That makes them one thing: a small class for the current order, and one field in `Router`.",
                    "Whether an exchange is down and its last results are both about one exchange. A class can hold both, and then one `Map` from name to that class replaces a map and a set.",
                    "Move the methods along with the fields. How many shares to count on needs only one exchange's results, so it fits in the exchange's class.",
                    "Does the class for your place in a book copy the name, the fee, and the prices? Keep the `VenueBook` itself, and ask it for them."))));

    // ---------------------------------------------------------------- 4-1

    /** Fields that aren't final, and lines that write into an array. Fields of an interface are always final. */
    private static long changing(List<CompilationUnitTree> code) throws Throwable {
        long[] n = {Count.trees(Extras::writesArray).of(code)};
        for (CompilationUnitTree unit : code) new TreeScanner<Void, Void>() {
            @Override public Void visitClass(ClassTree c, Void v) {
                if (c.getKind() != Tree.Kind.INTERFACE) n[0] += fields(c).filter(f -> !f.getModifiers().getFlags().contains(Modifier.FINAL)).count();
                return super.visitClass(c, v);
            }
        }.scan(unit, null);
        return n[0];
    }

    private static boolean writesArray(Tree t) {
        return switch (t) {
            case AssignmentTree a -> inArray(a.getVariable());
            case CompoundAssignmentTree a -> inArray(a.getVariable());
            case UnaryTree u -> CHANGE_BY_ONE.contains(u.getKind()) && inArray(u.getExpression());
            default -> false;
        };
    }

    private static final Set<Tree.Kind> CHANGE_BY_ONE = Set.of(Tree.Kind.PREFIX_INCREMENT, Tree.Kind.PREFIX_DECREMENT, Tree.Kind.POSTFIX_INCREMENT, Tree.Kind.POSTFIX_DECREMENT);

    private static boolean inArray(ExpressionTree e) {
        return e instanceof ArrayAccessTree || e instanceof ParenthesizedTree p && inArray(p.getExpression());
    }

    /** The parts of a record are fields too. */
    private static Stream<VariableTree> fields(ClassTree c) {
        return c.getMembers().stream().filter(VariableTree.class::isInstance).map(VariableTree.class::cast);
    }

    // ---------------------------------------------------------------- 4-3

    private static boolean asksIfThere(Tree t) {
        return t.getKind() == Tree.Kind.NULL_LITERAL
            || t instanceof MethodInvocationTree m && m.getMethodSelect() instanceof MemberSelectTree s && s.getIdentifier().contentEquals("containsKey");
    }

    // ---------------------------------------------------------------- 4-4

    /** The number of fields in the class that has the most. */
    private static long mostFields(List<CompilationUnitTree> code) {
        long[] most = new long[1];
        for (CompilationUnitTree unit : code) new TreeScanner<Void, Void>() {
            @Override public Void visitClass(ClassTree c, Void v) {
                most[0] = Math.max(most[0], fields(c).filter(f -> !f.getModifiers().getFlags().contains(Modifier.STATIC)).count());
                return super.visitClass(c, v);
            }
        }.scan(unit, null);
        return most[0];
    }
}
