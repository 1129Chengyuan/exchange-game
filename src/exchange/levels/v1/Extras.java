package exchange.levels.v1;

import com.sun.source.tree.ClassTree;
import com.sun.source.tree.CompilationUnitTree;
import com.sun.source.tree.NewArrayTree;
import com.sun.source.tree.Tree;
import com.sun.source.tree.VariableTree;
import desk.Contract;
import desk.OptionQuote;
import desk.Right;
import desk.Side;
import exchange.core.Count;
import exchange.core.Extra;
import exchange.core.Extra.Goal;
import java.lang.reflect.Field;
import java.util.*;
import javax.lang.model.element.Modifier;

public final class Extras {
    public static final List<Extra> ALL = List.of(
        new Extra(new OptionChain(),
            new Goal("free-updates", "Free updates", Extras::update, 0, "byte for each update", "bytes for each update",
                "New prices for a contract that's already listed must create 0 bytes of new objects. A map can't hold an `int`, so `put(c.strike(), quote)` quietly makes an `Integer` object for each update, and prices update all day.",
                List.of("Creating objects", "TreeMap", "Comparator"),
                List.of("The `Contract` in the quote is already an object. A map with the contract itself as the key needs no new `Integer`.",
                    "A `TreeMap` can sort records if you give it a comparator: `new TreeMap<>(Comparator.comparing(Contract::right).thenComparingInt(Contract::expiry).thenComparingInt(Contract::strike))`. Now one map holds the whole chain, and each expiry's calls sit next to each other, in order of strike.",
                    "To search it, make a `Contract` with the expiry, right, and price you're looking for. `floorKey` may give you a contract with another expiry or right, so check both. The comparator ignores the stock, so any text will do there.",
                    "For `around`, `subMap(from, true, to, true)` cuts out one expiry and one right, with strikes from 0 to `price`. A second one starts just above `price`.")),
            new Goal("no-loops", "No loops", Count.LOOPS, 0, "loop", "loops",
                "No `for`, `while`, or `do` anywhere. In `around`, a stream with `limit` stops after `count` strikes, so you don't have to count them yourself.",
                List.of("Streams", "TreeMap"),
                List.of("`map.values().stream().limit(3).toList()` gives the first three values, or fewer if there aren't three.",
                    "The strikes below come out from high to low. `list.reversed()` turns a list around without changing it.",
                    "`out.addAll(list)` adds a whole list at the end. Start with `new ArrayList<>(...)`, because a list from `toList()` can't change."))),
        new Extra(new WhatWeOwn(),
            new Goal("three-fields", "Three fields", Extras::fields, 3, "field", "fields",
                "At most 3 fields in all your classes together. `static` constants and the parts of a `record` don't count, but each `new` array does. A record can't change, so a trade replaces it as a whole, and no other code can ever see one that's half updated.",
                List.of("Records", "HashMap", "Classes"),
                List.of("`cash` and `realized` need a field each. That leaves one map for everything you know about a contract.",
                    "The map's value can be `private record Holding(int position, double average, int mark) {}`. To change one, make a new one and `put` it in the map.",
                    "A record can have methods. `Holding marked(int price) { return new Holding(position, average, price); }` gives a copy with another price.",
                    "`holdings.getOrDefault(contract, NONE)` with `private static final Holding NONE = new Holding(0, 0, 0);` saves every check for a missing contract."))),
        new Extra(new ExpiryDay(),
            new Goal("forget-expired", "Forget what expired", Extras::left, 0, "entry left", "entries left",
                "After 100 contracts have expired, your maps and lists must have 0 entries left for them. Java only cleans up what nobody can reach, and a map keeps everything in it reachable. A program that runs for months would slowly fill its memory.",
                List.of("HashMap", "Iterator"),
                List.of("A position of 0 still takes up a place in the map. After settling, the contract has to leave the map.",
                    "Some of the 100 were closed before they expired, or only had a price from `mark`. `held()` doesn't list those, but your map still has them.",
                    "At the end of `expire`, `map.keySet().removeIf(...)` removes every entry whose key fits a test. Do it after the loop, not inside it."))));

    /** What new prices for a listed contract leave behind. Expiries and strikes are above 127, because Java keeps smaller Integers ready. */
    private static long update(Object code) throws Throwable {
        Object chain = Count.create("Chain");
        var on = Count.method(chain, "on", OptionQuote.class);
        OptionQuote[] quotes = new OptionQuote[600];
        for (int i = 0; i < quotes.length; i++) {
            int k = i % 40; // each contract returns many times, as an equal but different object
            quotes[i] = new OptionQuote(new Contract("ACME", 200 + k % 5, 9000 + 100 * (k / 10), k % 10 < 5 ? Right.CALL : Right.PUT), 100 + i, 10, 110 + i, 10);
        }
        return Count.bytes(200, 400, i -> { on.invokeExact(chain, (Object) quotes[i]); });
    }

    /** Fields of objects, plus arrays, which are a way to hide fields that change. */
    private static long fields(List<CompilationUnitTree> code) throws Throwable {
        long[] n = new long[1];
        Count.trees(t -> {
            if (t instanceof ClassTree c && (c.getKind() == Tree.Kind.CLASS || c.getKind() == Tree.Kind.ENUM))
                for (Tree m : c.getMembers()) if (m instanceof VariableTree v && !v.getModifiers().getFlags().contains(Modifier.STATIC)) n[0]++;
            if (t instanceof NewArrayTree) n[0]++;
            return false;
        }).of(code);
        return n[0];
    }

    /** How many more entries a book keeps after 101 contracts have expired than after 1. What it keeps for each stock is in both. */
    private static long left(Object code) throws Throwable {
        return Math.max(0, entries(expired(101)) - entries(expired(1)));
    }

    /** A book in which this many contracts have come and gone. Some are held to the end, some closed before, and some only had a price. */
    private static Object expired(int contracts) throws Throwable {
        Object book = Count.create("OptionBook");
        var trade = Count.method(book, "trade", Contract.class, Side.class, int.class, int.class);
        var mark = Count.method(book, "mark", Contract.class, int.class);
        var expire = Count.method(book, "expire", String.class, int.class, int.class);
        for (int i = 0; i < contracts; i++) {
            int friday = 9 + 7 * (i / 10);
            Contract c = new Contract("ACME", friday, 9500 + 100 * (i % 10), i % 2 == 0 ? Right.CALL : Right.PUT);
            if (i % 4 == 3) mark.invoke(book, (Object) c, 150);
            else trade.invoke(book, (Object) c, (Object) (i % 3 == 0 ? Side.SELL : Side.BUY), 200, 2);
            if (i % 4 == 2) trade.invoke(book, (Object) c, (Object) (i % 3 == 0 ? Side.BUY : Side.SELL), 210, 2);
            if (i % 10 == 9 || i == contracts - 1) { Object deliveries = (Object) expire.invoke(book, (Object) "ACME", friday, 10000); }
        }
        return book;
    }

    /** The entries of every map, collection, and array that this object leads to, through the player's own classes. */
    private static long entries(Object start) throws IllegalAccessException {
        long n = 0;
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        Deque<Object> todo = new ArrayDeque<>(List.of(start));
        while (!todo.isEmpty()) {
            Object o = todo.pop();
            if (!seen.add(o)) continue;
            List<Object> inside = new ArrayList<>();
            if (o instanceof Map<?, ?> m) { n += m.size(); m.forEach((k, v) -> { inside.add(k); inside.add(v); }); }
            else if (o instanceof Collection<?> c) { n += c.size(); inside.addAll(c); }
            else if (o instanceof Object[] a) { for (Object x : a) if (x != null) { n++; inside.add(x); } }
            else for (Class<?> c = o.getClass(); c != null && c.getPackageName().isEmpty(); c = c.getSuperclass())
                for (Field f : c.getDeclaredFields())
                    if (!java.lang.reflect.Modifier.isStatic(f.getModifiers()) && !f.getType().isPrimitive() && f.trySetAccessible()) inside.add(f.get(o));
            for (Object x : inside) if (x != null) todo.push(x);
        }
        return n;
    }
}
