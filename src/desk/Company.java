package desk;

import java.util.List;

/** A company, and the companies it owns. Those can own companies too. */
public record Company(
        String name,        // different for every company, such as "Oak"
        int shares,         // how many shares it holds itself, not counting the companies it owns
        List<Company> owns  // the companies it owns directly. Empty if there are none, never null
) {}
