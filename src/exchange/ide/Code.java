package exchange.ide;

import com.sun.source.tree.*;
import com.sun.source.util.JavacTask;
import com.sun.source.util.SourcePositions;
import com.sun.source.util.TreePath;
import com.sun.source.util.TreePathScanner;
import com.sun.source.util.Trees;
import java.io.IOException;
import java.io.StringWriter;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.lang.model.element.*;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.Elements;
import javax.lang.model.util.Types;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.FileObject;
import javax.tools.ForwardingJavaFileManager;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileManager;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.StandardLocation;
import javax.tools.ToolProvider;

/** One look at the player's files by the real compiler: trees, types, and problems. Nothing is written. */
final class Code {
    /** A place where a name is used or declared. */
    record Ref(String file, int from, int to, Element element, boolean declared, TreePath path) {}

    final Map<String, String> sources;
    final JavacTask task;
    final Trees trees;
    final SourcePositions at;
    final Elements elements;
    final Types types;
    final Map<String, CompilationUnitTree> units = new LinkedHashMap<>();
    final List<Diagnostic<? extends JavaFileObject>> problems;
    /** True if the code doesn't follow Java's grammar yet, so types may be missing. */
    final boolean brokenSyntax;
    private List<Ref> refs;

    private static final class Memory extends SimpleJavaFileObject {
        final String text;
        Memory(String name, String text) {
            super(URI.create("string:///" + name + ".java"), Kind.SOURCE);
            this.text = text;
        }
        @Override public CharSequence getCharContent(boolean ignore) { return text; }
    }

    /** Shared by every look, because opening the Java library is the slow part. Not safe for two threads at once. */
    static JavaFileManager library(Path classes) throws IOException {
        StandardJavaFileManager files = ToolProvider.getSystemJavaCompiler().getStandardFileManager(null, null, StandardCharsets.UTF_8);
        files.setLocationFromPaths(StandardLocation.CLASS_PATH, List.of(classes));
        return new ForwardingJavaFileManager<JavaFileManager>(files) {
            @Override public boolean isSameFile(FileObject a, FileObject b) {
                return a == b || !(a instanceof Memory) && !(b instanceof Memory) && super.isSameFile(a, b);
            }
        };
    }

    /** @param deep false to stop after reading the syntax */
    Code(JavaFileManager library, Map<String, String> sources, boolean deep) throws IOException {
        this.sources = sources;
        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        DiagnosticCollector<JavaFileObject> found = new DiagnosticCollector<>();
        List<Memory> files = new ArrayList<>();
        sources.forEach((name, text) -> files.add(new Memory(name, text)));
        // The last option keeps types available after a syntax error.
        task = (JavacTask) javac.getTask(new StringWriter(), library, found,
            List.of("-proc:none", "-Xlint:none", "-implicit:none", "-XDshould-stop.ifError=FLOW"), null, files);
        trees = Trees.instance(task);
        at = trees.getSourcePositions();
        elements = task.getElements();
        types = task.getTypes();
        for (CompilationUnitTree u : task.parse()) units.put(nameOf(u), u);
        List<Diagnostic<? extends JavaFileObject>> first = List.copyOf(found.getDiagnostics());
        brokenSyntax = first.stream().anyMatch(d -> d.getKind() == Diagnostic.Kind.ERROR);
        if (deep) {
            try {
                task.analyze();
            } catch (IllegalStateException | AssertionError e) {
                // javac can trip over badly broken code. The syntax is still useful.
            }
        }
        // The compiler normally stops at syntax errors, since everything after them is guesswork.
        problems = brokenSyntax ? first : List.copyOf(found.getDiagnostics());
    }

    private static String nameOf(CompilationUnitTree u) { return name(u.getSourceFile()); }
    static String name(JavaFileObject o) { return o == null ? "" : o.getName().replaceFirst("^.*/", "").replaceFirst("\\.java$", ""); }

    int start(CompilationUnitTree u, Tree t) { return (int) at.getStartPosition(u, t); }
    int end(CompilationUnitTree u, Tree t) { return (int) at.getEndPosition(u, t); }

    /** The declaration's own name inside its tree, or -1 for things the compiler made up. */
    int nameAt(CompilationUnitTree u, Tree t, String name) {
        String text = sources.get(nameOf(u));
        int from = start(u, t), end = end(u, t);
        if (from < 0 || end < from || end > text.length()) return -1;
        Tree before = t instanceof MethodTree m ? m.getReturnType() == null ? m.getModifiers() : m.getReturnType()
            : t instanceof VariableTree v ? v.getType() : t instanceof ClassTree c ? c.getModifiers() : null;
        int skip = before == null ? -1 : end(u, before);
        if (skip > from && skip < end) from = skip;
        List<Tokens.Token> tokens = Tokens.code(text.substring(from, end));
        for (int i = 0; i < tokens.size(); i++) {
            Tokens.Token k = tokens.get(i);
            if (!k.is(name)) continue;
            String next = i + 1 < tokens.size() ? tokens.get(i + 1).text() : "";
            boolean fits = t instanceof MethodTree ? next.equals("(") || next.equals("{") : t instanceof ClassTree || !next.equals(".") && !next.equals("<");
            if (fits) return from + k.from();
        }
        return -1;
    }

    /** Every name in the player's files that the compiler could place. */
    List<Ref> refs() {
        if (refs != null) return refs;
        List<Ref> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Map.Entry<String, CompilationUnitTree> e : units.entrySet()) {
            String file = e.getKey(), text = sources.get(file);
            CompilationUnitTree u = e.getValue();
            new TreePathScanner<Void, Void>() {
                void add(int from, String name, boolean declared) {
                    Element el = trees.getElement(getCurrentPath());
                    if (el == null || from < 0 || !text.startsWith(name, from)) return;
                    int to = from + name.length();
                    if (to < text.length() && Character.isJavaIdentifierPart(text.charAt(to))) return;
                    if (from > 0 && Character.isJavaIdentifierPart(text.charAt(from - 1))) return;
                    if (seen.add(file + from)) out.add(new Ref(file, from, to, el, declared, getCurrentPath()));
                }
                @Override public Void visitIdentifier(IdentifierTree t, Void v) {
                    add(start(u, t), t.getName().toString(), false);
                    return super.visitIdentifier(t, v);
                }
                @Override public Void visitMemberSelect(MemberSelectTree t, Void v) {
                    add(end(u, t) - t.getIdentifier().length(), t.getIdentifier().toString(), false);
                    return super.visitMemberSelect(t, v);
                }
                @Override public Void visitMemberReference(MemberReferenceTree t, Void v) {
                    String name = t.getMode() == MemberReferenceTree.ReferenceMode.NEW ? "new" : t.getName().toString();
                    add(end(u, t) - name.length(), name, false);
                    return super.visitMemberReference(t, v);
                }
                @Override public Void visitVariable(VariableTree t, Void v) {
                    add(nameAt(u, t, t.getName().toString()), t.getName().toString(), true);
                    return super.visitVariable(t, v);
                }
                @Override public Void visitMethod(MethodTree t, Void v) {
                    String name = t.getReturnType() == null && getCurrentPath().getParentPath().getLeaf() instanceof ClassTree c
                        ? c.getSimpleName().toString() : t.getName().toString();
                    add(nameAt(u, t, name), name, true);
                    return super.visitMethod(t, v);
                }
                @Override public Void visitClass(ClassTree t, Void v) {
                    if (!t.getSimpleName().isEmpty()) add(nameAt(u, t, t.getSimpleName().toString()), t.getSimpleName().toString(), true);
                    return super.visitClass(t, v);
                }
            }.scan(u, null);
        }
        return refs = out;
    }

    Ref refAt(String file, int pos) {
        Ref best = null;
        for (Ref r : refs())
            if (r.file().equals(file) && r.from() <= pos && pos <= r.to() && (best == null || pos < r.to())) best = r;
        return best;
    }

    /** Parts of a record that share one name count as one thing: the component, its field, accessor, and parameter. */
    Element same(Element e) {
        if (e.getKind() == ElementKind.CONSTRUCTOR) return e.getEnclosingElement();
        Element in = e.getEnclosingElement();
        if (e.getKind() == ElementKind.PARAMETER && in.getKind() == ElementKind.CONSTRUCTOR && in.getEnclosingElement().getKind() == ElementKind.RECORD
            && ((ExecutableElement) in).getParameters().size() == ((TypeElement) in.getEnclosingElement()).getRecordComponents().size()) in = in.getEnclosingElement();
        if (in == null || in.getKind() != ElementKind.RECORD || e.getModifiers().contains(Modifier.STATIC)) return e;
        if (e instanceof ExecutableElement m && !m.getParameters().isEmpty()) return e;
        for (RecordComponentElement c : ((TypeElement) in).getRecordComponents()) if (c.getSimpleName().equals(e.getSimpleName())) return c;
        return e;
    }

    List<Ref> usages(Element target) {
        Element want = same(target);
        return refs().stream().filter(r -> same(r.element()).equals(want)).toList();
    }

    static String show(TypeMirror t) { return t == null ? "" : shorten(t.toString()); }

    /** java.util.List<desk.Order> becomes List<Order>. */
    static String shorten(String s) {
        return s.replaceAll("capture#\\d+ of ", "").replaceAll("@[\\w.]+\\s+", "").replaceAll("\\b(?:[a-z_][\\w]*\\.)+(?=[A-Z])", "").replaceAll(",\\s*", ", ");
    }

    static int line(String text, int pos) {
        int n = 1;
        for (int i = 0; i < pos && i < text.length(); i++) if (text.charAt(i) == '\n') n++;
        return n;
    }
}
