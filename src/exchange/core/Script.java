package exchange.core;

import exchange.core.Cases.Case;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * Writes test cases as a list of calls. The right answers come from the official solution of the level: each case makes the
 * same calls on the player's class and on that one, and compares what they return. So a case never states an answer.
 * <pre>
 * Script s = Script.of("RiskGate", 1000, 5000, 10, 5);           // the class, and what its constructor gets
 * s.test("check", "Too many shares", call("lastPrice", "ACME", 2500), call("check", order, 0, 1000L));
 * </pre>
 * A case is about the method it names, and that method has to be among its calls. All arguments must be things that never
 * change, because both classes get the same ones. For anything with a state, use the constructor with a Supplier.
 */
public final class Script {
    /** One call. text is what the player sees, such as "check(order, 0, 1000)". */
    public record Call(String method, String text, Object... args) {}

    /** Shown as method(arguments), in the way Java prints them, with text in quotes. */
    public static Call call(String method, Object... args) { return new Call(method, method + "(" + String.join(", ", Arrays.stream(args).map(Script::show).toList()) + ")", args); }

    /** The same with your own text, for arguments that would be too long to read. */
    public static Call callAs(String text, String method, Object... args) { return new Call(method, text, args); }

    private final String className;
    private final Supplier<Object[]> constructor;
    private final Map<String, Function<Object, Object>> compare = new HashMap<>();

    private Script(String className, Supplier<Object[]> constructor) { this.className = className; this.constructor = constructor; }

    /** The arguments are used for both classes, so they mustn't change. */
    public static Script of(String className, Object... constructor) { return new Script(className, () -> constructor); }

    /** Makes new constructor arguments for each class, for things that have a state. */
    public static Script fresh(String className, Supplier<Object[]> constructor) { return new Script(className, constructor); }

    /**
     * Compares only a part of what this method returns, when players may answer in different ways. Its result is also shown
     * as "should be". For a Verdict: compare("check", v -> ((Verdict) v).allowed() ? "allowed" : "refused").
     */
    public Script compare(String method, Function<Object, Object> part) { compare.put(method, part); return this; }

    public Case test(String method, String name, Call... calls) {
        if (Arrays.stream(calls).noneMatch(c -> c.method.equals(method))) throw new IllegalArgumentException(name + " never calls " + method);
        return new Case(method, name, log -> {
            // The game's own class first: if this fails, the case is wrong, and not the player.
            Object right = create(rightAnswers().loadClass(className), constructor.get()), yours = null;
            Object[] args = constructor.get();
            for (Call c : calls) {
                Object want = invoke(right, c);
                if (yours == null) yours = create(Class.forName(className), args);
                Object me = yours;
                Function<Object, Object> part = compare.getOrDefault(c.method, x -> x);
                if (!log.call(c.method, c.text, () -> invoke(me, c), want, part, returnsNothing(right, c))) return;
            }
        });
    }

    // ---------------------------------------------------------------- the two classes

    private static ClassLoader answers;

    /** The official solution, compiled into the folder exchange.right. It has the same class names, so it needs its own loader. */
    private static synchronized ClassLoader rightAnswers() throws Exception {
        if (answers == null) answers = new URLClassLoader(new URL[] {Path.of(System.getProperty("exchange.right")).toUri().toURL()}, Script.class.getClassLoader()) {
            @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                if (name.contains(".")) return super.loadClass(name, resolve);
                synchronized (getClassLoadingLock(name)) {
                    Class<?> c = findLoadedClass(name);
                    return c != null ? c : findClass(name);
                }
            }
        };
        return answers;
    }

    private static Object create(Class<?> c, Object[] args) throws Exception {
        for (Constructor<?> k : c.getDeclaredConstructors()) if (fits(k.getParameterTypes(), args)) {
            k.setAccessible(true);
            try { return k.newInstance(args); } catch (InvocationTargetException e) { throw new PlayerError(e.getCause()); }
        }
        throw new PlayerError(new NoSuchMethodException(c.getSimpleName() + " needs a constructor taking " + args.length + " value(s)"));
    }

    private static Object invoke(Object target, Call c) throws Exception {
        Method m = find(target, c);
        try { return m.invoke(Modifier.isStatic(m.getModifiers()) ? null : target, c.args); } catch (InvocationTargetException e) { throw new PlayerError(e.getCause()); }
    }

    private static boolean returnsNothing(Object target, Call c) { return find(target, c).getReturnType() == void.class; }

    private static Method find(Object target, Call c) {
        for (Method m : target.getClass().getDeclaredMethods()) if (m.getName().equals(c.method) && !m.isBridge() && fits(m.getParameterTypes(), c.args)) { m.setAccessible(true); return m; }
        throw new PlayerError(new NoSuchMethodException(target.getClass().getSimpleName() + " needs a method " + c.method + " taking " + c.args.length + " value(s)"));
    }

    private static boolean fits(Class<?>[] types, Object[] args) {
        if (types.length != args.length) return false;
        for (int i = 0; i < types.length; i++) {
            if (args[i] == null) { if (types[i].isPrimitive()) return false; continue; }
            Class<?> t = java.lang.invoke.MethodType.methodType(types[i]).wrap().returnType();
            if (!t.isInstance(args[i])) return false;
        }
        return true;
    }

    private static String show(Object o) {
        return switch (o) {
            case null -> "null";
            case String s -> '"' + s + '"';
            case int[] a -> Arrays.toString(a);
            case Long n when Math.abs(n) > Integer.MAX_VALUE -> n + "L";
            default -> o.toString();
        };
    }
}
