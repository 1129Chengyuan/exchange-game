"use strict";
// The market is recorded in news-data.js, and so is how long each real version of Prices took for every update.
const $ = id => document.getElementById(id), el = (t, p = {}, ...k) => { const e = Object.assign(document.createElement(t), p); e.append(...k); return e; };
const C = {panel: "#1b1917", line: "#3a342b", ink: "#f0e6d4", dim: "#ab9c82", faint: "#7d725f", hot: "#ff8a1e", bad: "#ff7463", buy: "#54d99a", fact: "#74cfe6"}, UI = '"Helvetica Neue",Arial,sans-serif', NUM = '"DIN Condensed","Avenir Next Condensed","Arial Narrow",sans-serif';
const N = NEWS, COUNT = N.at.length, SLOW = 10000, EACH = 1000, ORDERS = Array.from({length: 50}, (_, k) => 1 + k * .38), price = c => (c / 100).toFixed(2), usd = v => (v < 0 ? "−$" : "$") + Math.round(Math.abs(v)).toLocaleString("en-US");
/** When each update gets through, one at a time, in the time that version really needed. */
const through = v => { let free = 0; return N.at.map((t, i) => free = Math.max(free, t) + N[v][i] * 1e-9 * SLOW); };
const last = (list, t) => { let a = 0, b = COUNT; while (a < b) { const m = a + b >> 1; list[m] <= t ? a = m + 1 : b = m; } return a - 1; };
const RUN = {}; for (const v of ["slow", "fast"]) { const done = through(v); RUN[v] = {done, orders: ORDERS.map(t => { const saw = N.asks[Math.max(0, last(done, t))][0], got = N.asks[last(N.at, t)][0]; return {t, saw, got, cost: Math.max(0, got - saw) * EACH / 100}; })}; }
let v = "slow", t = 0, on = false, sent = 0, net = 0, shake = 0, bits = [], ended = false, tried = {}, news = false;

function start(which) { v = which; t = 0; sent = 0; net = 0; shake = 0; bits = []; news = false; ended = false; on = true; $("p").textContent = "Pause"; $("a").className = "key" + (v === "slow" ? " hot" : ""); $("b").className = "key" + (v === "fast" ? " hot" : ""); $("end").close(); }
function tick(dt) {
  t += dt;
  if (!news && t >= N.news) { news = true; Sound.play("pass"); }
  while (sent < 50 && ORDERS[sent] <= t) { const o = RUN[v].orders[sent++]; net += EACH * .005 - o.cost; if (o.cost > 100) { shake = 1; Sound.play("wrong"); } else Sound.play("trade", (o.got - 2500) / 150); }
  if (t >= N.end - .3 && !ended) { ended = true; on = false; tried[v] = {net, slip: RUN[v].orders.reduce((s, o) => s + o.cost, 0), most: Math.max(...N.at.map((x, i) => i - last(RUN[v].done, x)))}; finish(); }
}

// ---- drawing
function board(id) { const cv = $(id), d = Math.min(2, devicePixelRatio || 1), w = cv.clientWidth, h = cv.clientHeight, g = cv.getContext("2d"); if (cv.width !== (w * d | 0) || cv.height !== (h * d | 0)) { cv.width = w * d; cv.height = h * d; } g.setTransform(d, 0, 0, d, 0, 0); g.clearRect(0, 0, w, h); g.lineJoin = "round"; return [g, w, h]; }
let low = 2494, high = 2512;
function chart() {
  const [g, w, h] = board("chart"), now = last(N.at, t), see = last(RUN[v].done, t); if (now < 0) return;
  const top = Math.max(2512, N.asks[now][0] + 14); high += (top - high) * .08; const L = 66, X = x => L + x / N.end * (w - L - 92), Y = c => h - 24 - (c - low) / (high - low) * (h - 74);
  g.font = `15px ${UI}`; g.textBaseline = "middle"; g.textAlign = "right"; const st = high - low > 90 ? 50 : high - low > 40 ? 20 : 5;
  for (let c = Math.ceil(low / st) * st; c < high; c += st) { g.fillStyle = "#2a2621"; g.fillRect(L, Y(c), w - L - 92, 1); g.fillStyle = C.dim; g.fillText(price(c), L - 10, Y(c)); }
  const real = [], seen = []; for (let i = 0; i <= now; i++) real.push([X(N.at[i]), Y(N.asks[i][0])]); real.push([X(t), Y(N.asks[now][0])]);
  let p = 0; for (let i = 0; i <= see; i++) { const x = X(RUN[v].done[i]); if (i) seen.push([x, Y(p)]); p = N.asks[i][0]; seen.push([x, Y(p)]); } p = N.asks[Math.max(0, see)][0]; seen.push([X(t), Y(p)]);
  const gap = N.asks[now][0] - p;
  g.beginPath(); real.forEach(q => g.lineTo(...q)); seen.slice().reverse().forEach(q => g.lineTo(...q)); g.fillStyle = "rgba(255,116,99,.2)"; g.fill();
  if (news) { const x = X(N.news); g.fillStyle = C.fact; g.fillRect(x, 14, 1.5, h - 38); g.textAlign = "left"; g.font = `500 16px ${UI}`; g.fillText("ACME wins a giant chip deal", x + 9, 22); }
  const line = (pts, col, wd) => { g.beginPath(); pts.forEach(q => g.lineTo(...q)); g.strokeStyle = col; g.lineWidth = wd; g.stroke(); };
  for (let i = 0; i < sent; i++) { const o = RUN[v].orders[i], x = X(o.t); if (o.cost) { g.strokeStyle = C.bad; g.lineWidth = 2; g.beginPath(); g.moveTo(x, Y(o.saw)); g.lineTo(x, Y(o.got)); g.stroke(); } g.fillStyle = o.cost ? C.bad : C.buy; g.beginPath(); g.arc(x, Y(o.got), 4, 0, 7); g.fill(); }
  line(real, C.ink, 2.5); line(seen, C.hot, 2.5);
  g.textAlign = "left"; g.font = `700 24px ${NUM}`; const a = Y(N.asks[now][0]); let b = Y(p); if (b - a < 40) b = a + 40;
  g.fillStyle = C.ink; g.fillText(price(N.asks[now][0]), X(t) + 9, a); g.fillStyle = C.hot; g.fillText(price(p), X(t) + 9, b); g.font = `14px ${UI}`; g.fillStyle = C.dim; g.fillText("real price", X(t) + 9, a + 17); g.fillText("you see", X(t) + 9, b + 17);
}
/** Updates fall in from the left and pile up in front of the class until it has dealt with them. */
function pipe(dt) {
  const [g, w, h] = board("pipe"), now = last(N.at, t), see = last(RUN[v].done, t), wait = now - see, mid = h * .5, gate = w - 250, size = Math.max(7, Math.min(11, h / 24)), rows = Math.floor((h - 78) / size), top = 58;
  const danger = Math.min(1, wait / 60); g.fillStyle = `rgba(255,116,99,${.13 * danger})`; g.fillRect(0, 0, w, h);
  g.textBaseline = "middle"; g.textAlign = "left"; g.font = `500 16px ${UI}`; g.fillStyle = C.ink; g.fillText("Price updates waiting for your class", 20, 26); g.font = `700 32px ${NUM}`; g.fillStyle = wait > 14 ? C.bad : C.dim; g.fillText(Math.max(0, wait).toLocaleString("en-US"), 298, 27);
  if (wait > 14) { const late = t - N.at[Math.max(0, see)]; g.font = `16px ${UI}`; g.fillText(`You're ${(late * 100).toFixed(0)} millionths of a second behind`, 362, 26); }
  for (let i = 0; i < wait; i++) { const n = see + 1 + i, age = t - N.at[n], c = i / rows | 0, x1 = gate - 34 - c * size, y1 = top + rows * size - (i % rows + 1) * size, f = Math.min(1, age / .35), e = 1 - (1 - f) ** 3; g.fillStyle = n && N.asks[n][0] !== N.asks[n - 1][0] ? C.ink : "#a8703a"; g.fillRect(x1 * e, y1 * e + (mid) * (1 - e), size - 2, size - 2); }
  // updates that got through at once still have to be seen arriving
  for (let n = see; n >= 0 && t - N.at[n] < .35; n--) { const f = (t - N.at[n]) / .35; g.fillStyle = n && N.asks[n][0] !== N.asks[n - 1][0] ? C.ink : "#a8703a"; g.fillRect(f * (gate - size), mid + Math.sin(n * 2.4) * 26 * (1 - f), size - 2, size - 2); }
  // the class itself
  const sh = shake * 5 * Math.sin(t * 90); g.save(); g.translate(sh, 0); g.fillStyle = "#262320"; g.strokeStyle = wait > 14 ? C.bad : C.ink; g.lineWidth = 4; g.beginPath(); g.roundRect(gate, mid - 48, 128, 96, 12); g.fill(); g.stroke(); g.textAlign = "center"; g.fillStyle = C.ink; g.font = `500 18px ${UI}`; g.fillText("Prices", gate + 64, mid - 14); g.font = `14px ${UI}`; g.fillStyle = C.dim; g.fillText(v === "slow" ? "one list, sorted" : "sorted maps", gate + 64, mid + 12); g.restore();
  g.fillStyle = C.line; g.fillRect(gate + 132, mid - 3, w - gate - 132, 6);
  for (let i = see; i >= 0 && t - RUN[v].done[i] < .5; i--) { const f = (t - RUN[v].done[i]) / .5; g.fillStyle = C.hot; g.fillRect(gate + 134 + f * (w - gate - 134), mid - 4, 8, 8); }
  shake = Math.max(0, shake - dt * 4);
}
let shownNet = 0;
function words() {
  const now = Math.max(0, last(N.at, t)), see = Math.max(0, last(RUN[v].done, t)), a = N.asks[now], b = N.asks[see]; shownNet += (net - shownNet) * .25; if (Math.abs(net - shownNet) < 1) shownNet = net;
  $("net").textContent = usd(shownNet); $("net").style.color = net < 0 ? C.bad : net > 0 ? C.buy : C.ink; $("bar1").style.width = sent * 2 + "%"; $("got").textContent = `${(sent * EACH).toLocaleString("en-US")} bought`; const slip = RUN[v].orders.slice(0, sent).reduce((s, o) => s + o.cost, 0); $("fees").textContent = usd(sent * EACH * .005); $("paid").textContent = usd(-slip); $("paid").style.color = slip > 50 ? C.bad : "";
  const list = (box, x) => { if (box.k === x) return; box.k = x; box.replaceChildren(...[0, 1, 2, 3, 4].map(i => el("div", {}, el("span", {}, price(x[i * 2])), el("span", {}, String(x[i * 2 + 1]))))); }; $("old").classList.toggle("late", a[0] !== b[0]); list($("b1"), a); list($("b2"), b);
  if (t === 0) Led.text("Harbor buys", "50,000", "plain"); else if (news && t < N.news + 2.6) Led.text("ACME wins chip deal", "News", "fact"); else if (net < -500) Led.text(usd(net).replace("−", "-"), price(a[0]), "bad"); else Led.text("ACME " + price(a[0]), sent * 2 + "%", "plain");
}
function finish() {
  const d = $("end"), o = v === "slow" ? "fast" : "slow", row = (n, f) => el("tr", {}, el("td", {}, n), ...["slow", "fast"].filter(x => tried[x]).map(x => { const y = f(tried[x]), e = el("td", {}, y); if (String(y).startsWith("−")) e.style.color = C.bad; return e; }));
  if (v === "fast") Sound.play("pass");
  d.replaceChildren(el("h1", {}, net < 0 ? `You lost ${usd(-net)}` : `You made ${usd(net)}`), el("table", {}, el("tr", {}, el("th"), ...["slow", "fast"].filter(x => tried[x]).map(x => el("th", {}, x === "slow" ? "Slow class" : "Fast class"))), row("You made", x => usd(x.net)), row("Paid for old prices", x => usd(-x.slip)), row("Most updates waiting", x => String(x.most))),
    ...(tried.slow && tried.fast ? [el("p", {}, "Same client, same headline. The only difference is how one class finds the best prices:"), el("h3", { style: "margin-top:14px"}, "Slow: every price in one list, sorted for every question"), el("pre", {}, "for (int[] l : levels) if (l[0] == s) all.add(...);\nall.sort(Comparator.comparingInt(PriceLevel::price));"), el("h3", {}, "Fast: a TreeMap that's always in order"), el("pre", {}, "book.put(update.price(), update.shares());\nfor (Map.Entry<Integer, Integer> e : book.entrySet()) ...  // best first, stop after 5")] : [el("p", {}, v === "slow" ? "Your class couldn't keep up with the news, so your orders used prices that were already gone." : "Your class kept up, so you saw every price while it was still true."), el("p", {}, " ")]),
    el("div", {className: "row"}, el("button", {className: "key hot", onclick: () => start(o)}, tried[o] ? `Watch the ${o} one again` : `Now try the ${o} class`), el("button", {className: "key", onclick: () => d.close()}, "Look around"))); d.showModal();
}
let prev = performance.now(); requestAnimationFrame(function frame(n) { requestAnimationFrame(frame); const dt = Math.min(.05, (n - prev) / 1000); prev = n; if (on) tick(dt); chart(); pipe(dt); words(); });
$("a").onclick = () => start("slow"); $("b").onclick = () => start("fast"); $("p").onclick = () => { if (ended || !t) return; on = !on; $("p").textContent = on ? "Pause" : "Continue"; }; Sound.volume(.4);
