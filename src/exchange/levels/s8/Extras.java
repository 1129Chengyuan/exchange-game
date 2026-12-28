package exchange.levels.s8;

import com.sun.source.tree.AssignmentTree;
import com.sun.source.tree.BlockTree;
import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.CompoundAssignmentTree;
import com.sun.source.tree.EmptyStatementTree;
import com.sun.source.tree.EnhancedForLoopTree;
import com.sun.source.tree.ForLoopTree;
import com.sun.source.tree.LambdaExpressionTree;
import com.sun.source.tree.MethodTree;
import com.sun.source.tree.StatementTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.UnaryTree;
import com.sun.source.tree.VariableTree;
import com.sun.source.util.TreePathScanner;
import exchange.core.Count;
import exchange.core.Extra;
import exchange.core.Extra.Goal;
import java.util.List;

public final class Extras {
    public static final List<Extra> ALL = List.of(
        new Extra(new OpeningDay(),
            new Goal("set-once", "Set it once", Extras::changes, 1, "change", "changes",
                "Give every variable its value once. Each later `=`, `+=`, or `++` is a change, and only the next order id needs one. Constructors don't count, and neither does adding to a list or a map. A value that never changes can't be wrong halfway, and streams can work it out in one go.",
                List.of("Streams", "TreeMap", "Optional"),
                List.of("The highest bid needs no running maximum: `mapToInt(MarketView::bestBid).max().orElse(0)` on a stream of the views.",
                    "For the ask you need the lowest price and all shares at that price. Think of a sorted map from price to shares, for all exchanges together. Its first key is the ask.",
                    "`flatMap` turns a stream of views into one stream of their price levels: `views.values().stream().flatMap(v -> v.depth(Side.SELL, 1).stream())`.",
                    "`Collectors.groupingBy(PriceLevel::price, TreeMap::new, Collectors.summingInt(PriceLevel::shares))` makes the sorted map. Check `isEmpty()` before you call `firstKey()`."))),
        new Extra(new BadDay(),
            new Goal("one-map", "One map", Extras::collections, 1, "collection in a field", "collections in fields",
                "Keep at most one map, list, set, or array in your fields. Fees, views, and what's down are all about an exchange, so put them in a small class of your own. Then they can't get out of step, and one lookup gets you everything.",
                List.of("Classes", "LinkedHashMap", "Streams"),
                List.of("Write a small class inside `ExecutionSystem`, such as `private static class Venue`, with the name, the fee, the `MarketView`, and whether it's up.",
                    "Then a single `Map<String, Venue>` is enough. Fill it in the constructor from `fees`, and don't keep `fees` itself.",
                    "A record can't have a field that changes. A normal class can: `boolean up = true;`. Then `onDown` is `venues.get(name).up = false`, plus telling the router.",
                    "With `venues.values()` you can loop over whole exchanges, and skip those that aren't up."))),
        new Extra(new CrashDay(),
            new Goal("no-null", "No null", Count.NULLS, 0, "null", "nulls",
                "Don't write `null` anywhere. If a system can run without a journal, don't keep a `null` and check for it each time. Give it something to call that does nothing. In Java you can keep a function in a field.",
                List.of("Lambdas", "Classes", "Exceptions"),
                List.of("What does the system need from a journal while it runs? Only a way to write one line. That's a `Consumer<String>`, and you call it with `accept`.",
                    "Without a journal, the function is `line -> {}`: it takes the line and does nothing. The public constructor can pass that on with `this(...)`.",
                    "`start` passes a lambda that calls `append`. A `Consumer` can't throw an `IOException`, so catch it in a small static method and throw an `UncheckedIOException`.")),
            new Goal("small", "Short methods", Extras::longest, 10, "statement in your longest method", "statements in your longest method",
                "No method longer than 10 statements. A statement is a line ending in `;`, or an `if` or a loop. Constructors don't count. A short method with a good name does one job, so you can read and check it alone.",
                List.of("Removing repetition", "Methods", "Streams"),
                List.of("`onMinute` does two jobs: it decides how many shares to buy, and it sends orders for them. The second can be its own method.",
                    "Sending one slice is a job too: make the order, ask the gate, write it down, tell the tracker.",
                    "When you work out the best bid and ask, each of them can have its own method that returns one number.",
                    "The compiler doesn't care how methods are ordered. Put the public one first, and the ones it calls below it."))));

    /** Values given to something that already had one, outside constructors and the blocks that set up a class. */
    private static long changes(List<CompilationUnitTree> code) {
        long[] n = new long[1];
        for (CompilationUnitTree unit : code) new TreePathScanner<Void, Void>() {
            private boolean settingUp;

            @Override public Void visitMethod(MethodTree m, Void v) {
                boolean outer = settingUp;
                settingUp = m.getReturnType() == null;
                super.visitMethod(m, v);
                settingUp = outer;
                return null;
            }
            @Override public Void visitBlock(BlockTree b, Void v) {
                boolean outer = settingUp;
                if (getCurrentPath().getParentPath().getLeaf() instanceof ClassTree) settingUp = true;
                super.visitBlock(b, v);
                settingUp = outer;
                return null;
            }
            @Override public Void visitAssignment(AssignmentTree a, Void v) { return change(super.visitAssignment(a, v)); }
            @Override public Void visitCompoundAssignment(CompoundAssignmentTree a, Void v) { return change(super.visitCompoundAssignment(a, v)); }
            @Override public Void visitUnary(UnaryTree u, Void v) {
                super.visitUnary(u, v);
                return switch (u.getKind()) {
                    case PREFIX_INCREMENT, PREFIX_DECREMENT, POSTFIX_INCREMENT, POSTFIX_DECREMENT -> change(null);
                    default -> null;
                };
            }
            /** The = in an annotation, such as @SuppressWarnings(value = "x"), changes nothing. */
            private Void change(Void v) {
                if (!settingUp && !(getCurrentPath().getParentPath().getLeaf() instanceof com.sun.source.tree.AnnotationTree)) n[0]++;
                return v;
            }
        }.scan(unit, null);
        return n[0];
    }

    /** Fields that hold many things, in all of the player's classes. */
    private static long collections(List<CompilationUnitTree> code) {
        long[] n = new long[1];
        for (CompilationUnitTree unit : code) new TreePathScanner<Void, Void>() {
            @Override public Void visitVariable(VariableTree f, Void v) {
                if (getCurrentPath().getParentPath().getLeaf() instanceof ClassTree && f.getType() != null) {
                    String type = f.getType().toString(), plain = type.replaceAll("<.*>", "");
                    if (plain.endsWith("[]") || plain.matches("(.*\\.)?\\w*(Map|List|Set|Deque|Queue|Collection|Stack|Vector|Hashtable|Properties)")) n[0]++;
                }
                return super.visitVariable(f, v);
            }
        }.scan(unit, null);
        return n[0];
    }

    /** Statements in the longest method, counted as in {@link Count#STATEMENTS}. Lambdas belong to the method they're in. */
    private static long longest(List<CompilationUnitTree> code) {
        long[] most = new long[1];
        for (CompilationUnitTree unit : code) new TreePathScanner<Void, Void>() {
            private long here;

            /** Also for a method of a class inside a method, which starts a count of its own. */
            @Override public Void visitMethod(MethodTree m, Void v) {
                long outer = here;
                here = 0;
                super.visitMethod(m, v);
                if (m.getReturnType() != null) most[0] = Math.max(most[0], here);
                here = outer;
                return null;
            }
            @Override public Void visitVariable(VariableTree f, Void v) {
                if (!(getCurrentPath().getParentPath().getLeaf() instanceof ClassTree)) return super.visitVariable(f, v);
                long outer = here;
                here = 0; // a lambda kept in a field is as good as a method
                super.visitVariable(f, v);
                most[0] = Math.max(most[0], here);
                here = outer;
                return null;
            }
            @Override public Void scan(Tree t, Void v) {
                if (t instanceof StatementTree s && !(t instanceof BlockTree) && !(t instanceof ClassTree) && !(t instanceof EmptyStatementTree) && counts(s)) here++;
                return super.scan(t, v);
            }
            private boolean counts(StatementTree s) {
                return switch (getCurrentPath() == null ? null : getCurrentPath().getLeaf()) {
                    case null -> false;
                    case ClassTree c -> false;
                    case MethodTree m -> false;
                    case LambdaExpressionTree l -> false;
                    case ForLoopTree f -> f.getStatement() == s;
                    case EnhancedForLoopTree f -> f.getStatement() == s;
                    default -> true;
                };
            }
        }.scan(unit, null);
        return most[0];
    }
}
