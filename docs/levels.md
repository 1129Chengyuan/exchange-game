# Writing levels for Exchange

Exchange is a local game that makes a strong Python programmer fluent in Java by having them build an
**execution system**: software that takes "buy 50,000 ACME by 3pm across four exchanges" and gets it done well.
The player can read Java but writes it slowly. They know algorithms. They have little finance background, so
explain every market term the first time, in plain words. No greedy or dynamic programming levels, and no
algorithm that the trading system doesn't need.

Read these first: `src/exchange/core/{Level,Day,Look,Child}.java`, `src/desk/*`, `src/exchange/levels/s1/*`
(the model to follow), `src/exchange/server/Workspace.java` (`enter`, `withAdds`), `tests/Check.java`.

## What a good level is
- Something goes wrong in the market, the player sees it in the log, and they write the Java that fixes it.
- 10 to 30 minutes, one real difficulty, and one or two new Java ideas. Not trivial: they found
  "append to a list" too simple. It should feel like a small piece of a real trading firm's code.
- The first few events are easy to follow one at a time. Aim for 40 to 120 events a day.
- The log says what happened in plain words, then on failure what should have happened. Facts, not a diagnosis.
  You can't foresee every bug, so compare with a simple trusted reference and report the difference.
- Never let the level itself crash on odd return values (null, negative, huge, wrong size). Use a goal's fail.
- Speed goals: only on seed 1 and only `if (day.ok())`. Thresholds must be generous (5x or more slack for a
  good solution on a slow or busy laptop) and still impossible for the slow approach. Measure both.
- Total running time under 6 seconds for a correct solution, ideally under 1.

## Briefs
Write them like a LeetCode problem. The player got stuck on 1-1 because the old brief told a story and left them to
guess what `submit` was for. Set 1 is the model.
- Sections, with `## ` headings: what to write, the exact rules, what to return, an example, what you can rely on.
- Say who calls each method, how often, and in what order. Say which state the class has to remember between calls.
- Give each case its own numbered steps. Never "the other way round for SELL". Say what happens on equal, empty,
  zero, and unknown.
- Name every value by its code: "less than or equal to `order.price()`", not "if the prices overlap".
- Examples are a run of calls with results and a reason for each. Generate the results from the level's trusted
  reference and open the trading day with the same calls (`Market.Step` in s1), so they can't drift apart.
- Hints go one small step at a time, and the solution must look like what the brief and hints lead to.
- Every `desk` type named in backticks or used in the player's files gets a blue reference tab. Its comments are part of
  the instructions, so explain each field there.

## Rules
- Player classes have no package and import `desk.*` and `java.util.*`. Shared data types are in `src/desk`;
  they are already final, so don't change them. If you need another, add it, and keep it small.
- Call player code only through `day.call(View.class, day.create("ClassName", args...))`.
- A level's `files()` must be only the classes it needs, so an unfinished class elsewhere can't block it.
- Sets build on themselves: a class's later levels add methods through `adds()`. Every earlier level in the set
  must still pass with the solution to a later one. `starter()` code must compile and do nothing useful.
- Signatures are always given. Doc comments in starters say exactly what each method must do, including what
  empty, zero, ties, and unknown ids mean. The player must never fail for something they weren't told.
- Put the official files in `levels/solutions/<level id>/`, only those that changed or were introduced in that level.
  Put two to four likely mistakes in `levels/wrong/<level id>/<short-name>/`. Write solutions as clean, idiomatic
  Java 21 that is worth learning from.
- Copy: short, plain, sentence case. Dollars and cents like 24.86. No em dashes. Talk to the player as "you".
- Phrasebook: the Python idioms this player will reach for, with the Java.
- LED text is short: about 16 characters for both sides together, uppercase, ASCII.

## Checking
`OUT=/some/temp/dir scripts/build.sh` compiles without touching the shared build. To test in parallel with others,
use your own output folders:
```
export OUT=/tmp-dir-of-yours/classes
scripts/build.sh && javac -cp $OUT -d $OUT-t tests/Check.java && java -cp $OUT:$OUT-t Check 2-
```
Check uses `build/classes` by default; pass `-Dclasses=$OUT` to use yours. Use JDK 21:
`$(/usr/libexec/java_home -v 21)/bin`. If someone else's half-written file breaks your build, compile only
`src/desk`, `src/exchange/{core,ide,server}` and your own package.

## The 25 levels
The first version had 52 levels and the player asked for fewer. There are no "from memory" levels: they test
memorization. Each level is one real problem that is longer than before, 20 to 45 minutes, and still has a single focus: a level either adds something or makes it fast, not both.

**What, not how.** The brief is always exact about what the code must do. How much it says about building it shrinks:
- Sets 1 and 2 may suggest a structure.
- From set 3 on, the brief gives behavior, limits, and speed targets, and never names the data structure or the fields.
  The design goes in the hints, from "what makes the simple way slow or wrong" down to the actual code.
- Starters give the public signatures with doc comments and nothing else, except in 1-1.

| Level | About | Player's classes. Public signatures the final system relies on must not change |
|---|---|---|
| 1-1 First trades, 1-2 Partial fills and cancels, 1-3 Three new requests, 1-4 The real order book | matching, then price levels and speed | `Exchange` |
| 2-1 Orders and positions | what happened to each order, what we own | `OrderTracker`: `void sent(Order)`, `void on(Report)`, `OrderState state(long id)` (null if unknown), `int filled(long id)`, `int left(long id)`, `double averagePrice(long id)`, `int position(String stock)`, `List<Long> open()` (oldest first) |
| 2-2 Repeated and late messages | the same class survives repeats and any order of arrival | same |
| 3-1 Live prices | rebuild the book from updates, notice gaps, recover from a snapshot | `MarketView`: `void on(Update)`, `void reset(Snapshot)`, `boolean stale()`, `int bestBid()`, `int bestAsk()` (0 if none), `List<PriceLevel> depth(Side, int levels)` |
| 3-2 The last minute, 3-3 Keeping up | add up the last minute, then a sliding window | `Tape`: `void trade(long millis, int price, int shares)`, `long volume(long now)`, `double averagePrice(long now)` |
| 4-1 The best price after fees, 4-2 Eighty thousand prices | sort all prices, then merge sorted books | `Router`: `List<Slice> route(Side, int shares, int limit, List<VenueBook>)` |
| 4-3 Unreliable exchanges | trust, from each exchange's last 5 results | `Router`: adds `void result(Slice asked, int filled)` |
| 4-4 Outages | shares on their way, and finding a place for the rest | `Router`: adds `void down(String)`, `void up(String)`, `List<Slice> reroute(List<VenueBook>)` |
| 5-1 Even pieces | interfaces, constructors, overloading, catching up after short fills | `Steady implements Strategy`: needs `Steady()` |
| 5-2 Following volume | trade with the crowd, on usual days and news days | `Follow implements Strategy` |
| 5-3 Beat the desk | the player's own design | `Best implements Strategy`: `Best(int[] typical)` |
| 6-1 Risk limits, 6-2 A gate that keeps up | limits, the red button, then a sliding window of recent orders | `RiskGate`: constructor, `lastPrice`, `check`, `stop`, `stopped` as before |
| 6-3 Crash recovery | write it down, then rebuild from it | `Journal` and `Recovery` as before |
| 7-1 A queue between threads | | `Pipeline` |
| 7-2 Shared data | | `Positions` |
| 7-3 One worker per stock | | `Workers` |
| 8-1 The whole system, 8-2 When the market breaks, 8-3 When your program dies | joins it all | `ExecutionSystem` |
| daily | optional, a new market each day | `ExecutionSystem` |
| job-1 to job-12 | optional data structure practice | stand-alone classes in folder `jobs` |

Files are matched by level id: `levels/solutions/<id>/`, `levels/wrong/<id>/`. When a level goes, delete its class, solution, and
wrong versions. When levels merge, bring over every wrong version that still makes sense.

### Example blocks
In a brief, one fenced block per example. Calls are separated by blank lines. Generate it with code from the level's trusted reference:
````
```example
submit(id=1, side=SELL, price=2510, shares=100)
=> []
Nobody is waiting to buy. Order 1 waits.

cancel(1)
=> true
Why, in one or two short sentences.
```
````
Leave out the `=> ` line for a method that returns nothing. The panel is about 52 characters wide in code type.
