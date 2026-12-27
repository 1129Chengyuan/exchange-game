package exchange.ide;

import com.sun.source.tree.*;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreePathScanner;
import exchange.core.Day;
import exchange.core.Json;
import exchange.core.Runner;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import javax.lang.model.element.*;
import javax.lang.model.type.*;
import javax.tools.Diagnostic;
import javax.tools.JavaFileManager;
import javax.tools.JavaFileObject;

/** Editor help backed by the real Java compiler. Every method returns JSON. */
public final class Ide {
    private final Path classes;
    private final Library docs;
    private JavaFileManager library;
    private List<Complete.Importable> importable;
    private Code last;

    public Ide(Path classes) {
        this.classes = classes;
        this.docs = new Library(classes);
        Thread warm = new Thread(this::warmUp, "editor-warm-up");
        warm.setDaemon(true);
        warm.start();
    }

    /** The first few uses of the compiler are slow, so spend them before the player types. */
    private void warmUp() {
        String text = """
            import desk.*;
            import java.util.*;
            public class Warm {
                private final Map<Long, List<Order>> all = new TreeMap<>();
                public int sum(Order o) {
                    int n = 0;
                    for (Order x : all.getOrDefault(o.id(), List.of())) n += x.price();
                    all.values().forEach(v -> v.sort(Comparator.comparingInt(Order::price)));
                    return n;
                }
            }
            """;
        try {
            for (int i = 0; i < 12; i++) {
                Map<String, String> s = Map.of("Warm", text + "\n".repeat(i));
                String pos = String.valueOf(text.indexOf("values()"));
                for (String a : List.of("check", "complete", "hover", "signature")) handle(a, s, "Warm", Map.of("pos", pos));
            }
            docs.readJava();
        } catch (Exception e) {
            // It will warm up as it is used instead.
        }
    }

    /**
     * @param action  what to do, from the URL /api/ide/{action}
     * @param sources every file compiled together, by class name, with the unsaved text of the open one
     * @param file    the class name of the open file
     * @param q       the other query parameters, such as pos (character offset) and name
     */
    public synchronized String handle(String action, Map<String, String> sources, String file, Map<String, String> q) throws Exception {
        Map<String, String> clean = new LinkedHashMap<>();
        sources.forEach((name, text) -> { if (name != null && name.matches("\\w+") && text != null) clean.put(name, text.replace("\r\n", "\n")); });
        if (file == null || !clean.containsKey(file)) return "{}";
        try {
            if (library == null) library = Code.library(classes);
            return Json.write(act(action, clean, file, q));
        } catch (Exception | AssertionError | StackOverflowError e) {
            // Half-typed code can trip the compiler up in ways nobody planned for. No help beats an error message.
            if (Boolean.getBoolean("exchange.ide.debug")) e.printStackTrace();
            last = null;
            return "{}";
        }
    }

    private Object act(String action, Map<String, String> sources, String file, Map<String, String> q) throws IOException {
        int pos = 0;
        try { pos = Integer.parseInt(q.getOrDefault("pos", "0")); } catch (NumberFormatException e) { /* the start will do */ }
        switch (action) {
            case "format": {
                Format.Result r = Format.of(sources.get(file));
                return Day.map("text", r.text(), "changed", !r.text().equals(sources.get(file)), "note", r.note());
            }
            case "outline": return outline(new Code(library, Map.of(file, sources.get(file)), false), file);
            case "complete": return completion(sources, file, pos).suggest("1".equals(q.get("asked")));
            case "signature": return completion(sources, file, pos).signature();
            default:
        }
        Code code = last != null && last.sources.equals(sources) ? last : new Code(library, sources, true);
        last = code;
        return switch (action) {
            case "check" -> Day.map("errors", errors(code), "warnings", new Warnings(code).find());
            case "hover" -> hover(code, file, pos);
            case "define" -> define(code, file, pos);
            case "usages" -> usages(code, file, pos);
            case "rename" -> rename(code, file, pos, q.getOrDefault("name", ""));
            default -> Map.of();
        };
    }

    private Complete completion(Map<String, String> sources, String file, int pos) throws IOException {
        if (importable == null) importable = Complete.importable(new Code(library, Map.of("X", "class X {}"), true));
        return new Complete(library, docs, importable, sources, file, pos);
    }

    // ---------------------------------------------------------------- problems

    private static List<Object> errors(Code code) {
        List<Object> out = new ArrayList<>();
        for (Diagnostic<? extends JavaFileObject> d : code.problems) {
            if (d.getKind() != Diagnostic.Kind.ERROR || out.size() == 50) continue;
            Map<String, Object> e = Runner.error(d);
            String text = code.sources.getOrDefault(Code.name(d.getSource()), "");
            int from = (int) Math.max(0, Math.min(d.getPosition(), text.length()));
            int to = (int) Math.max(from, Math.min(d.getEndPosition(), text.length()));
            e.put("from", from);
            e.put("to", to);
            out.add(e);
        }
        return out;
    }

    /** Things that compile but are almost certainly mistakes. */
    private static final class Warnings extends TreePathScanner<Void, Void> {
        final Code code;
        final List<Object> out = new ArrayList<>();
        String file;
        CompilationUnitTree unit;

        Warnings(Code code) { this.code = code; }

        List<Object> find() {
            if (code.brokenSyntax) return out;
            for (Map.Entry<String, CompilationUnitTree> e : code.units.entrySet()) {
                file = e.getKey();
                unit = e.getValue();
                Set<String> used = Tokens.code(code.sources.get(file)).stream().filter(Tokens.Token::name).map(Tokens.Token::text).collect(Collectors.toCollection(HashSet::new));
                Set<String> body = Tokens.code(code.sources.get(file).substring(imports())).stream().map(Tokens.Token::text).collect(Collectors.toSet());
                for (ImportTree i : unit.getImports()) {
                    String name = i.getQualifiedIdentifier().toString().replaceFirst("^.*\\.", "");
                    if (!name.equals("*") && used.contains(name) && !body.contains(name)) add(i, "Nothing uses this import", "It does no harm. You can delete the line.");
                }
                scan(unit, null);
            }
            for (Code.Ref r : code.refs()) {
                if (!r.declared() || r.element().getKind() != ElementKind.LOCAL_VARIABLE) continue;
                Tree parent = r.path().getParentPath().getLeaf();
                if (!(parent instanceof BlockTree) && !(parent instanceof CaseTree)) continue;
                if (code.usages(r.element()).size() == 1) put(r.file(), r.from(), r.to(), "Nothing uses " + r.element().getSimpleName(), "Its value is worked out and then ignored.");
            }
            return out;
        }

        int imports() {
            int end = 0;
            for (ImportTree i : unit.getImports()) end = Math.max(end, code.end(unit, i));
            return end;
        }

        void add(Tree t, String message, String explain) { put(file, code.start(unit, t), code.end(unit, t), message, explain); }

        void put(String file, int from, int to, String message, String explain) {
            if (from < 0 || to < from || out.size() >= 50) return;
            String text = code.sources.get(file);
            int col = from - text.lastIndexOf('\n', from - 1);
            out.add(Day.map("file", file + ".java", "line", Code.line(text, from), "col", col, "end", col + to - from,
                "message", message, "explain", explain, "from", from, "to", to));
        }

        TypeMirror type(Tree t) { return code.trees.getTypeMirror(new TreePath(getCurrentPath(), t)); }
        static boolean named(TypeMirror t, String... names) {
            for (String n : names) if (t != null && t.toString().equals("java.lang." + n)) return true;
            return false;
        }

        @Override public Void visitBinary(BinaryTree t, Void v) {
            if (t.getKind() == Tree.Kind.EQUAL_TO || t.getKind() == Tree.Kind.NOT_EQUAL_TO) {
                TypeMirror a = type(t.getLeftOperand()), b = type(t.getRightOperand());
                String op = t.getKind() == Tree.Kind.EQUAL_TO ? "==" : "!=";
                if (named(a, "String") && named(b, "String"))
                    add(t, op + " doesn't compare the text of two strings", "It asks whether they are the same object, which can be false for equal text. Use a.equals(b).");
                else if (named(a, "Integer", "Long", "Double", "Short", "Byte", "Character") && named(b, "Integer", "Long", "Double", "Short", "Byte", "Character"))
                    add(t, op + " doesn't compare the numbers here", "Both sides are objects, so this asks whether they are the same object. It happens to work up to 127, then stops. Use a.equals(b), or put one into an int or long first.");
            }
            return super.visitBinary(t, v);
        }

        @Override public Void visitMethodInvocation(MethodInvocationTree t, Void v) {
            if (t.getMethodSelect() instanceof MemberSelectTree s && !t.getArguments().isEmpty()) {
                TypeMirror on = code.trees.getTypeMirror(new TreePath(new TreePath(getCurrentPath(), s), s.getExpression()));
                String name = s.getIdentifier().toString();
                boolean map = on instanceof DeclaredType d && d.getTypeArguments().size() == 2 && Set.of("get", "containsKey", "remove", "getOrDefault").contains(name)
                    && code.types.isSubtype(code.types.erasure(on), code.types.erasure(code.elements.getTypeElement("java.util.Map").asType()));
                if (map) {
                    TypeMirror key = ((DeclaredType) on).getTypeArguments().getFirst(), given = type(t.getArguments().getFirst());
                    if (given instanceof PrimitiveType p) given = code.types.boxedClass(p).asType();
                    if (named(key, "Integer", "Long", "Double", "Short", "Byte", "Character", "String") && given instanceof DeclaredType
                        && !named(given, "Object", "Number", "Comparable") && !code.types.isSameType(key, given))
                        add(t.getArguments().getFirst(), "The map's keys are " + Code.show(key) + ", but this is " + Code.show(given), "Java allows it and never finds anything, because objects of different types are never equal. Convert the key first.");
                }
            }
            return super.visitMethodInvocation(t, v);
        }

        void division(TypeMirror wanted, ExpressionTree value) {
            while (value instanceof ParenthesizedTree p) value = p.getExpression();
            if (wanted == null || wanted.getKind() != TypeKind.DOUBLE && !named(wanted, "Double") || !(value instanceof BinaryTree b) || b.getKind() != Tree.Kind.DIVIDE) return;
            TypeMirror t = code.trees.getTypeMirror(TreePath.getPath(unit, b));
            if (t != null && (t.getKind() == TypeKind.INT || t.getKind() == TypeKind.LONG))
                add(b, "This division drops the decimals", "Both sides are whole numbers, so the result is one too, like // in Python. Put (double) in front of one side.");
        }

        @Override public Void visitVariable(VariableTree t, Void v) {
            Element e = code.trees.getElement(getCurrentPath());
            if (t.getInitializer() != null && e != null) division(e.asType(), t.getInitializer());
            return super.visitVariable(t, v);
        }

        @Override public Void visitAssignment(AssignmentTree t, Void v) { division(type(t.getVariable()), t.getExpression()); return super.visitAssignment(t, v); }

        @Override public Void visitReturn(ReturnTree t, Void v) {
            for (TreePath p = getCurrentPath(); p != null && !(p.getLeaf() instanceof LambdaExpressionTree); p = p.getParentPath())
                if (p.getLeaf() instanceof MethodTree m) {
                    if (m.getReturnType() != null) division(code.trees.getTypeMirror(new TreePath(p, m.getReturnType())), t.getExpression());
                    break;
                }
            return super.visitReturn(t, v);
        }
    }

    // ---------------------------------------------------------------- reading

    private Object hover(Code code, String file, int pos) {
        Code.Ref r = code.refAt(file, pos);
        String text = code.sources.get(file);
        int from = r == null ? 0 : r.from(), to = r == null ? 0 : r.to();
        if (r == null) { // "var" says nothing by itself, so show the variable it declares
            List<Tokens.Token> t = Tokens.code(text);
            for (int i = 0; i + 1 < t.size(); i++) if (t.get(i).is("var") && t.get(i).from() <= pos && pos <= t.get(i).to()) {
                r = code.refAt(file, t.get(i + 1).from());
                from = t.get(i).from();
                to = t.get(i).to();
            }
            if (r == null) return Map.of();
        }
        Element e = r.element();
        TypeElement on = null;
        TypeMirror seen = null;
        if (r.path().getLeaf() instanceof MemberSelectTree s) {
            TypeMirror t = code.trees.getTypeMirror(new TreePath(r.path(), s.getExpression()));
            if (t instanceof DeclaredType d) on = (TypeElement) d.asElement();
        } else if (r.path().getLeaf() instanceof MemberReferenceTree m && code.trees.getTypeMirror(new TreePath(r.path(), m.getQualifierExpression())) instanceof DeclaredType d) on = (TypeElement) d.asElement();
        if (e instanceof ExecutableElement) seen = code.trees.getTypeMirror(r.path());
        Help.Entry h = Complete.entry(code, e, on);
        String doc = h != null ? h.text() : e instanceof TypeElement t && t.getQualifiedName().toString().startsWith("java.") ? Help.TYPES.getOrDefault(t.getSimpleName().toString(), "") : "";
        if (doc.isEmpty()) {
            Library.Member m = docs.find(e);
            TreePath declared = m == null ? code.trees.getPath(e) : null;
            String own = declared == null ? null : code.trees.getDocComment(declared);
            doc = m != null ? m.doc() : own == null ? "" : own.replaceAll("\\s+", " ").strip();
        }
        return Day.map("from", from, "to", to, "signature", signature(e, seen instanceof ExecutableType x ? x : null), "kind", kind(e), "doc", doc,
            "cost", h == null ? "" : Complete.cost(h.cost(), on == null ? "" : on.getSimpleName().toString()), "where", where(e));
    }

    private static String where(Element e) {
        Element in = e.getEnclosingElement();
        if (e instanceof TypeElement t) return in instanceof PackageElement p && !p.isUnnamed() ? p.getQualifiedName().toString() : "";
        return in instanceof TypeElement t && e.getKind() != ElementKind.CONSTRUCTOR ? "in " + t.getSimpleName() : "";
    }

    private static String kind(Element e) {
        return switch (e.getKind()) {
            case FIELD -> e.getModifiers().contains(Modifier.STATIC) ? "constant" : "field";
            case ENUM_CONSTANT -> "constant";
            case PARAMETER -> "parameter";
            case METHOD -> "method";
            case CONSTRUCTOR -> "constructor";
            case RECORD_COMPONENT -> "field";
            case TYPE_PARAMETER -> "type parameter";
            case PACKAGE -> "package";
            default -> e instanceof TypeElement t ? Complete.kind(t) : "local variable";
        };
    }

    private String signature(Element e, ExecutableType seen) {
        String name = e.getSimpleName().toString();
        if (e instanceof ExecutableElement m) {
            ExecutableType t = seen == null ? (ExecutableType) m.asType() : seen;
            List<String> names = docs.params(m), params = new ArrayList<>();
            for (int i = 0; i < names.size() && i < t.getParameterTypes().size(); i++) params.add(Code.show(t.getParameterTypes().get(i)) + " " + names.get(i));
            boolean made = e.getKind() == ElementKind.CONSTRUCTOR;
            return (made ? "" : Code.show(t.getReturnType()) + " ") + (made ? e.getEnclosingElement().getSimpleName() : name) + "(" + String.join(", ", params) + ")";
        }
        if (e instanceof TypeElement t) {
            String s = Complete.kind(t) + " " + Code.show(t.asType());
            if (t.getKind() == ElementKind.RECORD) s += t.getRecordComponents().stream().map(c -> Code.show(c.asType()) + " " + c.getSimpleName()).collect(Collectors.joining(", ", "(", ")"));
            return s;
        }
        if (e instanceof PackageElement p) return "package " + p.getQualifiedName();
        return Code.show(e.asType()) + " " + name;
    }

    private Object define(Code code, String file, int pos) {
        Code.Ref r = code.refAt(file, pos);
        if (r == null) return Map.of();
        for (Element want : List.of(r.element(), code.same(r.element())))
            for (Code.Ref d : code.refs()) if (d.declared() && d.element().equals(want)) return Day.map("file", d.file(), "offset", d.from(), "readOnly", false);
        for (Code.Ref d : code.usages(r.element())) if (d.declared()) return Day.map("file", d.file(), "offset", d.from(), "readOnly", false);
        String desk = docs.file(r.element());
        if (desk == null) return Day.map("note", r.element().getSimpleName() + " is part of Java itself, so there's no file to open.");
        Library.Member m = docs.find(r.element());
        if (m == null && r.element().getEnclosingElement() instanceof TypeElement t) m = docs.find(t);
        return Day.map("file", desk, "offset", m == null ? 0 : m.at(), "readOnly", true, "text", docs.text(desk));
    }

    private static Object usages(Code code, String file, int pos) {
        Code.Ref r = code.refAt(file, pos);
        if (r == null) return Day.map("name", "", "usages", List.of());
        List<Object> out = new ArrayList<>();
        for (Code.Ref u : code.usages(r.element())) {
            String text = code.sources.get(u.file());
            int start = text.lastIndexOf('\n', u.from() - 1) + 1, end = text.indexOf('\n', u.from());
            out.add(Day.map("file", u.file(), "from", u.from(), "to", u.to(), "line", Code.line(text, u.from()), "col", u.from() - start + 1,
                "text", text.substring(start, end < 0 ? text.length() : end), "declared", u.declared()));
        }
        return Day.map("name", code.sources.get(file).substring(r.from(), r.to()), "usages", out);
    }

    private static Object outline(Code code, String file) {
        List<Object> out = new ArrayList<>();
        CompilationUnitTree u = code.units.get(file);
        String text = code.sources.get(file);
        new TreePathScanner<Void, Integer>() {
            void add(Tree t, String name, String kind, String detail, int depth) {
                int at = code.nameAt(u, t, name);
                if (at >= 0) out.add(Day.map("name", name, "kind", kind, "detail", detail, "from", at, "to", code.end(u, t), "line", Code.line(text, at), "depth", depth));
            }
            @Override public Void visitClass(ClassTree t, Integer depth) {
                if (t.getSimpleName().isEmpty()) return null;
                add(t, t.getSimpleName().toString(), t.getKind().toString().toLowerCase(), "", depth);
                return super.visitClass(t, depth + 1);
            }
            @Override public Void visitMethod(MethodTree t, Integer depth) {
                boolean made = t.getName().contentEquals("<init>");
                String name = made && getCurrentPath().getParentPath().getLeaf() instanceof ClassTree c ? c.getSimpleName().toString() : t.getName().toString();
                add(t, name, made ? "constructor" : "method", t.getParameters().stream().map(p -> String.valueOf(p.getType())).collect(Collectors.joining(", ", "(", ")")) + (t.getReturnType() == null ? "" : " " + t.getReturnType()), depth);
                return null;
            }
            @Override public Void visitVariable(VariableTree t, Integer depth) {
                add(t, t.getName().toString(), "field", String.valueOf(t.getType()), depth);
                return null;
            }
        }.scan(u, 0);
        return Day.map("items", out);
    }

    // ---------------------------------------------------------------- renaming

    private static Map<String, Object> refuse(String why) { return Day.map("error", why); }

    private Object rename(Code code, String file, int pos, String name) throws IOException {
        Code.Ref r = code.refAt(file, pos);
        if (r == null) return refuse("Put the cursor on a name first.");
        String old = code.sources.get(file).substring(r.from(), r.to());
        if (code.brokenSyntax) return refuse("Fix the syntax errors first, so every use can be found.");
        Element e = code.same(r.element());
        if (!old.contentEquals(e.getSimpleName())) return refuse("This can't be renamed.");
        List<Code.Ref> all = new ArrayList<>(family(code, e));
        if (all.stream().noneMatch(Code.Ref::declared)) return refuse(old + " belongs to " + (docs.file(e) != null ? "the game" : "Java") + ", so it can't be renamed.");
        if (e instanceof TypeElement t && t.getNestingKind() == NestingKind.TOP_LEVEL) return refuse("The game looks for a class with this name, so it has to stay.");
        if (e instanceof ExecutableElement m && outside(code, m)) return refuse(old + " implements a method from outside your code, so its name has to stay.");
        if (name.isEmpty()) return Day.map("name", old, "count", all.size(), "from", r.from(), "to", r.to());
        if (!Tokens.identifier(name)) return refuse(Tokens.KEYWORDS.contains(name) ? name + " is a word Java keeps for itself." : "A name can use letters, digits, and _, and can't start with a digit.");
        if (name.equals(old)) return Day.map("edits", Map.of(), "count", 0);

        Map<String, List<Object>> edits = new LinkedHashMap<>();
        Map<String, String> after = new LinkedHashMap<>(code.sources);
        Set<String> moved = new TreeSet<>();
        for (String f : code.sources.keySet()) {
            StringBuilder out = new StringBuilder();
            String text = code.sources.get(f);
            int at = 0;
            for (Code.Ref u : all.stream().filter(x -> x.file().equals(f)).sorted((a, b) -> a.from() - b.from()).toList()) {
                out.append(text, at, u.from());
                moved.add(f + ":" + out.length());
                out.append(name);
                at = u.to();
                edits.computeIfAbsent(f, k -> new ArrayList<>()).add(Day.map("from", u.from(), "to", u.to(), "text", name));
            }
            after.put(f, out.append(text.substring(at)).toString());
        }
        // The surest way to spot a clash: compile the result, and see that the same places still mean the same thing.
        Code then = new Code(library, after, true);
        String first = moved.iterator().next();
        Code.Ref same = then.refAt(first.substring(0, first.indexOf(':')), Integer.parseInt(first.substring(first.indexOf(':') + 1)));
        Set<String> now = new TreeSet<>();
        if (same != null) for (Code.Ref u : family(then, then.same(same.element()))) now.add(u.file() + ":" + u.from());
        if (!now.equals(moved) || errors(then).size() > errors(code).size()) return refuse("Something here is already called " + name + ", so the code would change meaning.");
        return Day.map("edits", edits, "count", moved.size(), "name", name);
    }

    /** All uses, including methods that override each other. */
    private static Set<Code.Ref> family(Code code, Element e) {
        Set<Element> in = new HashSet<>(Set.of(e));
        if (e instanceof ExecutableElement) for (boolean more = true; more;) {
            more = false;
            for (Code.Ref r : code.refs()) {
                if (!(r.element() instanceof ExecutableElement m) || in.contains(m) || !m.getSimpleName().equals(e.getSimpleName())) continue;
                for (Element x : List.copyOf(in)) if (x instanceof ExecutableElement o && (overrides(code, m, o) || overrides(code, o, m))) more |= in.add(m);
            }
        }
        Set<Code.Ref> out = new HashSet<>();
        for (Element x : in) out.addAll(code.usages(x));
        return out;
    }

    private static boolean overrides(Code code, ExecutableElement a, ExecutableElement b) {
        return a.getEnclosingElement() instanceof TypeElement t && code.elements.overrides(a, b, t);
    }

    /** True if this method answers to an interface or class that isn't the player's. */
    private static boolean outside(Code code, ExecutableElement m) {
        java.util.ArrayDeque<TypeMirror> up = new java.util.ArrayDeque<>(code.types.directSupertypes(m.getEnclosingElement().asType()));
        while (!up.isEmpty()) {
            if (!(up.poll() instanceof DeclaredType d)) continue;
            for (Element y : d.asElement().getEnclosedElements())
                if (y instanceof ExecutableElement o && overrides(code, m, o) && code.refs().stream().noneMatch(r -> r.declared() && r.element().equals(o))) return true;
            up.addAll(code.types.directSupertypes(d));
        }
        return false;
    }

    /** Runs the level again and records each line the player's code executes during one event. Lent classes are left out. */
    public String trace(exchange.core.Level level, List<Path> files, java.util.Set<String> lent, long seed, int event) throws Exception {
        return new Tracer(classes).record(level, files, lent, seed, event);
    }
}
