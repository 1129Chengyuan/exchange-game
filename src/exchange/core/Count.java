package exchange.core;

import com.sun.source.tree.*;
import com.sun.source.util.JavacTask;
import com.sun.source.util.TreePathScanner;
import java.io.IOException;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.function.Predicate;
import javax.tools.JavaCompiler;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;

/**
 * What an extra goal measures. Always a count, never a time, so the same code gets the same answer on any day.
 * It runs in the player's JVM after every market day has passed, so it can also create the player's classes and call them.
 */
public interface Count {
    long of(List<CompilationUnitTree> code) throws Throwable;

    // ---------------------------------------------------------------- reading the code

    /** Every kind of loop. Streams aren't loops here. */
    Count LOOPS = trees(t -> t instanceof ForLoopTree || t instanceof EnhancedForLoopTree || t instanceof WhileLoopTree || t instanceof DoWhileLoopTree);
    Count NULLS = trees(t -> t.getKind() == Tree.Kind.NULL_LITERAL);
    /** Lines ending in a semicolon, plus each if, loop, switch, and try. Fields don't count. */
    Count STATEMENTS = code -> {
        long[] n = new long[1];
        for (CompilationUnitTree unit : code) new TreePathScanner<Void, Void>() {
            @Override public Void scan(Tree t, Void v) {
                if (t instanceof StatementTree s && !(t instanceof BlockTree) && !(t instanceof ClassTree) && counts(s)) n[0]++;
                return super.scan(t, v);
            }
            /** Fields, parameters, and the parts of a for loop's header aren't statements of their own. */
            private boolean counts(StatementTree s) {
                Tree up = getCurrentPath() == null ? null : getCurrentPath().getLeaf();
                return switch (up) {
                    case null -> false;
                    case ClassTree c -> false;
                    case MethodTree m -> false;
                    case LambdaExpressionTree l -> false;
                    case ForLoopTree f -> f.getStatement() == s;
                    case EnhancedForLoopTree f -> f.getStatement() == s;
                    default -> !(s instanceof EmptyStatementTree);
                };
            }
        }.scan(unit, null);
        return n[0];
    };

    /** How many parts of the code match. The trees are what the compiler reads, so comments and text never count. */
    static Count trees(Predicate<Tree> match) {
        return code -> {
            long[] n = new long[1];
            for (CompilationUnitTree unit : code) new TreePathScanner<Void, Void>() {
                @Override public Void scan(Tree t, Void v) {
                    if (t != null && match.test(t)) n[0]++;
                    return super.scan(t, v);
                }
            }.scan(unit, null);
            return n[0];
        };
    }

    /** Reads the files. */
    static List<CompilationUnitTree> read(List<Path> sources) throws IOException {
        JavaCompiler javac = ToolProvider.getSystemJavaCompiler();
        try (StandardJavaFileManager files = javac.getStandardFileManager(null, null, null)) {
            JavacTask task = (JavacTask) javac.getTask(null, files, d -> {}, List.of("-proc:none"), null, files.getJavaFileObjectsFromPaths(sources));
            java.util.ArrayList<CompilationUnitTree> out = new java.util.ArrayList<>();
            task.parse().forEach(out::add);
            return out;
        }
    }

    // ---------------------------------------------------------------- running the code

    /**
     * One of the player's objects, from the constructor that takes this many values. Each time, it comes from a copy of the
     * player's classes that has never run. After a busy market day, Java may have learned to skip some objects, and that
     * depends on how busy the computer is. A new copy always gives the same number.
     */
    static Object create(String className, Object... args) throws Throwable {
        Class<?> c = new ClassLoader(Count.class.getClassLoader()) {
            @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (name.contains(".")) return super.loadClass(name, resolve); // only the player's classes have no package
                Class<?> done = findLoadedClass(name);
                if (done != null) return done;
                try (java.io.InputStream in = getResourceAsStream(name + ".class")) {
                    if (in == null) throw new ClassNotFoundException(name);
                    byte[] b = in.readAllBytes();
                    return defineClass(name, b, 0, b.length);
                } catch (IOException e) { throw new ClassNotFoundException(name, e); }
            }
        }.loadClass(className);
        for (Constructor<?> k : c.getDeclaredConstructors()) if (k.getParameterCount() == args.length) {
            k.setAccessible(true);
            try { return k.newInstance(args); } catch (InvocationTargetException e) { throw e.getCause(); }
        }
        throw new NoSuchMethodException(className + " needs a constructor taking " + args.length + " value(s)");
    }

    /**
     * A direct way to call one of the player's methods. Unlike reflection, it creates nothing itself. Object types become
     * Object, so call it with invokeExact: {@code Object r = (Object) submit.invokeExact(exchange, (Object) order)}.
     * Primitive types stay as they are.
     */
    static MethodHandle method(Object target, String name, Class<?>... types) throws ReflectiveOperationException {
        var m = target.getClass().getDeclaredMethod(name, types);
        m.setAccessible(true);
        MethodHandle h = MethodHandles.lookup().unreflect(m);
        if (java.lang.reflect.Modifier.isStatic(m.getModifiers())) h = MethodHandles.dropArguments(h, 0, Object.class); // it works in the game too
        return h.asType(MethodType.methodType(m.getReturnType(), m.getParameterTypes()).insertParameterTypes(0, Object.class).erase());
    }

    interface Step { void run(int i) throws Throwable; }

    /**
     * Bytes of new objects one step creates: the middle of `steps` steps, after `skip` to get going, so the few that make
     * a collection grow don't count. Make everything the step needs beforehand, and don't let it create anything itself.
     */
    static long bytes(int skip, int steps, Step step) throws Throwable {
        var memory = (com.sun.management.ThreadMXBean) java.lang.management.ManagementFactory.getThreadMXBean();
        long[] made = new long[steps];
        for (int i = 0; i < skip + steps; i++) {
            long from = memory.getCurrentThreadAllocatedBytes();
            step.run(i);
            long n = memory.getCurrentThreadAllocatedBytes() - from;
            if (i >= skip) made[i - skip] = n;
        }
        Arrays.sort(made);
        return made[steps / 2];
    }
}
