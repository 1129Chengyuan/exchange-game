"use strict";
/** The one path through the game: what each level is for, which day shows what's still missing, and what the notes on each screen say. */
const Path = {
  /** A level's goal in a few words, and what that means. Shown on the map, above the brief, and on every "Next" button. */
  goal: {
    "1-1": ["Make it trade", "Pair every buyer with the right seller."],
    "1-2": ["Fill orders in parts", "One order can trade with several others, and anyone can cancel."],
    "1-3": ["Make it fast", "One call takes under 10 µs, even with 32,000 orders waiting."],
    "2-1": ["Keep count", "Know what happened to every order, and what you own."],
    "2-2": ["Trust no message", "The right count, even when reports come twice, late, or never."],
    "3-1": ["See live prices", "Your copy of the market stays right, update after update."],
    "3-2": ["Read the tape", "Volume and average price of the last minute, in under 3 µs."],
    "4-1": ["Find the best price", "Split each order so that every share gets the best price after fees."],
    "4-2": ["Learn who to believe", "Some exchanges show shares that aren't there."],
    "4-3": ["Survive an outage", "Finish the order without buying any share twice."],
    "5-1": ["Buy in equal pieces", "One piece each minute, so you don't push the price up."],
    "5-2": ["Follow the crowd", "Buy more when the market is busy, and less when it's quiet."],
    "5-3": ["Beat the rival desk", "Buy for less than Steady and Follow do."],
    "6-1": ["Stop bad orders", "Block the dangerous ones, in under 4 µs a check."],
    "6-2": ["Lose nothing in a crash", "Write everything down, then carry on from the file."],
    "7-1": ["Never keep the market waiting", "One thread listens while another does the slow work."],
    "7-2": ["Share without losing count", "Four threads, one set of positions, no missing shares."],
    "7-3": ["Go faster, in the right order", "Several workers at once, but each stock in sequence."],
    "8-1": ["Connect the parts", "Buy 20,000 shares with everything you've built."],
    "8-2": ["Get through the bad day", "The same job, while updates vanish and an exchange goes down."],
    "8-3": ["Survive your own crash", "Your program dies three times, and the order still gets done."],
    "v1-1": ["Find any option"], "v1-2": ["Know what we own"], "v1-3": ["Settle expiry day"], "v2-1": ["Price a package"], "v2-2": ["Trade it leg by leg"], "v2-3": ["Fix a missing leg"], "v3-1": ["Know the risk now"], "v3-2": ["Stay neutral"], "v3-3": ["Ask what if"], "v4-1": ["Follow the volatility"], "v4-2": ["Reach the vega target"], "v4-3": ["Explain the profit"], "v5-1": ["Run the whole desk"], "v5-2": ["Get through the spike"], "v5-3": ["Survive your own crash"],
  },
  /**
   * A level that starts with trouble: a day that goes wrong with the code from the level before (measured with the official solutions),
   * and that this level fixes. It's told before it's shown: what the player has, what happens today, and what their job is.
   */
  scene: {
    "1-3": {set: "1", day: 3, name: "The cancel storm", have: "Your exchange matches orders correctly, and traders have started to use it. 6,000 of their orders are waiting in it.", today: "ACME's boss quits. Everyone who wanted to buy now wants out, and they all cancel at once. Your class has to answer each of them, one after the other. Whoever waits longer than 222 millionths of a second goes to another exchange.", job: "Watch what the storm does to the code you have now. Then make it fast enough that nobody leaves.", watch: "Watch the storm hit your exchange", bad: "Right answers, but too slow", then: "The answers were right. They just took too long, so the line grew and traders left. In this level you change how your class stores its orders, so that it finds any order quickly."},
    "2-2": {set: "2", day: 3, name: "The echo", have: "Your tracker keeps count of your orders, as long as every report arrives once and in order.", today: "A program buys 100,000 shares for a client. It asks your tracker how many are still missing, and buys those. But the network is bad: one fill in five is reported twice.", job: "Watch what the repeated reports do to your count. Then make it right, whatever arrives.", watch: "Watch your tracker on a bad network", bad: "Repeated reports broke your count", then: "Your tracker counted shares that were never bought, so the program stopped too early. In this level you make it notice reports it has seen before, and cope with late and lost ones."},
    "4-2": {set: "4", day: 3, name: "Shares that aren't there", have: "Your router splits an order so that every share goes to the best price it can see.", today: "One exchange, Harbor, shows good prices for shares that are gone by the time you ask. The client still wants every share.", job: "Watch your router deal with Harbor. Then teach it to learn from what it really got.", watch: "Watch your router trust Harbor", bad: "It kept believing Harbor", then: "Order after order went to shares that weren't there, and by then the price had moved. In this level your router is told what it really got, and uses that to decide who to believe."},
    "4-3": {set: "4", day: 4, name: "The outage", have: "Your router has learned which exchanges to believe.", today: "Union stops answering while it still has some of your orders. Did those shares trade or not? Nobody knows yet, and the rest of the order still has to get done.", job: "Watch what happens to the shares at Union. Then make your router finish the order without them.", watch: "Watch Union go down", bad: "Shares got stuck at Union", then: "The shares sent to Union never came back in time, and nothing replaced them. In this level your router hears about outages, and sends what's safe to send somewhere else."},
    "5-2": {set: "5", day: 3, name: "Quiet and busy hours", have: "Your strategy buys an equal piece every minute.", today: "The client wants a big order done by the end of the day. Sometimes the market is busy, and sometimes hardly anyone trades. In a quiet minute, the same piece pushes the price up much more.", job: "Watch what equal pieces cost on a day like this. Then buy along with the crowd.", watch: "Watch your equal pieces", bad: "Equal pieces cost too much", then: "On average you paid more than the client agreed to. In this level you buy more when the market is busy, and less when it's quiet."},
    "5-3": {set: "5", day: 5, name: "The wild day", have: "Your strategy follows the crowd, so it hardly stands out anymore.", today: "The price swings wildly, and this client pays far less extra than the others did. Following the crowd means buying at good prices and bad ones alike.", job: "Watch how close it gets. Then design a strategy of your own that looks at the price too.", watch: "Watch it follow the crowd", bad: "Following the crowd wasn't enough", then: "It bought at the right times of day, but paid whatever the price was. In this level you decide when a price is worth taking."},
    "8-2": {set: "8", day: 3, name: "When the market breaks", have: "Your whole system works together, as long as nothing goes wrong.", today: "Price updates get lost on the way, messages arrive twice, and an exchange closes for a while. The client still wants 20,000 shares.", job: "Watch your system on a day like this. Then teach it to notice what's wrong and work around it.", watch: "Watch your system get through it", bad: "Lost updates threw it off", then: "In this level your system hears about missed updates and closed exchanges, and has to work around them."},
    "8-3": {set: "8", day: 4, name: "Your own crash", have: "Your system gets through a broken market.", today: "This time your own program dies, three times. Each time a new copy starts, and it knows nothing about what the old one did.", job: "Watch what a fresh start does to a half-finished order. Then make your system remember.", watch: "Watch your program die", bad: "It woke up and forgot everything", then: "Each new copy began the order again from zero, so it bought shares nobody ordered. In this last level your system reads its journal and carries on."},
  },
  /** After a station's last level: one day that shows the finished class at work. */
  finale: {
    "1-3": {set: "1", day: 3, name: "The cancel storm", say: "The same storm as before, with the same traders. This time they meet your fast exchange.", button: "Run the storm again"},
    "2-2": {set: "2", day: 3, name: "The echo", say: "The same bad network as before. This time your tracker knows what it has already seen.", button: "Run the same day again"},
    "3-1": {set: "3", day: 3, name: "The headline", say: "A client buys on the prices your class shows, while big news breaks and prices jump. If your copy falls behind, their orders go out on old prices.", button: "See your prices at work"},
    "4-3": {set: "4", day: 4, name: "The outage", say: "Union goes down again, just like before. This time your router knows what to do.", button: "Run the outage again"},
    "5-3": {set: "5", day: 5, name: "The wild day", say: "The same wild prices and the same client. This time with your own strategy.", button: "Run the wild day again"},
    "6-2": {set: "6", day: 3, name: "The runaway", say: "One of your trading programs goes wrong and fires orders nonstop. Your gate has to stop them. In the middle of it your order program crashes, and has to work out from the journal where it was.", button: "See your risk check at work"},
    "7-3": {set: "7", day: 4, name: "Three headlines", say: "News hits three stocks almost at once, and everyone wants to buy. Your workers share the orders, before the prices run away.", button: "See your workers at work"},
    "8-3": {set: "8", day: 5, name: "Everything at once", say: "Lost updates, a closed exchange, big news, and crashes, all on one day. Everything you've built has to work together.", button: "Run the hardest day"},
  },
  /** After passing a level: what the player has now, and why the next level exists. */
  story: {
    "1-1": ["Your exchange pairs each buyer with the best seller.", "So far everyone wants the same number of shares. Real orders come in all sizes, and people change their minds."],
    "1-2": ["Your exchange handles orders of any size, and people can cancel.", "It works for a few traders. The next level asks what happens when thousands of them want something in the same moment."],
    "1-3": ["Your exchange is a real order book: right, and fast.", "Now you switch sides. You're the one who sends orders to exchanges, and you need to know what became of them."],
    "2-1": ["You know the state of every order you sent, and what you own.", "That's only true while every report arrives once and in order. Networks don't promise that."],
    "2-2": ["Your count is right, even on a bad network.", "You can keep track of orders, but you can't see the market yet. Next you build a live picture of its prices."],
    "3-1": ["You have live prices, and you know when they can't be trusted.", "A price alone doesn't say if it's a good one. For that you need to know what others just paid."],
    "3-2": ["You know how busy the market is, and what others pay.", "The same stock is for sale on several exchanges. Next you decide where to buy each share."],
    "4-1": ["Your router finds the best price after fees.", "It believes every price it sees. Some exchanges show shares that aren't there."],
    "4-2": ["Your router knows which exchanges to believe.", "Next, an exchange stops answering while it has your order."],
    "4-3": ["Your router finishes the job, even when an exchange goes down.", "You know where to buy. Next you decide when: a big order pushes the price up against itself."],
    "5-1": ["You can buy a big order piece by piece.", "Equal pieces ignore everyone else. In a quiet minute, even a small one stands out."],
    "5-2": ["Your orders hide in the crowd.", "Neither strategy looks at the price. The next one is your own design."],
    "5-3": ["You designed a strategy that beats a rival desk.", "Your firm now trades by itself. That's dangerous: one bad order can ruin it."],
    "6-1": ["Your gate stops every order that breaks one of your limits.", "One thing can still go wrong. If your program crashes, it forgets every order it sent."],
    "6-2": ["Your program can die and carry on where it was.", "Everything is safe now, but it does one thing at a time. While it works on one order, forty more arrive."],
    "7-1": ["One thread listens while another does the slow work.", "As soon as several threads touch the same numbers, those numbers can go wrong."],
    "7-2": ["Several threads can share your positions safely.", "Now put more workers on the orders, without mixing up their sequence."],
    "7-3": ["Your workers share the orders, and each stock stays in sequence.", "Every part of your firm exists. Nothing connects them yet."],
    "8-1": ["Everything you built works as one system.", "Today nothing went wrong. The next day is different."],
    "8-2": ["Your system gets through a broken market.", "One danger is left: your own program."],
    "8-3": ["You built an execution system. All of it is your code.", ""],
  },
  /** On the map, when a station is next. */
  arrive: {
    1: "you're building a trading firm, one station at a time. this is the first", 2: "now you switch sides: you send orders, and have to know what became of them", 3: "you can't trade blind. this one shows you live prices", 4: "the same stock sells in many places. this one picks where to buy",
    5: "big orders push the price up. this one decides when to buy, and how much", 6: "one bad order can ruin a firm. this one stops it before it leaves", 7: "one thread isn't enough anymore. this one shares the work", 8: "the last one. it joins everything you've built",
  },
  /** On a station's first day. at is a line on the graph by its label, or a selector. */
  floor: {
    1: [["wait", "this is how long each trader waits for your code to answer", .3, .3, .2], ["they give up", "if they wait longer than this, they leave", .36, .13, -.25], ["#fleft", "your goal: keep this at 0", .77, .64, -.25], ["#ppipe", "everyone waiting to buy or sell. bad news is coming, and they'll all cancel at once", .54, .32, .3]],
    2: [["you own", "how many shares you really own", .36, .14, -.2], ["your tracker says", "how many your class thinks you own. the two should stay together", .36, .36, .2], ["#fleft", "your goal: end the day at 0", .77, .64, -.25], ["#ppipe", "each box is an order filling up. the orange line is what your class counted", .54, .32, .3]],
    3: [["real price", "the real price, right now", .36, .14, -.2], ["you see", "the price your class shows. it has to keep up", .36, .36, .2], ["#fleft", "your goal: keep this low", .77, .64, -.25], ["#ppipe", "the real market next to your copy of it", .54, .32, .3]],
    4: [["you paid", "what your router paid", .36, .15, -.2], ["best price there was", "the best price anyone could get", .3, .4, .2], ["#fleft", "your goal: keep this low", .77, .64, -.25], ["#ppipe", "where your router sent the order, and which shares were really there", .54, .32, .3]],
    5: [["you pay", "the price you pay. buying a lot at once pushes it up", .22, .38, .2], ["agreed price", "what the client pays. on average, stay below this", .38, .13, -.15], ["#fleft", "your goal: finish below the agreed price", .77, .66, -.25], ["#ppipe", "how much everyone trades each minute, and your part of it", .5, .36, .15]],
    6: [["yours", "how much you own, with your gate in the way", .22, .34, .2], ["your limit", "never go above this line", .5, .13, -.25], ["#fleft", "your goal: keep this at 0", .77, .66, -.25], ["#ppipe", "every order your gate checks, and the rules it has to follow", .5, .34, .15]],
    7: [["ACME", "when news breaks, prices run away. an order that waits too long is late", .3, .2, .2], ["#fleft", "your goal: keep this low", .77, .66, -.25], ["#ppipe", "your workers, and which stock each one is busy with", .54, .32, .3]],
    8: [["best price for sale", "the best price on any exchange", .36, .14, -.2], ["#fleft", "your goal: get this to 0 before the day ends", .77, .7, -.25], ["#ppipe", "your whole system at work, on three exchanges", .54, .32, .3]],
  },
};
