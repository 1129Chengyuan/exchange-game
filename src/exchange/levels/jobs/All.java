package exchange.levels.jobs;

import exchange.core.Levels;
import java.util.List;

public final class All {
    public static final Levels.Chapter SET = new Levels.Chapter("jobs", "Client jobs",
        "Short, optional jobs for other people. Each stands alone, and each is good practice with one data structure.",
        List.of(new MostTraded(), new RuleBrackets(), new OrderPairs(), new TradingHalts(), new BusiestStretch(), new PaperTrail(),
            new WhoOwnsWhat(), new PriceBackThen(), new RecentQuotes(), new OneTimeline(), new MiddlePrice(), new SharedPhones()));
}
