"use strict";
/** Pictures for the lower half of a station's day. Each shows the thing that station works on, from facts the scene recorded (Shift.view). */
const Views = (() => {
  let book = null; const num = n => Math.round(n).toLocaleString("en-US"), price = c => (c / 100).toFixed(2);
  const say = (x, text, X, Y, {size = 15, tone = x.C.plain, bold = 500, font = x.UI, align = "left"} = {}) => { x.g.font = `${bold} ${size}px ${font}`; x.g.fillStyle = tone; x.g.textAlign = align; x.g.fillText(text, X, Y); return x.g.measureText(text).width; };

  // ---------------------------------------------------------------- the order book
  /** The book as traders left it, and as the class has it so far. They're the same list of changes, applied at two different times. */
  function orderBook(x) {
    const {g, w, h, t, R, V, C, color} = x, q = R.queues[0], load = () => { const m = new Map(); for (let i = 0; i < V.levels.length; i += 2) m.set(V.levels[i], V.levels[i + 1]); return m; };
    if (!book || book.t > t) book = {now: load(), yours: load(), a: 0, b: 0, mid: 2500, top: 1};
    const run = (m, times, k) => { while (k < times.length && times[k] <= t) { const c = V.changes[k++]; for (let i = 0; i < c.length; i += 2) c[i + 1] ? m.set(c[i], c[i + 1]) : m.delete(c[i]); } return k; };
    book.a = run(book.now, q.in, book.a); book.b = run(book.yours, q.out, book.b); book.t = t;
    let bid = 0, ask = 1e9, yb = 0, ya = 1e9; for (const p of book.now.keys()) p < 0 ? bid = Math.max(bid, -p) : ask = Math.min(ask, p); for (const p of book.yours.keys()) p < 0 ? yb = Math.max(yb, -p) : ya = Math.min(ya, p);
    const goal = bid && ask < 1e9 ? (bid + ask) / 2 : book.mid, late = book.a - book.b, tape = 268, L = 20, W = w - tape - 44, half = 44, base = h - 34, high = h - 104; book.mid += (goal - book.mid) * .08;
    const X = p => L + (p - book.mid + half) / (2 * half) * W, bw = W / (2 * half), from = Math.ceil(book.mid - half), to = Math.floor(book.mid + half); let top = 1, stale = 0;
    for (let p = from; p <= to; p++) for (const s of [-1, 1]) top = Math.max(top, book.now.get(p * s) || 0, book.yours.get(p * s) || 0); book.top += (top - book.top) * .1;
    for (const [p, n] of book.yours) stale += Math.max(0, n - (book.now.get(p) || 0));
    g.save(); g.beginPath(); g.rect(L, 0, W, h); g.clip();
    for (let p = from; p <= to; p++) for (const s of [-1, 1]) {
      const real = book.now.get(p * s) || 0, mine = book.yours.get(p * s) || 0, H = n => n / book.top * high, tone = color(s < 0 ? "buy" : "sell"), y = base - H(Math.min(real, mine)); if (!real && !mine) continue;
      g.globalAlpha = .75; g.fillStyle = tone; g.fillRect(X(p) - bw * .4, y, bw * .8, base - y);
      if (mine > real) { g.globalAlpha = 1; g.fillStyle = color("bad"); g.fillRect(X(p) - bw * .4, base - H(mine), bw * .8, H(mine) - H(real)); }
      else if (real > mine) { g.globalAlpha = .7; g.strokeStyle = tone; g.lineWidth = 1.5; g.strokeRect(X(p) - bw * .4 + .75, base - H(real) + .75, bw * .8 - 1.5, H(real) - H(mine)); }
    } g.globalAlpha = 1; g.restore();
    g.fillStyle = C.line; g.fillRect(L, base, W, 1); for (let p = Math.ceil(from / 10) * 10; p <= to; p += 10) say(x, price(p), X(p), base + 16, {size: 14, tone: C.dim, bold: 400, align: "center"});
    say(x, "Orders waiting in your exchange, by price", 20, 24, {size: 16}); let k = 20; for (const [name, tone, open] of [["buyers", "buy"], ["sellers", "sell"], ["already cancelled or traded, but your class still has them", "bad"]]) { g.fillStyle = color(tone); g.fillRect(k, 43, 10, 10); k += 16 + say(x, name, k + 16, 49, {size: 14, tone: C.dim, bold: 400}) + 18; }
    if (stale > 40000) { const sw = say(x, "shares", L + W, 27, {size: 14, tone: color("bad"), bold: 400, align: "right"}); say(x, num(stale), L + W - sw - 6, 25, {size: 32, tone: color("bad"), bold: 700, font: x.NUM, align: "right"}); }
    // What the class did last, newest first.
    const tx = w - tape, gone = V.what, word = {c: "Cancel", w: "Wait", t: "Trade"}; g.fillStyle = "#121110"; g.fillRect(tx - 12, 0, 3, h); say(x, "Your class just handled", tx + 6, 24, {size: 16}); const rows = Math.min(9, Math.floor((h - 96) / 25)), slow = Math.max(1, Math.floor(book.b / rows)); if (!book.list || t - book.listed > .25 || !x.on || t < book.listed) { book.listed = t; book.list = book.b; }
    for (let i = 0; i < rows && book.list - 1 - i >= 0; i++) { const n = book.list - 1 - i, [kind, side, p, shares] = gone[n], y = 54 + i * 25; say(x, word[kind], tx + 6, y, {tone: kind === "c" ? color("bad") : kind === "t" ? C.deal : C.dim, bold: 400}); say(x, side === "b" ? "buy" : "sell", tx + 64, y, {tone: color(side === "b" ? "buy" : "sell"), bold: 400}); say(x, num(shares), tx + 156, y, {tone: C.dim, bold: 400, align: "right"}); say(x, price(p), tx + 212, y, {bold: 400, align: "right"}); }
    g.fillStyle = C.line; g.fillRect(tx + 6, h - 46, tape - 26, 1); say(x, num(late), tx + 6, h - 23, {size: 28, bold: 700, font: x.NUM, tone: late > 14 ? color("bad") : C.dim}); const lw = g.measureText(num(late)).width; say(x, late > 14 ? "still waiting to be handled" : "waiting", tx + 14 + lw, h - 23, {size: 14, tone: late > 14 ? color("bad") : C.dim, bold: 400});
  }

  // ---------------------------------------------------------------- one client order, split between exchanges
  function split(x) {
    const {g, w, h, t, V, C, color} = x; let k = -1; while (V.orders[k + 1]?.t <= t) k++; say(x, "What's for sale, cheapest on the left, and what you took", 20, 24, {size: 16}); if (k < 0) return;
    const o = V.orders[k], f = x.on ? Math.min(1, (t - o.t) / .35) : 1, all = o.places.flatMap(p => p.blocks), lo = Math.min(...all.map(b => b[0])) - .6, hi = lo + 9.5, L = 128, right = 218, W = w - L - right, X = c => L + (c - lo) / (hi - lo) * W, top = 62, rowH = (h - top - 30) / o.places.length, most = Math.max(...all.map(b => b[1])), bw = W / (hi - lo) * .82;
    let kx = 20; for (const [name, tone, how] of [["you took", C.hot, 1], ["there, not taken", C.faint, 1], ["shown, but gone", C.faint, 0]]) { g.lineWidth = 1.5; if (how) { g.fillStyle = tone; g.fillRect(kx, 43, 10, 10); } else { g.strokeStyle = tone; g.setLineDash([3, 2]); g.strokeRect(kx + .75, 43.75, 9, 9); g.setLineDash([]); } kx += 16 + say(x, name, kx + 16, 49, {size: 14, tone: C.dim, bold: 400}) + 18; }
    o.places.forEach((p, v) => {
      const y0 = top + v * rowH, base = y0 + rowH - 10, H = n => n / most * (rowH - 16); if (p.down) { g.globalAlpha = .13; g.fillStyle = color("bad"); g.fillRect(0, y0, w, rowH - 3); g.globalAlpha = 1; }
      say(x, V.names[v], 20, y0 + rowH / 2 - (p.down ? 9 : 0), {size: 17}); if (p.down) say(x, "not answering", 20, y0 + rowH / 2 + 11, {size: 14, tone: color("bad"), bold: 400});
      for (const [c, shown, real, got] of p.blocks) { if (c > hi) continue; const a = X(c) - bw / 2, take = got * f; g.globalAlpha = p.down ? .4 : 1; if (shown > real) { g.strokeStyle = C.faint; g.lineWidth = 1.5; g.setLineDash([3, 3]); g.strokeRect(a, base - H(shown), bw, H(shown - real)); g.setLineDash([]); } g.fillStyle = "#5b5245"; g.fillRect(a, base - H(real), bw, H(real)); g.globalAlpha = 1; g.fillStyle = C.hot; g.fillRect(a, base - H(take), bw, H(take)); }
      g.fillStyle = C.line; g.fillRect(L, base, W, 1); const took = p.blocks.reduce((n, b) => n + b[3], 0), miss = p.sent - took, tx = w - right + 18;
      if (p.sent) { say(x, `sent ${num(p.sent)}`, tx, y0 + rowH / 2 - 9, {bold: 400}); say(x, miss > 0 ? p.stuck ? `${num(p.stuck)} stuck here` : `${num(miss)} weren't there` : `got ${num(took)}`, tx, y0 + rowH / 2 + 11, {tone: miss > 0 ? color("bad") : color("buy"), bold: 400}); } else say(x, "sent nothing", tx, y0 + rowH / 2, {tone: C.faint, bold: 400});
    });
    const lx = X(o.line) + bw / 2 + 2; g.strokeStyle = C.fact; g.lineWidth = 2; g.beginPath(); g.moveTo(lx, top - 4); g.lineTo(lx, h - 28); g.stroke(); say(x, "the best split stops here", lx + 7, 49, {size: 14, tone: C.fact, bold: 400});
    for (let c = Math.ceil(lo / 2) * 2; c < hi; c += 2) say(x, price(c), X(c), h - 13, {size: 14, tone: C.dim, bold: 400, align: "center"}); say(x, "with fees", 20, h - 13, {size: 14, tone: C.dim, bold: 400});
    const bad = o.got < o.want || o.extra; say(x, `Order ${k + 1}: ${num(o.got)} of ${num(o.want)} bought${o.extra ? `, and ${num(o.extra)} too many` : ""}`, w - 20, 24, {size: 16, align: "right", tone: bad ? color("bad") : C.plain});
  }

  // ---------------------------------------------------------------- what each worker was doing
  function workers(x) {
    const {g, w, h, t, R, V, C, color} = x, tones = [C.plain, color("fact"), color("sell"), "#6d6353"], L = 176, right = 20, W = w - L - right, X = s => L + s / R.end * W, top = 62, rowH = (h - top - 6) / V.workers.length, most = Math.max(20, ...V.workers.flatMap(q => q.waits)), n = Math.floor(t / V.step);
    say(x, "How busy each worker is, and with what", 20, 24, {size: 16}); let k = 20; [...V.stocks.map((s, i) => [s, tones[i]]), ["orders waiting", color("bad")]].forEach(([s, c], i) => { g.fillStyle = c; i === 4 ? g.fillRect(k, 47, 12, 3) : g.fillRect(k, 43, 10, 10); k += 17 + say(x, s, k + 17, 49, {size: 14, tone: C.dim, bold: 400}) + 18; });
    V.workers.forEach((q, r) => {
      const y0 = top + r * rowH, base = y0 + rowH - 8, H = rowH - 18, i = Math.min(n, q.busy.length - 1), last = Math.max(0, i - 3), some = q.busy.slice(last, i + 1), part = [0, 1, 2, 3].map(s => some.reduce((a, b) => a + b[s], 0) / some.length), busy = Math.min(1, part.reduce((a, b) => a + b, 0)), wait = q.waits[i], ever = q.busy.slice(0, i + 1).some(b => b.some(v => v));
      if (wait > 14) { g.globalAlpha = .12; g.fillStyle = color("bad"); g.fillRect(0, y0, w, rowH - 3); g.globalAlpha = 1; } g.fillStyle = "#211e1b"; g.fillRect(L, base - H, W, H);
      g.save(); g.beginPath(); g.rect(L, y0, X(t) - L, rowH); g.clip(); for (let b = 0; b <= i; b++) { let y = base; q.busy[b].forEach((v, s) => { const d = v * H; g.fillStyle = tones[s]; g.globalAlpha = .8; g.fillRect(X(b * V.step), y - d, W / R.end * V.step - 1, d); y -= d; }); }
      g.globalAlpha = 1; g.beginPath(); if (q.waits.slice(0, i + 1).some(v => v)) for (let b = 0; b <= i; b++) g.lineTo(X((b + 1) * V.step), base - q.waits[b] / most * H); g.strokeStyle = color("bad"); g.lineWidth = 2.5; g.stroke(); for (const [s, who] of V.wrong) if (who === r && s <= t) { g.fillStyle = color("bad"); g.fillRect(X(s) - 1, base - H, 2, 8); } g.restore();
      say(x, "Worker " + (r + 1), 20, base - H / 2 - 10, {size: 16}); say(x, ever ? `${Math.round(busy * 100)}% busy` : "never used", 20, base - H / 2 + 11, {size: 14, tone: ever ? C.dim : C.faint, bold: 400}); if (wait > 0) say(x, num(wait), L - 14, base - H / 2 + 1, {size: 24, bold: 700, font: x.NUM, align: "right", tone: wait > 14 ? color("bad") : C.dim});
    });
  }
  /** Colored squares with names, in one row. */
  const legend = (x, items, X = 20) => { for (const [name, tone, line] of items) { x.g.fillStyle = tone; line ? x.g.fillRect(X, 47, 12, 3) : x.g.fillRect(X, 43, 10, 10); X += 17 + say(x, name, X + 17, 49, {size: 14, tone: x.C.dim, bold: 400}) + 18; } return X; };
  /** Place of the last time that is at or before t in a sorted list, or -1. */
  const last = (list, t, at = i => list[i], n = list.length) => { let a = 0, b = n; while (a < b) { const m = a + b >> 1; at(m) <= t ? a = m + 1 : b = m; } return a - 1; };
  /** Value of [time, value, time, value...] at t. */
  const held = (list, t) => { const i = last(list, t, k => list[k * 2], list.length / 2); return i < 0 ? 0 : list[i * 2 + 1]; };

  // ---------------------------------------------------------------- every order, and what the tracker thinks happened to it
  function tiles(x) {
    const {g, w, h, t, R, V, C, color} = x, n = last(V.orders, t, i => V.orders[i].t) + 1, all = V.orders.length, q = R.queues[0], wait = last(q.in, t) - last(q.out, t);
    say(x, w < 860 ? "Every order you sent" : "Every order your program sent, filling up as shares arrive", 20, 24, {size: 16}); legend(x, [["really bought", C.plain], ["reported and counted", C.hot, 1], ["counted, but never bought", color("bad")]]);
    const top = 66, W = w - 40, H = h - top - 10, cols = Math.ceil(Math.sqrt(all * W / H / 1.7)), rows = Math.ceil(all / cols), cw = W / cols, ch = H / rows; let much = 0;
    for (let i = 0; i < n; i++) {
      const o = V.orders[i], X = 20 + i % cols * cw, Y = top + (i / cols | 0) * ch, bw = cw - 6, bh = ch - 6, real = held(o.real, t), says = held(o.says, t), most = Math.max(o.shares, says, 1), y = v => Y + bh - Math.max(0, v) / most * bh, wrong = says > real; much += Math.max(0, says - real);
      g.fillStyle = "#262320"; g.fillRect(X, Y, bw, bh); g.fillStyle = "#8d8371"; g.fillRect(X, y(real), bw, Y + bh - y(real)); if (wrong) { g.fillStyle = color("bad"); g.fillRect(X, y(says), bw, y(real) - y(says)); }
      if (says > 0) { g.fillStyle = C.hot; g.fillRect(X, y(says) - 1, bw, 3); } if (o.cancelled <= t) { g.strokeStyle = C.faint; g.lineWidth = 1.5; g.beginPath(); g.moveTo(X + bw - 9, Y + 4); g.lineTo(X + bw - 4, Y + 9); g.moveTo(X + bw - 4, Y + 4); g.lineTo(X + bw - 9, Y + 9); g.stroke(); }
      if (bh > 22 && bw > 40) { g.font = `500 13px ${x.UI}`; g.textAlign = "left"; g.lineWidth = 4; g.lineJoin = "round"; g.strokeStyle = "#1b1917"; g.strokeText(num(says), X + 5, Y + bh - 9); say(x, num(says), X + 5, Y + bh - 9, {size: 13, bold: 500}); }
    }
    if (much > 0) { const sw = say(x, "shares counted that you don't have", w - 20, 26, {size: 14, tone: color("bad"), bold: 400, align: "right"}); say(x, num(much), w - 26 - sw, 24, {size: 30, tone: color("bad"), bold: 700, font: x.NUM, align: "right"}); } else if (wait > 14) say(x, num(wait) + " reports and questions waiting", w - 20, 24, {size: 16, tone: color("bad"), align: "right"});
  }

  // ---------------------------------------------------------------- the real price list, and the one the class has
  function ladders(x) {
    const {g, w, h, t, R, V, C, color} = x, q = R.queues[0], now = Math.max(0, last(q.in, t)), see = last(q.out, t), real = V.real[now], mine = see < 0 ? V.real[0] : V.yours[see], late = now - see, col = Math.min(270, (w - 330) / 2), rows = 5, top = 84, rh = Math.min(42, (h - top - 12) / rows), xs = [20, 40 + col], most = Math.max(...real.filter((_, i) => i % 2), ...mine.filter((_, i) => i % 2), 1);
    say(x, "Sellers right now", xs[0], 24, {size: 16}); say(x, w < 860 ? "Your class shows" : "The sellers your class shows", xs[1], 24, {size: 16}); say(x, "cheapest first", xs[0], 47, {size: 14, tone: C.dim, bold: 400});
    const gap = mine.length ? real[0] - mine[0] : 0; say(x, !mine.length ? "nothing to show" : late > 14 ? `${num(late)} ${w < 860 ? "" : "updates "}behind${gap > 0 ? `, ${gap}¢ too low` : ""}` : "up to date", xs[1], 47, {size: 14, bold: 400, tone: late > 14 || !mine.length ? color("bad") : C.dim});
    const have = new Map(); for (let i = 0; i < real.length; i += 2) have.set(real[i], real[i + 1]);
    [real, mine].forEach((list, k) => { for (let i = 0; i < rows && i * 2 < list.length; i++) {
      const p = list[i * 2], n = list[i * 2 + 1], y = top + i * rh, gone = k && p < real[0], other = k && !gone && have.has(p) && have.get(p) !== n; g.fillStyle = gone ? color("bad") : color("sell"); g.globalAlpha = gone ? .3 : .22; g.fillRect(xs[k], y - rh / 2 + 3, col * n / most, rh - 6); g.globalAlpha = 1;
      say(x, price(p), xs[k] + 8, y, {size: 19, bold: i ? 400 : 600, tone: gone ? color("bad") : C.plain}); let note = num(n); if (gone) note = "no longer there"; say(x, note, xs[k] + col - 8, y, {size: 15, bold: 400, align: "right", tone: gone ? color("bad") : other ? color("sell") : C.dim});
    } });
    const tx = xs[1] + col + 24, tw = w - tx - 20; g.fillStyle = "#121110"; g.fillRect(tx - 14, 0, 3, h); say(x, "Orders sent on your price", tx, 24, {size: 16}); for (const [name, at, align] of [["you showed", 0, "left"], ["it was", .36, "left"], ["too low by", 1, "right"]]) say(x, name, tx + tw * at, 47, {size: 14, bold: 400, tone: C.dim, align});
    const done = last(V.orders, t, i => V.orders[i][0]), lines = Math.floor((h - 72) / 26); for (let i = 0; i < lines && done - i >= 0; i++) { const [, saw, was, cost] = V.orders[done - i], y = 78 + i * 26; say(x, price(saw), tx, y, {bold: 400, tone: cost > 0 ? color("bad") : C.plain}); say(x, price(was), tx + tw * .36, y, {bold: 400}); say(x, cost > 0 ? num(was - saw) + "¢" : "0¢", tx + tw, y, {bold: 400, align: "right", tone: cost > 0 ? color("bad") : C.dim}); }
  }

  // ---------------------------------------------------------------- your part of the trading, minute by minute
  function volume(x) {
    const {g, w, h, t, V, C, color} = x, n = V.bars.length, step = (V.to - V.from) / n, m = Math.min(n - 1, Math.floor((t - V.from) / step)), L = 20, W = w - 214, X = i => L + i / n * W, bw = Math.max(1, W / n - (n > 200 ? .5 : 1.5)), pushH = Math.max(34, h * .2), base = h - pushH - 34, high = base - 68;
    say(x, "Shares traded each minute, by everyone", 20, 24, {size: 16}); legend(x, [["you", C.hot], ["everyone else", "#6d6353"], ["an ordinary day", C.fact, 1], [w < 860 ? "cents pushed up" : "cents you pushed the price up", color("bad")]]); if (m < 0) return;
    let most = 1, push = 1; for (let i = 0; i <= m; i++) { const [o, y, u, p] = V.bars[i]; most = Math.max(most, u, Math.min(o + y, u * 5)); push = Math.max(push, p); } volume.most = !volume.most || volume.m > m ? most : volume.most + (most - volume.most) * .12; volume.m = m; const Y = v => Math.min(high, v / volume.most * high);
    let done = 0; for (let i = 0; i <= m; i++) { const [o, y, , p] = V.bars[i]; done += y; g.fillStyle = "#6d6353"; g.fillRect(X(i), base - Y(o + y), bw, Y(o + y)); g.fillStyle = C.hot; g.fillRect(X(i), base - Y(y), bw, Y(y)); if (p) { g.fillStyle = color("bad"); g.fillRect(X(i), base + 5, bw, p / push * (pushH - 5)); } }
    g.beginPath(); for (let i = 0; i <= m; i++) g.lineTo(X(i) + bw / 2, base - Y(V.bars[i][2])); g.strokeStyle = C.fact; g.lineWidth = 2; g.stroke(); g.fillStyle = C.line; g.fillRect(L, base + 2, W, 1); say(x, V.open, L, h - 14, {size: 14, bold: 400, tone: C.dim}); say(x, V.close, L + W, h - 14, {size: 14, bold: 400, tone: C.dim, align: "right"});
    const from = Math.max(0, m - 4); let you = 0, them = 0, p5 = 0; for (let i = from; i <= m; i++) { you += V.bars[i][1]; them += V.bars[i][0]; p5 = Math.max(p5, V.bars[i][3]); } const part = you + them ? you / (you + them) * 100 : 0, left = V.target - done, tx = L + W + 28, big = (v, what, y, bad) => { say(x, v, tx, y, {size: 32, bold: 700, font: x.NUM, tone: bad ? color("bad") : C.plain}); say(x, what, tx, y + 25, {size: 14, bold: 400, tone: C.dim}); }, gap = Math.min(66, (h - 40) / 4);
    big(part.toFixed(0) + "%", "of the trading was you", 34, part > 25); big(p5.toFixed(1), "cents pushed up", 34 + gap, p5 > 20); big(num(left), "shares left", 34 + gap * 2); big(num(n - 1 - m), "minutes left", 34 + gap * 3, m > n - 6 && left > 0);
  }

  // ---------------------------------------------------------------- the four rules, and every order measured against them
  function rules(x) {
    const {g, w, h, t, R, V, C, color} = x, q = R.queues[0], done = last(q.out, t), wait = last(q.in, t) - done, L = 178, W = w - L - 20, X = s => L + s / R.end * W, top = 64, H = (h - top - 4) / 4, tone = ["#8d8371", color("sell"), color("buy"), color("bad")], names = ["Shares in the order", "Away from last price", "Shares owned after", "Orders in a second"], lim = [num(V.limits[0]), V.limits[1] + "%", num(V.limits[2]), num(V.limits[3])], count = [0, 0, 0, 0];
    say(x, "Every order your gate checked, against each of your four limits", 20, 24, {size: 16});
    for (let k = 0; k < 4; k++) { const y0 = top + k * H, line = y0 + H * .42; g.fillStyle = "#211e1b"; g.fillRect(L, y0, W, H - 7); g.globalAlpha = .07; g.fillStyle = color("bad"); g.fillRect(L, y0, W, line - y0); g.globalAlpha = 1; g.fillStyle = C.faint; g.fillRect(L, line, W, 1.5); say(x, names[k], 20, y0 + H / 2 - 13, {size: 15}); say(x, "limit " + lim[k], 20, y0 + H / 2 + 7, {size: 14, tone: C.dim, bold: 400}); }
    for (const kind of [0, 2, 1, 3]) for (let i = 0; i <= done; i++) { const c = V.checks[i]; if (c[4] !== kind) continue; count[kind]++; for (let k = 0; k < 4; k++) { const y0 = top + k * H, none = k === 1 && c[1] < 0, r = none ? 9 : c[k] / V.limits[k], base = y0 + H - 11, line = y0 + H * .42, y = r <= 1 ? base - r * (base - line - 3) : Math.max(y0 + 3, line - 3 - Math.min(1, Math.log2(r) / 3) * (line - y0 - 6)); g.fillStyle = tone[kind]; const z = kind === 3 ? 6 : 4; g.globalAlpha = kind === 0 ? .6 : kind === 2 && r <= 1 ? .22 : .9; g.fillRect(X(q.out[i]) - z / 2, y - z / 2, z, z); } } g.globalAlpha = 1;
    legend(x, [[`${num(count[0])} good, let out`, tone[0]], [`${num(count[2])} bad, stopped`, tone[2]], [`${num(count[1])} good, refused`, tone[1]], [`${num(count[3])} bad, got out`, tone[3]]]); if (wait > 14) { const sw = say(x, "waiting to be checked", w - 20, 26, {size: 14, tone: color("bad"), bold: 400, align: "right"}); say(x, num(wait), w - 26 - sw, 24, {size: 30, tone: color("bad"), bold: 700, font: x.NUM, align: "right"}); g.fillStyle = color("bad"); g.globalAlpha = .1; g.fillRect(X(q.out[Math.max(0, done)]), top, X(t) - X(q.out[Math.max(0, done)]), H * 4 - 7); g.globalAlpha = 1; }
  }

  // ---------------------------------------------------------------- the whole firm, running
  /** Only what can be seen from outside the player's system: what goes in, what it orders, and what it says. */
  function system(x) {
    const {g, w, h, t, R, V, C, color} = x, k = last(V.minutes, t, i => V.minutes[i].t), m = V.minutes[Math.max(0, k)], since = t - m.t, waits = R.queues.map(q => last(q.in, t) - last(q.out, t)), wait = waits.reduce((a, b) => a + b, 0), asked = m.places.reduce((a, p) => a + p.sent, 0), got = m.places.reduce((a, p) => a + p.got, 0), missed = m.places.findIndex(p => p.missed), before = k > 0 ? V.minutes[k - 1].really : 0, off = m.says !== m.really, live = k >= 0, crash = live && V.minutes.slice(Math.max(0, k - 2), k + 1).some(q => q.dies);
    say(x, "Your whole system, from the outside", 20, 24, {size: 16}); const y1 = h * .43, y2 = h * .66, A = {prices: [w * .13, y1], strategy: [w * .38, y1], router: [w * .58, y1], tracker: [w * .47, y2], journal: [w * .2, y2]}, vx = w * .79, vy = i => h * (.27 + i * .26), hot = "#a85a14";
    const line = (pts, on = true) => { g.beginPath(); pts.forEach(p => g.lineTo(...p)); g.strokeStyle = on ? hot : C.line; g.lineWidth = 6; g.lineJoin = "round"; g.stroke(); }, along = (pts, f) => { const d = pts.slice(1).map((p, i) => Math.hypot(p[0] - pts[i][0], p[1] - pts[i][1])); let s = f * d.reduce((a, b) => a + b, 0); for (let i = 0; i < d.length; i++) { if (s <= d[i]) { const u = s / (d[i] || 1); return [pts[i][0] + (pts[i + 1][0] - pts[i][0]) * u, pts[i][1] + (pts[i + 1][1] - pts[i][1]) * u]; } s -= d[i]; } return pts.at(-1); };
    const top = 40, feed = [[vx, vy(0)], [vx, top], [A.prices[0], top], A.prices], out = V.names.map((_, i) => [A.router, [w * .67, y1], [w * .71, vy(i)], [vx, vy(i)]]), back = [[vx, vy(2)], [vx, h - 12], [w * .6, h - 12], [w * .6, y2], A.tracker], up = [A.tracker, [A.strategy[0], y2], A.strategy];
    line(feed); line([A.prices, A.router]); out.forEach((p, i) => line(p, m.places[i].open)); line([[vx, vy(0)], [vx, vy(2)]]); line(back); line(up); if (V.journal) line([A.tracker, A.journal], V.remembers);
    const squares = (pts, n, tone, f0) => { g.fillStyle = tone; for (let i = 0; i < Math.min(12, n); i++) { const f = f0 - i * .045; if (f > 0 && f < 1) { const [a, b] = along(pts, f); g.fillRect(a - 4, b - 4, 8, 8); } } };
    if (live && since < .55) { m.places.forEach((p, i) => { squares(out[i], Math.ceil(p.sent / 100), p.open ? C.deal : color("bad"), since / .26); }); squares(back, Math.ceil(got / 100), color("buy"), (since - .2) / .3); }
    R.queues.forEach((q, i) => { for (let j = last(q.in, t); j >= 0 && t - q.in[j] < .4; j--) { const [a, b] = along(feed, (t - q.in[j]) / .4); g.fillStyle = "#d08a4a"; g.fillRect(a - 3, b - 3 + (i - 1) * 6, 5, 5); } });
    const stop = ([a, b], name, l1, l2, bad, side) => { const r = Math.min(24, h * .062); g.beginPath(); g.arc(a, b, r, 0, 7); g.fillStyle = bad ? "#4a211c" : "#262320"; g.fill(); g.lineWidth = 5; g.strokeStyle = bad ? color("bad") : C.plain; g.stroke(); const lx = side === "right" ? a + 14 : a, al = side === "right" ? "left" : "center", ly = side ? b - r - 36 : b + r + 17; const put = (text, y, o) => { g.lineWidth = 6; g.strokeStyle = C.panel; g.font = `${o.bold} ${o.size}px ${x.UI}`; g.textAlign = al; g.strokeText(text, lx, y); say(x, text, lx, y, {...o, align: al}); }; put(name, ly, {size: 16, bold: 500}); if (l1) put(l1, ly + 19, {size: 14, bold: 400, tone: bad ? color("bad") : C.dim}); if (l2) put(l2, ly + 37, {size: 14, bold: 400, tone: C.dim}); return r; };
    // A pile grows at Prices when updates arrive faster than the class takes them.
    if (wait > 3) for (let i = 0; i < Math.min(180, wait); i++) { g.fillStyle = "#d08a4a"; g.fillRect(A.prices[0] - 42 - (i / 10 | 0) * 7, y1 + 30 - i % 10 * 7, 5.5, 5.5); }
    stop(A.prices, "Prices", wait > 14 ? `${num(wait)} waiting` : missed >= 0 ? "missed an update" : "up to date", "", wait > 14 || missed >= 0, "right");
    stop(A.strategy, "Strategy", live ? `asks for ${num(asked)}${before >= V.target && asked ? " too many" : ""}` : "", "", live && before >= V.target && asked > 0, true);
    stop(A.router, "Router", m.dead ? `sent ${m.dead} to a closed exchange` : live && asked ? (n => n > 1 ? `splits it between ${n}` : `sends it to ${V.names[m.places.findIndex(p => p.sent)]}`)(m.places.filter(p => p.sent).length) : "", "", m.dead > 0, true);
    stop(A.tracker, "Order tracker", live ? `says ${num(m.says)}` : "", live && off ? `really ${num(m.really)}` : "", live && off);
    if (V.journal) stop(A.journal, "Journal", crash ? "restarting after a crash" : V.remembers ? "every order written down" : "not built yet", "", crash || !V.remembers);
    m.places.forEach((p, i) => { g.beginPath(); g.roundRect(vx - 17, vy(i) - 17, 34, 34, 8); g.fillStyle = p.open ? "#262320" : "#4a211c"; g.fill(); g.lineWidth = 4; g.strokeStyle = p.open ? C.plain : color("bad"); g.stroke(); say(x, V.names[i], vx + 28, vy(i) - 10, {size: 15}); say(x, p.open ? live ? `${price(p.price)}  ${p.sent ? `${num(p.got)} of ${num(p.sent)}` : "nothing"}` : "open" : "closed", vx + 28, vy(i) + 10, {size: 14, bold: 400, tone: p.open ? C.dim : color("bad")}); });
  }
  return {book: orderBook, split, workers, tiles, ladders, volume, rules, system, reset() { book = null; }};
})();
