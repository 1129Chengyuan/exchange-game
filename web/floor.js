"use strict";
/** The firm: a map of the player's classes as stations, and the playback of one station's day. The server records the day; see docs/floor.md. */
const Floor = (() => {
  const C = {plain: "#f0e6d4", buy: "#54d99a", sell: "#ffb23e", deal: "#fff3df", bad: "#ff7463", fact: "#74cfe6", dim: "#ab9c82", hot: "#ff8a1e", line: "#3a342b", faint: "#7d725f", panel: "#1b1917"}, UI = '"Helvetica Neue",Arial,sans-serif', NUM = '"DIN Condensed","Avenir Next Condensed","Arial Narrow",sans-serif';
  const DAYS = ["Monday", "Tuesday", "Wednesday", "Thursday", "Friday"], color = t => getComputedStyle(document.body).getPropertyValue("--" + t).trim() || C[t] || C.plain;
  const usd = v => (Math.round(v) < 0 ? "−$" : "$") + Math.round(Math.abs(v)).toLocaleString("en-US");

  const short = v => Math.abs(v) < 10000 ? usd(v) : usd(v / 1000) + "k";

  // ---------------------------------------------------------------- the map
  // Where each station sits, in parts of the map's width and height, and the lines between them.
  const AT = {jobs: [.09, .5], 7: [.24, .5], 5: [.41, .5], 6: [.575, .5], 4: [.74, .5], 1: [.905, .5], 2: [.66, .82], 3: [.41, .17], daily: [.09, .82], 8: [.905, .17]};
  const LINES = [["jobs", 7], [7, 5], [5, 6], [6, 4], [4, 1], [1, 2, "under"], [2, 5, "under"], [3, 5]];
  // What travels on the lines that leave the main route: words, place, and which side of the place they start from.
  const NOTES = [["live prices", .41, .405, 14, "start", 5], ["what was traded", .79, .82, 0, "middle", -14], ["what we own now", .53, .82, 0, "middle", -14], ["all of it at once", .905, .17, 0, "middle", -42]];
  /** Hardest day beaten at a station, 0 to 5. A day counts once every day before it is beaten. */
  const beaten = s => { let n = 0; while (s && s.best[n + 1] > 0) n++; return n; };
  const makes = s => { const n = beaten(s); return n ? s.best[n] : 0; };
  function drawLines(box, lit, dots, still) {
    const w = box.clientWidth, h = box.clientHeight, svg = box.querySelector("svg"), P = k => [AT[k][0] * w, AT[k][1] * h], ns = "http://www.w3.org/2000/svg"; svg.setAttribute("viewBox", `0 0 ${w} ${h}`); svg.replaceChildren();
    for (const [a, b, how] of LINES) {
      const [x1, y1] = P(a), [x2, y2] = P(b), path = document.createElementNS(ns, "path"), dy = Math.abs(y2 - y1); let d;
      if (how === "under") d = y2 > y1 ? `M${x1} ${y1}L${x1} ${y2 - 24}Q${x1} ${y2} ${x1 - 24} ${y2}L${x2} ${y2}` : `M${x1} ${y1}L${x2 + 24} ${y1}Q${x2} ${y1} ${x2} ${y1 - 24}L${x2} ${y2}`; else d = `M${x1} ${y1}L${x2} ${y2}`;
      // An arrow halfway shows which way things move.
      const on = lit(a) && lit(b), arrow = document.createElementNS(ns, "path"), [ax, ay, turn] = how !== "under" ? y1 === y2 ? [(x1 + x2) / 2, y1, 0] : [x1, y1 + (y2 - y1) * .712, 90] : y2 > y1 ? [x1, y1 + dy * .62, 90] : [x2, y2 + dy * .62, -90]; arrow.setAttribute("d", "M-4 -7L4 0L-4 7"); arrow.setAttribute("transform", `translate(${ax} ${ay}) rotate(${turn})`); arrow.setAttribute("class", "way" + (on ? " on" : ""));
      path.setAttribute("d", d); path.setAttribute("class", on ? "on" : ""); svg.append(path, arrow);
      // Traffic: one square for every day of the week this station has beaten.
      const n = on && !still ? dots(a) : 0; for (let i = 0; i < n; i++) { const r = document.createElementNS(ns, "rect"), m = document.createElementNS(ns, "animateMotion"); r.setAttribute("width", 7); r.setAttribute("height", 7); r.setAttribute("x", -3.5); r.setAttribute("y", -3.5); m.setAttribute("dur", "4s"); m.setAttribute("begin", `${-i * 4 / n}s`); m.setAttribute("repeatCount", "indefinite"); m.setAttribute("path", d); r.append(m); svg.append(r); }
    }
    for (const [words, x, y, dx, anchor, dy = 0] of NOTES) { const t = document.createElementNS(ns, "text"); t.textContent = words; t.setAttribute("x", x * w + dx); t.setAttribute("y", y * h + dy); t.setAttribute("text-anchor", anchor); svg.append(t); }
  }

  // ---------------------------------------------------------------- one day
  let R = null, t = 0, on = false, over = false, speed = 1, shake = 0, lo = 0, hi = 1, rows, shown = 0, spent = 0, wallAt = -1, done = () => {}, changed = () => {}, active = false, keys = {};
  const last = (list, x, at = i => list[i]) => { let a = 0, b = list.length; while (a < b) { const m = a + b >> 1; at(m) <= x ? a = m + 1 : b = m; } return a - 1; };
  function load(r) {
    R = r; r.limits ||= []; r.scores ||= []; for (const k of ["money", "dots", "progress"]) r[k].sort((a, b) => a[0] - b[0]); for (const k of ["wall", "marks", "scores", "tables"]) r[k].sort((a, b) => a.t - b.t);
    r.why = [...new Set(r.money.map(m => m[2]))]; r.lines.forEach(l => { l.n = l.points.length / 2; }); replay();
  }
  function replay() { t = 0; over = false; on = true; shake = 0; shown = 0; spent = 0; wallAt = -1; keys = {}; Views.reset(); const first = R.lines.flatMap(l => l.n ? [l.points[1]] : []); lo = Math.min(...first, Infinity); hi = Math.max(...first, -Infinity); if (!isFinite(lo)) { lo = 0; hi = 1; } const c = R.client; $("fwant").textContent = c.want || ""; $("fdeal").textContent = c.deal || ""; words(true); changed(); }
  const valueAt = (l, x) => { const i = last(l.points, x, k => l.points[k * 2]); return i; };
  const upto = (l, x) => { let a = 0, b = l.n; while (a < b) { const m = a + b >> 1; l.points[m * 2] <= x ? a = m + 1 : b = m; } return a; };
  function board(id) { const cv = $(id), d = Math.min(2, devicePixelRatio || 1), w = cv.clientWidth, h = cv.clientHeight, g = cv.getContext("2d"); if (cv.width !== (w * d | 0) || cv.height !== (h * d | 0)) { cv.width = w * d; cv.height = h * d; } g.setTransform(d, 0, 0, d, 0, 0); g.clearRect(0, 0, w, h); g.lineJoin = "round"; g.textBaseline = "middle"; return [g, w, h]; }
  const nice = span => { const p = 10 ** Math.floor(Math.log10(span / 4)); return [1, 2, 5, 10].map(k => k * p).find(s => span / s <= 5) || p * 10; };

  let spots = {};
  function chart() {
    const [g, w, h] = board("fchart"), fm = Market.fmt[R.chart.unit || "number"], f = v => fm(Math.abs(v) < 1e-9 ? 0 : v), B = 14, right = 118; let T = 46; if (!R.lines.length) return;
    let a = Infinity, b = -Infinity; const n = R.lines.map(l => upto(l, t)); R.lines.forEach((l, k) => { for (let i = 0; i < n[k]; i++) { const v = l.points[i * 2 + 1]; if (v < a) a = v; if (v > b) b = v; } }); for (const d of R.dots) { if (d[0] > t) break; a = Math.min(a, d[1], d[2]); b = Math.max(b, d[1], d[2]); } for (const m of R.limits) { a = Math.min(a, m.value); b = Math.max(b, m.value); }
    if (!isFinite(a)) { a = lo; b = hi; } const pad = Math.max((b - a) * .12, Math.abs(b) * .002, .5), ease = on ? .1 : 1; lo += (a - pad - lo) * ease; hi += (b + pad - hi) * ease; if (hi <= lo) hi = lo + 1;
    g.font = `15px ${UI}`; const st = nice(hi - lo), ticks = []; for (let v = Math.ceil(lo / st) * st; v < hi; v += st) ticks.push(v); const L = Math.max(46, ...ticks.map(v => g.measureText(f(v)).width)) + 22, X = x => L + x / R.end * (w - L - right);
    // Labels that would touch go on lower rows, and the graph starts below them.
    const ends = [], tagsAt = R.marks.map(m => { g.font = `500 15px ${UI}`; const W = g.measureText(m.text).width, x = X(m.t), flip = x + W + 20 > w, from = flip ? x - W - 12 : x; let row = 0; while (ends[row] > from) row++; ends[row] = (flip ? x : x + W) + 16; return {m, flip, y: 50 + row * 20}; }); if (ends.length) T = 58 + ends.length * 20;
    g.font = `15px ${UI}`; const Y = v => h - B - (v - lo) / (hi - lo) * (h - T - B);
    g.textAlign = "right"; for (const v of ticks) { g.fillStyle = "#2a2621"; g.fillRect(L, Y(v), w - L - right, 1); g.fillStyle = C.dim; g.fillText(f(v), L - 10, Y(v)); }
    const pts = R.lines.map((l, k) => { const p = []; for (let i = 0; i < n[k]; i++) { const x = X(l.points[i * 2]), y = Y(l.points[i * 2 + 1]); if (i) p.push([x, p[p.length - 1][1]]); p.push([x, y]); } if (p.length) p.push([X(t), p[p.length - 1][1]]); return p; });
    if (R.chart.fill && pts[0]?.length && pts[1]?.length) { g.beginPath(); pts[0].forEach(q => g.lineTo(...q)); for (let i = pts[1].length - 1; i >= 0; i--) g.lineTo(...pts[1][i]); g.globalAlpha = .2; g.fillStyle = color("bad"); g.fill(); g.globalAlpha = 1; }
    const seen = tagsAt.filter(q => q.m.t <= t); for (const q of seen) { g.fillStyle = color(q.m.tone); g.fillRect(X(q.m.t), q.y - 9, 1.5, h - B - q.y + 9); }
    g.font = `500 15px ${UI}`; g.lineWidth = 6; g.strokeStyle = C.panel; for (const q of seen) { g.textAlign = q.flip ? "right" : "left"; const x = X(q.m.t) + (q.flip ? -8 : 9); g.strokeText(q.m.text, x, q.y); g.fillStyle = color(q.m.tone); g.fillText(q.m.text, x, q.y); }
    for (const d of R.dots) { if (d[0] > t) break; const x = X(d[0]), c = color(d[3]); if (d[1] !== d[2]) { g.strokeStyle = c; g.lineWidth = 2; g.beginPath(); g.moveTo(x, Y(d[1])); g.lineTo(x, Y(d[2])); g.stroke(); } g.fillStyle = c; g.beginPath(); g.arc(x, Y(d[2]), 4, 0, 7); g.fill(); }
    const col = l => l.tone === "buy" || l.tone === "plain" ? l.tone === "plain" ? C.plain : C.hot : color(l.tone), tags = [];
    // Limits never move, so they're there from the start, right across, like the lines behind the graph.
    for (const m of R.limits) { g.globalAlpha = .8; g.fillStyle = color(m.tone); g.fillRect(L, Y(m.value) - .75, w - L - right, 1.5); g.globalAlpha = 1; }
    // The same day the last time it was run, so a change in the code can be seen.
    const ghost = R.before?.lines?.[0]; if (ghost && R.lines[0]) { const m = upto(ghost, t); g.save(); g.beginPath(); g.rect(L, T - 8, w - L - right, h - B - T + 8); g.clip(); g.beginPath(); let x = 0, y = 0; for (let i = 0; i < m; i++) { x = X(ghost.points[i * 2]); y = Y(ghost.points[i * 2 + 1]); g.lineTo(x, y); } g.strokeStyle = C.dim; g.setLineDash([5, 5]); g.lineWidth = 1.75; g.stroke(); g.restore(); let j = m - 1; while (j > 0 && Y(ghost.points[j * 2 + 1]) < (T + h) / 2) j--; if (m > 40 && j > 0) { g.font = `14px ${UI}`; g.textAlign = j < m - 1 ? "left" : "right"; g.fillStyle = C.dim; g.fillText("last time", X(ghost.points[j * 2]) + (j < m - 1 ? 14 : -4), Y(ghost.points[j * 2 + 1]) + (j < m - 1 ? 16 : -14)); } }
    pts.forEach((p, k) => { if (!p.length) return; g.beginPath(); p.forEach(q => g.lineTo(...q)); g.strokeStyle = col(R.lines[k]); g.lineWidth = 2.5; g.stroke(); tags.push({y: p[p.length - 1][1], v: R.lines[k].points[(n[k] - 1) * 2 + 1], l: R.lines[k]}); });
    // A limit's label stays at the right edge. Labels only make room for each other where they would touch.
    const edge = w - right + 9, put = X(t) + 9; for (const q of tags) q.x = put; for (const m of R.limits) tags.push({y: Y(m.value), x: edge, v: m.value, l: m, still: true});
    const near = put + 100 > edge, sets = near ? [tags] : [tags.filter(q => q.still), tags.filter(q => !q.still)];
    for (const s of sets) { s.sort((x, y) => x.y - y.y); s.forEach((q, i) => { q.y = Math.max(q.y, i ? s[i - 1].y + 42 : T); }); for (let i = s.length - 1, m = h - 30; i >= 0; i--) { s[i].y = Math.min(s[i].y, m); m = s[i].y - 42; } }
    g.textAlign = "left"; spots = {}; for (const q of tags) { const c = q.still ? color(q.l.tone) : col(q.l); g.font = `14px ${UI}`; spots[q.l.name] = [q.x, q.y, Math.max(70, g.measureText(q.l.name).width)]; g.fillStyle = c; g.font = `700 24px ${NUM}`; g.fillText(f(q.v), q.x, q.y); g.font = `14px ${UI}`; g.fillStyle = C.dim; g.fillText(q.l.name, q.x, q.y + 18); }
    g.font = `500 16px ${UI}`; g.fillStyle = C.plain; g.fillText(R.chart.title || "", 20, 22);
  }
  /** Things fall in from the left and pile up in front of the class until it has dealt with them. */
  function pipes(dt) {
    const [g, w, h] = board("fpipe"), Q = R.queues; if (!Q.length) return; const H = h / Q.length, few = Q.length === 1; shake = Math.max(0, shake - dt * 4);
    Q.forEach((q, k) => {
      const y0 = k * H, bw = few ? 132 : 104, bh = Math.min(few ? 92 : 58, H - 16), gate = w - bw - (few ? 116 : 70), top = y0 + (few ? 52 : 6), rise = H - (few ? 64 : 14), left = few ? 20 : Math.min(260, w * .3), mid = y0 + (few ? H * .55 : H / 2);
      const waiting = [], coming = [], leaving = []; let gone = 0; for (let i = 0; i < q.in.length && q.in[i] <= t; i++) { const o = q.out[i]; if (o > t) waiting.push(i); else { gone++; if (t - q.in[i] < .35) coming.push(i); if (t - o < .5) leaving.push(i); } }
      const W = waiting.length, room = gate - 30 - left, size = Math.max(3, Math.min(few ? 12 : 10, Math.sqrt(room * rise / Math.max(1, W)) * .94)), per = Math.max(1, Math.floor(rise / size)), full = Math.min(1, W * size * size / (room * rise) * 2.2), heavy = W > 14 && !R.calm;
      if (heavy) { g.globalAlpha = .05 + .13 * full; g.fillStyle = color("bad"); g.fillRect(0, y0, w, H - (few ? 0 : 3)); g.globalAlpha = 1; }
      g.textAlign = "left"; g.font = `500 16px ${UI}`; g.fillStyle = C.plain; const label = () => { const x = few ? 20 : 16, y = few ? y0 + 24 : mid - 8; g.fillText(q.title, x, y); const tw = few ? g.measureText(q.title).width + 34 : 16; g.font = `700 ${few ? 32 : 26}px ${NUM}`; g.fillStyle = heavy ? color("bad") : C.dim; g.fillText(W.toLocaleString("en-US") + (few ? "" : " waiting"), tw, few ? y + 1 : mid + 16); }; label();
      const tone = i => q.tones ? q.tones[i] === "plain" ? "#a8703a" : color(q.tones[i]) : "#a8703a";
      waiting.forEach((i, j) => { const age = t - q.in[i], c = j / per | 0, x1 = gate - 26 - size - c * size, y1 = top + rise - (j % per + 1) * size, f = Market.still ? 1 : Math.min(1, age / .35), e = 1 - (1 - f) ** 3; g.fillStyle = tone(i); g.fillRect(left + (x1 - left) * e, y1 * e + mid * (1 - e), size - 1.5, size - 1.5); });
      if (!Market.still) for (const i of coming) { const f = (t - q.in[i]) / .35; g.fillStyle = tone(i); g.fillRect(left + f * (gate - 20 - left), mid + Math.sin(i * 2.4) * Math.min(22, rise / 4) * (1 - f), 8, 8); }
      g.save(); g.translate(shake * 5 * Math.sin(t * 90), 0); g.fillStyle = "#262320"; g.strokeStyle = heavy ? color("bad") : C.plain; g.lineWidth = few ? 4 : 3; g.beginPath(); g.roundRect(gate, mid - bh / 2, bw, bh, 12); g.fill(); g.stroke(); g.textAlign = "center"; g.fillStyle = C.plain; g.font = `500 ${few ? 18 : 15}px ${UI}`; g.fillText(q.box, gate + bw / 2, mid - 9, bw - 12); g.font = `14px ${UI}`; g.fillStyle = C.dim; g.fillText(gone.toLocaleString("en-US") + " done", gate + bw / 2, mid + 13); g.restore();
      g.fillStyle = C.line; g.fillRect(gate + bw + 4, mid - 2.5, w - gate - bw, 5); g.fillStyle = C.hot; for (const i of leaving) { const f = (t - q.out[i]) / .5; g.fillRect(gate + bw + 6 + f * (w - gate - bw), mid - 4, 8, 8); }
      if (!few && k) { g.fillStyle = "#121110"; g.fillRect(0, y0 - 3, w, 3); }
    });
  }
  /** The lower half: this station's own picture if it has one, otherwise its queues. */
  function lower(dt) { if (!R.view) return pipes(dt); const [g, w, h] = board("fpipe"); shake = Math.max(0, shake - dt * 4); g.save(); g.translate(shake * 4 * Math.sin(t * 90), 0); Views[R.view.kind]({g, w, h, t, dt, R, V: R.view, C, UI, NUM, color, on}); g.restore(); }
  /** Goes to the moment just after the next or previous thing worth looking at, and stops there. */
  function step(way) { const at = R.view?.orders?.map(o => Array.isArray(o) ? o[0] + .02 : o.t + (R.view.kind === "split" ? .8 : .02)); if (!at) return; on = false; const k = way > 0 ? at.findIndex(x => x > t + .01) : at.findLastIndex(x => x < t - .01); t = k < 0 ? way > 0 ? R.end - .01 : at[0] : at[k]; over = false; wallAt = -1; shake = 0; Views.reset(); words(true); changed(); }
  const set = (id, k, fn) => { if (keys[id] !== k) { keys[id] = k; fn($(id)); } };
  function words(now) {
    const p = R.progress[last(R.progress, t, i => R.progress[i][0])]; set("fgot", (p?.[2] || "") + p?.[1], e => { e.textContent = p?.[2] || ""; $("fbar").style.width = Math.min(100, (p?.[1] || 0) * 100) + "%"; }); $("fbar").parentElement.hidden = !R.progress.length;
    const now2 = new Map(); for (const x of R.scores) { if (x.t > t) break; now2.set(x.title, x); }
    [["fleft", "div"], ["flong", "b"]].forEach(([id, tag], i) => { const x = [...now2.values()][i]; $(id).hidden = !x; if (x) set(id, x.title + x.text + x.tone, e => { e.querySelector("h2").textContent = x.title; const b = e.querySelector(tag); b.textContent = x.text; b.style.color = x.tone === "plain" ? "" : color(x.tone); }); });
    const T = new Map(); for (const x of R.tables) { if (x.t > t) break; T.set(x.title, x); } set("ftables", [...T.values()].map(x => R.tables.indexOf(x)).join(), e => e.replaceChildren(...[...T.values()].map(x => el("div", {}, el("h2", {}, x.title), el("table", {}, x.rows.map(r => el("tr", {}, r.map(c => el("td", {}, c)))))))));
    const wl = last(R.wall, t, i => R.wall[i].t); if (wl >= 0 && wl !== wallAt) { wallAt = wl; const x = R.wall[wl]; Led.text(x.left, /[$]/.test(x.right) ? "" : x.right, x.tone); }
  }
  function sounds(from) { for (const m of R.money) if (m[0] > from && m[0] <= t) { if (m[1] < -50) { shake = 1; Sound.play("wrong"); } else if (m[1] > 0) Sound.play("trade", ((t / R.end) * .8)); } for (const m of R.marks) if (m.t > from && m.t <= t) { m.tone === "bad" ? (shake = 1, Sound.play("error")) : Sound.play("pass"); } }
  let prev = performance.now();
  function frame(n) { if (!active) { ticking = false; return; } requestAnimationFrame(frame); const dt = Math.max(0, Math.min(.05, (n - prev) / 1000)); prev = n; if (!R) return; if (on) { const was = t; t = Math.min(R.end, t + dt * speed); sounds(was); if (t >= R.end) finish(); } chart(); lower(dt); words(); }
  // Runs only while the floor is on screen.
  let ticking = false; const wake = () => { if (!ticking) { ticking = true; prev = performance.now(); requestAnimationFrame(frame); } };
  function finish() { on = false; if (over) return; over = true; t = R.end; words(true); changed(); done(R); }
  return {spot(name) { const c = $("fchart").getBoundingClientRect(), s = spots[name]; return s && {left: c.left + s[0] - 4, top: c.top + s[1] - 14, width: s[2] + 8, height: 42}; }, step, AT, DAYS, usd, short, beaten, makes, drawLines, load, replay, finish, toggle() { if (over) replay(); else { on = !on; changed(); } }, pause() { on = false; }, get on() { return on; }, get over() { return over; }, get result() { return R; }, get speed() { return speed; }, set speed(v) { speed = v; }, set active(v) { active = v; if (v) wake(); }, set done(f) { done = f; }, set changed(f) { changed = f; }, get time() { return t; }};
})();
