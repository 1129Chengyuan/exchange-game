# The trading floor
The home screen is a map of the player's firm. Each main set is a station. Passing its levels builds it, and a built station can
**open for business**: the player's own class does its real job for a day, and holds up or doesn't (`src/exchange/floor/Scene<set>.java`).
A station has a week. Monday is calm and Friday is brutal. A day is a success when its profit is above zero, and that opens the next day.
Profit is only counted inside, to decide that. The player never sees dollars made or lost: they found the money pointless. Use `Shift.score` or
`Shift.tally` for the big number the player's code controls, and `Shift.limit` for a line that never moves.

## Rules for a scene
- Good code should make about $250 on Monday, rising to about $1,250 on Friday (bigger clients), so stations are comparable. Losses may be much larger.
- Money comes only from what the player's code did or how long it really took. Never from luck: the same class gets the same result.
- Correct but simple code should beat Monday, and usually lose somewhere around Tuesday to Thursday. A well-written class (the one in
  `levels/solutions/`) beats Friday with at least 3 times to spare in speed, or a clear margin in money.
- Trouble must be unmistakable. A pile-up fills the screen; the big number turns red. The first demo was too gentle and the player saw nothing.
- It must feel like finance: clients, prices, and shares, but no earnings. Plain words, no jargon without an explanation. Sentence case. No em dashes.
- State facts, never a guess at the bug, and never how to fix it.
- Player code can return null, junk, or throw. The scene must survive the first two. `Shift.create` handles the last.
- Under 5 seconds for good code. Total stays under 4,000 queue items so the page is smooth.
- `Shift` documents what the page can show: a graph, queues that pile up, a client, small tables, money by reason, and end numbers.
- `Scene3` is the model.
- Traffic grows by changing how much slower than real life the screen runs (`SLOWER` in Scene3), not the number of things drawn.
- `java -cp <classes>:<tests> FloorTest 3` plays all five days with the official solution and everything in `levels/wrong/floor-3/`.

## How it fits together
- `Shift.time` corrects for the laptop's speed at that moment, so results hold in Low Power Mode and with 8 busy programs. Check that again after changing a scene.
- The server compiles every passed level in `levels()` together (`Workspace.join`). A demo ("Watch the game's version") uses `levels/solutions/` and is never saved.
- `Shift.calm` is for piles that are only work still to do, so they aren't drawn as trouble.
- Scene 5's money is the average of 300 days while the graph shows one, so luck can't pay. Scene 7 records which thread did what, then works out the queues with a fixed time per order.
- Official `OrderTracker` has about 3 times to spare on Friday, the least of any station.

## The lower half
The player found that a pile of squares in front of a box says little and looks the same everywhere. So a station draws the thing its class
works on: `Shift.view(kind, facts)` in the scene, and a function of the same name in `web/views.js`. All eight have one (2026-12-27): `book` (1), `tiles` (2),
`ladders` (3), `split` (4), `volume` (5), `rules` (6), `workers` (7), `system` (8). Without a view the page falls back to `Shift.queue`, and
1, 2, 3, 6 and 8 still record their queue because the view reads its times. A view's `orders` also drive the ‹ › buttons (`step` in
`web/floor.js`). `system` shows only what can be seen from outside the player's class. Check every view at 1024x680 too. A view must show what the code did, not only how much is waiting.
Demos come in two: `struggle()` names a folder in `levels/wrong/floor-<set>` for "Watch it go wrong".
