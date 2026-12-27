import java.util.*;

public class LinkedAccounts {

    /** Every account, grouped with those it shares a number with, directly or through others. All sorted. */
    public List<List<String>> groups(Map<String, List<String>> phones) {
        Map<String, List<String>> byPhone = new HashMap<>();
        phones.forEach((account, numbers) -> {
            for (String phone : numbers) byPhone.computeIfAbsent(phone, p -> new ArrayList<>()).add(account);
        });

        List<List<String>> groups = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (String account : new TreeSet<>(phones.keySet())) // by name, so the groups come out sorted
            if (seen.add(account)) groups.add(reachable(account, phones, byPhone, seen));
        return groups;
    }

    private List<String> reachable(String start, Map<String, List<String>> phones, Map<String, List<String>> byPhone, Set<String> seen) {
        List<String> group = new ArrayList<>();
        Deque<String> todo = new ArrayDeque<>(List.of(start));
        while (!todo.isEmpty()) {
            String account = todo.poll();
            group.add(account);
            for (String phone : phones.get(account)) {
                List<String> sharing = byPhone.remove(phone); // each number needs a look only once
                if (sharing == null) continue;
                for (String other : sharing) if (seen.add(other)) todo.add(other);
            }
        }
        Collections.sort(group);
        return group;
    }
}
