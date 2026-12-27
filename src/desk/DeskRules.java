package desk;

import java.util.List;

/** What the volatility desk must respect. It trades the options and shares of one stock. */
public record DeskRules(
        String stock,
        int maxLoose,             // the most packages of one request that may be begun but not complete
        int band,                 // our delta may be this far from 0 without a hedge
        int lot,                  // hedges are for a multiple of this many shares
        int maxShares,            // the most shares in one hedge
        List<Scenario> scenarios, // the bad days to imagine
        long maxLoss              // the most we may lose in any of them, in cents
) {}
