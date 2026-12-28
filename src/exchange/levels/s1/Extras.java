package exchange.levels.s1;

import desk.Order;
import desk.Side;
import exchange.core.Count;
import exchange.core.Extra;
import exchange.core.Extra.Goal;
import java.util.List;

public final class Extras {
    public static final List<Extra> ALL = List.of(
        new Extra(new FirstTrades(),
            new Goal("no-loops", "No loops", Count.LOOPS, 0, "loop", "loops",
                "Find the best order with a stream: no `for`, `while`, or `do` anywhere. A stream says what you want from a list, and Java does the looping.",
                List.of("Streams", "Comparator", "Optional"),
                List.of("`min` on a stream takes a `Comparator`, which `Comparator.comparingInt(Order::price)` makes for you.",
                    "`min` gives an `Optional<Order>`, because the list may be empty. `isEmpty()` asks, and `get()` takes the order out.",
                    "`min` finds the cheapest seller and `max` the highest buyer. On a tie, both keep the order that came first.")),
            new Goal("short", "Say it once", Count.STATEMENTS, 14, "statement", "statements",
                "At most 14 statements in your methods. A statement is a line ending in `;`, or an `if` or a loop. `buy` and `sell` do nearly the same thing twice.",
                List.of("Removing repetition", "Conditions", "Methods"),
                List.of("Which list to search, and which list to wait in, depend only on `order.side()`. `buying ? sellers : buyers` picks a list.",
                    "Only the comparison is different. If you multiply both prices by -1 for a seller, the highest price becomes the lowest."))),
        new Extra(new PartialFills(),
            new Goal("no-null", "No null", Count.NULLS, 0, "null", "nulls",
                "Don't write `null` anywhere. A method that may find nothing returns an `Optional<Order>`, so nobody can forget to check.",
                List.of("Optional", "Streams"),
                List.of("`Optional.empty()` means nothing was found, and `Optional.of(order)` holds an order. `stream().min(...)` already returns one.",
                    "`best.map(Order::price).orElse(0)` is the price, or 0 if there is no order. That's all of `bestBid`.")),
            new Goal("short", "Say it once", Count.STATEMENTS, 22, "statement", "statements",
                "At most 22 statements in your methods. A statement is a line ending in `;`, or an `if` or a loop. Move what repeats into a small method.",
                List.of("Removing repetition", "Methods", "Conditions"),
                List.of("One method can find the best order in either list, if it looks at the side of the orders in it.",
                    "`cancel` can be one line: `removeIf` already returns whether it removed anything, and `||` tries the second list only if needed.")),
            new Goal("light", "Leave no garbage", Extras::waiting, 0, "byte for each waiting order", "bytes for each waiting order",
                "An order that only waits must create 0 bytes of new objects. Java has to stop and clean up what you create, and a fast exchange can't afford to stop.",
                List.of("Creating objects", "Loops", "ArrayList"),
                List.of("Three things often create objects without looking like it: `new ArrayList<>()`, a for-each loop, and `withShares`.",
                    "`List.of()` with nothing in it is always the same shared list, so returning it creates nothing.",
                    "A for-each loop over a list makes an iterator. `for (int i = 0; i < list.size(); i++)` with `get(i)` doesn't.",
                    "`withShares` always copies. If nothing was traded, add the order you were given."))),
        new Extra(new RealBook(),
            new Goal("shrink", "Change, don't copy", Extras::shrinking, 0, "byte for each change", "bytes for each change",
                "Making a waiting order smaller with `change` must create 0 bytes of new objects. An `Order` can't change, so `withShares` makes a new one each time. A small class of your own can hold a number that changes. (The small objects Java makes for keys, to look something up in a map, aren't counted.)",
                List.of("Classes", "Creating objects", "Records"),
                List.of("Write a small class for one waiting order, next to your class for a price. It keeps the `Order` in a `final` field, and the shares it has left in an `int` that isn't final.",
                    "A map holds a reference to an object, not a copy. If both of your maps hold the same object, changing its `int` shows in both, and you don't need to call `put` again.",
                    "A `Map<Long, Integer>` for the shares left isn't enough. Storing a new number above 127 in it creates a new `Integer`. The total at a price needs a plain `int` field too.",
                    "The object can also keep a reference to the price level it waits in. Then making it smaller is two lines: change the level's total by the difference, and set the shares left.")),
            new Goal("one-loop", "One loop", Count.LOOPS, 1, "loop", "loops",
                "Only one `for`, `while`, or `do` in all of your code. Trading needs that one, so `submit` and `submitMarket` have to share it, and `depth` becomes a stream. A stream can walk through a map in order and stop early, so it stays fast.",
                List.of("Streams", "TreeMap", "Removing repetition"),
                List.of("`submit` and `submitMarket` differ in two things: the worst price they accept, and what happens to the shares left over. One private method can take that price as a parameter and return the shares left over.",
                    "A map has no `stream()`, but `map.entrySet().stream()` goes through its pairs. For a `TreeMap`, that's in the order of its keys.",
                    "`limit(levels)` keeps the first few and then stops, so the other prices are never looked at. Put it before `map`, which turns each pair into a `PriceLevel`."))));

    /**
     * What making a waiting order smaller leaves behind. Ids and prices are at most 127, because Java keeps ready-made
     * objects for those, so looking them up in a map creates nothing. Shares stay far above that.
     */
    private static long shrinking(Object code) throws Throwable {
        Object exchange = Count.create("Exchange");
        var submit = Count.method(exchange, "submit", Order.class);
        var change = Count.method(exchange, "change", long.class, int.class);
        int n = 100;
        for (int i = 0; i < n; i++) {
            Order o = i % 2 == 0 ? new Order(i + 1, "Mara", "ACME", Side.BUY, 40 + i % 10, 10_000) : new Order(i + 1, "Mara", "ACME", Side.SELL, 60 + i % 10, 10_000);
            Object trades = (Object) submit.invokeExact(exchange, (Object) o);
        }
        return Count.bytes(200, 400, i -> { boolean waiting = (boolean) change.invokeExact(exchange, (long) (i % n + 1), 9_990 - i); });
    }

    /** What an order that only waits leaves behind for Java to clean up. */
    private static long waiting(Object code) throws Throwable {
        Object exchange = Count.create("Exchange");
        var submit = Count.method(exchange, "submit", Order.class);
        Order[] orders = new Order[300];
        for (int i = 0; i < orders.length; i++) orders[i] = i % 2 == 0
            ? new Order(i + 1, "Mara", "ACME", Side.BUY, 2400 - i, 100) : new Order(i + 1, "Mara", "ACME", Side.SELL, 2600 + i, 100);
        return Count.bytes(100, 200, i -> { Object trades = (Object) submit.invokeExact(exchange, (Object) orders[i]); });
    }
}
