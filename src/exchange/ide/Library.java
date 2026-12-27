package exchange.ide;

import com.sun.source.doctree.DocCommentTree;
import com.sun.source.tree.*;
import com.sun.source.util.DocTrees;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreePathScanner;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import javax.lang.model.element.*;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.TypeMirror;
import javax.tools.SimpleJavaFileObject;
import javax.tools.JavaFileObject;
import javax.tools.ToolProvider;

/** Names, comments, and positions from source: the game's own desk types, and Java's library if its source is installed. */
final class Library {
    /** at is where the name is in the file, params is null unless it's a method. */
    record Member(String doc, List<String> params, int at) {}
    record Source(String text, Map<String, Member> members) {}

    private static final List<String> COMMON = List.of("java/util/List", "java/util/Map", "java/util/Collection", "java/util/ArrayList",
        "java/util/HashMap", "java/util/TreeMap", "java/util/PriorityQueue", "java/util/ArrayDeque", "java/util/Deque", "java/util/Queue",
        "java/util/Comparator", "java/util/Collections", "java/util/Arrays", "java/util/Iterator", "java/util/Set", "java/util/HashSet",
        "java/util/LinkedHashMap", "java/util/TreeSet", "java/util/Optional", "java/util/Objects", "java/util/NavigableMap",
        "java/util/SequencedCollection", "java/util/stream/Stream", "java/util/stream/IntStream", "java/lang/String", "java/lang/StringBuilder",
        "java/lang/Integer", "java/lang/Long", "java/lang/Double", "java/lang/Math", "java/lang/Object", "java/lang/Thread",
        "java/util/concurrent/BlockingQueue", "java/util/concurrent/ArrayBlockingQueue", "java/util/concurrent/LinkedBlockingQueue",
        "java/util/concurrent/ExecutorService", "java/util/concurrent/Executors", "java/util/concurrent/Future",
        "java/util/concurrent/ConcurrentHashMap", "java/util/concurrent/atomic/AtomicInteger", "java/util/concurrent/atomic/AtomicLong",
        "java/util/concurrent/atomic/AtomicLongArray", "java/nio/file/Files", "java/nio/file/Path", "java/io/BufferedWriter", "java/io/PrintStream");

    private final Map<String, Source> desk = new HashMap<>();
    private final Map<String, Source> java = new ConcurrentHashMap<>();

    /** Looks for src/desk under the game's folder. Missing files only mean less help. */
    Library(Path classes) {
        Path root = Path.of(System.getProperty("exchange.root", "")).toAbsolutePath();
        for (Path at : List.of(root.resolve("src/desk"), classes.toAbsolutePath().resolve("../../src/desk").normalize())) {
            if (!Files.isDirectory(at)) continue;
            try (Stream<Path> s = Files.list(at)) {
                for (Path p : s.filter(f -> f.toString().endsWith(".java")).toList()) {
                    String text = Files.readString(p).replace("\r\n", "\n");
                    desk.put("desk." + p.getFileName().toString().replace(".java", ""), read(text));
                }
                return;
            } catch (IOException | RuntimeException e) {
                // Carry on without it.
            }
        }
    }

    /** Slow, so it runs in the background. Until it's done, parameter names are guessed from their types. */
    void readJava() {
        Path zip = Path.of(System.getProperty("java.home"), "lib", "src.zip");
        if (!Files.exists(zip)) return;
        try (ZipFile z = new ZipFile(zip.toFile())) {
            for (String c : COMMON) {
                ZipEntry e = z.getEntry("java.base/" + c + ".java");
                if (e == null) continue;
                try (InputStream in = z.getInputStream(e)) {
                    Source s = read(new String(in.readAllBytes(), StandardCharsets.UTF_8));
                    java.put(c.replace('/', '.'), new Source("", s.members()));
                }
            }
        } catch (IOException | RuntimeException e) {
            // Only extra detail is lost.
        }
    }

    private static Source read(String text) throws IOException {
        Map<String, Member> out = new HashMap<>();
        JavaFileObject file = new SimpleJavaFileObject(URI.create("string:///X.java"), JavaFileObject.Kind.SOURCE) {
            @Override public CharSequence getCharContent(boolean ignore) { return text; }
        };
        JavacTask task = (JavacTask) ToolProvider.getSystemJavaCompiler().getTask(null, null, d -> {}, List.of("-proc:none"), null, List.of(file));
        DocTrees trees = DocTrees.instance(task);
        for (CompilationUnitTree u : task.parse()) new TreePathScanner<Void, String>() {
            void add(String key, String name, Tree t, List<String> params) {
                DocCommentTree d = trees.getDocCommentTree(getCurrentPath());
                String doc = d == null ? "" : tidy(d.getFirstSentence().toString().isEmpty() ? "" : text.startsWith("package desk;")
                    ? d.getFullBody().stream().map(Object::toString).collect(Collectors.joining())
                    : d.getFirstSentence().stream().map(Object::toString).collect(Collectors.joining()));
                int from = (int) trees.getSourcePositions().getStartPosition(u, t), end = (int) trees.getSourcePositions().getEndPosition(u, t), at = from;
                if (from >= 0 && end <= text.length()) for (Tokens.Token k : Tokens.code(text.substring(from, Math.min(end, from + 2000))))
                    if (k.is(name)) { at = from + k.from(); break; }
                out.putIfAbsent(key, new Member(doc, params, at));
            }
            @Override public Void visitClass(ClassTree t, String outer) {
                String name = outer == null ? t.getSimpleName().toString() : outer + "." + t.getSimpleName();
                add(name, t.getSimpleName().toString(), t, null);
                return super.visitClass(t, name);
            }
            @Override public Void visitMethod(MethodTree t, String in) {
                String name = t.getName().toString();
                add(in + "#" + name + types(t.getParameters().stream().map(p -> p.getType().toString()).toList()),
                    name.equals("<init>") ? in.substring(in.lastIndexOf('.') + 1) : name, t, t.getParameters().stream().map(p -> p.getName().toString()).toList());
                return null;
            }
            @Override public Void visitVariable(VariableTree t, String in) {
                if (in != null) add(in + "#" + t.getName(), t.getName().toString(), t, null);
                return null;
            }
        }.scan(u, null);
        return new Source(text, out);
    }

    /** Enough of the parameter types to tell overloads apart, however they were written. */
    private static String types(List<String> all) {
        return all.stream().map(s -> s.replaceAll("<.*>", "").replaceAll("^.*\\.(?=\\w)", "").replace("...", "[]")).collect(Collectors.joining(",", "(", ")"));
    }

    private static String tidy(String doc) {
        return doc.replaceAll("\\{@\\w+\\s+([^{}]*)}", "$1").replaceAll("<[^>]*>", "").replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&").replaceAll("\\s+", " ").strip();
    }

    private static TypeElement top(Element e) {
        while (e != null && !(e instanceof TypeElement t && t.getNestingKind() == NestingKind.TOP_LEVEL)) e = e.getEnclosingElement();
        return (TypeElement) e;
    }

    /** The desk file this is declared in, such as "Order", or null. */
    String file(Element e) {
        TypeElement t = top(e);
        return t != null && desk.containsKey(t.getQualifiedName().toString()) ? t.getSimpleName().toString() : null;
    }

    String text(String file) { return desk.get("desk." + file).text(); }

    Member find(Element e) {
        TypeElement t = top(e);
        if (t == null) return null;
        String name = t.getQualifiedName().toString();
        Source s = desk.containsKey(name) ? desk.get(name) : java.get(name);
        if (s == null) return null;
        if (e instanceof TypeElement) return s.members().get(path(e));
        String in = path(e.getEnclosingElement()) + "#" + e.getSimpleName();
        if (!(e instanceof ExecutableElement m)) return s.members().get(in);
        Member found = s.members().get(in + types(m.getParameters().stream().map(p -> plain(p.asType())).toList()));
        return found != null || !m.getParameters().isEmpty() ? found : s.members().get(in); // a record's accessor
    }

    private static String plain(TypeMirror t) {
        return t instanceof ArrayType a ? plain(a.getComponentType()) + "[]" : Code.show(t);
    }

    private static String path(Element e) {
        return e.getEnclosingElement() instanceof TypeElement o ? path(o) + "." + e.getSimpleName() : e.getSimpleName().toString();
    }

    List<String> params(ExecutableElement m) {
        List<String> given = m.getParameters().stream().map(p -> p.getSimpleName().toString()).toList();
        if (given.isEmpty() || !given.getFirst().matches("arg\\d+")) return given;
        if (m.getKind() == ElementKind.CONSTRUCTOR && ((TypeElement) m.getEnclosingElement()).getRecordComponents().size() == given.size())
            return ((TypeElement) m.getEnclosingElement()).getRecordComponents().stream().map(c -> c.getSimpleName().toString()).toList();
        Member s = find(m);
        if (s != null && s.params() != null && s.params().size() == given.size()) return s.params();
        Help.Entry h = Help.of(m.getEnclosingElement().getSimpleName().toString(), m.getSimpleName().toString());
        if (h != null && h.params().split(", ").length == given.size() && !h.params().isEmpty()) return List.of(h.params().split(", "));
        return m.getParameters().stream().map(p -> guess(Code.show(p.asType()))).toList();
    }

    private static String guess(String type) {
        return switch (type) {
            case "int" -> "n";
            case "long" -> "n";
            case "double", "float" -> "x";
            case "boolean" -> "yes";
            case "char" -> "c";
            case "Object" -> "o";
            case "String", "CharSequence" -> "text";
            default -> {
                String s = type.replaceAll("<.*>", "").replaceAll("\\[]|\\.\\.\\.", "").replaceAll("^.*\\.", "");
                if (s.length() < 3) yield "value";
                s = Character.toLowerCase(s.charAt(0)) + s.substring(1);
                yield Tokens.KEYWORDS.contains(s) ? "value" : s;
            }
        };
    }
}
