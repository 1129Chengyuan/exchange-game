package exchange.ide;

import exchange.ide.Tokens.Kind;
import exchange.ide.Tokens.Token;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Set;

/**
 * Tidies indentation and spacing. It never moves code between lines, and gives the original back
 * if brackets don't match or anything but white space would change.
 */
final class Format {
    record Result(String text, String note) {}

    private static final int STEP = 4, WRAP = 8;
    private static final Set<String> HEADERS = Set.of("if", "for", "while", "switch", "synchronized", "try", "catch");
    private static final Set<String> VALUES = Set.of("this", "super", "true", "false", "null", "class");
    private static final Set<String> PRIMITIVES = Set.of("int", "long", "double", "float", "short", "byte", "char", "boolean");
    private static final Set<String> BINARY = Set.of("=", "+", "-", "*", "/", "%", "&", "|", "^", "&&", "||", "==", "!=", "<", ">", "<=", ">=", "?", ":",
        "->", "+=", "-=", "*=", "/=", "%=", "&=", "|=", "^=", "<<", ">>", ">>>", "<<=", ">>=", ">>>=");

    private final String code;
    private final List<Token> tokens;
    private final int[] partner; // the bracket that matches this one, for ( [ { and generic < >
    private final boolean[] unary;

    private Format(String code) {
        this.code = code;
        this.tokens = Tokens.of(code);
        this.partner = new int[tokens.size()];
        this.unary = new boolean[tokens.size()];
    }

    static Result of(String code) {
        Format f = new Format(code);
        if (!f.match()) return new Result(code, "Some brackets don't match yet, so nothing was changed.");
        String out = f.write();
        if (!same(code, out)) return new Result(code, "This file couldn't be tidied safely, so nothing was changed.");
        return new Result(out, "");
    }

    private static boolean same(String a, String b) {
        List<Token> x = Tokens.of(a), y = Tokens.of(b);
        if (x.size() != y.size()) return false;
        for (int i = 0; i < x.size(); i++) {
            Token p = x.get(i), q = y.get(i);
            if (p.kind() != q.kind()) return false;
            boolean ok = p.comment() ? p.text().replaceAll("\\s+", "").equals(q.text().replaceAll("\\s+", "")) : p.text().equals(q.text());
            if (!ok) return false;
        }
        return true;
    }

    private int beforeAt(int i) {
        while (--i >= 0) if (!tokens.get(i).comment()) return i;
        return -1;
    }

    private Token before(int i) {
        int at = beforeAt(i);
        return at < 0 ? null : tokens.get(at);
    }

    private int after(int i) {
        while (++i < tokens.size()) if (!tokens.get(i).comment()) return i;
        return -1;
    }

    private boolean match() {
        java.util.Arrays.fill(partner, -1);
        Deque<Integer> open = new ArrayDeque<>();
        for (int i = 0; i < tokens.size(); i++) {
            Token t = tokens.get(i);
            if (!t.closed()) return false;
            if (t.kind() != Kind.SYMBOL) continue;
            if ("([{".contains(t.text())) open.push(i);
            else if (")]}".contains(t.text())) {
                if (open.isEmpty() || "([{".indexOf(tokens.get(open.peek()).text()) != ")]}".indexOf(t.text())) return false;
                partner[i] = open.peek();
                partner[open.pop()] = i;
            } else if (t.is("<") && partner[i] < 0) generic(i);
        }
        for (int i = 0; i < tokens.size(); i++) {
            Token t = tokens.get(i), p = before(i);
            if (t.kind() != Kind.SYMBOL || !Set.of("+", "-", "!", "~").contains(t.text())) continue;
            boolean value = p != null && (p.kind() == Kind.WORD ? p.name() || VALUES.contains(p.text())
                : p.kind() != Kind.SYMBOL || Set.of(")", "]", "}", "++", "--").contains(p.text()) && !cast(beforeAt(i)));
            unary[i] = !value;
        }
        return open.isEmpty();
    }

    /** (int) and the like. */
    private boolean cast(int i) {
        return tokens.get(i).is(")") && partner[i] == i - 2 && PRIMITIVES.contains(tokens.get(i - 1).text());
    }

    /** Marks < and > as type brackets if only type-like things are between them. */
    private void generic(int from) {
        Deque<Integer> open = new ArrayDeque<>();
        List<int[]> pairs = new ArrayList<>();
        for (int i = from; i < tokens.size(); i++) {
            Token t = tokens.get(i);
            if (t.is("<")) open.push(i);
            else if (t.kind() == Kind.SYMBOL && t.text().matches(">{1,3}")) {
                for (int k = 0; k < t.text().length(); k++) {
                    if (open.isEmpty()) return;
                    pairs.add(new int[] {open.pop(), i});
                }
                if (open.isEmpty()) {
                    for (int[] p : pairs) { partner[p[0]] = p[1]; partner[p[1]] = p[0]; }
                    return;
                }
            } else if (!(t.name() || t.comment() || PRIMITIVES.contains(t.text()) || Set.of(",", ".", "?", "&", "[", "]", "@", "extends", "super").contains(t.text()))) return;
        }
    }

    private static final class Frame {
        final boolean brace;
        final int close, inner;
        boolean expression, list, isEnum;     // what kind of brace
        boolean fresh = true, pending, inCase, caseBody, sawNew;
        int extra, statement, original;       // extra indent after a header without braces; indent of the current statement
        int questions;
        String first = "";
        Frame(boolean brace, int close, int inner) { this.brace = brace; this.close = close; this.inner = inner; this.statement = inner; }
        void end() { fresh = true; pending = false; extra = 0; inCase = false; sawNew = false; first = ""; isEnum = false; questions = 0; }
    }

    private String write() {
        StringBuilder out = new StringBuilder();
        Deque<Frame> stack = new ArrayDeque<>();
        stack.push(new Frame(true, 0, 0));
        int line = 0, original = 0, annotation = -1; // indent of the current line; last token of an annotation at the start of a statement
        for (int i = 0; i < tokens.size(); i++) {
            Token t = tokens.get(i);
            String gap = code.substring(i == 0 ? 0 : tokens.get(i - 1).to(), t.from());
            boolean starts = i == 0 || gap.indexOf('\n') >= 0;
            Frame top = stack.peek();
            boolean body = top.pending && t.is("{"); // the block of an if, a loop, or a case
            if (top.pending && !t.comment()) {
                top.pending = false;
                if (starts && !body) top.extra += STEP;
            }
            int shift = 0;
            if (starts) {
                if (i > 0) out.append(gap.indexOf('\n') != gap.lastIndexOf('\n') ? "\n\n" : "\n");
                int old = t.from() - (code.lastIndexOf('\n', t.from() - 1) + 1);
                line = indent(stack, t, i, old);
                shift = line - old;
                original = old;
                out.append(" ".repeat(line));
            } else out.append(" ".repeat(space(i, gap.length(), top)));
            out.append(t.kind() == Kind.COMMENT ? comment(t.text(), shift, line) : t.text());
            if (t.comment()) continue;

            if (top.brace && top.fresh && i > annotation && !body) {
                int next = after(i);
                if (t.is("@") && next > 0 && !tokens.get(next).is("interface")) {
                    int last = next;
                    while (after(last) > 0 && tokens.get(after(last)).is(".")) last = after(after(last));
                    if (after(last) > 0 && tokens.get(after(last)).is("(")) last = partner[after(last)];
                    annotation = last;
                } else if (!t.is("}") && !t.is(";")) {
                    top.fresh = false;
                    top.statement = line;
                    top.original = original;
                    top.first = t.text();
                    top.inCase = t.is("case") || t.is("default") && next > 0 && (tokens.get(next).is(":") || tokens.get(next).is("->"));
                }
            }
            if (t.kind() == Kind.WORD) {
                if (t.is("new")) top.sawNew = true;
                if (t.is("enum")) top.isEnum = true;
                if (top.brace && (t.is("else") || t.is("do") || t.is("try") && after(i) > 0 && !tokens.get(after(i)).is("("))) { top.pending = true; top.fresh = true; }
                continue;
            }
            if (t.kind() != Kind.SYMBOL) continue;
            switch (t.text()) {
                case "(", "[" -> stack.push(new Frame(false, line, line));
                case ")", "]" -> {
                    stack.pop();
                    top = stack.peek();
                    Token head = t.is(")") ? before(partner[i]) : null;
                    int next = after(i);
                    boolean value = head != null && head.is("switch") && !top.first.equals("switch");
                    if (head != null && top.brace && HEADERS.contains(head.text()) && !value && !(next > 0 && head.is("while") && tokens.get(next).is(";"))) {
                        top.pending = true;
                        top.fresh = true;
                    }
                }
                case "{" -> {
                    int at = beforeAt(i);
                    Token p = at < 0 ? null : tokens.get(at), head = p != null && p.is(")") ? before(partner[at]) : null;
                    boolean headed = body || head != null && HEADERS.contains(head.text()) || p != null && p.is("finally");
                    boolean value = head != null && head.is("switch") && !body;
                    boolean array = p != null && (p.is("=") || p.is("]") || p.is(",") || p.is("{") && top.list || p.is("(") && !top.brace);
                    boolean expression = !top.brace || array || value || p != null && p.is("->") && !body || !headed && top.sawNew;
                    int close = expression ? line : top.statement;
                    Frame f = new Frame(true, close, close + STEP);
                    f.expression = expression;
                    f.list = array || top.isEnum;
                    top.fresh = false;
                    stack.push(f);
                }
                case "}" -> {
                    boolean ended = !stack.pop().expression;
                    if (ended && stack.peek().brace) stack.peek().end();
                }
                case ";" -> { if (top.brace) { top.end(); top.list = false; } }
                case "," -> { if (top.brace && top.list) top.end(); }
                case "?" -> { if (partner[i] < 0) top.questions++; }
                case "->" -> { if (top.inCase) { top.inCase = false; top.pending = true; top.fresh = true; } }
                case ":" -> {
                    if (top.inCase && top.questions == 0) { top.end(); top.caseBody = true; }
                    else if (top.questions > 0) top.questions--;
                }
                default -> { }
            }
        }
        return tokens.isEmpty() ? "" : out.append('\n').toString();
    }

    private int indent(Deque<Frame> stack, Token t, int i, int old) {
        Frame top = stack.peek();
        if (t.is("}") || t.is(")") || t.is("]")) return top.close;
        if (!top.brace) {
            for (Frame f : stack) if (f.brace) return f.statement + wrap(f, old);
        }
        if (!top.fresh) return t.is("{") ? top.statement : top.statement + wrap(top, old);
        int next = t.comment() ? after(i) : i;
        boolean label = next >= 0 && (tokens.get(next).is("case") || tokens.get(next).is("default") && after(next) > 0 && (tokens.get(after(next)).is(":") || tokens.get(after(next)).is("->")));
        return top.inner + top.extra + (top.caseBody && !label ? STEP : 0);
    }

    /** Continued lines go in by 8, or stay at 4 if that's how they were. */
    private static int wrap(Frame f, int old) { return old - f.original == STEP ? STEP : WRAP; }

    /** Later lines of a comment move with its first one. */
    private static String comment(String text, int shift, int indent) {
        if (text.indexOf('\n') < 0) return text;
        String[] lines = text.split("\n", -1);
        StringBuilder out = new StringBuilder(lines[0].stripTrailing());
        for (int i = 1; i < lines.length; i++) {
            String s = lines[i].strip();
            int old = lines[i].length() - lines[i].stripLeading().length();
            out.append('\n');
            if (!s.isEmpty()) out.append(" ".repeat(s.startsWith("*") ? indent + 1 : Math.max(0, old + shift))).append(s);
        }
        return out.toString();
    }

    /** Spaces between this token and the one before it on the same line. */
    private int space(int i, int had, Frame top) {
        Token b = tokens.get(i), a = tokens.get(i - 1);
        if (b.comment()) return Math.max(1, had);
        if (a.comment()) return Math.max(1, Math.min(1, had));
        String x = a.kind() == Kind.SYMBOL ? a.text() : "", y = b.kind() == Kind.SYMBOL ? b.text() : "";
        boolean openA = x.equals("<") && partner[i - 1] >= 0, openB = y.equals("<") && partner[i] >= 0;
        boolean closeA = x.startsWith(">") && partner[i - 1] >= 0, closeB = y.startsWith(">") && partner[i] >= 0;
        if (x.equals("(") || x.equals("[") || y.equals(")") || y.equals("]") || y.equals(";") || y.equals(",") || y.equals("...")) return 0;
        if (x.equals(".") || y.equals(".") || x.equals("::") || y.equals("::") || x.equals("@")) return 0;
        if (openA || closeB) return 0;
        if (x.equals(",") || x.equals(";") || x.equals("...")) return 1;
        if (unary[i - 1]) return 0;
        if (x.equals("{") || y.equals("}")) return x.equals("{") && y.equals("}") ? 0 : Math.min(1, had);
        if (openB) return a.name() ? 0 : 1;
        if (y.equals("++") || y.equals("--")) return a.kind() == Kind.WORD && a.name() || x.equals(")") || x.equals("]") ? 0 : 1;
        if (x.equals("++") || x.equals("--")) {
            Token p = before(i - 1);
            boolean postfix = p != null && (p.name() || p.is(")") || p.is("]"));
            if (!postfix) return 0;
        }
        if (closeA) {
            Token p = before(partner[i - 1]);
            if (y.equals("(") || y.equals("[") || p != null && p.is(".")) return 0;
            return 1;
        }
        if (y.equals("(")) {
            if (a.kind() == Kind.WORD) return a.name() || a.is("super") || a.is("this") ? 0 : 1;
            return x.equals(")") ? Math.min(1, had) : 1;
        }
        if (y.equals("[")) return a.kind() == Kind.WORD || x.equals("]") || x.equals(")") ? 0 : 1;
        if (y.equals("{") && x.equals("]")) return Math.min(1, had);
        if (y.equals(":")) {
            if (top.inCase && top.questions == 0) return 0;
            Token p = before(i - 1);
            if (a.name() && (p == null || p.is("{") || p.is("}") || p.is(";"))) return 0; // a loop label
        }
        if (BINARY.contains(x) || BINARY.contains(y)) return 1;
        return 1;
    }
}
