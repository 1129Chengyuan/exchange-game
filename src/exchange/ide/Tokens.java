package exchange.ide;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** A small Java lexer that accepts anything, for code that is only half typed. */
final class Tokens {
    private Tokens() {}

    enum Kind { WORD, NUMBER, STRING, CHAR, TEXT_BLOCK, LINE_COMMENT, COMMENT, SYMBOL }

    /** closed is false for a string or comment with no end. */
    record Token(Kind kind, int from, int to, String text, boolean closed) {
        boolean is(String s) { return text.equals(s) && kind != Kind.STRING; }
        boolean comment() { return kind == Kind.COMMENT || kind == Kind.LINE_COMMENT; }
        boolean name() { return kind == Kind.WORD && !KEYWORDS.contains(text); }
    }

    static final Set<String> KEYWORDS = Set.of("abstract", "assert", "boolean", "break", "byte", "case", "catch", "char", "class",
        "const", "continue", "default", "do", "double", "else", "enum", "extends", "final", "finally", "float", "for", "goto", "if",
        "implements", "import", "instanceof", "int", "interface", "long", "native", "new", "package", "private", "protected",
        "public", "return", "short", "static", "strictfp", "super", "switch", "synchronized", "this", "throw", "throws",
        "transient", "try", "void", "volatile", "while", "true", "false", "null", "_");

    private static final String[] SYMBOLS = {">>>=", "<<=", ">>=", ">>>", "...", "->", "::", "++", "--", "&&", "||", "==", "!=", "<=", ">=",
        "+=", "-=", "*=", "/=", "&=", "|=", "^=", "%=", "<<", ">>"};

    static List<Token> of(String s) {
        List<Token> out = new ArrayList<>();
        int i = 0, n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (Character.isWhitespace(c)) { i++; continue; }
            int from = i;
            Kind kind;
            boolean closed = true;
            if (Character.isJavaIdentifierStart(c)) {
                while (i < n && Character.isJavaIdentifierPart(s.charAt(i))) i++;
                kind = Kind.WORD;
            } else if (Character.isDigit(c) || c == '.' && i + 1 < n && Character.isDigit(s.charAt(i + 1))) {
                while (i < n) {
                    char d = s.charAt(i);
                    boolean exponent = (d == '+' || d == '-') && "eEpP".indexOf(s.charAt(i - 1)) >= 0 && !(s.startsWith("0x", from) && "eE".indexOf(s.charAt(i - 1)) >= 0);
                    if (i > from && !Character.isLetterOrDigit(d) && d != '_' && d != '.' && !exponent) break;
                    i++;
                }
                kind = Kind.NUMBER;
            } else if (s.startsWith("//", i)) {
                while (i < n && s.charAt(i) != '\n') i++;
                kind = Kind.LINE_COMMENT;
            } else if (s.startsWith("/*", i)) {
                int end = s.indexOf("*/", i + 2);
                closed = end >= 0;
                i = closed ? end + 2 : n;
                kind = Kind.COMMENT;
            } else if (s.startsWith("\"\"\"", i)) {
                i += 3;
                while (i < n && !s.startsWith("\"\"\"", i)) i += s.charAt(i) == '\\' ? 2 : 1;
                closed = i < n;
                i = Math.min(n, i + 3);
                kind = Kind.TEXT_BLOCK;
            } else if (c == '"' || c == '\'') {
                i++;
                while (i < n && s.charAt(i) != c && s.charAt(i) != '\n') i += s.charAt(i) == '\\' && i + 1 < n && s.charAt(i + 1) != '\n' ? 2 : 1;
                closed = i < n && s.charAt(i) == c;
                if (closed) i++;
                i = Math.min(i, n);
                kind = c == '"' ? Kind.STRING : Kind.CHAR;
            } else {
                i++;
                for (String x : SYMBOLS) if (s.startsWith(x, from)) { i = from + x.length(); break; }
                kind = Kind.SYMBOL;
            }
            out.add(new Token(kind, from, i, s.substring(from, i), closed));
        }
        return out;
    }

    /** Without comments. */
    static List<Token> code(String s) { return of(s).stream().filter(t -> !t.comment()).toList(); }

    /** True if pos is inside a comment or a string, where code help would be noise. */
    static boolean inText(List<Token> tokens, int pos) {
        for (Token t : tokens) {
            if (t.from() >= pos) return false;
            boolean text = t.comment() || t.kind() == Kind.STRING || t.kind() == Kind.CHAR || t.kind() == Kind.TEXT_BLOCK;
            if (text && (pos < t.to() || pos == t.to() && (t.kind() == Kind.LINE_COMMENT || !t.closed()))) return true;
        }
        return false;
    }

    static boolean identifier(String s) {
        if (s == null || s.isEmpty() || KEYWORDS.contains(s) || !Character.isJavaIdentifierStart(s.charAt(0))) return false;
        for (int i = 1; i < s.length(); i++) if (!Character.isJavaIdentifierPart(s.charAt(i))) return false;
        return s.indexOf('$') < 0;
    }
}
