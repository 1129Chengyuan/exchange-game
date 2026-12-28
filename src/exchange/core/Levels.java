package exchange.core;

import java.util.ArrayList;
import java.util.List;

/** Every level, in play order. A set lists its levels in a class named All in its own package. */
public final class Levels {
    private Levels() {}

    public record Chapter(String id, String title, String about, List<Level> levels) {}

    public static final List<Chapter> SETS = load();

    private static List<Chapter> load() {
        List<Chapter> out = new ArrayList<>();
        for (String s : List.of("s1", "s2", "s3", "s4", "s5", "s6", "s7", "s8", "daily", "jobs", "v1", "v2", "v3", "v4", "v5")) {
            try {
                out.add((Chapter) Class.forName("exchange.levels." + s + ".All").getField("SET").get(null));
            } catch (ClassNotFoundException e) {
                // Not built yet.
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }
        return List.copyOf(out);
    }

    public static List<Level> all() { return SETS.stream().flatMap(c -> c.levels().stream()).toList(); }

    public static Level find(String id) {
        return all().stream().filter(l -> l.id().equals(id)).findFirst().or(() -> extras().stream().filter(l -> l.id().equals(id)).findFirst()).orElse(null);
    }

    /** Extra goals for passed levels. They aren't levels of their own, so they're not in all() or in any total. */
    public static List<Extra> extras() { return EXTRAS; }

    private static final List<Extra> EXTRAS = loadExtras();

    @SuppressWarnings("unchecked")
    private static List<Extra> loadExtras() {
        List<Extra> out = new ArrayList<>();
        for (Chapter c : SETS) try {
            out.addAll((List<Extra>) Class.forName(c.levels().getFirst().getClass().getPackageName() + ".Extras").getField("ALL").get(null));
        } catch (ClassNotFoundException e) {
            // This set has none.
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException(e);
        }
        return List.copyOf(out);
    }

    /** The extra goals of a level, or null. */
    public static Extra extra(Level l) { return EXTRAS.stream().filter(e -> e.base().id().equals(l.id())).findFirst().orElse(null); }
}
