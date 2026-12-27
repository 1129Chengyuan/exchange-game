"use strict";
/** The Ask tab: questions to a small language model on this Mac. It explains, and never sees the official solutions or the hints. */
const Ask = (() => {
  const RULES = `You are the helper inside Exchange, a game in which the player builds a stock trading system to learn Java. They are strong in Python. They can read Java, and write it slowly.

How to answer:
- Start with the answer: yes, no, almost, or the main reason. Then explain why, simply, like a patient friend who knows Java well. Most answers need 60 to 180 words. A quick question gets a quick answer.
- If something is wrong, go through every problem, one numbered point each: what it does now, why that's a problem, and what to change. Look at the meaning too, not only at whether it compiles. For example, is it comparing the right field for what they want?
- To show why code goes wrong, follow it with two or three real numbers.
- Compare with Python when it helps.
- Show short Java snippets of up to 6 lines when they make it clearer: the corrected line, or how a library call works. Put them in Markdown code blocks marked java. Never write a whole method of the level for them, or one they haven't tried yet. If they ask for that, say what to work out first.
- What the Java compiler says is always right, and so are the Java book pages. Never suggest code the compiler has just refused. Never offer two versions unless both are correct.
- Don't guess. When you can't tell from what you were given, say what to print or check.`;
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
  function code(g) {
    if (!g.code.trim()) return ""; let lines = g.code.split("\n").map((l, i) => `${i + 1}| ${l}`); const at = g.line - 1;
    if (lines.length > 90) lines = lines.slice(Math.max(0, at - 45), at + 45); while (lines.join("\n").length > 4500 && lines.length > 20) lines.pop();
    return `MY CODE NOW, ${g.file}.java:\n${lines.join("\n")}\n\n` + (g.selected ? `I selected this part, from line ${g.line}:\n${g.selected.slice(0, 800)}\n\n` : "");
  }
  function ran(r) {
    if (!r) return ""; const out = [];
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
  const HIDDEN = "The assistant started writing code for you, so the game hid it.";
  const real = t => t.split("\n").filter(l => l.trim() && !/^\s*(\/\/|import |[{}]+\s*$)/.test(l)).length;
  function inline(t) { return t.split(/(`[^`]+`|\*\*[^*]+\*\*)/).map(x => x[0] === "`" && x.length > 2 ? (x.length > 110 ? make("em", "", "(code hidden)") : make("code", "", x.slice(1, -1))) : x.startsWith("**") && x.length > 4 ? make("b", "", x.slice(2, -2)) : x); }
  /** Text, short lists, and code blocks of up to 8 lines. Longer blocks are hidden, also while they're still being written. */
  function rich(text) {
    const out = []; let total = 0;
    text.split("```").forEach((part, i) => {
      if (i % 2) { const body = part.replace(/^\w*\n/, "").trimEnd(), n = real(body); total += n; if (n > 8 || total > 16) { if (!out.some(e => e.className === "hid")) out.push(make("p", "hid", HIDDEN)); } else if (body) out.push(make("div", "block", make("div", "", "Java", tool("copy", "Copy", b => copy(b, body))), make("pre", "", Book.paint(body)))); return; }
      for (const p of part.split(/\n\s*\n|\n(?=\s*(?:[-*]|\d+\.) )/)) { const t = p.trim().replace(/^#+ /, ""); if (t) out.push(make("p", /^([-*]|\d+\.) /.test(t) ? "item" : "", inline(t.replace(/^[-*] /, "")))); }
    }); return out;
  }
  function show(t) {
    const waiting = !t.done && !t.text, last = t === turns.at(-1);
    const answer = make("div", "answer" + (t.done ? "" : " live"), t.error ? make("p", "bad", t.error) : t.text ? rich(t.text) : t.stopped ? make("p", "quiet", "Stopped.") : make("p", "thinking", t.state || "Starting. The first time takes a little longer."));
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
    const rows = g.selected ? g.selected.split("\n").length : 0, chip = (k, name, label) => { const b = make("button", without[k] ? "off" : "", icon(name, 15), label); b.type = "button"; b.setAttribute("aria-pressed", !without[k]); b.title = without[k] ? "Left out of your question. Click to include it" : "Sent with your question. Click to leave it out"; b.onclick = () => { without[k] = !without[k]; buttons(); }; return b; };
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
    const facts = await checked(question, g); if (live !== talk) return;
    const user = (own ? (without.code ? "" : code(g)) + (without.run ? "" : ran(r)) : "") + (pages.text ? "PAGES FROM THE JAVA BOOK:\n" + pages.text + "\n\n" : "") + (own ? "" : "This is a general question about Java. Answer it without mentioning the level or its classes.\n") + (facts ? facts + "\n\n" : "") + "MY QUESTION: " + question;
    const body = JSON.stringify({do: "ask", id, system: system(g), turns: [...old.flatMap(o => [{role: "user", content: o.question}, {role: "assistant", content: o.text}]), {role: "user", content: user}]});
    try {
      const reply = await host.fetch("ask?id=" + id, body, talk.stop.signal); if (!reply.ok) throw new Error(await reply.text());
      const reader = reply.body.pipeThrough(new TextDecoderStream()).getReader(); let rest = "";
      for (;;) {
        const {value, done} = await reader.read(); if (done) break; const lines = (rest + value).split("\n"); rest = lines.pop();
        for (const l of lines) { const m = JSON.parse(l); if (m.state) t.state = "Reading your code and the level."; if (m.text) t.text += m.text; if (m.done) Object.assign(t, {done: true, stopped: m.stopped, full: m.full, error: m.error}); }
        if (live === talk) { redraw(); if (list.lastChild.querySelector(".hid")) { stop(); t.stopped = false; redraw(); return; } }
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
    root, start(h) { host = h; },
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
