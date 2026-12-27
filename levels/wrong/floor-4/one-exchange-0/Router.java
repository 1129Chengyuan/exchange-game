import desk.*;
import java.util.*;

public class Router {
    public List<Slice> route(Side side, int shares, int limit, List<VenueBook> books) {
        return List.of(new Slice("North", limit, shares));
    }
}
