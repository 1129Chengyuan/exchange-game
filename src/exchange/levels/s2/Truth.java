package exchange.levels.s2;

import desk.Order;
import desk.OrderState;
import desk.Report;
import desk.Side;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The trusted tracker that the player's is compared with. It keeps every fill and adds them up again each time. */
public final class Truth {
    public final Map<Long, Order> orders = new LinkedHashMap<>();
    private final Map<Long, OrderState> states = new LinkedHashMap<>();
    private final Map<Long, List<Report.Fill>> fills = new LinkedHashMap<>();
    private final Set<Long> seen = new HashSet<>();
    public final List<Report> unknown = new ArrayList<>();

    public void sent(Order o) {
        orders.put(o.id(), o);
        states.put(o.id(), OrderState.SENT);
        fills.put(o.id(), new ArrayList<>());
    }

    public void on(Report r) {
        if (r instanceof Report.Fill f && !seen.add(f.fillId())) return;
        long id = r.orderId();
        if (!orders.containsKey(id)) { unknown.add(r); return; }
        OrderState now = states.get(id);
        switch (r) {
            case Report.Accepted a -> { if (now == OrderState.SENT) states.put(id, OrderState.ACCEPTED); }
            case Report.Fill f -> {
                fills.get(id).add(f);
                if (!now.done()) states.put(id, filled(id) >= orders.get(id).shares() ? OrderState.FILLED : OrderState.PARTLY_FILLED);
            }
            case Report.Cancelled c -> { if (!now.done()) states.put(id, OrderState.CANCELLED); }
            case Report.Rejected x -> { if (!now.done()) states.put(id, OrderState.REJECTED); }
        }
    }

    public List<Report.Fill> missing(List<Report.Fill> statement) { return statement.stream().filter(f -> !seen(f.fillId())).distinct().toList(); }
    public boolean seen(long fillId) { return seen.contains(fillId); }
    public OrderState state(long id) { return states.get(id); }
    public int filled(long id) { return fills.getOrDefault(id, List.of()).stream().mapToInt(Report.Fill::shares).sum(); }
    public int left(long id) { return !orders.containsKey(id) || state(id).done() ? 0 : orders.get(id).shares() - filled(id); }

    public double averagePrice(long id) {
        long money = 0;
        for (Report.Fill f : fills.getOrDefault(id, List.of())) money += (long) f.price() * f.shares();
        return filled(id) == 0 ? 0 : (double) money / filled(id);
    }

    public int position(String stock) {
        int n = 0;
        for (Order o : orders.values()) if (o.stock().equals(stock)) n += o.side() == Side.BUY ? filled(o.id()) : -filled(o.id());
        return n;
    }

    public List<Long> open() { return orders.keySet().stream().filter(id -> !state(id).done()).toList(); }
}
