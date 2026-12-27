"use strict";
/**
 * The code editor: CodeMirror plus everything an IDE adds. The compiler answers the hard questions
 * through options.api(action, params, text). See IDE.create at the end for what the page can call.
 */
window.IDE = (() => {
  const mac = /Mac|iPhone|iPad/.test(navigator.platform), Pos = CodeMirror.Pos;
  const h = (tag, props = {}, ...kids) => { const e = Object.assign(document.createElement(tag), props); e.append(...kids.flat().filter(k => k != null && k !== false)); return e; };
  const aria = (e, attrs) => { for (const k in attrs) e.setAttribute(k, attrs[k]); return e; };
  const later = (fn, ms) => { let t; const f = (...a) => { clearTimeout(t); t = setTimeout(() => fn(...a), ms); }; f.cancel = () => clearTimeout(t); return f; };
  const keyText = k => k.split("-").map(x => ({Mod: mac ? "⌘" : "Ctrl", Alt: mac ? "⌥" : "Alt", Shift: mac ? "⇧" : "Shift", Ctrl: mac ? "⌃" : "Ctrl", Up: "↑", Down: "↓", Space: "Space"})[x] || x).join(mac ? "" : "+");
  const word = c => /[\w$]/.test(c || "");

  // -------------------------------------------------------------- colors for Java 21
  CodeMirror.defineMode("exchange-java", config => {
    const java = CodeMirror.resolveMode("text/x-java"), more = Object.fromEntries("record sealed permits yield var non-sealed".split(" ").map(w => [w, true]));
    const base = CodeMirror.getMode(config, {...java, keywords: {...java.keywords, ...more}});
    return Object.assign(Object.create(base), {token(stream, state) {
      const style = base.token(stream, state), text = stream.current();
      if (style !== "variable" && style !== "def" && style !== "type") return style;
      if (/^[A-Z][A-Z0-9_]+$/.test(text)) return "atom";
      if (/^[A-Z]/.test(text)) return "type";
      return style === "variable" && stream.peek() === "(" ? "call" : style;
    }});
  });

  /** The same rule as Complete.match in the server, so the list can narrow without asking again. */
  function match(label, typed) {
    if (!typed) return 1;
    if (label.startsWith(typed)) return label === typed ? 1100 : 1000;
    const l = label.toLowerCase(), t = typed.toLowerCase();
    if (l.startsWith(t)) return 900;
    if (t.length > 1 && (label[0] + label.slice(1).replace(/[^A-Z]/g, "")).toLowerCase().startsWith(t)) return 600;
    return t.length > 2 && l.includes(t) ? 300 : 0;
  }

  /** ${1:name} and $0 become places the Tab key visits. The same number twice is typed into together. */
  function parseSnippet(source) {
    let text = "", last = 0; const stops = {};
    source.replace(/\$\{(\d)(?::([^}]*))?\}|\$0/g, (all, n, name = "", at) => {
      text += source.slice(last, at); (stops[n || 0] ||= []).push([text.length, text.length + name.length]); text += name; last = at + all.length;
    });
    text += source.slice(last); stops[0] ||= [[text.length, text.length]];
    return {text, stops: Object.keys(stops).map(Number).sort((a, b) => (a || 99) - (b || 99)).map(n => stops[n])};
  }

  function create(root, options) {
    const opt = {api: () => Promise.resolve({}), context: () => ({}), onChange() {}, onSave() {}, onRun() {}, onOpen() {}, onEdits() {}, notify() {}, ...options};
    root.classList.add("ide");
    const bar = h("div", {className: "ide-bar", hidden: true}), box = h("div", {className: "ide-code"}), results = h("div", {className: "ide-results", hidden: true}), say = aria(h("div", {className: "ide-say"}), {"aria-live": "polite"});
    root.replaceChildren(bar, box, results, say);
    const docs = new Map(); let name = null, quiet = 0, problems = [], step = null;
    const cm = CodeMirror(box, {mode: "exchange-java", theme: "exchange", lineNumbers: true, indentUnit: 4, tabSize: 4, statementIndentUnit: 8, matchBrackets: true, undoDepth: 1000,
      autoCloseBrackets: {pairs: "()[]{}''\"\"", explode: "[]{}"}, gutters: ["ide-marks", "CodeMirror-linenumbers", "ide-folds"], cursorScrollMargin: 40, viewportMargin: Infinity, /* files are short, so every line stays ready and scrolling never shows a gap */ readOnly: true, dragDrop: false,
      configureMouse: (c, repeat, e) => ({addNew: e.altKey, moveOnDrag: false, unit: {single: "char", double: "word", triple: "line"}[repeat]})});
    const input = cm.getInputField(), here = () => cm.indexFromPos(cm.getCursor()), text = () => cm.getValue(), editable = () => name && !docs.get(name).readOnly;
    const ask = (action, params = {}, body = text()) => Promise.resolve(opt.api(action, {...opt.context(), file: name, ...params}, body)).catch(() => ({}));
    const place = (el, at, above) => { // popups are fixed, so the editor's edges can't clip them
      const c = cm.charCoords(at, "window"), r = el.getBoundingClientRect(), up = above ? c.top - r.height - 6 >= 0 : c.bottom + r.height + 6 > innerHeight && c.top - r.height - 6 >= 0;
      el.style.left = Math.max(8, Math.min(c.left, innerWidth - r.width - 8)) + "px"; el.style.top = (up ? c.top - r.height - 5 : c.bottom + 5) + "px";
    };
    const popup = (cls, ...kids) => { const p = h("div", {className: "ide-pop " + cls}, ...kids); p.addEventListener("mousedown", e => { if (!e.target.closest("input")) e.preventDefault(); }); root.append(p); return p; };

    // ------------------------------------------------------------ problems
    const marks = [];
    function range(e) {
      const line = Math.max(0, Math.min(cm.lineCount() - 1, (e.line || 1) - 1)), s = cm.getLine(line);
      let a = e.from != null ? cm.posFromIndex(e.from) : Pos(line, Math.min(e.col - 1, s.length)), b = e.to != null ? cm.posFromIndex(e.to) : Pos(line, Math.min(e.end - 1, s.length));
      if (CodeMirror.cmpPos(b, a) <= 0) b = Pos(a.line, a.ch + 1);
      if (b.line > a.line + 2) b = Pos(a.line, cm.getLine(a.line).length); // a whole method underlined helps nobody
      const l = cm.getLine(a.line); if (a.ch >= l.trimEnd().length) a = Pos(a.line, Math.max(0, l.trimEnd().length - 1));
      return [a, b];
    }
    const mine = () => problems.filter(p => (p.file || "").replace(".java", "") === name);
    function drawProblems() {
      cm.operation(() => {
        marks.splice(0).forEach(m => m.clear()); cm.clearGutter("ide-marks"); const lines = new Map();
        for (const p of mine()) { const [a, b] = range(p); p.at = [a, b]; marks.push(cm.markText(a, b, {className: p.warning ? "ide-warning" : "ide-error"})); (lines.get(a.line) || lines.set(a.line, []).get(a.line)).push(p); }
        for (const [line, list] of lines) { const bad = list.some(p => !p.warning), m = h("div", {className: bad ? "ide-mark" : "ide-mark warn"}); aria(m, {role: "img", "aria-label": (bad ? "Error: " : "Warning: ") + list.map(p => p.message.split("\n")[0]).join(". ")}); m.onmouseenter = () => card(problemCard(list), Pos(line, 0)); cm.setGutterMarker(line, "ide-marks", m); }
      });
    }
    const problemCard = list => list.map(p => h("div", {className: "ide-problem" + (p.warning ? " warn" : "")}, h("b", {}, p.message.split("\n")[0]), p.explain && h("p", {}, p.explain)));
    const reset = list => { problems = list; drawProblems(); };
    const check = later(async () => {
      if (!editable()) return; const doc = cm.getDoc(), gen = doc.changeGeneration(), r = await ask("check");
      if (cm.getDoc() !== doc || !doc.isClean(gen) || !r.errors) return;
      reset([...r.errors, ...(r.warnings || []).map(w => ({...w, warning: true}))]);
    }, 350);
    function nextProblem(by = 1) {
      const all = mine().filter(p => p.at).sort((a, b) => CodeMirror.cmpPos(a.at[0], b.at[0])); if (!all.length) return opt.notify("No problems in this file");
      const c = cm.getCursor(), p = by > 0 ? all.find(x => CodeMirror.cmpPos(x.at[0], c) > 0) || all[0] : all.findLast(x => CodeMirror.cmpPos(x.at[0], c) < 0) || all.at(-1);
      cm.setCursor(p.at[0]); show(p.at[0]); card(problemCard([p]), p.at[0]);
    }

    // ------------------------------------------------------------ completion
    let list = null, listId = 0;
    const typed = () => cm.getRange(list.start, cm.getCursor());
    function closeList() { listId++; if (!list) return; list.el?.remove(); cm.removeKeyMap(listKeys); list = null; for (const a of ["aria-activedescendant", "aria-controls", "aria-expanded"]) input.removeAttribute(a); }
    async function complete(asked) {
      if (!editable() || cm.somethingSelected() || cm.listSelections().length > 1) return;
      const c = cm.getCursor(), line = cm.getLine(c.line); let ch = c.ch; while (ch && word(line[ch - 1])) ch--;
      const same = list && list.start.line === c.line && list.start.ch === ch; if (!same) closeList(); const id = ++listId, doc = cm.getDoc(), before = cm.getRange(Pos(0, 0), Pos(c.line, ch));
      const r = await ask("complete", {pos: here(), ...(asked ? {asked: 1} : {})}), now = cm.getCursor();
      // Typing more of the same word is fine. Anything else makes this answer old.
      if (id !== listId || doc !== cm.getDoc() || now.line !== c.line || now.ch < ch || !/^[\w$]*$/.test(cm.getRange(Pos(c.line, ch), now)) || cm.getRange(Pos(0, 0), Pos(c.line, ch)) !== before) return;
      if (!r.items?.length) { closeList(); if (asked) opt.notify("No suggestions here"); return; }
      if (!list) { list = {sel: 0}; cm.addKeyMap(listKeys); }
      Object.assign(list, {start: Pos(c.line, ch), all: r.items, more: r.more, asked}); narrow();
    }
    function narrow() {
      const t = typed(); list.shown = list.all.map(i => [match(i.label.trim(), t), i]).filter(x => x[0]).map(([m, i]) => [m + i.score, i]).sort((a, b) => b[0] - a[0]).map(x => x[1]).slice(0, 60);
      if (!list.shown.length || !list.asked && list.shown.length === 1 && list.shown[0].insert === t) return closeList();
      list.sel = 0; drawList();
    }
    function drawList() {
      if (!list.el) { list.ul = aria(h("ul", {id: "ide-list"}), {role: "listbox", "aria-label": "Suggestions"}); list.help = h("p"); list.el = popup("ide-list", list.ul, list.help); }
      list.ul.replaceChildren(...list.shown.map((i, n) => aria(h("li", {id: "ide-item" + n, onclick: () => { list.sel = n; accept(); }, onmousemove: () => { if (list.sel !== n) { list.sel = n; choose(false); } }},
        h("i", {className: "k-" + i.kind, title: i.kind}, {method: "m", field: "f", variable: "v", constant: "c", type: "T", keyword: "k", snippet: "s", package: "p"}[i.kind] || ""), h("span", {}, h("b", {}, i.label.trim()), i.params), h("small", {}, i.detail + (typeof i.import === "number" ? ` +${i.import}` : ""))), {role: "option"})));
      aria(input, {"aria-controls": "ide-list", "aria-expanded": "true"}); choose(true); place(list.el, list.start);
    }
    function choose(scroll) {
      [...list.ul.children].forEach((li, n) => li.setAttribute("aria-selected", n === list.sel)); const i = list.shown[list.sel]; if (scroll) list.ul.children[list.sel].scrollIntoView({block: "nearest"});
      list.help.textContent = i.help || ""; list.help.hidden = !i.help; input.setAttribute("aria-activedescendant", "ide-item" + list.sel); list.top = list.el.getBoundingClientRect();
      if (scroll) place(list.el, list.start);
    }
    const move = by => () => { list.sel = Math.abs(by) === 1 ? (list.sel + by + list.shown.length) % list.shown.length : Math.max(0, Math.min(list.shown.length - 1, list.sel + by)); choose(true); };
    const listKeys = {Up: move(-1), Down: move(1), PageUp: move(-9), PageDown: move(9), Tab: () => accept(), Esc: closeList, Enter: () => { if (list.shown[list.sel].insert === typed()) { closeList(); return CodeMirror.Pass; } accept(); }};
    function accept() {
      const i = list.shown[list.sel], start = list.start, end = cm.getCursor(); closeList();
      cm.operation(() => {
        insert(i.insert, i.snippet, start, end); const add = i.import;
        if (add && typeof add === "object") cm.replaceRange(add.text, cm.posFromIndex(add.from), cm.posFromIndex(add.to), "complete");
      });
      cm.focus(); if (/\(\$0\)$/.test(i.insert)) signature(); else if (/\.$/.test(i.insert)) complete();
    }

    // ------------------------------------------------------------ snippets
    let stops = null;
    function insert(source, snippet, a, b) {
      endStops(); const s = snippet ? parseSnippet(source) : {text: source, stops: null}; cm.replaceRange(s.text, a, b, "complete");
      if (!s.stops) return cm.setCursor(cm.posFromIndex(cm.indexFromPos(a) + s.text.length)); const base = cm.indexFromPos(a), at = n => cm.posFromIndex(base + n);
      const groups = s.stops.map(g => g.map(([x, y]) => cm.markText(at(x), at(y), {inclusiveLeft: true, inclusiveRight: true, clearWhenEmpty: false, className: "ide-stop"})));
      stops = {groups, at: -1}; cm.addKeyMap(stopKeys); nextStop(1);
    }
    function nextStop(by) {
      stops.at = Math.max(0, stops.at + by); const g = stops.groups[stops.at].map(m => m.find()).filter(Boolean); if (!g.length) return endStops();
      cm.setSelections(g.map(r => ({anchor: r.from, head: r.to}))); if (stops.at === stops.groups.length - 1) endStops();
    }
    function endStops() { if (!stops) return; stops.groups.flat().forEach(m => m.clear()); stops = null; cm.removeKeyMap(stopKeys); }
    const stopKeys = {Tab: () => { closeList(); nextStop(1); }, "Shift-Tab": () => nextStop(-1), Esc: () => endStops()};

    // ------------------------------------------------------------ parameters
    let sig = null, sigId = 0;
    function closeSig() { sigId++; sig?.el.remove(); sig = null; }
    async function signature() {
      const id = ++sigId, doc = cm.getDoc(), gen = doc.changeGeneration(), at = here(), r = await ask("signature", {pos: at}); if (id !== sigId) return;
      if (doc !== cm.getDoc() || !doc.isClean(gen) || here() !== at) return; if (!r.signatures?.length) return closeSig();
      const first = Math.max(0, Math.min(r.active - 1, r.signatures.length - 4)), rows = r.signatures.slice(first, first + 4).map((s, n) => h("div", {className: n + first === r.active ? "on" : ""}, s.returns && h("small", {}, s.returns + " "), s.name + "(", ...s.params.flatMap((p, k) => [k ? ", " : "", n + first === r.active && k === r.param ? h("b", {}, p) : p]), ")"));
      const help = r.signatures[r.active].help; sig?.el.remove(); sig = {el: popup("ide-sig", ...rows, r.signatures.length > 4 && h("small", {}, `${r.signatures.length} versions`), help && h("p", {}, help))};
      aria(sig.el, {role: "tooltip"}); place(sig.el, cm.posFromIndex(r.at), true);
    }
    const followSig = later(() => sig && signature(), 60);

    // ------------------------------------------------------------ hover cards
    let cardEl = null, hoverId = 0, hoverKey = "", mouse = null;
    function closeCard() { hoverId++; hoverKey = ""; cardEl?.remove(); cardEl = null; }
    function card(kids, at) { closeCard(); cardEl = aria(popup("ide-card", ...kids), {role: "tooltip"}); place(cardEl, at); }
    async function describe(at, asked) {
      const line = cm.getLine(at.line) || "", bad = mine().filter(p => p.at && CodeMirror.cmpPos(p.at[0], at) <= 0 && CodeMirror.cmpPos(at, p.at[1]) <= 0);
      let a = at.ch, b = at.ch; while (a && word(line[a - 1])) a--; while (word(line[b])) b++;
      const key = at.line + ":" + a + ":" + bad.length; if (key === hoverKey && !asked) return; if (a === b && !bad.length) return closeCard();
      closeCard(); hoverKey = key; const id = hoverId, doc = cm.getDoc(), gen = doc.changeGeneration(), r = a === b ? {} : await ask("hover", {pos: cm.indexFromPos(Pos(at.line, a))}); if (id !== hoverId || doc !== cm.getDoc() || !doc.isClean(gen)) return;
      const kids = problemCard(bad); if (r.signature) kids.push(h("code", {}, r.signature), h("small", {}, [r.kind, r.where].filter(Boolean).join(" ")), r.doc && h("p", {}, r.doc), r.cost && h("p", {className: "cost"}, "Cost: " + r.cost));
      if (kids.length) { card(kids, Pos(at.line, a)); hoverKey = key; } else if (asked) opt.notify("Nothing to show here");
    }
    const hover = later(e => { if (!mouse || list || document.querySelector("dialog[open]")) return; const at = cm.coordsChar({left: e.clientX, top: e.clientY}, "window"); if (at.outside || at.xRel > 0 && at.ch >= cm.getLine(at.line).length) return closeCard(); describe(at); }, 320);
    const lines = cm.getScrollerElement();
    lines.addEventListener("mousemove", e => { mouse = e; root.classList.toggle("ide-link", mac ? e.metaKey : e.ctrlKey); if (e.buttons) return; if (e.target.closest(".CodeMirror-lines")) hover(e); });
    lines.addEventListener("mouseleave", () => { mouse = null; hover.cancel(); setTimeout(() => { if (cardEl && !cardEl.matches(":hover")) closeCard(); }, 200); });

    // ------------------------------------------------------------ going places
    const show = at => cm.scrollIntoView({from: Pos(Math.max(0, at.line - 4), 0), to: Pos(Math.min(cm.lineCount() - 1, at.line + 4), 0)}, 20);
    function goTo(line, col = 1) { const at = cm.clipPos(Pos(Math.max(1, line) - 1, Math.max(1, col) - 1)); cm.setCursor(at); const c = cm.charCoords(at, "local"), v = cm.getScrollInfo(); if (c.top < v.top + 40 || c.bottom > v.top + v.clientHeight - 40) cm.scrollTo(null, Math.max(0, c.top - v.clientHeight / 3)); }
    async function define(pos = here()) {
      const r = await ask("define", {pos}); if (!r.file) return opt.notify(r.note || "Nothing to open here");
      if (r.file === name && r.offset <= pos && pos <= r.offset + 60 && cm.getRange(cm.posFromIndex(r.offset), cm.posFromIndex(pos)).match(/^[\w$]*$/)) return usages(pos); // already there, so show who uses it
      opt.onOpen(r.file, r.offset, r.readOnly ? r.text : undefined);
    }
    async function usages(pos = here()) {
      const r = await ask("usages", {pos}); if (!r.usages?.length) return opt.notify("Put the cursor on a name first");
      const n = r.usages.length, ul = h("ul", {}, r.usages.map(u => { const lead = u.text.length - u.text.trimStart().length, a = u.col - 1; return h("li", {}, h("button", {onclick: () => opt.onOpen(u.file, u.from)}, h("small", {}, `${u.file} ${u.line}`), h("code", {}, u.text.slice(lead, a), h("b", {}, u.text.slice(a, a + u.to - u.from)), u.text.slice(a + u.to - u.from)))); }));
      const close = () => { results.hidden = true; cm.refresh(); cm.focus(); }; results.onkeydown = e => {
        if (e.key === "Escape") { e.stopPropagation(); close(); } else if (e.key === "ArrowDown" || e.key === "ArrowUp") { const b = [...results.querySelectorAll("li button")], k = b.indexOf(document.activeElement) + (e.key === "ArrowDown" ? 1 : -1); e.preventDefault(); b[(k + b.length) % b.length].focus(); } };
      results.replaceChildren(h("header", {}, `${n} ${n === 1 ? "place mentions" : "places mention"} ${r.name}`, aria(h("button", {onclick: close}, "Close"), {})), ul); results.hidden = false; cm.refresh(); ul.querySelector("button").focus();
    }
    async function outline() {
      const {items = []} = await ask("outline"); if (!items.length) return opt.notify("Nothing to list yet"); let sel = 0, hits = [];
      const field = aria(h("input", {placeholder: "Go to a method or field", autocomplete: "off", spellcheck: false}), {"aria-label": "Go to a method or field"}), ul = aria(h("ul"), {role: "listbox"}), p = popup("ide-pick", field, ul);
      const close = () => { p.remove(); cm.focus(); }, go = i => { close(); if (i) { const at = cm.posFromIndex(i.from); goTo(at.line + 1, at.ch + 1); } };
      const draw = () => { hits = items.filter(i => match(i.name, field.value.trim())); sel = Math.max(0, Math.min(sel, hits.length - 1)); ul.replaceChildren(...hits.map((i, n) => { const li = aria(h("li", {onclick: () => go(i)}, h("span", {}, h("b", {}, i.name), i.kind === "field" ? "" : i.detail), h("small", {}, i.kind === "field" ? i.detail : i.kind)), {role: "option", "aria-selected": n === sel}); li.style.paddingLeft = 12 + i.depth * 16 + "px"; return li; })); ul.children[sel]?.scrollIntoView({block: "nearest"}); };
      field.oninput = () => { sel = 0; draw(); }; field.onblur = () => setTimeout(() => p.remove(), 150);
      field.onkeydown = e => { const by = {ArrowDown: 1, ArrowUp: -1}[e.key]; if (by) { e.preventDefault(); sel = (sel + by + hits.length) % (hits.length || 1); draw(); } else if (e.key === "Enter") { e.preventDefault(); go(hits[sel]); } else if (e.key === "Escape") { e.stopPropagation(); close(); } };
      const w = box.getBoundingClientRect(); p.style.left = w.left + Math.max(8, (w.width - 460) / 2) + "px"; p.style.top = w.top + 12 + "px"; draw(); field.focus();
    }
    async function rename() {
      if (!editable()) return opt.notify("This file is part of the game, so it can't be changed"); await opt.onSave(); const pos = here(), doc = cm.getDoc(), gen = doc.changeGeneration(), r = await ask("rename", {pos}); if (!r.name) return opt.notify(r.error || "This can't be renamed");
      const a = cm.posFromIndex(r.from), field = aria(h("input", {value: r.name, autocomplete: "off", spellcheck: false, size: Math.max(14, r.name.length + 4)}), {"aria-label": "New name for " + r.name}), note = aria(h("p", {}, `${r.count} ${r.count === 1 ? "place" : "places"}. Enter to rename, Esc to cancel.`), {"aria-live": "polite"}), p = popup("ide-rename", field, note); place(p, a); field.focus(); field.select();
      const close = () => { p.remove(); cm.focus(); }; field.onblur = () => setTimeout(() => p.remove(), 150);
      field.onkeydown = async e => {
        if (e.key === "Escape") { e.stopPropagation(); close(); } if (e.key !== "Enter") return; e.preventDefault(); const to = field.value.trim(); if (to === r.name) return close();
        const done = await ask("rename", {pos, name: to}); if (!doc.isClean(gen) || doc !== cm.getDoc()) { close(); return opt.notify("The code changed meanwhile. Try again."); }
        if (!done.edits) { note.textContent = done.error || "That didn't work. Try again."; note.className = "bad"; return; }
        const inFile = done.edits[name] || [], shift = inFile.filter(x => x.to <= r.from).reduce((n, x) => n + x.text.length - (x.to - x.from), 0); close();
        opt.onEdits(done.edits); if (cm.getDoc() === doc) cm.setCursor(cm.posFromIndex(r.from + shift + to.length)); opt.notify(`Renamed ${done.count} ${done.count === 1 ? "place" : "places"}`);
      };
    }
    async function format() {
      if (!editable()) return; const doc = cm.getDoc(), gen = doc.changeGeneration(), old = text(), r = await ask("format"); if (doc !== cm.getDoc() || !doc.isClean(gen)) return;
      if (r.note) return opt.notify(r.note); if (!r.changed) return opt.notify("Already tidy");
      let n = old.slice(0, here()).replace(/\s/g, "").length, at = 0; while (n && at < r.text.length) if (!/\s/.test(r.text[at++])) n--; // the cursor stays by the same letter
      const top = cm.getScrollInfo().top; api.replace(name, r.text); cm.setCursor(cm.posFromIndex(at)); cm.scrollTo(null, top);
    }

    // ------------------------------------------------------------ find and replace
    let find = null; const findWith = {"case": false, word: false, regex: false};
    function openBar(...kids) { bar.replaceChildren(...kids); bar.hidden = false; cm.refresh(); }
    function closeBar() { if (bar.hidden) return; find?.marks.forEach(m => m.clear()); find = null; bar.hidden = true; cm.refresh(); cm.focus(); }
    function openFind(replace) {
      const picked = cm.getSelection(), old = find?.field.value; find?.marks.forEach(m => m.clear());
      const field = aria(h("input", {className: "wide", placeholder: "Find", autocomplete: "off", spellcheck: false, value: picked && !picked.includes("\n") ? picked : old || ""}), {"aria-label": "Find"}), into = aria(h("input", {className: "wide", placeholder: "Replace with", autocomplete: "off", spellcheck: false, value: find?.into?.value || ""}), {"aria-label": "Replace with"}), count = aria(h("span", {className: "ide-count"}), {"aria-live": "polite"});
      const toggle = (k, label, title) => { const b = aria(h("button", {title, onclick: () => { findWith[k] = !findWith[k]; b.setAttribute("aria-pressed", findWith[k]); search(); field.focus(); }}, label), {"aria-label": title, "aria-pressed": findWith[k]}); return b; }, b = (label, title, fn) => aria(h("button", {title, onclick: fn}, label), {"aria-label": title});
      find = {field, into: replace ? into : null, count, marks: [], hits: [], at: -1, from: cm.indexFromPos(cm.getCursor("from"))};
      openBar(h("div", {}, field, toggle("case", "Aa", "Match capitals"), toggle("word", "ab|", "Whole words"), toggle("regex", ".*", "Regular expression"), count, b("↑", "Previous match", () => seek(-1)), b("↓", "Next match", () => seek(1)), h("span", {className: "gap"}), b("Close", "Close find", closeBar)), replace && editable() ? h("div", {}, into, b("Replace", "Replace this match", () => swap(false)), b("Replace all", "Replace every match", () => swap(true))) : "");
      field.oninput = search; bar.onkeydown = e => { if (e.key === "Escape") { e.stopPropagation(); closeBar(); } else if (e.key === "Enter" && e.target === field && !(mac ? e.metaKey : e.ctrlKey)) { e.preventDefault(); seek(e.shiftKey ? -1 : 1); } else if (e.key === "Enter" && e.target === into) { e.preventDefault(); swap(false); } else for (const k of ["Mod-F", "Mod-Alt-F", "Mod-G"]) if (chord(e) === k) { e.preventDefault(); k === "Mod-G" ? seek(1) : openFind(k !== "Mod-F"); } };
      field.focus(); field.select(); search();
    }
    const chord = e => ((mac ? e.metaKey : e.ctrlKey) ? "Mod-" : "") + (e.altKey ? "Alt-" : "") + e.code.replace("Key", "");
    function pattern() {
      const q = find.field.value; if (!q) return null; let s = findWith.regex ? q : q.replace(/[\\^$.*+?()[\]{}|]/g, "\\$&"); if (findWith.word) s = `\\b(?:${s})\\b`;
      try { return new RegExp(s, "gm" + (findWith.case ? "" : "i")); } catch { return undefined; }
    }
    function scan() {
      const re = pattern(), s = text(); find.hits = []; if (re) for (const m of s.matchAll(re)) { if (m[0]) find.hits.push([m.index, m.index + m[0].length]); if (find.hits.length === 5000) break; }
      cm.operation(() => { find.marks.forEach(m => m.clear()); find.marks = find.hits.slice(0, 1000).map(([a, b]) => cm.markText(cm.posFromIndex(a), cm.posFromIndex(b), {className: "ide-hit"})); }); return re;
    }
    function search() { const re = scan(); find.at = find.hits.findIndex(x => x[0] >= find.from); if (find.at < 0 && find.hits.length) find.at = 0; land(false); if (re === undefined) find.count.textContent = "Not a valid pattern"; }
    function land(move = true) {
      find.count.textContent = !find.field.value ? "" : find.hits.length ? `${find.at + 1} of ${find.hits.length}` : "No matches"; const x = find.hits[find.at]; if (!x) return;
      const a = cm.posFromIndex(x[0]), b = cm.posFromIndex(x[1]); cm.setSelection(a, b, {scroll: false}); show(a); if (move) find.from = x[0];
    }
    function seek(by) { if (!find) return openFind(false); scan(); const n = find.hits.length; if (!n) return land(); const c = here(), s = cm.indexFromPos(cm.getCursor("from")); find.at = by > 0 ? find.hits.findIndex(x => x[0] >= c && x[0] > s || x[0] > s) : find.hits.findLastIndex(x => x[0] < s); if (find.at < 0) find.at = by > 0 ? 0 : n - 1; land(); }
    function swap(all) {
      const re = scan(); if (!re || !find.hits.length || !editable()) return; const s = text(), one = new RegExp(re.source, re.flags.replace("g", "") + "y"), put = find.into.value;
      const turn = ([a, b]) => { if (!findWith.regex) return put; one.lastIndex = a; const m = one.exec(s); return m ? put.replace(/\$(\$|&|\d)/g, (_, k) => k === "$" ? "$" : k === "&" ? m[0] : m[+k] ?? "") : put; }, sel = cm.indexFromPos(cm.getCursor("from")), hits = all ? find.hits : find.hits.filter(x => x[0] === sel); if (!hits.length) return seek(1);
      const n = hits.length; cm.operation(() => { for (const x of [...hits].reverse()) cm.replaceRange(turn(x), cm.posFromIndex(x[0]), cm.posFromIndex(x[1]), "replace" + n); });
      if (all) { scan(); find.at = -1; find.count.textContent = `Replaced ${n}`; } else { cm.setCursor(cm.posFromIndex(hits[0][0] + turn(hits[0]).length)); seek(1); }
    }
    function goLine() {
      find?.marks.forEach(m => m.clear()); find = null; const field = aria(h("input", {placeholder: `Line, 1 to ${cm.lineCount()}`, inputMode: "numeric", autocomplete: "off"}), {"aria-label": "Go to line"}), go = () => { const n = parseInt(field.value, 10); closeBar(); if (n > 0) goTo(n, 1); };
      openBar(h("div", {}, h("label", {}, "Go to line"), field, h("button", {onclick: go}, "Go"), h("span", {className: "gap"}), h("button", {onclick: closeBar}, "Close"))); bar.onkeydown = e => { if (e.key === "Enter") { e.preventDefault(); go(); } else if (e.key === "Escape") { e.stopPropagation(); closeBar(); } }; field.focus();
    }

    // ------------------------------------------------------------ editing whole lines
    /** Selected lines as [first, last] blocks, top to bottom, never overlapping. */
    function blocks() {
      const out = []; for (const r of cm.listSelections().map(r => [r.from(), r.to()]).sort((a, b) => CodeMirror.cmpPos(a[0], b[0]))) { const a = r[0].line, b = r[1].line > a && r[1].ch === 0 ? r[1].line - 1 : r[1].line, last = out.at(-1); if (last && a <= last[1] + 1) last[1] = Math.max(last[1], b); else out.push([a, b]); } return out;
    }
    function shiftSelections(moved) { cm.setSelections(cm.listSelections().map(r => ({anchor: moved(r.anchor), head: moved(r.head)})), undefined, {scroll: false}); }
    function moveLines(by) {
      const all = blocks(); if (by < 0 ? all[0][0] === 0 : all.at(-1)[1] === cm.lineCount() - 1) return; const sels = cm.listSelections().map(r => ({anchor: Pos(r.anchor.line + by, r.anchor.ch), head: Pos(r.head.line + by, r.head.ch)}));
      cm.operation(() => { for (const [a, b] of by < 0 ? all : all.reverse()) { const top = by < 0 ? a - 1 : a, end = by < 0 ? b : b + 1, l = cm.getRange(Pos(top, 0), Pos(end, 1e6)).split("\n"); if (by < 0) l.push(l.shift()); else l.unshift(l.pop()); cm.replaceRange(l.join("\n"), Pos(top, 0), Pos(end, 1e6), "+move"); } cm.setSelections(sels); cm.scrollIntoView(null, 40); });
    }
    function copyLines(by) {
      cm.operation(() => { let up = 0; const keep = cm.listSelections().map(r => ({anchor: r.anchor, head: r.head})), all = blocks(); for (const [a, b] of [...all].reverse()) cm.replaceRange("\n" + cm.getRange(Pos(a, 0), Pos(b, 1e6)), Pos(b, 1e6), undefined, "+copy"); const add = p => { up = all.reduce((n, [a, b]) => n + (b < p.line ? b - a + 1 : a <= p.line && p.line <= b && by > 0 ? b - a + 1 : 0), 0); return Pos(p.line + up, p.ch); }; cm.setSelections(keep.map(r => ({anchor: add(r.anchor), head: add(r.head)}))); });
    }
    function deleteLines() { cm.operation(() => { for (const [a, b] of blocks().reverse()) if (b < cm.lineCount() - 1) cm.replaceRange("", Pos(a, 0), Pos(b + 1, 0), "+delete"); else cm.replaceRange("", a ? Pos(a - 1, 1e6) : Pos(0, 0), Pos(b, 1e6), "+delete"); }); }
    function selectNext(all) {
      const sels = cm.listSelections(), last = sels.at(-1); if (!cm.somethingSelected()) { const w = cm.findWordAt(last.head); if (!word(cm.getRange(w.anchor, w.head)[0])) return; cm.setSelection(w.anchor, w.head); if (!all) return; }
      const q = cm.getSelections().at(-1), s = text(), taken = new Set(cm.listSelections().map(r => cm.indexFromPos(r.from()))), hits = []; for (let i = s.indexOf(q); i >= 0; i = s.indexOf(q, i + q.length)) hits.push(i);
      const at = i => [cm.posFromIndex(i), cm.posFromIndex(i + q.length)]; if (all) return cm.setSelections(hits.map(i => ({anchor: at(i)[0], head: at(i)[1]})));
      const from = cm.indexFromPos(cm.listSelections().at(-1).to()), n = hits.find(i => i >= from && !taken.has(i)) ?? hits.find(i => !taken.has(i)); if (n == null) return opt.notify("Every match is selected"); cm.addSelection(...at(n)); show(at(n)[0]);
    }
    function enter() {
      const c = cm.getCursor(), line = cm.getLine(c.line), before = line.slice(0, c.ch), m = /^(\s*)(\/?)(\*+)(\s*)/.exec(before); // carry on a /** comment */
      if (cm.somethingSelected() || !m || before.includes("*/") || !/comment/.test(cm.getTokenTypeAt(c) || "")) return CodeMirror.Pass; const lead = m[1] + (m[2] ? " " : "") + "* ", open = m[2] && !cm.getRange(c, Pos(c.line + 200, 0)).split("/*")[0].includes("*/");
      cm.replaceSelection("\n" + lead + (open ? "\n" + m[1] + " */" : ""), "end"); if (open) cm.setCursor(Pos(c.line + 1, lead.length)); cm.scrollIntoView(null);
    }
    function backspace() {
      const all = cm.listSelections(); if (!all.every(r => r.empty() && r.head.ch > 0 && r.head.ch % 4 === 0 && !cm.getLine(r.head.line).slice(0, r.head.ch).trim() && !/\t/.test(cm.getLine(r.head.line)))) return CodeMirror.Pass;
      cm.operation(() => { for (const r of [...all].reverse()) cm.replaceRange("", Pos(r.head.line, r.head.ch - 4), r.head, "+delete"); });
    }

    // ------------------------------------------------------------ folding
    const foldsOn = line => cm.findMarks(Pos(line, 0), Pos(line + 1, 0)); // the fold starts at the very end of its line
    function foldAt(line, open) {
      const s = cm.getLine(line), m = /\{\s*(\/\/.*)?$/.exec(s); const old = foldsOn(line).find(x => x.fold); if (old) return open ? null : old.clear(); if (!m || /comment|string/.test(cm.getTokenTypeAt(Pos(line, m.index + 1)) || "")) return null;
      const b = cm.findMatchingBracket(Pos(line, m.index), {strict: false, maxScanLines: 5000}); if (!b?.match || b.to.line <= line + 1 && b.to.line === line) return null; if (open) return true;
      const pill = aria(h("button", {className: "ide-folded"}, "…"), {"aria-label": "Show the hidden lines"}), mark = cm.markText(Pos(line, m.index + 1), b.to, {replacedWith: pill, clearOnEnter: true}); mark.fold = true; pill.onmousedown = e => { e.preventDefault(); mark.clear(); }; mark.on("clear", drawFolds); if (cm.getCursor().line > line && cm.getCursor().line <= b.to.line) cm.setCursor(Pos(line, m.index)); drawFolds();
    }
    const drawFolds = later(() => cm.operation(() => {
      cm.clearGutter("ide-folds"); const v = cm.getViewport(); for (let i = v.from; i < v.to; i++) if (/\{\s*(\/\/.*)?$/.test(cm.getLine(i)) && foldAt(i, true) !== null || foldsOn(i).some(x => x.fold)) { const shut = foldsOn(i).some(x => x.fold); cm.setGutterMarker(i, "ide-folds", h("span", {className: "ide-fold" + (shut ? " shut" : ""), title: shut ? "Show" : "Hide"})); }
    }), 120);
    cm.on("gutterClick", (c, line, gutter, e) => { if (gutter === "ide-folds") foldAt(line); else if (!e.shiftKey) cm.setSelection(Pos(line, 0), Pos(line + 1, 0)); });
    function foldHere() { for (let l = cm.getCursor().line; l >= 0; l--) { const shut = foldsOn(l).find(x => x.fold); if (shut) return shut.clear(); if (foldAt(l, true)) { const b = cm.findMatchingBracket(Pos(l, cm.getLine(l).lastIndexOf("{"))); if (b?.match && b.to.line >= cm.getCursor().line) return foldAt(l); } } }

    // ------------------------------------------------------------ line and word highlights
    let active = null; const echoes = [];
    const echo = later(() => cm.operation(() => {
      echoes.splice(0).forEach(m => m.clear()); if (!name || find || cm.listSelections().length > 1) return; const w = cm.findWordAt(cm.getCursor()), a = cm.getCursor("from"), b = cm.getCursor("to"), q = cm.getRange(w.anchor, w.head);
      if (!/^[A-Za-z_]\w*$/.test(q) || cm.somethingSelected() && cm.getSelection() !== q || a.line !== b.line || /keyword|comment|string/.test(cm.getTokenTypeAt(Pos(w.anchor.line, w.anchor.ch + 1)) || "")) return;
      const hits = [...text().matchAll(new RegExp("\\b" + q + "\\b", "g"))]; if (hits.length < 2 || hits.length > 400) return; for (const m of hits) { const p = cm.posFromIndex(m.index); if (!/comment|string/.test(cm.getTokenTypeAt(Pos(p.line, p.ch + 1)) || "")) echoes.push(cm.markText(p, Pos(p.line, p.ch + q.length), {className: "ide-echo"})); }
    }), 180);
    function activeLine() { if (active) active.doc.removeLineClass(active.line, "background", "ide-active"); active = null; if (!name || cm.somethingSelected()) return; active = {doc: cm.getDoc(), line: cm.getLineHandle(cm.getCursor().line)}; cm.addLineClass(active.line, "background", "ide-active"); }

    // ------------------------------------------------------------ events
    let leaving = false; const free = {Tab: false, "Shift-Tab": false}, stay = () => { if (leaving) { leaving = false; cm.removeKeyMap(free); } };
    cm.on("changes", (c, changes) => {
      closeCard(); if (quiet) return; if (name) opt.onChange(text(), name); check(); drawFolds(); if (changes.at(-1).text.join() === "()" && (changes.at(-1).origin || "+input") === "+input") signature(); if (find && !changes.some(x => /^replace/.test(x.origin))) { scan(); find.count.textContent = find.hits.length ? `${find.hits.length} matches` : find.field.value ? "No matches" : ""; }
    });
    cm.on("inputRead", (c, change) => {
      if (change.origin !== "+input" || !editable()) return; const s = change.text.join("\n"), at = cm.getCursor(), before = cm.getLine(at.line).slice(0, at.ch);
      if (s === "(" || s === "," && !sig) signature(); if (/^[\w$]$/.test(s) ? !list || list.more : s === "." || /::$/.test(before) || s === "@" || s === " " && /\b(new|case|import) $/.test(before)) complete();
    });
    cm.on("cursorActivity", () => {
      stay(); activeLine(); echo(); if (sig) followSig(); if (!list?.shown) return; const c = cm.getCursor();
      if (c.line !== list.start.line || c.ch < list.start.ch || cm.somethingSelected() || !/^[\w$]*$/.test(typed())) closeList(); else if (!list.asked && c.ch === list.start.ch && cm.getLine(c.line)[c.ch - 1] !== "." && !/\b(new|case|import) $|::$/.test(cm.getLine(c.line).slice(0, c.ch))) closeList(); else narrow();
    });
    cm.on("scroll", () => { closeCard(); if (list?.el) place(list.el, list.start); closeSig(); });
    cm.on("viewportChange", drawFolds); cm.on("blur", () => { stay(); setTimeout(() => { if (!cm.hasFocus()) { closeList(); closeSig(); } }, 120); });
    cm.on("mousedown", (c, e) => { closeCard(); closeSig(); endStops(); if ((mac ? e.metaKey : e.ctrlKey) && e.button === 0 && !e.altKey) { e.preventDefault(); const at = cm.coordsChar({left: e.clientX, top: e.clientY}, "window"); cm.setCursor(at); cm.focus(); define(cm.indexFromPos(at)); } });
    addEventListener("resize", () => { closeList(); closeSig(); closeCard(); });

    // ------------------------------------------------------------ commands
    const run = fn => () => { fn(); }, table = [
      ["complete", "Suggest code", "Ctrl-Space", () => complete(true)], ["signature", "Show parameters", "Shift-Mod-Space", signature], ["info", "Explain this name", "Mod-I", () => describe(cm.getCursor(), true)],
      ["define", "Go to definition", "F12", () => define()], ["usages", "Find usages", "Shift-F12", () => usages()], ["rename", "Rename", "F2", rename], ["outline", "Go to method or field", "Shift-Mod-O", outline], ["line", "Go to line", "Ctrl-G", goLine],
      ["problem", "Next problem", "F8", () => nextProblem(1)], ["problemBack", "Previous problem", "Shift-F8", () => nextProblem(-1)],
      ["find", "Find", "Mod-F", () => openFind(false)], ["replace", "Find and replace", "Mod-Alt-F", () => openFind(true)], ["findNext", "Next match", mac ? "Mod-G" : "F3", () => seek(1)], ["findBack", "Previous match", mac ? "Shift-Mod-G" : "Shift-F3", () => seek(-1)],
      ["comment", "Comment or uncomment", "Mod-/", () => cm.toggleComment({indent: true, padding: " "}), true], ["format", "Tidy this file", "Shift-Alt-F", format, true],
      ["up", "Move line up", "Alt-Up", () => moveLines(-1), true], ["down", "Move line down", "Alt-Down", () => moveLines(1), true], ["copyUp", "Duplicate line up", "Shift-Alt-Up", () => copyLines(-1), true], ["copyDown", "Duplicate line down", "Shift-Alt-Down", () => copyLines(1), true], ["deleteLine", "Delete line", "Shift-Mod-K", deleteLines, true],
      ["selectNext", "Select next match", "Mod-D", () => selectNext(false)], ["selectAll", "Select all matches", "Shift-Mod-L", () => selectNext(true)], ["fold", "Fold or unfold", "Mod-Alt-[", foldHere],
      ["undo", "Undo", "Mod-Z", () => cm.undo(), true], ["redo", "Redo", mac ? "Shift-Mod-Z" : "Mod-Y", () => cm.redo(), true],
    ];
    const act = c => { if (!name || c[4] && !editable()) return; closeCard(); if (c[0] !== "complete") closeList(); c[3](); }, keys = {};
    for (const c of table) keys[c[2].replace("Mod", mac ? "Cmd" : "Ctrl")] = run(() => act(c));
    Object.assign(keys, {Enter, Backspace: backspace, Tab: () => { if (cm.somethingSelected() && cm.getSelection().includes("\n")) cm.execCommand("indentMore"); else cm.execCommand("insertSoftTab"); }, "Shift-Tab": () => cm.execCommand("indentLess"),
      Esc: () => { if (cardEl || sig || stops) { closeCard(); closeSig(); endStops(); } else if (!bar.hidden) closeBar(); else if (!results.hidden) { results.hidden = true; cm.refresh(); } else if (cm.listSelections().length > 1) cm.execCommand("singleSelection"); else { leaving = true; cm.addKeyMap(free); say.textContent = "Tab now leaves the editor"; } }});
    function Enter() { return enter(); }
    cm.setOption("extraKeys", CodeMirror.normalizeKeyMap(keys));

    // ------------------------------------------------------------ what the page calls
    /** Changes only the part that differs, so undo, marks, and the cursor survive. */
    function patch(doc, next) {
      const old = doc.getValue(); if (old === next) return; let a = 0, b = 0; const n = Math.min(old.length, next.length); while (a < n && old[a] === next[a]) a++; while (b < n - a && old.at(-1 - b) === next.at(-1 - b)) b++;
      const c = doc.getCursor(), at = doc.indexFromPos(c), inside = at > a && at < old.length - b; doc.replaceRange(next.slice(a, next.length - b), doc.posFromIndex(a), doc.posFromIndex(old.length - b), "patch"); if (inside) doc.setCursor(c, null, {scroll: false});
    }
    const api = {
      cm, commands: table.map(([id, title, k]) => ({id, title, keys: keyText(k)})),
      command(id) { const c = table.find(x => x[0] === id); if (!c) return false; cm.focus(); act(c); return true; },
      setDocs(all) { for (const n of [...docs.keys()]) if (!all.some(d => d.name === n)) api.close(n); for (const d of all) add(d.name, d.text, d); if (!name && all.length) api.open(all[0].name); },
      open(n, value, o) {
        const d = add(n, value, o); if (name !== n) { closeList(); closeSig(); closeCard(); endStops(); closeBar(); results.hidden = true; quiet++; name = n; cm.swapDoc(d.doc); quiet--; echo(); drawFolds(); drawProblems(); }
        cm.setOption("readOnly", !!d.readOnly); root.classList.toggle("ide-readonly", !!d.readOnly); aria(input, {"aria-label": `Code editor, ${n}.java${d.readOnly ? ", read only" : ""}`}); activeLine(); check(); return api;
      },
      text: n => docs.get(n ?? name)?.doc.getValue(), replace(n, value) { const d = docs.get(n); if (!d) return; value = value.replace(/\r\n?/g, "\n"); if (n === name) cm.operation(() => patch(cm.getDoc(), value)); else patch(d.doc, value); },
      close(n) { if (!docs.delete(n) || n !== name) return; closeList(); closeSig(); closeCard(); endStops(); closeBar(); quiet++; name = null; active = null; step = null; cm.swapDoc(CodeMirror.Doc("", "exchange-java")); cm.setOption("readOnly", true); quiet--; },
      current: () => name, focus: () => cm.focus(), goTo, refresh: () => { cm.refresh(); drawFolds(); }, hasFocus: () => cm.hasFocus(),
      /** Errors from compiling. The next live check replaces them. */
      setErrors(all = []) { check.cancel(); reset([...all, ...(all.length ? [] : problems.filter(p => p.warning))]); },
      showStep(line) { api.clearStep(); const doc = cm.getDoc(), at = doc.getLineHandle(Math.max(0, line - 1)); if (!at) return; step = {doc, at}; doc.addLineClass(at, "background", "ide-step"); doc.addLineClass(at, "gutter", "ide-step-gutter"); show(Pos(line - 1, 0)); },
      clearStep() { if (step) { step.doc.removeLineClass(step.at, "background", "ide-step"); step.doc.removeLineClass(step.at, "gutter", "ide-step-gutter"); } step = null; },
      setFontSize(px) { root.style.setProperty("--ide-size", px + "px"); cm.refresh(); },
    };
    function add(n, value, o = {}) { let d = docs.get(n); if (!d) docs.set(n, d = {doc: CodeMirror.Doc((value ?? "").replace(/\r\n?/g, "\n"), "exchange-java"), readOnly: !!o.readOnly}); else { if ("readOnly" in o) d.readOnly = !!o.readOnly; if (value != null) { quiet++; api.replace(n, value); quiet--; } } return d; }
    return api;
  }
  return {create};
})();
