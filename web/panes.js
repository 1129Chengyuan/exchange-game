"use strict";
/** Panels the player can resize and move. Drag a gap to resize, drag a panel's dots to move it. A layout is a tree of rows and columns; the
    panels never move in the page itself, only their positions change, so nothing inside them restarts or loses its scroll place. */
const Panes = (() => {
  const GAP = 12, spaces = {}, make = (cls, p = {}) => Object.assign(document.createElement("div"), {className: cls}, p);
  let store = {}, keep = () => {};
  const copy = x => JSON.parse(JSON.stringify(x)), leaves = n => typeof n === "string" ? [n] : n.of.flatMap(leaves);
  const good = n => typeof n === "string" || !!n && ["row", "col"].includes(n.dir) && Array.isArray(n.of) && n.of.length > 1 && n.size?.length === n.of.length && n.size.every(v => v > 0 && v < 1e6) && n.of.every(good);
  const visible = (s, n) => typeof n === "string" ? !s.parts[n].el.hidden : n.of.some(c => visible(s, c));
  /** The least room a part of the tree needs, along x or y. */
  function least(s, n, x) {
    if (typeof n === "string") return s.parts[n].min[x ? 0 : 1]; const v = n.of.filter(c => visible(s, c)).map(c => least(s, c, x));
    return (n.dir === "row") === x ? v.reduce((a, b) => a + b, GAP * (v.length - 1)) : Math.max(0, ...v);
  }
  /** Shares the room out by size, but gives no part less than it needs unless there isn't enough for all. */
  function share(room, size, min) {
    const need = min.reduce((a, b) => a + b, 0); if (need >= room) return min.map(m => m / need * room); const out = Array(size.length).fill(0), free = new Set(size.keys());
    for (;;) { const left = room - out.reduce((a, b) => a + b, 0), sum = [...free].reduce((a, i) => a + size[i], 0), low = [...free].filter(i => size[i] / sum * left < min[i]); if (!low.length) { for (const i of free) out[i] = size[i] / sum * left; return out; } for (const i of low) { out[i] = min[i]; free.delete(i); } }
  }
  function lay(s) {
    const W = s.box.clientWidth, H = s.box.clientHeight; if (!W || !H) return; const bars = [];
    (function place(n, x, y, w, h) {
      if (typeof n === "string") { const p = s.parts[n], r = p.rect = [x, y, w, h].map(Math.round); Object.assign(p.el.style, {position: "absolute", left: r[0] + "px", top: r[1] + "px", width: r[2] + "px", height: r[3] + "px"}); Object.assign(p.grip.style, {left: r[0] + "px", top: r[1] + "px"}); return; }
      const row = n.dir === "row", on = n.of.map((_, i) => i).filter(i => visible(s, n.of[i])), px = share((row ? w : h) - GAP * (on.length - 1), on.map(i => n.size[i]), on.map(i => least(s, n.of[i], row))); let at = row ? x : y;
      on.forEach((i, k) => { row ? place(n.of[i], at, y, px[k], h) : place(n.of[i], x, at, w, px[k]); at += px[k]; if (k < on.length - 1) { bars.push({n, on, px, k, row, r: row ? [at, y, GAP, h] : [x, at, w, GAP]}); at += GAP; } });
    })(s.tree, 0, 0, W, H);
    for (const p of Object.values(s.parts)) p.grip.hidden = p.el.hidden || !p.name;
    while (s.bars.length < bars.length) s.bars.push(divider(s)); s.bars.forEach((b, i) => { const d = b.info = bars[i]; b.hidden = !d; if (!d) return; b.className = "divider " + d.n.dir; Object.assign(b.style, {left: d.r[0] + "px", top: d.r[1] + "px", width: d.r[2] + "px", height: d.r[3] + "px"}); b.setAttribute("aria-orientation", d.row ? "vertical" : "horizontal"); b.setAttribute("aria-valuenow", Math.round(d.px[d.k] / (d.px[d.k] + d.px[d.k + 1]) * 100)); });
    s.changed?.();
  }
  /** Moves the divider so the part before it is `want` pixels. */
  function size(s, d, want) {
    const {n, on, px, k} = d, both = px[k] + px[k + 1], a = least(s, n.of[on[k]], d.row), b = least(s, n.of[on[k + 1]], d.row); if (a + b > both) return; want = Math.max(a, Math.min(both - b, want));
    const now = [...px]; now[k] = want; now[k + 1] = both - want; const sum = on.reduce((t, i) => t + n.size[i], 0), all = now.reduce((t, v) => t + v, 0); on.forEach((i, j) => { n.size[i] = now[j] / all * sum; }); lay(s);
  }
  function drag(e, look, move, end) {
    const t = e.currentTarget, stop = ok => { t.removeEventListener("pointermove", go); t.removeEventListener("pointerup", up); t.removeEventListener("pointercancel", no); removeEventListener("keydown", esc, true); document.body.classList.remove("dragging"); document.body.style.cursor = ""; end(ok); }, go = m => move(m), up = () => stop(true), no = () => stop(false), esc = k => { if (k.key === "Escape") { k.preventDefault(); k.stopPropagation(); stop(false); } };
    e.preventDefault(); t.setPointerCapture(e.pointerId); document.body.classList.add("dragging"); document.body.style.cursor = look; t.addEventListener("pointermove", go); t.addEventListener("pointerup", up); t.addEventListener("pointercancel", no); addEventListener("keydown", esc, true);
  }
  function divider(s) {
    const b = make("divider", {tabIndex: 0, title: "Drag to resize. Double-click to make both sides equal."}); b.setAttribute("role", "separator"); b.setAttribute("aria-label", "Resize"); s.box.append(b);
    b.onpointerdown = e => { if (e.button) return; const d = b.info, from = d.row ? e.clientX : e.clientY, px = d.px[d.k], was = copy(s.tree); drag(e, d.row ? "col-resize" : "row-resize", m => size(s, b.info, px + (b.info.row ? m.clientX : m.clientY) - from), ok => { if (!ok) { s.tree = was; lay(s); } save(s); }); };
    b.ondblclick = () => { const d = b.info; size(s, d, (d.px[d.k] + d.px[d.k + 1]) / 2); save(s); };
    b.onkeydown = e => { const d = b.info, way = {ArrowLeft: d.row && -1, ArrowRight: d.row && 1, ArrowUp: !d.row && -1, ArrowDown: !d.row && 1}[e.key]; if (!way) return; e.preventDefault(); e.stopPropagation(); size(s, d, d.px[d.k] + way * 24); save(s); };
    return b;
  }
  /** Takes a panel out of the tree. A row or column left with one part becomes that part. */
  function without(n, id) {
    if (typeof n === "string") return n === id ? null : n; const kids = n.of.map((c, i) => [without(c, id), n.size[i]]).filter(k => k[0]);
    return !kids.length ? null : kids.length === 1 ? kids[0][0] : {dir: n.dir, of: kids.map(k => k[0]), size: kids.map(k => k[1])};
  }
  /** Puts a panel at one side of another, which gives it half its room. */
  function beside(n, to, id, side) {
    const dir = side === "left" || side === "right" ? "row" : "col", first = side === "left" || side === "top"; if (n === to) return {dir, of: first ? [id, to] : [to, id], size: [1, 1]}; if (typeof n === "string") return n;
    const i = n.of.indexOf(to); if (i < 0 || n.dir !== dir) return {...n, of: n.of.map(c => beside(c, to, id, side))}; const of = [...n.of], size = [...n.size], half = size[i] / 2; size[i] = half; of.splice(first ? i : i + 1, 0, id); size.splice(i, 0, half); return {dir, of, size};
  }
  const swap = (n, a, b) => typeof n === "string" ? n === a ? b : n === b ? a : n : {...n, of: n.of.map(c => swap(c, a, b))};
  function grip(s, id) {
    const g = make("grip", {title: `Drag to move ${s.parts[id].name}. Drop it on the middle of another panel to swap them, or at an edge to put it there.`}); g.setAttribute("aria-hidden", "true"); s.box.append(g);
    g.onpointerdown = e => { if (e.button) return; const b = s.box.getBoundingClientRect(), mark = make("drop"); let to = null, side = ""; s.box.append(mark); s.parts[id].el.classList.add("moving");
      drag(e, "grabbing", m => { const x = m.clientX - b.left, y = m.clientY - b.top; to = Object.keys(s.parts).find(k => { const p = s.parts[k], [a, c, w, h] = p.rect || []; return k !== id && !p.el.hidden && x >= a && x < a + w && y >= c && y < c + h; }) || null; mark.hidden = !to; if (!to) return;
        const [a, c, w, h] = s.parts[to].rect, u = (x - a) / w, v = (y - c) / h, near = [["left", u], ["right", 1 - u], ["top", v], ["bottom", 1 - v]].sort((p, q) => p[1] - q[1])[0]; side = near[1] < .27 ? near[0] : "middle"; const across = side === "left" || side === "right", down = side === "top" || side === "bottom";
        Object.assign(mark.style, {left: a + (side === "right" ? w / 2 : 0) + "px", top: c + (side === "bottom" ? h / 2 : 0) + "px", width: (across ? w / 2 : w) + "px", height: (down ? h / 2 : h) + "px"}); mark.replaceChildren(...(side === "middle" ? [Object.assign(document.createElement("b"), {textContent: "Swap"})] : []));
      }, ok => { mark.remove(); s.parts[id].el.classList.remove("moving"); if (!ok || !to) return; s.tree = side === "middle" ? swap(s.tree, id, to) : beside(without(s.tree, id), to, id, side); lay(s); save(s); }); };
    return g;
  }
  function save(s) { store[s.id] = s.tree; keep(store); }
  return {
    /** parts: name -> [element, words for it, [least width, least height]]. A part without words can be resized but not moved. tree is the layout to begin with. */
    add(id, box, parts, tree, changed) {
      const s = spaces[id] = {id, box, tree, first: copy(tree), changed, bars: [], parts: Object.fromEntries(Object.entries(parts).map(([k, [el, name, min]]) => [k, {el, name, min}]))}; box.classList.add("panes"); for (const k in s.parts) s.parts[k].grip = grip(s, k); new ResizeObserver(() => lay(s)).observe(box); lay(s);
    },
    /** Uses the player's saved layouts. One that no longer fits the panels is ignored. */
    load(saved, fn) { store = saved && typeof saved === "object" ? saved : {}; keep = fn; for (const s of Object.values(spaces)) { const t = store[s.id]; s.tree = good(t) && leaves(t).sort().join() === Object.keys(s.parts).sort().join() ? t : copy(s.first); lay(s); } },
    /** Call after showing or hiding a panel. */
    lay: id => lay(spaces[id]), reset() { store = {}; for (const s of Object.values(spaces)) { s.tree = copy(s.first); lay(s); } keep(store); }, tree: id => copy(spaces[id].tree),
  };
})();
