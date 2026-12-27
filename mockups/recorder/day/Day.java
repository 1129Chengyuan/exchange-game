import java.io.*;
import java.lang.reflect.*;
import java.nio.file.*;
import java.util.*;

/** Sends one quiet day of orders to an Exchange, one at a time, and writes down everything that happens. */
public class Day {
    public static void main(String[] a) throws Exception {
        PrintStream real = System.out;
        ByteArrayOutputStream said = new ByteArrayOutputStream();
        System.setOut(new PrintStream(said, true));
        String[] names = {"Mara", "Theo", "June", "Ivo", "Sol", "Kit", "Ada", "Noor", "Finn", "Lena", "Nils", "Omar", "Rae", "Zed", "Uma", "Pia"};
        Random r = new Random(12);
        Exchange x = new Exchange();
        List<Order> unsold = new ArrayList<>(); // buyers nobody has sold to yet
        StringJoiner out = new StringJoiner(",", "[", "]");
        double mid = 2500;
        for (int i = 0; i < 48; i++) {
            mid += r.nextGaussian() * 5;
            boolean sell = i > 4 && (i == 5 || r.nextInt(100) < 45);
            Order o = new Order(names[i % names.length], (int) mid + (sell ? -22 - r.nextInt(10) : r.nextInt(-20, 21)));
            Order best = unsold.stream().max(Comparator.comparingInt(Order::price)).orElse(null);
            Trade t = null;
            String error = "";
            said.reset();
            try {
                if (sell) t = x.sell(o); else x.buy(o);
            } catch (Throwable e) { error = e.toString(); }
            if (!sell) unsold.add(o); else if (t != null) unsold.remove(t.buyer());
            Field f = Exchange.class.getDeclaredField("bids");
            f.setAccessible(true);
            PriorityQueue<Order> q = new PriorityQueue<>((PriorityQueue<Order>) f.get(x));
            StringJoiner waiting = new StringJoiner(",", "[", "]"), prints = new StringJoiner(",", "[", "]");
            while (!q.isEmpty()) { Order b = q.poll(); waiting.add("[\"" + b.name() + "\"," + b.price() + "]"); }
            for (String s : said.toString().split("\n")) if (!s.isBlank()) prints.add("\"" + s.replace("\"", "\\\"") + "\"");
            out.add(String.format("{\"sell\":%b,\"name\":\"%s\",\"price\":%d,\"buyer\":%s,\"paid\":%d,\"best\":%s,\"bestPrice\":%d,\"error\":\"%s\",\"prints\":%s,\"waiting\":%s}",
                sell, o.name(), o.price(), t == null ? "null" : "\"" + t.buyer().name() + "\"", t == null ? 0 : t.buyer().price(),
                best == null ? "null" : "\"" + best.name() + "\"", best == null ? 0 : best.price(), error, prints, waiting));
        }
        real.print(out);
    }
}
