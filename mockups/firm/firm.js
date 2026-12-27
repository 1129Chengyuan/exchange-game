"use strict";
// Every service time and every sentence about an order comes from data.js, recorded from the real classes. The queues follow from them.
const $ = id => document.getElementById(id), el = (t, p = {}, ...k) => { const e = Object.assign(document.createElement(t), p); e.append(...k.flat().filter(x => x != null && x !== false)); return e; };
const SLOW = 10000;            // one second on screen is a tenth of a millisecond
const TRAVEL = 230;            // map units a second. Only for show: travel isn't counted as waiting
const C = {panel: "#1b1917", line: "#4a4236", ink: "#f0e6d4", dim: "#ab9c82", faint: "#7d725f", hot: "#ff8a1e", bad: "#ff7463", grey: "#6b6253"};
const n0 = v => Math.round(v).toLocaleString("en-US"), JOBS = FIRM.home.length;

const S = {
  prices: {x: 200, y: 210, name: "Prices", cls: "MarketView", level: "3-1", yours: true, about: "Turns the exchanges' updates into a live picture of the market.", versions: [["simple", "One list, sorted every time", "A first try at 3-1"], ["good", "Sorted maps", "The version that passes 3-1"]]},
  strategy: {x: 320, y: 210, name: "Strategy", cls: "Steady", level: "5-1", about: "Decides how many shares to buy right now."},
  router: {x: 460, y: 350, name: "Router", cls: "Router", level: "4-1", about: "Splits the order between exchanges, cheapest first."},
  risk: {x: 582, y: 350, name: "Risk check", cls: "RiskGate", level: "6-1", about: "Stops dangerous orders before they leave."},
  exchange: {x: 732, y: 210, name: "Your exchange", cls: "Exchange", level: "1-3", yours: true, about: "Matches your orders with everyone else's. 5,000 other orders are waiting in it.", versions: [["simple", "Two lists, searched every time", "Your class as it is after 1-2"], ["good", "Price levels", "Your class as it is after 1-3"]]},
  tracker: {x: 882, y: 350, name: "Order tracker", cls: "OrderTracker", level: "2-2", yours: true, about: "Knows what happened to every order, and what you own."},
  journal: {x: 1010, y: 350, name: "Journal", cls: "Journal", level: "6-2", about: "Writes everything to a file, so a crash loses nothing."},
};
const START = {x: 95, y: 210}, OUT = {x: 732, y: 500, name: "Other exchanges"}, W = 1090, H = 620;
const seg = {prices: [START, S.prices], strategy: [S.prices, S.strategy], router: [S.strategy, S.router], risk: [S.router, S.risk], exchange: [S.risk, S.exchange], out: [S.risk, OUT], tracker: [S.exchange, S.tracker], back: [OUT, S.tracker], journal: [S.tracker, S.journal]};
/** Metro lines: straight, then 45 degrees in the middle, then straight. */
for (const k in seg) { const [a, b] = seg[k], dx = b.x - a.x, dy = b.y - a.y, m = Math.min(Math.abs(dy), dx), r = (dx - m) / 2, p = [a, {x: a.x + r, y: a.y}, {x: b.x - r, y: b.y}, b]; let len = 0; const at = p.map((q, i) => i ? len += Math.hypot(q.x - p[i - 1].x, q.y - p[i - 1].y) : 0); seg[k] = {p, at, len, time: len / TRAVEL}; }
const along = (g, d) => { let i = 1; while (i < 3 && d > g.at[i]) i++; const l = g.at[i] - g.at[i - 1] || 1, f = Math.min(1, (d - g.at[i - 1]) / l), a = g.p[i - 1], b = g.p[i]; return {x: a.x + (b.x - a.x) * f, y: a.y + (b.y - a.y) * f}; };

const CLIENTS = [["Alder", 18000], ["Birch", 16000], ["Cedar", 32000], ["Dune", 20000], ["Elm", 34000], ["Fjord", 40000], ["Grove", 45000], ["Heath", 50000], ["Iris", 60000]], COLORS = ["#ff8a1e", "#74cfe6", "#a9cf86", "#e59be0", "#f0d264"], PATIENCE = 250; // µs an order may wait, on average
let clients, orders, t, count, job, offerAt, offer, picked, paused = false, best, left, note;
function reset() {
  clients = []; orders = []; t = 0; count = 0; job = 0; best = 0; left = 0; offer = 1; offerAt = 7; note = null; picked = "exchange";
  for (const k in S) Object.assign(S[k], {queue: [], busy: null, free: 0, v: S[k].versions ? "simple" : "good", last: null, came: [], hot: 0});
  join(0); side(); bar();
}
function join(i) { const [name, rate] = CLIENTS[i]; clients.push({name, rate, color: COLORS[i % 5], shape: i % 4, y: 0, next: t + .2, wait: 0, slot: [0, 1, 2, 3, 4, 5, 6, 7, 8].find(s => !clients.some(c => c.slot === s))}); }
const rate = () => clients.reduce((s, c) => s + c.rate, 0);
const avg = {}; for (const k in S) for (const v of ["simple", "good"]) if (FIRM.stations[k][v]) avg[k + v] = FIRM.stations[k][v].reduce((a, b) => a + b) / JOBS;
const cost = k => avg[k + S[k].v], most = k => 1e9 / cost(k);
const slot = c => ({x: 34, y: 60 + c.slot * 58});

function go(o, k) { o.seg = k; o.from = t; }
function arrive(o) {
  if (o.seg === "out") { go(o, "back"); return; }
  if (o.seg === "client") { go(o, "prices"); return; }
  const k = o.seg === "back" ? "tracker" : o.seg, s = S[k]; o.seg = null; o.at = k; o.since = t; s.queue.push(o); s.came.push(t);
}
function serve(k) {
  const s = S[k];
  while (true) {
    if (s.busy) { if (s.free > t) return; const o = s.busy; s.busy = null; s.last = o.job; o.at = null; after(o, k); }
    if (!s.queue.length) return;
    const o = s.queue.shift(), begin = Math.max(o.since, s.free); o.wait += Math.max(0, begin - o.since) / SLOW * 1e6; s.busy = o; s.free = begin + FIRM.stations[k][s.v][o.job] * 1e-9 * SLOW;
  }
}
function after(o, k) {
  if (k === "journal") { count++; o.gone = true; o.client.wait += (o.wait - o.client.wait) * .12; return; }
  go(o, k === "risk" ? FIRM.home[o.job] ? "exchange" : "out" : {prices: "strategy", strategy: "router", router: "risk", exchange: "tracker", tracker: "journal"}[k]);
}
function step(dt) {
  t += dt;
  for (const c of clients) while (c.next <= t) { orders.push({client: c, job: job++ % JOBS, seg: "client", from: c.next, wait: 0}); c.next += -Math.log(1 - Math.random()) * 1e6 / c.rate / 1e6 * SLOW; }
  for (const o of orders) if (o.seg && t - o.from >= (o.seg === "client" ? .3 : seg[o.seg].time)) arrive(o);
  for (const k in S) serve(k);
  orders = orders.filter(o => !o.gone && !(o.client.left && !o.at && o.seg === "client"));
  // An order still stuck in a line counts too, or a client would only notice after it got through.
  for (const c of clients) { let w = 0, n = 0; for (const o of orders) if (o.client === c) { w += o.wait + (o.at && S[o.at].busy !== o ? (t - o.since) / SLOW * 1e6 : 0); n++; } c.now = n ? Math.max(c.wait, w / n) : c.wait; c.mood = (c.mood || 0) + ((c.now > PATIENCE ? 1 : -1.5) * dt) / 7; c.mood = Math.max(0, c.mood); }
  const go1 = clients.filter(c => c.mood >= 1).sort((a, b) => b.mood - a.mood)[0];
  if (go1) { clients.splice(clients.indexOf(go1), 1); go1.left = true; left++; for (const c of clients) c.mood = Math.min(c.mood, .3); note = {text: `${go1.name} left. Their orders waited too long.`, until: t + 6}; bar(); }
  if (clients.length && clients.every(c => c.now < PATIENCE)) best = Math.max(best, rate());
}

// ---- drawing
const cv = $("net"), g = cv.getContext("2d"); let k = 1, ox = 0, oy = 0;
function shape(x, y, r, kind) { g.beginPath(); if (kind === 0) g.arc(x, y, r, 0, 7); else if (kind === 1) g.rect(x - r * .88, y - r * .88, r * 1.76, r * 1.76); else { const n = kind === 2 ? 3 : 4, q = kind === 2 ? 1.2 : 1.15; for (let i = 0; i < n; i++) g.lineTo(x + Math.sin(i * 2 * Math.PI / n) * r * q, y - Math.cos(i * 2 * Math.PI / n) * r * q + (kind === 2 ? r * .15 : 0)); g.closePath(); } }
/** Text with a dark edge, so that a line behind it doesn't cut through. */
function label(text, x, y) { g.save(); g.strokeStyle = C.panel; g.lineWidth = 7; g.strokeText(text, x, y); g.fillText(text, x, y); g.restore(); }
function draw() {
  const d = Math.min(2, devicePixelRatio || 1), w = cv.clientWidth, h = cv.clientHeight; if (!w) return; if (cv.width !== (w * d | 0) || cv.height !== (h * d | 0)) { cv.width = w * d; cv.height = h * d; }
  k = Math.min(w / W, h / H); ox = (w - W * k) / 2; oy = (h - H * k) / 2; g.setTransform(d, 0, 0, d, 0, 0); g.clearRect(0, 0, w, h); g.translate(ox, oy); g.scale(k, k); g.lineCap = g.lineJoin = "round";
  const lines = [...Object.values(seg).map(s => s.p), ...clients.map(c => [slot(c), {x: START.x, y: START.y}])];
  g.strokeStyle = C.line; g.lineWidth = 9; for (const p of lines.slice(0, Object.keys(seg).length)) { g.beginPath(); p.forEach((q, i) => i ? g.lineTo(q.x, q.y) : g.moveTo(q.x, q.y)); g.stroke(); }
  g.lineWidth = 3; for (const p of lines.slice(Object.keys(seg).length)) { g.beginPath(); g.moveTo(p[0].x, p[0].y); g.lineTo(p[1].x, p[1].y); g.stroke(); }
  // orders on the move
  for (const o of orders) if (o.seg) { const p = o.seg === "client" ? (() => { const a = slot(o.client), f = Math.min(1, (t - o.from) / .3); return {x: a.x + (START.x - a.x) * f, y: a.y + (START.y - a.y) * f}; })() : along(seg[o.seg], (t - o.from) * TRAVEL); g.fillStyle = o.client.color; shape(p.x, p.y, 5.5, o.client.shape); g.fill(); }
  g.textAlign = "center"; g.textBaseline = "alphabetic";
  g.fillStyle = C.panel; g.strokeStyle = C.grey; g.lineWidth = 3; g.beginPath(); g.arc(OUT.x, OUT.y, 11, 0, 7); g.fill(); g.stroke(); g.fillStyle = C.dim; g.font = `15px "Helvetica Neue",Arial,sans-serif`; label(OUT.name, OUT.x, OUT.y + 34);
  for (const key in S) {
    const s = S[key], n = s.queue.length, hot = n > 14, R = 21;
    s.hot += ((hot ? 1 : 0) - s.hot) * .1;
    if (s.hot > .02) { g.fillStyle = `rgba(255,116,99,${.16 * s.hot})`; g.beginPath(); g.arc(s.x, s.y, R + 12 + Math.min(26, n * .5) , 0, 7); g.fill(); }
    if (key === picked) { g.strokeStyle = C.ink; g.lineWidth = 1.5; g.beginPath(); g.arc(s.x, s.y, R + 7, 0, 7); g.stroke(); }
    g.fillStyle = C.panel; g.strokeStyle = hot ? C.bad : s.yours ? C.ink : C.grey; g.lineWidth = 6; g.beginPath(); g.arc(s.x, s.y, R, 0, 7); g.fill(); g.stroke();
    if (s.busy) { const o = s.busy; g.fillStyle = o.client.color; shape(s.x, s.y, 7, o.client.shape); g.fill(); }
    // the line, in rows above the station
    const show = Math.min(n, 60); for (let i = 0; i < show; i++) { const o = s.queue[i]; g.fillStyle = o.client.color; shape(s.x - 44 + i % 10 * 10, s.y - 38 - (i / 10 | 0) * 10, 3.7, o.client.shape); g.fill(); }
    if (n > 60) { g.fillStyle = C.bad; g.font = `700 20px "DIN Condensed","Arial Narrow",sans-serif`; g.fillText(`${n} waiting`, s.x, s.y - 104); }
    g.fillStyle = s.yours ? C.ink : C.dim; g.font = `500 16px "Helvetica Neue",Arial,sans-serif`; label(s.name, s.x, s.y + 46); if (!s.yours) { g.fillStyle = C.faint; g.font = `14px "Helvetica Neue",Arial,sans-serif`; label("Build it in " + s.level, s.x, s.y + 65); }
  }
  for (const c of clients) { const p = slot(c); g.fillStyle = C.panel; g.beginPath(); g.arc(p.x, p.y, 16, 0, 7); g.fill(); g.fillStyle = c.color; shape(p.x, p.y, 9, c.shape); g.fill(); if (c.mood > .02) { g.strokeStyle = C.bad; g.lineWidth = 3.5; g.beginPath(); g.arc(p.x, p.y, 17, -Math.PI / 2, -Math.PI / 2 + Math.min(1, c.mood) * 2 * Math.PI); g.stroke(); } }
}
cv.onclick = e => { const r = cv.getBoundingClientRect(), x = (e.clientX - r.left - ox) / k, y = (e.clientY - r.top - oy) / k; for (const key in S) if (Math.hypot(S[key].x - x, S[key].y - y) < 62) { picked = key; side(); } };

// ---- words
function side() {
  const s = S[picked];
  $("side").replaceChildren(...[el("h1", {}, s.name), el("p", {className: "dim"}, s.about),
    el("dl", {}, el("div", {}, el("dt", {}, "orders a second it can handle"), el("dd", {id: "cap"})), el("div", {}, el("dt", {}, "orders a second arriving"), el("dd", {id: "load"})), el("div", {}, el("dt", {}, "waiting in line"), el("dd", {id: "line"}))),
    s.versions ? el("div", {className: "ver"}, el("h2", {}, "Which version runs"), s.versions.map(([v, a, b]) => { const x = el("button", {className: "key", onclick: () => { s.v = v; side(); }}, a, el("small", {}, b)); x.setAttribute("aria-pressed", s.v === v); return x; })) : el("p", {className: "dim"}, s.yours ? `This is ${s.cls} from ${s.level}.` : `The game's own ${s.cls} is standing in. Yours replaces it when you pass ${s.level}.`),
    el("div", {}, el("h2", {}, "Its last order"), el("p", {id: "said"}))].filter(Boolean)); words();
}
function words() {
  const s = S[picked]; s.came = s.came.filter(x => x > t - 4); const load = s.came.length / Math.min(4, Math.max(1, t)) * SLOW, n = s.queue.length;
  $("cap").textContent = n0(Math.round(most(picked) / 1000) * 1000); $("load").textContent = n0(Math.round(load / 1000) * 1000); $("load").className = load > most(picked) ? "bad" : ""; $("line").textContent = n; $("line").className = n > 14 ? "bad" : "";
  $("said").textContent = s.last == null ? "Nothing yet" : FIRM.stations[picked].said[s.last]; $("done").textContent = `${n0(count)} orders done. Best ${n0(best)} a second`;
  const worst = Object.keys(S).sort((a, b) => S[b].queue.length - S[a].queue.length)[0], q = S[worst].queue.length;
  if (q > 14) Led.text(S[worst].name.replace("Your ", "") + " is full", q, "bad"); else Led.text(clients.length + (clients.length === 1 ? " client" : " clients"), n0(rate()) + "/s", "plain");
}
function bar() {
  const box = $("offer"), c = CLIENTS[offer];
  if (note && note.until > t) box.replaceChildren(el("p", {style: "color:var(--bad)"}, note.text));
  else if (c && t >= offerAt) box.replaceChildren(el("p", {}, `${c[0]} wants to join, with ${n0(c[1])} orders a second.`), el("button", {className: "key hot", onclick: () => { join(offer++); offerAt = t + 7; bar(); }}, "Take them on"));
  else box.replaceChildren(el("p", {style: "color:var(--dim)"}, c ? "One second here is a tenth of a millisecond. Click a station to look inside." : "Every client has joined."));
}
let prev = performance.now(), told = 0, shown = "";
requestAnimationFrame(function frame(now) { requestAnimationFrame(frame); const dt = Math.min(.1, (now - prev) / 1000); prev = now; if (!paused) for (let x = dt; x > 0; x -= 1 / 120) step(Math.min(x, 1 / 120)); draw(); if (now - told > 200) { told = now; words(); const s = [offer, t >= offerAt, note && note.until > t].join(); if (s !== shown) { shown = s; bar(); } } });
$("pause").onclick = () => { paused = !paused; $("pause").textContent = paused ? "Continue" : "Pause"; }; $("again").onclick = reset;
addEventListener("keydown", e => { if (e.key === " " && e.target.tagName !== "BUTTON") { e.preventDefault(); $("pause").click(); } });
reset();
