"use strict";
/** Small synthesized sounds. Trade notes follow the price, so you can hear the market move. */
const Sound = (() => {
  let ctx, out, volume = .5, last = 0;
  function ready() { if (!volume) return false; if (!ctx) { ctx = new AudioContext(); out = ctx.createGain(); out.connect(ctx.destination); } out.gain.value = volume * .35; if (ctx.state === "suspended") ctx.resume(); return true; }
  function tone(f, len, type = "sine", gain = .5, at = 0) { const t = ctx.currentTime + at, o = ctx.createOscillator(), g = ctx.createGain(); o.type = type; o.frequency.value = f; g.gain.setValueAtTime(0, t); g.gain.linearRampToValueAtTime(gain, t + .004); g.gain.exponentialRampToValueAtTime(.001, t + len); o.connect(g).connect(out); o.start(t); o.stop(t + len + .02); }
  const S = {
    key: () => tone(190, .04, "square", .12), trade: p => tone(330 * 2 ** (Math.round((p || 0) * 12) / 12), .16, "triangle", .5), order: () => tone(720, .02, "sine", .12),
    wrong: () => { tone(150, .22, "square", .16); tone(142, .26, "square", .16); }, error: () => tone(130, .16, "square", .16),
    pass: () => [392, 494, 587, 784].forEach((f, i) => tone(f, .5, "triangle", .4, i * .09)),
  };
  return {play(name, x) { const n = performance.now(); if (n - last < 35 || !ready()) return; last = n; S[name](x); }, volume(v) { volume = v; }};
})();
document.addEventListener("pointerdown", e => { if (e.target.closest(".key,.pad,.item")) Sound.play("key"); });
