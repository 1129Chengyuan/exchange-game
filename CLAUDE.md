# Exchange
A local browser game that makes the player fluent in Java by having them build a trading execution system. They are strong in Python and read Java, but write it slowly. `./play` or `Exchange.app` starts it at http://127.0.0.1:4750.

## Rules
- `my-code/` is the player's own work and `save/` is their progress. Never edit, reset, or test against either. Test with `-Dexchange.root=<temp folder>` and `-Dexchange.port=<other port>`; the folder needs `web`, `levels`, and `src/desk`.
- If the player asks for help with a level, give a nudge or a question. Don't write their code or quote `levels/solutions/` unless they ask for the answer.
- No greedy or dynamic programming levels, no web API, and no algorithm the trading system doesn't need.
- Method signatures are always given. Briefs are exact about what the code must do, and from set 3 on they leave the design to the player (see `docs/levels.md`).
- The Java book is `web/book.txt` (content) and `web/book.js` (search and pages). `tests/BookTest.java` compiles and runs every Java line in it. `ret:` lines say what a method returns, are shown on each topic and together on "What methods return", and the test checks them against Java itself. The per-level "Python to Java" tab stays: the player likes it because it also hints.
- The Ask tab: `web/ask.js` (rules, what the model gets, hiding code blocks over 8 lines), `src/exchange/server/Assistant.java` (starts, pauses, and unloads the process), `assistant/serve.py` (runs the model). It explains and never writes the player's solution. Never give it hints or solutions.
  - Model: Qwen3.5 9B in `~/.lmstudio/models`, path in `assistant/model.txt`. Qwen2.5 Coder 7B was tried and ignores the rules. Engine: `assistant/engine`, a Python environment made from `assistant/packages.txt`. Without it the tab hides itself.
  - `run` must wait for the model to be quiet before timing code. Without that, a gold medal on 1-3 turned silver.
  - It unloads when the player opens another level or closes the window, a minute after going to the map or menu, and after 10 idle minutes. Idle it uses memory and no processor time, so a quick look at the map keeps it: loading and reading again costs more battery.
  - It gets matching pages from the Java book (`Book.relevant`), because on its own it makes up Java rules. Before it answers, the real compiler checks code found in the question (`checked` in `web/ask.js`), because it once recommended a line that doesn't compile. The player wants answers that go through each problem with real numbers and short snippets, not terse ones. In Low Power Mode it reads about 76 tokens a second and writes about 5.
- The volatility desk is an expansion with 15 levels, `v1-1` to `v5-3`. Read `docs/volatility.md` first. Sets whose id starts with "v" have their own map, totals, and menu (`vol`, `here`, `campaign` in `web/game.js`), and the player's code is in `my-code/volatility`. The game does all option math (`levels/v1/Pricing`). It teaches no Java for its own sake. In v3, speed is measured by counting calls to `Model`, not by time. Only v1-1 is timed.
- Never put a level's answer in the player's files. A class that a level only uses, from a level the player hasn't passed, is lent: compiled straight from `levels/solutions/`, and shown only as a list of methods (`Workspace.lent`). Only a class the level asks them to change is lent as a file, and it's replaced by the real starter when they open an earlier level. `tests/LendTest.java` checks this in every order.
- The home of the main game is a map of the player's firm (`firm()` in `web/game.js`, `web/floor.js`). Each set is a station. Passing its first levels builds it, and it can then open for business: the player's own class runs a day, really timed, and makes or loses money. Each station has a week, Monday to Friday, each day harder. Read `docs/floor.md` before touching `src/exchange/floor`. Results are in `save/floor.tsv`. Position on the map is the path an order takes, and numbers are the build order. The player found that unclear, so the map says it, with arrows and labels on the lines (`AT`, `LINES`, `NOTES` in `web/floor.js`).
- No pay for passing: it did nothing. Money exists only on the trading floor, where the code causes it. Passing a level never depends on it.
- File tabs show everything that fits in one row. Only what doesn't fit waits behind "+N more" (`tabs()` in `web/game.js`): references go first, then classes from other levels, and the open file always stays.
- Panels can be resized and moved (`web/panes.js`, layouts in `session.panes`). The error list belongs to the editor and moves with it. The Java book and Ask are only tabs, with no second button. Start opens the map with the level picked, and the map always has a way back to the open level.
- The main game has 21 levels, plus optional daily market and client jobs. No "from memory" levels: the player finds they test memorization. Don't add levels without a reason.

## Look
- One dark look for code and market. The LED wall and key bar never leave the screen; only the middle changes. Nothing bright: a white code screen hurt their eyes.
- Nothing appears before its moment in the playback, graphs included.
- Show facts about how any code behaves, never a guess at the bug. No decoration that carries no information, and no panels the level doesn't need.
- No generic boxed buttons. The bottom bar is one strip of words and icons (`web/icons.js`, `ICONS` in `web/game.js`), choices in dialogs and beside the map are full-width rows, the main menu is large text, and settings use switches. Ask looks like an AI chat in a code editor.
- Colors and fonts are variables at the top of `web/style.css`.

## Where things are
- `src/desk`: types the player imports. `src/exchange/core`: level contract, recorder (`Day`), sandboxed runner. `src/exchange/levels`: one package per set; read `docs/levels.md` before touching them. `src/exchange/ide`: compiler-backed editor help and the step-through. `src/exchange/server`: local site, autosave, history.
- `web/game.js` screens and saving, `web/market.js` playback, `web/ide.js` editor, `web/led.js` LED wall.
- `scripts/test.sh` checks every level (`scripts/test.sh 3-` for one set). Solutions must pass, starters and everything in `levels/wrong/` must fail.
- Speed goals must hold on a busy laptop. Compare against something load can't stretch (7-3 uses the total work time), and check with several copies of `scripts/test.sh 7-` running at once.
- `docs/` has the notes, `levels/` the solutions and typical mistakes, `scripts/` the build and the checks. The repo is public. `my-code/`, `save/`, and `mockups/` stay on this Mac.
- `mockups/` is design history and isn't used by the game. `mockups/firm/news.html` is the headline scene the player liked, and the trading floor grew from it. In the first try they couldn't see any pile-up or any finance, so trouble must be unmistakable and about money.

## What was built, and why
In order. The rules above are what holds today; this is how they came about.

### Finding the game
- Two earlier games were dropped. The bot arena (`~/code-a-bot-arena`) wasn't interesting enough at its core: steering and math didn't feel like building Java skill. Swarm (`~/swarm-demo`) looked good but the player couldn't see how they'd learn from it. Leave both folders alone.
- The stock exchange won because every piece of code exists for a reason the player can see. The goal they set: build an execution system, first with syntax practice, then thinking in Java, then real-world work.
- A local website instead of an app, because it only has to run on this Mac and shouldn't look worse for it.
- Three looks were mocked up. The Bloomberg-style terminal was picked, because taking orders from a queue fits it. Market depth and report cards were cut as noise.
- The market screen got a full log, a console, the real contents of the player's fields, and lines that draw as the day plays. Before that, the player couldn't tell what was happening or why code was slow. It shows facts, because no game can recognize every possible mistake.

### Levels
- Greedy and DP were left out, since they'd be forced into this subject. Signatures stay in every set, because without them it's unclear what will compile.
- Provided types are read-only reference tabs in the editor, in another color, instead of text in the brief. The color and formatting then match the code.
- Briefs were rewritten in LeetCode style after the player got stuck on level 1 from not knowing what to do, and only understood `submit` from the solution. The steps between levels were made smaller for the same reason.
- "From memory" levels and levels that didn't earn their place were removed. Long levels were split, which gave today's 21.
- The brief of 1-2 said "Change `submit`", but the work is in the helpers `buy` and `sell`. It now says what must change in the behavior and where. No other brief had this problem. Briefs are compiled in, so a change shows only after the game restarts.

### Help while playing
- The Java book is a dictionary of structures, their cost, and their methods, open in every level. The player wanted to look things up from the Python they know. Return types were added when they couldn't tell what `remove` gives back while writing `cancel`. They wanted this in the book only, not in the Python to Java tab.
- The Ask tab runs offline, because the player is used to working with AI but wants answers, not finished code. It unloads itself to save memory and battery.

### Volatility desk and trading floor
- The volatility desk is a separate expansion about an execution system for a fund that trades options, with little math, as the player asked.
- The firm map and trading days came from wanting better game mechanics. A first rough version showed no pile-up and no finance, so days are now about money, and trouble is impossible to miss.
- Each station has its own picture of what its class works on (`web/views.js`). Before, every day ended as data flowing into a little box, which said little and looked the same everywhere. "Watch it go wrong" and "Watch it go well" show what a class is worth before it's written.
- "Break it" (finding inputs that break code) was considered and not wanted for now.

### The screen
- Panels can be moved and resized because the player asked to arrange their own windows. Elements stay in place in the page and only their positions change, so nothing reloads.
- "+N more" used to show even with room to spare. It's now only for tabs that don't fit.
- The second buttons for the Java book and Ask were removed: one place for each feature is enough. The "Your firm" button was removed too, because it led somewhere confusing with no way back. Start opens the map instead.
- The controls were redrawn because generic buttons didn't look like a finished game. Ask was rebuilt as a chat like Codex or Copilot, in the game's colors.
- The map has arrows, line labels, "build next", and a short explanation, because its layout made no sense without them. The whole firm (8) isn't connected to Prices anymore, since it uses every station.

- Scrolling: the editor keeps every line ready (`viewportMargin: Infinity`), because drawing lines in chunks left blank space when scrolling fast. The log and console follow the playback only until the player scrolls away. Animation loops stop when their screen isn't showing.

### Better answers from Ask
- It told the player that a comparator returns true or false, and suggested a line that doesn't compile. Causes: nothing had checked the code, and its rules allowed only 70 words and no corrected code.
- So the rules were loosened, the compiler checks code in the question first, and the model gets the level's examples and the last four questions instead of two. Answers can be 750 tokens. The Java book got warnings about comparators and about `Collections.min` on an empty list.
- A larger model was ruled out: with 16 GB of memory, a clearly better one leaves too little for the rest. An online model was ruled out by default, since it needs the internet and sends the player's code away. A "Think it through" button was offered but not built.
- The new rules haven't been tested with the real model. The player chose to install them without waiting.

### Working on it
- The player often plays while changes are made. `web/` is served straight from disk, so build and test in a copy, and ask before installing. Page changes need only a reload. Never rebuild `build/classes` while the game runs.
- Compare checksums of `my-code/` and `save/` before and after installing.
- Never load a second copy of the Ask model while the game's own is loaded. Two don't fit in memory comfortably.
- The repo was reorganized into `docs/`, `levels/`, and `scripts/`, and the player's code and the mockups were taken out of it, so a new player who clones it starts fresh.
- Run the timing checks alone before believing a failure. Sets 6 and v1 and station 6 failed with seven runs going at once, and passed alone.
