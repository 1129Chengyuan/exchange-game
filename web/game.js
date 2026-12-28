"use strict";
/** Screens, saving, and progress. The editor is ide.js and the playback is market.js. */
const $ = id => document.getElementById(id), body = document.body;
const el = (t, p = {}, ...k) => { const e = Object.assign(document.createElement(t), p); e.append(...k.flat().filter(x => x != null && x !== false)); return e; };
const mac = /Mac/.test(navigator.platform), TOKEN = document.querySelector("meta[name=token]").content;
const key = s => mac ? s.replaceAll("Mod+", "⌘").replaceAll("Shift+", "⇧").replaceAll("Alt+", "⌥").replaceAll("Enter", "↵") : s.replaceAll("Mod+", "Ctrl+");
/** The picture that goes with a button's words. A "!" means the picture is enough, and the words become its label. */
const ICONS = [[/^Run$/, "play"], [/^Compile and test/, "check"], [/^Back to the map|^All levels/, "map"], [/^Back/, "back"], [/^Menu/, "menu"], [/^Search/, "search"], [/^History/, "history"], [/^Start over/, "restart"], [/^Last run|^Result/, "chart"], [/^Open on|for business$/, "day"], [/^Open .*\.java$/, "file"], [/^Skip to end/, "!end"], [/^Pause/, "!pause"], [/^Play/, "!play"], [/^Replay/, "!replay"], [/^‹/, "!prev"], [/^›/, "!next"], [/^Step through/, "step"], [/^(The volatility desk|The exchange)$/, "swap"], [/^Extra goals/, "star"], [/^Watch |^Run |^See your/, "play"], [/^Go straight/, "edit"], [/^Why this level/, "day"], [/^Explain this/, "bulb"], [/hint/, "bulb"], [/^Show the solution/, "file"], [/^Keep working|^Make it/, "edit"], [/^Look around/, "search"], [/^Skip to/, "go"], [/^(Close|Cancel|Done)$/, "close"], [/^Put them back/, "restart"], [/^Go to line|^First problem/, "go"], [/^(Start|Continue|Open again|Next|Keep watching|Restore|Quit$|Create)/, "go"]];
function button(label, fn, cls = "key", extra = {}) { const b = el("button", {className: cls, onclick: fn, ...extra}); face(b, label); return b; }
function face(b, label) {
  const parts = [label].flat(), text = typeof parts[0] === "string" ? parts[0] : "", pic = b.classList.contains("key") && ICONS.find(([r]) => r.test(text))?.[1]; if (b.dataset.face === text && text) return; b.dataset.face = text;
  if (pic?.[0] === "!") { b.classList.add("round"); b.replaceChildren(icon(pic.slice(1), 22), el("span", {className: "sr"}, text)); b.title = b.ariaLabel || text; return; }
  if (pic) b.title ||= text; b.replaceChildren(...(pic ? [icon(pic), el("span", {className: "lab"}, parts[0]), ...parts.slice(1)] : parts));
}

let G, all = [], session = {}, level = null, docs = new Map(), ide, screen = "title", side = "Brief", busy = false, lastRun = null, lastTest = null, steps = null, stepAt = 0, showing = "";
const SETTINGS = {font: 15, volume: 0, speed: 1, pause: true, still: matchMedia("(prefers-reduced-motion:reduce)").matches, safe: false, open: false};

// ---------------------------------------------------------------- talking to the game
let offline = false;
async function api(path, params = {}, text) {
  const post = text !== undefined; let r;
  try { r = await fetch("/api/" + path + "?" + new URLSearchParams(params), {method: post ? "POST" : "GET", body: post ? text : undefined, headers: {"X-Exchange-Token": TOKEN}}); }
  catch { down(true); throw new Error("offline"); }
  if (r.status === 403) { down(true); throw new Error("offline"); }
  down(false); if (r.status === 409) throw Object.assign(new Error("conflict"), {conflict: await r.json()});
  if (!r.ok) throw new Error(await r.text()); return r.json();
}
function down(v) { if (v === offline) return; offline = v; if (v) banner("The game has stopped. Open Exchange again, then reload this page. What you type is still kept.", [["Reload", () => location.reload()]]); else { banner(); for (const d of docs.values()) if (d.dirty) save(d); } }
function toast(t) { const e = $("toast"); e.textContent = t; e.classList.add("on"); clearTimeout(toast.t); toast.t = setTimeout(() => e.classList.remove("on"), 3200); }
function banner(text, actions = []) { const b = $("banner"); b.hidden = !text; if (text) b.replaceChildren(el("span", {}, text), ...actions.map(([l, f]) => button(l, f))); }

// ---------------------------------------------------------------- saving
const draftKey = d => "draft:" + d.folder + "/" + d.name;
function changed(name, text) {
  const d = docs.get(name); if (!d || d.readOnly || d.text === text) return; d.text = text; d.dirty = true; lastRun && (lastRun.old = true); lastTest && (lastTest.old = true);
  try { localStorage.setItem(draftKey(d), JSON.stringify({base: d.version, text})); } catch {}
  clearTimeout(d.timer); d.timer = setTimeout(() => save(d), 500); saved();
}
/** Changes a file's text, whether or not it has been opened in the editor yet. */
function put(name, text) { const d = docs.get(name); if (d.opened) ide.replace(name, text); changed(name, text); }
function saved() { const s = $("saved"); if (s) s.textContent = [...docs.values()].some(d => d.dirty) ? "Saving…" : "Saved"; }
function save(d) { clearTimeout(d.timer); return d.saving = (d.saving || Promise.resolve()).then(() => push(d)); }
async function push(d) {
  if (!d.dirty || d.conflict || d.readOnly) return !d.conflict; const text = d.text;
  try { d.version = (await api("save", {folder: d.folder, file: d.name, base: d.version || ""}, text)).version; }
  catch (e) { if (e.conflict) outside(d, e.conflict); return false; }
  if (d.text === text) { d.dirty = false; localStorage.removeItem(draftKey(d)); } else return push(d); saved(); return true;
}
/** Someone else changed the file on disk. Ask only if there is unsaved typing to lose. */
function outside(d, copy) {
  if (copy.version === d.version || copy.code === d.text) { d.version = copy.version; d.dirty = d.text !== copy.code; return; }
  if (!d.dirty) { d.version = copy.version; d.text = copy.code; put(d.name, copy.code); toast(d.name + ".java was updated from outside the game"); return; }
  d.conflict = true; banner(d.name + ".java also changed outside the game.", [["Keep what's here", () => { d.conflict = false; d.version = copy.version; banner(); save(d); }], ["Use the other one", () => { d.conflict = false; d.dirty = false; d.version = copy.version; d.text = copy.code; put(d.name, copy.code); localStorage.removeItem(draftKey(d)); banner(); saved(); }]]);
}
async function saveAll() { const r = await Promise.all([...docs.values()].filter(d => d.dirty || d.saving).map(save)); return r.every(x => x !== false) && ![...docs.values()].some(d => d.dirty || d.conflict); }
addEventListener("pagehide", () => { for (const d of docs.values()) if (d.dirty && !d.conflict) fetch("/api/save?" + new URLSearchParams({folder: d.folder, file: d.name, base: d.version || ""}), {method: "POST", body: d.text, keepalive: true, headers: {"X-Exchange-Token": TOKEN}}); });
function remember() { clearTimeout(remember.t); remember.t = setTimeout(() => api("session", {}, JSON.stringify(session)).catch(() => {}), 300); }

// ---------------------------------------------------------------- progress
const passed = l => !!l.progress?.passed, medal = l => { const m = Object.values(l.progress?.best || {}).map(b => b.medal); return ["bronze", "silver", "gold"].find(x => m.includes(x)) && (m.every(x => x === "gold") ? "gold" : m.every(x => x === "gold" || x === "silver") ? "silver" : m.some(x => x) ? "bronze" : ""); };
const vol = l => l.set.id[0] === "v", here = l => vol(l) === (session.campaign === "v"); // two campaigns, each with its own map and totals
const optional = l => l.set.id === "jobs" || l.set.id === "daily", main = () => all.filter(l => !optional(l) && here(l)), unlocked = l => session.settings.open || l.set.id === "jobs" || passed(l) || l.base && passed(l.base) || l.index === 0 || passed(all[l.index - 1]) || all[l.index - 1].set.id === "jobs";
const next = () => main().find(l => !passed(l)) || all.find(l => here(l) && !passed(l)) || main().at(-1);
function campaign(v) { session.campaign = v ? "v" : ""; picked = null; remember(); }
async function refresh() { const s = await api("state"); index(s); }
function index(s) { G = s; all = s.sets.flatMap(x => x.levels.map(l => Object.assign(l, {set: x}))); all.forEach((l, i) => l.index = i);
  // Extra goals open like a level, on a copy of the code, but they aren't in `all`, so they never count toward the path.
  for (const l of all) if (l.extra) { const x = l.extra; l.extra = {...l, ...x, goals: x.goals, met: x.met, writes: l.writes, hints: [], base: l, extra: null}; }
  if (level) level = all.find(l => l.id === level.id) || all.find(l => l.extra?.id === level.id)?.extra; }
/** "1 of 2 extra goals", or nothing for a level without any. */
const extras = l => l.extra && passed(l) ? `${l.extra.met.length} of ${l.extra.goals.length} extra goals` : "";

// ---------------------------------------------------------------- screens
function show(name) {
  screen = name; body.dataset.screen = name; Market.active = name === "market"; Floor.active = name === "floor"; if (name !== "floor") Floor.pause(); $("toast").classList.remove("on");
  if (name === "levels" || name === "title") Ask.away(true); else if (name === "code") Ask.away(false);
  ({title, levels: map, floor: floorBar, code: codeBar, market: marketBar, settings: options})[name]?.(); if (name === "code") { wallCode(); setTimeout(() => { ide.refresh(); ide.focus(); }); }
}
function title() {
  const v = session.campaign === "v", l = session.level && all.find(x => x.id === session.level && here(x) && !passed(x)) || next(), n = main().filter(passed).length, started = !!l.progress;
  Led.big(v ? "VOLATILITY" : "EXCHANGE", n ? `${n} OF ${main().length} PASSED` : v ? "TRADE OPTIONS" : "BUILD THE MARKET", "plain");
  $("campaign").textContent = v ? "Back to the exchange" : "The volatility desk"; $("campaign").onclick = () => { campaign(!v); title(); };
  $("where").replaceChildren(n === main().length ? "Every level is done." : l.title, el("span", {}, n === main().length ? "Beat your own records whenever you like." : (started ? "You left off here, and your code is as you left it. " : "") + (goal(l)?.join(": ") || l.problem)));
  $("continue").firstChild.textContent = !n && !started ? "Start" : "Continue"; $("continue").onclick = () => !v && !n && !started ? arrive(l) : toMap(l);
  const story = [...$("where").childNodes], tell = {continue: story, campaign: v ? ["The exchange", el("span", {}, "Build a trading system in Java, from the first trade to the whole firm.")] : ["The volatility desk", el("span", {}, "A second campaign, with 16 levels. Run the desk of a fund that trades options.")], tosettings: ["Settings", el("span", {}, "Code size, sound, colors, panels, and keyboard shortcuts.")], quit: ["Quit", el("span", {}, "Everything is saved as you go.")]};
  for (const id in tell) $(id).onfocus = $(id).onmouseenter = e => { if (e.type === "mouseenter") $(id).focus({preventScroll: true}); else { $("where").replaceChildren(...tell[id]); document.querySelectorAll("#title .item").forEach(b => b.classList.toggle("at", b.id === id)); } };
  document.querySelectorAll("#title .item").forEach(b => b.classList.toggle("at", b.id === "continue"));
  $("firm").replaceChildren(...[["levels passed", `${n} of ${main().length}`], ["gold medals", all.filter(l => here(l) && medal(l) === "gold").length]].filter(([k, v]) => v || k === "levels passed").map(([k, v]) => el("div", {}, el("dt", {}, k), el("dd", {}, String(v)))));
  setTimeout(() => $("continue").focus());
}
/** From the menu to the map, with this level picked, so Enter opens it. */
function toMap(l) { at = l.set.id; picked = l; aim = l; show("levels"); aim = null; setTimeout(() => $("about").querySelector(".key.hot")?.focus()); }
/** From the map back to the level that is open. */
function resume() { if (vol(level) !== (session.campaign === "v")) campaign(vol(level)); show("code"); }
/** The next step is in the bar too, whichever station is being looked at. */
const onward = () => { const n = next(); return n && !passed(n) && n !== level && !vol(n) && n.set.id !== at && button("Next: " + (goal(n)?.[0] || n.title), () => n.progress ? open(n) : arrive(n), "key hot"); };
const mapBar = () => bar(onward(), level && button(["Back to " + level.title, el("kbd", {}, "esc")], resume), button("Menu", () => show("title")), button(session.campaign === "v" ? "The exchange" : "The volatility desk", () => { campaign(session.campaign !== "v"); map(); }), gap(), button(["Search", el("kbd", {}, key("Mod+P"))], palette));
let picked, aim = null;
/** Stations that can open, by set id. Empty until the game has been restarted after an update. */
const shop = id => (G.floor || []).find(s => s.set === id), firmMakes = () => (G.floor || []).reduce((n, s) => n + Floor.makes(s), 0);
/** What a level is for: its goal in a few words, then what that means. */
const goal = l => { const g = Path.goal[l.id]; return g && [g[0], g[1] || l.problem]; };
/** The level after this one on the path, while it isn't passed yet. */
const after = l => { const i = main().indexOf(l), n = i < 0 ? next() : main()[i + 1]; return n && !passed(n) ? n : main().find(x => !passed(x)) || null; };
/** The one way forward. A new station starts on the map, where its place in the firm can be seen. */
function forward(from, cls = "key hot") {
  const n = after(from); if (!n) return button("Back to the map", () => { $("dialog").close(); show("levels"); }, cls);
  const moved = n.set !== from.set && !vol(n) && !optional(from), name = shop(n.set.id)?.station || n.set.title; return button(moved ? "Next station: " + name : "Next: " + (goal(n)?.[0] || n.title), () => { $("dialog").close(); if (moved) arrive(n); else open(n); }, cls);
}
/** Shows the map with the new station, and why it's next. */
function arrive(n) {
  toMap(n); const id = n.set.id; if (session.notes?.["map" + id]) return; noted("map" + id);
  setTimeout(() => { if (screen !== "levels" || $("dialog").open) return; Notes.show([{at: `.stop[data-set="${id}"] > i`, say: Path.arrive[id], x: .3, y: .62, bend: id === "1" ? -.25 : .25}, {at: "#about .key.hot", say: "start here", x: .52, y: .8, bend: -.2}], () => $("about").querySelector(".key.hot")?.focus(), session.settings.still); }, 350);
}
/** A station opens for its week once all of its levels are passed. Until then, each day belongs to the level that needs it. */
const finished = f => !!f?.level && f.levels.every(id => passed(all.find(l => l.id === id)));
const dayOf = {}; let at = null, demo = false, lastDay = {};
/** The day to offer at a station: the first one it hasn't beaten yet. */
const offered = s => dayOf[s.set] || Math.min(5, Floor.beaten(s) + 1), mayOpen = (s, d) => session.settings.open || d <= Floor.beaten(s) + 1;
function firm() {
  const nx = next(), cur = all.find(l => l.id === (level?.id || session.level) && here(l)); at ||= (cur || nx).set.id; const sets = G.sets.filter(s => s.id[0] !== "v");
  Led.text("YOUR FIRM", `${main().filter(passed).length}/${main().length}`);
  const built = id => { const s = shop(id); return s ? !!s.level : id === "jobs" || id === "daily" || G.sets.find(x => x.id === id)?.levels.every(passed); }, box = $("map"); box.className = "firm";
  box.replaceChildren(document.createElementNS("http://www.w3.org/2000/svg", "svg"), el("div", {className: "legend"}, el("h2", {}, "How an order moves through your firm"), el("p", {}, "Follow the arrows. The numbers are the order you build the stations in.")), ...sets.filter(s => Floor.AT[s.id]).map(s => {
    const f = shop(s.id), n = s.levels.filter(passed).length, side = optional(s.levels[0]) , won = f ? Floor.beaten(f) : 0, name = f?.station || {jobs: "Clients", daily: "Daily market"}[s.id] || s.title;
    const b = el("button", {className: "stop" + (side ? " small" : "") + (built(s.id) ? " on" : "") + (nx.set === s && !passed(nx) ? " next" : ""), onclick: () => { at = s.id; picked = null; stationPanel(); mapBar(); }}, el("i", {}, side ? s.id === "jobs" ? String(s.levels.length) : "+" : s.id), el("span", {}, name), won ? el("small", {}, `${won} of 5 days`) : el("small", {}, side ? s.id === "jobs" ? `${n} of ${s.levels.length} jobs` : "" : finished(f) ? "Open all week" : `${n} of ${s.levels.length} levels`));
    b.dataset.set = s.id; b.style.left = Floor.AT[s.id][0] * 100 + "%"; b.style.top = Floor.AT[s.id][1] * 100 + "%"; return b; }));
  const lines = () => { if (box.className === "firm" && box.clientWidth) Floor.drawLines(box, id => built(String(id)), id => { const s = shop(String(id === "jobs" ? 7 : id)); return s ? Floor.beaten(s) : 0; }, session.settings.still); }; lines(); firm.watch ||= new ResizeObserver(() => firm.lines()); firm.lines = lines; firm.watch.observe(box);
  stationPanel(); mapBar();
}
/** Beside the map: the station's levels, and its week. */
function stationPanel() {
  const s = G.sets.find(x => x.id === at), f = shop(at), nx = s.levels.find(l => !passed(l)); picked = s.levels.includes(picked) ? picked : s.levels.find(l => l.id === session.level && !passed(l)) || nx || null; document.querySelectorAll(".stop").forEach(b => b.setAttribute("aria-current", b.dataset.set === at));
  const row = l => { const best = Object.entries(l.progress?.best || {}), sel = picked === l; return el("li", {className: passed(l) ? "done" : l === nx ? "next" : ""}, el("button", {className: "row1", ariaExpanded: String(sel), ondblclick: () => open(l), onclick: () => { picked = sel ? null : l; const y = $("about").scrollTop; stationPanel(); $("about").scrollTop = y; }}, el("i", {}, l.id.replace("job-", "")), el("span", {}, l.title, goal(l) && el("em", {}, goal(l)[0])), medal(l) ? el("span", {className: "medal " + medal(l), title: medal(l) + " medal"}) : el("small", {className: "dim"}, extras(l) || (passed(l) ? "Passed" : ""))),
    sel && el("div", {className: "more"}, el("p", {}, l.problem), Path.scene[l.id] && el("p", {className: "quiet"}, "Starts with a scenario: " + Path.scene[l.id].name.toLowerCase() + "."), el("div", {className: "skills"}, l.skills.map(k => el("span", {}, k))), best.length > 0 && el("div", {}, best.map(([n, b]) => el("div", {className: "best"}, n, el("b", {}, Market.fmt[b.unit || "number"](b.value), b.medal && el("span", {className: "dot " + b.medal, title: b.medal}))))), unlocked(l) ? button(passed(l) ? "Open again" : l.progress ? "Continue" : "Start", () => open(l), passed(l) ? "key" : "key hot") : el("p", {className: "dim"}, `Finish ${all[l.index - 1].title} first, or unlock every level in Settings.`), extras(l) && button("Extra goals", () => open(l.extra)))); };
  const list = el("ul", {className: "steps"}, s.levels.map(row)), week = finished(f) && [el("h2", {}, "Open all week"), el("p", {}, "Your finished class can work here from Monday to Friday, and each day is harder than the last."), el("p", {}, f.about), el("div", {className: "week", role: "group", ariaLabel: "Day"}, Floor.DAYS.map((d, i) => { const v = f.best[i + 1], b = button([d.slice(0, 3), el("b", {}, v == null ? "–" : icon(v > 0 ? "check" : "close", 17))], () => { dayOf[f.set] = i + 1; stationPanel(); }, v > 0 ? "won" : v != null ? "lost" : "", {disabled: !mayOpen(f, i + 1), title: mayOpen(f, i + 1) ? v == null ? d : d + (v > 0 ? ", beaten" : ", not beaten yet") : `Beat ${Floor.DAYS[i - 1]} first`}); b.setAttribute("aria-pressed", offered(f) === i + 1); return b; })), el("small", {className: "why"}, f.days[offered(f) - 1]),
    el("div", {className: "row"}, button("Open on " + Floor.DAYS[offered(f) - 1], () => business(f.set, offered(f)), nx ? "key" : "key hot"))];
  $("about").replaceChildren(...[el("h1", {}, f?.station || (at === "jobs" ? "Clients" : s.title)), el("p", {}, s.about), ...(week && !nx ? [...week, el("hr"), el("h2", {}, "Levels"), list] : [list, ...(week ? [el("hr"), ...week] : [])])].flat().filter(Boolean)); $("about").scrollTop = 0;
}

// ---------------------------------------------------------------- open for business
/** isDemo is "good" or "weak" for one of the game's own versions. */
let fromCode = false;
/** Back to where the day was opened from. */
const leaveFloor = () => show(fromCode && level ? "code" : "levels");
async function business(set, day, isDemo = "", from = "", part = "") {
  if (busy) return; if (docs.size && !await saveAll()) { show("code"); return; } busy = true; demo = isDemo; body.classList.add("busy"); Wave.start(document.activeElement, session.settings.still); Led.text("Opening", Floor.DAYS[day - 1]);
  try {
    const s = shop(set), old = {...s.best}, r = await api("floor", {set, day, demo: isDemo}, "");
    if (r.status === "compile") { await open(all.find(l => l.id === s.level)); lastRun = r; r.level = level.id; problems(r.errors); ide.setErrors(r.errors); Sound.play("error"); toast("Your code has to compile before the station can open."); const e = r.errors[0]; busy = false; codeBar(); wallCode(); if (e.line) jump(e.file, e.line, e.col); return; }
    await refresh(); if (!isDemo) dayOf[set] = day;
    if (r.status !== "ran") { stopped(set, day, r.problem); return; }
    r.set = set; r.day = day; r.old = old; r.demo = isDemo; r.shown = false; const k = set + "-" + day; r.before = lastDay[k]; if (r.before) r.before.before = null; if (!isDemo) lastDay[k] = r; $("fday").textContent = `${s.station}, ${Floor.DAYS[day - 1]}` + (isDemo ? isDemo === "weak" ? ", a weak version" : ", a good version" : ""); $("ppipe").hidden = !r.queues.length && !r.view; Panes.lay("floor"); if (screen !== "floor") fromCode = screen === "code"; r.leadsOn = from; r.part = part; Floor.load(r); show("floor"); firstDay(r);
  } catch (e) { busy = false; if (e.message !== "offline") toast(e.message); if (screen === "levels") map(); else if (screen === "code") wallCode(); }
  finally { busy = false; Wave.stop(); body.classList.remove("busy"); if (screen === "code") codeBar(); }
}
/** The player's code threw or never finished, so there is no day to show. */
function stopped(set, day, p) {
  const s = shop(set), d = $("dialog"), l = all.find(x => x.id === s.level); Sound.play("wrong"); Led.text("CLOSED", Floor.DAYS[day - 1], "bad"); d.className = ""; const go = async () => { d.close(); await open(l); if (p.line) jump(p.file, p.line); };
  d.replaceChildren(el("h1", {}, `${s.station} had to close on ${Floor.DAYS[day - 1]}`), el("p", {}, p.message + (p.line ? `, at ${p.file} line ${p.line}.` : p.message.endsWith(".") ? "" : ".")), el("p", {}, p.explain || ""), el("div", {className: "row"}, button(p.line ? "Go to line " + p.line : "Open " + s.file + ".java", go, "key hot"), button("Close", () => { d.close(); if (screen === "levels") map(); }))); d.showModal();
}
function floorBar() {
  const r = Floor.result; bar(button([fromCode && level ? "Back to code" : "Back to the map", el("kbd", {}, "esc")], leaveFloor, "key"), !r.demo && button("Open " + shop(r.set).file + ".java", () => toCode(r), "key"), button("Pause", () => Floor.toggle(), "key", {id: "fplay"}), button(Floor.speed + "×", () => { Floor.speed = {1: 2, 2: 4, 4: 1}[Floor.speed]; $("fspeed").textContent = Floor.speed + "×"; }, "key", {id: "fspeed", ariaLabel: "Playback speed"}), r.view?.orders && button("‹", () => Floor.step(-1), "key", {ariaLabel: "Previous order"}), r.view?.orders && button("›", () => Floor.step(1), "key", {ariaLabel: "Next order"}), button("Skip to end", () => Floor.finish(), "key optional", {id: "fskip"}), Floor.over && button("Result", () => report(r)), button("Explain this", explainFloor), gap(), el("p", {}, r.clock)); floorState();
}
// ---------------------------------------------------------------- handwritten notes
const noted = what => { session.notes = {...session.notes, [what]: true}; remember(); };
function explainFloor() {
  if (screen !== "floor" || $("dialog").open || Notes.open) return; const was = Floor.on, set = Floor.result.set; if (Floor.on) Floor.toggle(); noted("floor" + set);
  setTimeout(() => Notes.show(Path.floor[set].map(([to, say, x, y, bend]) => ({at: "#.".includes(to[0]) ? to : () => Floor.spot(to), say, x, y, bend, pad: to[1] === "p" && to[0] === "#" ? 0 : 8})), () => { if (was && screen === "floor" && !Floor.over) Floor.toggle(); }, session.settings.still), 90); // the graph settles once it is paused
}
/** The notes on a station's first day wait until there's something on the graph to point at. */
function firstDay(r) {
  const what = "floor" + r.set; if (session.notes?.[what] || r.set === "1" && session.notes?.floor) return;
  const need = Path.floor[r.set].map(n => n[0]).filter(n => !"#.".includes(n[0])), start = Date.now(), look = () => { if (screen !== "floor" || Floor.result !== r || Floor.over || Notes.open) return; if (Date.now() - start > 1400 && need.every(n => Floor.spot(n)) || Date.now() - start > 5000) explainFloor(); else setTimeout(look, 150); }; look();
}
const LESSON = {
  "1-1": () => [{at: ".aim", say: "what this level is about. the exact rules are below it", x: .4, y: .42, bend: .25}, {at: "#editor", say: "your code goes here", x: .1, y: .55, bend: -.2, pad: 0}, {at: "#run", say: "this runs a whole market day on your code", x: .2, y: .7, bend: .25}],
  "1-4": () => [
    {at: ".aim", say: "this level is about speed. your code already works", x: .4, y: .5, bend: .25},
    {at: () => { for (const l of document.querySelectorAll("#editor .CodeMirror-line")) if (/List<Order> buyers/.test(l.textContent)) { const r = l.firstChild.getBoundingClientRect(), v = $("editor").getBoundingClientRect(); return r.top > v.top && r.bottom < v.bottom ? {left: r.left, top: r.top, width: Math.min(r.width, 520), height: r.height * 2} : null; } }, say: "the longer these get, the longer every search takes", x: .68, y: .5, bend: -.25},
    {at: "#run", say: "this now times you too: 1,000 orders waiting, then 2,000, all the way to 32,000", x: .2, y: .66, bend: .25}],
};
function explainLevel() {
  if (screen !== "code" || !LESSON[level?.id] || Notes.open || $("dialog").open) return; noted("level" + level.id); if (side !== "Brief") { side = "Brief"; sidebar(); } $("sidebody").scrollTop = 0; Notes.show(LESSON[level.id](), () => ide.focus(), session.settings.still);
}
function floorState() { const p = $("fplay"); if (!p) return; p.removeAttribute("aria-label"); face(p, Floor.over ? "Replay" : Floor.on ? "Pause" : "Play"); $("fskip").hidden = Floor.over; }
Floor.changed = floorState;
Floor.done = r => { if (screen !== "floor") return; floorBar(); if (!r.shown) { r.shown = true; Sound.play(r.profit > 0 ? "pass" : "wrong"); setTimeout(() => { if (screen === "floor" && Floor.result === r && Floor.over) report(r); }, 900); } };
async function toCode(r) { const s = shop(r.set), l = all.find(x => x.id === s.level); await open(l); if (docs.has(s.file)) openFile(s.file); session.business = {set: r.set, day: r.day}; codeBar(); }
function report(r) {
  const d = $("dialog"), s = shop(r.set), won = r.profit > 0, day = Floor.DAYS[r.day - 1], old = r.before, record = !r.demo && won && r.day > Floor.beaten({best: r.old}), first = record && r.day === Floor.beaten(s), from = r.leadsOn && all.find(l => l.id === r.leadsOn), story = r.part === "scene" && Path.scene[from.id];
  const names = r.numbers.map(n => n[0]), was = n => old?.numbers.find(x => x[0] === n)?.[1] ?? "", name = s.station.replace(/^Your |^The /, "").toLowerCase(), held = `${day}: ${r.demo ? "it" : "your " + name} ${won ? "held up" : "didn't hold up"}`, close = f => () => { d.close(); f(); };
  const fix = !r.demo && !won && s.levels.includes(next().id) && Path.scene[next().id] && !passed(next()) && next(), done = from && !after(from); // the next level is about this very trouble
  const say = r.demo ? `${r.demo === "weak" ? "This was a weak version of the class, made to show what can go wrong" : "This was the game's own version"}, so it doesn't count.${s.level ? "" : ` Yours opens once you pass ${all.find(l => l.id === s.needs).title}.`}` : story ? won ? "Your code already gets through a day like this. This level asks for even more." : story.then : from ? won ? done ? "Your whole firm runs on code you wrote." : Path.story[from.id][1] : "You can improve it now, or go on and come back later." : fix ? "The next level is about exactly this." : first && r.day === 5 ? `${s.station} has beaten the whole week.` : first ? `${Floor.DAYS[r.day]} is open now. ${s.days[r.day]}` : "";
  const code = cls => button(`Open ${s.file}.java`, close(() => toCode(r)), cls), map = button("Back to the map", close(() => show("levels"))), look = button("Look around", () => d.close());
  d.className = ""; d.replaceChildren(...[el("h1", {}, story && !won ? story.bad : held), el("p", {}, r.verdict),
    el("table", {className: "sum"}, old && el("tr", {}, el("th"), el("th", {}, "Last time"), el("th", {}, "This time")) || "", names.map(n => el("tr", {}, el("td", {}, n), old ? el("td", {}, was(n)) : "", el("td", {}, r.numbers.find(x => x[0] === n)[1])))),
    say && el("p", {}, say),
    el("div", {className: "row"}, ...(r.demo ? [button(r.demo === "weak" ? "Now watch it go well" : "Now watch it go wrong", close(() => business(r.set, s.struggleDay, r.demo === "weak" ? "good" : "weak")), "key hot"), map]
      : story ? [button("Start: " + goal(from)[0], close(() => open(from)), "key hot"), look, map] : from ? [forward(from), !won && code("key"), look, !done && map] : fix ? [button("Next: " + goal(fix)[0], close(() => open(fix)), "key hot"), code("key"), look, map]
      : won && r.day < 5 ? [button("Open on " + Floor.DAYS[r.day], close(() => business(r.set, r.day + 1)), "key hot"), look, map] : won ? [button("Back to the map", close(() => show("levels")), "key hot"), look] : [code("key hot"), look, map]).filter(Boolean))].filter(Boolean)); d.showModal(); d.querySelector(".hot")?.focus();
}
function map() {
  if (session.campaign !== "v") { firm(); return; } $("map").className = "";
  picked = aim || all.find(l => l.id === (level?.id || session.level) && here(l)) || next(); const nx = next(); Led.text("VOLATILITY DESK", `${main().filter(passed).length}/${main().length}`);
  $("map").replaceChildren(...G.sets.filter(s => (s.id[0] === "v") === (session.campaign === "v")).map(s => el("section", {className: "set"}, el("div", {}, el("h2", {}, s.title), el("p", {}, s.about)), el("div", {className: "pads"}, s.levels.map((l, i) => { const b = el("button", {className: "pad" + (passed(l) ? " done" : l === nx ? " next" : unlocked(l) ? "" : " locked"), onclick: () => { if (picked === l) open(l); else { picked = l; about(); } }, ondblclick: () => open(l), onfocus: () => { picked = l; about(); }}, el("i", {}, l.id.replace("job-", "")), l.title, medal(l) && el("span", {className: "medal " + medal(l), title: medal(l) + " medal"})); b.dataset.id = l.id; return b; })))));
  about(); mapBar(); $("map").querySelector(`[data-id="${picked.id}"]`)?.scrollIntoView({block: "center"});
}
function about() {
  const l = picked, best = Object.entries(l.progress?.best || {}); document.querySelectorAll(".pad").forEach(p => p.setAttribute("aria-current", p.dataset.id === l.id));
  $("about").replaceChildren(...[el("h1", {}, l.title), el("p", {className: "lead"}, l.problem), el("h3", {}, "Java you'll practice"), el("div", {className: "skills"}, l.skills.map(s => el("span", {}, s))),
    best.length > 0 && el("div", {}, best.map(([n, b]) => el("div", {className: "best"}, n, el("b", {}, Market.fmt[b.unit || "number"](b.value), b.medal && el("span", {className: "dot " + b.medal, title: b.medal}))))),
    el("p", {className: "dim"}, passed(l) ? `Passed. ${l.progress.runs} run${l.progress.runs === 1 ? "" : "s"}.` : unlocked(l) ? "" : `Finish ${all[l.index - 1].title} first, or unlock every level in Settings.`),
    unlocked(l) && button(passed(l) ? "Open again" : l.progress ? "Continue" : "Start", () => open(l), "key hot"), extras(l) && button(["Extra goals", el("small", {className: "dim"}, extras(l).replace(" extra goals", ""))], () => open(l.extra))].filter(Boolean));
}
const gap = () => el("span", {className: "gap"});
function bar(...k) { $("bar").replaceChildren(...k.filter(Boolean)); }

// ---------------------------------------------------------------- code
async function open(l) {
  if (!unlocked(l)) { toast("Finish the level before it first"); return; } if (docs.size && !await saveAll()) { show("code"); return; }
  let r; try { r = await api("enter", {level: l.id}, ""); } catch { return; }
  const same = level && level.folder === l.folder; if (level?.id !== l.id) { Ask.unload(); lastRun = lastTest = null; steps = null; side = l.base ? "Goals" : "Brief"; problems([]); } level = l; session.campaign = vol(l) ? "v" : ""; if (!same) { for (const n of docs.keys()) ide.close(n); docs.clear(); }
  // A class the game lends is a read-only list of its methods. The player's own unfinished file stays on disk, out of the way.
  for (const d of [...docs.values()]) if (d.lent || d.name in r.lent) { ide.close(d.name); docs.delete(d.name); }
  for (const [n, text] of Object.entries(r.lent)) docs.set(n, {name: n, folder: "", text, readOnly: true, lent: true});
  for (const f of r.files) { if (f.name in r.lent) continue; const d = {name: f.name, folder: r.folder, text: f.code, version: f.version}; const old = docs.get(f.name); if (old) { old.version = f.version; if (old.text !== f.code) { old.text = f.code; put(f.name, f.code); } continue; }
    docs.set(f.name, d); try { const s = JSON.parse(localStorage.getItem(draftKey(d)) || "null"); if (s && s.text !== d.text) { if (s.base === d.version) { d.text = s.text; d.dirty = true; } else outsideLater.push([d, s]); } } catch {} }
  references(); const back = session.level === l.id; session.level = l.id; remember(); const c = session.cursor?.[l.folder]; openFile(back && docs.has(c?.file) && l.files.includes(c.file) ? c.file : l.files[0]); for (const d of docs.values()) if (d.dirty) save(d);
  show("code"); if (r.notes.length) toast(r.notes.join(" ")); for (const [d, s] of outsideLater.splice(0)) recover(d, s);
  if (Path.scene[l.id] && !passed(l) && !session.notes?.["scene" + l.id]) setTimeout(scene, 450);
  else if (LESSON[l.id] && !passed(l) && !session.notes?.["level" + l.id] && !(l.id === "1-4" && session.notes?.fast)) setTimeout(explainLevel, 500);
}
const outsideLater = [];
function recover(d, s) { banner(`There is unsaved typing for ${d.name}.java from before the file last changed.`, [["Use it", () => { put(d.name, s.text); banner(); }], ["Drop it", () => { localStorage.removeItem(draftKey(d)); banner(); }]]); }
function openFile(name, readOnlyText) {
  if (readOnlyText !== undefined && !docs.has(name)) docs.set(name, {name, folder: "", text: plainType(readOnlyText), readOnly: true}); const d = docs.get(name); if (!d) return;
  showing = name; d.opened = true; ide.open(name, d.text, {readOnly: !!d.readOnly}); if (!d.readOnly) { (session.cursor ||= {})[d.folder] = {file: name}; remember(); } tabs();
}
/** A type from the game without its package and import lines. Only the start is cut, so offsets shift by one amount. */
const plainType = t => t.replace(/^package [^\n]*\n\s*(import [^\n]*\n\s*)*/, "");
/** Opens a read-only tab for every type the level mentions, and every type those use. */
function references() {
  const quoted = ((vol(level) ? level.brief.replace(/```[\s\S]*?```/g, "") : level.brief).match(/`[^`]+`|^## .*$/gm) || []).join("\n"), code = t => t.replace(/\/\*[\s\S]*?\*\/|\/\/[^\n]*/g, "");
  const found = new Set(), look = t => { for (const n of Object.keys(G.types)) if (!found.has(n) && new RegExp("\\b" + n + "\\b").test(t)) { found.add(n); look(code(G.types[n])); } };
  look(quoted); for (const f of level.files) look(code(docs.get(f)?.text || ""));
  for (const d of [...docs.values()]) if (d.readOnly && !d.lent && !found.has(d.name)) { ide.close(d.name); docs.delete(d.name); }
  for (const n of found) if (!docs.has(n)) docs.set(n, {name: n, folder: "", text: plainType(G.types[n]), readOnly: true});
}
let more = false;
function tabs() {
  const bad = new Set((lastRun?.errors || []).map(e => e.file.replace(".java", ""))), order = level.files, all = [...docs.values()], refs = all.filter(d => d.readOnly).sort((a, b) => !!b.lent - !!a.lent);
  // Classes from other levels wait behind a button. The player's own helper classes are compiled with every level, so they stay.
  const other = d => !order.includes(d.name) && G.sets.some(s => s.levels.some(l => l.folder === d.folder && l.files.includes(d.name))), mine = all.filter(d => !d.readOnly); mine.sort((a, b) => (order.indexOf(a.name) + 1 || 99) - (order.indexOf(b.name) + 1 || 99));
  const tab = d => { const b = el("button", {role: "tab", className: d.readOnly ? "ref" : bad.has(d.name) ? "err" : "", onclick: () => { openFile(d.name); ide.focus(); }, title: d.lent ? "Lent by the game. You can see its methods, and you write it in another level" : d.readOnly ? "Reference. Part of the game, so it can't be edited" : ""}, d.name + ".java"); b.setAttribute("aria-selected", d.name === showing); return b; };
  const own = mine.filter(d => !other(d)), rest = mine.filter(other), box = $("files"), many = el("button", {className: "add", title: "Files that don't fit here", onclick: () => { more = !more; tabs(); }}), label = refs.length > 0 && el("span", {className: "reflabel"}, "Reference"), make = d => Object.assign(tab(d), {file: d});
  const a = own.map(make), b = rest.map(make), c = refs.map(make); box.replaceChildren(...[...a, ...b, el("button", {className: "add", onclick: newFile, title: "New class"}, "+ New class"), label, ...c, many].filter(Boolean));
  // Everything shows if it fits in one row. If not, references go first, then classes from other levels, and the open file always stays.
  const fits = () => { const k = [...box.children].filter(e => !e.hidden); return k.reduce((w, e) => w + e.offsetWidth + 2, 20) <= box.clientWidth; }, spare = [...c.reverse(), ...b.reverse()].filter(e => e.file.name !== showing); let gone = 0; many.hidden = true;
  if (box.clientWidth && !fits()) { many.hidden = false; many.textContent = "Fewer"; if (!more) for (const e of spare) { e.hidden = true; many.textContent = `+${++gone} more`; if (label && c.every(x => x.hidden)) label.hidden = true; if (fits()) break; } if (!gone && !more) many.hidden = true; }
  $("editor").classList.toggle("ref", !!docs.get(showing)?.readOnly); $("files").querySelector("[aria-selected=true]")?.scrollIntoView({block: "nearest", inline: "nearest"});
}
function newFile() { ask("New class", "It's compiled with every level that uses this folder.", "Name, such as PriceBook", async n => { n = n.trim().replace(/\.java$/, ""); if (!/^[A-Z]\w{0,60}$/.test(n)) return "Class names start with a capital letter and use only letters and numbers."; if (docs.has(n) || n in G.types) return "There is already a class with that name."; const text = `import desk.*;\nimport java.util.*;\n\npublic class ${n} {\n\n}\n`, r = await api("save", {folder: level.folder, file: n}, text); docs.set(n, {name: n, folder: level.folder, text, version: r.version}); openFile(n); ide.focus(); }); }
function wallCode() { if (steps) Led.text("STEP " + (stepAt + 1), "OF " + steps.steps.length, "fact"); else if (busy) Led.text("COMPILING", "", "plain"); else if (lastRun?.errors?.length) Led.text(lastRun.errors.length + (lastRun.errors.length === 1 ? " ERROR" : " ERRORS"), level.id.toUpperCase(), "bad"); else Led.text(level.title, level.base ? "EXTRA" : level.id.replace("job-", "JOB "), passed(level) ? "buy" : "plain"); }
function codeBar() {
  sidebar(); tabs(); const s = el("p", {id: "saved"}, "Saved"), station = (G.floor || []).find(f => finished(f) && f.levels.includes(level.id));
  bar(button(["Run", el("kbd", {}, key("Mod+Enter"))], run, "key hot run", {id: "run", title: "Run a whole market day on your code"}), (level.tested || []).length > 0 && button(["Compile and test", el("kbd", {}, key("Shift+Mod+Enter"))], tests, "key", {id: "test", title: "Check each method on its own with small test cases"}), lastRun?.events?.length && button("Last run", () => { show("market"); }), station && button("Open on " + Floor.DAYS[(session.business?.set === station.set ? session.business.day : offered(station)) - 1], () => business(station.set, session.business?.set === station.set ? session.business.day : offered(station)), "key", {title: "Run your class at its station"}), s, gap(), button("History", history, "key optional"), button("Start over", startOver, "key optional"), button(["Search", el("kbd", {}, key("Mod+P"))], palette), button("All levels", () => toMap(level.base || level))); saved(); if (busy) for (const b of ["run", "test"]) if ($(b)) $(b).disabled = true;
}
const inline = t => t.split(/(`[^`]+`|\*\*[^*]+\*\*)/).map(x => x[0] === "`" ? el("code", {}, x.slice(1, -1)) : x.startsWith("**") ? el("b", {}, inline(x.slice(2, -2))) : x);
/** Brief text: "## " headings, "- " and "1. " lists, ```example blocks, and paragraphs. */
function rich(t) {
  const out = []; let list = null, para = null, ex = null, table = null, gapped = true;
  for (const raw of t.trim().split("\n")) {
    const line = raw.trim(), item = line.match(/^(- |\d+\. )(.*)/);
    if (ex) { if (line === "```") ex = null; else if (line) { if (gapped) ex.append(el("li")); const li = ex.lastChild, last = li.lastChild, more = /^ {3}/.test(raw) && (last?.tagName === "CODE" ? last : last?.querySelector?.(":scope > code")); if (more) more.append("\n" + raw.trimEnd()); else li.append(line.startsWith("=> ") ? el("div", {className: "gives"}, "returns ", el("code", {}, line.slice(3))) : gapped || /^\w+\(.*\)$/.test(line) ? el("code", {className: "call"}, line) : el("p", {}, inline(line))); } gapped = !line; continue; }
    if (line === "```example") { out.push(ex = el("ol", {className: "example"})); list = para = null; gapped = true; }
    else if (!line) { para = null; list = null; table = null; }
    else if (line[0] === "|") { const cells = line.slice(1, -1).split("|").map(c => c.trim()); if (cells.every(c => /^-+$/.test(c))) continue; const head = !table; if (head) out.push(table = el("table", {className: "cases"})); table.append(el("tr", {}, cells.map(c => el(head ? "th" : "td", {}, inline(c))))); }
    else if (line.startsWith("## ")) { out.push(el("h2", {}, inline(line.slice(3)))); list = para = null; }
    else if (item) { const tag = item[1] === "- " ? "UL" : "OL"; if (list?.tagName !== tag) out.push(list = el(tag)); list.append(el("li", {}, inline(item[2]))); para = null; }
    else if (list && /^\s/.test(raw)) list.lastChild.append(" ", ...inline(line));
    else { list = null; if (para) para.append(" ", ...inline(line)); else out.push(para = el("p", {}, inline(line))); }
  }
  return out;
}
function sidebar() {
  const names = steps ? ["Step through", "Java book", G.assistant && "Ask"] : [level.base && "Goals", "Brief", "Hints", level.phrasebook.length && "Python to Java", "Java book", G.assistant && "Ask", (lastTest || lastRun && !lastRun.errors && !(level.base && lastRun.passed)) && "Results"].filter(Boolean); if (!names.includes(side)) side = names[0]; $("sidebody").classList.toggle("talking", side === "Ask");
  $("sidetabs").replaceChildren(...names.map(n => { const b = el("button", {role: "tab", onclick: () => { side = n; sidebar(); }}, n); b.title = {"Java book": key("Mod+B"), Ask: key("Mod+J")}[n] || ""; b.setAttribute("aria-selected", n === side); return b; }));
  const seen = (session.hints ||= {})[level.id] || 0, box = $("sidebody"); Book.leave(); if (side === "Java book") { box.replaceChildren(Book.root); Book.back(); return; }
  if (side === "Ask") { if (!Ask.root.isConnected) box.replaceChildren(Ask.root); Ask.open(); return; }
  const make = {
    "Goals": () => [el("h1", {}, level.title), el("p", {}, level.goals.length > 1 ? "Your code works. Now make it better, one goal at a time. No single version has to meet them all." : "Your code works. Now make it better."), ...level.goals.map(extraGoal), el("p", {className: "quiet"}, "This is a copy of the code you passed with, so your real exchange doesn't change. The copy still has to trade correctly. A goal stays done once you've met it.")],
    "Brief": () => [el("h1", {}, level.title), goal(level) && el("p", {className: "aim"}, el("b", {}, goal(level)[0]), goal(level)[1]), ...rich(level.brief), Path.scene[level.id] && button("Why this level: " + Path.scene[level.id].name.toLowerCase(), scene), LESSON[level.id] && button("Explain this level", explainLevel)].filter(Boolean),
    "Hints": () => level.base ? level.goals.flatMap(g => { const k = level.id + " " + g.id, n = session.hints[k] || 0; return [el("h2", {}, g.name), ...g.hints.slice(0, n).map(h => el("div", {className: "hint"}, inline(h))), n < g.hints.length ? button(n ? "Another hint" : "Show the first hint", () => { session.hints[k] = n + 1; remember(); const y = box.scrollTop; sidebar(); box.scrollTop = y; }) : button("Show the solution", () => solution(g.id))]; }) : [el("p", {className: "quiet"}, "Take one at a time. Each gives away a little more."), ...level.hints.slice(0, seen).map(h => el("div", {className: "hint"}, inline(h))), seen < level.hints.length ? button(seen ? "Another hint" : "Show the first hint", () => { session.hints[level.id] = seen + 1; remember(); sidebar(); }) : button("Show the solution", solution)],
    "Python to Java": () => [el("table", {}, level.phrasebook.map(([a, b]) => el("tr", {}, el("td", {}, a), el("td", {}, b))))],
    "Results": () => lastTest ? testPanel() : [el("h1", {}, lastRun.passed ? "Passed" : "Not yet"), ...goals(lastRun), problemText(lastRun.problem), ...scores(lastRun)],
    "Step through": stepPanel,
  }; box.replaceChildren(...make[side]().flat().filter(Boolean)); box.scrollTop = 0;
}
/** Opens the Ask tab with the cursor in it. */
function question() { if (!level || !G.assistant) return; if (screen !== "code") show("code"); side = "Ask"; sidebar(); Ask.focus(); }
/** Opens the Java book beside the code, at the word under the cursor or the selected text if there is one. */
function book(word) {
  if (!level) return; if (screen !== "code") show("code"); const cm = ide.cm;
  if (word === undefined && cm.hasFocus()) { const w = cm.findWordAt(cm.getCursor()); word = (cm.getSelection() || cm.getRange(w.anchor, w.head)).trim(); if (!/^\w[^\n]{1,40}$/.test(word)) word = ""; }
  side = "Java book"; sidebar(); Book.look(word);
}
const counted = (g, n) => `${n.toLocaleString("en")} ${n === 1 ? g.one : g.many}`;
/** One extra goal: whether it's done, and what the last run counted. */
function extraGoal(g) {
  const done = level.met.includes(g.id), now = lastRun?.level === level.id && lastRun.passed && !lastRun.old && lastRun.extras.find(x => x.id === g.id);
  return el("section", {className: "extra" + (done ? " done" : "")}, el("h2", {}, el("i"), g.name, done && el("small", {}, "Done")), el("p", {}, inline(g.why)), now ? el("p", {className: "count" + (now.met ? " met" : "")}, el("b", {}, counted(g, now.value)), now.met ? "" : done ? " in this version" : `, at most ${g.most}`) : !done && el("p", {className: "count"}, "Run to count yours"),
    el("p", {className: "pages"}, icon("book", 17), g.book.map(n => button(n, () => book(n), "", {title: "Open this page of the Java book"}))));
}
// Code that crashed or hung was never fully checked, so nothing gets a green light.
const goals = r => r.goals.map(g => { const cut = g.ok && r.problem; return el("div", {className: "goal" + (cut ? " cut" : g.ok ? "" : " no")}, el("i"), el("span", {}, g.name, !g.ok ? el("small", {}, g.detail) : cut ? el("small", {}, "Not fully checked, because your code stopped") : "")); });
const problemText = p => p && el("div", {className: "goal no"}, el("i"), el("span", {}, p.message, p.line && !docs.get(p.file.replace(".java", ""))?.lent ? button("Go to line " + p.line, () => { show("code"); jump(p.file, p.line); }, "key") : "", el("small", {}, p.explain)));
// Medals are only for code that works.
const scores = r => r.scores.map(s => { const m = {"": 0, bronze: 1, silver: 2, gold: 3}[s.medal], f = Market.fmt[s.unit]; if (!r.passed) return el("div", {className: "best"}, s.name, el("b", {}, f(s.value))); return el("div", {className: "best"}, s.name, el("b", {}, f(s.value), s.medal && el("span", {className: "dot " + s.medal, title: s.medal}), m < 3 && el("small", {className: "dim"}, `${["bronze", "silver", "gold"][m]} at ${f(s.limits[m])}`))); });
function jump(file, line, col = 1) { const n = file.replace(".java", ""); if (n && docs.has(n)) openFile(n); if (docs.get(n)?.lent) return; ide.goTo(line, col); ide.focus(); }
function problems(list) { const p = $("problems"); p.hidden = !list.length; Panes.lay("desk"); p.replaceChildren(...list.map(e => el("button", {onclick: () => jump(e.file, e.line, e.col)}, el("code", {}, `${e.file.replace(".java", "")} ${e.line}`), el("span", {}, e.message.split("\n")[0]), e.explain && el("small", {}, e.explain)))); }

async function run() {
  if (busy || !level) return; if (steps) stopSteps(); busy = true; body.classList.add("busy"); show("code"); wallCode(); Wave.start($("run"), session.settings.still);
  try {
    if (!await saveAll()) return; const l = level, r = await api("run", {level: l.id}, ""), before = passed(l), met = l.met, old = l.progress?.best || {}; await refresh(); lastTest = null; lastRun = r; r.level = l.id;
    if (r.status === "compile") { problems(r.errors); ide.setErrors(r.errors); Sound.play("error"); tabs(); const e = r.errors[0]; busy = false; codeBar(); wallCode(); if (e.line) jump(e.file, e.line, e.col); return; }
    problems([]); ide.setErrors([]); r.first = r.passed && !before; r.old = false; r.records = r.scores.filter(s => old[s.name] && (s.lower ? s.value < old[s.name].value : s.value > old[s.name].value)).map(s => s.name); r.shown = false; busy = false; side = "Results";
    if (l.base && r.passed) { // the trades are right, so only the counts are news
      const fresh = level.met.filter(x => !met.includes(x)).length; side = "Goals"; show("code"); Led.text(fresh ? "GOAL MET" : "STILL TRADES", `${level.met.length} OF ${level.goals.length}`, fresh ? "buy" : "plain"); if (fresh) Sound.play("pass"); return; }
    if (!r.events.length) { side = "Results"; show("code"); Sound.play("wrong"); Led.text("STOPPED", "", "bad"); return; } $("verdict").hidden = true; Market.load(r); show("market");
  } catch (e) { if (e.message !== "offline") toast(e.message); }
  finally { busy = false; Wave.stop(); body.classList.remove("busy"); if (screen === "code") { codeBar(); if (!lastRun?.problem && !(level?.base && lastRun?.passed)) wallCode(); } }
}
/** Small tests for each method, apart from the market. They say nothing about passing the level. */
async function tests() {
  if (busy || !level?.tested?.length) return; if (steps) stopSteps(); busy = true; body.classList.add("busy"); show("code"); wallCode(); Wave.start($("test"), session.settings.still); let done = null;
  try {
    if (!await saveAll()) return; const l = level, r = await api("test", {level: l.id}, "");
    if (r.status === "compile") { lastTest = null; lastRun = r; r.level = l.id; problems(r.errors); ide.setErrors(r.errors); Sound.play("error"); const e = r.errors[0]; if (e.line) jump(e.file, e.line, e.col); return; }
    problems([]); ide.setErrors([]); if (lastRun?.errors) lastRun = null; r.level = l.id; r.old = false; r.passed = r.cases.every(c => c.state === "ok"); lastTest = r; side = "Results"; done = r;
  } catch (e) { if (e.message !== "offline") toast(e.message); }
  finally { busy = false; Wave.stop(); body.classList.remove("busy"); if (screen === "code") { codeBar(); if (done) wallTests(done); else wallCode(); } }
}
const byMethod = r => [...new Set(r.cases.map(c => c.method))].map(name => { const all = r.cases.filter(c => c.method === name); return {name, all, ok: all.filter(c => c.state === "ok").length, bad: all.find(c => c.state === "bad"), blocked: all.find(c => c.state.startsWith("blocked")), unwritten: all[0].state === "unwritten"}; });
function wallTests(r) { const m = byMethod(r), bad = m.find(x => x.bad), ok = m.filter(x => x.ok === x.all.length).length; Led.text(bad ? bad.name : "TESTS PASS", `${ok} OF ${m.length}`, bad ? "bad" : "buy"); Sound.play(bad ? "wrong" : "pass"); }
/** Each method with its test cases. The first problem of each method is open. */
function testPanel() {
  const m = byMethod(lastTest), works = m.filter(x => x.ok === x.all.length).length;
  return [el("h1", {}, `${works} of ${m.length} methods work`), lastTest.old && el("p", {className: "quiet"}, "Your code has changed since these tests."), ...m.map(x => {
    const state = x.unwritten ? "Not written yet" : x.ok === x.all.length ? "Works" : `${x.ok} of ${x.all.length} right`, d = el("details", {className: "tested " + (x.bad ? "no" : x.ok === x.all.length ? "ok" : "cut"), open: !!x.bad}, el("summary", {}, el("i"), el("b", {}, x.name), el("small", {}, state)));
    if (x.unwritten) d.append(el("p", {className: "quiet"}, "It only returns a fixed value so far, so its tests wait:")); d.append(...x.all.map(c => testCase(c, c === x.bad))); return d; }),
    el("p", {className: "quiet"}, "To pass the level, press Run. It plays a whole market day" + (/speed|fast/i.test(level.problem + (goal(level)?.[0] || "")) ? " and times your code." : "."))].filter(Boolean);
}
function testCase(c, open) {
  const [state, by] = c.state.trim().split(/\s+/), p = c.problem, d = el("details", {className: "case " + (state === "ok" ? "ok" : state === "bad" ? "no" : "cut"), open}, el("summary", {}, el("i"), el("span", {}, c.name)));
  const line = (label, text, cls = "") => el("div", {className: cls}, el("small", {}, label), el("code", {}, text));
  if (state === "blocked") d.append(el("p", {className: "quiet"}, ...inline(`This also needs \`${by}\`, which isn't right yet. So it says nothing about \`${c.method}\`.`)));
  if (state === "unchecked") d.append(el("p", {className: "quiet"}, "Not tried, because an earlier test never finished."));
  if (c.calls.length || p) d.append(el("div", {className: "calls"}, c.calls.flatMap(x => [el("code", {className: "call"}, x.call), x.got !== undefined && line("returned", x.got, x.ok ? "" : "bad"), !x.ok && line("should be", x.want, "good")]), p && p.call && el("code", {className: "call"}, p.call), p && el("div", {className: "bad"}, el("p", {}, p.message), p.explain && el("p", {className: "quiet"}, p.explain), p.line > 0 && button("Go to line " + p.line, () => jump(p.file, p.line), "key"))));
  if (c.prints) d.append(el("small", {}, "Your code printed"), el("pre", {}, c.prints.trimEnd())); return d;
}
async function solution(goal) { const f = await api("solution", {level: level.id, ...(typeof goal === "string" && {goal})}), names = Object.keys(f); const d = $("dialog"); d.className = "wide"; d.replaceChildren(el("h1", {}, "One way to do it"), el("p", {}, "Yours can look quite different. Try closing this and writing it from memory."), ...names.flatMap(n => [el("h3", {}, n + ".java"), el("pre", {style: "font:14px/1.55 var(--mono);white-space:pre-wrap;background:var(--bg);padding:14px;border-radius:8px"}, f[n])]), el("div", {className: "row"}, button("Close", () => d.close(), "key hot"))); d.showModal(); d.scrollTop = 0; }
function ask(head, text, hint, fn) { const d = $("dialog"), i = el("input", {placeholder: hint, style: "width:100%;padding:12px;border-radius:8px;border:1px solid var(--line);background:var(--bg)", autocomplete: "off", spellcheck: false}), err = el("p", {className: "bad", style: "margin:8px 0 0"}); i.setAttribute("aria-label", hint); d.className = ""; d.replaceChildren(el("form", {onsubmit: async e => { e.preventDefault(); const m = await fn(i.value); if (m) err.textContent = m; else d.close(); }}, el("h1", {}, head), el("p", {}, text), i, err, el("div", {className: "row"}, el("button", {className: "key hot"}, "Create"), button("Cancel", () => d.close(), "key", {type: "button"})))); d.showModal(); i.focus(); }
function confirmBox(head, text, yes, fn) { const d = $("dialog"); d.className = ""; d.replaceChildren(el("h1", {}, head), el("p", {}, text), el("div", {className: "row"}, button(yes, () => { d.close(); fn(); }, "key hot"), button("Cancel", () => d.close()))); d.showModal(); }
function startOver() { const l = level; confirmBox("Start " + l.title + " over?", l.base ? "You'll get the code you passed with again. Your current code stays in History, and goals you've met stay done." : `${l.writes.map(f => f + ".java").join(" and ")} will go back to how the level began. Your current code stays in History.`, "Start over", async () => { if (!await saveAll()) return; for (const f of l.writes) { if (docs.has(f)) { await api("delete", {folder: l.folder, file: f}, ""); ide.close(f); docs.delete(f); } } lastRun = null; await open(l); toast("Started over. The old code is in History."); }); }

async function history() {
  const doc = docs.get(showing); if (!doc || doc.readOnly) return; await saveAll(); const {versions} = await api("history", {folder: doc.folder, file: doc.name}), d = $("dialog"), pre = el("pre", {}, "Pick a version to see what's different from now."), restore = button("Restore this version", () => {}, "key hot", {disabled: true}), list = el("ul");
  const when = v => { const t = new Date(v.slice(0, 4), v.slice(4, 6) - 1, v.slice(6, 8), v.slice(9, 11), v.slice(11, 13), v.slice(13, 15)); return t.toLocaleString([], {month: "short", day: "numeric", hour: "numeric", minute: "2-digit", second: "2-digit"}); };
  list.append(...versions.map(v => el("li", {}, button(when(v), async e => { list.querySelectorAll("button").forEach(b => b.removeAttribute("aria-current")); e.currentTarget.setAttribute("aria-current", "true"); const {code} = await api("history", {folder: doc.folder, file: doc.name, version: v}); pre.replaceChildren(...diff(doc.text, code)); restore.disabled = false; restore.onclick = () => { put(doc.name, code); d.close(); toast("Restored. Undo brings back what you had."); }; }, ""))));
  d.className = "wide"; d.replaceChildren(el("h1", {}, doc.name + ".java"), versions.length ? el("div", {className: "versions"}, list, pre) : el("p", {}, "No older versions yet. One is kept each time you run or test."), el("div", {className: "row"}, versions.length > 0 && restore, button("Close", () => d.close()))); d.showModal();
}
/** Line by line difference: green lines come back, red lines go away. */
function diff(now, then) { const a = now.split("\n"), b = then.split("\n"), m = a.length, n = b.length; if (m * n > 4e6) return [then]; const t = Array.from({length: m + 1}, () => new Uint16Array(n + 1)); for (let i = m - 1; i >= 0; i--) for (let j = n - 1; j >= 0; j--) t[i][j] = a[i] === b[j] ? t[i + 1][j + 1] + 1 : Math.max(t[i + 1][j], t[i][j + 1]); const out = []; let i = 0, j = 0; while (i < m || j < n) { if (i < m && j < n && a[i] === b[j]) { out.push(a[i] + "\n"); i++; j++; } else if (j < n && (i === m || t[i][j + 1] >= t[i + 1][j])) out.push(el("ins", {}, (b[j++] || " "))); else out.push(el("del", {}, (a[i++] || " "))); } return out; }

// ---------------------------------------------------------------- stepping through one order
async function trace() {
  const ev = Market.at, r = lastRun; if (r.old) { toast("Your code has changed since this run. Run it again first."); return; } Led.text("RECORDING", "", "fact");
  let t; try { t = await api("trace", {level: r.level, seed: r.seed, event: ev}, ""); } catch (e) { toast(e.message); return; } if (!t.steps?.length) { toast(t.note || "Your code didn't run during this event"); show("market"); return; }
  steps = t; steps.head = r.events[ev].head; stepAt = 0; side = "Step through"; show("code"); step(0);
}
function step(i) { stepAt = Math.max(0, Math.min(steps.steps.length - 1, i)); const s = steps.steps[stepAt], n = s.file.replace(".java", ""); if (showing !== n && docs.has(n)) openFile(n); ide.showStep(s.line); sidebar(); wallCode(); }
function stopSteps() { steps = null; ide.clearStep(); side = "Results"; sidebar(); codeBar(); wallCode(); }
function stepPanel() {
  const s = steps.steps[stepAt], rows = v => el("table", {className: "vars"}, v.map(x => el("tr", {className: x.changed ? "changed" : ""}, el("td", {}, x.name), el("td", {}, x.value)))), r = el("input", {type: "range", min: 0, max: steps.steps.length - 1, value: stepAt, oninput: e => { const v = +e.target.value; step(v); $("sidebody").querySelector("input").focus(); }}); r.setAttribute("aria-label", "Step");
  return [el("p", {}, steps.head), el("p", {className: "quiet"}, `${s.method}, line ${s.line}. Step ${stepAt + 1} of ${steps.steps.length}${steps.truncated ? ", cut short" : ""}.`), r, el("div", {className: "row"}, button("Back", () => step(stepAt - 1)), button("Next line", () => step(stepAt + 1), "key hot"), button("Done", () => { stopSteps(); show("market"); })), s.vars.length > 0 && el("h3", {}, "Variables"), s.vars.length > 0 && rows(s.vars), s.fields?.length > 0 && el("h3", {}, "Fields"), s.fields?.length > 0 && rows(s.fields)];
}

// ---------------------------------------------------------------- market
let mstate = {};
Market.on = {
  change(s) { mstate = s; if (screen === "market") marketState(); }, bad() { verdict(); },
  end() { verdict(); if (lastRun?.passed && !lastRun.shown) { lastRun.shown = true; setTimeout(() => { if (screen === "market") won(); }, 500); } },
};
function marketBar() {
  const scrub = el("input", {type: "range", id: "scrub", min: 0, max: Market.result.events.length - 1, oninput: e => Market.seek(+e.target.value)}), marks = el("canvas", {id: "marks"}); scrub.setAttribute("aria-label", "Event");
  bar(button(["Back to code", el("kbd", {}, "esc")], () => show("code"), "key hot"), button("Play", () => Market.toggle(), "key", {id: "play"}), button("‹", () => Market.prev(), "key", {ariaLabel: "Previous event"}), button("›", () => Market.next(), "key", {ariaLabel: "Next event"}), el("p", {id: "count"}), el("div", {className: "scrub"}, marks, scrub), button(Market.speed + "×", cycle, "key", {id: "speed", ariaLabel: "Playback speed"}), button("Skip to end", () => Market.end(), "key optional"), button("Step through this", trace, "key", {id: "trace"}));
  const c = marks.getContext("2d"); marks.width = Market.result.events.length; marks.height = 1; marketState();
}
function marketState() {
  if (!$("play")) return; face($("play"), mstate.playing ? "Pause" : mstate.ended ? "Replay" : "Play"); $("count").textContent = `${mstate.n + 1} of ${mstate.total}`; $("scrub").value = mstate.n; const c = $("marks").getContext("2d"), to = mstate.part ? mstate.n : mstate.n - 1; c.clearRect(0, 0, 1e4, 9); c.fillStyle = "#ff7463"; Market.result.events.forEach((e, i) => { if (e.bad && i <= to) c.fillRect(i, 0, 1, 1); });
  if (mstate.playing) $("verdict").hidden = true;
}
function cycle() { const v = {1: 3, 3: 10, 10: 1}[Market.speed] || 1; Market.speed = v; session.settings.speed = v; remember(); $("speed").textContent = v + "×"; }
function verdict() {
  const r = lastRun, v = $("verdict"), at = Market.firstBad(), all = mstate.ended, e = r.events[mstate.n]; v.hidden = false; const why = e?.lines.filter(l => l.tone === "bad").map(l => l.text) || [];
  const day = r.firstDay ? "" : " This is a second day your code hadn't seen."; v.replaceChildren(...[el("div", {}, el("h2", {}, r.passed ? "Passed" : all ? "Not yet" : "First problem")), all ? el("div", {className: "goals"}, goals(r), problemText(r.problem)) : el("p", {style: "flex:1"}, el("span", {className: "bad"}, why.join(" ")), day), all && at >= 0 && button("First problem", () => { Market.seek(at); verdict(); }), !all && button("Keep watching", () => Market.toggle()), all && r.passed && button("Next level", () => won())].filter(Boolean)); Market.settle();
}
function won() {
  const r = lastRun, l = level, n = after(l), d = $("dialog"), end = (r.first || n && main().indexOf(n) === main().indexOf(l) + 1) && Path.finale[l.id], [have, why] = Path.story[l.id] || []; Sound.play("pass"); Led.text("PASSED", l.id.replace("job-", "JOB "), "buy"); d.className = "";
  const live = () => { d.close(); at = end.set; business(end.set, end.day, "", l.id, "finale"); }, part = (head, text) => text ? [el("h3", {}, head), el("p", {}, text)] : [];
  d.replaceChildren(...[el("h1", {}, l.title + " passed"), have ? el("p", {}, have) : el("p", {}, r.first && !optional(l) ? `${main().filter(passed).length} of ${main().length} levels passed.` : r.records.length ? "A new best." : "Still working."), ...scores(r), el("p", {className: "quiet", style: "margin:16px 0 0"}, `Checked over ${r.days} different market day${r.days === 1 ? "" : "s"}.`),
    ...(end ? part("Now see it work: " + end.name.toLowerCase(), end.say) : n ? part("What's next", why) : []),
    el("div", {className: "row"}, end ? button(end.button, live, "key hot") : forward(l), end && n && button("Skip to " + (n.set === l.set ? (goal(n)?.[0] || n.title).toLowerCase() : "the next station"), () => { d.close(); n.set === l.set ? open(n) : arrive(n); }), button(scores(r).length ? "Make it faster or better" : "Keep working on this", () => { d.close(); show("code"); }), l.extra && button(`Extra goals: ${l.extra.goals.map(g => g.name.toLowerCase()).join(", ")}`, () => { d.close(); open(l.extra); }), n && button("All levels", () => { d.close(); show("levels"); }))].filter(Boolean)); d.showModal(); d.querySelector(".hot")?.focus();
}
/** Before a level that starts with trouble: what you have, what happens today, and what your job is. */
function scene() {
  const l = level, c = Path.scene[l?.id], d = $("dialog"); if (screen !== "code" || !c || d.open || Notes.open) return; noted("scene" + l.id); const code = () => { d.close(); if (!passed(l) && LESSON[l.id] && !session.notes?.["level" + l.id]) explainLevel(); else ide.focus(); };
  d.className = "scene"; d.replaceChildren(el("h1", {}, c.name), el("h3", {}, "What you have"), el("p", {}, c.have), el("h3", {}, "What happens today"), el("p", {}, c.today), el("h3", {}, "Your job"), el("p", {}, c.job), el("div", {className: "row"}, button(c.watch, () => { d.close(); at = c.set; business(c.set, c.day, "", l.id, "scene"); }, "key hot"), button("Go straight to the code", code))); d.showModal(); d.querySelector(".hot")?.focus();
}

// ---------------------------------------------------------------- settings and search
function apply() { const s = session.settings; Sound.volume(s.volume); Led.still(s.still); Market.still = s.still; Market.speed = s.speed; Market.pauseAtBad = s.pause; body.classList.toggle("still", s.still); body.dataset.colors = s.safe ? "safe" : ""; ide?.setFontSize(s.font); }
function options() {
  Led.text("SETTINGS"); const s = session.settings, set = (k, v) => { s[k] = v; apply(); remember(); }, pick = (k, opts) => opts[0][1] === "On" ? (b => { b.setAttribute("role", "switch"); b.setAttribute("aria-checked", s[k] === opts[0][0]); return b; })(el("button", {className: "switch", onclick: () => { set(k, opts[+(s[k] === opts[0][0])][0]); options(); }}, el("i"))) : el("div", {className: "set2"}, opts.map(([v, t]) => { const b = button(t, () => { set(k, v); options(); }, ""); b.setAttribute("aria-pressed", s[k] === v); return b; })), row = (n, about, c) => el("div", {className: "opt"}, el("div", {}, n, about && el("small", {}, about)), c), slide = (k, min, max, step, label) => { const i = el("input", {type: "range", min, max, step, value: s[k], oninput: e => { set(k, +e.target.value); if (k === "volume") Sound.play("trade", .5); }}); i.setAttribute("aria-label", label); return i; };
  $("settings").replaceChildren(el("div", {}, el("h1", {}, "Settings"), row("Code size", "", slide("font", 12, 22, 1, "Code size")), row("Sound", "Trades play a note that follows the price.", slide("volume", 0, 1, .05, "Sound volume")), row("Playback speed", "", pick("speed", [[1, "1×"], [3, "3×"], [10, "10×"]])), row("Pause at the first problem", "", pick("pause", [[true, "On"], [false, "Off"]])), row("Buy and sell colors", "Blue and yellow are easier to tell apart if you're color-blind.", pick("safe", [[false, "Green and amber"], [true, "Blue and yellow"]])), row("Motion", "", pick("still", [[false, "On"], [true, "Off"]])), row("Unlock every level", "Jump anywhere. Classes you haven't written yet are lent to you.", pick("open", [[true, "On"], [false, "Off"]])), row("Panels", "Drag the gap between two panels to resize them, and the dots in a corner to move one.", button("Put them back", () => { Panes.reset(); toast("Every panel is back in its place."); })), row("Your code", G.where, "")), el("div", {}, el("h1", {}, "Keyboard shortcuts"), el("div", {className: "keys"}, [["Run the market", key("Mod+Enter")], ["Compile and test each method", key("Shift+Mod+Enter")], ["Search everything", key("Mod+P")], ["Back to code", "esc"], ["Java book, at the word under the cursor", key("Mod+B")], ...(G.assistant ? [["Ask a question", key("Mod+J")]] : []), ["Play or pause the market", "space"], ["Previous or next event", "← →"], ...(ide.commands || []).filter(c => c.keys).map(c => [c.title, c.keys])].map(([a, b]) => el("div", {}, a, el("kbd", {}, b))))));
  bar(button("Menu", () => show("title")), level && button("Back to code", resume));
}
function palette() {
  const d = $("palette"), i = d.querySelector("input"), ul = d.querySelector("ul"); let sel = 0, hits = [];
  const items = [...(level ? [["Run", "command", run], ...(level.tested?.length ? [["Compile and test", "command", tests]] : [])] : []), ...(level && G.assistant ? [["Ask a question", "command", question]] : []), ...(level && ide.commands || []).map(c => [c.title, c.keys || "command", () => { show("code"); setTimeout(() => ide.command(c.id), 40); }]), ...(level ? [...docs.keys()].map(n => [n + ".java", "file", () => { show("code"); openFile(n); }]) : []), ...all.map(l => [l.title, "level " + l.id, () => open(l)]), ...all.filter(extras).map(l => [l.title + ": extra goals", "level " + l.id, () => open(l.extra)]), ...(level ? Book.entries.map(e => [e.name, "Java book", () => book(e.name), e.keys.join(" ")]) : []), ["Settings", "screen", () => show("settings")], ["All levels", "screen", () => show("levels")], ["Main menu", "screen", () => show("title")]];
  const pickIt = k => { d.close(); hits[k]?.[2](); }, draw = () => { const q = i.value.toLowerCase().split(/\s+/); hits = items.filter(x => q.every(w => (x[0] + " " + x[1] + " " + (x[3] || "")).toLowerCase().includes(w))).slice(0, 40); sel = Math.min(sel, Math.max(0, hits.length - 1)); ul.replaceChildren(...hits.map((h, k) => { const li = el("li", {role: "option", onclick: () => pickIt(k)}, h[0], el("small", {}, h[1])); li.setAttribute("aria-selected", k === sel); return li; })); ul.children[sel]?.scrollIntoView({block: "nearest"}); };
  i.value = ""; i.oninput = () => { sel = 0; draw(); }; i.onkeydown = e => { if (e.key === "ArrowDown" || e.key === "ArrowUp") { e.preventDefault(); sel = (sel + (e.key === "ArrowDown" ? 1 : hits.length - 1)) % (hits.length || 1); draw(); } else if (e.key === "Enter") { e.preventDefault(); pickIt(sel); } }; draw(); if (!d.open) d.showModal(); i.focus();
}
document.querySelectorAll("dialog").forEach(d => d.addEventListener("click", e => { if (e.target === d) { const r = d.getBoundingClientRect(); if (e.clientX < r.left || e.clientX > r.right || e.clientY < r.top || e.clientY > r.bottom) d.close(); } }));

addEventListener("keydown", e => {
  const mod = mac ? e.metaKey : e.ctrlKey, typing = e.target.closest("input,textarea,select,.CodeMirror"); if ($("dialog").open || $("palette").open) return;
  if (mod && e.key === "Enter") { e.preventDefault(); if (e.shiftKey) tests(); else run(); } else if (mod && (e.key === "p" || e.key === "k") && !e.shiftKey) { e.preventDefault(); palette(); } else if (mod && e.key === "j" && !e.shiftKey && level && G.assistant) { e.preventDefault(); question(); } else if (mod && e.key === "b" && !e.shiftKey && level) { e.preventDefault(); book(); } else if (mod && e.key === "s") { e.preventDefault(); saveAll().then(ok => ok && toast("Saved. The game also saves as you type.")); }
  else if (screen === "market" && !(typing && e.target.id !== "scrub")) { const k = e.key; if (k === "Escape") show("code"); else if (k === " " && e.target.tagName !== "BUTTON") { e.preventDefault(); Market.toggle(); } else if (k === "ArrowRight") { e.preventDefault(); Market.next(); } else if (k === "ArrowLeft") { e.preventDefault(); Market.prev(); } }
  else if (screen === "code" && steps && !typing) { if (e.key === "ArrowRight" || e.key === "ArrowDown") { e.preventDefault(); step(stepAt + 1); } else if (e.key === "ArrowLeft" || e.key === "ArrowUp") { e.preventDefault(); step(stepAt - 1); } else if (e.key === "Escape") { stopSteps(); show("market"); } }
  else if (screen === "title" && (e.key === "ArrowDown" || e.key === "ArrowUp")) { e.preventDefault(); const k = [...document.querySelectorAll("#title .item")], i = k.indexOf(document.activeElement); k[(i + (e.key === "ArrowDown" ? 1 : k.length - 1)) % k.length].focus(); }
  else if (screen === "floor") { if (e.key === "Escape") Notes.justClosed || leaveFloor(); else if (e.key === " " && e.target.tagName !== "BUTTON") { e.preventDefault(); Floor.toggle(); } else if (e.key === "ArrowRight" || e.key === "ArrowLeft") Floor.step(e.key === "ArrowRight" ? 1 : -1); }
  else if (e.key === "Escape" && (screen === "levels" || screen === "settings")) level ? resume() : show("title");
});
document.querySelectorAll("[data-go]").forEach(b => b.onclick = () => show(b.dataset.go));
$("quit").onclick = () => confirmBox("Quit Exchange?", "Everything is saved.", "Quit", async () => { await saveAll(); clearTimeout(remember.t); await api("session", {}, JSON.stringify(session)).catch(() => {}); await api("quit", {}, "").catch(() => {}); offline = true; window.close(); Led.big("GOODBYE", "YOU CAN CLOSE THIS WINDOW", "dim"); });

(async function start() {
  const s = await api("state"); session = s.session || {}; session.settings = {...SETTINGS, volume: .4, ...session.settings}; index(s);
  ide = IDE.create($("editor"), {
    api: (action, params = {}, text = "") => api("ide/" + action, {level: level.id, folder: level.folder, file: showing, ...params}, text), context: () => ({level: level?.id, folder: level?.folder, file: showing}),
    onChange: (text, name) => { if (lastRun) lastRun.edited = true; if (steps) stopSteps(); changed(name, text); }, onSave: saveAll, onRun: run, notify: toast,
    onOpen: (file, offset, text) => { openFile(file.replace(".java", ""), text); if (docs.get(file.replace(".java", ""))?.lent) offset = null; if (text !== undefined && offset != null) offset = Math.max(0, offset - (text.length - plainType(text).length)); if (offset != null) { const p = ide.cm.posFromIndex(offset); ide.goTo(p.line + 1, p.ch + 1); } ide.focus(); },
    onEdits: by => { for (const [n, edits] of Object.entries(by)) { const d = docs.get(n); if (!d || d.readOnly) continue; let t = d.text; for (const e of [...edits].sort((a, b) => b.from - a.from)) t = t.slice(0, e.from) + (e.text ?? e.insert ?? "") + t.slice(e.to); put(n, t); changed(n, t); } },
  });
  ide.cm.on("cursorActivity", () => { clearTimeout(Ask.wait); Ask.wait = setTimeout(() => Ask.look(), 150); });
  addEventListener("pagehide", () => Ask.unload());
  Ask.start({
    look: () => { const d = docs.get(showing), cm = ide.cm; return {level, file: showing, code: d?.text || "", line: cm.getCursor("from").line + 1, selected: cm.somethingSelected() ? cm.getSelection() : "", run: lastTest || (lastRun?.level === level?.id ? lastRun : null), types: [...docs.values()].filter(x => x.readOnly).map(x => x.text)}; },
    check: text => api("ide/check", {level: level.id, folder: level.folder, file: showing}, text).then(r => r.errors?.filter(e => e.file.replace(".java", "") === showing)),
    fetch: (path, text, signal) => fetch("/api/" + path, {method: "POST", body: text, signal, headers: {"X-Exchange-Token": TOKEN}}), book: name => book(name),
    unload: () => navigator.sendBeacon("/api/assistant?" + new URLSearchParams({token: TOKEN}), '{"do":"unload"}'), // also arrives when the window is closing
  });
  await Book.load(session.book, name => { session.book = name; remember(); }).catch(e => toast(e.message));
  Panes.add("code", $("code"), {side: [$("code").querySelector(".side"), "the instructions", [260, 160]], work: [$("code").querySelector(".work"), "the editor", [320, 220]]}, {dir: "row", of: ["side", "work"], size: [35, 65]});
  // The errors belong to the editor, so they always move with it.
  Panes.add("desk", $("desk"), {editor: [$("editor"), "", [200, 90]], problems: [$("problems"), "", [200, 70]]}, {dir: "col", of: ["editor", "problems"], size: [76, 24]}, () => { clearTimeout(Panes.wait); Panes.wait = setTimeout(() => { if (level) tabs(); ide.refresh(); }, 40); });
  Panes.add("market", $("market").querySelector(".space"), {log: [$("plog"), "the log", [200, 110]], inside: [$("pinside"), "Inside your code", [200, 110]], con: [$("pcon"), "the console", [180, 110]], graph: [$("pgraph"), "the graph", [260, 110]]}, {dir: "col", of: [{dir: "row", of: ["log", "inside", "con"], size: [130, 105, 95]}, "graph"], size: [76, 24]});
  Panes.add("levels", $("levels"), {map: [$("map"), "the map", [560, 340]], about: [$("about"), "the levels", [290, 160]]}, {dir: "row", of: ["map", "about"], size: [70, 30]});
  Panes.add("floor", $("floor"), {chart: [$("pchart"), "the graph", [380, 170]], pipe: [$("ppipe"), "the picture", [560, 220]], side: [$("fside"), "the money", [260, 160]]}, {dir: "row", of: [{dir: "col", of: ["chart", "pipe"], size: [52, 48]}, "side"], size: [76, 24]});
  Panes.load(session.panes, t => { session.panes = t; remember(); });
  apply(); show("title");
  const ev = new EventSource("/api/events?" + new URLSearchParams({token: TOKEN})); ev.onmessage = m => { const x = JSON.parse(m.data), [folder, name] = x.file.split("/"), d = docs.get(name); if (d && d.folder === folder) outside(d, x); };
})();
