"use strict";
/** The LED wall. It stays on screen everywhere, so moving between code and market never changes the lighting. */
const Led = (() => {
  const cv = document.getElementById("wall"), c = cv.getContext("2d");
  const COLORS = {plain: [255, 157, 46], buy: [84, 217, 154], sell: [255, 178, 62], deal: [255, 243, 223], bad: [255, 100, 82], fact: [116, 207, 230], dim: [150, 124, 86]};
  const off = document.createElement("canvas").getContext("2d", {willReadFrequently: true}), memo = new Map(), Q = 6;
  let rows = 19, cols = 200, pitch = 5, dpr = 1, light, want, hue, spec = null, busy = false, still = false, pointer = null;

  // Letters are drawn large and averaged down, which keeps 6 and 8 apart at this size.
  function glyphs(s, h) {
    const k = s + "|" + h; if (memo.has(k)) return memo.get(k);
    const font = `700 ${h * Q}px "Helvetica Neue",Arial,sans-serif`; off.font = font;
    const w = Math.ceil(off.measureText(s).width / Q) + 1, H = Math.ceil(h * 1.02);
    off.canvas.width = w * Q; off.canvas.height = H * Q; off.font = font; off.fillStyle = "#fff"; off.fillText(s, 0, h * Q * .84);
    const d = off.getImageData(0, 0, w * Q, H * Q).data, p = [];
    for (let y = 0; y < H; y++) for (let x = 0; x < w; x++) { let t = 0; for (let j = 0; j < Q; j += 2) for (let i = 0; i < Q; i += 2) t += d[((y * Q + j) * w * Q + x * Q + i) * 4 + 3]; if (t / 9 > 118) p.push([x, y]); }
    const g = {p, w}; if (memo.size > 400) memo.clear(); memo.set(k, g); return g;
  }
  function size() {
    dpr = Math.min(2, devicePixelRatio || 1); cv.width = Math.max(1, cv.clientWidth * dpr | 0); cv.height = Math.max(1, cv.clientHeight * dpr | 0);
    const tall = cv.clientHeight > 180; pitch = tall ? Math.max(5, Math.round(cv.clientHeight / 52)) * dpr : cv.height / 19; rows = Math.floor(cv.height / pitch); cols = Math.floor(cv.width / pitch);
    light = new Float32Array(rows * cols); want = new Float32Array(rows * cols); hue = new Array(rows * cols).fill(COLORS.plain); if (spec) paint(true);
  }
  function put(text, tone, x0, y0, h) { const g = glyphs(text, h); for (const [x, y] of g.p) { const X = x + x0, Y = y + y0; if (X >= 0 && X < cols && Y >= 0 && Y < rows) { want[Y * cols + X] = 1; hue[Y * cols + X] = COLORS[tone] || COLORS.plain; } } }
  const fit = (s, h, max) => { while (h > 8 && glyphs(s, h).w > max) h--; return h; };
  function paint(now) {
    want.fill(0); const s = spec;
    if (s.big) { const h = fit(s.big, Math.floor(rows * .56), cols - 6); put(s.big, s.tone, 3, Math.floor(rows * .1), h); if (s.small) { const h2 = fit(s.small, Math.floor(rows * .23), cols - 6); put(s.small, "dim", 4, Math.floor(rows * .72), h2); } }
    else { const r = s.right ? glyphs(s.right, 17).w : 0, h = fit(s.left, 17, cols - r - 8); put(s.left, s.tone, 2, 1 + Math.round((17 - h) / 2), h); if (s.right) put(s.right, s.tone === "deal" ? "plain" : "dim", cols - r - 1, 1, 17); }
    if (now || still) light.set(want); kick();
  }
  function kick() { if (!busy) { busy = true; requestAnimationFrame(frame); } }
  function frame() {
    let moving = !!pointer; c.fillStyle = "#0c0b0a"; c.fillRect(0, 0, cv.width, cv.height); const a = pitch * .74, m = (pitch - a) / 2, ox = (cv.width - cols * pitch) / 2;
    for (let i = 0; i < want.length; i++) {
      const d = want[i] - light[i]; if (Math.abs(d) > .02) { light[i] += d * (d > 0 ? .45 : .22); moving = true; } else light[i] = want[i];
      const x = i % cols, y = (i / cols) | 0; let v = light[i];
      if (pointer) { const q = Math.hypot(x - pointer[0], y - pointer[1]); if (q < 6) v = Math.min(1, v + (1 - q / 6) * .35); }
      const h = hue[i]; c.fillStyle = v < .02 ? "#1c1814" : `rgb(${28 + (h[0] - 28) * v | 0},${24 + (h[1] - 24) * v | 0},${20 + (h[2] - 20) * v | 0})`; c.fillRect(ox + x * pitch + m, y * pitch + m, a, a);
    }
    busy = false; if (moving && !still) kick();
  }
  cv.addEventListener("pointermove", e => { if (still) return; const r = cv.getBoundingClientRect(); pointer = [(e.clientX - r.left) * dpr / pitch, (e.clientY - r.top) * dpr / pitch]; kick(); });
  cv.addEventListener("pointerleave", () => { pointer = null; kick(); });
  new ResizeObserver(size).observe(cv);
  const show = s => { const k = JSON.stringify(s); if (spec && k === spec.k) return; spec = {...s, k}; cv.setAttribute("aria-label", [s.big || s.left, s.small || s.right].filter(Boolean).join(", ")); if (light) paint(false); };
  return {text: (left, right = "", tone = "plain") => show({left: String(left).toUpperCase(), right: String(right).toUpperCase(), tone}), big: (big, small, tone = "plain") => show({big: big.toUpperCase(), small: small.toUpperCase(), tone}), still(v) { still = v; }};
})();
