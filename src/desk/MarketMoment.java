package desk;

import java.util.Map;

/** Everything the market said at one moment. */
public record MarketMoment(
        int day,                             // the day number
        Map<String, Integer> sharePrices,    // for each stock, in cents
        Map<Contract, Double> volatilities,  // for each contract, in points
        Map<Contract, Integer> prices        // for each contract, in cents for one share
) {}
