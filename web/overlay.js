"use strict";
/** Handwritten notes over the real screen. Each one points at something with a drawn arrow, and they come one at a time. */
const Notes = (() => {
  const NS = "http://www.w3.org/2000/svg", make = (tag, at) => { const e = document.createElementNS(NS, tag); for (const k in at) e.setAttribute(k, at[k]); return e; };
  let root = null, svg, holes, list = [], taken = [], shown = 0, over = () => {}, still = false;
  const box = n => { const t = typeof n.at === "function" ? n.at() : document.querySelector(n.at)?.getBoundingClientRect(); return t && {left: t.left, top: t.top, width: t.width, height: t.height}; };
  /** Panels can be moved, so a note goes to the free spot nearest to where it would like to be. */
  function settle(p) {
    const w = p.offsetWidth, h = p.offsetHeight, x0 = p.offsetLeft, y0 = p.offsetTop, ahead = list.slice(shown).map(box).filter(Boolean).map(t => ({left: t.left, top: t.top, right: t.left + t.width, bottom: t.top + t.height})); let best = null;
    for (const all of [[...taken, ...ahead], taken]) { for (let y = 20; y < innerHeight - h - 100; y += 10) for (let x = 20; x <= innerWidth - w - 20; x += 10) { const far = Math.hypot(x - x0, y - y0); if ((!best || far < best[0]) && !all.some(r => x < r.right + 14 && x + w > r.left - 14 && y < r.bottom + 24 && y + h > r.top - 24)) best = [far, x, y]; } if (best) break; }
    if (best) { p.style.left = best[1] + "px"; p.style.top = best[2] + "px"; }
  }
  function draw(path, ms, wait) { svg.append(path); if (still) return; const l = path.getTotalLength(); path.style.strokeDasharray = l; path.animate([{strokeDashoffset: l}, {strokeDashoffset: 0}], {duration: ms, delay: wait, easing: "ease-in-out", fill: "backwards"}); }
  function next() {
    const n = list[shown++]; if (!n) { close(); return; } const t = box(n); if (!t) { next(); return; }
    const pad = n.pad ?? 8; holes.append(make("rect", {x: t.left - pad, y: t.top - pad, width: t.width + pad * 2, height: t.height + pad * 2, rx: 10, fill: "#000"}));
    const p = document.createElement("p"); p.textContent = n.say; p.style.left = Math.min(n.x * innerWidth, innerWidth - 330) + "px"; p.style.top = n.y * innerHeight + "px"; root.append(p); taken.push({left: t.left - pad, top: t.top - pad, right: t.left + t.width + pad, bottom: t.top + t.height + pad}); settle(p); const r = p.getBoundingClientRect(); taken.push(r);
    if (!still) p.animate([{clipPath: "inset(-10px 100% -10px 0)"}, {clipPath: "inset(-10px -10px -10px 0)"}], {duration: 260 + n.say.length * 9, easing: "linear"});
    // The arrow leaves the text on the side that faces the target, and ends just before it.
    const cx = t.left + t.width / 2, cy = t.top + t.height / 2, tx = r.left + r.width / 2, ty = r.top + r.height / 2, flat = Math.abs(cx - tx) / (r.width + t.width) > Math.abs(cy - ty) / (r.height + t.height);
    const a = flat ? [cx > tx ? r.right + 8 : r.left - 10, ty] : [tx, cy > ty ? r.bottom + 6 : r.top - 6], hold = (v, lo, hi) => Math.max(lo, Math.min(hi, v));
    const b = flat ? [cx > tx ? t.left - pad - 7 : t.left + t.width + pad + 7, hold(ty, t.top + 8, t.top + t.height - 8)] : [hold(tx, t.left + 14, t.left + t.width - 14), cy > ty ? t.top - pad - 7 : t.top + t.height + pad + 7];
    const dx = b[0] - a[0], dy = b[1] - a[1], bend = n.bend ?? .28, c = [a[0] + dx * .5 - dy * bend, a[1] + dy * .5 + dx * bend], turn = Math.atan2(b[1] - c[1], b[0] - c[0]), wing = d => `${b[0] - 17 * Math.cos(turn + d)} ${b[1] - 17 * Math.sin(turn + d)}`, wait = still ? 0 : 200;
    draw(make("path", {d: `M${a}Q${c} ${b}`}), 420, wait); draw(make("path", {d: `M${wing(.5)}L${b}L${wing(-.42)}`}), 180, wait + 400);
    root.querySelector("small").textContent = shown < list.length ? "click for the next one, esc to skip" : "click to start";
  }
  function keys(e) { e.stopPropagation(); e.preventDefault(); if (e.repeat) return; if (e.key === "Escape") close(); else if ([" ", "Enter", "ArrowRight"].includes(e.key)) next(); }
  let shut = 0;
  function close() { if (!root) return; shut = performance.now(); const r = root, f = over; root = null; removeEventListener("keydown", keys, true); r.style.pointerEvents = "none"; r.classList.add("gone"); setTimeout(() => r.remove(), 260); f(); }
  return {
    /** notes: {at: a selector or a function that gives a rectangle, say, x and y as parts of the screen, bend}. */
    show(notes, done = () => {}, calm = false) {
      if (root) return; list = notes; taken = []; shown = 0; over = done; still = calm; root = document.createElement("div"); root.id = "notes"; root.setAttribute("role", "dialog"); root.setAttribute("aria-live", "polite");
      svg = make("svg", {}); const mask = make("mask", {id: "holes"}); holes = make("g", {filter: "url(#soft)"}); const soft = make("filter", {id: "soft"}); soft.append(make("feGaussianBlur", {stdDeviation: 3})); mask.append(make("rect", {width: "100%", height: "100%", fill: "#fff"}), holes); svg.append(soft, mask, make("rect", {width: "100%", height: "100%", class: "dark", mask: "url(#holes)"}));
      root.append(svg, document.createElement("small")); document.body.append(root); root.onclick = next; addEventListener("keydown", keys, true); next();
    },
    get open() { return !!root; },
    /** Just closed. A second Escape meant for the notes shouldn't leave the screen behind them. */
    get justClosed() { return performance.now() - shut < 700; },
  };
})();

/** While code runs: the LED wall's light spreads over the whole screen from the button that was pressed. */
const Wave = (() => {
  const cv = document.createElement("canvas"), word = document.createElement("p"), PITCH = 20; cv.id = "wave"; word.id = "wait"; let from = [0, 0], start = 0, end = 0, on = false, still = false, timer = 0;
  function frame(now) {
    const w = cv.width, h = cv.height, c = cv.getContext("2d"), t = (now - start) / 1000, fade = Math.min(1, t / .12) * (end ? Math.max(0, 1 - (now - end) / 320) : 1); c.clearRect(0, 0, w, h);
    if (fade <= 0 && end) { on = false; cv.remove(); word.remove(); return; } c.fillStyle = `rgba(12,11,10,${.55 * fade})`; c.fillRect(0, 0, w, h);
    if (!still) for (let y = PITCH / 2; y < h; y += PITCH) for (let x = PITCH / 2; x < w; x += PITCH) {
      const d = Math.hypot(x - from[0], y - from[1]) / 1500; let v = 0; for (let k = 0; k < 3; k++) { const at = t - d - k * .95; if (at > -.05) { const q = (at % 2.85) / .2; v = Math.max(v, q < 0 ? 0 : q < .3 ? q / .3 : Math.exp(-(q - .3) * 1.1)); } }
      if (v > .03) { const s = 3 + v * 4; c.fillStyle = `rgba(255,${138 + v * 40 | 0},${30 + v * 40 | 0},${v * .75 * fade})`; c.fillRect(x - s / 2, y - s / 2, s, s); }
    }
    requestAnimationFrame(frame);
  }
  return {
    start(button, calm) { const r = button?.isConnected && button.getBoundingClientRect(); from = r && r.width ? [r.left + r.width / 2, r.top + r.height / 2] : [innerWidth / 2, innerHeight / 2]; still = calm; cv.width = innerWidth; cv.height = innerHeight; cv.style.pointerEvents = "auto"; start = performance.now(); end = 0; word.textContent = word.className = ""; clearTimeout(timer); timer = setTimeout(() => { word.textContent = "Still running your code"; word.className = "on"; }, 2500); if (!cv.isConnected) document.body.append(cv, word); if (!on) { on = true; requestAnimationFrame(frame); } },
    stop() { clearTimeout(timer); if (on && !end) { end = Math.max(performance.now(), start + 380); word.textContent = word.className = ""; cv.style.pointerEvents = "none"; } },
  };
})();
