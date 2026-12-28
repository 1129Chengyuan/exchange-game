# Exchange

A game that teaches Java by having you build a stock trading system. You write the code, a market runs it, and you watch what your code really does.

It's made for people who already know another language, such as Python, and want to get fluent in Java. It runs in your browser, entirely on your own computer.

![The code screen: a brief on the left and the editor on the right](docs/images/code.png)

## How it works

### 1. Read the problem and write the class
Each level is one real problem, such as "Orders arrive, and nobody trades." The brief says exactly what your code must do, with rules, an example, and what you can rely on. You get the method signatures. The rest is up to you, and later levels leave the whole design to you.

The editor checks your code with the real Java compiler as you type. It completes names, shows documentation, renames, finds usages, and can step through your code line by line.

### 2. Watch the market run it
Press Compile and test to check each method on its own with small test cases, and see what each call returned and should have returned.

Press Run and a trading day plays, using your class. You see every order in the log, what's inside your fields at that moment, anything you print, and a graph of the prices. You can pause, go back, and step into any order.

The game shows facts about what your code did. It doesn't guess what your bug is.

![The market screen: the log, the contents of the player's lists, the console, and a price graph](docs/images/market.png)

### 3. Build the firm
The map shows how a client's order moves through a trading firm. Each station is a set of levels, and passing them builds the station. The classes you write early are used again later: in the last set, they become one system.

![The map: stations joined by arrows, from clients on the left to the exchange on the right](docs/images/map.png)

### 4. Open for business
Once a station is built, it can open. Your own class then does its real job for a day, really timed, and either holds up or doesn't. Monday is calm and Friday is brutal. Simple code usually gets through Monday, then falls behind somewhere in the middle of the week. That's when you go back and improve it.

Passing a level never depends on how a day goes.

![A trading day: how long traders wait for an answer, and the orders waiting at each price](docs/images/floor.png)

## What you build

| Station | Your code | Java you practice |
|---|---|---|
| 1. Your exchange | Matches buyers and sellers, then does it fast | lists, `PriorityQueue`, `TreeMap`, `Comparator` |
| 2. Order tracker | Knows what happened to every order, even when messages repeat or arrive late | maps, enums, sealed types |
| 3. Prices | Rebuilds a live order book from updates, and notices gaps | sorted maps, sliding windows |
| 4. Router | Splits an order over several exchanges, some of them unreliable | choosing data structures, nested classes |
| 5. Strategy | Decides how much to trade each minute | interfaces, constructors, overloading |
| 6. Risk check | Stops dangerous orders, and recovers after a crash | exceptions, files |
| 7. Workers | Handles many stocks at once | threads, locks, queues |
| 8. The whole firm | Joins everything, then survives a bad day | design |

That's 25 levels. There's also:
- **The volatility desk**, a separate expansion with 16 levels about trading options. The game does the math, and you build the system.
- **Client jobs**, 12 optional problems that practice one data structure each.
- **A daily market**, with a new day for your finished system to survive.

## When you're stuck
- **Hints** give away a little more each time.
- **Python to Java** shows the lines you'd write in Python next to their Java versions.
- **Extra goals** reopen a level you've passed: no loops, no `null`, no garbage, and many more. Each one teaches a piece of Java and links to the page of the Java book that explains it.
- **The Java book** explains the collections and the language: how each one works, how fast it is, and what each method returns. You can search it in Python words.
- **Ask** is a chat with a small AI model that runs on your computer. It explains, but doesn't write the level for you. It's optional, and it can be wrong.

![The Java book, open at the page about what methods return](docs/images/book.png)

## Play
You need a Mac with **Java 21**. The game has only been tested there, and uses nothing else.

```
git clone https://github.com/1129Chengyuan/exchange-game.git
cd exchange-game
./play
```

It opens at http://127.0.0.1:4750. You can also double-click `Exchange.app`, as long as it stays in this folder.

Your code is saved in `my-code/` and your progress in `save/`. Git ignores both.

<details>
<summary>Turning on the Ask tab</summary>

The tab stays hidden until this is set up. It needs a Mac with Apple silicon and about 6 GB of memory to spare.

```
python3 -m venv assistant/engine
assistant/engine/bin/pip install -r assistant/packages.txt
```

Then download the model `lmstudio-community/Qwen3.5-9B-MLX-4bit`, for example with LM Studio, and put its folder in `assistant/model.txt`. The model runs with its network access blocked.
</details>

## What's in this repo

| Folder | What it holds |
|---|---|
| `src/desk` | The types you use in your code, such as `Order` and `Trade` |
| `src/exchange` | The game: levels, trading days, the code runner, editor help, and the local server |
| `web` | The screens, in plain JavaScript without a framework |
| `levels` | An official solution for every level, and typical mistakes that must fail. **Spoilers!** |
| `assistant` | The program that runs the Ask model |
| `tests`, `scripts` | The checks. `scripts/test.sh` runs them all, and `scripts/test.sh 3-` only set 3 |
| `docs` | Notes on how levels, trading days, and the expansion are designed |

Your code runs in a separate Java process with a time limit, so an endless loop can't freeze the game.
