"use strict";
/** The Ask tab: questions to a small language model on this Mac. It explains, and never sees the official solutions or the hints. */
const Ask = (() => {
  const RULES = `You are the helper inside Exchange, a game in which the player builds a stock trading system to learn Java. They are strong in Python. They can read Java, and write it slowly.

How to answer:
- Answer the question they asked, and only that, in at most 100 words. Then stop.
- Judge the idea they describe, exactly as they describe it. Their ideas are often right. If it works, say "Yes, that works" and why in one or two sentences, even if you'd do it another way. Don't look for something to criticize.
- Say "no" only if you can name one small case with real values where their idea gives a wrong result. Give that case.
- They like to work out the level themselves. Don't bring up another data structure or design, how fast it is, the level's targets, their last run, or a next step, unless their question is about that.
- If they ask how to do something or how to make it better, help: name the idea and why it fits, and let them write it.
- If they ask whether a whole method is right, say only what you're sure of, and that the Compile and test button checks each method for real.
- Show a Java snippet of up to 6 lines only if it makes the answer clearer, in a Markdown code block marked java. Never write a whole method of the level, unless they ask for exactly that.
- What the Java compiler says is always right, and so are the Java book pages. If you can't tell from what you were given, say so.

Facts that are easy to get wrong:
- list.remove(x) with an object compares with equals, not with ==. If nothing in the list is equal to x, it changes nothing and returns false. So calling remove(x) on a list that doesn't have x is harmless.
- list.remove(n) with an int compiles, and removes whatever is at position n. removeIf(test) uses only your test, not equals.
- Records with equal values are equal. A record you got from a list is found by remove. A copy with another value, such as from withShares, is not.`;
  const make = (tag, cls, ...kids) => { const e = document.createElement(tag); if (cls) e.className = cls; e.append(...kids.flat().filter(k => k || k === 0)); return e; };
  const tool = (name, label, fn, cls = "") => { const b = make("button", "tool " + cls, icon(name, 17)); b.type = "button"; b.title = label; b.setAttribute("aria-label", label); b.onclick = () => fn(b); return b; };
  const list = make("div", "talk"), input = make("textarea"), send = make("button", "send"), ideas = make("div", "ideas"), sees = make("div", "sees"), latest = tool("down", "Go to the latest answer", () => { list.scrollTop = list.scrollHeight; }, "latest");
  const fresh = tool("edit", "New chat", () => { stop(); turns = []; keep(); draw(); input.focus(); }, "fresh"), box = make("div", "composer", input, make("div", "under", sees, fresh, send)), root = make("div", "ask", list, make("div", "write", latest, ideas, box, make("p", "fine", "Runs on this Mac. It can be wrong, so check the Java book.")));
  input.rows = 1; input.placeholder = "Ask about Java, an error, or this level"; input.setAttribute("aria-label", "Your question"); send.type = "button"; list.setAttribute("aria-live", "polite"); list.tabIndex = 0;
  /** What the player took out of the next question by clicking it under the text box. */
  const without = {code: false, run: false};
  const grow = () => { input.style.height = "auto"; input.style.height = Math.min(180, input.scrollHeight) + "px"; send.disabled = !live && !input.value.trim(); };
  const copy = (b, text) => navigator.clipboard.writeText(text).then(() => { b.replaceChildren(icon("check", 17)); setTimeout(() => b.replaceChildren(icon("copy", 17)), 1200); }).catch(() => {});
  const LEFT_MS = 60_000; let away = 0;
  let host, here = "", turns = [], live = null, count = Date.now(), warmed = "";

  // ------------------------------------------------------------ what the model gets
  const bare = t => t.replace(/\/\*[\s\S]*?\*\/|\/\/[^\n]*/g, "").replace(/\n\s*\n+/g, "\n").trim();
  /** The part that's the same for every question in a level, so the model reads it only once. */
  function system(g) { return RULES + "\n\nTHE LEVEL: " + g.level.title + "\n" + g.level.brief.trim() + (g.types.length ? "\n\nTYPES THE GAME PROVIDES\n" + g.types.map(bare).join("\n") : ""); }
  /** The file in parts: each method with its comment, and everything between methods. */
  function parts(text) {
    const lines = text.split("\n"), out = []; let deep = 0, from = 0;
    const cut = (to, name) => { if (to > from) out.push({from, to, name, text: lines.slice(from, to).join("\n")}); from = to; };
    lines.forEach((l, i) => {
      const code = l.replace(/"(?:\\.|[^"\\])*"|'(?:\\.|[^'\\])*'|\/\/.*$/g, ""), before = deep; deep += (code.match(/{/g) || []).length - (code.match(/}/g) || []).length;
      if (before === 1 && deep > 1) { const head = lines.slice(from, i + 1).join("\n").match(/(\w+)\s*\([^()]*\)[^(){};]*{\s*$/); let at = i; while (at > from && lines[at - 1].trim() && !/[;}]\s*$/.test(lines[at - 1].replace(/\*\/\s*$/, ""))) at--; if (head) { cut(at); out.open = head[1]; } }
      else if (deep === 1 && before > 1 && out.open) { cut(i + 1, out.open); out.open = ""; }
    }); cut(lines.length); return out;
  }
  /** Whole methods that the question is about: named in it, around the cursor, and the ones those call. The others are only listed. */
  function code(g, question = "") {
    if (!g.code.trim()) return ""; const all = parts(g.code), named = all.filter(p => p.name), at = g.line - 1, has = (t, n) => new RegExp("\\b" + n + "\\b").test(t);
    let keep = new Set(named.filter(p => has(question, p.name))); const here = named.find(p => p.from <= at && at < p.to); if (here && (!keep.size || g.selected || /\b(this|here)\b/i.test(question))) keep.add(here);
    if (!keep.size && g.code.length < 4500) keep = new Set(named); for (const p of [...keep]) for (const q of named) if (has(p.text, q.name) && [...keep].reduce((n, x) => n + x.text.length, q.text.length) < 4500) keep.add(q);
    const left = named.filter(p => !keep.has(p)), number = p => p.text.split("\n").map((l, i) => `${p.from + i + 1}| ${l}`).join("\n");
    return `MY CODE NOW, ${g.file}.java:\n${all.filter(p => p.name ? keep.has(p) : p.text.trim()).map(number).join("\n")}\n` + (left.length ? `Other methods in this class, not shown: ${left.map(p => p.name).join(", ")}\n` : "") + "\n" + (g.selected ? `I selected this part, from line ${g.line}:\n${g.selected.slice(0, 800)}\n\n` : "");
  }
  /** What the library methods in the question, and in the methods it names, give back. The book's lines are checked against Java. */
  function returned(question, g) {
    const text = question + " " + parts(g.code).filter(p => p.name && new RegExp("\\b" + p.name + "\\b").test(question)).map(p => p.text).join(" "), called = new Set([...text.matchAll(/\b([a-z]\w*)\s*\(/g)].map(m => m[1]));
    const type = /\bMap</.test(g.code) ? /^(List|Collections|Comparator|Optional|Stream|Map|TreeMap|LinkedHashMap)$/ : /^(List|Collections|Comparator|Optional|Stream)$/, out = Book.entries.flatMap(e => e.rets).filter(m => called.has(m.name) && type.test(m.type)).slice(0, 8);
    return out.length ? "WHAT THESE METHODS RETURN, from the Java book:\n" + out.map(m => `${m.type}.${m.call} returns ${m.back}. ${m.text}`).join("\n") + "\n\n" : "";
  }
  function ran(r) {
    if (!r) return ""; const out = [];
    if (r.cases) { for (const c of r.cases.filter(c => c.state === "bad").slice(0, 2)) { const x = c.calls.at(-1); out.push(`Test of ${c.method}, "${c.name}", failed. The calls: ${c.calls.map(y => y.call).join(", then ")}. ` + (c.problem ? `${c.problem.call}: ${c.problem.message}, line ${c.problem.line}` : `The last one returned ${x.got}. It should be ${x.want}`)); } const ok = [...new Set(r.cases.map(c => c.method))].filter(m => r.cases.every(c => c.method !== m || c.state === "ok")); if (ok.length) out.push("These methods pass their tests: " + ok.join(", ")); return `MY LAST TESTS${r.edited || r.old ? ", before I changed the code" : ""}:\n${out.join("\n")}\n\n`; }
    if (r.errors) for (const e of r.errors.slice(0, 3)) out.push(`Doesn't compile. ${e.file} line ${e.line}: ${e.message.split("\n").slice(0, 3).join(" ")}`);
    else { if (r.passed) out.push("Passed."); for (const x of r.goals) if (!x.ok) out.push(`Failed: ${x.name}. ${x.detail || ""}`); if (r.problem) out.push(`${r.problem.message}${r.problem.line ? ` (${r.problem.file} line ${r.problem.line})` : ""}`);
      const last = r.passed ? null : r.events.at(-1); if (last) out.push("The last thing that happened: " + [last.head, ...last.lines.map(l => l.text)].join(". ").slice(0, 500)); if (last?.prints?.length) out.push("My code printed: " + last.prints.slice(-5).map(p => p.text ?? p).join(" / ").slice(0, 300)); }
    return `MY LAST RUN${r.edited ? ", before I changed the code" : ""}:\n${out.join("\n")}\n\n`;
  }

  /** The code someone wrote inside a question: the longest stretch that ends in a closed bracket or a semicolon. */
  function snippet(q) {
    const marked = q.match(/```(?:java)?\n?([\s\S]+?)```/) || q.match(/`([^`]+\([^`]*\)[^`]*)`/); if (marked) return marked[1].trim();
    const from = q.search(/(?:\bnew\s+[A-Z]\w*|\b[A-Za-z_]\w*(?:\.[A-Za-z_]\w*)*)\(/); if (from < 0) return "";
    let deep = 0, end = 0; for (let i = from; i < q.length; i++) { if (q[i] === "(") deep++; else if (q[i] === ")" && --deep === 0) { end = i + 1; const more = q.slice(end).match(/^\s*\.\s*\w+(?=\()/); if (!more) break; i += more[0].length - 1; } }
    return end ? q.slice(from, end) : "";
  }
  /** Lets the real compiler read the code in a question, inside the player's class, so the model doesn't have to guess whether it works. */
  async function checked(question, g) {
    const bit = snippet(question), at = g.code.lastIndexOf("}"); if (!bit || at < 0 || !/[,.]|new /.test(bit) || !host.check) return "";
    const lines = bit.includes(";") ? bit : `var askedAbout = ${bit};`, start = g.code.slice(0, at), sent = start + `\nprivate void askedAbout() throws Exception {\n${lines}\n}\n` + g.code.slice(at);
    const from = start.length, errors = await Promise.race([host.check(sent), new Promise(r => setTimeout(r, 4000))]).catch(() => null); if (!errors) return "";
    // A call that returns nothing can't be stored, so it's tried again as a line of its own.
    const mine = l => l.filter(e => e.from >= from); let bad = mine(errors);
    if (bad.length && !bit.includes(";")) { const again = await host.check(sent.replace(lines, bit + ";")).catch(() => null); if (again && !mine(again).length) bad = []; }
    // Names that don't exist in the player's class are often just made up for the question.
    if (bad.some(e => /cannot find symbol|can't find|doesn't exist|no .* called/i.test(e.message))) return "";
    return `THE JAVA COMPILER JUST CHECKED THIS CODE FROM MY QUESTION, inside my class:\n${bit}\n` + (bad.length ? "It does NOT compile. " + bad.slice(0, 2).map(e => e.message.split("\n").slice(0, 3).join(" ")).join(" ") : "It compiles. That doesn't mean it does what I want.");
  }

  // ------------------------------------------------------------ showing an answer
  const HIDDEN = "The assistant wrote a longer piece of code, so the game hid it.";
  const real = t => t.split("\n").filter(l => l.trim() && !/^\s*(\/\/|import |[{}]+\s*$)/.test(l)).length;
  const more = fn => { const b = make("button", "", "Show anyways"); b.type = "button"; b.onclick = fn; return b; };
  function inline(t, all, reveal) { return t.split(/(`[^`]+`|\*\*[^*]+\*\*)/).map(x => x[0] === "`" && x.length > 2 ? (x.length > 110 && !all ? make("span", "hid", "(code hidden)", reveal && more(reveal)) : make("code", "", x.slice(1, -1))) : x.startsWith("**") && x.length > 4 ? make("b", "", x.slice(2, -2)) : x); }
  /** Text, short lists, and code blocks of up to 8 lines. Longer blocks are hidden until the player asks for them, also while they're still being written. */
  function rich(text, all = false, reveal = null) {
    const out = []; let total = 0;
    text.split("```").forEach((part, i) => {
      if (i % 2) { const body = part.replace(/^\w*\n/, "").trimEnd(), n = real(body); total += n; if (!all && (n > 8 || total > 16)) { if (!out.some(e => e.className === "hid")) out.push(make("p", "hid", HIDDEN, reveal && more(reveal))); } else if (body) out.push(make("div", "block", make("div", "", "Java", tool("copy", "Copy", b => copy(b, body))), make("pre", "", Book.paint(body)))); return; }
      for (const p of part.split(/\n\s*\n|\n(?=\s*(?:[-*]|\d+\.) )/)) { const t = p.trim().replace(/^#+ /, ""); if (t) out.push(make("p", /^([-*]|\d+\.) /.test(t) ? "item" : "", inline(t.replace(/^[-*] /, ""), all, reveal))); }
    }); return out;
  }
  function show(t) {
    const waiting = !t.done && !t.text, last = t === turns.at(-1);
    const answer = make("div", "answer" + (t.done ? "" : " live"), t.error ? make("p", "bad", t.error) : t.text ? rich(t.text, t.shown, () => { t.shown = true; keep(); const at = list.scrollTop; answer.parentElement.replaceWith(show(t)); list.scrollTop = at; }) : t.stopped ? make("p", "quiet", "Stopped.") : make("p", "thinking", t.state || "Starting. The first time takes a little longer."));
    if (t.text && t.stopped) answer.append(make("p", "quiet", "Stopped here.")); if (t.done && t.full) answer.append(make("p", "quiet", "It ran out of room. Ask for the rest if you need it."));
    if (t.done && t.text && t.pages?.length) answer.append(make("div", "pages", t.pages.map(n => { const b = make("button", "", icon("book", 16), n); b.type = "button"; b.title = "Open in the Java book"; b.onclick = () => host.book(n); return b; })));
    if (!waiting && t.done) answer.append(make("div", "tools", t.text && tool("copy", "Copy answer", b => copy(b, t.text)), last && tool("replay", "Ask again", () => { if (live) return; turns.pop(); ask(t.question); })));
    return make("div", "turn", make("div", "asked", make("p", "", t.question)), answer);
  }
  /** Before the first question: a few that fit this moment. */
  function hello() { return make("div", "hello", make("h1", "", "What are you stuck on?"), make("p", "", "It knows this level, your open file, and your last run. It explains, and you write the code."), make("div", "starters", wanted().map(q => { const b = make("button", "", q, icon("go", 17)); b.type = "button"; b.onclick = () => ask(q); return b; }))); }
  const atEnd = () => list.scrollHeight - list.scrollTop - list.clientHeight < 60;
  function draw() { list.replaceChildren(...(turns.length ? turns.map(show) : [hello()])); fresh.hidden = !turns.length; list.scrollTop = list.scrollHeight; buttons(); }
  function redraw() { const end = atEnd(); if (list.lastChild) list.lastChild.replaceWith(show(turns.at(-1))); if (end) list.scrollTop = list.scrollHeight; latest.hidden = atEnd(); }
  function wanted() { const g = host.look(), r = g.run; return [r?.errors && "What does this error mean?", r && !r.errors && !r.passed && "Why did my last run fail?", g.selected && "What does the selected code do?", !turns.length && "What is this level asking me to do?", !turns.length && "What are the provided types for?"].filter(Boolean).slice(0, turns.length ? 2 : 3); }
  function buttons() {
    send.replaceChildren(icon(live ? "stop" : "up", 19)); send.title = live ? "Stop" : "Send"; send.setAttribute("aria-label", send.title); send.classList.toggle("halt", !!live); const g = host.look(), r = g.run;
    ideas.replaceChildren(...(live || !turns.length ? [] : wanted()).map(q => { const b = make("button", "", q); b.type = "button"; b.onclick = () => ask(q); return b; }));
    const rows = g.selected ? g.selected.split("\n").length : 0, chip = (k, name, label) => { const b = make("button", without[k] ? "off" : "", icon(name, 15), label); b.type = "button"; b.setAttribute("aria-pressed", !without[k]); b.title = without[k] ? "Left out of your question. Click to include it" : k === "run" ? "Sent when your question is about it. Click to leave it out" : "Sent with your question. Click to leave it out"; b.onclick = () => { without[k] = !without[k]; buttons(); }; return b; };
    sees.replaceChildren(...[g.code.trim() && chip("code", "file", g.file + ".java" + (rows ? `, ${rows === 1 ? "line " + g.line : `lines ${g.line} to ${g.line + rows - 1}`}` : "")), r && chip("run", "chart", r.errors ? "Compiler errors" : "Last run")].filter(Boolean)); grow();
  }
  const keep = () => { try { localStorage.setItem("ask:" + here, JSON.stringify(turns.filter(t => t.done).slice(-12))); } catch {} };

  // ------------------------------------------------------------ asking
  async function ask(question) {
    question = question.trim(); if (!question || live) return; const g = host.look(), id = ++count, r = g.run; warmed ||= system(g);
    const trouble = r?.errors ? r.errors.slice(0, 2).map(e => e.message).join(" ") : /fail|wrong|why|error|crash|null/i.test(question) && r && !r.passed ? r.problem?.message || "" : "";
    const pages = Book.relevant(question + " " + trouble, g.selected || "", g.code), old = turns.filter(t => t.done && t.text && !t.error).slice(-4);
    const t = {question, text: "", pages: pages.names, done: false}, talk = live = {id, t, stop: new AbortController()}; turns.push(t); input.value = ""; draw(); list.scrollTop = list.scrollHeight;
    // General questions about Java are answered better, and sooner, without the player's code.
    const own = g.selected || /\b(my|mine|i|this|here|line|run|failed?|failing|wrong|error|bug|crash(es|ed)?|level)\b/i.test(question) || (question.match(/[A-Za-z_]\w{3,}/g) || []).some(w => /[a-z][A-Z]|^[a-z]+$/.test(w) && new RegExp("\\b" + w + "\\(").test(g.code) && !Book.known(w));
    // Without this, it answers questions about one line by explaining the last error instead.
    const about = r && (r.errors || /\b((last|my|the|this|every|each) (run|test)s?|ran|fail\w*|pass(es|ed|ing)?|error|exception|crash\w*|compil\w*|wrong|bug|broken|stuck|slow\w*|fast\w*|speed|memory|why|happen\w*|expected|goals?)\b/i.test(question));
    const facts = await checked(question, g); if (live !== talk) return;
    const user = (own ? (without.code ? "" : code(g, question)) + (without.run || !about ? "" : ran(r)) : "") + (pages.text ? "PAGES FROM THE JAVA BOOK:\n" + pages.text + "\n\n" : "") + (own ? "" : "This is a general question about Java. Answer it without mentioning the level or its classes.\n") + returned(question, g) + (facts ? facts + "\n\n" : "") + "MY QUESTION: " + question + "\n\n(Answer only this, in at most 100 words. No other advice.)";
    const body = JSON.stringify({do: "ask", id, system: system(g), turns: [...old.flatMap(o => [{role: "user", content: o.question}, {role: "assistant", content: o.text}]), {role: "user", content: user}]});
    try {
      const reply = await host.fetch("ask?id=" + id, body, talk.stop.signal); if (!reply.ok) throw new Error(await reply.text());
      const reader = reply.body.pipeThrough(new TextDecoderStream()).getReader(); let rest = "";
      for (;;) {
        const {value, done} = await reader.read(); if (done) break; const lines = (rest + value).split("\n"); rest = lines.pop();
        for (const l of lines) { const m = JSON.parse(l); if (m.state) t.state = "Reading your code and the level."; if (m.text) t.text += m.text; if (m.done) Object.assign(t, {done: true, stopped: m.stopped, full: m.full, error: m.error}); }
        if (live === talk) redraw();
      }
      if (!t.done) t.error = "The assistant stopped. Ask again to restart it.";
    } catch (e) { if (e.name === "AbortError") t.stopped = true; else t.error = e.message; }
    t.done = true; if (live === talk) { live = null; keep(); redraw(); buttons(); }
  }
  function stop() { if (!live) return; const l = live; live = null; l.t.stopped = l.t.done = true; l.stop.abort(); keep(); redraw(); buttons(); }
  list.onscroll = () => { latest.hidden = atEnd(); }; latest.hidden = true; input.oninput = grow; box.onclick = e => { if (e.target === box || e.target.className === "under") input.focus(); };
  send.onclick = () => live ? stop() : ask(input.value);
  input.onkeydown = e => { if (e.key === "Enter" && !e.shiftKey && !e.isComposing) { e.preventDefault(); ask(input.value); } else if (e.key === "Escape" && live) { e.preventDefault(); stop(); } };

  return {
    root, code, start(h) { host = h; },
    /** Shows this level's questions, and lets the model read the level while the player is still typing. */
    open() {
      const g = host.look(); if (g.level.id !== here) { stop(); here = g.level.id; try { turns = JSON.parse(localStorage.getItem("ask:" + here) || "[]"); } catch { turns = []; } draw(); } else { if (!turns.length) draw(); else buttons(); }
      const s = system(g); if (!live && (s !== warmed || Date.now() - this.at > 9 * 60_000)) { warmed = s; this.at = Date.now(); host.fetch("assistant", JSON.stringify({do: "warm", system: s})).catch(() => {}); }
    },
    /** The level was left, so the model gives its memory back. Opening the tab again loads it. The questions stay. */
    unload() { clearTimeout(away); stop(); if (!warmed) return; warmed = ""; host.unload(); },
    /** A quick look at the map keeps it loaded: loading and reading the same level again would cost more battery than waiting. */
    away(gone) { clearTimeout(away); if (gone) { stop(); away = setTimeout(() => this.unload(), LEFT_MS); } }, focus() { input.focus({preventScroll: true}); }, /** The cursor, selection, or last run changed. */ look() { if (root.isConnected && !live) buttons(); }, ask, rich, system, snippet, checked, get turns() { return turns; },
  };
})();
