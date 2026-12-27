package exchange.core;

import desk.Order;
import desk.Side;
import desk.Trade;
import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;

/** Shows what is really inside the player's objects, whatever fields they chose. */
public final class Look {
    private Look() {}
    private static final int ITEMS = 14;

    public static List<Object> at(Object o) {
        List<Object> out = new ArrayList<>();
        for (Field f : o.getClass().getDeclaredFields()) {
            if (f.isSynthetic() || Modifier.isStatic(f.getModifiers()) && Modifier.isFinal(f.getModifiers())) continue;
            try {
                f.setAccessible(true);
                out.add(field(f.getName(), f.get(o)));
            } catch (RuntimeException | IllegalAccessException e) {
                out.add(Day.map("name", f.getName(), "text", "could not be read", "items", List.of()));
            }
        }
        return out;
    }

    private static Object field(String name, Object v) {
        List<Object> items = new ArrayList<>();
        String text;
        if (v instanceof Map<?, ?> m) {
            text = v.getClass().getSimpleName() + ", " + m.size();
            for (Map.Entry<?, ?> e : m.entrySet()) {
                if (items.size() == ITEMS) break;
                items.add(Day.map("key", short1(e.getKey()), "big", short1(e.getKey()), "text", short1(e.getValue())));
            }
        } else if (v instanceof Collection<?> c) {
            text = v.getClass().getSimpleName() + ", " + c.size();
            if (c instanceof PriorityQueue<?> q) {
                PriorityQueue<?> copy = new PriorityQueue<>(q); // shown in the order they would come out
                while (!copy.isEmpty() && items.size() < ITEMS) items.add(item(copy.poll()));
            } else for (Object x : c) {
                if (items.size() == ITEMS) break;
                items.add(item(x));
            }
        } else if (v != null && v.getClass().isArray()) {
            int n = Array.getLength(v);
            text = v.getClass().getComponentType().getSimpleName() + "[" + n + "]";
            for (int i = 0; i < n && i < ITEMS; i++)
                items.add(Day.map("key", "" + i, "big", "" + i, "text", short1(Array.get(v, i))));
        } else text = short1(v);
        return Day.map("name", name, "text", text, "items", items);
    }

    private static Object item(Object x) {
        if (x instanceof Order o)
            return Day.map("key", "o" + o.id(), "big", money(o.price()), "text", o.trader() + ", " + o.shares(), "side", o.side() == Side.BUY ? "buy" : "sell");
        if (x instanceof Trade t) return Day.map("key", t.buyId() + "-" + t.sellId(), "big", money(t.price()), "text", t.shares() + " shares");
        return Day.map("key", short1(x), "big", "", "text", short1(x));
    }

    private static String short1(Object v) {
        if (v instanceof Order o) return o.trader() + " " + (o.side() == Side.BUY ? "buys " : "sells ") + o.shares() + " at " + money(o.price());
        if (v instanceof Collection<?> c) {
            StringBuilder s = new StringBuilder(c.size() + ": ");
            int n = 0;
            for (Object x : c) { if (n++ == 3) { s.append("…"); break; } if (n > 1) s.append("; "); s.append(short1(x)); }
            return s.toString();
        }
        if (v instanceof Map<?, ?> m) return short1(m.entrySet().stream().limit(4).map(e -> e.getValue() instanceof Order ? e.getValue() : new Pair(e.getKey(), e.getValue())).toList()).replaceFirst("^\\d+", "" + m.size());
        if (v == null) return "null";
        String s;
        // A plain object of the player's prints as Node@1b2c3d, which says nothing. Show its simple fields instead.
        if (v.getClass().getName().indexOf('.') < 0 && !v.getClass().isRecord() && !v.getClass().isEnum() && !hasToString(v)) s = simple(v);
        else if (!v.getClass().isArray() && !hasToString(v)) s = v.getClass().getSimpleName(); // Name@1a2b3c says nothing
        else s = String.valueOf(v).replaceAll("\\[[IJDZL][\\w.;]*@[0-9a-f]+", "[...]");
        return s.length() > 180 ? s.substring(0, 179) + "…" : s;
    }

    private record Pair(Object key, Object value) {
        @Override public String toString() { return short1(key) + " → " + short1(value); }
    }

    private static boolean hasToString(Object v) {
        try { return v.getClass().getMethod("toString").getDeclaringClass() != Object.class; }
        catch (NoSuchMethodException e) { return true; }
    }

    private static String simple(Object v) {
        StringBuilder s = new StringBuilder(v.getClass().getSimpleName());
        String sep = " ";
        for (Field f : v.getClass().getDeclaredFields()) {
            if (f.isSynthetic() || Modifier.isStatic(f.getModifiers())) continue;
            Class<?> t = f.getType();
            boolean many = Collection.class.isAssignableFrom(t) || Map.class.isAssignableFrom(t);
            if (!many && !t.isPrimitive() && t != String.class && !t.isEnum()) continue;
            try { f.setAccessible(true); s.append(sep).append(f.getName()).append('=').append(many ? short1(f.get(v)) : f.get(v)); sep = ", "; }
            catch (IllegalAccessException e) { /* skip it */ }
        }
        return s.toString();
    }

    public static String money(double cents) { return String.format("%.2f", cents / 100); }
}
