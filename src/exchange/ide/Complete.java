package exchange.ide;

import com.sun.source.tree.*;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreePathScanner;
import exchange.core.Day;
import exchange.ide.Tokens.Kind;
import exchange.ide.Tokens.Token;
import java.io.IOException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.lang.model.element.*;
import javax.lang.model.type.*;
import javax.tools.JavaFileManager;

/**
 * Suggestions and parameter help at the cursor. The code there is nearly always unfinished, so this puts a
 * made-up name at the cursor, closes what is still open, and asks the compiler about the result.
 */
final class Complete {
    private static final int MAX = 60;
    private static final String HOLE = "zzHole";

    /** A type that can be imported. */
    record Importable(String name, String pack, String kind, boolean concrete, boolean generic, boolean needsArguments) {}

    private static final List<String> PACKAGES = List.of("desk", "java.util", "java.lang", "java.util.function", "java.util.concurrent",
        "java.util.concurrent.atomic", "java.util.concurrent.locks", "java.util.stream", "java.nio.file", "java.io");
    private static final Set<String> COMMON = Set.of("List", "ArrayList", "Map", "HashMap", "TreeMap", "LinkedHashMap", "Set", "HashSet", "TreeSet",
        "Deque", "ArrayDeque", "Queue", "PriorityQueue", "Comparator", "Collections", "Arrays", "Iterator", "Objects", "Optional", "String",
        "StringBuilder", "Integer", "Long", "Double", "Boolean", "Math", "System", "Thread", "Object", "Runnable", "Files", "Path",
        "ConcurrentHashMap", "ExecutorService", "Executors", "BlockingQueue", "ArrayBlockingQueue", "LinkedBlockingQueue", "Function",
        "Predicate", "Consumer", "Supplier", "AtomicInteger", "AtomicLong", "ReentrantLock", "Collectors", "Stream", "IntStream",
        "IllegalArgumentException", "IllegalStateException", "RuntimeException", "IOException", "Exception");
    private static final Set<String> IO = Set.of("IOException", "UncheckedIOException", "BufferedReader", "BufferedWriter", "Closeable", "File",
        "FileOutputStream", "FileInputStream", "PrintStream", "InputStream", "OutputStream", "Reader", "Writer", "StringWriter", "PrintWriter");
    private static final Map<String, List<String>> USUAL = Map.of("List", List.of("ArrayList"), "Collection", List.of("ArrayList"),
        "Map", List.of("HashMap", "TreeMap", "LinkedHashMap"), "Set", List.of("HashSet", "TreeSet"), "Deque", List.of("ArrayDeque"),
        "Queue", List.of("ArrayDeque", "PriorityQueue"), "BlockingQueue", List.of("ArrayBlockingQueue", "LinkedBlockingQueue"),
        "NavigableMap", List.of("TreeMap"), "SortedMap", List.of("TreeMap"), "ConcurrentMap", List.of("ConcurrentHashMap"));

    private static final List<String> STATEMENTS = List.of("return", "if", "else", "for", "while", "do", "switch", "case", "default", "break", "continue",
        "try", "catch", "finally", "throw", "synchronized", "yield", "var", "final", "int", "long", "double", "boolean", "char", "byte", "short", "float", "record", "class", "assert");
    private static final List<String> VALUES = List.of("new", "null", "true", "false", "this", "super", "instanceof", "switch");
    private static final List<String> IN_CLASS = List.of("private", "public", "protected", "static", "final", "abstract", "volatile", "synchronized", "void",
        "int", "long", "double", "boolean", "char", "byte", "short", "float", "class", "record", "enum", "interface", "extends", "implements", "throws", "sealed", "permits");
    private static final List<String> AT_TOP = List.of("import", "public", "final", "abstract", "class", "record", "enum", "interface", "extends", "implements", "sealed", "permits");

    /** Everything that can be imported, found once. */
    static List<Importable> importable(Code any) {
        List<Importable> out = new ArrayList<>();
        for (String p : PACKAGES) {
            PackageElement pack = any.elements.getPackageElement(p);
            if (pack == null) continue;
            for (Element e : pack.getEnclosedElements()) {
                if (!(e instanceof TypeElement t) || !t.getModifiers().contains(Modifier.PUBLIC)) continue;
                String name = t.getSimpleName().toString();
                if (p.equals("java.io") && !IO.contains(name)) continue;
                boolean concrete = false, bare = false;
                if (t.getKind() == ElementKind.CLASS && !t.getModifiers().contains(Modifier.ABSTRACT) || t.getKind() == ElementKind.RECORD)
                    for (Element c : t.getEnclosedElements())
                        if (c.getKind() == ElementKind.CONSTRUCTOR && c.getModifiers().contains(Modifier.PUBLIC)) {
                            concrete = true;
                            bare |= ((ExecutableElement) c).getParameters().isEmpty();
                        }
                out.add(new Importable(name, p, kind(t), concrete, !t.getTypeParameters().isEmpty(), concrete && !bare));
            }
        }
        return out;
    }

    private static final class Item {
        final String label, kind;
        String params = "", detail = "", insert, help = "";
        boolean snippet;
        Object extra;
        int score;
        Item(String label, String kind, int score) { this.label = label; this.kind = kind; this.insert = label; this.score = score; }
        Map<String, Object> json() {
            Map<String, Object> m = Day.map("label", label, "params", params, "detail", detail, "kind", kind, "insert", insert, "snippet", snippet, "help", help, "score", score);
            if (extra != null) m.put("import", extra);
            return m;
        }
    }

    private final JavaFileManager library;
    private final Library docs;
    private final List<Importable> importable;
    private final Map<String, String> sources;
    private final String file, text, prefix;
    private final int pos, from, to;
    private final List<Token> tokens;
    private final Map<String, Item> items = new LinkedHashMap<>();
    private Code code;
    private TreePath hole;
    private TypeMirror expected;
    private String wanted = "";

    Complete(JavaFileManager library, Library docs, List<Importable> importable, Map<String, String> sources, String file, int pos) {
        this.library = library;
        this.docs = docs;
        this.importable = importable;
        this.sources = sources;
        this.file = file;
        this.text = sources.get(file);
        this.pos = Math.max(0, Math.min(pos, text.length()));
        int a = this.pos, b = this.pos;
        while (a > 0 && Character.isJavaIdentifierPart(text.charAt(a - 1))) a--;
        while (b < text.length() && Character.isJavaIdentifierPart(text.charAt(b))) b++;
        this.from = a;
        this.to = b;
        this.prefix = text.substring(a, this.pos);
        this.tokens = Tokens.of(text);
    }

    // ---------------------------------------------------------------- suggestions

    Map<String, Object> suggest(boolean asked) throws IOException {
        if (Tokens.inText(tokens, pos) || !prefix.isEmpty() && Character.isDigit(prefix.charAt(0))) return reply();
        List<Token> before = tokens.stream().filter(t -> t.to() <= from && !t.comment()).toList();
        Token last = before.isEmpty() ? null : before.getLast(), previous = before.size() < 2 ? null : before.get(before.size() - 2);
        int line = text.lastIndexOf('\n', from - 1) + 1;
        String start = text.substring(line, from).strip();
        if (start.startsWith("import ") || start.equals("import")) { imports(start.replaceFirst("^import\\s*(static\\s+)?", "")); return reply(); }
        if (last != null && last.is(".")) {
            if (previous != null && previous.kind() == Kind.NUMBER) return reply();
            members(false);
            return reply();
        }
        if (last != null && last.is("::")) { members(true); return reply(); }
        if (last != null && last.is("@")) {
            for (String s : List.of("Override", "FunctionalInterface", "SuppressWarnings")) word(s, "keyword", 500);
            return reply();
        }
        if (last != null && last.kind() == Kind.WORD && Set.of("class", "interface", "enum", "package", "goto").contains(last.text())) return reply();
        if (last != null && naming(before)) {
            if (asked) names(before);
            return reply();
        }

        String place = place(before);
        boolean fresh = last == null || Set.of(";", "{", "}", ")", "->", ":").contains(last.text()) || last.is("else") || last.is("do");
        boolean isNew = last != null && last.is("new"), isCase = last != null && last.is("case");
        String filled = place.equals("class") && blankAfter() ? HOLE + " zzName;" : isCase && blankAfter() ? HOLE + " -> {}"
            : HOLE + (isNew && (to >= text.length() || "(<[".indexOf(text.charAt(to)) < 0) ? "()" : "") + closers(before);
        look(filled);
        if (isCase) { cases(); if (!items.isEmpty()) return reply(); }
        if (hole != null) expected = expected(isNew && hole.getParentPath().getLeaf() instanceof NewClassTree ? hole.getParentPath() : hole);
        if (isNew) { creations(); return reply(); }

        if (!place.equals("top")) scope(place.equals("class"));
        types(place.equals("code") ? 0 : 60);
        if (place.equals("code")) {
            for (String s : STATEMENTS) if (fresh) word(s, "keyword", 230);
            for (String s : VALUES) word(s, "keyword", expected != null && expected.getKind() == TypeKind.BOOLEAN && (s.equals("true") || s.equals("false")) ? 420 : 210);
            for (String s : List.of("int", "long", "double", "boolean")) word(s, "keyword", 150);
            if (fresh) snippets();
        } else if (place.equals("class")) {
            for (String s : IN_CLASS) word(s, "keyword", 240);
            classSnippets();
        } else for (String s : AT_TOP) word(s, "keyword", 300);
        enumValues();
        return reply();
    }

    private Map<String, Object> reply() {
        List<Item> all = new ArrayList<>();
        for (Item i : items.values()) {
            int m = match(i.label);
            if (m == 0) continue;
            all.add(i);
        }
        all.sort(Comparator.comparingInt((Item i) -> -i.score - match(i.label)).thenComparing(i -> i.label.length()).thenComparing(i -> i.label));
        return Day.map("from", from, "to", pos, "more", all.size() > MAX, "items", all.stream().limit(MAX).map(Item::json).toList());
    }

    /** 0 if it doesn't fit what was typed. The page has the same rule in ide.js, so it can narrow the list by itself. */
    private int match(String label) {
        if (prefix.isEmpty()) return 1;
        if (label.startsWith(prefix)) return label.length() == prefix.length() ? 1100 : 1000;
        if (label.toLowerCase().startsWith(prefix.toLowerCase())) return 900;
        StringBuilder humps = new StringBuilder();
        for (int i = 0; i < label.length(); i++) if (i == 0 || Character.isUpperCase(label.charAt(i))) humps.append(label.charAt(i));
        if (prefix.length() > 1 && humps.toString().toLowerCase().startsWith(prefix.toLowerCase())) return 600;
        return prefix.length() > 2 && label.toLowerCase().contains(prefix.toLowerCase()) ? 300 : 0;
    }

    private void put(Item i) {
        Item old = items.get(i.label);
        if (old == null || old.score < i.score) items.put(i.label, i);
    }

    private void word(String s, String kind, int score) { put(new Item(s, kind, score)); }

    private boolean blankAfter() {
        int end = text.indexOf('\n', to);
        return text.substring(to, end < 0 ? text.length() : end).isBlank();
    }

    /** What to type after the cursor so the rest still parses. */
    private String closers(List<Token> before) {
        if (!blankAfter()) return "";
        Token next = tokens.stream().filter(t -> t.from() >= to && !t.comment()).findFirst().orElse(null);
        if (next != null && (next.kind() == Kind.SYMBOL && !"{}@(".contains(next.text()) || next.is("instanceof"))) return "";
        StringBuilder out = new StringBuilder();
        int closed = 0;
        for (int i = before.size() - 1; i >= 0; i--) {
            Token t = before.get(i);
            if (t.kind() != Kind.SYMBOL) continue;
            if (t.is(")") || t.is("]")) closed++;
            else if (t.is("(") || t.is("[")) { if (closed > 0) closed--; else out.append(t.is("(") ? ')' : ']'); }
            else if (closed == 0 && (t.is("{") || t.is("}") || t.is(";"))) break;
        }
        return out.append(';').toString();
    }

    /** "top" outside any class, "class" between members, or "code". */
    private static String place(List<Token> before) {
        Deque<String> open = new ArrayDeque<>();
        int start = 0;
        for (int i = 0; i < before.size(); i++) {
            Token t = before.get(i);
            if (t.kind() != Kind.SYMBOL) continue;
            if (t.is("{")) {
                boolean type = false, made = false;
                for (int k = start; k < i; k++) {
                    Token w = before.get(k);
                    type |= Set.of("class", "interface", "enum", "record").contains(w.text()) && (k == 0 || !before.get(k - 1).is(".")) && k + 1 < i && before.get(k + 1).kind() == Kind.WORD;
                    made |= w.is("new");
                }
                open.push(type || made && i > 0 && before.get(i - 1).is(")") ? "class" : "code");
                start = i + 1;
            } else if (t.is("}")) { if (!open.isEmpty()) open.pop(); start = i + 1; }
            else if (t.is(";")) start = i + 1;
        }
        String in = open.isEmpty() ? "top" : open.peek();
        if (in.equals("class")) for (int k = start; k < before.size(); k++) if (before.get(k).is("=")) return "code";
        return in;
    }

    /** True right after a type, where the next word is a new name. */
    private static boolean naming(List<Token> before) {
        int n = before.size();
        Token last = before.get(n - 1);
        if (Set.of("int", "long", "double", "float", "short", "byte", "char", "boolean", "void", "var", "record").contains(last.text())) return true;
        if (last.name()) return Character.isUpperCase(last.text().charAt(0)) && (n < 2 || !before.get(n - 2).is("new"));
        int i = n - 1;
        if (last.is("]")) return n > 2 && before.get(n - 2).is("[");
        if (!last.is(">")) return false;
        for (int depth = 0; i >= 0; i--) {
            Token t = before.get(i);
            if (t.kind() == Kind.SYMBOL && t.text().matches(">+")) depth += t.text().length();
            else if (t.is("<") && --depth == 0) return i > 0 && before.get(i - 1).name() && Character.isUpperCase(before.get(i - 1).text().charAt(0));
            else if (!t.name() && !Set.of(",", ".", "?", "[", "]", "extends", "super").contains(t.text())) return false;
        }
        return false;
    }

    private void names(List<Token> before) {
        Token last = before.getLast();
        String type = last.text(), plural = "";
        if (last.is(">") || last.is("]")) {
            for (int i = before.size() - 1; i >= 0; i--) if (before.get(i).name()) { type = before.get(i).text(); plural = "s"; break; }
        }
        if (type.isEmpty() || !Character.isUpperCase(type.charAt(0))) return;
        for (int i = 0; i < type.length(); i++) {
            if (!Character.isUpperCase(type.charAt(i))) continue;
            String s = Character.toLowerCase(type.charAt(i)) + type.substring(i + 1) + plural;
            if (Tokens.identifier(s)) word(s, "variable", 500 - i);
        }
    }

    private void look(String filled) throws IOException {
        Map<String, String> all = new LinkedHashMap<>(sources);
        all.put(file, text.substring(0, from) + filled + text.substring(to));
        code = new Code(library, all, true);
        hole = find(HOLE, -1, -1);
    }

    private abstract static class Walk extends TreePathScanner<Void, Void> {
        @Override public Void visitErroneous(ErroneousTree t, Void v) { return scan(t.getErrorTrees(), v); }
    }

    /** The tree with this name, or with exactly these ends. */
    private TreePath find(String name, int start, int end) {
        CompilationUnitTree u = code.units.get(file);
        TreePath[] out = new TreePath[1];
        new Walk() {
            @Override public Void scan(Tree t, Void v) {
                if (t != null && start >= 0 && t instanceof ExpressionTree && code.start(u, t) == start && code.end(u, t) == end && out[0] == null)
                    out[0] = new TreePath(getCurrentPath(), t);
                return super.scan(t, v);
            }
            void hit(Name n) { if (name != null && n.contentEquals(name)) out[0] = getCurrentPath(); }
            @Override public Void visitIdentifier(IdentifierTree t, Void v) { hit(t.getName()); return super.visitIdentifier(t, v); }
            @Override public Void visitMemberSelect(MemberSelectTree t, Void v) { hit(t.getIdentifier()); return super.visitMemberSelect(t, v); }
            @Override public Void visitMemberReference(MemberReferenceTree t, Void v) { hit(t.getName()); return super.visitMemberReference(t, v); }
        }.scan(u, null);
        return out[0];
    }

    /** The innermost tree around the cursor, for when the made-up name got lost. */
    private TreePath around() {
        CompilationUnitTree u = code.units.get(file);
        TreePath[] out = {new TreePath(u)};
        new Walk() {
            @Override public Void scan(Tree t, Void v) {
                if (t != null && getCurrentPath() != null && code.start(u, t) >= 0 && code.start(u, t) <= from && from <= code.end(u, t)) out[0] = new TreePath(getCurrentPath(), t);
                return super.scan(t, v);
            }
        }.scan(u, null);
        return out[0];
    }

    // ---------------------------------------------------------------- after a dot

    private void members(boolean reference) throws IOException {
        List<Token> before = tokens.stream().filter(t -> t.to() <= from && !t.comment()).toList();
        look(HOLE + closers(before));
        if (hole == null) return;
        expected = reference ? null : expected(hole);
        ExpressionTree on = hole.getLeaf() instanceof MemberSelectTree s ? s.getExpression() : hole.getLeaf() instanceof MemberReferenceTree r ? r.getQualifierExpression() : null;
        if (on == null) return;
        TreePath path = new TreePath(hole, on);
        Element e = code.trees.getElement(path);
        TypeMirror type = code.trees.getTypeMirror(path);
        if (e instanceof PackageElement p && !p.getEnclosedElements().isEmpty()) {
            for (Element x : p.getEnclosedElements()) if (x.getModifiers().contains(Modifier.PUBLIC)) type((TypeElement) x, 300);
            return;
        }
        if (bad(type)) {
            // Lambdas inside an unfinished call can lose their types. Without the last dot the call is often complete.
            CompilationUnitTree u = code.units.get(file);
            int start = code.start(u, on), end = code.end(u, on);
            String name = on.toString();
            for (Importable i : importable) if (i.name().equals(name) && start >= 0) {
                TypeElement t = code.elements.getTypeElement(i.pack() + "." + name);
                if (t == null) continue;
                Object add = importEdit(i);
                addMembers(t.asType(), true, reference);
                for (Item x : items.values()) x.extra = add;
                return;
            }
            if (start >= 0 && end > start) {
                Map<String, String> all = new LinkedHashMap<>(sources);
                all.put(file, text.substring(0, end) + " ".repeat(from - end) + closers(before) + text.substring(to));
                code = new Code(library, all, true);
                TreePath again = find(null, start, end);
                if (again != null) {
                    hole = again;
                    e = code.trees.getElement(again);
                    type = code.trees.getTypeMirror(again);
                    expected = null;
                }
            }
        }
        if (bad(type)) return;
        addMembers(type, e instanceof TypeElement, reference);
    }

    private static boolean bad(TypeMirror t) { return t == null || t.getKind() == TypeKind.ERROR || t.getKind() == TypeKind.NONE || t.getKind() == TypeKind.OTHER || t.getKind() == TypeKind.PACKAGE; }

    private DeclaredType declared(TypeMirror t) {
        return switch (t) {
            case DeclaredType d -> d;
            case TypeVariable v -> declared(v.getUpperBound());
            case WildcardType w -> w.getExtendsBound() == null ? null : declared(w.getExtendsBound());
            case IntersectionType i -> declared(i.getBounds().getFirst());
            case null, default -> null;
        };
    }

    private void addMembers(TypeMirror type, boolean onType, boolean reference) {
        if (type.getKind() == TypeKind.ARRAY) {
            Item i = new Item("length", "field", 500);
            i.detail = "int";
            i.help = "How many slots the array has. No parentheses, unlike a list's size().";
            put(i);
            return;
        }
        DeclaredType d = declared(type);
        if (d == null) return;
        TypeElement t = (TypeElement) d.asElement();
        Scope scope = scopeHere();
        for (Element m : code.elements.getAllMembers(t)) {
            if (m.getKind() == ElementKind.CONSTRUCTOR && !reference) continue;
            boolean isStatic = m.getModifiers().contains(Modifier.STATIC) || m instanceof TypeElement;
            if (!reference && onType != isStatic) { if (onType || m instanceof TypeElement || m instanceof VariableElement) continue; }
            if (reference && !(m instanceof ExecutableElement)) continue;
            if (!reachable(scope, m, d)) continue;
            add(m, d, 400 - (onType == isStatic || reference ? 0 : 200), reference);
        }
        if (onType && !reference) {
            word("class", "keyword", 50);
            if (t.getKind().isInterface()) return;
            for (TypeMirror up = code.elements.getAllMembers(t).isEmpty() ? null : t.getEnclosingElement().asType(); declared(up) != null; up = declared(up).asElement().getEnclosingElement().asType())
                if (sources.containsKey(declared(up).asElement().getSimpleName().toString())) { word("this", "keyword", 40); break; }
        }
    }

    private Scope scopeHere() {
        try {
            return hole == null ? null : code.trees.getScope(hole);
        } catch (RuntimeException | AssertionError e) {
            return null; // the code around the cursor is too broken
        }
    }

    private boolean reachable(Scope scope, Element m, DeclaredType d) {
        if (scope == null) return !m.getModifiers().contains(Modifier.PRIVATE) && !m.getModifiers().contains(Modifier.PROTECTED);
        try {
            return code.trees.isAccessible(scope, m, d);
        } catch (RuntimeException | AssertionError e) {
            return m.getModifiers().contains(Modifier.PUBLIC);
        }
    }

    private static final Set<String> RARE = Set.of("wait", "notify", "notifyAll", "finalize", "clone", "getClass", "registerNatives");

    /** A field, method, or nested type of d. Overloads share one line. */
    private void add(Element m, DeclaredType d, int score, boolean reference) {
        String name = m.getSimpleName().toString();
        TypeMirror seen = m.asType();
        try {
            if (d != null && !(m instanceof TypeElement)) seen = code.types.asMemberOf(d, m);
        } catch (IllegalArgumentException e) {
            // Keep the general type.
        }
        if (m instanceof TypeElement t) { type(t, score); return; }
        if (m instanceof ExecutableElement x) {
            if (x.getKind() == ElementKind.CONSTRUCTOR) name = "new";
            if (RARE.contains(name) && x.getParameters().size() < 3) score -= 350;
            else if (Set.of("hashCode", "equals", "toString", "compareTo", "describeConstable", "resolveConstantDesc").contains(name)) score -= 200;
            ExecutableType t = seen instanceof ExecutableType et ? et : (ExecutableType) m.asType();
            Item i = new Item(name, "method", score + fit(t.getReturnType()));
            i.params = "(" + String.join(", ", params(x, t)) + ")";
            i.detail = Code.show(t.getReturnType());
            i.help = help(m, d);
            Item old = items.get(name);
            boolean any = !x.getParameters().isEmpty();
            if (old != null && old.kind.equals("method")) {
                int more = old.extra instanceof Integer n ? n + 1 : 1;
                boolean keep = old.params.length() <= i.params.length();
                Item shown = keep ? old : i;
                any |= old.snippet;
                shown.score = Math.max(old.score, i.score);
                shown.extra = more;
                items.put(name, i = shown);
            } else items.put(name, i);
            boolean called = to < text.length() && text.charAt(to) == '(';
            i.snippet = any && !reference && !called;
            i.insert = name + (reference || called ? "" : any ? "($0)" : "()");
            return;
        }
        Item i = new Item(name, m.getKind() == ElementKind.ENUM_CONSTANT ? "constant" : m.getKind() == ElementKind.FIELD ? "field" : "variable", score + fit(seen));
        i.detail = Code.show(seen);
        i.help = help(m, d);
        put(i);
    }

    private List<String> params(ExecutableElement x, ExecutableType t) {
        List<String> names = docs.params(x), out = new ArrayList<>();
        for (int k = 0; k < names.size(); k++) {
            String type = Code.show(t.getParameterTypes().get(k));
            if (x.isVarArgs() && k == names.size() - 1) type = type.replaceFirst("\\[]$", "...");
            out.add(type + " " + names.get(k));
        }
        return out;
    }

    private String help(Element m, DeclaredType d) {
        Help.Entry h = entry(code, m, d == null ? null : (TypeElement) d.asElement());
        if (h != null) return h.text() + (h.cost().isEmpty() ? "" : " " + cost(h.cost(), d == null ? "" : d.asElement().getSimpleName().toString()) + ".");
        Library.Member s = docs.find(m);
        return s == null ? "" : s.doc();
    }

    /** Help for a method, looked up on the type it's called on, then everything above it. */
    static Help.Entry entry(Code code, Element m, TypeElement on) {
        if (!(m instanceof ExecutableElement)) return null;
        String name = m.getSimpleName().toString();
        Deque<TypeElement> next = new ArrayDeque<>();
        Set<TypeElement> seen = new HashSet<>();
        TypeElement owner = m.getEnclosingElement() instanceof TypeElement t ? t : null;
        if (owner != null && !owner.getQualifiedName().toString().startsWith("java.")) return null;
        if (on != null) next.add(on);
        while (!next.isEmpty()) {
            TypeElement t = next.poll();
            if (!seen.add(t)) continue;
            Help.Entry h = t.getQualifiedName().toString().startsWith("java.") ? Help.of(t.getSimpleName().toString(), name) : null;
            if (h != null) return h;
            for (TypeMirror up : code.types.directSupertypes(t.asType())) if (up instanceof DeclaredType d) next.add((TypeElement) d.asElement());
        }
        return owner == null ? null : Help.of(owner.getSimpleName().toString(), name);
    }

    /** "O(1) for HashMap, O(log n) for TreeMap" is just "O(1)" once you know it's a HashMap. */
    static String cost(String cost, String type) {
        for (String part : cost.split(", ")) if (part.endsWith(" for " + type)) return part.substring(0, part.length() - 5 - type.length());
        return cost;
    }

    /** How much better a value of this type fits the spot. */
    private int fit(TypeMirror t) {
        if (expected == null || bad(t) || t.getKind() == TypeKind.VOID || t.getKind() == TypeKind.EXECUTABLE) return 0;
        try {
            if (code.types.isSameType(t, expected)) return 130;
            if (expected.toString().equals("java.lang.Object")) return 0;
            return code.types.isAssignable(t, expected) ? 100 : 0;
        } catch (IllegalArgumentException e) {
            return 0;
        }
    }

    /** The type the code around an expression wants, or null. */
    private TypeMirror expected(TreePath at) {
        Tree inner = at.getLeaf();
        TreePath out = at.getParentPath();
        try {
            while (out != null && out.getLeaf() instanceof ParenthesizedTree && !(out.getParentPath().getLeaf() instanceof StatementTree)) { inner = out.getLeaf(); out = out.getParentPath(); }
            if (out == null) return null;
            final Tree me = inner;
            final TreePath up = out;
            TypeMirror yes = code.types.getPrimitiveType(TypeKind.BOOLEAN);
            TypeMirror t = switch (up.getLeaf()) {
                case VariableTree v when v.getInitializer() == me && v.getType() != null -> code.trees.getTypeMirror(new TreePath(up, v.getType()));
                case AssignmentTree a when a.getExpression() == me -> code.trees.getTypeMirror(new TreePath(up, a.getVariable()));
                case ReturnTree r -> returns(up);
                case ParenthesizedTree p -> up.getParentPath().getLeaf() instanceof IfTree || up.getParentPath().getLeaf() instanceof WhileLoopTree ? yes : null;
                case BinaryTree b -> switch (b.getKind()) {
                    case CONDITIONAL_AND, CONDITIONAL_OR -> yes;
                    default -> code.trees.getTypeMirror(new TreePath(up, b.getLeftOperand() == me ? b.getRightOperand() : b.getLeftOperand()));
                };
                case MethodInvocationTree m when m.getArguments().contains(me) -> argument(up, m.getMethodSelect(), m.getArguments().indexOf(me), m.getArguments().size());
                case NewClassTree n when n.getArguments().contains(me) -> argument(up, n, n.getArguments().indexOf(me), n.getArguments().size());
                default -> null;
            };
            if (!bad(t) && t instanceof DeclaredType d) wanted = d.asElement().getSimpleName().toString();
            else if (up.getLeaf() instanceof VariableTree v && v.getType() != null) wanted = v.getType().toString().replaceFirst("<.*", ""); // not imported yet
            return bad(t) ? null : t;
        } catch (RuntimeException e) {
            return null;
        }
    }

    private TypeMirror returns(TreePath p) {
        for (; p != null; p = p.getParentPath()) {
            if (p.getLeaf() instanceof LambdaExpressionTree) return null;
            if (p.getLeaf() instanceof MethodTree m) return m.getReturnType() == null ? null : code.trees.getTypeMirror(new TreePath(p, m.getReturnType()));
        }
        return null;
    }

    private TypeMirror argument(TreePath call, ExpressionTree method, int index, int count) {
        TypeMirror found = null;
        for (Candidate c : candidates(call, method)) {
            if (c.type().getParameterTypes().size() != count || index >= count) continue;
            TypeMirror t = c.type().getParameterTypes().get(index);
            if (found != null && !code.types.isSameType(found, t)) return null;
            found = t;
        }
        return found;
    }

    // ---------------------------------------------------------------- names in scope

    private boolean around(Tree t) {
        CompilationUnitTree u = code.units.get(file);
        return code.start(u, t) >= 0 && code.end(u, t) <= from;
    }

    private void local(TreePath in, VariableTree v, int depth) {
        if (v.getName().isEmpty() || v.getName().contentEquals(HOLE)) return;
        Element e = code.trees.getElement(new TreePath(in, v));
        TypeMirror t = e == null ? null : e.asType();
        Item i = new Item(v.getName().toString(), "variable", 450 - Math.min(depth, 20) + (t == null ? 0 : fit(t)));
        i.detail = bad(t) ? "" : Code.show(t);
        if (!items.containsKey(i.label)) items.put(i.label, i);
        if (!bad(t)) loopable.putIfAbsent(i.label, t);
    }

    private final Map<String, TypeMirror> loopable = new LinkedHashMap<>();

    private void bindings(TreePath in, Tree condition, int depth) {
        if (condition == null) return;
        new TreePathScanner<Void, Void>() {
            @Override public Void visitBindingPattern(BindingPatternTree t, Void v) {
                if (around(t.getVariable())) local(getCurrentPath(), t.getVariable(), depth);
                return super.visitBindingPattern(t, v);
            }
        }.scan(new TreePath(in, condition), null);
    }

    private void statements(TreePath in, List<? extends StatementTree> all, int depth) {
        if (all == null) return;
        for (StatementTree s : all) {
            if (!around(s)) break;
            if (s instanceof VariableTree v) local(in, v, depth);
            else if (s instanceof ClassTree c && code.trees.getElement(new TreePath(in, c)) instanceof TypeElement t) type(t, 350);
            else if (s instanceof IfTree i && i.getCondition().toString().startsWith("(!")) bindings(new TreePath(in, i), i.getCondition(), depth);
        }
    }

    private void scope(boolean typesOnly) {
        TreePath p = hole != null ? hole : around();
        boolean fixed = false;
        int depth = 0;
        for (; p != null; p = p.getParentPath(), depth++) {
            if (!typesOnly) switch (p.getLeaf()) {
                case BlockTree b -> statements(p, b.getStatements(), depth);
                case CaseTree c -> {
                    statements(p, c.getStatements(), depth);
                    for (CaseLabelTree l : c.getLabels()) bindings(p, l, depth);
                }
                case ForLoopTree f -> { for (StatementTree s : f.getInitializer()) if (s instanceof VariableTree v && around(v)) local(p, v, depth); }
                case EnhancedForLoopTree f -> { if (around(f.getExpression())) local(p, f.getVariable(), depth); }
                case LambdaExpressionTree l -> { for (VariableTree v : l.getParameters()) local(p, v, depth); }
                case MethodTree m -> {
                    for (VariableTree v : m.getParameters()) local(p, v, depth);
                    fixed |= m.getModifiers().getFlags().contains(Modifier.STATIC);
                }
                case TryTree t -> { for (Tree r : t.getResources()) if (r instanceof VariableTree v && around(v)) local(p, v, depth); }
                case CatchTree c -> local(p, c.getParameter(), depth);
                case IfTree i -> { if (around(i.getCondition())) bindings(p, i.getCondition(), depth); }
                case WhileLoopTree w -> { if (around(w.getCondition())) bindings(p, w.getCondition(), depth); }
                case ConditionalExpressionTree c -> { if (around(c.getCondition())) bindings(p, c.getCondition(), depth); }
                case BinaryTree b -> { if (around(b.getLeftOperand())) bindings(p, b.getLeftOperand(), depth); }
                default -> { }
            }
            if (p.getLeaf() instanceof ClassTree c && code.trees.getElement(p) instanceof TypeElement t && t.asType() instanceof DeclaredType d) {
                for (TypeParameterElement x : t.getTypeParameters()) word(x.getSimpleName().toString(), "type", 300);
                for (Element m : code.elements.getAllMembers(t)) {
                    if (m.getKind() == ElementKind.CONSTRUCTOR || typesOnly && !(m instanceof TypeElement)) continue;
                    if (fixed && !m.getModifiers().contains(Modifier.STATIC) && !(m instanceof TypeElement)) continue;
                    if (m.getEnclosingElement() != t && m.getModifiers().contains(Modifier.PRIVATE)) continue;
                    Item local = items.get(m.getSimpleName().toString());
                    if (local != null && local.kind.equals("variable")) continue;
                    add(m, d, 400 - Math.min(depth, 20), false);
                    if (m instanceof VariableElement f) loopable.putIfAbsent(f.getSimpleName().toString(), f.asType());
                }
                fixed |= c.getModifiers().getFlags().contains(Modifier.STATIC);
            }
        }
    }

    private void enumValues() {
        if (expected == null || declared(expected) == null || declared(expected).asElement().getKind() != ElementKind.ENUM) return;
        TypeElement t = (TypeElement) declared(expected).asElement();
        for (Element c : t.getEnclosedElements()) if (c.getKind() == ElementKind.ENUM_CONSTANT) {
            Item i = new Item(t.getSimpleName() + "." + c.getSimpleName(), "constant", 560);
            i.detail = t.getSimpleName().toString();
            put(i);
        }
    }

    private void cases() {
        TreePath p = hole != null ? hole : around();
        for (; p != null; p = p.getParentPath()) {
            ExpressionTree on = p.getLeaf() instanceof SwitchTree s ? s.getExpression() : p.getLeaf() instanceof SwitchExpressionTree s ? s.getExpression() : null;
            if (on == null) continue;
            TypeMirror type = code.trees.getTypeMirror(new TreePath(p, on));
            if (type == null || declared(type) == null) return;
            TypeElement t = (TypeElement) declared(type).asElement();
            if (t.getKind() == ElementKind.ENUM) {
                for (Element c : t.getEnclosedElements()) if (c.getKind() == ElementKind.ENUM_CONSTANT) word(c.getSimpleName().toString(), "constant", 500);
            } else for (TypeMirror sub : t.getPermittedSubclasses()) {
                Element s = code.types.asElement(sub);
                String name = Code.show(sub), simple = s.getSimpleName().toString();
                Item i = new Item(name, "type", 500);
                i.insert = name + " ${1:" + simple.toLowerCase().charAt(0) + "} -> $0";
                i.snippet = true;
                i.help = help(s, null);
                put(i);
            }
            word("null", "keyword", 100);
            return;
        }
    }

    // ---------------------------------------------------------------- types and imports

    static String kind(TypeElement t) {
        return switch (t.getKind()) { case INTERFACE, ANNOTATION_TYPE -> "interface"; case ENUM -> "enum"; case RECORD -> "record"; default -> "class"; };
    }

    private void type(TypeElement t, int score) {
        Item i = new Item(t.getSimpleName().toString(), "type", score);
        i.detail = kind(t);
        i.help = help(t, null);
        put(i);
    }

    private void types(int bonus) {
        for (CompilationUnitTree u : code.units.values()) for (Tree t : u.getTypeDecls())
            if (t instanceof ClassTree c && code.trees.getElement(new TreePath(new TreePath(u), c)) instanceof TypeElement e) type(e, 330 + bonus);
        for (Importable i : importable) {
            if (sources.containsKey(i.name()) || match(i.name()) == 0) continue;
            Item x = new Item(i.name(), "type", bonus + (i.pack().equals("desk") ? 320 : COMMON.contains(i.name()) ? 280 : i.name().endsWith("Exception") || i.name().endsWith("Error") ? 60 : 110) - PACKAGES.indexOf(i.pack()));
            x.detail = i.pack();
            x.extra = importEdit(i);
            x.help = typeHelp(i);
            put(x);
        }
    }

    private String typeHelp(Importable i) {
        if (Help.TYPES.containsKey(i.name())) return Help.TYPES.get(i.name());
        TypeElement t = i.pack().equals("desk") ? code.elements.getTypeElement("desk." + i.name()) : null;
        return t == null ? "" : help(t, null);
    }

    /** After "new". */
    private void creations() {
        List<String> usual = USUAL.getOrDefault(wanted, List.of(wanted));
        for (Importable i : importable) {
            if (!i.concrete() || sources.containsKey(i.name()) || match(i.name()) == 0) continue;
            int at = usual.indexOf(i.name());
            Item x = new Item(i.name(), "type", at >= 0 ? 700 - at : i.pack().equals("desk") ? 320 : COMMON.contains(i.name()) ? 280 : 100);
            x.detail = i.pack();
            x.params = i.generic() ? "<>" : "";
            x.extra = importEdit(i);
            x.help = typeHelp(i);
            create(x, i.generic(), i.needsArguments());
        }
        for (TreePath p = hole; p != null; p = p.getParentPath()) if (p.getLeaf() instanceof ClassTree c)
            for (Tree m : c.getMembers()) if (m instanceof ClassTree n && code.trees.getElement(new TreePath(p, n)) instanceof TypeElement t) creation(t, wanted);
        for (CompilationUnitTree u : code.units.values()) for (Tree t : u.getTypeDecls())
            if (t instanceof ClassTree c && code.trees.getElement(new TreePath(new TreePath(u), c)) instanceof TypeElement e) creation(e, wanted);
        for (String s : List.of("int", "long", "double", "boolean")) {
            Item x = new Item(s, "keyword", expected != null && expected.toString().equals(s + "[]") ? 700 : 60);
            x.insert = s + "[$0]";
            x.params = "[]";
            x.snippet = true;
            put(x);
        }
    }

    private void creation(TypeElement t, String wanted) {
        if (t.getKind().isInterface() || t.getKind() == ElementKind.ENUM || t.getModifiers().contains(Modifier.ABSTRACT)) return;
        boolean bare = t.getEnclosedElements().stream().anyMatch(c -> c instanceof ExecutableElement x && c.getKind() == ElementKind.CONSTRUCTOR && x.getParameters().isEmpty());
        Item x = new Item(t.getSimpleName().toString(), "type", t.getSimpleName().contentEquals(wanted) ? 700 : 360);
        x.detail = kind(t);
        create(x, !t.getTypeParameters().isEmpty(), !bare);
    }

    private void create(Item x, boolean generic, boolean needsArguments) {
        if (to >= text.length() || text.charAt(to) != '(' && text.charAt(to) != '<') {
            x.insert = x.label + (generic ? "<>" : "") + (needsArguments ? "($0)" : "()");
            x.snippet = needsArguments;
        }
        put(x);
    }

    /** The import line to add, or null if the type is already visible. */
    private Object importEdit(Importable i) {
        if (i.pack().equals("java.lang")) return null;
        int at = -1, top = 0;
        List<Token> t = tokens.stream().filter(x -> !x.comment()).toList();
        for (int k = 0; k < t.size(); k++) {
            if (t.get(k).is("package") || t.get(k).is("import")) {
                StringBuilder name = new StringBuilder();
                boolean isImport = t.get(k).is("import");
                while (++k < t.size() && !t.get(k).is(";") && !t.get(k).is("import")) name.append(t.get(k).text());
                if (isImport && (name.toString().equals(i.pack() + ".*") || name.toString().equals(i.pack() + "." + i.name()))) return null;
                int end = text.indexOf('\n', k < t.size() ? t.get(k).from() : text.length());
                if (end < 0) end = text.length();
                if (!isImport || at < 0 || (i.pack() + ".*").compareTo(name.toString()) > 0) at = Math.min(text.length(), end + 1);
                if (isImport) top = 1;
            } else break;
        }
        if (at < 0) at = 0;
        String add = "import " + i.pack() + ".*;\n" + (top == 0 ? "\n" : "");
        return Day.map("from", at, "to", at, "text", (at > 0 && text.charAt(at - 1) != '\n' ? "\n" : "") + add);
    }

    private void imports(String typed) {
        String pack = typed.endsWith(".") ? typed.substring(0, typed.length() - 1).strip() : "";
        boolean end = to >= text.length() || text.charAt(to) != ';';
        Set<String> next = new HashSet<>();
        for (String p : PACKAGES) if (pack.isEmpty() || p.startsWith(pack + ".")) {
            String rest = pack.isEmpty() ? p : p.substring(pack.length() + 1);
            next.add(rest.contains(".") ? rest.substring(0, rest.indexOf('.')) : rest);
        }
        for (String s : next) word(s, "package", 500);
        if (pack.isEmpty()) for (String p : PACKAGES) if (!p.equals("java.lang")) {
            Item i = new Item(p + ".*", "package", 400 - PACKAGES.indexOf(p));
            if (end) i.insert += ";";
            put(i);
        }
        if (PACKAGES.contains(pack)) {
            Item all = new Item("*", "package", 600);
            all.detail = "everything in " + pack;
            if (end) all.insert = "*;";
            put(all);
        }
        for (Importable i : importable) if (i.pack().equals(pack)) {
            Item x = new Item(i.name(), "type", COMMON.contains(i.name()) ? 450 : 200);
            x.detail = i.kind();
            if (end) x.insert += ";";
            put(x);
        }
    }

    // ---------------------------------------------------------------- snippets

    private void snippet(String label, String detail, String body, int score) {
        int line = text.lastIndexOf('\n', from - 1) + 1, n = 0;
        while (line + n < from && Character.isWhitespace(text.charAt(line + n))) n++;
        Item i = new Item(label, "snippet", score);
        i.detail = detail;
        i.insert = body.replace("\n", "\n" + text.substring(line, line + n));
        i.snippet = true;
        items.put(label + " ", i); // the space lets "for" the keyword and "for" the snippet both show
    }

    private void snippets() {
        snippet("fori", "count with an int", "for (int ${1:i} = 0; ${1:i} < ${2:n}; ${1:i}++) {\n    $0\n}", 260);
        String each = "for (${1:Order} ${2:order} : ${3:orders}) {\n    $0\n}";
        for (Map.Entry<String, TypeMirror> e : loopable.entrySet()) {
            TypeMirror item = e.getValue() instanceof ArrayType a ? a.getComponentType() : null;
            if (item == null && declared(e.getValue()) instanceof DeclaredType d && d.getTypeArguments().size() == 1
                && d.getTypeArguments().getFirst() instanceof DeclaredType x && !d.asElement().getSimpleName().toString().matches("Comparator|Class|Optional|Supplier|Consumer|Predicate|Iterator")) item = x;
            if (item == null) continue;
            String type = Code.show(item), base = type.replaceAll("<.*>|\\[]", "").replaceAll("^.*\\.", "");
            String name = item.getKind().isPrimitive() || Set.of("Integer", "Long", "Double", "String").contains(base) ? "x" : Character.toLowerCase(base.charAt(0)) + base.substring(1);
            if (loopable.containsKey(name) || !Tokens.identifier(name)) name = name.substring(0, 1);
            each = "for (" + type + " ${1:" + name + "} : ${2:" + e.getKey() + "}) {\n    $0\n}";
            break;
        }
        snippet("foreach", "loop over a collection", each, 260);
        snippet("sout", "print a line", "System.out.println($0);", 260);
        snippet("if", "if block", "if (${1:condition}) {\n    $0\n}", 235);
        snippet("ifelse", "if and else", "if (${1:condition}) {\n    $0\n} else {\n    \n}", 200);
        snippet("while", "while loop", "while (${1:condition}) {\n    $0\n}", 235);
        snippet("switch", "switch with arrows", "switch (${1:value}) {\n    case ${2:A} -> $0;\n    default -> {}\n}", 235);
        snippet("try", "catch an exception", "try {\n    $0\n} catch (${1:Exception} e) {\n    throw new IllegalStateException(e);\n}", 235);
    }

    private void classSnippets() {
        String name = file;
        for (TreePath p = hole != null ? hole : around(); p != null; p = p.getParentPath()) if (p.getLeaf() instanceof ClassTree c) {
            name = c.getSimpleName().toString();
            if (code.trees.getElement(p) instanceof TypeElement t) overrides(t);
            break;
        }
        snippet("psf", "constant", "private static final ${1:int} ${2:NAME} = $0;", 260);
        snippet("method", "new method", "private ${1:void} ${2:name}(${3}) {\n    $0\n}", 250);
        snippet("main", "program start", "public static void main(String[] args) {\n    $0\n}", 230);
        snippet("ctor", "constructor", name + "(${1}) {\n    $0\n}", 230);
        snippet("rec", "small data type", "private record ${1:Name}(${2:int value}) {}", 230);
    }

    /** Methods the class promised by implementing an interface. */
    private void overrides(TypeElement t) {
        if (t.getKind().isInterface()) return;
        List<? extends Element> all = code.elements.getAllMembers(t);
        for (Element m : all) {
            boolean text = m.getSimpleName().contentEquals("toString") && ((ExecutableElement) m).getParameters().isEmpty();
            if (!(m instanceof ExecutableElement x) || m.getEnclosingElement() == t || !text && !m.getModifiers().contains(Modifier.ABSTRACT)) continue;
            ExecutableType type = (ExecutableType) code.types.asMemberOf((DeclaredType) t.asType(), m);
            String params = "(" + String.join(", ", params(x, type)) + ")";
            Item i = new Item(m.getSimpleName().toString(), "method", text ? 200 : 480);
            i.params = params;
            i.detail = text ? "how it prints" : "from " + m.getEnclosingElement().getSimpleName();
            i.insert = "@Override public " + Code.show(type.getReturnType()) + " " + i.label + params + " {\n        $0\n    }";
            i.snippet = true;
            put(i);
        }
    }

    // ---------------------------------------------------------------- parameter help

    record Candidate(ExecutableElement method, ExecutableType type) {}

    /** Every overload a call could mean. */
    private List<Candidate> candidates(TreePath call, ExpressionTree method) {
        List<Candidate> out = new ArrayList<>();
        DeclaredType on = null;
        String name;
        if (method instanceof NewClassTree n) {
            on = declared(code.trees.getTypeMirror(new TreePath(call, n.getIdentifier())));
            name = "<init>";
        } else if (method instanceof MemberSelectTree s) {
            TypeMirror t = code.trees.getTypeMirror(new TreePath(new TreePath(call, s), s.getExpression()));
            on = t == null ? null : declared(t);
            name = s.getIdentifier().toString();
        } else if (method instanceof IdentifierTree i) {
            name = i.getName().toString();
            for (TreePath p = call; p != null && on == null; p = p.getParentPath())
                if (p.getLeaf() instanceof ClassTree && code.trees.getElement(p) instanceof TypeElement t
                    && (name.equals("this") || code.elements.getAllMembers(t).stream().anyMatch(m -> m.getSimpleName().contentEquals(name)))) on = (DeclaredType) t.asType();
        } else return out;
        if (on == null) return out;
        String wanted = name.equals("this") ? "<init>" : name;
        for (Element m : code.elements.getAllMembers((TypeElement) on.asElement())) {
            if (!(m instanceof ExecutableElement x) || !m.getSimpleName().contentEquals(wanted)) continue;
            boolean mine = sources.containsKey(((TypeElement) on.asElement()).getQualifiedName().toString().replaceFirst("\\..*", ""));
            if (!mine && !m.getModifiers().contains(Modifier.PUBLIC)) continue;
            try {
                out.add(new Candidate(x, (ExecutableType) code.types.asMemberOf(on, m)));
            } catch (IllegalArgumentException e) {
                out.add(new Candidate(x, (ExecutableType) m.asType()));
            }
        }
        out.sort(Comparator.comparingInt(c -> c.method().getParameters().size()));
        return out;
    }

    Map<String, Object> signature() throws IOException {
        Map<String, Object> none = Day.map("signatures", List.of());
        List<Token> before = tokens.stream().filter(t -> t.from() < pos && !t.comment()).toList();
        int depth = 0, active = 0, open = -1;
        for (int i = before.size() - 1; i >= 0 && open < 0; i--) {
            Token t = before.get(i);
            if (t.kind() != Kind.SYMBOL) continue;
            if (t.is(")") || t.is("]") || t.is("}")) depth++;
            else if (t.is("(") || t.is("[") || t.is("{")) {
                if (depth > 0) depth--;
                else if (t.is("(")) open = i;
                else return none;
            } else if (depth == 0 && t.is(";")) return none;
            else if (depth == 0 && t.is(",") && !insideTypes(before, i)) active++;
        }
        if (open < 1) return none;
        int name = open - 1;
        if (before.get(name).kind() == Kind.SYMBOL && before.get(name).text().startsWith(">")) {
            for (int d = 0; name >= 0; name--) {
                Token t = before.get(name);
                if (t.kind() == Kind.SYMBOL && t.text().matches(">+")) d += t.text().length();
                if (t.is("<") && --d == 0) { name--; break; }
            }
        }
        if (name < 0 || !(before.get(name).name() || before.get(name).is("this"))) return none;
        int at = before.get(name).from(), paren = before.get(open).to();
        Token last = before.getLast();
        boolean gap = last.kind() == Kind.SYMBOL && !Set.of(")", "]", "}").contains(last.text());
        String filled = text.substring(0, pos) + (gap ? HOLE : "") + (pos == to ? closers(before) : "") + text.substring(pos);
        Map<String, String> all = new LinkedHashMap<>(sources);
        all.put(file, filled);
        code = new Code(library, all, true);
        CompilationUnitTree u = code.units.get(file);
        TreePath[] call = new TreePath[1];
        new Walk() {
            @Override public Void visitMethodInvocation(MethodInvocationTree t, Void v) {
                ExpressionTree m = t.getMethodSelect();
                int start = m instanceof MemberSelectTree s ? code.end(u, m) - s.getIdentifier().length() : code.start(u, m);
                if (start == at) call[0] = getCurrentPath();
                return super.visitMethodInvocation(t, v);
            }
            @Override public Void visitNewClass(NewClassTree t, Void v) {
                if (code.start(u, t.getIdentifier()) <= at && at < code.end(u, t.getIdentifier())) call[0] = getCurrentPath();
                return super.visitNewClass(t, v);
            }
        }.scan(u, null);
        if (call[0] == null) return none;
        ExpressionTree method = call[0].getLeaf() instanceof MethodInvocationTree m ? m.getMethodSelect() : (NewClassTree) call[0].getLeaf();
        List<Candidate> found = candidates(call[0], method);
        if (found.isEmpty()) return none;
        Element chosen = code.trees.getElement(call[0]);
        int best = -1;
        List<Object> out = new ArrayList<>();
        for (int i = 0; i < found.size(); i++) {
            Candidate c = found.get(i);
            int n = c.method().getParameters().size();
            if (best < 0 && (n > active || c.method().isVarArgs() || n == 0 && active == 0 && found.size() == 1)) best = i;
            DeclaredType on = method instanceof MemberSelectTree s ? declared(code.trees.getTypeMirror(new TreePath(new TreePath(call[0], s), s.getExpression()))) : null;
            boolean constructor = c.method().getKind() == ElementKind.CONSTRUCTOR;
            out.add(Day.map("name", constructor ? c.method().getEnclosingElement().getSimpleName().toString() : c.method().getSimpleName().toString(),
                "params", params(c.method(), c.type()), "returns", constructor ? "" : Code.show(c.type().getReturnType()), "help", help(c.method(), on)));
        }
        for (int i = 0; i < found.size(); i++) if (found.get(i).method().equals(chosen) && found.get(i).method().getParameters().size() > active) best = i;
        if (best < 0) best = found.size() - 1;
        ExecutableElement shown = found.get(best).method();
        if (shown.isVarArgs()) active = Math.min(active, shown.getParameters().size() - 1);
        return Day.map("signatures", out, "active", best, "param", active, "at", at, "open", paren);
    }

    /** True for the comma in new HashMap<Long, Integer>. */
    private static boolean insideTypes(List<Token> t, int comma) {
        for (int i = comma - 1; i > 0; i--) {
            if (t.get(i).is("<")) return t.get(i - 1).name() && Character.isUpperCase(t.get(i - 1).text().charAt(0));
            if (!t.get(i).name() && !Set.of(",", ".", "?", "[", "]", "extends", "super", ">").contains(t.get(i).text())) return false;
        }
        return false;
    }
}
