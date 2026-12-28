import exchange.core.Levels;
import exchange.ide.Ide;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Checks the editor's help. A | in the code marks the cursor. Run it from the game's folder:
 * java -cp build/classes:build/tests IdeTest
 */
public class IdeTest {
    static final Path ROOT = Path.of("").toAbsolutePath();
    static final Path CLASSES = ROOT.resolve(System.getProperty("classes", "build/classes"));
    static final boolean SHOW = Boolean.getBoolean("show");
    static final String TOP = "import desk.*;\nimport java.util.*;\npublic class T {\n";
    static Ide ide;
    static int checks, bad;

    public static void main(String[] args) throws Exception {
        long t = System.nanoTime();
        ide = new Ide(CLASSES);
        ask("check", TOP + "}");
        System.out.printf("First answer after %d ms%n", (System.nanoTime() - t) / 1_000_000);
        Thread.sleep(4000);
        check(); complete(); reading(); renaming(); format(); broken(); trace(); speed();
        System.out.println(checks + " checks, " + (bad == 0 ? "all good" : bad + " problem(s)"));
        System.exit(bad == 0 ? 0 : 1);
    }

    static String ask(String action, String code, String... more) throws Exception {
        int pos = code.indexOf('|');
        Map<String, String> q = new HashMap<>(), files = new LinkedHashMap<>();
        if (pos >= 0) q.put("pos", "" + pos);
        for (int i = 0; i + 1 < more.length; i += 2) if (more[i].startsWith("file:")) files.put(more[i].substring(5), more[i + 1]); else q.put(more[i], more[i + 1]);
        files.put("T", pos < 0 ? code : code.substring(0, pos) + code.substring(pos + 1));
        return ide.handle(action, files, "T", q);
    }

    /** Wanted text must be in the answer, or must not be if it starts with "!". */
    static void want(String name, String answer, String... parts) {
        for (String p : parts) {
            checks++;
            boolean not = p.startsWith("!");
            if (answer.contains(not ? p.substring(1) : p) != not) continue;
            bad++;
            System.out.println("PROBLEM " + name + ": " + (not ? "should not have " + p.substring(1) : "missing " + p) + "\n    " + answer.substring(0, Math.min(900, answer.length())));
        }
        if (SHOW) System.out.println(name + ": " + answer.substring(0, Math.min(500, answer.length())));
    }

    static String method(String body) { return TOP + "    private final Map<Long, Order> all = new HashMap<>();\n    private final List<Order> orders = new ArrayList<>();\n    int go(Order order, int n) {\n" + body + "\n        return 0;\n    }\n}\n"; }
    static String label(String s) { return "\"label\":\"" + s + "\""; }

    static void check() throws Exception {
        want("clean", ask("check", method("")), "\"errors\":[]", "\"warnings\":[]");
        want("type error", ask("check", method("        int x = \"a\";")), "\"line\":7", "\"explain\":", "incompatible types");
        want("semicolon", ask("check", method("        int x = 3")), "';' expected");
        want("boxed ==", ask("check", method("        Integer a = 1, b = 2;\n        if (a == b) return 1;")), "doesn't compare the numbers");
        want("null is fine", ask("check", method("        Integer a = 1;\n        if (a == null || a == 5) return 1;")), "\"warnings\":[]");
        want("string ==", ask("check", method("        if (order.trader() == order.stock()) return 1;")), "doesn't compare the text");
        want("unused local", ask("check", method("        int waste = 3;")), "Nothing uses waste");
        want("unused import", ask("check", "import java.util.List;\n" + TOP + "}"), "Nothing uses this import");
        want("wrong key", ask("check", method("        all.get(n);")), "The map's keys are Long, but this is Integer");
        want("right key", ask("check", method("        all.get(order.id());")), "\"warnings\":[]");
        want("whole division", ask("check", method("        double x = order.price() / n;\n        System.out.println(x);")), "drops the decimals");
        want("other file", ask("check", method(""), "file:U", "public class U { int x = true; }"), "\"file\":\"U.java\"");
    }

    static void complete() throws Exception {
        want("record members", ask("complete", method("        order.|")), label("price"), label("withShares"), "\"detail\":\"int\"", "!" + label("BUY"));
        want("chained", ask("complete", method("        int x = orders.get(0).side().|")), label("other"), label("ordinal"));
        want("static", ask("complete", method("        Side s = Side.|;")), label("BUY"), label("valueOf"), "!" + label("other"));
        want("generics", ask("complete", method("        all.entrySet().iterator().next().|")), label("getKey"), "\"detail\":\"Long\"", "\"detail\":\"Order\"");
        want("lambda", ask("complete", method("        orders.removeIf(o -> o.|)")), label("shares"));
        want("comparing", ask("complete", method("        orders.sort(Comparator.comparing(o -> o.|));")), label("price"));
        want("nested lambda", ask("complete", method("        all.forEach((id, o) -> {\n            o.|\n        });")), label("trader"));
        want("reference", ask("complete", method("        orders.sort(Comparator.comparingInt(Order::|));")), label("price"), "\"insert\":\"price\"");
        want("next statement", ask("complete", method("        order.|\n        n = 5;")), label("price"));
        want("not imported", ask("complete", "public class T { void a() { Collections.| } }"), label("sort"), "import java.util.*;");
        want("open bracket", ask("complete", method("        System.out.println(order.|")), label("price"));
        want("in scope", ask("complete", method("        int count = 0;\n        co|")), label("count"), "\"kind\":\"variable\"");
        want("fields", ask("complete", method("        or|")), label("orders"), label("order"));
        want("import a type", ask("complete", "public class T {\n    void a() { ArrayL| }\n}"), label("ArrayList"), "import java.util.*;");
        want("no second import", ask("complete", method("        ArrayL|")), label("ArrayList"), "!import java.util.*");
        want("new", ask("complete", method("        Map<Long, Integer> m = new |")), "[{" + label("HashMap"), "\"insert\":\"HashMap\\u003c>()\"");
        want("enum wanted", ask("complete", method("        if (order.side() == |)")), "[{" + label("Side.BUY"));
        want("enum cases", ask("complete", method("        switch (order.side()) {\n            case |\n        }")), label("BUY"), label("SELL"));
        want("sealed cases", ask("complete", method("        Report r = null;\n        switch (r) {\n            case |\n        }")), label("Report.Fill"));
        want("pattern", ask("complete", method("        Object x = order;\n        if (x instanceof Order found && found.|)")), label("price"));
        want("snippets", ask("complete", method("        fo|")), label("fori"), label("foreach"), label("for"), "(Order ${1:");
        want("sout", ask("complete", method("        sou|")), "System.out.println($0);");
        want("class level", ask("complete", TOP + "    pri|\n}"), label("private"), "!" + label("println"));
        want("implements", ask("complete", "import desk.*;\npublic class T implements Strategy {\n    |\n}"), label("next"), "public int next(MarketState now)");
        want("import line", ask("complete", "import java.util.|\npublic class T {}"), label("*"), label("ArrayDeque"), label("concurrent"));
        want("in a string", ask("complete", method("        String s = \"order.|\";")), "\"items\":[]");
        want("in a comment", ask("complete", method("        // order.|")), "\"items\":[]");
        want("naming", ask("complete", method("        Order |")), "\"items\":[]");
        want("naming, asked", ask("complete", method("        List<Order> |"), "asked", "1"), label("orders"));
        want("own class", ask("complete", method("        new |").replace("int go", "record Pair(int a) {}\n    int go")), label("Pair"));
        want("other file", ask("complete", method("        new U().|"), "file:U", "public class U { int secret; private int hidden; }"), label("secret"), "!hidden");
    }

    static void reading() throws Exception {
        want("hover java", ask("hover", method("        all.g|et(3L);")), "Order get(Object key)", "O(1) for HashMap");
        want("hover desk", ask("hover", method("        order.with|Shares(3);")), "Order withShares(int shares)", "makes a copy");
        want("hover desk type", ask("hover", method("        Ord|er x = null;")), "record Order(long id", "One order from one trader");
        want("hover local", ask("hover", method("        va|r x = all.values();")), "Collection\\u003cOrder> x");
        want("hover nothing", ask("hover", method("        |")), "{}");
        want("signature", ask("signature", method("        all.put(order.id(), |);")), "\"param\":1", "Long key", "Order value");
        want("signature, unfinished", ask("signature", method("        Math.max(n, |")), "\"param\":1", "int a", "\"help\":\"The larger");
        want("signature new", ask("signature", method("        new Trade(1, 2, |)")), "\"param\":2", "int price");
        want("signature own", ask("signature", method("        go(|)")), "Order order", "int n");
        want("signature, inside another", ask("signature", method("        orders.add(n > 0 ? new Order(1, null, null, null, order.pri|ce(), n) : order);")), "\"param\":4", "int shares");
        want("signature none", ask("signature", method("        n = 3;|")), "\"signatures\":[]");
        want("define", ask("define", method("        ord|ers.clear();")), "\"file\":\"T\"", "\"offset\":" + method("").indexOf("orders"));
        want("define desk", ask("define", method("        order.pri|ce();")), "\"file\":\"Order\"", "\"readOnly\":true", "public record Order");
        want("define java", ask("define", method("        orders.cl|ear();")), "part of Java itself");
        want("usages", ask("usages", method("        orders.clear();\n        ord|ers.size();")), "\"line\":5", "\"line\":7", "\"line\":8", "!\"line\":6");
        want("outline", ask("outline", method("").replace("|", "")), "\"name\":\"T\"", "\"name\":\"orders\"", "\"name\":\"go\"", "(Order, int) int");
    }

    static void renaming() throws Exception {
        want("rename", ask("rename", method("        ord|ers.clear();"), "name", "queue"), "\"count\":2", "\"text\":\"queue\"");
        want("rename keyword", ask("rename", method("        ord|ers.clear();"), "name", "class"), "\"error\":");
        want("rename bad", ask("rename", method("        ord|ers.clear();"), "name", "a b"), "\"error\":");
        want("rename clash", ask("rename", method("        ord|ers.clear();"), "name", "all"), "already called all");
        want("rename shadow", ask("rename", method("        ord|ers.clear();"), "name", "order"), "already called order");
        want("rename game", ask("rename", method("        order.pri|ce();"), "name", "cost"), "belongs to the game");
        want("rename file class", ask("rename", "public class T| {}", "name", "V"), "has to stay");
        want("rename interface method", ask("rename", "import desk.*;\npublic class T implements Strategy { public int ne|xt(MarketState m) { return 0; } }", "name", "v"), "from outside your code");
        want("rename across files", ask("rename", "public class T { int va|lue; }", "name", "v", "file:U", "public class U { int a(T t) { return t.value; } }"), "\"U\":[", "\"count\":2");
        want("rename component", ask("rename", "public class T { record P(int a|) { P { if (a < 0) a = 0; } int b() { return a + a() + this.a; } } }", "name", "z"), "\"count\":6");
        want("rename override", ask("rename", "public class T { interface A { int f|(); } record B() implements A { public int f() { return 1; } } int g(A a) { return a.f(); } }", "name", "h"), "\"count\":3");
        want("rename label", ask("rename", method("        ord|ers.clear();")), "\"name\":\"orders\"", "\"count\":2");
    }

    static void format() throws Exception {
        String messy = "public class T{\nint a( int x ,int y){\nif(x<y)\nreturn -x+ y;\nfor(int i=0;i<x;i++){\ny+=i ;}\nList<Map<Long,Integer>>m=new ArrayList<>( );\nswitch(x){\ncase 1->y++;\ncase 2->{\ny--;\n}\n}\nreturn x>0?x:-y;\n}\n}";
        want("format", ask("format", messy), "public class T {\\n    int a(int x, int y) {\\n        if (x \\u003c y)\\n            return -x + y;\\n        for (int i = 0; i \\u003c x; i++) {\\n            y += i; }\\n"
            + "        List\\u003cMap\\u003cLong, Integer>> m = new ArrayList\\u003c>();\\n        switch (x) {\\n            case 1 -> y++;\\n            case 2 -> {\\n                y--;\\n            }\\n        }\\n        return x > 0 ? x : -y;\\n    }\\n}\\n");
        want("format broken", ask("format", "class T { void a( { }"), "\"changed\":false", "brackets don't match");
        want("format text block", ask("format", "class T {\nString s = \"\"\"\n  a  b\n    \"\"\";\n}"), "\\n  a  b\\n    \\\"\\\"\\\";");
        for (Path p : solutions("")) want("format " + p, ask("format", Files.readString(p).replace("|", "I")), "\"note\":\"\"");
    }

    /** Every solution cut off at many places. Nothing may throw, and every answer must be JSON. */
    static void broken() throws Exception {
        List<Path> all = solutions("");
        int n = 0;
        for (int k = 0; k < all.size(); k += Math.max(1, all.size() / 8)) {
            String s = Files.readString(all.get(k)).replace("|", "/");
            for (int at = 40; at < s.length(); at += Math.max(37, s.length() / 14)) for (String cut : List.of(s.substring(0, at) + "|", s.substring(0, at) + "|" + s.substring(Math.min(s.length(), at + 9))))
                for (String a : List.of("check", "complete", "signature", "hover", "define", "usages", "rename", "format", "outline")) {
                    String r = ask(a, cut, "name", "fresh");
                    n++;
                    if (r.length() < 3 && !a.equals("hover") && !a.equals("define")) want(a + " cut at " + at + " in " + all.get(k), r, "something");
                }
        }
        for (String s : List.of("|", "x|", "}|", "((((|", "\"|", "/*|", "class|", "import|", "class T { int |", "class T { void a() { new |", "@|", "🙂|", "class T { int a = b.c(d.|"))
            for (String a : List.of("check", "complete", "signature", "hover", "define", "usages", "rename", "format", "outline")) want(a + " of " + s, ask(a, s, "name", "y"), "{");
        System.out.println(n + " answers for code cut off in the middle");
    }

    static List<Path> solutions(String start) throws Exception {
        List<Path> out = new ArrayList<>();
        try (var s = Files.walk(ROOT.resolve("levels/solutions"))) { s.filter(p -> p.toString().endsWith(".java") && p.getParent().getFileName().toString().startsWith(start)).sorted().forEach(out::add); }
        return out;
    }

    static void trace() throws Exception {
        for (String id : List.of("1-1", "1-4")) for (int event : List.of(0, 4)) {
            long t = System.nanoTime();
            String r = ide.trace(Levels.find(id), List.of(ROOT.resolve("levels/solutions/" + id + "/Exchange.java")), java.util.Set.of(), 1, event);
            System.out.printf("trace %s event %d: %d ms, %d steps%n", id, event, (System.nanoTime() - t) / 1_000_000, r.split("\"line\":").length - 1);
            want("trace " + id, r, "\"method\":\"submit\"", "\"name\":\"order\"", "\"name\":\"buyers\"", "\"file\":\"Exchange.java\"", "\"truncated\":false", "\"returned\":");
        }
        Path dir = Files.createTempDirectory("ide-test"), f = dir.resolve("Exchange.java");
        String s = Files.readString(ROOT.resolve("levels/solutions/1-4/Exchange.java"));
        Files.writeString(f, s.replace("sellers = new TreeMap<>()", "sellers = new TreeMap<>((a, b) -> {\n            int c = Integer.compare(a, b);\n            return c;\n        })"));
        String all = "";
        for (int e = 0; e < 12 && !all.contains("\"name\":\"c\""); e++) all = ide.trace(Levels.find("1-4"), List.of(f), java.util.Set.of(), 1, e);
        want("trace into a comparator", all, "(lambda)", "\"name\":\"c\"");
        Files.writeString(f, s.replace("int left = order.shares();", "int left = order.shares(); Order none = null; left += none.price();"));
        want("trace a crash", ide.trace(Levels.find("1-4"), List.of(f), java.util.Set.of(), 1, 0), "\"threw\":\"NullPointerException", "Your code threw");
        Files.writeString(f, s.replace("int left = order.shares();", "int left = order.shares(); while (left > 0) {\n left = left + 1 - 1;\n }"));
        want("trace a loop", ide.trace(Levels.find("1-4"), List.of(f), java.util.Set.of(), 1, 0), "\"truncated\":true", "first 400");
        Files.writeString(f, "class {");
        want("trace broken code", ide.trace(Levels.find("1-4"), List.of(f), java.util.Set.of(), 1, 0), "\"steps\":[]", "doesn't compile");
        exchange.core.Runner.deleteTree(dir);
    }

    static void speed() throws Exception {
        String s = Files.readString(ROOT.resolve("levels/solutions/1-4/Exchange.java")).replace("||", "&&"); // | is the cursor here
        int at = s.indexOf("order.shares();") + 6;
        for (String a : List.of("check", "complete", "signature", "hover", "define", "usages", "rename", "format", "outline")) {
            long[] t = new long[25];
            for (int i = 0; i < t.length; i++) {
                String code = s.substring(0, at) + "|" + s.substring(at) + "\n".repeat(i + 1); // new text each time, so nothing is remembered
                long from = System.nanoTime();
                ask(a, code, "name", "fresh");
                t[i] = System.nanoTime() - from;
            }
            java.util.Arrays.sort(t);
            System.out.printf("%-10s median %.1f ms, slowest %.1f ms%n", a, t[12] / 1e6, t[24] / 1e6);
            checks++;
            if (t[12] > 150e6) { bad++; System.out.println("PROBLEM " + a + " is too slow"); }
        }
    }
}
