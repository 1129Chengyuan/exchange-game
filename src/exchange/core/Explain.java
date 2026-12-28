package exchange.core;

import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.tools.Diagnostic;

/** Turns compiler errors and exceptions into plain English for someone who knows Python. */
public final class Explain {
    private Explain() {}

    private static final java.util.Map<String, String> OTHER = java.util.Map.ofEntries(
        java.util.Map.entry("Path", "java.nio.file"), java.util.Map.entry("Files", "java.nio.file"), java.util.Map.entry("StandardOpenOption", "java.nio.file"),
        java.util.Map.entry("IOException", "java.io"), java.util.Map.entry("UncheckedIOException", "java.io"), java.util.Map.entry("BufferedWriter", "java.io"), java.util.Map.entry("BufferedReader", "java.io"),
        java.util.Map.entry("Collectors", "java.util.stream"), java.util.Map.entry("Stream", "java.util.stream"), java.util.Map.entry("IntStream", "java.util.stream"),
        java.util.Map.entry("ConcurrentHashMap", "java.util.concurrent"), java.util.Map.entry("BlockingQueue", "java.util.concurrent"), java.util.Map.entry("ArrayBlockingQueue", "java.util.concurrent"),
        java.util.Map.entry("LinkedBlockingQueue", "java.util.concurrent"), java.util.Map.entry("ExecutorService", "java.util.concurrent"), java.util.Map.entry("Executors", "java.util.concurrent"),
        java.util.Map.entry("Consumer", "java.util.function"), java.util.Map.entry("Function", "java.util.function"), java.util.Map.entry("Supplier", "java.util.function"), java.util.Map.entry("Predicate", "java.util.function"), java.util.Map.entry("CountDownLatch", "java.util.concurrent"), java.util.Map.entry("AtomicReferenceArray", "java.util.concurrent.atomic"), java.util.Map.entry("AtomicBoolean", "java.util.concurrent.atomic"), java.util.Map.entry("ReentrantLock", "java.util.concurrent.locks"),
        java.util.Map.entry("TimeUnit", "java.util.concurrent"), java.util.Map.entry("AtomicLong", "java.util.concurrent.atomic"), java.util.Map.entry("AtomicInteger", "java.util.concurrent.atomic"), java.util.Map.entry("LongAdder", "java.util.concurrent.atomic"));
    private static final Set<String> DESK = Set.of("Order", "Trade", "Side", "Report", "OrderState", "Update", "Snapshot", "PriceLevel", "VenueBook", "Slice", "Strategy", "MarketState", "Verdict", "ClientOrder", "ChildOrder", "Amendment", "Company", "Tick");
    private static final Set<String> UTIL = Set.of("Map", "HashMap", "TreeMap", "LinkedHashMap", "List", "ArrayList",
        "LinkedList", "Set", "HashSet", "TreeSet", "Deque", "ArrayDeque", "Queue", "PriorityQueue", "Comparator",
        "Collections", "Arrays", "Iterator", "Objects", "Optional", "Collection");

    public static String compile(Diagnostic<?> d) {
        String code = d.getCode() == null ? "" : d.getCode().replaceFirst("^compiler\\.err\\.", "");
        String msg = d.getMessage(Locale.ENGLISH);
        if (code.startsWith("cant.resolve")) return missing(msg);
        if (code.startsWith("expected")) return msg.contains("';'")
            ? "Every statement in Java ends with a semicolon. The missing one is often at the end of the line above."
            : "Java expected different punctuation here. Check for a missing bracket, parenthesis, or type nearby.";
        if (code.startsWith("prob.found.req")) {
            if (msg.contains("lossy")) return "This would lose information, so Java won't do it silently. If that's what you want, add a cast such as (int).";
            if (msg.contains("cannot be converted to boolean")) return "Conditions must be an actual boolean. Java has no truthy values, so write x != 0 or !list.isEmpty().";
            return "The value's type doesn't match the type this spot needs.";
        }
        if (code.startsWith("missing.ret.stmt")) return "Every path through this method has to return a value. Java doesn't return None by default.";
        if (code.startsWith("var.might.not")) return "Local variables have no default value. Give it one where you declare it.";
        if (code.startsWith("already.defined")) return "This name is already declared in this scope. To give it a new value, leave the type off.";
        if (code.startsWith("does.not.override.abstract")) return "The class promises to implement an interface, but one of its methods is missing or has a different signature.";
        if (code.startsWith("method.does.not.override")) return "@Override says this method comes from the interface, but its name or parameters don't match.";
        if (code.startsWith("cant.deref")) return "Primitives such as int and double have no methods. Use a helper, for example Integer.compare(a, b).";
        if (code.startsWith("not.stmt")) return "Java can't run this line on its own. It may be missing a type, an assignment, or a method call.";
        if (code.startsWith("premature.eof")) return "The file ended while a block was still open. Look for a missing closing brace.";
        if (code.startsWith("unclosed.char") || code.startsWith("empty.char")) return "Single quotes hold exactly one character. Use double quotes for strings.";
        if (code.startsWith("illegal.char")) return "Java doesn't use this character. For comments, use // instead of #.";
        if (code.startsWith("operator.cant.be.applied") || code.startsWith("incomparable")) return "This operator doesn't work between these two types. Check what each side actually is.";
        if (code.startsWith("cant.apply")) return "The method exists, but not with these arguments. Compare the number and types it expects.";
        if (code.startsWith("local.variables") || code.contains("effectively.final")) return "A lambda can only use local variables that never change after they're set.";
        if (code.startsWith("unreported.exception")) return "This call can throw a checked exception. Catch it, or declare it with throws.";
        if (code.startsWith("illegal.start") || code.startsWith("class.public") || code.startsWith("else.without"))
            return "Java didn't expect this here. The real cause is often a missing brace or parenthesis just above.";
        if (code.startsWith("type.found.req")) return "Collections can't hold primitives. Use the wrapper type, such as Integer or Double.";
        return "";
    }

    private static String missing(String msg) {
        Matcher m = Pattern.compile("symbol:\\s+(\\w+)\\s+([\\w$]+)").matcher(msg);
        if (!m.find()) return "Java doesn't know this name. Check the spelling and capitalization.";
        String kind = m.group(1), name = m.group(2);
        if (DESK.contains(name)) return name + " comes with the game. Add import desk.*; at the top of the file.";
        String pkg = OTHER.get(name);
        if (pkg != null) return name + " needs an import. Add import " + pkg + "." + name + "; at the top of the file.";
        if (UTIL.contains(name)) return name + " needs an import. Add import java.util.*; at the top of the file.";
        return switch (name) {
            case "True", "False" -> "Java's booleans are lowercase: true and false.";
            case "None" -> "Java's version of None is null.";
            case "self" -> "Java's version of self is this, and you can usually leave it out.";
            case "string" -> "String starts with a capital S.";
            case "print" -> "Use System.out.println(...).";
            case "len" -> "Use array.length, string.length(), or collection.size().";
            default -> kind.equals("variable")
                ? "Java has no variable called " + name + " here. Declare it with a type first, such as int " + name + " = 0;"
                : "Java can't find a " + kind + " called " + name + ". Check the spelling, capitalization, and what type you're calling it on.";
        };
    }

    public static String name(Throwable t) {
        return t.getClass().getSimpleName() + (t.getMessage() == null ? "" : ": " + t.getMessage());
    }

    /** Java's own method that the player's line called, such as "min", or "". */
    private static String calledOn(Throwable t) {
        String last = "";
        for (StackTraceElement f : t.getStackTrace()) {
            if (!"java.base".equals(f.getModuleName())) return last;
            last = f.getMethodName();
        }
        return "";
    }

    public static String exception(Throwable t) {
        return switch (t) {
            case NullPointerException e -> "You used null as if it were an object. A common cause is map.get(key) for a missing key, especially when the result is put into an int.";
            case IndexOutOfBoundsException e -> "The index is outside the array or list. Java has no negative indexes, and the last one is length - 1.";
            case ArithmeticException e -> "Dividing an int by zero throws an exception, as it does in Python.";
            case java.util.ConcurrentModificationException e -> "The collection changed while a for-each loop was going through it. Use removeIf, or collect the changes and apply them afterwards.";
            case java.util.NoSuchElementException e when "No value present".equals(e.getMessage()) -> "This Optional is empty, so there's nothing to get. Check isPresent() before get(), or use orElse.";
            case java.util.NoSuchElementException e -> {
                String m = calledOn(e);
                yield (m.isEmpty() ? "You asked for an element from something empty." : m + "() was called on something empty, and it needs at least one element.")
                    + " Check isEmpty() first, on the same one." + (m.matches("remove|removeFirst|element") ? " Or use poll() or peek(), which return null instead." : "");
            }
            case ClassCastException e -> "The object isn't the type you cast it to. With a PriorityQueue, this usually means it was created without a comparator.";
            case UnsupportedOperationException e -> "This collection can't be changed. List.of and Map.of make read-only collections.";
            case StackOverflowError e -> "A method kept calling itself without reaching a base case.";
            case OutOfMemoryError e -> "Your code used up its memory. Look for a collection that keeps growing.";
            case InterruptedException e -> "Another thread asked this one to stop while it was waiting. Usually the right answer is to finish up and return.";
            case IllegalMonitorStateException e -> "wait and notify only work inside a synchronized block on the same object, and only the thread that locked something can unlock it.";
            case NumberFormatException e -> "This text isn't a number, so it can't be parsed. Look for spaces, empty text, or the wrong part of a line.";
            case IllegalStateException e -> "Something was used at a time it doesn't allow, such as after being closed or when full.";
            case IllegalArgumentException e -> "A method was given a value it can't work with. The message says which one.";
            case java.io.UncheckedIOException e -> "Reading or writing a file failed. The message says why.";
            case java.io.IOException e -> "Reading or writing a file failed. The message says why.";
            case ClassNotFoundException e -> "The class name must match the file name exactly.";
            case NoSuchMethodException e -> "The game couldn't find a constructor or method with the expected parameters. Compare it with the signature in the brief.";
            default -> "";
        };
    }

    /** The first frame of the player's own code. Player classes have no package; everything of ours does. */
    public static StackTraceElement frame(StackTraceElement[] trace) {
        for (StackTraceElement e : trace)
            if (e.getClassName().indexOf('.') < 0 && e.getFileName() != null) return e;
        return null;
    }
}
