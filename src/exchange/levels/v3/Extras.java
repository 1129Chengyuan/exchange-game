package exchange.levels.v3;

import com.sun.source.tree.*;
import desk.*;
import exchange.core.Count;
import exchange.core.Extra;
import exchange.core.Extra.Goal;
import exchange.levels.v1.Pricing;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.*;

public final class Extras {
    public static final List<Extra> ALL = List.of(
        new Extra(new OneNumber(),
            new Goal("one-result", "One result", Extras::total, 200, "byte for each total", "bytes for each total",
                "Asking for the `total` of a stock with 50 contracts may create at most 200 bytes of new objects. A record never changes, so each `plus` and each `times` makes a whole new `Greeks`, and Java has to clean them all up.",
                List.of("Creating objects", "Records", "Numbers"),
                List.of("One `Greeks` takes 48 bytes. How many does your `total` make for 50 contracts, and how many of them does anyone keep?",
                    "A `double` in a local variable isn't an object. You can add to it as often as you like, and nothing is created.",
                    "Use four local variables, one for each number: `delta += item.one.delta() * item.position;` and so on. After the loop, make one `Greeks` from the four."))),
        new Extra(new StayingNeutral(),
            new Goal("forget", "Forget finished orders", Extras::remembered, 0, "thing kept for each finished order", "things kept for each finished order",
                "An order that has traded in full must leave nothing behind in your maps, sets, and lists. The game trades 200 orders and counts what's still in there. Java only frees what nothing refers to, so a map that's never emptied grows until the program runs out of memory.",
                List.of("HashMap", "Creating objects", "Classes"),
                List.of("Which orders can you still get news about that matters? One that was cancelled can still get a late fill. For one that has traded in full, only repeats can come.",
                    "`orders.remove(id)` forgets an order. After that, `orders.get(id)` gives `null`, and that answers your question: a fill for an order you don't know is a repeat.",
                    "The fill ids have to go too. If each order has its own `Set<Long>` of fills, they disappear together with the order.",
                    "Setting the shares left to 0 on a cancel hides how many can still come. Keep that number, and add a `boolean` for \"cancelled\" that `onTheWay` looks at."))),
        new Extra(new WhatIf(),
            new Goal("two-maps", "Two maps are enough", Extras::maps, 2, "map", "maps",
                "At most 2 fields of your classes may be maps. If several maps have the same key, each fact about a contract needs its own lookup, and one map can be out of step with another. A small class can hold all of them together.",
                List.of("HashMap", "Classes"),
                List.of("Write down the key of each of your maps. Which ones have the same?",
                    "A `private static class Item` can hold what you know about one contract: volatility, position, and the results for each scenario. Then `Map<Contract, Item>` replaces three maps.",
                    "`items.computeIfAbsent(contract, c -> new Item())` gives the item, and makes it the first time.",
                    "To mark results as out of date, set `item.values = null`, and work them out again when you need them. After a share price, do this for each item of that stock."))));

    /** What one total() leaves behind for Java to clean up. Something changes before each, so an old answer is no use. */
    private static long total(Object code) throws Throwable {
        Object exposure = Count.create("Exposure", new Pricing(1));
        var position = Count.method(exposure, "position", Contract.class, int.class);
        var price = Count.method(exposure, "sharePrice", String.class, int.class);
        var volatility = Count.method(exposure, "volatility", Contract.class, double.class);
        var total = Count.method(exposure, "total", String.class);
        price.invoke(exposure, (Object) "ACME", 10000);
        Contract[] all = new Contract[50];
        for (int i = 0; i < all.length; i++) {
            all[i] = new Contract("ACME", 9 + 7 * (i % 5), 9000 + 40 * i, i % 2 == 0 ? Right.CALL : Right.PUT);
            position.invoke(exposure, (Object) all[i], 5);
            volatility.invoke(exposure, (Object) all[i], 25.0);
        }
        var memory = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        long[] made = new long[41];
        for (int i = -10; i < made.length; i++) {
            volatility.invoke(exposure, (Object) all[(i + 10) % 50], 26.0 + i / 100.0);
            long from = memory.getCurrentThreadAllocatedBytes();
            Object greeks = (Object) total.invokeExact(exposure, (Object) "ACME");
            long n = memory.getCurrentThreadAllocatedBytes() - from;
            if (i >= 0) made[i] = n;
        }
        Arrays.sort(made);
        return made[made.length / 2];
    }

    /** What a hedger still holds for each order that traded in full. */
    private static long remembered(Object code) throws Throwable {
        Hedger hedger = new Hedger(Count.create("Hedger", "ACME", 200, 100, 1000, 1L));
        for (int i = 0; i < 100; i++) hedger.trade(i);
        long before = held(hedger.object);
        for (int i = 100; i < 200; i++) hedger.trade(i);
        return Math.max(0, held(hedger.object) - before + 99) / 100;
    }

    /** Calls the player's hedger. */
    private record Hedger(Object object) {
        /** One order that trades in two halves. */
        void trade(int i) throws Throwable {
            int shares = (int) Count.method(object, "shares").invoke(object);
            double delta = (i % 2 == 0 ? 1000 : -1000) - shares;
            Order o = (Order) (Object) Count.method(object, "hedge", double.class, int.class, int.class).invoke(object, delta, 9990, 10000);
            if (o == null) return;
            var on = Count.method(object, "on", Report.class);
            on.invoke(object, (Object) new Report.Accepted(o.id()));
            on.invoke(object, (Object) new Report.Fill(o.id(), 1000 + 2 * i, o.price(), o.shares() / 2));
            on.invoke(object, (Object) new Report.Fill(o.id(), 1001 + 2 * i, o.price(), o.shares() - o.shares() / 2));
        }
    }

    /** How many things an object holds in its collections, including those of the player's own objects it leads to. */
    private static long held(Object root) throws IllegalAccessException {
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        Deque<Object> next = new ArrayDeque<>(List.of(root));
        long n = 0;
        while (!next.isEmpty()) {
            Object o = next.pop();
            if (!seen.add(o)) continue;
            List<Object> inside = new ArrayList<>();
            switch (o) {
                case Map<?, ?> m -> { n += m.size(); inside.addAll(m.keySet()); inside.addAll(m.values()); }
                case Collection<?> c -> { n += c.size(); inside.addAll(c); }
                case Object[] a -> { n += Arrays.stream(a).filter(Objects::nonNull).count(); inside.addAll(Arrays.asList(a)); }
                default -> {
                    if (o.getClass().isArray()) n += Array.getLength(o);
                    if (!players(o)) continue;
                    for (Class<?> c = o.getClass(); c != Object.class; c = c.getSuperclass()) for (Field f : c.getDeclaredFields()) {
                        if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                        f.setAccessible(true);
                        Object v = f.get(o);
                        if (v != null && players(v)) n++; // such as the next one in a list the player built
                        inside.add(v);
                    }
                }
            }
            for (Object x : inside) if (x != null) next.push(x);
        }
        return n;
    }

    /** Only the player's classes have no package. Java doesn't allow looking inside its own. */
    private static boolean players(Object o) {
        Class<?> c = o.getClass();
        while (c.getSuperclass() != null && c.getPackageName().isEmpty()) c = c.getSuperclass();
        return !o.getClass().isArray() && o.getClass().getPackageName().isEmpty() && c == Object.class;
    }

    /** Fields whose type is some kind of map. */
    private static long maps(List<CompilationUnitTree> code) throws Throwable {
        long[] n = new long[1];
        Count.trees(t -> {
            if (t instanceof ClassTree c) n[0] += c.getMembers().stream().filter(m -> m instanceof VariableTree v && isMap(v.getType())).count();
            return false;
        }).of(code);
        return n[0];
    }

    private static boolean isMap(Tree type) {
        return switch (type) {
            case ParameterizedTypeTree p -> isMap(p.getType());
            case IdentifierTree i -> i.getName().toString().endsWith("Map");
            case MemberSelectTree m -> m.getIdentifier().toString().endsWith("Map"); // java.util.Map
            case ArrayTypeTree a -> isMap(a.getType());
            case null, default -> false;
        };
    }
}
