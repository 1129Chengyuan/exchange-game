"use strict";
/** Plays back a recorded day. Nothing appears before its moment: an order arrives, then your code has dealt with it. */
const Market = (() => {
  const $ = id => document.getElementById(id), el = (t, p = {}, ...k) => { const e = Object.assign(document.createElement(t), p); e.append(...k); return e; };
  const SERIES = ["#ff8a1e", "#74cfe6", "#a9cf86", "#e59be0"];
  // Buyers and sellers have the same colors here as everywhere else, and your own trades have one that neither side uses.
  const SIDES = {"best buyer": "--buy", "best seller": "--sell", "your trades": "--deal"}, hue = (s, k, all) => SIDES[s] && all.includes("best buyer") ? getComputedStyle(document.body).getPropertyValue(SIDES[s]).trim() : SERIES[k % 4], nobody = (s, v) => v === 0 && /^best (buyer|seller)$/.test(s);
  let R = null, n = 0, part = 0, playing = false, speed = 1, at = 0, grow = 1, on = {}, still = false, logs = [], cons = [], fieldsAt = [], panelsAt = [], ended = false, pauseAtBad = true, seenBad = false, range = [0, 1], active = false;
  const fmt = {money: v => (v / 100).toFixed(2), shares: v => (Math.round(v) + 0).toLocaleString("en-US"), nanos: v => v < 1000 ? Math.round(v) + " ns" : v < 1e6 ? +(v / 1e3).toFixed(1) + " µs" : +(v / 1e6).toFixed(1) + " ms", per_second: v => Math.round(v).toLocaleString("en-US") + "/s", percent: v => +v.toFixed(1) + "%", number: v => Math.abs(v) >= 1000 ? Math.round(v).toLocaleString("en-US") : String(+v.toFixed(2))};

  function load(result, start = true) {
    R = result; n = 0; part = 0; at = 0; ended = false; seenBad = false; playing = start; let f = null, p = null; fieldsAt = []; panelsAt = [];
    for (const e of R.events) { f = e.fields || f; p = e.panels || p; fieldsAt.push(f); panelsAt.push(p); }
    const prices = R.events.flatMap(e => Object.entries(e.points).filter(([s, v]) => !nobody(s, v)).map(([, v]) => v)); range = [Math.min(...prices), Math.max(...prices)];
    logs = R.events.map((e, i) => { const li = el("li", {onclick: () => seek(i, 1)}, el("i", {}, String(i + 1)), e.head, ...e.lines.map(l => el("span", {className: l.tone}, l.text))); return li; });
    $("log").replaceChildren(...logs);
    cons = []; R.events.forEach((e, i) => e.prints.forEach(t => { const li = el("li", {}, el("i", {}, String(i + 1)), el("span", {}, t)); li.n = i; cons.push(li); }));
    $("con").replaceChildren(...(cons.length ? cons : [el("li", {className: "empty", style: "display:block;font-family:var(--ui)"}, "Nothing printed. Add System.out.println anywhere in your code.")]));
    logs.forEach(li => { li.hidden = true; }); drawn = 0; lastInside = ""; draw(true);
  }
  function draw(jump) {
    const done = part === 1, e = R.events[n]; if (!e) return;
    // Only rows that change are touched, because a day can have thousands.
    for (let i = Math.min(n, drawn); i <= Math.max(n, drawn); i++) { const li = logs[i]; if (li) { li.hidden = i > n; li.className = i === n ? "now" + (done ? "" : " wait") : ""; } } drawn = n;
    cons.forEach(li => { const hide = li.n > n || li.n === n && !done, name = li.n === n ? "now" : ""; if (li.hidden !== hide) li.hidden = hide; if (li.className !== name) li.className = name; });
    if (jump) away.clear(); follow();
    inside(done ? n : n - 1, jump);
    const led = e.led; if (led) { const said = done || !["deal", "bad"].includes(led[2]); said ? Led.text(led[0], led[1], done && e.bad ? "bad" : led[2]) : Led.text(e.head.split(" ").slice(0, 2).join(" "), "", "dim"); } else Led.text(e.head.length > 26 ? e.head.slice(0, 26) : e.head, "", e.bad && done ? "bad" : "dim");
    head(); on.change?.({n, part, playing, total: R.events.length, bad: done && e.bad, ended});
  }
  // The log and the console follow the playback, until the player scrolls up to read. Scrolling back down follows again.
  let drawn = 0; const away = new Set(), newest = {log: () => logs[n], con: () => cons.findLast(li => !li.hidden)};
  for (const id in newest) { const box = $(id), look = () => { const li = newest[id](); if (li) li.offsetTop + li.offsetHeight - box.clientHeight - box.scrollTop > 24 ? away.add(id) : away.delete(id); }; for (const how of ["wheel", "touchmove", "pointerdown", "keydown"]) box.addEventListener(how, () => { box.hand = performance.now(); }, {passive: true}); box.addEventListener("scroll", () => { if (performance.now() - (box.hand || -1e9) < 1200) { box.hand = performance.now(); look(); } }, {passive: true}); }
  function follow() { for (const id in newest) { const li = newest[id](), box = $(id); if (li && !away.has(id) && !(performance.now() - (box.hand || -1e9) < 150)) bottom(box, li); } }
  function bottom(box, li) { const y = li.offsetTop + li.offsetHeight - box.clientHeight; if (li.offsetTop < box.scrollTop || y > box.scrollTop) box.scrollTop = Math.max(0, y); }

  // ---- the middle: any panels the level draws, then the player's real fields
  let lastInside = "";
  function inside(i, jump) {
    const f = i < 0 ? null : fieldsAt[i], p = i < 0 ? null : panelsAt[i], key = JSON.stringify([p, f]); if (key === lastInside) return; lastInside = key;
    const box = $("inside"), old = new Map(); if (!jump && !still && speed <= 3) box.querySelectorAll(".it").forEach(e => old.set(e.dataset.k, e.offsetTop));
    const y = box.scrollTop, out = [];
    for (const [title, x] of Object.entries(p || {})) { out.push(el("h3", {}, title)); out.push(panel(x)); }
    for (const o of f || []) { if (f.length > 1) out.push(el("h3", {}, "Your " + o.label)); for (const x of o.fields) {
      const h = el("h3", {}, el("b", {}, x.name)); if (x.items.length || /, \d+$|\[/.test(x.text)) h.append(el("small", {}, x.text)); out.push(h); if (!h.children[1]) h.append(el("span", {className: "val"}, x.text));
      const n = new Map(); for (const it of x.items) { const c = (n.get(it.key) || 0) + 1; n.set(it.key, c); const r = el("div", {className: "it " + (it.side || "") + (it.big.length > 9 || it.big && !/\d/.test(it.big) ? " long" : "")}, ...(it.big ? [el("b", {}, it.big)] : []), el("span", {}, it.text)); r.dataset.k = o.label + x.name + it.key + "#" + c; out.push(r); } } }
    box.replaceChildren(...(out.length ? out : [el("p", {className: "empty"}, f ? f.length ? "Your class has no fields." : "Not shown during the speed test." : "Your fields appear here once your code runs.")])); if (box.scrollTop !== y) box.scrollTop = y;
    if (old.size) box.querySelectorAll(".it").forEach(e => { const a = old.get(e.dataset.k); if (a === undefined) e.animate([{background: "#4a3517"}, {background: "transparent"}], 500); else if (a !== e.offsetTop) e.animate([{transform: `translateY(${a - e.offsetTop}px)`}, {transform: "none"}], {duration: 260, easing: "cubic-bezier(.3,.8,.3,1)"}); });
  }
  function panel(x) {
    if (x.kind === "table") return el("table", {className: "tab"}, el("tr", {}, ...x.columns.map(c => el("th", {}, c))), ...x.rows.map(r => el("tr", {}, ...r.map(c => el("td", {}, c)))));
    if (x.kind === "chain") {
      const at = x.rows.findIndex(r => r[2] > x.spot), cell = (v, c) => el("td", {className: c || ""}, v ? fmt.money(v) : ""), own = n => el("td", {className: "own" + (n > 0 ? " buy" : n < 0 ? " sell" : "")}, n ? (n > 0 ? "+" : "−") + Math.abs(n) : "");
      const owns = x.rows.some(r => r[5] || r[6]);
      return el("table", {className: "chain"}, el("tr", {}, ...[owns && el("th", {}, "Own"), el("th", {colSpan: 2}, "Calls"), el("th", {className: "strike"}, "Strike"), el("th", {colSpan: 2}, "Puts"), owns && el("th", {}, "Own")].filter(Boolean)),
        ...x.rows.map((r, i) => el("tr", {className: x.spot && i === at ? "spot" : ""}, ...[owns && own(r[5]), cell(r[0], "buy"), cell(r[1], "sell"), el("td", {className: "strike"}, fmt.money(r[2])), cell(r[3], "buy"), cell(r[4], "sell"), owns && own(r[6])].filter(Boolean))));
    }
    if (x.kind === "heat") {
      const m = Math.max(1, ...x.rows.flat().map(Math.abs));
      return el("table", {className: "heat"}, el("tr", {}, el("th", {}), ...x.across.map(c => el("th", {}, c))), ...x.rows.map((r, i) => el("tr", {}, el("th", {}, x.down[i]), ...r.map(v => { const d = el("td", {className: v < 0 ? "sell" : "buy"}, (v < 0 ? "−$" : "$") + (Math.abs(v) >= 10000 ? Math.round(Math.abs(v) / 1000) + "k" : Math.abs(v).toLocaleString("en-US"))); d.style.setProperty("--w", Math.sqrt(Math.abs(v) / m)); return d; }))));
    }
    if (x.kind === "ladder") { const d = el("div", {className: "lad"}), m = Math.max(1, ...x.bids.concat(x.asks).map(a => a[1])), k = Math.min(9, Math.max(x.bids.length, x.asks.length)); for (let i = 0; i < k; i++) for (const [s, side] of [[x.bids, "buy"], [x.asks, "sell"]]) if (s[i]) { const r = el("div", {className: side}, el("b", {}, fmt.money(s[i][0])), el("span", {}, fmt.shares(s[i][1]))); r.style.setProperty("--w", s[i][1] / m); r.style.gridRow = i + 1; d.append(r); } return d; }
    const d = el("div", {}, el("p", {className: "lkey"}, el("i", {style: "background:#ff8a1e"}), "running", el("i", {style: "background:#ff7463"}), "waiting for a lock", el("i", {style: "background:#3a342b"}), "idle"));
    x.names.forEach((nm, i) => { const cv = el("canvas", {width: x.states[i].length || 1, height: 1}), c = cv.getContext("2d"); [...x.states[i]].forEach((s, j) => { c.fillStyle = {r: "#ff8a1e", w: "#ff7463"}[s] || "#3a342b"; c.fillRect(j, 0, 1, 1); }); cv.style.imageRendering = "pixelated"; d.append(el("div", {className: "lane"}, nm, cv)); }); return d;
  }

  // ---- the graph
  const chartAt = i => { const c = (R.charts || []); let k = -1; c.forEach((x, j) => { if (x.from <= i) k = j; }); return k < 0 ? null : {...c[k], to: c[k + 1]?.from ?? R.events.length}; };
  const last = (s, c, to) => { for (let i = to; i >= c.from; i--) if (s in R.events[i].points) return R.events[i].points[s]; return null; };
  function head() { const c = chartAt(n), h = $("ghead"); $("graph").parentElement.hidden = !c; if (!c) return; h.replaceChildren(c.title, ...c.series.map((s, i) => { const v = last(s, c, part ? n : n - 1), e = el("span", {}, s + (v == null ? "" : nobody(s, v) ? ": nobody" : " " + fmt[c.unit](v))); e.style.setProperty("--c", hue(s, i, c.series)); return e; })); }
  function graph(dt) {
    const cv = $("graph"), ch = chartAt(n); if (!ch || !cv.clientWidth) return; const d = Math.min(2, devicePixelRatio || 1), W = cv.clientWidth * d | 0, H = cv.clientHeight * d | 0, key = n + "." + part + W + H; if (key === graph.key && grow >= 1) return; if (key !== graph.key) { grow = still ? 1 : 0; graph.key = key; } grow = Math.min(1, grow + dt * 5);
    if (cv.width !== W || cv.height !== H) { cv.width = W; cv.height = H; } const c = cv.getContext("2d"); c.clearRect(0, 0, W, H);
    const all = []; for (let i = ch.from; i < ch.to; i++) for (const s of ch.series) if (s in R.events[i].points && !nobody(s, R.events[i].points[s])) all.push(R.events[i].points[s]); if (!all.length) return;
    let lo = Math.min(...all), hi = Math.max(...all); const log = lo > 0 && hi / lo > 60, T = v => log ? Math.log10(v) : v; lo = T(lo); hi = T(hi); if (hi === lo) { hi += 1; lo -= 1; } const pad = (hi - lo) * .08; lo -= pad; hi += pad;
    const L = 74 * d, X = i => L + (i - ch.from + .5) / Math.max(1, ch.to - ch.from) * (W - L - 8 * d), Y = v => H - 5 * d - (T(v) - lo) / (hi - lo) * (H - 10 * d);
    c.font = `${13 * d}px "SF Mono",Menlo,monospace`; c.textAlign = "right"; c.textBaseline = "middle"; const lines = Math.max(2, Math.min(4, H / d / 24 | 0));
    const ticks = []; if (log) for (let e = Math.ceil(lo); e <= hi; e++) ticks.push(10 ** e); else { const raw = (hi - lo) / lines, p = 10 ** Math.floor(Math.log10(raw)), st = [1, 2, 5, 10].map(k => k * p).find(k => k >= raw); for (let v = Math.ceil(lo / st) * st; v <= hi; v += st) ticks.push(v); }
    for (const v of ticks) { c.fillStyle = "#2e2a24"; c.fillRect(L, Y(v), W - L, d); c.fillStyle = "#ab9c82"; c.fillText(fmt[ch.unit](v), L - 9 * d, Y(v)); }
    const to = part ? n : n - 1;
    ch.series.map((s, k) => [s, k]).reverse().forEach(([s, k]) => { c.strokeStyle = c.fillStyle = hue(s, k, ch.series); const steps = /^best (buyer|seller)$/.test(s), dots = s === "your trades" && ch.series.includes("best buyer"); c.lineWidth = (k ? 1.75 : 2.75) * d; c.lineJoin = "round"; c.beginPath(); let px = null, py; for (let i = ch.from; i <= to; i++) { const e = R.events[i]; if (!(s in e.points)) continue; if (nobody(s, e.points[s])) { if (px !== null) c.lineTo(X(i), py); px = null; continue; } let x = X(i), y = Y(e.points[s]); if (px !== null && i === to) { x = px + (x - px) * grow; y = py + (y - py) * grow; } if (dots) { c.moveTo(x + 3.5 * d, y); c.arc(x, y, 3.5 * d, 0, 7); } else if (px === null) c.moveTo(x, y); else { if (steps) c.lineTo(x, py); c.lineTo(x, y); } px = x; py = y; } dots ? c.fill() : c.stroke(); if (px !== null) { c.beginPath(); c.arc(px, py, (k ? 3 : 4.5) * d, 0, 7); c.fill(); } });
  }

  function finish() { playing = false; ended = true; draw(); on.end?.(); }
  function step() {
    if (!part) { part = 1; const e = R.events[n], v = e.points["your trades"] ?? Object.values(e.points)[0]; draw(); if (e.bad) Sound.play("wrong"); else if (e.led?.[2] === "deal") Sound.play("trade", (v - range[0]) / (range[1] - range[0] || 1)); if (e.bad && pauseAtBad && !seenBad) { seenBad = true; playing = false; draw(); on.bad?.(n); } }
    else if (n < R.events.length - 1) { n++; part = 0; draw(); if (speed < 10) Sound.play("order"); } else finish();
  }
  function seek(i, p = 1) { playing = false; n = Math.max(0, Math.min(R.events.length - 1, i)); part = p; draw(true); if (n === R.events.length - 1 && p) finish(); }
  let prev = performance.now();
  // Runs only while the market is on screen, so it costs nothing elsewhere.
  let ticking = false; const wake = () => { if (!ticking) { ticking = true; prev = performance.now(); requestAnimationFrame(tick); } };
  function tick(t) { if (!active) { ticking = false; return; } requestAnimationFrame(tick); const dt = Math.max(0, Math.min(.1, (t - prev) / 1000)); prev = t; if (!R?.events.length) return; if (playing) { at += dt * speed; let k = 0; while (at > .8 && playing && k++ < 4) { at -= .8; step(); } } graph(dt * speed); }
  return {load, seek, settle() { follow(); }, set on(h) { on = h; }, set active(v) { active = v; graph.key = ""; if (v) wake(); if (v && R) { lastInside = ""; draw(true); } }, set speed(v) { speed = v; }, get speed() { return speed; }, set still(v) { still = v; }, set pauseAtBad(v) { pauseAtBad = v; },
    toggle() { if (!playing && n === R.events.length - 1 && part) { n = 0; part = 0; ended = false; draw(true); } playing = !playing; if (playing) { seenBad = R.events[n]?.bad && part ? true : seenBad; } at = .5; draw(); },
    next() { playing = false; if (part) { if (n < R.events.length - 1) { n++; part = 1; draw(); } else finish(); } else { part = 1; draw(); } }, prev() { seek(part ? n - 1 : n - 1, 1); }, end() { seek(R.events.length - 1, 1); }, firstBad: () => R?.events.findIndex(e => e.bad) ?? -1, get at() { return n; }, get result() { return R; }, fmt};
})();
