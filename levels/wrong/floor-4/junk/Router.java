import desk.*;
import java.util.*;

public class Router {
    private int n;
    public List<Slice> route(Side side, int shares, int limit, List<VenueBook> books) {
        return switch (n++ % 4) {
            case 0 -> null;
            case 1 -> Arrays.asList(null, new Slice(null, 5, 5), new Slice("Moon", 2500, 100));
            case 2 -> List.of(new Slice("East", 0, -5), new Slice("East", 9999, Integer.MAX_VALUE));
            default -> List.of(new Slice("East", 9999, 900_000));
        };
    }
}
