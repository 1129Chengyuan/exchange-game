package exchange.core;

import com.sun.source.tree.*;
import com.sun.source.util.TreePathScanner;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/** Small tests for one method at a time, for "Compile and test". They never decide whether a level is passed: a full run does. */
public final class Cases {
    private Cases() {}

    /** `method` is what it tests. Each case starts from a new object, and stops at the first answer that's wrong. */
    public record Case(String method, String name, Body body) {}

    public interface Body { void run(Log log) throws Exception; }

    /** The calls one case has made so far. */
    public static final class Log {
        final List<Object> calls = new ArrayList<>();
        private final String method;
        private final Set<String> unwritten;
        private String missing = "";
        private boolean reached;
        String state = "ok", now = "";

        Log(String method, Set<String> unwritten) { this.method = method; this.unwritten = unwritten; }

        /** Makes a call and compares the answer. Returns false if the case should stop. */
        public boolean call(String called, String text, java.util.concurrent.Callable<Object> yours, Object right) throws Exception {
            return call(called, text, yours, right, x -> x, false);
        }

        /** Makes a call that returns nothing. */
        public void tell(String called, String text, java.util.concurrent.Callable<Object> call) throws Exception { call(called, text, call, null, x -> x, true); }

        /** Compares only `part` of both answers. A method that returns nothing is shown without an answer. */
        boolean call(String called, String text, java.util.concurrent.Callable<Object> yours, Object right, java.util.function.Function<Object, Object> part, boolean nothing) throws Exception {
            now = text;
            if (unwritten.contains(called) && missing.isEmpty()) missing = called;
            reached |= called.equals(method);
            Object got = yours.call();
            Object want = right == null ? null : part.apply(right);
            boolean ok = same(got == null ? null : part.apply(got), want);
            if (nothing) { calls.add(Day.map("call", text, "ok", true)); now = ""; return true; }
            calls.add(ok ? Day.map("call", text, "got", show(got), "ok", true)
                : Day.map("call", text, "got", show(got), "want", show(want), "ok", false));
            now = "";
            if (!ok) state = failed(called);
            return ok;
        }

        /** Numbers with a fraction may differ in the last digits, also inside lists and records. */
        static boolean same(Object a, Object b) {
            if (a instanceof Double x && b instanceof Double y) return Math.abs(x - y) <= 1e-6 * Math.max(1, Math.max(Math.abs(x), Math.abs(y))) || x.equals(y);
            if (a instanceof List<?> x && b instanceof List<?> y) {
                if (x.size() != y.size()) return false;
                for (int i = 0; i < x.size(); i++) if (!same(x.get(i), y.get(i))) return false;
                return true;
            }
            if (a instanceof Map<?, ?> x && b instanceof Map<?, ?> y) return x.keySet().equals(y.keySet()) && x.keySet().stream().allMatch(k -> same(x.get(k), y.get(k)));
            if (a instanceof Record && b instanceof Record && a.getClass() == b.getClass()) try {
                for (var c : a.getClass().getRecordComponents()) if (!same(c.getAccessor().invoke(a), c.getAccessor().invoke(b))) return false;
                return true;
            } catch (ReflectiveOperationException e) { return a.equals(b); }
            return java.util.Objects.equals(a, b);
        }

        /** As Java prints it, but a list with several things gets a line for each, and a very long one is cut. */
        private static String show(Object o) {
            if (!(o instanceof List<?> l) || l.size() < 2 || l.size() < 20 && l.toString().length() < 44) return String.valueOf(o);
            StringBuilder out = new StringBuilder("[");
            for (int i = 0; i < Math.min(l.size(), 6); i++) out.append(i > 0 ? ",\n " : "").append(l.get(i));
            return out.append(l.size() > 6 ? ",\n … and " + (l.size() - 6) + " more]" : "]").toString();
        }

        /** A method that isn't written yet, or that went wrong before the tested one was called, says nothing about the tested one. */
        private String failed(String called) { return !missing.isEmpty() ? "blocked " + missing : reached ? "bad" : "blocked " + called; }

        String stopped() { return missing.isEmpty() && (reached || now.isEmpty()) ? "bad" : failed(now.replaceAll("\\(.*", "")); }
    }

    /** Methods that still only return a fixed value, or do nothing at all. */
    public static Set<String> unwritten(List<CompilationUnitTree> code) {
        Set<String> out = new TreeSet<>();
        for (CompilationUnitTree unit : code) new TreePathScanner<Void, Void>() {
            @Override public Void visitMethod(MethodTree m, Void v) {
                if (m.getBody() != null && m.getReturnType() != null && empty(m)) out.add(m.getName().toString());
                return super.visitMethod(m, v);
            }
        }.scan(unit, null);
        return out;
    }

    /** One return that uses no field, no other method, and at most hands back a parameter. Names of classes are fine, as in Greeks.ZERO. */
    private static boolean empty(MethodTree m) {
        List<? extends StatementTree> body = m.getBody().getStatements();
        if (body.isEmpty()) return true;
        if (body.size() > 1 || !(body.getFirst() instanceof ReturnTree r) || r.getExpression() == null) return false;
        if (r.getExpression() instanceof IdentifierTree i && m.getParameters().stream().anyMatch(p -> p.getName().equals(i.getName()))) return true;
        boolean[] uses = new boolean[1];
        new com.sun.source.util.TreeScanner<Void, Void>() {
            @Override public Void visitIdentifier(IdentifierTree i, Void v) {
                if (!i.getName().toString().matches("[A-Z]\\w*[a-z]\\w*")) uses[0] = true;
                return null;
            }
            @Override public Void visitLambdaExpression(LambdaExpressionTree l, Void v) { uses[0] = true; return null; }
        }.scan(r, null);
        return !uses[0];
    }

    static Map<String, Object> result(Case c, String state, List<Object> calls, Object problem, String prints) {
        return Day.map("method", c.method, "name", c.name, "state", state, "calls", calls, "problem", problem, "prints", prints);
    }
}
