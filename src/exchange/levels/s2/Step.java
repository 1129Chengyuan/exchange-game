package exchange.levels.s2;

import desk.Order;
import desk.Report;
import desk.Side;
import java.util.List;
import java.util.function.Function;

/**
 * One call in a level's worked example. The brief shows it with the answer from Truth, and the trading day opens
 * with the same orders, reports, and statements, so the two can't disagree. Only one of the first four is set.
 */
record Step(Order sent, Report report, List<Report.Fill> statement, Function<Truth, Object> question, String call, String note) {

    static Step sent(long id, Side side, String stock, int price, int shares, String note) {
        return new Step(new Order(id, "Juniper Fund", stock, side, price, shares), null, null, null,
            "sent(id=" + id + ", side=" + side + ", stock=" + stock + ", price=" + price + ", shares=" + shares + ")", note);
    }

    static Step on(Report report, String note) { return new Step(null, report, null, null, "on(" + report + ")", note); }

    static Step missing(List<Report.Fill> statement, String note) {
        return new Step(null, null, statement, null, "missing([" + String.join(", ", statement.stream().map(f -> "fill " + f.fillId()).toList()) + "])", note);
    }

    static Step ask(String call, Function<Truth, Object> question, String note) { return new Step(null, null, null, question, call, note); }

    /** The example as text for a brief. */
    static String example(List<Step> steps) {
        Truth truth = new Truth();
        StringBuilder out = new StringBuilder("```example");
        for (Step s : steps) {
            out.append('\n').append(s.call).append('\n');
            if (s.sent != null) truth.sent(s.sent);
            else if (s.report != null) truth.on(s.report);
            else out.append("=> ").append(s.statement != null ? truth.missing(s.statement) : s.question.apply(truth)).append('\n');
            out.append(s.note).append('\n');
        }
        return out.append("```").toString();
    }
}
