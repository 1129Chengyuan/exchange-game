package exchange.levels.s6;

import exchange.core.Day;
import exchange.core.Level;
import java.util.List;
import java.util.Map;

public final class RiskLimits extends Level {
    @Override public String id() { return "6-1"; }
    @Override public String title() { return "Risk limits"; }
    @Override public String problem() { return "Someone types 20,000 instead of 2,000. Then a bug sends order after order, and nobody can stop it."; }
    @Override public List<String> skills() { return List.of("constructors", "final fields", "Integer and null", "sliding windows", "volatile"); }
    @Override public List<String> files() { return List.of("RiskGate"); }

    @Override public String brief() {
        return """
            One bad order can ruin a trading firm in seconds. In 2012 a faulty program at Knight Capital sent millions of orders in 45 minutes and lost over 400 million dollars. So every order must pass a gate before it leaves.

            ## What to write
            Finish the class `RiskGate`. The program creates one gate and uses it all day. It calls `lastPrice` whenever a stock trades, and `check` once for each order that wants to go out. Your gate has to remember the four limits, the last price of each stock, and enough about earlier orders to apply the rate limit.

            ## RiskGate(int maxShares, int maxPosition, int maxPercent, int maxPerSecond)
            The four limits. They never change afterwards.

            ## void lastPrice(String stock, int price)
            This stock just traded at `price`, in cents. It replaces the earlier price of that stock.

            ## Verdict check(Order order, int position, long millis)
            `position` is how many shares of `order.stock()` we own right now. It's below 0 if we sold shares we don't have, which is called being short. The caller keeps track of it, so you don't have to. `millis` is the time now, in milliseconds.

            Refuse the order if any of these is true:
            1. `stop()` was called earlier.
            2. `order.shares()` is 0 or less.
            3. `order.shares()` is more than `maxShares`.
            4. The position after the order would be more than `maxPosition` or less than `-maxPosition`. A BUY adds `order.shares()` to `position`, and a SELL subtracts them. There's one exception: if the position after the order is closer to 0 than `position` is now, this rule doesn't apply. Otherwise you could never get out of a position that's too big.
            5. `lastPrice` was never called for `order.stock()`.
            6. `order.price()` is more than `maxPercent` percent above or below the stock's last price. The percentage is of the last price.
            7. `maxPerSecond` orders were already let through in the last 1,000 ms. An order let through at time `t` counts while `millis - t` is less than 1000. Refused orders never count.

            Landing exactly on `maxShares`, `maxPosition`, or `maxPercent` is allowed.

            To refuse, return `Verdict.no("your reason")`. Any reason that isn't blank is fine, and if several rules are broken, name whichever you like. Otherwise return `Verdict.OK`.

            ## void stop()
            The red button. From now on `check` refuses every order, and nothing undoes it. Calling it twice is fine.

            ## boolean stopped()
            `true` if `stop()` was ever called, otherwise `false`.

            ## Example
            The gate is `new RiskGate(2000, 5000, 5, 5)`. The day opens with the same calls. Each check is one order, so the first means a BUY of 300 ACME at 20.00.

            %s

            ## How fast
            The gate runs all day, so old orders mustn't slow it down. After it has let 64,000 orders through, one `check` must take less than 4 µs on average. A µs is a millionth of a second.

            ## You can rely on
            - `millis` never goes backwards, but several orders can have the same time.
            - Prices and limits are above 0.
            - The program sends every order you allow, and none that you refuse.
            - `stop` may be called from another thread than `check`.
            """.formatted(GateDay.example());
    }

    @Override public List<String> hints() {
        return List.of(
            "Store each limit in a `private final int` field, and write one `if (...) return Verdict.no(...);` for each rule, with `return Verdict.OK;` at the end. No else needed. Do rules 1 to 6 first and leave the rate limit for last.",
            "For rule 4, work out `int after` first. Then compare `Math.abs(after)` with `maxPosition`, and with `Math.abs(position)` for the exception.",
            "Keep the prices in a `Map<String, Integer>`. `map.get` returns an `Integer`, which is null for an unknown stock. Whole-number division drops the fraction, so for rule 6 multiply instead: `Math.abs(order.price() - last) * 100L > (long) last * maxPercent`.",
            "For rule 7, you need the times of the orders you let through. Keeping them all makes each check slower as the day goes on. A time that's 1000 ms old never matters again, so throw it away. They arrive oldest first, so the ones to drop are always at the same end.",
            "Use an `ArrayDeque<Long>`: `while (!sent.isEmpty() && sent.peekFirst() <= millis - 1000) sent.pollFirst();`. Then `sent.size()` is the number of orders in the window. Add `millis` as the very last step before `return Verdict.OK`, so a refused order never gets in.",
            "Declare the button's field `private volatile boolean stopped;`. `volatile` makes sure that a change on one thread is seen by the others right away.");
    }

    @Override public List<String[]> phrasebook() {
        return List.of(
            row("def __init__(self, limit):\n    self.limit = limit", "RiskGate(int limit) {\n    this.limit = limit;\n}"),
            row("last = prices.get(stock)\nif last is None:", "Integer last = prices.get(stock);\nif (last == null) { ... }"),
            row("abs(x)", "Math.abs(x)"),
            row("f\"over {n} shares\"", "\"over \" + n + \" shares\""),
            row("d = deque()", "Deque<Long> d = new ArrayDeque<>();"),
            row("d.append(x)", "d.addLast(x);"),
            row("d.popleft()", "d.pollFirst()  // null when empty"),
            row("d[0]", "d.peekFirst()  // null when empty"));
    }

    @Override public Map<String, String> starter() {
        return Map.of("RiskGate", """
            import desk.*;
            import java.util.*;

            /** Every order must pass through here before it goes to an exchange. */
            public class RiskGate {

                /**
                 * maxShares: the most shares in one order.
                 * maxPosition: the most shares we may own, or be short, in one stock.
                 * maxPercent: how far an order's price may be from the last price, in percent.
                 * maxPerSecond: the most orders let through in any 1,000 ms.
                 */
                public RiskGate(int maxShares, int maxPosition, int maxPercent, int maxPerSecond) {
                }

                /** The stock just traded at this price, in cents. */
                public void lastPrice(String stock, int price) {
                }

                /**
                 * May this order go out? Returns Verdict.OK, or Verdict.no with a reason.
                 * position is how many shares of this stock we own now, below 0 if we're short.
                 * millis is the time now, in milliseconds.
                 */
                public Verdict check(Order order, int position, long millis) {
                    return Verdict.OK;
                }

                /** The red button. From now on every order is refused, and nothing undoes it. */
                public void stop() {
                }

                /** Has the red button been pressed? */
                public boolean stopped() {
                    return false;
                }
            }
            """);
    }

    @Override public int limitSeconds() { return 10; }
    @Override public void play(Day day) { GateDay.play(day); }
}
