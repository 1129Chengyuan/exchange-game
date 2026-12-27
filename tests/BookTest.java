import java.io.OutputStream;
import java.io.PrintStream;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URLClassLoader;
import java.net.URL;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;
import javax.tools.ToolProvider;

/** Compiles every Java line in web/book.txt and runs the ones that say what they give. */
public class BookTest {
    static int checks, bad, returns;
    static void problem(String where, String what) { bad++; System.out.println("PROBLEM " + where + ": " + what); }

    public static void main(String[] args) throws Exception {
        List<String> lines = Files.readAllLines(Path.of("web/book.txt"));
        Set<String> names = new HashSet<>();
        for (String l : lines) if (l.startsWith("# ") && !names.add(l.substring(2))) problem(l, "twice");
        Path dir = Files.createTempDirectory("book-test");
        List<Path> files = new ArrayList<>();
        List<String[]> runs = new ArrayList<>(); // class, method, expected, where
        StringBuilder src = null;
        String entry = "", setup = "";
        int n = 0, rows = 0;
        for (int i = 0; i <= lines.size(); i++) {
            String l = i < lines.size() ? lines.get(i) : "# ";
            if (l.startsWith("# ")) {
                if (src != null) files.add(Files.writeString(dir.resolve("E" + n + ".java"), src.append("}\n")));
                entry = l.substring(2);
                setup = "";
                rows = 0;
                n++;
                src = new StringBuilder("import java.util.*;\n//IMPORTS\npublic class E" + n + " {\n");
            } else if (l.startsWith("import: ")) {
                StringBuilder im = new StringBuilder();
                for (String p : l.substring(8).split(", ")) im.append("import ").append(p).append("; ");
                src = new StringBuilder(src.toString().replace("//IMPORTS", im));
            } else if (l.startsWith("setup: ")) setup += l.substring(7) + "\n";
            else if (l.startsWith("see: ") || l.startsWith("pick: ")) {
                String[] to = l.startsWith("see: ") ? l.substring(5).split(", ") : new String[] {l.split(" \\| ")[1]};
                for (String s : to) if (!names.contains(s)) problem(entry, "no entry called " + s);
            } else if (l.startsWith("> ")) {
                String[] c = (l.substring(2) + " ").split(" \\| ?", -1);
                if (c.length < 3 || c[2].isBlank()) { problem(entry, "a row needs Java, Python, and a meaning: " + l); continue; }
                String java = c[0].replace("\\|", "|").strip(), gives = c.length > 4 ? c[4].strip() : "", show = "null";
                String where = entry + ", " + java;
                if (entry.startsWith("Time") && java.startsWith("Instant")) java = java.replace("Instant", "java.time.Instant");
                boolean statement = java.endsWith(";") || java.endsWith("}");
                if (statement && !gives.isEmpty()) { show = gives.substring(0, gives.indexOf(':')); gives = gives.substring(gives.indexOf(':') + 1).strip(); }
                src.append("public static Object r").append(++rows).append("() {\n").append(setup)
                    .append(statement ? java + "\nreturn " + show + ";" : "return " + java + ";").append("\n}\n");
                runs.add(new String[] {"E" + n, "r" + rows, c.length > 4 ? gives : null, where});
            } else if (l.startsWith("ex: ") || l.startsWith("ex members: ")) {
                StringBuilder body = new StringBuilder();
                boolean java = false;
                for (i++; !lines.get(i).equals("."); i++) {
                    if (lines.get(i).equals("---")) java = true;
                    else if (java) body.append(lines.get(i)).append("\n");
                    if (lines.get(i).length() > 90) problem(entry, "long line: " + lines.get(i));
                }
                if (l.startsWith("ex: ")) {
                    src.append("public static Object r").append(++rows).append("() {\n").append(setup).append(body).append("return null;\n}\n");
                    runs.add(new String[] {"E" + n, "r" + rows, null, entry + ", " + l});
                } else src.append("static class X").append(++rows).append(" {\n").append(body.toString().replaceAll("(?m)^  class ", "  static class ")).append("}\n");
            } else if (l.startsWith("ret: ")) {
                String wrong = wrongReturn(l.substring(5));
                returns++;
                if (wrong != null) problem(entry, wrong);
            } else if (!l.isBlank() && !Pattern.matches("(= |py: |say: |how: |draw: |cost: |! ).+", l)) problem(entry, "unknown line: " + l);
        }
        var javac = ToolProvider.getSystemJavaCompiler();
        var found = new javax.tools.DiagnosticCollector<javax.tools.JavaFileObject>();
        try (var fm = javac.getStandardFileManager(found, null, null)) {
            javac.getTask(null, fm, found, List.of("-d", dir.toString(), "-proc:none"), null, fm.getJavaFileObjectsFromPaths(files)).call();
        }
        for (var d : found.getDiagnostics()) if (d.getKind() == javax.tools.Diagnostic.Kind.ERROR)
            problem("compile", d.getMessage(null) + "\n    " + Files.readAllLines(Path.of(d.getSource().toUri())).get((int) d.getLineNumber() - 1));
        PrintStream out = System.out;
        if (bad == 0) try (var loader = new URLClassLoader(new URL[] {dir.toUri().toURL()})) {
            for (String[] r : runs) {
                Method m = loader.loadClass(r[0]).getMethod(r[1]);
                checks++;
                Object got;
                System.setOut(new PrintStream(OutputStream.nullOutputStream()));
                try { got = m.invoke(null); } catch (InvocationTargetException e) { got = e.getCause(); if (r[2] == null) r[2] = "no exception"; }
                finally { System.setOut(out); }
                if (r[2] != null && !text(got).strip().equals(r[2])) problem(r[3], "gives " + text(got) + " and the book says " + r[2]);
            }
        }
        try (var s = Files.walk(dir)) { for (Path p : s.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(p); }
        System.out.println(names.size() + " entries, " + checks + " Java lines run, " + returns + " return types checked" + (bad == 0 ? ", all good" : ", " + bad + " problem(s)"));
        System.exit(bad == 0 ? 0 : 1);
    }

    static final List<String> PACKAGES = List.of("java.util.", "java.lang.", "java.util.stream.", "java.util.concurrent.", "java.util.concurrent.locks.", "java.util.concurrent.atomic.", "java.nio.file.");
    static final Pattern RETURN = Pattern.compile("(static )?((?:Map\\.)?[A-Z]\\w*)\\.(\\w+)\\((.*)\\) \\| (.+?) \\|.*");

    /** Looks the method up in Java itself. Says what doesn't match, or null. */
    static String wrongReturn(String line) {
        var m = RETURN.matcher(line);
        if (!m.matches()) return "can't read: " + line;
        Class<?> type = null;
        for (String p : PACKAGES) try { type = Class.forName(p + m.group(2).replace("Map.Entry", "Map$Entry")); break; } catch (ClassNotFoundException e) { /* the next package */ }
        if (type == null) return "no class " + m.group(2);
        List<String> want = new ArrayList<>(), seen = new ArrayList<>();
        if (!m.group(4).isEmpty()) for (String p : m.group(4).split(", ")) want.add(p.substring(0, p.lastIndexOf(' ')).replace("...", "[]"));
        for (Method x : type.getMethods()) {
            if (!x.getName().equals(m.group(3)) || x.isBridge() && has(type, x.getName()) || java.lang.reflect.Modifier.isStatic(x.getModifiers()) != (m.group(1) != null)) continue;
            List<String> has = new ArrayList<>();
            for (var p : x.getGenericParameterTypes()) has.add(brief(p).replaceAll("<.*>", ""));
            if (has.equals(want) && brief(x.getGenericReturnType()).equals(m.group(5))) return null;
            seen.add(has + " gives " + brief(x.getGenericReturnType()));
        }
        return line + "\n    Java has " + seen;
    }
    /** Whether there's a normal method with this name. Some builder methods exist only as copies made by the compiler. */
    static boolean has(Class<?> type, String name) { return Arrays.stream(type.getMethods()).anyMatch(x -> x.getName().equals(name) && !x.isBridge()); }
    static String brief(java.lang.reflect.Type t) { return t.getTypeName().replaceAll("(\\w+\\.)+(?=[A-Z])", "").replace("Map$Entry", "Map.Entry").replaceAll(",(?! )", ", "); }

    static String text(Object o) {
        if (o instanceof int[] a) return Arrays.toString(a);
        if (o instanceof Object[] a) return Arrays.toString(a);
        return String.valueOf(o);
    }
}
