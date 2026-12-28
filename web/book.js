"use strict";
/** The Java book: every topic in book.txt, searchable with Python or Java words. The page is kept, so it stays where you left it. */
const Book = (() => {
  const make = (tag, cls, ...kids) => { const e = document.createElement(tag); if (cls) e.className = cls; e.append(...kids.flat().filter(k => k || k === 0)); return e; };
  const press = (cls, act, ...kids) => { const b = make("button", cls, ...kids); b.type = "button"; b.onclick = act; return b; };
  const words = t => t.split(/(`[^`]+`)/).map(x => x[0] === "`" && x.length > 1 ? make("code", "", x.slice(1, -1)) : x);
  let groups = [], entries = [], byName = new Map(), open = null, query = "", moved = () => {};
  const input = make("input", "find"); input.type = "search"; input.placeholder = "Search in Python or Java"; input.spellcheck = false; input.autocomplete = "off"; input.setAttribute("aria-label", "Search the Java book");
  const page = make("div", "page"), root = make("div", "book", input, page);

  // ------------------------------------------------------------ reading book.txt
  function parse(text) {
    let e = null, ex = null;
    for (const l of text.split("\n")) {
      if (ex) { if (l === ".") ex = null; else if (l === "---") ex.at = "java"; else ex[ex.at].push(l.replace(/^ {2}/, "")); continue; }
      const m = l.match(/^(= |# |> |! |[a-z]+(?: members)?: ?)(.*)$/); if (!m) continue; const [, k, v] = m;
      if (k === "= ") groups.push({name: v, entries: []});
      else if (k === "# ") { e = {name: v, keys: [], cost: [], pick: [], rows: [], ex: [], warn: [], see: [], setup: [], rets: []}; groups.at(-1).entries.push(e); entries.push(e); byName.set(v, e); }
      else if (k === "py: ") e.keys = v.split(", "); else if (k === "see: ") e.see = v.split(", ");
      else if (k === "say: ") e.say = v; else if (k === "how: ") e.how = v; else if (k === "draw: ") e.draw = v; else if (k === "import: ") e.imports = v.split(", ");
      else if (k === "setup: ") e.setup.push(v); else if (k === "! ") e.warn.push(v); else if (k === "cost: ") e.cost.push(v.split(" | ")); else if (k === "pick: ") e.pick.push(v.split(" | "));
      else if (k === "> ") { const [java, py, text, cost, gives] = (v + " ").split(/ \| ?/).map(x => x.replaceAll("\\|", "|").trim()); e.rows.push({java, py, text, cost, gives, e}); }
      else if (k === "ret: ") { const [, still, type, call, back, text] = v.match(/^(static )?((?:Map\.)?[A-Z]\w*)\.(.+?) \| (.+?) \|\s*(.*)$/); e.rets.push({e, type, call, back, text, name: call.split("(")[0], shown: (still ? type + "." : "") + call}); }
      else if (k.startsWith("ex")) e.ex.push(ex = {title: v, py: [], java: [], at: "py"});
    }
  }

  // ------------------------------------------------------------ searching
  const plain = s => s.toLowerCase(), hasWord = (text, w) => { for (let i = text.indexOf(w); i >= 0; i = text.indexOf(w, i + 1)) if (!(/\w/.test(w[0]) && /\w/.test(text[i - 1] || " ")) && !(/\w/.test(w.at(-1)) && /\w/.test(text[i + w.length] || " "))) return true; return false; };
  const starts = (text, w) => { if (w.length < 3) return hasWord(text, w); for (let i = text.indexOf(w); i >= 0; i = text.indexOf(w, i + 1)) if (!/\w/.test(text[i - 1] || " ")) return true; return false; };
  const FILLER = new Set("a an the of in to how do i for with is java python from and".split(" "));
  function search(q) {
    q = plain(q.trim()); let parts = q.split(/[\s.()]+/).filter(Boolean); const useful = parts.filter(p => !FILLER.has(p)); if (useful.length) parts = useful;
    const topics = [], lines = [];
    for (const e of entries) {
      const name = plain(e.name), keys = e.keys.map(plain); let s = 0;
      if (name === q || name === q + "s") s = 100; else if (keys.includes(q)) s = 60 + (keys[0] === q ? 20 : 0) - keys.indexOf(q); else if (name.startsWith(q)) s = 50; else if (q.length > 1 && keys.some(k => k.startsWith(q))) s = 30; else if (q.length > 2 && (name.includes(q) || keys.some(k => k.includes(q)))) s = 20;
      else if (parts.length && parts.every(p => starts(name + " " + keys.join(" "), p))) s = 15;
      if (s) topics.push([s, e]);
      for (const r of e.rows) {
        const py = plain(r.py), java = plain(r.java), text = plain(r.text); let n = 0;
        if (hasWord(py, q)) n = 50 - py.length / 20; else if (hasWord(java, q)) n = 40 - java.length / 20; else if (q.length > 2 && (py.includes(q) || java.includes(q))) n = 25; else if (q.length > 2 && hasWord(text, q)) n = 20;
        else if (parts.length) { let sum = 0; for (const p of parts) { const v = starts(py, p) ? 5 : starts(java, p) ? 4 : starts(text, p) ? 3 : starts(name + " " + keys.join(" "), p) ? 1 : 0; if (!v) { sum = 0; break; } sum += v; } if (sum > parts.length) n = sum; }
        if (n) lines.push([n + s / 20, r]);
      }
      // A method's own name comes before lines that only use it.
      for (const m of e.rets) { const own = plain(m.name), full = plain(m.type) + "." + own, w = q.replace(/\(.*$/, ""); const n = own === w || full === w || full.endsWith("." + w) ? 60 : w.length > 2 && own.startsWith(w) ? 28 : parts.length > 1 && parts.every(p => own === p || plain(m.type + " " + e.name).includes(p)) && parts.includes(own) ? 58 : 0; if (n) lines.push([n + s / 20, {e, ret: m, java: "", py: ""}]); }
      // The longer examples, found by their title or their Python.
      for (const x of e.ex) { const py = plain(x.py.join("\n")), title = plain(x.title), at = x.py.findIndex(l => hasWord(plain(l), q)); const n = hasWord(title, q) ? 45 : at >= 0 && q.length > 1 ? 35 : parts.length && parts.every(p => starts(title + " " + py, p)) ? 6 : 0; if (n) lines.push([n + s / 20, {e, ex: x, java: "", py: x.title + ": " + (x.py[Math.max(0, at)] || "").trim()}]); }
    }
    const best = a => a.sort((x, y) => y[0] - x[0]).map(x => x[1]); return {topics: best(topics).slice(0, 6), lines: best(lines).slice(0, 30)};
  }

  // ------------------------------------------------------------ showing
  const JAVA = /(\/\/[^\n]*)|("(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*')|\b(abstract|boolean|break|case|catch|char|class|continue|default|do|double|else|enum|extends|final|finally|for|if|implements|import|instanceof|int|interface|long|new|null|private|protected|public|record|return|sealed|static|super|switch|synchronized|this|throw|throws|true|false|try|var|void|volatile|while)\b|\b([A-Z]\w*)\b|\b(\d[\d_.]*L?)\b/g;
  /** Long chains of calls may break before a dot. */
  const dots = t => t.split(/(?=\.[a-z])/).flatMap((p, i) => i ? [document.createElement("wbr"), p] : p);
  function paint(code) { const out = make("code", "java"); let at = 0; for (const m of code.matchAll(JAVA)) { out.append(...dots(code.slice(at, m.index))); const i = [1, 2, 3, 4, 5].find(k => m[k] !== undefined); out.append(make("span", "csktn"[i - 1], m[0])); at = m.index + m[0].length; } out.append(...dots(code.slice(at))); return out; }
  const gives = r => { if (!r.gives) return null; const i = r.java.endsWith(";") ? r.gives.indexOf(":") : -1; return make("p", "gives", i > 0 ? [make("code", "", r.gives.slice(0, i)), " is now "] : "gives ", make("code", "res", r.gives.slice(i + 1).trim())); };
  const lead = t => t[0].toUpperCase() + t.slice(1);

  // What a method gives back, in words where Java only has a letter.
  const LETTER = {E: "the element", T: "the element", K: "the key", V: "the value", void: "nothing"};
  const back = m => LETTER[m.back] ? make("span", m.back === "void" ? "none" : "", LETTER[m.back]) : make("code", "java", ...paint(m.back).childNodes);
  const returned = (m, full) => make("span", "ret", paint((full && !m.shown.startsWith(m.type) ? m.type + "." : "") + m.shown), make("span", "to", "→ ", back(m)));
  const returns = (e, row) => make("table", "returns", make("tbody", "", e.rets.map(m => make("tr", row?.ret === m ? "hit" : "", make("td", "", paint(m.shown)), make("td", "", back(m), m.text && make("small", "", words(m.text)))))));

  function index() {
    page.replaceChildren(...groups.flatMap(g => [make("h2", "", g.name), make("ul", "names", g.entries.map(e => make("li", "", press("", () => go(e.name), e.name, make("small", "", e.keys.slice(0, 3).join(", "))))))]));
  }
  function results() {
    const {topics, lines} = search(query);
    if (!topics.length && !lines.length) { page.replaceChildren(make("p", "quiet", `Nothing for "${query}". Try the name of a Python function or type, such as heappush or defaultdict.`)); return; }
    page.replaceChildren(...(topics.length ? [make("ul", "names", topics.map(e => make("li", "", press("", () => go(e.name), e.name, make("small", "", e.say.split(/(?<=\.) /)[0].replaceAll("`", ""))))))] : []),
      ...(lines.length ? [make("ul", "lines", lines.map(r => make("li", "", press("", () => go(r.e.name, r), r.ret ? returned(r.ret, true) : make("code", "py", r.py), r.java && paint(r.java), make("small", "", r.ret?.text ? words(r.ret.text) : r.e.name + (r.ex ? ", example" : ""))))))] : []));
  }
  function entry(e, row) {
    const back = press("back", () => { open = null; draw(); keep(); }, query ? "Back to results" : "All topics"), rows = new Map(); let here;
    const list = e.rows.map(r => { const li = make("li", "", paint(r.java), r.py && make("code", "py", r.py), make("p", "", words(r.text), r.cost && make("span", "cost", " " + r.cost)), gives(r)); if (r === row) { li.classList.add("hit"); here = li; } return li; });
    page.replaceChildren(...[back, make("h1", "", e.name), e.say && make("p", "", words(e.say)), e.imports && make("p", "quiet", "Needs ", make("code", "", e.imports.map(i => `import ${i};`).join(" ")), " at the top of the file."),
      e.pick.length && make("ul", "names", e.pick.map(([need, use, cost]) => make("li", "", press("", () => go(use), need, make("small", "", use + ", " + cost))))),
      e.draw && Draw[e.draw]?.(), e.how && [make("h2", "", "How it works"), make("p", "", words(e.how))],
      e.cost.length && [make("h2", "", e.cost[0][1].endsWith("bytes") ? "What it creates" : "How fast"), make("table", "costs", e.cost.map(([what, o]) => make("tr", "", make("td", "", words(what)), make("td", "", o))))],
      e.rets.length && [make("h2", "", "What each method returns"), returns(e, row)],
      e.name === "What methods return" && entries.filter(x => x.rets.length).map(x => [make("h2", "jump", press("", () => go(x.name), x.name)), returns(x)]),
      list.length && [make("h2", "", e.cost.length || e.setup.length ? "What you can do" : "In Java and in Python"), e.setup.length && make("div", "setup", make("p", "quiet", "Every line starts again from:"), make("pre", "", paint(e.setup.join("\n")))), make("ul", "calls", list)],
      e.ex.map(x => [(h => { if (row?.ex === x) { h.className = "at"; here = h; } return h; })(make("h2", "", x.title)), make("pre", "py", x.py.join("\n")), make("pre", "", paint(x.java.join("\n")))]),
      e.warn.length && [make("h2", "", "Watch out"), make("ul", "", e.warn.map(w => make("li", "", words(w))))],
      e.see.length && [make("h2", "", "See also"), make("p", "also", e.see.map(s => press("", () => go(s), s)))]].flat(3).filter(Boolean));
    return here || page.querySelector("tr.hit");
  }
  const scroller = () => root.parentElement; let top = 0;
  function draw(row) { const here = open ? entry(open, row) : query ? (results(), null) : (index(), null); const s = scroller(); if (s) { s.scrollTop = 0; if (here) here.scrollIntoView({block: here.tagName === "H2" ? "start" : "center"}); } }
  const keep = () => moved(open?.name || "");
  function go(name, row) { const e = byName.get(name); if (!e) return; open = e; draw(row); keep(); }
  input.oninput = () => { query = input.value.trim(); open = null; draw(); };
  input.onkeydown = e => { if (e.key === "Enter") { e.preventDefault(); page.querySelector(".names button,.lines button")?.click(); } else if (e.key === "Escape" && (query || open)) { e.preventDefault(); e.stopPropagation(); input.value = query = ""; open = null; draw(); keep(); } };

  // ------------------------------------------------------------ pictures
  const NS = "http://www.w3.org/2000/svg", svg = (tag, at, text) => { const e = document.createElementNS(NS, tag); for (const k in at) e.setAttribute(k, at[k]); if (text !== undefined) e.textContent = text; return e; };
  const picture = (h, note, ...parts) => { const s = svg("svg", {viewBox: `0 0 420 ${h}`, role: "img", "aria-label": note}); s.append(...parts.flat()); return make("figure", "", s, make("figcaption", "", note)); };
  const box = (x, y, w, t, cls = "") => [svg("rect", {x, y, width: w, height: 34, rx: 5, class: "b " + cls}), svg("text", {x: x + w / 2, y: y + 22, class: "v " + cls}, t)], note = (x, y, t, cls = "") => svg("text", {x, y, class: "m " + cls}, t), line = (x1, y1, x2, y2, cls = "") => svg("path", {d: `M${x1} ${y1}L${x2} ${y2}`, class: "l " + cls});
  const arrow = (x1, y1, x2, y2, cls = "") => { const a = Math.atan2(y2 - y1, x2 - x1), p = d => `${x2 - 7 * Math.cos(a + d)} ${y2 - 7 * Math.sin(a + d)}`; return svg("path", {d: `M${x1} ${y1}L${x2} ${y2}M${p(.5)}L${x2} ${y2}L${p(-.5)}`, class: "l " + cls}); };
  const node = (x, y, t, cls = "") => [svg("circle", {cx: x, cy: y, r: 18, class: "b " + cls}), svg("text", {x, y: y + 5, class: "v " + cls}, t)];
  const TREE = [[210, 24], [110, 84], [310, 84], [60, 144], [160, 144], [260, 144], [360, 144]], tree = (vals, hot) => [...vals.slice(1).map((_, i) => line(...TREE[(i / 2) | 0], ...TREE[i + 1], hot.includes(i + 1) && hot.includes((i / 2) | 0) ? "hot" : "")), ...vals.flatMap((v, i) => node(...TREE[i], v, hot.includes(i) ? "hot" : ""))];
  const Draw = {
    array: () => picture(66, "Position 2 is found by counting, without looking at the others. A list keeps some spare room at the end.", [3, 1, 2, 5, 9, "", "", ""].flatMap((v, i) => [...box(6 + i * 51, 4, 47, v, v === "" ? "off" : i === 2 ? "hot" : ""), note(29 + i * 51, 56, i)])),
    hash: () => picture(176, "The key's hash says which bucket to look in, so the other buckets don't matter.", box(6, 71, 74, "\"ACME\"", "hot"), arrow(84, 88, 150, 88, "hot"), note(117, 80, "hash"), [0, 1, 2, 3].flatMap(i => [...box(156, 4 + i * 44, 34, i, i === 2 ? "hot" : "")]), line(190, 109, 204, 109, "hot"), box(206, 92, 98, "ACME = 5", "hot"), line(190, 21, 204, 21), box(206, 4, 98, "BOLT = 2"), line(304, 21, 316, 21), box(318, 4, 98, "PINE = 7"), line(190, 153, 204, 153), box(206, 136, 98, "NOVA = 1")),
    tree: () => picture(168, "Looking for 50: more than 40, so go right. Less than 60, so go left. Every step rules out half of what's left.", tree([40, 20, 60, 10, 30, 50, 70], [0, 2, 5])),
    heap: () => picture(168, "Every parent comes before its children, so the smallest is at the top. Left and right are in no particular order.", tree([1, 3, 2, 7, 4, 5], [0]), note(268, 28, "next out", "left")),
    ring: () => picture(84, "The line runs from the front marker to the back marker, and continues at the start of the array when it reaches the end.", ["d", "e", "", "", "", "a", "b", "c"].flatMap((v, i) => box(6 + i * 51, 24, 47, v, v === "" ? "off" : i === 5 || i === 1 ? "hot" : "")), note(284, 16, "front"), note(80, 16, "back"), note(80, 76, "new ones go next to e"), note(284, 76, "a leaves first")),
    linked: () => picture(66, "Each one knows its neighbors. To take B out, A and C are joined to each other, and nothing else moves.", ["A", "B", "C", "D"].flatMap((v, i) => [...box(6 + i * 112, 24, 72, v, i === 1 ? "off" : ""), ...(i < 3 ? [arrow(82 + i * 112, 35, 114 + i * 112, 35, i < 2 ? "off" : ""), arrow(114 + i * 112, 47, 82 + i * 112, 47, i < 2 ? "off" : "")] : [])]), svg("path", {d: "M42 22C70 -2 238 -2 262 18M254 14L263 20L265 9", class: "l hot"})),
  };

  // ------------------------------------------------------------ pages for the assistant
  const COMMON = new Set("a an the of in to how do i for with is are was java python from and or my this that what why when does it its not can be on at if use would should instead between difference mean means get got level code method class line run error have has you your there out one two new way like me about using used which than then just into only same still after before because id call called calls happens never sent asking write whole give show please help".split(" "));
  let texts = null; // every topic as one searchable text, to see how rare a word is
  /** The pages that fit a question, short enough for a small model. Code is only used to choose between pages. */
  function relevant(question, selected, code) {
    texts ||= entries.map(e => plain([e.name, ...e.keys, e.say, ...e.rows.flatMap(r => [r.java, r.py, r.text]), ...e.ex.flatMap(x => [x.title, ...x.py, ...x.java]), ...e.warn].join("\n")));
    const q = plain(question), terms = [...new Set((question + " " + selected).match(/[A-Za-z_]\w+|==|\/\//g) || [])].map(plain).filter(w => !COMMON.has(w)).map(w => [w, texts.filter(t => hasWord(t, w)).length]).filter(x => x[1]).map(([w, n]) => [w, Math.log(1 + entries.length / n)]), scored = [];
    for (const e of entries) {
      const name = plain(e.name), keys = e.keys.map(plain), sum = (text, f = hasWord) => terms.reduce((n, [w, rare]) => n + (f(text, w) ? rare : 0), 0); let s = hasWord(q, name) ? 9 : 2.5 * sum(name, starts);
      s += 1.5 * sum(keys.join("\n")); for (const k of keys) if (k.includes(" ") ? hasWord(q, k) : terms.some(([w]) => w === k)) s += 3;
      const rows = e.rows.map(r => [2 * sum(plain(r.java)) + 1.5 * sum(plain(r.py)) + sum(plain(r.text), starts), r]).filter(x => x[0]).sort((a, b) => b[0] - a[0]), ex = e.ex.map(x => [2 * sum(plain(x.title)) + sum(plain(x.py.join("\n"))) + sum(plain(x.java.join("\n"))), x]).filter(x => x[0]).sort((a, b) => b[0] - a[0]), warn = Math.max(0, ...e.warn.map(w => sum(plain(w))));
      s += Math.min(9, Math.max(rows[0]?.[0] || 0, ex[0]?.[0] || 0)) + warn * (terms.some(([w]) => w.endsWith("exception")) ? 4 : 1);
      if (s >= 3 && [e.name, {ArrayList: "List", HashMap: "Map", HashSet: "Set", ArrayDeque: "Deque"}[e.name]].some(n => n && new RegExp("\\b" + n + "\\b").test(code))) s += 2;
      if (s >= 6) scored.push([s, e, rows.slice(0, 3).map(x => x[1]), ex[0]?.[0] > 3 ? ex[0][1] : null]);
    }
    scored.sort((a, b) => b[0] - a[0]); const best = scored.filter(x => x[0] >= scored[0][0] * .6).slice(0, 2);
    return {names: best.map(x => x[1].name), text: best.map(([, e, rows, x]) => [`[${e.name}] ${e.say}`, e.how, ...rows.map(r => `${r.java}  (Python: ${r.py})  ${r.text}${r.cost ? " " + r.cost : ""}`), x && x.java.length < 9 && `Python: ${x.py.join(" ")}\nJava: ${x.java.join(" ")}`, ...e.warn.map(w => [terms.reduce((n, [t, rare]) => n + (hasWord(plain(w), t) ? rare : 0), 0), w]).sort((a, b) => b[0] - a[0]).slice(0, 2).map(x => x[1])].filter(Boolean).join("\n")).join("\n\n")};
  }

  return {
    paint, relevant, known: w => { const p = plain(w); return entries.some(e => plain(e.name) === p || e.keys.some(k => plain(k) === p)); }, root, async load(name, onMove) { const r = await fetch("book.txt"); if (!r.ok) throw new Error("The Java book is missing"); parse(await r.text()); open = byName.get(name) || null; moved = onMove; draw(); },
    /** Opens the topic with this name, or searches for the word. Without a word it only moves the cursor to the search. */
    look(word) { if (word) { word = {List: "ArrayList", Map: "HashMap", Set: "HashSet", Deque: "ArrayDeque", Queue: "ArrayDeque"}[word] || word; const e = entries.find(x => plain(x.name) === plain(word)); if (e) { input.value = query = ""; go(e.name); } else { const {topics, lines} = search(word); if (topics.length || lines.length) { input.value = query = word; open = null; draw(); } } } input.focus({preventScroll: true}); input.select(); },
    go, search, get entries() { return entries; },
    /** The page's scroll position, kept while another tab is showing. */
    leave() { if (scroller()) top = scroller().scrollTop; }, back() { if (scroller()) scroller().scrollTop = top; },
  };
})();
