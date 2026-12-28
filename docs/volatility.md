# The volatility desk (expansion)

A separate campaign. The player now works for a hedge fund that trades options, and builds the system that executes
those trades and keeps their risk under control. docs/levels.md still applies: brief style, hints, wrong versions, checks.

## Fixed decisions
- Own screen, own progress, own code folder `volatility`. It never touches `my-code/system`, and it doesn't count
  toward the main game's levels. It's open from the start, with a note that it's meant for after opening day.
- **The game does the math.** Pricing goes through `Model`. The player never writes a formula from finance beyond
  adding, multiplying, and comparing. Each market word is explained in plain words where it first appears.
- **No new Java for its own sake.** Only what sets 1 to 8 already used: records, enums, interfaces, sealed types and
  switch, maps, TreeMap, ArrayDeque, PriorityQueue, comparators, exceptions. The difficulty is in the design and state.
- Difficulty starts where set 4 ends. Briefs say exactly what, never how. Hints carry the design.
- No greedy or dynamic programming puzzles.

## Units, the same everywhere
- Prices are whole cents for one share. One option contract covers 100 shares, so a price of 250 costs 25,000 cents.
- Volatility is in points: 24.5 means 24.5% a year.
- `Greeks` are for one contract: delta in shares, gamma in shares per 1.00 move, vega in dollars per point,
  theta in dollars per day.
- Days are whole numbers counted from the start of the campaign. An option can still trade on its expiry day.

## Shared types (`src/desk`)
| Type | What it is |
|---|---|
| `Right` | enum `CALL`, `PUT` |
| `Contract` | record: stock, expiry day, strike in cents, right |
| `OptionQuote` | record: contract, bid, bidSize, ask, askSize. 0 means nobody is there |
| `Greeks` | record of four doubles, with `plus` and `times` |
| `Model` | interface: `price`, `greeks`, `volatility`, all given by the game |
| `Leg` | record: contract, side, ratio |
| `OptionPackage` | record: id, list of legs, how many, net limit |
| `OptionOrder`, `OptionReport` | an order for one contract, and the sealed messages that come back |

## Levels
| Level | What goes wrong | Player's class |
|---|---|---|
| v1-1 The option chain, v1-2 Forty thousand contracts | thousands of quotes, and nobody can find the right contract | `Chain` |
| v1-3 What we own | buying, selling short, and crossing zero with a 100 multiplier | `OptionBook` |
| v1-4 Expiry day | options turn into shares, or into nothing | `OptionBook` adds `expire` |
| v2-1 One price for many legs | a package has its own price and its own size | `PackagePricer` |
| v2-2 Leg by leg | half a package is a risk nobody asked for | `LegWorker` |
| v2-3 The missing leg | a leg is refused or too slow: finish it or undo it | `LegWorker` adds `late` |
| v3-1 Risk in one number | total Greeks, kept up to date at speed | `Exposure` |
| v3-2 Staying neutral | hedge with shares, without hedging twice | `Hedger` |
| v3-3 What if | test the book against crashes before each trade | `ScenarioGate` |
| v4-1 Orders in volatility | a limit in points, while the share price moves | `VolatilityOrder` |
| v4-2 Buying vega | reach a risk target across many contracts | `VegaBuyer` |
| v4-3 Where the money came from | split the day's profit into its causes | `ProfitReport` |
| v5-1 The whole desk | joins it all | `VolatilityDesk` |
| v5-2 The volatility spike | quotes vanish and every risk moves at once | `VolatilityDesk` |
| v5-3 Dead in the middle | crashes with half-finished packages | `VolatilityDesk` |

## New on screen
- An option chain: calls on the left, strikes in the middle, puts on the right, our positions marked.
- A what-if grid: share price moves across, volatility moves down, colored by profit or loss.
- Both are drawn only from what the day recorded, and only when playback gets there.

## How the finale is checked
`levels/v5/DeskDay` never compares orders with a reference. It keeps its own count and checks facts that must hold for any
design: loose legs, limits, delta, positions, profit, and nothing half done at the end. Keep it that way, so that the player
can design the desk freely. After a change, run each solution over many extra seeds with `Day.offscreen(seed)`.
`VolatilityOrder`, `VegaBuyer`, and `ProfitReport` from set 4 stand alone and aren't part of the finale.
