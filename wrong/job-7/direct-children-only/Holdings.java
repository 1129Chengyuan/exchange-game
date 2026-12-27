import desk.*;
import java.util.*;

public class Holdings {

    /** For every company in the tree, by name: its own shares plus those of all companies below it. */
    public Map<String, Integer> totals(Company top) {
        Map<String, Integer> totals = new HashMap<>();
        add(top, totals);
        return totals;
    }

    /** Fills in this company and everything below it, and returns this company's total. */
    private int add(Company company, Map<String, Integer> totals) {
        int total = company.shares();
        for (Company owned : company.owns()) {
            add(owned, totals);
            total += owned.shares();
        }
        totals.put(company.name(), total);
        return total;
    }
}
