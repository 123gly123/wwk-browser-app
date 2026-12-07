
package com.wanweiju.browser;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * WWK 内核的 JS 执行引擎（自研子集，不是 V8 / Rhino / Nashorn）。
 *
 * 为什么是「子集」：完整 ECMAScript + Web API 是数百万行工程，一个 APK 装不下。
 * 这里做的是能真跑的那部分，覆盖绝大多数传统站点脚本与轻量 DOM 操作：
 *   词法/语法：标识符、数字、字符串、注释、对象/数组字面量、函数声明与表达式、
 *              var/let/const、if/else、for/while/do-while、break/continue/return、
 *              一元与二元运算、三元、赋值、成员/下标/调用、for-in、typeof、new(简化)
 *   运行时：作用域链与闭包、原型链（简化）、this、异常兜底、控制流信号
 *   内置：console / Math / JSON / parseInt / parseFloat / isNaN / String / Number /
 *         Boolean / Array / Object / Date(简化) / encodeURIComponent / decodeURIComponent
 *   DOM 桥：document.getElementById / querySelector(All) / createElement / createTextNode /
 *           body / head / title / write；元素 textContent / innerHTML / style / classList /
 *           getAttribute / setAttribute / appendChild / removeChild / children /
 *           parentNode / querySelector(All) / addEventListener / click
 *           以及 DOMContentLoaded / load / click 事件（FIFO 派发）
 *
 * 明确没做（不装作有）：RegExp 引擎、Promise/async/await、generator、Symbol、
 *   Proxy、完整原型与描述符、eval(受限版)、getter/setter、with、模块系统、
 *   XMLHttpRequest/fetch（网络归 App 层）、定时器真实调度（setTimeout 记为可选立即执行）。
 *
 * 设计要点：不依赖任何第三方库，Java 7 / Android API 16 兼容；
 * 所有脚本异常都被 Env 捕获成 console 记录，绝不冒到渲染线程导致 App 崩溃。
 */
public final class WwkScript {
    private WwkScript() {}

    /* ===================== 值模型 ===================== */
    public static final Object UNDEF = new Object() {
        @Override public String toString() { return "undefined"; }
    };
    public static final Object NULL = new Object() {
        @Override public String toString() { return "null"; }
    };

    public interface Native {
        Object call(List<Object> args);
    }

    public static class JObj {
        final LinkedHashMap<String, Object> props = new LinkedHashMap<String, Object>();
        JObj proto;
        String cls = "Object";
        JObj() {}
        JObj(String c) { cls = c; }
        Object get(String k) {
            JObj o = this;
            int guard = 0;
            while (o != null && guard++ < 32) {
                if (o.props.containsKey(k)) return o.props.get(k);
                o = o.proto;
            }
            return UNDEF;
        }
        void put(String k, Object v) { props.put(k, v); }
    }
    public static final class JArr extends JObj {
        final List<Object> items = new ArrayList<Object>();
        JArr() { cls = "Array"; }
    }
    public static final class JFn extends JObj {
        final FnExpr ast; final Scope closure;
        JFn(FnExpr a, Scope s) { ast = a; closure = s; cls = "Function"; }
    }
    public static final class JNative extends JObj {
        final Native fn; final String name;
        JNative(String n, Native f) { name = n; fn = f; cls = "Function"; }
    }
    /** DOM 节点代理：JS 侧看到的 element / text node */
    public static final class DomRef extends JObj {
        final WwkBrowserKernel.Node node;
        DomRef(WwkBrowserKernel.Node n) {
            node = n; cls = n.tag.equals("#text") ? "Text" : "Element";
        }
    }
    /** style 代理：赋值要回写到节点的 style 属性，不能只存在 JS 对象里 */
    public static final class StyleObj extends JObj {
        final WwkBrowserKernel.Node node; final Env env;
        StyleObj(WwkBrowserKernel.Node n, Env e) { node = n; env = e; cls = "CSSStyleDeclaration"; }
    }

    /* ===================== 词法 ===================== */
    static final class Tk {
        static final int ID = 1, NUM = 2, STR = 3, OP = 4, KW = 5, EOF = 6;
        int type; String s; double num; int line;
        Tk(int t, String v, int l) { type = t; s = v; line = l; }
    }
    static final java.util.HashSet<String> KEYWORDS = new java.util.HashSet<String>(java.util.Arrays.asList(
        "var", "let", "const", "function", "return", "if", "else", "for", "while", "do",
        "break", "continue", "typeof", "new", "in", "this", "null", "true", "false",
        "undefined", "void", "delete", "try", "catch", "finally", "throw", "switch",
        "case", "default", "instanceof"));
    static final String[] OPS3 = { "===", "!==", ">>>", "<<=", ">>=", "**=" };
    static final String[] OPS2 = { "==", "!=", "<=", ">=", "&&", "||", "++", "--", "+=", "-=",
        "*=", "/=", "%=", "<<", ">>", "=>", "?.", "??" };

    static final class Lexer {
        final String s; int i = 0, line = 1; final List<String> err;
        Lexer(String src, List<String> err) { s = src; this.err = err; }
        char c() { return i < s.length() ? s.charAt(i) : '\0'; }
        char nc() { return i + 1 < s.length() ? s.charAt(i + 1) : '\0'; }
        List<Tk> all() {
            List<Tk> out = new ArrayList<Tk>();
            while (true) {
                Tk t = next();
                out.add(t);
                if (t.type == Tk.EOF) break;
            }
            return out;
        }
        Tk next() {
            while (i < s.length()) {
                char ch = c();
                if (ch == '\n') { line++; i++; continue; }
                if (Character.isWhitespace(ch)) { i++; continue; }
                if (ch == '/' && nc() == '/') {
                    i += 2; while (i < s.length() && c() != '\n') i++; continue;
                }
                if (ch == '/' && nc() == '*') {
                    i += 2;
                    while (i < s.length() && !(c() == '*' && nc() == '/')) { if (c() == '\n') line++; i++; }
                    i = Math.min(s.length(), i + 2); continue;
                }
                break;
            }
            if (i >= s.length()) return new Tk(Tk.EOF, "", line);
            int ln = line;
            char ch = c();

            // 字符串（含常见转义）
            if (ch == '"' || ch == '\'' || ch == '`') {
                char q = ch; i++;
                StringBuilder b = new StringBuilder();
                while (i < s.length() && c() != q) {
                    char x = c();
                    if (x == '\\') {
                        i++; if (i >= s.length()) break;
                        char e = c(); i++;
                        if (e == 'n') b.append('\n');
                        else if (e == 't') b.append('\t');
                        else if (e == 'r') b.append('\r');
                        else if (e == 'b') b.append('\b');
                        else if (e == 'f') b.append('\f');
                        else if (e == '0') b.append('\0');
                        else if (e == 'u' && i + 4 <= s.length()) {
                            try { b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; }
                            catch (Exception ex) { b.append('u'); }
                        } else b.append(e);
                    } else { if (x == '\n') line++; b.append(x); i++; }
                }
                if (i < s.length()) i++;
                Tk t = new Tk(Tk.STR, b.toString(), ln); return t;
            }
            // 数字
            if (Character.isDigit(ch) || (ch == '.' && Character.isDigit(nc()))) {
                int a = i;
                if (ch == '0' && (nc() == 'x' || nc() == 'X')) {
                    i += 2; while (i < s.length() && isHex(c())) i++;
                    try { Tk t = new Tk(Tk.NUM, "", ln); t.num = Integer.parseInt(s.substring(a + 2, i), 16); return t; }
                    catch (Exception e) { /* fallthrough */ }
                }
                while (i < s.length() && Character.isDigit(c())) i++;
                if (i < s.length() && c() == '.') { i++; while (i < s.length() && Character.isDigit(c())) i++; }
                if (i < s.length() && (c() == 'e' || c() == 'E')) {
                    i++; if (i < s.length() && (c() == '+' || c() == '-')) i++;
                    while (i < s.length() && Character.isDigit(c())) i++;
                }
                Tk t = new Tk(Tk.NUM, s.substring(a, i), ln);
                try { t.num = Double.parseDouble(t.s); } catch (Exception e) { t.num = Double.NaN; }
                return t;
            }
            // 标识符 / 关键字
            if (Character.isLetterOrDigit(ch) || ch == '_' || ch == '$' || ch > 0x7f) {
                int a = i;
                while (i < s.length() && (Character.isLetterOrDigit(c()) || c() == '_' || c() == '$' || c() > 0x7f)) i++;
                String w = s.substring(a, i);
                return new Tk(KEYWORDS.contains(w) ? Tk.KW : Tk.ID, w, ln);
            }
            // 运算符（多字符优先）
            for (String op : OPS3) if (s.startsWith(op, i)) { i += 3; return new Tk(Tk.OP, op, ln); }
            for (String op : OPS2) if (s.startsWith(op, i)) { i += 2; return new Tk(Tk.OP, op, ln); }
            i++;
            return new Tk(Tk.OP, String.valueOf(ch), ln);
        }
        static boolean isHex(char c) {
            return Character.isDigit(c) || (c >= 'a' && c <= 'f') || (c >= 'A' && c <= 'F');
        }
    }

    /* ===================== AST ===================== */
    abstract static class E {}
    static final class ELit extends E { Object v; ELit(Object x) { v = x; } }
    static final class EId extends E { String n; EId() {} EId(String x) { n = x; } }
    static final class EThis extends E {}
    static final class EMember extends E { E obj, key; boolean computed; }
    static final class ECall extends E { E fn; List<E> args; boolean isNew; }
    static final class EUnary extends E { String op; E x; boolean prefix; }
    static final class EBin extends E { String op; E a, b; }
    static final class ECond extends E { E c, t, f; }
    static final class EAssign extends E { String op; E l, r; }
    static final class ESeq extends E { List<E> xs; }
    static final class EObj extends E { List<String> ks; List<E> vs; }
    static final class EArr extends E { List<E> xs; }
    static final class FnExpr extends E { List<String> params; Stmt body; String name; }

    abstract static class Stmt {}
    static final class SBlock extends Stmt { List<Stmt> xs = new ArrayList<Stmt>(); }
    static final class SVar extends Stmt { String n; E init; }
    static final class SExpr extends Stmt { E e; }
    static final class SIf extends Stmt { E c; Stmt t, f; }
    static final class SWhile extends Stmt { E c; Stmt b; boolean doFirst; }
    static final class SFor extends Stmt { Stmt init; E c, step; Stmt b; }
    static final class SForIn extends Stmt { String varName; E obj; Stmt b; }
    static final class SFunc extends Stmt { FnExpr f; }
    static final class SReturn extends Stmt { E e; }
    static final class SFlow extends Stmt { String kind; }   // break / continue
    static final class STry extends Stmt { Stmt body, fin; String catchName; Stmt catchBody; }
    static final class SThrow extends Stmt { E e; }
    static final class SEmpty extends Stmt {}

    static final class SyntaxErr extends RuntimeException {
        SyntaxErr(String m) { super(m); }
    }

    /* ===================== 解析器（递归下降） ===================== */
    static final class Parser {
        final List<Tk> ts; int p = 0; final List<String> err;
        Parser(List<Tk> t, List<String> e) { ts = t; err = e; }
        Tk cur() { return ts.get(Math.min(p, ts.size() - 1)); }
        Tk peek(int k) { return ts.get(Math.min(p + k, ts.size() - 1)); }
        boolean is(String s) { Tk t = cur(); return t.s.equals(s) && (t.type == Tk.OP || t.type == Tk.KW); }
        boolean eat(String s) { if (is(s)) { p++; return true; } return false; }
        String need(String s) {
            if (!is(s)) throw new SyntaxErr("第 " + cur().line + " 行：期望 '" + s + "'，实际 '" + cur().s + "'");
            p++; return s;
        }
        String ident() {
            Tk t = cur();
            if (t.type != Tk.ID && t.type != Tk.KW)
                throw new SyntaxErr("第 " + t.line + " 行：期望标识符，实际 '" + t.s + "'");
            p++; return t.s;
        }
        Stmt program() {
            SBlock b = new SBlock();
            while (cur().type != Tk.EOF) {
                try { b.xs.add(statement()); }
                catch (SyntaxErr e) {
                    err.add(e.getMessage());
                    // 容错：跳到下一个 ; 或 } 或换行后的语句起点
                    int guard = 0;
                    while (cur().type != Tk.EOF && !is(";") && !is("}") && guard++ < 200) p++;
                    if (is(";")) p++;
                }
            }
            return b;
        }
        Stmt statement() {
            if (is("{")) { p++; SBlock b = new SBlock(); while (!is("}") && cur().type != Tk.EOF) b.xs.add(statement()); need("}"); return b; }
            if (is(";")) { p++; return new SEmpty(); }
            if (is("var") || is("let") || is("const")) {
                p++; SVar v = new SVar(); v.n = ident();
                if (eat("=")) v.init = expr();
                // var a=1,b=2 展开成多条
                if (is(",")) {
                    SBlock blk = new SBlock(); blk.xs.add(v);
                    while (eat(",")) {
                        SVar v2 = new SVar(); v2.n = ident(); if (eat("=")) v2.init = expr(); blk.xs.add(v2);
                    }
                    if (is(";")) p++;
                    return blk;
                }
                if (is(";")) p++;
                return v;
            }
            if (is("function")) {
                p++; FnExpr fn = new FnExpr(); fn.name = ident();
                fn.params = params(); fn.body = statement();
                SFunc sf = new SFunc(); sf.f = fn; return sf;
            }
            if (is("return")) { p++; SReturn r = new SReturn(); if (!is(";") && !is("}") && cur().type != Tk.EOF) r.e = expr(); if (is(";")) p++; return r; }
            if (is("break") || is("continue")) { SFlow f = new SFlow(); f.kind = cur().s; p++; if (is(";")) p++; return f; }
            if (is("throw")) { p++; SThrow t = new SThrow(); t.e = expr(); if (is(";")) p++; return t; }
            if (is("if")) {
                p++; need("("); SIf s = new SIf(); s.c = expr(); need(")"); s.t = statement();
                if (is("else")) { p++; s.f = statement(); }
                return s;
            }
            if (is("while")) {
                p++; need("("); SWhile s = new SWhile(); s.c = expr(); need(")"); s.b = statement(); return s;
            }
            if (is("do")) {
                p++; SWhile s = new SWhile(); s.doFirst = true; s.b = statement();
                need("while"); need("("); s.c = expr(); need(")"); if (is(";")) p++; return s;
            }
            if (is("for")) {
                p++; need("(");
                if ((cur().type == Tk.KW && (is("var") || is("let") || is("const")))) {
                    p++; String vn = ident();
                    if (eat("in")) {
                        SForIn fi = new SForIn(); fi.varName = vn; fi.obj = expr(); need(")"); fi.b = statement(); return fi;
                    }
                    SFor f = new SFor();
                    SVar v = new SVar(); v.n = vn; if (eat("=")) v.init = expr(); f.init = v;
                    need(";"); if (!is(";")) f.c = expr(); need(";");
                    if (!is(")")) f.step = expr(); need(")"); f.b = statement(); return f;
                }
                SFor f = new SFor();
                if (!is(";")) { SExpr se = new SExpr(); se.e = expr(); f.init = se; }
                need(";");
                if (!is(";")) f.c = expr();
                need(";");
                if (!is(")")) f.step = expr();
                need(")");
                f.b = statement();
                return f;
            }
            if (is("try")) {
                p++; STry t = new STry(); t.body = statement();
                if (is("catch")) {
                    p++; if (eat("(")) { t.catchName = ident(); need(")"); }
                    t.catchBody = statement();
                }
                if (is("finally")) { p++; t.fin = statement(); }
                return t;
            }
            SExpr s = new SExpr(); s.e = expr(); if (is(";")) p++; return s;
        }

        List<String> params() {
            List<String> out = new ArrayList<String>(); need("(");
            while (!is(")") && cur().type != Tk.EOF) { out.add(ident()); if (!eat(",")) break; }
            need(")"); return out;
        }

        E expr() {
            E a = assign();
            if (is(",")) {
                ESeq q = new ESeq(); q.xs = new ArrayList<E>(); q.xs.add(a);
                while (eat(",")) q.xs.add(assign());
                return q;
            }
            return a;
        }
        E assign() {
            E l = cond();
            String[] as = { "=", "+=", "-=", "*=", "/=", "%=", "&&=", "||=", "<<=", ">>=" };
            for (String op : as) if (is(op)) {
                p++; EAssign e = new EAssign(); e.op = op; e.l = l; e.r = assign(); return e;
            }
            return l;
        }
        E cond() {
            E c = bin(0);
            if (eat("?")) { ECond e = new ECond(); e.c = c; e.t = assign(); need(":"); e.f = assign(); return e; }
            return c;
        }
        static int prec(String op) {
            if (op.equals("||") || op.equals("??")) return 1;
            if (op.equals("&&")) return 2;
            if (op.equals("|")) return 3;
            if (op.equals("^")) return 4;
            if (op.equals("&")) return 5;
            if (op.equals("==") || op.equals("!=") || op.equals("===") || op.equals("!==")) return 6;
            if (op.equals("<") || op.equals(">") || op.equals("<=") || op.equals(">=")
                || op.equals("instanceof") || op.equals("in")) return 7;
            if (op.equals("<<") || op.equals(">>") || op.equals(">>>")) return 8;
            if (op.equals("+") || op.equals("-")) return 9;
            if (op.equals("*") || op.equals("/") || op.equals("%")) return 10;
            return -1;
        }
        E bin(int min) {
            E left = unary();
            while (true) {
                Tk t = cur();
                int q = prec(t.s);
                if (q < min || q < 0) break;
                p++;
                E right = bin(q + 1);
                EBin b = new EBin(); b.op = t.s; b.a = left; b.b = right; left = b;
            }
            return left;
        }
        E unary() {
            Tk t = cur();
            if (t.type == Tk.OP && (is("!") || is("-") || is("+") || is("~"))) {
                p++; EUnary u = new EUnary(); u.op = t.s; u.x = unary(); u.prefix = true; return u;
            }
            if (t.type == Tk.KW && (is("typeof") || is("void") || is("delete"))) {
                p++; EUnary u = new EUnary(); u.op = t.s; u.x = unary(); u.prefix = true; return u;
            }
            if (is("++") || is("--")) {
                p++; EUnary u = new EUnary(); u.op = t.s; u.x = unary(); u.prefix = true; return u;
            }
            E e = postfix();
            if (is("++") || is("--")) {
                String op = cur().s; p++; EUnary u = new EUnary(); u.op = op; u.x = e; u.prefix = false; return u;
            }
            return e;
        }
        E postfix() {
            E e = primary();
            while (true) {
                if (eat(".")) {
                    EMember m = new EMember(); m.obj = e; m.computed = false;
                    ELit k = new ELit(ident()); m.key = k; e = m;
                } else if (eat("[")) {
                    EMember m = new EMember(); m.obj = e; m.computed = true; m.key = expr(); need("]"); e = m;
                } else if (is("(")) {
                    ECall c = new ECall(); c.fn = e; c.args = argList(); c.isNew = false; e = c;
                } else break;
            }
            return e;
        }
        List<E> argList() {
            List<E> out = new ArrayList<E>(); need("(");
            while (!is(")") && cur().type != Tk.EOF) { out.add(assign()); if (!eat(",")) break; }
            need(")"); return out;
        }
        E primary() {
            Tk t = cur();
            if (t.type == Tk.NUM) { p++; return new ELit(Double.valueOf(t.num)); }
            if (t.type == Tk.STR) { p++; return new ELit(t.s); }
            if (is("true")) { p++; return new ELit(Boolean.TRUE); }
            if (is("false")) { p++; return new ELit(Boolean.FALSE); }
            if (is("null")) { p++; return new ELit(NULL); }
            if (is("undefined")) { p++; return new ELit(UNDEF); }
            if (is("this")) { p++; return new EThis(); }
            if (is("function")) {
                p++; FnExpr f = new FnExpr();
                if (cur().type == Tk.ID) f.name = ident();
                f.params = params(); f.body = statement(); return f;
            }
            if (is("new")) {
                p++; E ctor = primary();
                ECall c = new ECall(); c.fn = ctor; c.isNew = true;
                c.args = is("(") ? argList() : new ArrayList<E>(); return c;
            }
            if (is("(")) { p++; E e = expr(); need(")"); return e; }
            if (is("[")) {
                p++; EArr a = new EArr(); a.xs = new ArrayList<E>();
                while (!is("]") && cur().type != Tk.EOF) { a.xs.add(assign()); if (!eat(",")) break; }
                need("]"); return a;
            }
            if (is("{")) {
                p++; EObj o = new EObj(); o.ks = new ArrayList<String>(); o.vs = new ArrayList<E>();
                while (!is("}") && cur().type != Tk.EOF) {
                    Tk k = cur(); p++;
                    String key;
                    if (k.type == Tk.STR || k.type == Tk.NUM || k.type == Tk.ID || k.type == Tk.KW) key = k.s;
                    else { err.add("第 " + k.line + " 行：对象键不支持 '" + k.s + "'"); key = "?"; }
                    need(":"); o.ks.add(key); o.vs.add(assign());
                    if (!eat(",")) break;
                }
                need("}"); return o;
            }
            if (t.type == Tk.ID) { p++; EId e = new EId(); e.n = t.s; return e; }
            throw new SyntaxErr("第 " + t.line + " 行：无法解析的记号 '" + t.s + "'");
        }
    }

    /* ===================== 运行时 ===================== */
    static final class Scope {
        final Map<String, Object> vars = new LinkedHashMap<String, Object>();
        final Scope parent;
        Scope(Scope p) { parent = p; }
        Object get(String k) {
            Scope s = this; int g = 0;
            while (s != null && g++ < 64) { if (s.vars.containsKey(k)) return s.vars.get(k); s = s.parent; }
            return UNDEF;
        }
        void set(String k, Object v) {
            Scope s = this; int g = 0;
            while (s != null && g++ < 64) {
                if (s.vars.containsKey(k)) { s.vars.put(k, v); return; }
                s = s.parent;
            }
            vars.put(k, v);
        }
        void declare(String k, Object v) { vars.put(k, v); }
    }
    static final class Flow {
        static final int NORMAL = 0, RETURN = 1, BREAK = 2, CONTINUE = 3, THROW = 4;
        int kind = NORMAL; Object value = UNDEF;
        static Flow normal() { return new Flow(); }
    }
    static final class JsThrow extends RuntimeException {
        Object val;
        JsThrow(Object v) { super(toStr(v)); val = v; }
    }

    public static final class Result {
        public final List<String> logs = new ArrayList<String>();
        public final List<String> errors = new ArrayList<String>();
        public int statements, domWrites, listeners;
        public long nanos;
    }

    public static final class Env {
        final WwkBrowserKernel.Node root;
        final String baseUrl;
        final int width;
        final Scope global = new Scope(null);
        final Result result = new Result();
        final JObj document = new JObj("Document");
        final JObj window = new JObj("Window");
        final JObj console = new JObj("Console");
        final List<Native> domReady = new ArrayList<Native>();
        final List<Native> onLoad = new ArrayList<Native>();
        int steps = 0;
        boolean timeoutEnabled = false;

        public Env(WwkBrowserKernel.Node domRoot, String url, int w) {
            root = domRoot; baseUrl = url == null ? "" : url; width = w;
            installGlobals();
        }
        public Result run(String script) {
            long t0 = System.nanoTime();
            try {
                Lexer lx = new Lexer(script == null ? "" : script, result.errors);
                Parser ps = new Parser(lx.all(), result.errors);
                Stmt prog = ps.program();
                exec(prog, global, rootRef());
                fire(domReady);
                fire(onLoad);
            } catch (Throwable e) {
                result.errors.add("脚本终止：" + e.getClass().getSimpleName() + " " + safe(e.getMessage()));
            }
            result.nanos = System.nanoTime() - t0;
            return result;
        }
        void fire(List<Native> l) {
            for (int i = 0; i < l.size() && i < 64; i++) {
                try { l.get(i).call(new ArrayList<Object>()); }
                catch (Throwable e) { result.errors.add("事件回调：" + safe(e.getMessage())); }
            }
        }
        static String safe(String s) { return s == null ? "" : (s.length() > 200 ? s.substring(0, 200) : s); }

        /* ---------- 全局与内置 ---------- */
        void installGlobals() {
            global.declare("undefined", UNDEF);
            global.declare("window", window);
            global.declare("self", window);
            global.declare("document", document);
            global.declare("console", console);
            global.declare("location", locationObj());
            global.declare("navigator", navObj());
            global.declare("screen", screenObj());
            global.declare("Math", mathObj());
            global.declare("JSON", jsonObj());
            global.declare("Array", ctorArray());
            global.declare("Object", ctorObject());
            global.declare("String", nativeFn("String", new Native() { public Object call(List<Object> a) {
                return a.isEmpty() ? "" : toStr(a.get(0)); }}));
            global.declare("Number", nativeFn("Number", new Native() { public Object call(List<Object> a) {
                return a.isEmpty() ? Double.valueOf(0) : Double.valueOf(toNum(a.get(0))); }}));
            global.declare("Boolean", nativeFn("Boolean", new Native() { public Object call(List<Object> a) {
                return a.isEmpty() ? Boolean.FALSE : Boolean.valueOf(toBool(a.get(0))); }}));
            global.declare("parseInt", nativeFn("parseInt", new Native() { public Object call(List<Object> a) {
                if (a.isEmpty()) return Double.valueOf(Double.NaN);
                String s = toStr(a.get(0)).trim(); int radix = a.size() > 1 ? (int) toNum(a.get(1)) : 10;
                int i = 0, sign = 1;
                if (i < s.length() && (s.charAt(i) == '-' || s.charAt(i) == '+')) { sign = s.charAt(i) == '-' ? -1 : 1; i++; }
                int j = i; while (j < s.length() && Character.isDigit(s.charAt(j))) j++;
                try { return Double.valueOf(sign * Long.parseLong(s.substring(i, j), radix == 0 ? 10 : radix)); }
                catch (Exception e) { return Double.valueOf(Double.NaN); }
            }}));
            global.declare("parseFloat", nativeFn("parseFloat", new Native() { public Object call(List<Object> a) {
                if (a.isEmpty()) return Double.valueOf(Double.NaN);
                try { return Double.valueOf(Double.parseDouble(toStr(a.get(0)).trim())); }
                catch (Exception e) { return Double.valueOf(Double.NaN); }
            }}));
            global.declare("isNaN", nativeFn("isNaN", new Native() { public Object call(List<Object> a) {
                return Boolean.valueOf(a.isEmpty() || Double.isNaN(toNum(a.get(0)))); }}));
            global.declare("encodeURIComponent", nativeFn("encodeURIComponent", new Native() {
                public Object call(List<Object> a) {
                    try { return java.net.URLEncoder.encode(a.isEmpty() ? "" : toStr(a.get(0)), "UTF-8"); }
                    catch (Exception e) { return a.isEmpty() ? "" : toStr(a.get(0)); }
                }}));
            global.declare("decodeURIComponent", nativeFn("decodeURIComponent", new Native() {
                public Object call(List<Object> a) {
                    try { return java.net.URLDecoder.decode(a.isEmpty() ? "" : toStr(a.get(0)), "UTF-8"); }
                    catch (Exception e) { return a.isEmpty() ? "" : toStr(a.get(0)); }
                }}));
            global.declare("setTimeout", nativeFn("setTimeout", new Native() { public Object call(List<Object> a) {
                if (timeoutEnabled && !a.isEmpty() && a.get(0) instanceof JNative && a.size() < 3)
                    try { ((JNative) a.get(0)).fn.call(new ArrayList<Object>()); } catch (Throwable e) {}
                return Double.valueOf(0);
            }}));
            global.declare("setInterval", nativeFn("setInterval", new Native() { public Object call(List<Object> a) {
                return Double.valueOf(0); }}));
            global.declare("Date", nativeFn("Date", new Native() { public Object call(List<Object> a) {
                JObj d = new JObj("Date");
                d.put("getTime", nativeFn("getTime", new Native() { public Object call(List<Object> x) {
                    return Double.valueOf(System.currentTimeMillis()); }}));
                d.put("toISOString", nativeFn("toISOString", new Native() { public Object call(List<Object> x) {
                    return new java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
                        .format(new java.util.Date()); }}));
                return d;
            }}));

            console.put("log", nativeFn("log", new Native() { public Object call(List<Object> a) {
                result.logs.add(join(a)); return UNDEF; }}));
            console.put("warn", nativeFn("warn", new Native() { public Object call(List<Object> a) {
                result.logs.add("[warn] " + join(a)); return UNDEF; }}));
            console.put("error", nativeFn("error", new Native() { public Object call(List<Object> a) {
                result.logs.add("[error] " + join(a)); return UNDEF; }}));
            console.put("info", nativeFn("info", new Native() { public Object call(List<Object> a) {
                result.logs.add(join(a)); return UNDEF; }}));

            installDocument();
            window.put("document", document);
            window.put("location", global.vars.get("location"));
            window.put("innerWidth", Double.valueOf(width * 7));
            window.put("innerHeight", Double.valueOf(900));
            window.put("devicePixelRatio", Double.valueOf(1));
            window.put("addEventListener", nativeFn("addEventListener", new Native() {
                public Object call(List<Object> a) { register(a); return UNDEF; }}));
            window.put("getComputedStyle", nativeFn("getComputedStyle", new Native() {
                public Object call(List<Object> a) { return new JObj("CSSStyleDeclaration"); }}));
        }

        void register(List<Object> a) {
            if (a.size() < 2) return;
            String ev = toStr(a.get(0));
            Object cb = a.get(1);
            if (!(cb instanceof JNative)) return;
            result.listeners++;
            if (ev.equals("DOMContentLoaded")) domReady.add(((JNative) cb).fn);
            else if (ev.equals("load")) onLoad.add(((JNative) cb).fn);
        }

        JObj locationObj() {
            JObj o = new JObj("Location");
            String host = hostOf(baseUrl);
            o.put("href", baseUrl);
            o.put("host", host);
            o.put("hostname", host);
            o.put("protocol", baseUrl.startsWith("https") ? "https:" : "http:");
            o.put("pathname", "/");
            o.put("search", "");
            o.put("hash", "");
            o.put("reload", nativeFn("reload", new Native() { public Object call(List<Object> a) { return UNDEF; }}));
            return o;
        }
        JObj navObj() {
            JObj o = new JObj("Navigator");
            o.put("userAgent", "WWK/0.11 (自研内核; TXT 帧)");
            o.put("language", "zh-CN");
            o.put("platform", "Android");
            o.put("cookieEnabled", Boolean.TRUE);
            return o;
        }
        JObj screenObj() {
            JObj o = new JObj("Screen");
            o.put("width", Double.valueOf(width * 7));
            o.put("height", Double.valueOf(900));
            return o;
        }
        JObj mathObj() {
            JObj m = new JObj("Math");
            m.put("PI", Double.valueOf(Math.PI));
            m.put("E", Double.valueOf(Math.E));
            final String[] fns = { "abs", "floor", "ceil", "round", "sqrt", "sin", "cos", "tan",
                "log", "exp", "pow", "min", "max", "random" };
            for (int i = 0; i < fns.length; i++) {
                final String f = fns[i];
                m.put(f, nativeFn(f, new Native() { public Object call(List<Object> a) {
                    double x = a.isEmpty() ? 0 : toNum(a.get(0));
                    double y = a.size() > 1 ? toNum(a.get(1)) : 0;
                    if (f.equals("abs")) return Double.valueOf(Math.abs(x));
                    if (f.equals("floor")) return Double.valueOf(Math.floor(x));
                    if (f.equals("ceil")) return Double.valueOf(Math.ceil(x));
                    if (f.equals("round")) return Double.valueOf(Math.round(x));
                    if (f.equals("sqrt")) return Double.valueOf(Math.sqrt(x));
                    if (f.equals("sin")) return Double.valueOf(Math.sin(x));
                    if (f.equals("cos")) return Double.valueOf(Math.cos(x));
                    if (f.equals("tan")) return Double.valueOf(Math.tan(x));
                    if (f.equals("log")) return Double.valueOf(Math.log(x));
                    if (f.equals("exp")) return Double.valueOf(Math.exp(x));
                    if (f.equals("pow")) return Double.valueOf(Math.pow(x, y));
                    if (f.equals("random")) return Double.valueOf(Math.random());
                    if (f.equals("min")) { double r = x; for (Object o : a) r = Math.min(r, toNum(o)); return Double.valueOf(r); }
                    if (f.equals("max")) { double r = x; for (Object o : a) r = Math.max(r, toNum(o)); return Double.valueOf(r); }
                    return Double.valueOf(0);
                }}));
            }
            return m;
        }
        JObj jsonObj() {
            JObj j = new JObj("JSON");
            j.put("stringify", nativeFn("stringify", new Native() { public Object call(List<Object> a) {
                return a.isEmpty() ? UNDEF : jsonStr(a.get(0)); }}));
            j.put("parse", nativeFn("parse", new Native() { public Object call(List<Object> a) {
                try { return new JsonParser(a.isEmpty() ? "" : toStr(a.get(0))).value(); }
                catch (Exception e) { result.errors.add("JSON.parse: " + safe(e.getMessage())); return UNDEF; }
            }}));
            return j;
        }
        JObj ctorArray() {
            JObj c = nativeFn("Array", new Native() { public Object call(List<Object> a) {
                JArr r = new JArr(); for (Object o : a) r.items.add(o); return r; }});
            c.put("isArray", nativeFn("isArray", new Native() { public Object call(List<Object> a) {
                return Boolean.valueOf(!a.isEmpty() && a.get(0) instanceof JArr); }}));
            return c;
        }
        JObj ctorObject() {
            return nativeFn("Object", new Native() { public Object call(List<Object> a) {
                return a.isEmpty() ? new JObj() : a.get(0); }});
        }

        /* ---------- Document ---------- */
        WwkBrowserKernel.Node bodyNode() {
            WwkBrowserKernel.Node n = findTag(root, "body");
            if (n != null) return n;
            WwkBrowserKernel.Node b = new WwkBrowserKernel.Node("body");
            b.parent = root; root.kids.add(b);
            return b;
        }
        WwkBrowserKernel.Node headNode() {
            WwkBrowserKernel.Node n = findTag(root, "head");
            if (n != null) return n;
            WwkBrowserKernel.Node h = new WwkBrowserKernel.Node("head");
            h.parent = root; root.kids.add(0, h);
            return h;
        }
        static WwkBrowserKernel.Node findTag(WwkBrowserKernel.Node n, String tag) {
            if (n.tag.equals(tag)) return n;
            for (WwkBrowserKernel.Node k : n.kids) {
                WwkBrowserKernel.Node r = findTag(k, tag);
                if (r != null) return r;
            }
            return null;
        }
        static List<WwkBrowserKernel.Node> allNodes(WwkBrowserKernel.Node n, List<WwkBrowserKernel.Node> out) {
            out.add(n);
            for (WwkBrowserKernel.Node k : n.kids) allNodes(k, out);
            return out;
        }

        void installDocument() {
            document.put("body", ref(bodyNode()));
            document.put("head", ref(headNode()));
            document.put("documentElement", ref(root));
            document.put("nodeType", Double.valueOf(9));
            document.put("getElementById", nativeFn("getElementById", new Native() {
                public Object call(List<Object> a) {
                    if (a.isEmpty()) return NULL;
                    String id = toStr(a.get(0));
                    List<WwkBrowserKernel.Node> all = allNodes(root, new ArrayList<WwkBrowserKernel.Node>());
                    for (WwkBrowserKernel.Node n : all) if (n.id().equals(id)) return ref(n);
                    return NULL;
                }}));
            document.put("getElementsByTagName", nativeFn("getElementsByTagName", new Native() {
                public Object call(List<Object> a) {
                    String tag = a.isEmpty() ? "" : toStr(a.get(0)).toLowerCase(Locale.US);
                    JArr r = new JArr();
                    for (WwkBrowserKernel.Node n : allNodes(root, new ArrayList<WwkBrowserKernel.Node>()))
                        if (n.tag.equals(tag)) r.items.add(ref(n));
                    return r;
                }}));
            document.put("querySelector", nativeFn("querySelector", new Native() {
                public Object call(List<Object> a) {
                    if (a.isEmpty()) return NULL;
                    List<WwkBrowserKernel.Node> r = select(root, toStr(a.get(0)), 1);
                    return r.isEmpty() ? NULL : ref(r.get(0));
                }}));
            document.put("querySelectorAll", nativeFn("querySelectorAll", new Native() {
                public Object call(List<Object> a) {
                    JArr r = new JArr();
                    if (a.isEmpty()) return r;
                    for (WwkBrowserKernel.Node n : select(root, toStr(a.get(0)), -1)) r.items.add(ref(n));
                    return r;
                }}));
            document.put("createElement", nativeFn("createElement", new Native() {
                public Object call(List<Object> a) {
                    String tag = a.isEmpty() ? "div" : toStr(a.get(0)).toLowerCase(Locale.US);
                    WwkBrowserKernel.Node n = new WwkBrowserKernel.Node(tag);
                    result.domWrites++; return ref(n);
                }}));
            document.put("createTextNode", nativeFn("createTextNode", new Native() {
                public Object call(List<Object> a) {
                    WwkBrowserKernel.Node n = new WwkBrowserKernel.Node("#text");
                    n.text = a.isEmpty() ? "" : toStr(a.get(0));
                    result.domWrites++; return ref(n);
                }}));
            document.put("write", nativeFn("write", new Native() {
                public Object call(List<Object> a) {
                    StringBuilder b = new StringBuilder(); for (Object o : a) b.append(toStr(o));
                    List<WwkBrowserKernel.Tok> ts = WwkBrowserKernel.tokenize(b.toString());
                    WwkBrowserKernel.Node frag = WwkBrowserKernel.buildDom(ts);
                    WwkBrowserKernel.Node target = bodyNode();
                    for (WwkBrowserKernel.Node k : new ArrayList<WwkBrowserKernel.Node>(frag.kids)) {
                        k.parent = target; target.kids.add(k);
                    }
                    result.domWrites++; return UNDEF;
                }}));
            document.put("addEventListener", nativeFn("addEventListener", new Native() {
                public Object call(List<Object> a) { register(a); return UNDEF; }}));
            document.put("title", "");
            putAccessor(document, "title", new Accessor() {
                public Object get() {
                    WwkBrowserKernel.Node t = findTag(root, "title");
                    return t == null ? "" : WwkBrowserKernel.inlineText(t);
                }
                public void set(Object v) {
                    WwkBrowserKernel.Node t = findTag(root, "title");
                    if (t == null) { t = new WwkBrowserKernel.Node("title"); t.parent = headNode(); headNode().kids.add(t); }
                    t.kids.clear();
                    WwkBrowserKernel.Node tx = new WwkBrowserKernel.Node("#text"); tx.text = toStr(v);
                    tx.parent = t; t.kids.add(tx);
                    result.domWrites++;
                }
            });
        }

        /* 简化选择器：tag / .cls / #id / [attr] / 后代 / 逗号 */
        static List<WwkBrowserKernel.Node> select(WwkBrowserKernel.Node root, String sel, int limit) {
            List<WwkBrowserKernel.Node> out = new ArrayList<WwkBrowserKernel.Node>();
            String[] groups = sel.trim().split(",");
            for (int g = 0; g < groups.length; g++) {
                String[] chain = groups[g].trim().split("\\s+");
                List<WwkBrowserKernel.Node> all = allNodes(root, new ArrayList<WwkBrowserKernel.Node>());
                for (WwkBrowserKernel.Node n : all) {
                    if (n.tag.equals("#text") || n.tag.equals("#document")) continue;
                    if (!matchChain(n, chain)) continue;
                    if (!out.contains(n)) {
                        out.add(n);
                        if (limit > 0 && out.size() >= limit) return out;
                    }
                }
            }
            return out;
        }
        static boolean matchChain(WwkBrowserKernel.Node n, String[] chain) {
            int i = chain.length - 1;
            if (!simple(n, chain[i])) return false;
            i--;
            WwkBrowserKernel.Node cur = n.parent;
            while (i >= 0 && cur != null) {
                if (simple(cur, chain[i])) i--;
                cur = cur.parent;
            }
            return i < 0;
        }
        static boolean simple(WwkBrowserKernel.Node n, String s) {
            if (s.length() == 0 || s.equals("*")) return true;
            String rest = s;
            while (rest.length() > 0) {
                if (rest.startsWith("#")) {
                    int e = firstBreak(rest); String id = rest.substring(1, e);
                    if (!n.id().equals(id)) return false; rest = rest.substring(e);
                } else if (rest.startsWith(".")) {
                    int e = firstBreak(rest); String c = rest.substring(1, e);
                    if (!n.hasClass(c)) return false; rest = rest.substring(e);
                } else if (rest.startsWith("[")) {
                    int e = rest.indexOf(']'); if (e < 0) return false;
                    String a = rest.substring(1, e); String k = a, v = null;
                    int q = a.indexOf('=');
                    if (q > 0) { k = a.substring(0, q); v = a.substring(q + 1).replace("\"", "").replace("'", ""); }
                    if (v == null) { if (!n.attrs.containsKey(k)) return false; }
                    else if (!n.attr(k).equals(v)) return false;
                    rest = rest.substring(e + 1);
                } else {
                    int e = firstBreak(rest); String tag = rest.substring(0, e);
                    if (!tag.equals("*") && !n.tag.equals(tag.toLowerCase(Locale.US))) return false;
                    rest = rest.substring(e);
                }
            }
            return true;
        }
        static int firstBreak(String s) {
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (i > 0 && (c == '#' || c == '.' || c == '[')) return i;
            }
            return s.length();
        }

        /* ---------- DOM 代理 ---------- */
        interface Accessor { Object get(); void set(Object v); }
        void putAccessor(final JObj o, final String key, final Accessor a) {
            // 简化：用 getter/setter 标记存在 props 中，取值时由 memberGet 特殊处理
            o.put("__get_" + key, nativeFn("get:" + key, new Native() { public Object call(List<Object> x) { return a.get(); }}));
            o.put("__set_" + key, nativeFn("set:" + key, new Native() {
                public Object call(List<Object> x) { a.set(x.isEmpty() ? UNDEF : x.get(0)); return UNDEF; }}));
        }

        final Map<WwkBrowserKernel.Node, DomRef> refCache = new java.util.HashMap<WwkBrowserKernel.Node, DomRef>();
        DomRef ref(WwkBrowserKernel.Node n) {
            final DomRef r;
            DomRef hit = refCache.get(n);
            if (hit != null) return hit;
            r = new DomRef(n);
            refCache.put(n, r);
            r.put("nodeName", n.tag.equals("#text") ? "#text" : n.tag.toUpperCase(Locale.US));
            r.put("tagName", n.tag.equals("#text") ? "#text" : n.tag.toUpperCase(Locale.US));
            r.put("nodeType", Double.valueOf(n.tag.equals("#text") ? 3 : 1));
            putAccessor(r, "id", new Accessor() {
                public Object get() { return n.id(); }
                public void set(Object v) { n.attrs.put("id", toStr(v)); result.domWrites++; }
            });
            putAccessor(r, "className", new Accessor() {
                public Object get() { return n.attr("class"); }
                public void set(Object v) { n.attrs.put("class", toStr(v)); n.classSet = null; result.domWrites++; }
            });
            putAccessor(r, "textContent", new Accessor() {
                public Object get() { return WwkBrowserKernel.inlineText(n); }
                public void set(Object v) {
                    n.kids.clear();
                    WwkBrowserKernel.Node t = new WwkBrowserKernel.Node("#text");
                    t.text = toStr(v); t.parent = n; n.kids.add(t);
                    n.inline = null; result.domWrites++;
                }
            });
            putAccessor(r, "innerHTML", new Accessor() {
                public Object get() { return WwkBrowserKernel.inlineText(n); }
                public void set(Object v) {
                    List<WwkBrowserKernel.Tok> ts = WwkBrowserKernel.tokenize(toStr(v));
                    WwkBrowserKernel.Node frag = WwkBrowserKernel.buildDom(ts);
                    n.kids.clear();
                    for (WwkBrowserKernel.Node k : frag.kids) { k.parent = n; n.kids.add(k); }
                    n.inline = null; result.domWrites++;
                }
            });
            putAccessor(r, "value", new Accessor() {
                public Object get() { return n.attr("value"); }
                public void set(Object v) { n.attrs.put("value", toStr(v)); result.domWrites++; }
            });
            putAccessor(r, "href", new Accessor() {
                public Object get() { return n.attr("href"); }
                public void set(Object v) { n.attrs.put("href", toStr(v)); result.domWrites++; }
            });
            putAccessor(r, "src", new Accessor() {
                public Object get() { return n.attr("src"); }
                public void set(Object v) { n.attrs.put("src", toStr(v)); result.domWrites++; }
            });
            r.put("style", styleObj(n));
            r.put("classList", classListObj(n));
            r.put("getAttribute", nativeFn("getAttribute", new Native() { public Object call(List<Object> a) {
                return a.isEmpty() ? NULL : (n.attrs.containsKey(toStr(a.get(0))) ? n.attr(toStr(a.get(0))) : NULL); }}));
            r.put("setAttribute", nativeFn("setAttribute", new Native() { public Object call(List<Object> a) {
                if (a.size() >= 2) { n.attrs.put(toStr(a.get(0)), toStr(a.get(1))); result.domWrites++; }
                return UNDEF; }}));
            r.put("hasAttribute", nativeFn("hasAttribute", new Native() { public Object call(List<Object> a) {
                return Boolean.valueOf(!a.isEmpty() && n.attrs.containsKey(toStr(a.get(0)))); }}));
            r.put("removeAttribute", nativeFn("removeAttribute", new Native() { public Object call(List<Object> a) {
                if (!a.isEmpty()) { n.attrs.remove(toStr(a.get(0))); result.domWrites++; } return UNDEF; }}));
            r.put("appendChild", nativeFn("appendChild", new Native() { public Object call(List<Object> a) {
                if (a.isEmpty() || !(a.get(0) instanceof DomRef)) return a.isEmpty() ? UNDEF : a.get(0);
                WwkBrowserKernel.Node k = ((DomRef) a.get(0)).node;
                k.parent = n; n.kids.add(k); n.inline = null; result.domWrites++; return a.get(0);
            }}));
            r.put("removeChild", nativeFn("removeChild", new Native() { public Object call(List<Object> a) {
                if (a.isEmpty() || !(a.get(0) instanceof DomRef)) return UNDEF;
                WwkBrowserKernel.Node k = ((DomRef) a.get(0)).node;
                n.kids.remove(k); n.inline = null; result.domWrites++; return a.get(0);
            }}));
            r.put("insertBefore", nativeFn("insertBefore", new Native() { public Object call(List<Object> a) {
                if (a.size() < 2 || !(a.get(0) instanceof DomRef)) return UNDEF;
                WwkBrowserKernel.Node k = ((DomRef) a.get(0)).node;
                int at = n.kids.size();
                if (a.get(1) instanceof DomRef) {
                    int z = n.kids.indexOf(((DomRef) a.get(1)).node);
                    if (z >= 0) at = z;
                }
                k.parent = n; n.kids.add(Math.min(at, n.kids.size()), k);
                n.inline = null; result.domWrites++; return a.get(0);
            }}));
            r.put("querySelector", nativeFn("querySelector", new Native() { public Object call(List<Object> a) {
                if (a.isEmpty()) return NULL;
                List<WwkBrowserKernel.Node> q = select(n, toStr(a.get(0)), 1);
                return q.isEmpty() ? NULL : ref(q.get(0));
            }}));
            r.put("querySelectorAll", nativeFn("querySelectorAll", new Native() { public Object call(List<Object> a) {
                JArr q = new JArr(); if (a.isEmpty()) return q;
                for (WwkBrowserKernel.Node k : select(n, toStr(a.get(0)), -1)) q.items.add(ref(k));
                return q;
            }}));
            r.put("getElementsByTagName", nativeFn("getElementsByTagName", new Native() {
                public Object call(List<Object> a) {
                    String tag = a.isEmpty() ? "" : toStr(a.get(0)).toLowerCase(Locale.US);
                    JArr q = new JArr();
                    for (WwkBrowserKernel.Node k : allNodes(n, new ArrayList<WwkBrowserKernel.Node>()))
                        if (k.tag.equals(tag)) q.items.add(ref(k));
                    return q;
                }}));
            r.put("addEventListener", nativeFn("addEventListener", new Native() {
                public Object call(List<Object> a) {
                    if (a.size() < 2 || !(a.get(1) instanceof JNative)) return UNDEF;
                    String ev = toStr(a.get(0));
                    result.listeners++;
                    if (ev.equals("click")) r.put("__onclick", a.get(1));
                    else if (ev.equals("DOMContentLoaded")) domReady.add(((JNative) a.get(1)).fn);
                    else if (ev.equals("load")) onLoad.add(((JNative) a.get(1)).fn);
                    return UNDEF;
                }}));
            r.put("click", nativeFn("click", new Native() { public Object call(List<Object> a) {
                Object cb = r.get("__onclick");
                if (cb instanceof JNative) try { ((JNative) cb).fn.call(new ArrayList<Object>()); }
                catch (Throwable e) { result.errors.add("click: " + safe(e.getMessage())); }
                return UNDEF; }}));
            r.put("getAttributeNode", nativeFn("getAttributeNode", new Native() {
                public Object call(List<Object> a) { return NULL; }}));
            // 动态集合：children / childNodes / parentNode / firstChild 走 memberGet 特殊分支
            return r;
        }
        DomRef rootRef() { return ref(root); }

        JObj styleObj(final WwkBrowserKernel.Node n) {
            final StyleObj o = new StyleObj(n, this);
            o.put("setProperty", nativeFn("setProperty", new Native() { public Object call(List<Object> a) {
                if (a.size() >= 2) { setStyle(n, toStr(a.get(0)), toStr(a.get(1))); }
                return UNDEF; }}));
            o.put("getPropertyValue", nativeFn("getPropertyValue", new Native() {
                public Object call(List<Object> a) {
                    return a.isEmpty() ? "" : styleOf(n, toStr(a.get(0)));
                }}));
            o.put("display", styleOf(n, "display"));
            o.put("color", styleOf(n, "color"));
            return o;
        }
        static String styleOf(WwkBrowserKernel.Node n, String k) {
            String s = n.attr("style");
            String[] ds = s.split(";");
            for (String d : ds) { int c = d.indexOf(':'); if (c > 0 && d.substring(0, c).trim().equals(k)) return d.substring(c + 1).trim(); }
            return "";
        }
        void setStyle(WwkBrowserKernel.Node n, String k, String v) {
            Map<String, String> m = new LinkedHashMap<String, String>();
            String[] ds = n.attr("style").split(";");
            for (String d : ds) { int c = d.indexOf(':'); if (c > 0) m.put(d.substring(0, c).trim(), d.substring(c + 1).trim()); }
            m.put(jsKeyToCss(k), v);
            StringBuilder b = new StringBuilder();
            for (Map.Entry<String, String> e : m.entrySet()) b.append(e.getKey()).append(':').append(e.getValue()).append(';');
            n.attrs.put("style", b.toString());
            n.classSet = null; n.styleCache = null; n.styleStamp = -1;
            result.domWrites++;
        }
        static String jsKeyToCss(String k) {
            StringBuilder b = new StringBuilder();
            for (int i = 0; i < k.length(); i++) {
                char c = k.charAt(i);
                if (Character.isUpperCase(c)) b.append('-').append(Character.toLowerCase(c));
                else b.append(c);
            }
            return b.toString();
        }
        JObj classListObj(final WwkBrowserKernel.Node n) {
            JObj o = new JObj("DOMTokenList");
            o.put("add", nativeFn("add", new Native() { public Object call(List<Object> a) {
                java.util.LinkedHashSet<String> s = new java.util.LinkedHashSet<String>();
                for (String x : n.attr("class").trim().split("\\s+")) if (x.length() > 0) s.add(x);
                for (Object x : a) s.add(toStr(x));
                n.attrs.put("class", joinStr(s, " ")); n.classSet = null; result.domWrites++; return UNDEF; }}));
            o.put("remove", nativeFn("remove", new Native() { public Object call(List<Object> a) {
                java.util.LinkedHashSet<String> s = new java.util.LinkedHashSet<String>();
                for (String x : n.attr("class").trim().split("\\s+")) if (x.length() > 0) s.add(x);
                for (Object x : a) s.remove(toStr(x));
                n.attrs.put("class", joinStr(s, " ")); n.classSet = null; result.domWrites++; return UNDEF; }}));
            o.put("toggle", nativeFn("toggle", new Native() { public Object call(List<Object> a) {
                java.util.LinkedHashSet<String> s = new java.util.LinkedHashSet<String>();
                for (String x : n.attr("class").trim().split("\\s+")) if (x.length() > 0) s.add(x);
                String k = a.isEmpty() ? "" : toStr(a.get(0));
                boolean had = s.contains(k);
                if (had) s.remove(k); else s.add(k);
                n.attrs.put("class", joinStr(s, " ")); n.classSet = null; result.domWrites++;
                return Boolean.valueOf(!had); }}));
            o.put("contains", nativeFn("contains", new Native() { public Object call(List<Object> a) {
                return Boolean.valueOf(!a.isEmpty() && n.hasClass(toStr(a.get(0)))); }}));
            return o;
        }
        static String joinStr(java.util.Collection<String> c, String sep) {
            StringBuilder b = new StringBuilder();
            for (String s : c) { if (b.length() > 0) b.append(sep); b.append(s); }
            return b.toString();
        }

        JNative nativeFn(String n, Native f) { return new JNative(n, f); }

        /* ---------- 求值 ---------- */
        Object eval(E e, Scope sc, Object thisVal) {
            if (e == null) return UNDEF;
            if (++steps > 400000) throw new JsThrow("脚本步数超限（40 万步），已中断以防卡死");
            if (e instanceof ELit) return ((ELit) e).v;
            if (e instanceof EThis) return thisVal == null ? rootRef() : thisVal;
            if (e instanceof EId) {
                String n = ((EId) e).n;
                Object v = sc.get(n);
                if (v != UNDEF) return v;
                // 全局 undefined 标识符回退
                return UNDEF;
            }
            if (e instanceof ESeq) {
                Object r = UNDEF; for (E x : ((ESeq) e).xs) r = eval(x, sc, thisVal); return r;
            }
            if (e instanceof EUnary) {
                EUnary u = (EUnary) e; String op = u.op;
                if (op.equals("typeof")) {
                    try { return typeof(eval(u.x, sc, thisVal)); }
                    catch (JsThrow jt) { return "undefined"; }
                }
                if (op.equals("void")) { eval(u.x, sc, thisVal); return UNDEF; }
                if (op.equals("delete")) return Boolean.TRUE;
                Object v = eval(u.x, sc, thisVal);
                if (op.equals("!")) return Boolean.valueOf(!toBool(v));
                if (op.equals("~")) return Double.valueOf(~((long) toNum(v)));
                if (op.equals("-")) return Double.valueOf(-toNum(v));
                if (op.equals("+")) return Double.valueOf(toNum(v));
                if (op.equals("++") || op.equals("--")) {
                    double nv = toNum(v) + (op.equals("++") ? 1 : -1);
                    Object r = Double.valueOf(nv);
                    assignTo(u.x, r, sc, thisVal);
                    return u.prefix ? r : v;
                }
                return UNDEF;
            }
            if (e instanceof EBin) {
                EBin b = (EBin) e;
                // 短路
                if (b.op.equals("&&")) { Object a = eval(b.a, sc, thisVal); return toBool(a) ? eval(b.b, sc, thisVal) : a; }
                if (b.op.equals("||")) { Object a = eval(b.a, sc, thisVal); return toBool(a) ? a : eval(b.b, sc, thisVal); }
                if (b.op.equals("??")) { Object a = eval(b.a, sc, thisVal); return (a == UNDEF || a == NULL) ? eval(b.b, sc, thisVal) : a; }
                Object a = eval(b.a, sc, thisVal), c = eval(b.b, sc, thisVal);
                return binary(b.op, a, c);
            }
            if (e instanceof ECond) {
                ECond q = (ECond) e;
                return toBool(eval(q.c, sc, thisVal)) ? eval(q.t, sc, thisVal) : eval(q.f, sc, thisVal);
            }
            if (e instanceof EAssign) {
                EAssign a = (EAssign) e;
                Object r = eval(a.r, sc, thisVal);
                if (!a.op.equals("=")) {
                    Object cur = eval(a.l, sc, thisVal);
                    r = binary(a.op.substring(0, a.op.length() - 1), cur, r);
                }
                assignTo(a.l, r, sc, thisVal);
                return r;
            }
            if (e instanceof EMember) {
                EMember m = (EMember) e;
                Object o = eval(m.obj, sc, thisVal);
                String k = m.computed ? toStr(eval(m.key, sc, thisVal)) : ((ELit) m.key).v.toString();
                return memberGet(o, k);
            }
            if (e instanceof ECall) {
                ECall c = (ECall) e;
                Object callee;
                Object thisArg = null;
                if (c.fn instanceof EMember) {
                    EMember m = (EMember) c.fn;
                    thisArg = eval(m.obj, sc, thisVal);
                    String k = m.computed ? toStr(eval(m.key, sc, thisVal)) : ((ELit) m.key).v.toString();
                    callee = memberGet(thisArg, k);
                } else callee = eval(c.fn, sc, thisVal);
                List<Object> args = new ArrayList<Object>();
                for (E x : c.args) args.add(eval(x, sc, thisVal));
                return invoke(callee, args, thisArg, c.isNew);
            }
            if (e instanceof EArr) {
                JArr a = new JArr(); for (E x : ((EArr) e).xs) a.items.add(eval(x, sc, thisVal)); return a;
            }
            if (e instanceof EObj) {
                EObj o = (EObj) e; JObj j = new JObj();
                for (int i = 0; i < o.ks.size(); i++) j.put(o.ks.get(i), eval(o.vs.get(i), sc, thisVal));
                return j;
            }
            if (e instanceof FnExpr) {
                return new JFn((FnExpr) e, sc);
            }
            return UNDEF;
        }

        Object memberGet(Object o, String k) {
            if (o == UNDEF || o == NULL) throw new JsThrow("无法读取 " + toStr(o) + " 的属性 " + k);
            if (o instanceof DomRef) {
                DomRef d = (DomRef) o;
                WwkBrowserKernel.Node n = d.node;
                Object g = d.get("__get_" + k);
                if (g instanceof JNative) return ((JNative) g).fn.call(new ArrayList<Object>());
                if (k.equals("children") || k.equals("childNodes")) {
                    JArr r = new JArr();
                    for (WwkBrowserKernel.Node c : n.kids)
                        if (k.equals("childNodes") || !c.tag.equals("#text")) r.items.add(ref(c));
                    return r;
                }
                if (k.equals("parentNode")) return n.parent == null ? NULL : ref(n.parent);
                if (k.equals("firstChild")) return n.kids.isEmpty() ? NULL : ref(n.kids.get(0));
                if (k.equals("lastChild")) return n.kids.isEmpty() ? NULL : ref(n.kids.get(n.kids.size() - 1));
                if (k.equals("nextSibling") || k.equals("previousSibling")) {
                    if (n.parent == null) return NULL;
                    int z = n.parent.kids.indexOf(n);
                    int t = z + (k.equals("nextSibling") ? 1 : -1);
                    return (t < 0 || t >= n.parent.kids.size()) ? NULL : ref(n.parent.kids.get(t));
                }
                if (k.equals("style")) return d.get("style");
                if (k.equals("classList")) return d.get("classList");
                if (k.equals("nodeName") || k.equals("tagName")) return d.get(k);
                if (k.equals("outerHTML") || k.equals("innerHTML")) return WwkBrowserKernel.inlineText(n);
                if (k.equals("dataset") || k.equals("attributes")) return new JObj();
                if (k.equals("length") && n.tag.equals("#text")) return Double.valueOf(n.text.length());
                if (n.attrs.containsKey(k)) return n.attr(k);
                Object v = d.get(k);
                return v == UNDEF ? "" : v;
            }
            if (o instanceof JArr) {
                JArr a = (JArr) o;
                if (k.equals("length")) return Double.valueOf(a.items.size());
                if (isIndex(k)) { int i = (int) Double.parseDouble(k); return (i >= 0 && i < a.items.size()) ? a.items.get(i) : UNDEF; }
                return arrayMethod(a, k);
            }
            if (o instanceof StyleObj) {
                StyleObj s = (StyleObj) o;
                Object v = s.get(k);
                return v == UNDEF ? styleOf(s.node, jsKeyToCss(k)) : v;
            }
            if (o instanceof JObj) {
                JObj j = (JObj) o;
                Object g = j.get("__get_" + k);
                if (g instanceof JNative) return ((JNative) g).fn.call(new ArrayList<Object>());
                if (k.equals("length") && j.cls.equals("String")) return Double.valueOf(toStr(o).length());
                return j.get(k);
            }
            if (o instanceof String) {
                String s = (String) o;
                if (k.equals("length")) return Double.valueOf(s.length());
                return stringMethod(s, k);
            }
            if (o instanceof Double || o instanceof Boolean) return UNDEF;
            return UNDEF;
        }
        static boolean isIndex(String k) {
            if (k.length() == 0) return false;
            for (int i = 0; i < k.length(); i++) if (!Character.isDigit(k.charAt(i))) return false;
            return true;
        }
        void memberSet(Object o, String k, Object v) {
            if (o instanceof DomRef) {
                DomRef d = (DomRef) o;
                Object s = d.get("__set_" + k);
                if (s instanceof JNative) {
                    List<Object> a = new ArrayList<Object>(); a.add(v);
                    ((JNative) s).fn.call(a); return;
                }
                WwkBrowserKernel.Node n = d.node;
                if (k.equals("onclick") || k.equals("onload")) {
                    if (v instanceof JNative) { result.listeners++; d.put(k, v); }
                    return;
                }
                if (k.equals("style") && v instanceof JObj) {
                    JObj st = (JObj) v;
                    for (Map.Entry<String, Object> en : st.props.entrySet())
                        if (!en.getKey().startsWith("__")) setStyle(n, en.getKey(), toStr(en.getValue()));
                    return;
                }
                n.attrs.put(k, toStr(v)); n.classSet = null; result.domWrites++; return;
            }
            if (o instanceof StyleObj) {
                StyleObj s = (StyleObj) o;
                s.put(k, v);
                s.env.setStyle(s.node, k, toStr(v));
                return;
            }
            if (o instanceof JArr && isIndex(k)) {
                JArr a = (JArr) o; int i = (int) Double.parseDouble(k);
                while (a.items.size() <= i) a.items.add(UNDEF);
                a.items.set(i, v); return;
            }
            if (o instanceof JObj) ((JObj) o).put(k, v);
        }
        void assignTo(E l, Object v, Scope sc, Object thisVal) {
            if (l instanceof EId) { sc.set(((EId) l).n, v); return; }
            if (l instanceof EMember) {
                EMember m = (EMember) l;
                Object o = eval(m.obj, sc, thisVal);
                String k = m.computed ? toStr(eval(m.key, sc, thisVal)) : ((ELit) m.key).v.toString();
                memberSet(o, k, v); return;
            }
        }

        Object invoke(Object f, final List<Object> args, final Object thisArg, boolean isNew) {
            if (f instanceof JNative) {
                try { return ((JNative) f).fn.call(args); }
                catch (JsThrow t) { throw t; }
                catch (Throwable t) { result.errors.add("调用 " + ((JNative) f).name + "：" + safe(t.getMessage())); return UNDEF; }
            }
            if (f instanceof JFn) {
                JFn fn = (JFn) f;
                Scope sc = new Scope(fn.closure);
                for (int i = 0; i < fn.ast.params.size(); i++)
                    sc.declare(fn.ast.params.get(i), i < args.size() ? args.get(i) : UNDEF);
                sc.declare("arguments", toJArr(args));
                sc.declare("this", thisArg == null ? rootRef() : thisArg);
                Flow fl = exec(fn.ast.body, sc, thisArg == null ? rootRef() : thisArg);
                return fl.kind == Flow.RETURN ? fl.value : UNDEF;
            }
            if (isNew && f instanceof JObj) return new JObj();
            result.errors.add("调用了不可执行的值：" + toStr(f));
            return UNDEF;
        }
        JArr toJArr(List<Object> a) { JArr r = new JArr(); r.items.addAll(a); return r; }

        Flow exec(Stmt s, Scope sc, Object thisVal) {
            if (s == null || ++steps > 400000) return Flow.normal();
            result.statements++;
            if (s instanceof SEmpty) return Flow.normal();
            if (s instanceof SBlock) {
                for (Stmt x : ((SBlock) s).xs) {
                    Flow f = exec(x, sc, thisVal);
                    if (f.kind != Flow.NORMAL) return f;
                }
                return Flow.normal();
            }
            if (s instanceof SVar) {
                SVar v = (SVar) s; sc.declare(v.n, v.init == null ? UNDEF : eval(v.init, sc, thisVal));
                return Flow.normal();
            }
            if (s instanceof SExpr) { eval(((SExpr) s).e, sc, thisVal); return Flow.normal(); }
            if (s instanceof SFunc) {
                SFunc f = (SFunc) s; sc.declare(f.f.name == null ? "anonymous" : f.f.name, new JFn(f.f, sc));
                return Flow.normal();
            }
            if (s instanceof SReturn) {
                Flow f = new Flow(); f.kind = Flow.RETURN;
                f.value = ((SReturn) s).e == null ? UNDEF : eval(((SReturn) s).e, sc, thisVal);
                return f;
            }
            if (s instanceof SFlow) {
                Flow f = new Flow(); f.kind = ((SFlow) s).kind.equals("break") ? Flow.BREAK : Flow.CONTINUE;
                return f;
            }
            if (s instanceof SThrow) throw new JsThrow(eval(((SThrow) s).e, sc, thisVal));
            if (s instanceof SIf) {
                SIf i = (SIf) s;
                Flow f = exec(toBool(eval(i.c, sc, thisVal)) ? i.t : i.f, sc, thisVal);
                return f;
            }
            if (s instanceof SWhile) {
                SWhile w = (SWhile) s;
                boolean first = true; int guard = 0;
                while ((w.doFirst && first) || toBool(eval(w.c, sc, thisVal))) {
                    first = false; if (++guard > 100000) break;
                    Flow f = exec(w.b, sc, thisVal);
                    if (f.kind == Flow.BREAK) break;
                    if (f.kind == Flow.RETURN || f.kind == Flow.THROW) return f;
                }
                return Flow.normal();
            }
            if (s instanceof SFor) {
                SFor f = (SFor) s;
                exec(f.init, sc, thisVal);
                int guard = 0;
                while (f.c == null || toBool(eval(f.c, sc, thisVal))) {
                    if (++guard > 100000) break;
                    Flow r = exec(f.b, sc, thisVal);
                    if (r.kind == Flow.BREAK) break;
                    if (r.kind == Flow.RETURN || r.kind == Flow.THROW) return r;
                    if (f.step != null) eval(f.step, sc, thisVal);
                }
                return Flow.normal();
            }
            if (s instanceof SForIn) {
                SForIn fi = (SForIn) s;
                Object o = eval(fi.obj, sc, thisVal);
                List<String> keys = new ArrayList<String>();
                if (o instanceof JArr) { JArr a = (JArr) o; for (int i = 0; i < a.items.size(); i++) keys.add(String.valueOf(i)); }
                else if (o instanceof JObj) keys.addAll(((JObj) o).props.keySet());
                else if (o instanceof String) { String x = (String) o; for (int i = 0; i < x.length(); i++) keys.add(String.valueOf(i)); }
                for (String k : keys) {
                    sc.set(fi.varName, k);
                    Flow r = exec(fi.b, sc, thisVal);
                    if (r.kind == Flow.BREAK) break;
                    if (r.kind == Flow.RETURN) return r;
                }
                return Flow.normal();
            }
            if (s instanceof STry) {
                STry t = (STry) s;
                try {
                    Flow r = exec(t.body, sc, thisVal);
                    if (t.fin != null) exec(t.fin, sc, thisVal);
                    return r;
                } catch (JsThrow jt) {
                    if (t.catchBody != null) {
                        Scope cs = new Scope(sc);
                        if (t.catchName != null) cs.declare(t.catchName, jt.val);
                        exec(t.catchBody, cs, thisVal);
                    } else result.errors.add("未捕获：" + safe(jt.getMessage()));
                    if (t.fin != null) exec(t.fin, sc, thisVal);
                    return Flow.normal();
                }
            }
            return Flow.normal();
        }

        /* ---------- 内置方法工厂 ---------- */
        Object arrayMethod(final JArr a, String k) {
            if (k.equals("push")) return nativeFn("push", new Native() { public Object call(List<Object> x) {
                for (Object o : x) a.items.add(o); result.domWrites += 0; return Double.valueOf(a.items.size()); }});
            if (k.equals("pop")) return nativeFn("pop", new Native() { public Object call(List<Object> x) {
                return a.items.isEmpty() ? UNDEF : a.items.remove(a.items.size() - 1); }});
            if (k.equals("shift")) return nativeFn("shift", new Native() { public Object call(List<Object> x) {
                return a.items.isEmpty() ? UNDEF : a.items.remove(0); }});
            if (k.equals("unshift")) return nativeFn("unshift", new Native() { public Object call(List<Object> x) {
                for (int i = x.size() - 1; i >= 0; i--) a.items.add(0, x.get(i)); return Double.valueOf(a.items.size()); }});
            if (k.equals("join")) return nativeFn("join", new Native() { public Object call(List<Object> x) {
                String sep = x.isEmpty() ? "," : toStr(x.get(0));
                StringBuilder b = new StringBuilder();
                for (int i = 0; i < a.items.size(); i++) { if (i > 0) b.append(sep); b.append(toStr(a.items.get(i))); }
                return b.toString(); }});
            if (k.equals("slice")) return nativeFn("slice", new Native() { public Object call(List<Object> x) {
                int s = x.isEmpty() ? 0 : (int) toNum(x.get(0));
                int e = x.size() < 2 ? a.items.size() : (int) toNum(x.get(1));
                JArr r = new JArr();
                for (int i = Math.max(0, s); i < Math.min(a.items.size(), e); i++) r.items.add(a.items.get(i));
                return r; }});
            if (k.equals("indexOf")) return nativeFn("indexOf", new Native() { public Object call(List<Object> x) {
                if (x.isEmpty()) return Double.valueOf(-1);
                for (int i = 0; i < a.items.size(); i++) if (eq(a.items.get(i), x.get(0))) return Double.valueOf(i);
                return Double.valueOf(-1); }});
            if (k.equals("includes")) return nativeFn("includes", new Native() { public Object call(List<Object> x) {
                if (x.isEmpty()) return Boolean.FALSE;
                for (Object o : a.items) if (eq(o, x.get(0))) return Boolean.TRUE;
                return Boolean.FALSE; }});
            if (k.equals("concat")) return nativeFn("concat", new Native() { public Object call(List<Object> x) {
                JArr r = new JArr(); r.items.addAll(a.items);
                for (Object o : x) if (o instanceof JArr) r.items.addAll(((JArr) o).items); else r.items.add(o);
                return r; }});
            if (k.equals("reverse")) return nativeFn("reverse", new Native() { public Object call(List<Object> x) {
                Collections.reverse(a.items); return a; }});
            if (k.equals("forEach") || k.equals("map")) {
                final boolean map = k.equals("map");
                return nativeFn(k, new Native() { public Object call(List<Object> x) {
                    JArr r = new JArr();
                    if (x.isEmpty()) return map ? r : UNDEF;
                    for (int i = 0; i < a.items.size(); i++) {
                        List<Object> aa = new ArrayList<Object>();
                        aa.add(a.items.get(i)); aa.add(Double.valueOf(i)); aa.add(a);
                        Object v = invoke(x.get(0), aa, a, false);
                        if (map) r.items.add(v);
                    }
                    return map ? r : UNDEF; }});
            }
            if (k.equals("filter")) return nativeFn("filter", new Native() { public Object call(List<Object> x) {
                JArr r = new JArr(); if (x.isEmpty()) return r;
                for (int i = 0; i < a.items.size(); i++) {
                    List<Object> aa = new ArrayList<Object>(); aa.add(a.items.get(i)); aa.add(Double.valueOf(i));
                    if (toBool(invoke(x.get(0), aa, a, false))) r.items.add(a.items.get(i));
                }
                return r; }});
            if (k.equals("toString") || k.equals("toLocaleString")) return nativeFn("toString", new Native() {
                public Object call(List<Object> x) {
                    StringBuilder b = new StringBuilder();
                    for (int i = 0; i < a.items.size(); i++) { if (i > 0) b.append(','); b.append(toStr(a.items.get(i))); }
                    return b.toString(); }});
            return UNDEF;
        }
        Object stringMethod(final String s, String k) {
            if (k.equals("charAt") || k.equals("at")) return nativeFn(k, new Native() { public Object call(List<Object> a) {
                int i = a.isEmpty() ? 0 : (int) toNum(a.get(0));
                return (i >= 0 && i < s.length()) ? String.valueOf(s.charAt(i)) : ""; }});
            if (k.equals("charCodeAt")) return nativeFn("charCodeAt", new Native() { public Object call(List<Object> a) {
                int i = a.isEmpty() ? 0 : (int) toNum(a.get(0));
                return Double.valueOf(i >= 0 && i < s.length() ? s.charAt(i) : Double.NaN); }});
            if (k.equals("indexOf") || k.equals("lastIndexOf")) {
                final boolean last = k.equals("lastIndexOf");
                return nativeFn(k, new Native() { public Object call(List<Object> a) {
                    if (a.isEmpty()) return Double.valueOf(-1);
                    return Double.valueOf(last ? s.lastIndexOf(toStr(a.get(0))) : s.indexOf(toStr(a.get(0)))); }});
            }
            if (k.equals("substring") || k.equals("slice")) return nativeFn(k, new Native() {
                public Object call(List<Object> a) {
                    int x = a.isEmpty() ? 0 : (int) toNum(a.get(0));
                    int y = a.size() < 2 ? s.length() : (int) toNum(a.get(1));
                    x = Math.max(0, Math.min(s.length(), x)); y = Math.max(0, Math.min(s.length(), y));
                    return x <= y ? s.substring(x, y) : s.substring(y, x); }});
            if (k.equals("substr")) return nativeFn("substr", new Native() { public Object call(List<Object> a) {
                int x = a.isEmpty() ? 0 : (int) toNum(a.get(0));
                int n = a.size() < 2 ? s.length() : (int) toNum(a.get(1));
                x = Math.max(0, Math.min(s.length(), x));
                return s.substring(x, Math.min(s.length(), x + Math.max(0, n))); }});
            if (k.equals("split")) return nativeFn("split", new Native() { public Object call(List<Object> a) {
                JArr r = new JArr(); String sep = a.isEmpty() ? "" : toStr(a.get(0));
                int lim = a.size() > 1 ? (int) toNum(a.get(1)) : -1;
                if (sep.length() == 0) { for (int i = 0; i < s.length() && (lim < 0 || i < lim); i++) r.items.add(String.valueOf(s.charAt(i))); }
                else {
                    String[] q = lim < 0 ? s.split(java.util.regex.Pattern.quote(sep), -1)
                                         : s.split(java.util.regex.Pattern.quote(sep), lim);
                    for (String x : q) r.items.add(x);
                }
                return r; }});
            if (k.equals("toUpperCase")) return nativeFn("toUpperCase", new Native() {
                public Object call(List<Object> a) { return s.toUpperCase(Locale.US); }});
            if (k.equals("toLowerCase")) return nativeFn("toLowerCase", new Native() {
                public Object call(List<Object> a) { return s.toLowerCase(Locale.US); }});
            if (k.equals("trim")) return nativeFn("trim", new Native() {
                public Object call(List<Object> a) { return s.trim(); }});
            if (k.equals("replace")) return nativeFn("replace", new Native() { public Object call(List<Object> a) {
                if (a.isEmpty()) return s;
                return s.replace(toStr(a.get(0)), a.size() > 1 ? toStr(a.get(1)) : "undefined"); }});
            if (k.equals("concat")) return nativeFn("concat", new Native() { public Object call(List<Object> a) {
                StringBuilder b = new StringBuilder(s); for (Object o : a) b.append(toStr(o)); return b.toString(); }});
            if (k.equals("includes") || k.equals("contains") || k.equals("startsWith") || k.equals("endsWith")) {
                final String op = k;
                return nativeFn(k, new Native() { public Object call(List<Object> a) {
                    String q = a.isEmpty() ? "" : toStr(a.get(0));
                    if (op.equals("startsWith")) return Boolean.valueOf(s.startsWith(q));
                    if (op.equals("endsWith")) return Boolean.valueOf(s.endsWith(q));
                    return Boolean.valueOf(s.contains(q)); }});
            }
            if (k.equals("match")) return nativeFn("match", new Native() { public Object call(List<Object> a) {
                return NULL; }});
            return UNDEF;
        }
    }

    /* ===================== 值转换与运算 ===================== */
    public static String toStr(Object v) {
        if (v == null || v == UNDEF) return "undefined";
        if (v == NULL) return "null";
        if (v instanceof String) return (String) v;
        if (v instanceof Boolean) return ((Boolean) v).booleanValue() ? "true" : "false";
        if (v instanceof Double) {
            double d = ((Double) v).doubleValue();
            if (Double.isNaN(d)) return "NaN";
            if (Double.isInfinite(d)) return d > 0 ? "Infinity" : "-Infinity";
            if (d == Math.floor(d) && Math.abs(d) < 1e15) return String.valueOf((long) d);
            return String.valueOf(d);
        }
        if (v instanceof JArr) {
            JArr a = (JArr) v; StringBuilder b = new StringBuilder();
            for (int i = 0; i < a.items.size(); i++) { if (i > 0) b.append(','); b.append(toStr(a.items.get(i))); }
            return b.toString();
        }
        if (v instanceof DomRef) return WwkBrowserKernel.inlineText(((DomRef) v).node);
        if (v instanceof JObj) return "[object " + ((JObj) v).cls + "]";
        return String.valueOf(v);
    }
    public static double toNum(Object v) {
        if (v == null || v == UNDEF) return Double.NaN;
        if (v == NULL) return 0;
        if (v instanceof Double) return ((Double) v).doubleValue();
        if (v instanceof Boolean) return ((Boolean) v).booleanValue() ? 1 : 0;
        if (v instanceof String) {
            String s = ((String) v).trim();
            if (s.length() == 0) return 0;
            try { return Double.parseDouble(s); } catch (Exception e) { return Double.NaN; }
        }
        if (v instanceof JArr) {
            JArr a = (JArr) v;
            if (a.items.isEmpty()) return 0;
            if (a.items.size() == 1) return toNum(a.items.get(0));
            return Double.NaN;
        }
        return Double.NaN;
    }
    public static boolean toBool(Object v) {
        if (v == null || v == UNDEF || v == NULL) return false;
        if (v instanceof Boolean) return ((Boolean) v).booleanValue();
        if (v instanceof Double) { double d = ((Double) v).doubleValue(); return d != 0 && !Double.isNaN(d); }
        if (v instanceof String) return ((String) v).length() > 0;
        return true;
    }
    static String typeof(Object v) {
        if (v == UNDEF) return "undefined";
        if (v == NULL) return "object";
        if (v instanceof String) return "string";
        if (v instanceof Double) return "number";
        if (v instanceof Boolean) return "boolean";
        if (v instanceof JFn || v instanceof JNative) return "function";
        if (v instanceof DomRef) return "object";
        return "object";
    }
    static boolean eq(Object a, Object b) {
        if (a == b) return true;
        if (a == UNDEF || a == NULL) return b == UNDEF || b == NULL;
        if (b == UNDEF || b == NULL) return false;
        if (a instanceof Double && b instanceof Double)
            return ((Double) a).doubleValue() == ((Double) b).doubleValue();
        if (a instanceof Double || b instanceof Double) return toNum(a) == toNum(b);
        if (a instanceof String && b instanceof Boolean) return toNum(a) == toNum(b);
        if (a instanceof Boolean && b instanceof String) return toNum(a) == toNum(b);
        if (a instanceof JObj && b instanceof JObj) return a == b;
        return toStr(a).equals(toStr(b));
    }
    static Object binary(String op, Object a, Object b) {
        if (op.equals("+")) {
            if (a instanceof String || b instanceof String) return toStr(a) + toStr(b);
            if (a instanceof DomRef || b instanceof DomRef) return toStr(a) + toStr(b);
            return Double.valueOf(toNum(a) + toNum(b));
        }
        double x = toNum(a), y = toNum(b);
        if (op.equals("-")) return Double.valueOf(x - y);
        if (op.equals("*")) return Double.valueOf(x * y);
        if (op.equals("/")) return Double.valueOf(y == 0 ? (x == 0 ? Double.NaN : x > 0 ? Double.POSITIVE_INFINITY : Double.NEGATIVE_INFINITY) : x / y);
        if (op.equals("%")) return Double.valueOf(y == 0 ? Double.NaN : x % y);
        if (op.equals("==") || op.equals("===")) return Boolean.valueOf(eq(a, b));
        if (op.equals("!=") || op.equals("!==")) return Boolean.valueOf(!eq(a, b));
        if (op.equals("<")) {
            if (a instanceof String && b instanceof String) return Boolean.valueOf(((String) a).compareTo((String) b) < 0);
            return Boolean.valueOf(x < y);
        }
        if (op.equals(">")) {
            if (a instanceof String && b instanceof String) return Boolean.valueOf(((String) a).compareTo((String) b) > 0);
            return Boolean.valueOf(x > y);
        }
        if (op.equals("<=")) return Boolean.valueOf(x <= y);
        if (op.equals(">=")) return Boolean.valueOf(x >= y);
        if (op.equals("&")) return Double.valueOf(((long) x) & ((long) y));
        if (op.equals("|")) return Double.valueOf(((long) x) | ((long) y));
        if (op.equals("^")) return Double.valueOf(((long) x) ^ ((long) y));
        if (op.equals("<<")) return Double.valueOf(((long) x) << ((int) y & 31));
        if (op.equals(">>")) return Double.valueOf(((long) x) >> ((int) y & 31));
        if (op.equals("in")) {
            if (b instanceof JObj) return Boolean.valueOf(((JObj) b).get(toStr(a)) != UNDEF);
            return Boolean.FALSE;
        }
        if (op.equals("instanceof")) return Boolean.FALSE;
        return UNDEF;
    }
    static String jsonStr(Object v) {
        if (v == UNDEF) return "null";
        if (v == NULL) return "null";
        if (v instanceof String) {
            StringBuilder b = new StringBuilder("\""); String s = (String) v;
            for (int i = 0; i < s.length(); i++) {
                char c = s.charAt(i);
                if (c == '"' || c == '\\') b.append('\\').append(c);
                else if (c == '\n') b.append("\\n");
                else if (c == '\r') b.append("\\r");
                else if (c == '\t') b.append("\\t");
                else if (c < 0x20) b.append(String.format("\\u%04x", (int) c));
                else b.append(c);
            }
            return b.append('"').toString();
        }
        if (v instanceof Boolean || v instanceof Double) return toStr(v);
        if (v instanceof JArr) {
            JArr a = (JArr) v; StringBuilder b = new StringBuilder("[");
            for (int i = 0; i < a.items.size(); i++) { if (i > 0) b.append(','); b.append(jsonStr(a.items.get(i))); }
            return b.append(']').toString();
        }
        if (v instanceof JObj) {
            JObj o = (JObj) v; StringBuilder b = new StringBuilder("{"); boolean first = true;
            for (Map.Entry<String, Object> e : o.props.entrySet()) {
                if (e.getKey().startsWith("__") || e.getValue() instanceof JNative || e.getValue() instanceof JFn) continue;
                if (!first) b.append(','); first = false;
                b.append(jsonStr(e.getKey())).append(':').append(jsonStr(e.getValue()));
            }
            return b.append('}').toString();
        }
        return jsonStr(toStr(v));
    }
    /** 极简 JSON 解析器（够用于配置 / 数据片段） */
    static final class JsonParser {
        final String s; int i = 0;
        JsonParser(String x) { s = x; }
        void ws() { while (i < s.length() && Character.isWhitespace(s.charAt(i))) i++; }
        Object value() {
            ws(); if (i >= s.length()) return UNDEF;
            char c = s.charAt(i);
            if (c == '{') { i++; JObj o = new JObj(); ws();
                while (i < s.length() && s.charAt(i) != '}') {
                    ws(); String k = value().toString(); ws(); if (i < s.length() && s.charAt(i) == ':') i++;
                    o.put(k, value()); ws(); if (i < s.length() && s.charAt(i) == ',') i++;
                } if (i < s.length()) i++; return o;
            }
            if (c == '[') { i++; JArr a = new JArr(); ws();
                while (i < s.length() && s.charAt(i) != ']') {
                    a.items.add(value()); ws(); if (i < s.length() && s.charAt(i) == ',') i++;
                } if (i < s.length()) i++; return a;
            }
            if (c == '"' || c == '\'') { char q = c; i++; StringBuilder b = new StringBuilder();
                while (i < s.length() && s.charAt(i) != q) {
                    char x = s.charAt(i++);
                    if (x == '\\' && i < s.length()) {
                        char e = s.charAt(i++);
                        if (e == 'n') b.append('\n'); else if (e == 't') b.append('\t');
                        else if (e == 'u' && i + 4 <= s.length()) { try { b.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); i += 4; } catch (Exception ex) {} }
                        else b.append(e);
                    } else b.append(x);
                } if (i < s.length()) i++; return b.toString();
            }
            if (s.startsWith("true", i)) { i += 4; return Boolean.TRUE; }
            if (s.startsWith("false", i)) { i += 5; return Boolean.FALSE; }
            if (s.startsWith("null", i)) { i += 4; return NULL; }
            int a = i; while (i < s.length() && "-+.eE0123456789".indexOf(s.charAt(i)) >= 0) i++;
            try { return Double.valueOf(Double.parseDouble(s.substring(a, i))); }
            catch (Exception e) { return UNDEF; }
        }
    }
    static String join(List<Object> a) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < a.size(); i++) { if (i > 0) b.append(' '); b.append(toStr(a.get(i))); }
        return b.toString();
    }

    /* ===================== 给 App / 基准用的入口 ===================== */
    static String hostOf(String u) {
        if (u == null) return "";
        try {
            String h = new java.net.URL(u).getHost();
            return h == null ? "" : h;
        } catch (Exception e) {
            String s = u;
            int p = s.indexOf("://"); if (p >= 0) s = s.substring(p + 3);
            int q = s.indexOf('/'); if (q > 0) s = s.substring(0, q);
            int c = s.indexOf(':'); if (c > 0) s = s.substring(0, c);
            return s;
        }
    }

    public static Result exec(String script, WwkBrowserKernel.Node domRoot, String url, int width) {
        return new Env(domRoot, url, width).run(script);
    }

    public static void main(String[] args) {
        String demo = ""
            + "var title = 'WWK JS 引擎';\n"
            + "function build(n){ var out=[]; for(var i=0;i<n;i++){ out.push('条目'+i+':'+Math.floor(i*1.5)); } return out; }\n"
            + "console.log(title, build(4).join(' | '));\n"
            + "var box = document.createElement('div'); box.id='jsbox'; box.className='card';\n"
            + "box.innerHTML = '<h2>脚本插入的标题</h2><p>由 &amp; 自研 JS 生成</p>';\n"
            + "document.body.appendChild(box);\n"
            + "document.getElementById('jsbox').style.display = 'block';\n"
            + "var q = document.querySelectorAll('p'); console.log('p 节点数', q.length);\n"
            + "console.log(JSON.stringify({ok:true, n:build(3).length, t:typeof title}));\n"
            + "var s='Hello,WWK'; console.log(s.split(',').reverse().join('-').toLowerCase());\n"
            + "console.log([1,2,3].map(function(x){return x*2;}).join(','));\n"
            + "var sum=0; for(var k in {a:1,b:2}){ sum+=1; } console.log('for-in',sum);\n";
        WwkBrowserKernel.Node root = WwkBrowserKernel.buildDom(
            WwkBrowserKernel.tokenize("<html><head><title>原页面</title></head><body><p id='orig'>原有段落</p></body></html>"));
        Result r = exec(demo, root, "https://example.com/", 60);
        System.out.println("=== WWK JS 子集引擎 ===");
        System.out.println("耗时 " + (r.nanos / 1000) + " us | 语句 " + r.statements
            + " | DOM 写入 " + r.domWrites + " | 监听 " + r.listeners);
        for (String l : r.logs) System.out.println("  > " + l);
        for (String e : r.errors) System.out.println("  ! " + e);
        WwkBrowserKernel.clearInline(root);
        System.out.println("--- 执行后 DOM 文本 ---");
        System.out.println("  " + WwkBrowserKernel.inlineText(root));
        WwkBrowserKernel.Node jsbox = null;
        for (WwkBrowserKernel.Node n : Env.allNodes(root, new ArrayList<WwkBrowserKernel.Node>()))
            if (n.id().equals("jsbox")) jsbox = n;
        System.out.println("  jsbox.style = " + (jsbox == null ? "缺失" : jsbox.attr("style")));
    }
}

