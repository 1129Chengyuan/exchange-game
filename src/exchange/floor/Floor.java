package exchange.floor;

import java.util.ArrayList;
import java.util.List;

/** Every station that can open for business. */
public final class Floor {
    private Floor() {}

    public static final List<Scene> SCENES = load();

    private static List<Scene> load() {
        List<Scene> out = new ArrayList<>();
        for (int i = 1; i <= 8; i++) {
            try {
                out.add((Scene) Class.forName("exchange.floor.Scene" + i).getDeclaredConstructor().newInstance());
            } catch (ClassNotFoundException e) {
                // Not built yet.
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException(e);
            }
        }
        return List.copyOf(out);
    }

    public static Scene find(String set) { return SCENES.stream().filter(s -> s.set().equals(set)).findFirst().orElse(null); }
}
