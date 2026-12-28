package exchange.levels.v2;

import desk.*;
import exchange.core.Cases.Case;
import exchange.core.Script;
import java.util.*;
import java.util.function.Function;

/**
 * Test cases for classes that get Quotes. The player can't see the constructor's arguments or the market in a list of calls,
 * so the text of a call also says what the market shows, in lines in brackets below it. There, contracts have the briefs' short names, such as C100.
 */
final class QuotedCase {
    private QuotedCase() {}

    /** One call. quotes is what changes in the market just before it, and only calls that return something can have them. */
    record Step(String method, String text, List<OptionQuote> quotes, List<String> notes, Object... args) {
        static Step of(String text, String method, Object... args) { return new Step(method, text, List.of(), List.of(), args); }
        Step at(OptionQuote... q) { return new Step(method, text, List.of(q), notes, args); }
        Step note(String s) { return new Step(method, text, quotes, List.of(s), args); }

        /** Each extra line starts with a bracket: Cases cuts from there when it wants only the method's name. */
        Script.Call call(boolean first) {
            StringBuilder s = new StringBuilder(text);
            for (String n : notes) s.append("\n(").append(n).append(")");
            for (OptionQuote q : quotes) s.append(first ? "\n(" : "\n(Now ").append(say(q)).append(")");
            return Script.callAs(s.toString(), method, args);
        }
    }

    /**
     * silent is the method that returns nothing. The market is the same for both classes during a call. Script compares each
     * answer with two calls of `compare`, the official one first, so after the second one it's time for the next quotes.
     * That doesn't happen after an official answer of null, so no quotes may change after one.
     */
    static Case test(String className, Function<Quotes, Object[]> constructor, String silent, String method, String name, Step... steps) {
        return new Case(method, name, log -> {
            Map<Contract, OptionQuote> market = new HashMap<>();
            List<Step> asking = Arrays.stream(steps).filter(s -> !s.method.equals(silent)).toList();
            show(market, asking.getFirst());
            int[] compared = {0};
            Script script = Script.fresh(className, () -> constructor.apply(market::get));
            for (Step s : asking) script.compare(s.method, answer -> {
                if (++compared[0] % 2 == 0 && compared[0] / 2 < asking.size()) show(market, asking.get(compared[0] / 2));
                return answer;
            });
            Script.Call[] calls = new Script.Call[steps.length];
            for (int i = 0; i < steps.length; i++) calls[i] = steps[i].call(i == 0);
            script.test(method, name, calls).body().run(log);
        });
    }

    private static void show(Map<Contract, OptionQuote> market, Step s) { for (OptionQuote q : s.quotes) market.put(q.contract(), q); }

    static String name(Contract c) { return (c.right() == Right.CALL ? "C" : "P") + c.strike() / 100; }
    static String name(Leg l) { return l.side() + " " + l.ratio() + " " + name(l.contract()); }
    static String names(List<Leg> l) { return "[" + String.join(", ", l.stream().map(QuotedCase::name).toList()) + "]"; }

    private static String say(OptionQuote q) {
        return name(q.contract()) + ": " + (q.bid() == 0 ? "nobody wants it" : q.bidSize() + " wanted at " + q.bid()) + ", " + (q.ask() == 0 ? "nobody sells it" : q.askSize() + " for sale at " + q.ask());
    }
}
