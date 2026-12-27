package desk;

import java.util.List;

/** Several options traded as one. It's only useful to us if we get all of its legs. */
public record OptionPackage(
        List<Leg> legs,  // the parts, each for a different contract
        int count,       // how many packages we want
        int limit        // the most we pay for one package, in cents for one share. Below 0, it's money we must get
) {
    /** How it looks when you print it. */
    @Override public String toString() {
        return count + " of " + legs + " for at most " + limit;
    }
}
