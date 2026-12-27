package exchange.ide;

import com.sun.jdi.*;
import com.sun.jdi.connect.Connector;
import com.sun.jdi.connect.ListeningConnector;
import com.sun.jdi.connect.TransportTimeoutException;
import com.sun.jdi.event.*;
import com.sun.jdi.request.BreakpointRequest;
import com.sun.jdi.request.ClassPrepareRequest;
import com.sun.jdi.request.EventRequest;
import com.sun.jdi.request.ExceptionRequest;
import com.sun.jdi.request.MethodExitRequest;
import exchange.core.Day;
import exchange.core.Json;
import exchange.core.Level;
import exchange.core.Runner;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Records one event line by line. It puts a breakpoint on every line of the player's classes, which lets
 * everything between them run at full speed, and reads values without calling any of the player's code.
 */
final class Tracer {
    private static final int MAX_STEPS = 400, START_MILLIS = 20_000, MAX_MILLIS = 8_000, ITEMS = 6, LENGTH = 220;
    private static final String TRACE = "exchange.core.Trace", LOOK = "exchange.core.Look";
    private static final Pattern DECLARES = Pattern.compile("^\\s*(?:(?:public|private|protected|static|final|abstract|sealed)\\s+)*(?:class|record|enum|interface)\\s+\\w+.*");

    private final Path classes;
    private final List<Map<String, Object>> steps = new ArrayList<>();
    private final Map<String, List<String>> source = new HashMap<>();
    private final Map<Integer, Map<String, String>> locals = new HashMap<>(); // by depth, as last seen
    private final Map<Integer, Integer> stepAt = new HashMap<>();             // by depth, the last step
    private final Map<Long, Map<String, String>> objects = new HashMap<>();
    private final Set<String> ready = new HashSet<>();
    private final Map<Integer, String> running = new HashMap<>();
    private VirtualMachine vm;
    private ThreadReference thread;
    private String note = "";
    private boolean truncated;

    Tracer(Path classes) { this.classes = classes; }

    String record(Level level, List<Path> files, Set<String> lent, long seed, int event) throws Exception {
        Path work = Files.createTempDirectory("exchange-trace");
        Process process = null;
        ListeningConnector door = Bootstrap.virtualMachineManager().listeningConnectors().stream().filter(c -> c.transport().name().equals("dt_socket")).findFirst().orElseThrow();
        Map<String, Connector.Argument> args = door.defaultArguments();
        args.get("localAddress").setValue("127.0.0.1");
        args.get("port").setValue("0");
        args.get("timeout").setValue("10000");
        boolean listening = false;
        try {
            if (!new Runner(classes).compile(files, work, new StringBuilder()).isEmpty()) return answer("Your code doesn't compile right now.");
            for (Path f : files) if (!lent.contains(f.getFileName().toString().replace(".java", ""))) source.put(f.getFileName().toString(), Files.readAllLines(f));
            String address = door.startListening(args);
            listening = true;
            List<String> command = new ArrayList<>(Runner.command(classes, work, level, work.resolve("result.json")));
            command.add(1, "-Dexchange.trace=" + event);
            command.add(1, "-agentlib:jdwp=transport=dt_socket,server=n,suspend=y,address=127.0.0.1:" + address.replaceFirst("^.*:", ""));
            command.add(String.valueOf(seed));
            process = new ProcessBuilder(command).directory(work.toFile()).redirectErrorStream(true).redirectOutput(ProcessBuilder.Redirect.DISCARD).start();
            vm = door.accept(args);
            follow();
            return answer(note);
        } catch (TransportTimeoutException e) {
            return answer("The recording didn't start in time. Try again.");
        } catch (VMDisconnectedException e) {
            return answer(note);
        } finally {
            if (process != null) process.destroyForcibly().waitFor();
            if (vm != null) try { vm.dispose(); } catch (VMDisconnectedException e) { /* already gone */ }
            if (listening) try { door.stopListening(args); } catch (IOException | RuntimeException e) { /* already closed */ }
            Runner.deleteTree(work);
        }
    }

    private String answer(String note) { return Json.write(Day.map("steps", steps, "truncated", truncated, "note", note)); }

    private void follow() throws InterruptedException {
        ClassPrepareRequest trace = vm.eventRequestManager().createClassPrepareRequest();
        trace.addClassFilter(TRACE);
        trace.enable();
        long end = System.nanoTime() + START_MILLIS * 1_000_000L;
        while (true) {
            long left = (end - System.nanoTime()) / 1_000_000;
            EventSet set = left <= 0 ? null : vm.eventQueue().remove(left);
            if (set == null) {
                truncated = !steps.isEmpty();
                note = steps.isEmpty() ? "Your code didn't reach this event in time." : "Stopped after " + MAX_MILLIS / 1000 + " seconds.";
                return;
            }
            for (Event e : set) {
                switch (e) {
                    case VMDeathEvent d -> { return; }
                    case VMDisconnectEvent d -> { return; }
                    case ClassPrepareEvent c when c.referenceType().name().equals(TRACE) -> {
                        for (String m : List.of("here", "done")) stopAt(c.referenceType().methodsByName(m).getFirst().location(), null);
                    }
                    case ClassPrepareEvent c -> watch(c.referenceType());
                    case BreakpointEvent b when b.location().declaringType().name().equals(TRACE) -> {
                        if (b.location().method().name().equals("done")) {
                            if (steps.isEmpty()) note = "Nothing of yours ran on the market's own thread. Code on other threads can't be stepped through.";
                            return;
                        }
                        thread = b.thread();
                        begin();
                        end = System.nanoTime() + MAX_MILLIS * 1_000_000L;
                    }
                    case BreakpointEvent b -> {
                        if (steps.size() == MAX_STEPS) {
                            truncated = true;
                            note = "Only the first " + MAX_STEPS + " lines are shown.";
                            return;
                        }
                        step(b.location());
                    }
                    case MethodExitEvent x -> returned(x);
                    case ExceptionEvent x -> threw(x);
                    default -> { }
                }
            }
            set.resume();
        }
    }

    private void begin() {
        for (ReferenceType t : vm.allClasses()) watch(t);
        ClassPrepareRequest later = vm.eventRequestManager().createClassPrepareRequest();
        for (String p : List.of("java.*", "javax.*", "jdk.*", "sun.*", "com.sun.*", "desk.*", "exchange.*")) later.addClassExclusionFilter(p);
        later.enable();
        ExceptionRequest thrown = vm.eventRequestManager().createExceptionRequest(null, true, true);
        thrown.addThreadFilter(thread);
        thrown.enable();
    }

    private static boolean mine(ReferenceType t) { return t instanceof ClassType && t.name().indexOf('.') < 0 && t.name().indexOf('/') < 0 || t instanceof InterfaceType && t.name().indexOf('.') < 0; }

    private void stopAt(Location at, ThreadReference only) {
        BreakpointRequest r = vm.eventRequestManager().createBreakpointRequest(at);
        if (only != null) r.addThreadFilter(only);
        r.setSuspendPolicy(EventRequest.SUSPEND_ALL);
        r.enable();
    }

    private void watch(ReferenceType t) {
        if (!mine(t) || !t.isPrepared() || !ready.add(t.name())) return;
        boolean any = false;
        for (Method m : t.methods()) {
            if (m.isAbstract() || m.isNative() || m.isBridge() || m.isSynthetic() && !m.name().startsWith("lambda$")) continue;
            try {
                for (Location l : m.allLineLocations()) {
                    // A record's accessors and a default constructor have no code of their own, only the class's line.
                    List<String> lines = source.get(l.sourceName());
                    if (lines == null) continue; // lent by the game
                    String text = l.lineNumber() < 1 || l.lineNumber() > lines.size() ? "" : lines.get(l.lineNumber() - 1);
                    if (DECLARES.matcher(text).matches() && !text.contains("return") && !text.contains(";")) continue;
                    stopAt(l, thread);
                    any = true;
                }
            } catch (AbsentInformationException e) {
                // Made by the compiler, so there is nothing to show.
            }
        }
        if (!any || !vm.canGetMethodReturnValues()) return;
        MethodExitRequest r = vm.eventRequestManager().createMethodExitRequest();
        r.addThreadFilter(thread);
        r.addClassFilter(t);
        r.setSuspendPolicy(EventRequest.SUSPEND_ALL);
        r.enable();
    }

    // ---------------------------------------------------------------- one step

    private List<StackFrame> frames() throws IncompatibleThreadStateException {
        List<StackFrame> out = new ArrayList<>();
        for (StackFrame f : thread.frames()) {
            ReferenceType t = f.location().declaringType();
            if (t.name().equals(LOOK)) return List.of(); // the game is reading the fields for the screen, not running an order
            if (mine(t)) out.add(f);
        }
        return out;
    }

    private void step(Location at) {
        try {
            List<StackFrame> frames = frames();
            if (frames.isEmpty()) return;
            int depth = frames.size() - 1;
            StackFrame f = frames.getFirst();
            // A deeper call left over from before, or a second call at the same depth, starts with fresh variables.
            locals.keySet().removeIf(d -> d > depth);
            stepAt.keySet().removeIf(d -> d > depth);
            running.keySet().removeIf(d -> d > depth);
            String call = at.method().toString();
            if (!call.equals(running.put(depth, call)) || at.codeIndex() == 0) { locals.remove(depth); stepAt.remove(depth); }
            Map<String, String> now = new LinkedHashMap<>();
            try {
                List<LocalVariable> visible = new ArrayList<>(f.visibleVariables());
                Map<LocalVariable, Value> values = f.getValues(visible);
                for (LocalVariable v : visible) now.put(v.name(), show(values.get(v), 0));
            } catch (AbsentInformationException e) {
                // Compiled without names, which only happens for code that isn't the player's.
            }
            Map<String, String> before = locals.put(depth, now);
            ObjectReference self = self(f, frames);
            stepAt.put(depth, steps.size());
            String name = at.method().name();
            if (name.startsWith("lambda$")) name = name.split("\\$")[1] + " (lambda)";
            else if (name.equals("<init>")) name = "new " + simple(at.declaringType().name());
            else if (name.equals("<clinit>")) name = simple(at.declaringType().name()) + " (setup)";
            steps.add(Day.map("file", at.sourceName(), "line", at.lineNumber(), "method", name, "depth", depth,
                "vars", rows(now, before), "fields", self == null ? List.of() : fields(self)));
        } catch (AbsentInformationException | IncompatibleThreadStateException | InvalidStackFrameException | ObjectCollectedException e) {
            // This one line can't be read. The rest still can.
        }
    }

    /** A lambda without its own "this" shows the fields of the method that made it, if that is still running. */
    private static ObjectReference self(StackFrame f, List<StackFrame> frames) {
        for (StackFrame x : frames) if (x.thisObject() != null && simple(x.location().declaringType().name()).equals(simple(f.location().declaringType().name()))) return x.thisObject();
        return null;
    }

    private static List<Object> rows(Map<String, String> now, Map<String, String> before) {
        List<Object> out = new ArrayList<>();
        now.forEach((k, v) -> out.add(Day.map("name", k, "value", v, "changed", before != null && !v.equals(before.get(k)))));
        return out;
    }

    private List<Object> fields(ObjectReference o) {
        List<Field> all = o.referenceType().fields().stream().filter(f -> !f.isSynthetic() && !f.isStatic()).toList();
        Map<Field, Value> values = all.isEmpty() ? Map.of() : o.getValues(all);
        Map<String, String> now = new LinkedHashMap<>();
        for (Field f : all) now.put(f.name(), show(values.get(f), 0));
        return rows(now, objects.put(o.uniqueID(), now));
    }

    private void returned(MethodExitEvent x) {
        if (x.method().isSynthetic() && !x.method().name().startsWith("lambda$") || x.method().returnTypeName().equals("void")) return;
        try {
            List<StackFrame> frames = frames();
            Integer at = frames.isEmpty() ? null : stepAt.get(frames.size() - 1);
            if (at != null && x.method().toString().equals(running.get(frames.size() - 1))) {
                String value = show(x.returnValue(), 0);
                steps.get(at).put("returned", value);
                extra(steps.get(at), "return value", value);
            }
        } catch (IncompatibleThreadStateException e) {
            // Leave it out.
        }
    }

    /** Shown as one more row under the variables. */
    @SuppressWarnings("unchecked")
    private static void extra(Map<String, Object> step, String name, String value) {
        ((List<Object>) step.get("vars")).add(Day.map("name", name, "value", value, "changed", true));
    }

    private void threw(ExceptionEvent x) {
        if (steps.isEmpty()) return;
        String by = x.catchLocation() == null ? "" : x.catchLocation().declaringType().name();
        if (!by.isEmpty() && !by.startsWith("jdk.internal.reflect") && !by.startsWith("java.lang.reflect") && !by.startsWith("exchange.") && by.indexOf('.') >= 0) return;
        ReferenceType t = x.exception().referenceType();
        if (t.name().startsWith("java.lang.reflect") || t.name().startsWith("exchange.")) return;
        Field f = t.fieldByName("detailMessage");
        Value m = f == null ? null : x.exception().getValue(f);
        String said = simple(t.name()) + (m instanceof StringReference s ? ": " + s.value() : "");
        steps.getLast().put("threw", said);
        extra(steps.getLast(), "exception", said);
        if (by.indexOf('.') >= 0 || by.isEmpty()) note = "Your code threw " + said + " here.";
    }

    // ---------------------------------------------------------------- values, without running anything

    private static String simple(String type) { return type.replaceFirst("^.*[.$]", ""); }

    private static String cut(String s) { return s.length() > LENGTH ? s.substring(0, LENGTH - 1) + "…" : s; }

    private String show(Value v, int deep) {
        try {
            return cut(text(v, deep));
        } catch (ObjectCollectedException | ClassCastException | NullPointerException | IndexOutOfBoundsException e) {
            return "…"; // another thread changed it while we were looking
        }
    }

    private static Value get(ObjectReference o, String field) {
        Field f = o.referenceType().fieldByName(field);
        return f == null ? null : o.getValue(f);
    }

    private static int count(ObjectReference o, String field) { return get(o, field) instanceof IntegerValue i ? i.value() : -1; }

    private String text(Value v, int deep) {
        switch (v) {
            case null: return "null";
            case StringReference s: return "\"" + s.value() + "\"";
            case CharValue c: return "'" + c.value() + "'";
            case PrimitiveValue p: return p.toString();
            case ArrayReference a: return a.length() == 0 ? "empty" : a.length() + ": " + list(a, 0, a.length(), a.length(), deep);
            case ObjectReference o: return object(o, deep);
            default: return v.toString();
        }
    }

    private String object(ObjectReference o, int deep) {
        if (!(o.referenceType() instanceof ClassType t)) return simple(o.referenceType().name());
        String name = t.name();
        if (t.isEnum()) return get(o, "name") instanceof StringReference s ? s.value() : simple(name);
        if (name.startsWith("java.lang.") && get(o, "value") instanceof PrimitiveValue p && !name.contains("String")) return p.toString();
        if (name.startsWith("java.util.concurrent.atomic.") && get(o, "value") instanceof Value p) return text(p, deep + 1);
        if (name.equals("java.lang.StringBuilder")) return "StringBuilder, " + count(o, "count") + " characters";
        if (name.contains("$$Lambda")) return "a lambda";
        switch (name) {
            case "java.util.ArrayList": return size(count(o, "size")) + array(o, "elementData", 0, count(o, "size"), deep);
            case "java.util.Arrays$ArrayList": return text(get(o, "a"), deep);
            case "java.util.ImmutableCollections$ListN": return text(get(o, "elements"), deep);
            case "java.util.ImmutableCollections$List12": {
                Value second = get(o, "e1");
                boolean one = second instanceof ObjectReference x && x.referenceType().name().equals("java.lang.Object");
                return one || second == null ? "1: [" + show(get(o, "e0"), deep + 1) + "]" : "2: [" + show(get(o, "e0"), deep + 1) + ", " + show(second, deep + 1) + "]";
            }
            case "java.util.PriorityQueue": {
                int n = count(o, "size");
                return n == 0 ? "empty" : size(n) + "first is " + show(((ArrayReference) get(o, "queue")).getValue(0), deep + 1) + (n > 1 ? ", then in heap order " + array(o, "queue", 1, n, deep) : "");
            }
            case "java.util.ArrayDeque": return deque(o, deep);
            case "java.util.HashMap", "java.util.LinkedHashMap": return map(o, deep);
            case "java.util.TreeMap": return tree(o, deep);
            case "java.util.HashSet", "java.util.LinkedHashSet": return keys((ObjectReference) get(o, "map"), deep);
            case "java.util.TreeSet": return keys((ObjectReference) get(o, "m"), deep);
            case "java.util.Optional": return get(o, "value") == null ? "empty" : "Optional " + show(get(o, "value"), deep + 1);
            default:
        }
        if (name.equals("desk.Order")) return get(o, "trader") instanceof StringReference who
            ? who.value() + " " + (show(get(o, "side"), 3).equals("BUY") ? "buys" : "sells") + " " + get(o, "shares") + " at " + Day.money(((IntegerValue) get(o, "price")).value()) + " (#" + get(o, "id") + ")" : "Order";
        if (name.equals("desk.Contract") && get(o, "stock") instanceof StringReference stock)
            return stock.value() + (show(get(o, "right"), 3).equals("CALL") ? " C " : " P ") + get(o, "expiry") + " " + Day.money(((IntegerValue) get(o, "strike")).value());
        boolean small = t.superclass() != null && t.superclass().name().equals("java.lang.Record") || name.indexOf('.') < 0;
        if (!small || deep > 2) return simple(name);
        StringBuilder s = new StringBuilder(simple(name)).append(t.superclass().name().equals("java.lang.Record") ? "(" : " {");
        List<Field> all = t.fields().stream().filter(f -> !f.isStatic() && !f.isSynthetic()).toList();
        Map<Field, Value> values = all.isEmpty() ? Map.of() : o.getValues(all);
        String sep = "";
        for (Field f : all) { s.append(sep).append(f.name()).append('=').append(show(values.get(f), deep + 1)); sep = ", "; }
        return s.append(s.indexOf("(") > 0 && t.superclass().name().equals("java.lang.Record") ? ")" : "}").toString();
    }

    private static String size(int n) { return n == 0 ? "" : n + ": "; }

    private String array(ObjectReference o, String field, int from, int to, int deep) {
        return to <= from ? "empty" : list((ArrayReference) get(o, field), from, to, to - from, deep);
    }

    private String list(ArrayReference a, int from, int to, int total, int deep) {
        int n = Math.min(ITEMS, to - from);
        StringBuilder s = new StringBuilder("[");
        if (n > 0 && deep < 3) for (Value v : a.getValues(from, n)) s.append(s.length() > 1 ? ", " : "").append(show(v, deep + 1));
        return s.append(total > n || deep >= 3 && total > 0 ? ", …]" : "]").toString();
    }

    private String deque(ObjectReference o, int deep) {
        ArrayReference a = (ArrayReference) get(o, "elements");
        int head = count(o, "head"), tail = count(o, "tail"), n = Math.floorMod(tail - head, a.length());
        if (n == 0) return "empty";
        StringBuilder s = new StringBuilder(size(n)).append('[');
        for (int i = 0; i < Math.min(n, ITEMS); i++) s.append(i > 0 ? ", " : "").append(show(a.getValue((head + i) % a.length()), deep + 1));
        return s.append(n > ITEMS ? ", …]" : "]").toString();
    }

    /** Key and value nodes of a map, in the order it would give them. */
    private List<ObjectReference> nodes(ObjectReference map) {
        List<ObjectReference> out = new ArrayList<>();
        if (map.referenceType().name().equals("java.util.TreeMap")) {
            ObjectReference e = (ObjectReference) get(map, "root");
            List<ObjectReference> path = new ArrayList<>();
            while ((e != null || !path.isEmpty()) && out.size() < ITEMS) {
                while (e != null) { path.add(e); e = (ObjectReference) get(e, "left"); }
                e = path.removeLast();
                out.add(e);
                e = (ObjectReference) get(e, "right");
            }
        } else if (map.referenceType().name().equals("java.util.LinkedHashMap")) {
            for (Value e = get(map, "head"); e instanceof ObjectReference n && out.size() < ITEMS; e = get(n, "after")) out.add(n);
        } else if (get(map, "table") instanceof ArrayReference table) {
            for (int i = 0; i < table.length() && out.size() < ITEMS; i += 256)
                for (Value v : table.getValues(i, Math.min(256, table.length() - i)))
                    for (Value e = v; e instanceof ObjectReference n && out.size() < ITEMS; e = get(n, "next")) out.add(n);
        }
        return out;
    }

    private String map(ObjectReference o, int deep) { return entries(o, deep, true); }
    private String tree(ObjectReference o, int deep) { return entries(o, deep, true); }
    private String keys(ObjectReference o, int deep) { return entries(o, deep, false); }

    private String entries(ObjectReference map, int deep, boolean values) {
        int n = count(map, "size");
        if (n <= 0) return "empty";
        if (deep > 2) return n + " entries";
        StringBuilder s = new StringBuilder(size(n)).append(values ? "{" : "[");
        String sep = "";
        for (ObjectReference e : nodes(map)) {
            s.append(sep).append(show(get(e, "key"), deep + 1));
            if (values) s.append(" → ").append(show(get(e, "value"), deep + 1));
            sep = ", ";
        }
        return s.append(n > ITEMS ? ", …" : "").append(values ? "}" : "]").toString();
    }
}
