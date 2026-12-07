
package com.wanweiju.browser;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * 0.125：JS / HTML / CSS 轻量语法检查 —— 写错就报「第几行、怎么错了」。
 *
 * 用户原话：「JS 和 HTML 还有 CSS 写错了就会报错，具体报错比如哪行怎么错了」。
 *
 * 这是**纯 Java 词法 / 结构检查器**，不依赖 Android、不联网、不引第三方库，
 * JVM 与 ART 都能真跑。只报能确证的硬错：
 *   · 括号 () [] {} 没闭合 / 多了一个 / 闭合顺序反了
 *   · 字符串 ' " 没闭合、模板 ` 没闭合、/* 注释没关
 *   · HTML 标签没关、闭合顺序反、多了闭合标签、属性引号 / 标签 > 没闭合
 *   · CSS 花括号没闭合、{ 前缺选择器、声明缺冒号 / 缺属性名 / 缺值
 *   · HTML 里的 <script> / <style> 内容抽出来，按内嵌 JS / CSS 再查一遍，行号映射回整份
 *
 * 如实边界（写进每条报告）：不是 ESLint / 完整 parser / 浏览器编译器，
 * 不查变量未定义、不查运行时错误、不查 HTML5 语义、不查 CSS 属性值合法性、
 * 不查 JS 正则字面量内部、不查模板字符串 ${} 内部、不查 SCSS 嵌套语法；
 * 自动识别是特征打分，判错可手动指定类型。
 */
public final class CodeLint {
    private CodeLint() {}

    public static final String AUTO = "auto";
    public static final String JS = "js";
    public static final String HTML = "html";
    public static final String CSS = "css";
    public static final String TEXT = "text";

    public static final class Issue {
        public final int line, col;
        public final String rule, msg;
        public Issue(int line, int col, String rule, String msg) {
            this.line = line; this.col = col; this.rule = rule; this.msg = msg;
        }
        public String text() {
            return "✗ 第 " + line + " 行" + (col > 0 ? " 第 " + col + " 列" : "")
                    + " · " + rule + "：" + msg;
        }
    }

    public static final class Report {
        public String type = TEXT, detectedBy = "指定";
        public final List<Issue> issues = new ArrayList<Issue>();
        public int lines;
        public String text() {
            StringBuilder b = new StringBuilder();
            b.append("【语法检查】类型：").append(label(type))
             .append("（").append(detectedBy).append("） · 共 ").append(lines).append(" 行\n");
            if (issues.isEmpty()) {
                b.append("✔ 没发现括号 / 引号 / 注释 / 标签 / 声明方面的硬错。\n");
            } else {
                b.append("发现 ").append(issues.size()).append(" 处：\n");
                int n = 0;
                for (Issue i : issues) {
                    b.append(i.text()).append('\n');
                    if (++n >= 60) { b.append("…（只列前 60 处，其余 ").append(issues.size() - 60).append(" 处未列）\n"); break; }
                }
            }
            b.append("如实边界：这是轻量词法 / 结构检查，不是 ESLint / 完整语法解析器 / 浏览器编译器；"
                   + "不查变量未定义、运行时错误、HTML5 语义、CSS 属性值合法性、JS 正则字面量内部、"
                   + "模板字符串 ${} 内部与 SCSS 嵌套。没报错不等于代码一定能跑。");
            return b.toString();
        }
    }

    public static String label(String t) {
        if (JS.equals(t)) return "JavaScript";
        if (HTML.equals(t)) return "HTML";
        if (CSS.equals(t)) return "CSS";
        if (TEXT.equals(t)) return "纯文本";
        return t;
    }

    /** 按特征打分自动识别；判不准时返回 text，可手动指定。 */
    public static String detect(String src) {
        if (src == null || src.trim().length() == 0) return TEXT;
        String s = src.toLowerCase(Locale.US);
        int html = 0, js = 0, css = 0;
        if (s.contains("<!doctype")) html += 8;
        if (s.contains("<html")) html += 6;
        if (s.contains("<script")) html += 3;
        html += count(s, "</") * 2;
        Matcher tag = Pattern.compile("<[a-z][a-z0-9-]*[\\s/>]").matcher(s);
        while (tag.find()) html += 2;

        js += count(s, "function") * 3 + count(s, "=>") * 3
            + count(s, "var ") * 2 + count(s, "let ") * 2 + count(s, "const ") * 2
            + count(s, "console.") * 2 + count(s, "document.") * 2
            + count(s, "return ") + count(s, "if (") + count(s, "if(");

        Matcher decl = Pattern.compile("[a-z-]+\\s*:\\s*[^;{}]+;").matcher(s);
        while (decl.find()) css += 2;
        css += count(s, "@media") * 3 + count(s, "@keyframes") * 3;
        if (s.contains("{")) css += 1;
        if (s.contains("{") && s.contains(":") && s.contains(";")) css += 2;

        if (html >= 4 && html >= js && html >= css) return HTML;
        if (js == 0 && css == 0) return TEXT;
        return css > js ? CSS : JS;
    }

    private static int count(String s, String k) {
        int n = 0, i = 0;
        while ((i = s.indexOf(k, i)) >= 0) { n++; i += k.length(); }
        return n;
    }

    public static Report check(String src, String type) {
        String t = type == null ? AUTO : type.toLowerCase(Locale.US);
        Report r = new Report();
        if (src == null) src = "";
        r.lines = 1;
        for (int i = 0; i < src.length(); i++) if (src.charAt(i) == '\n') r.lines++;
        if (AUTO.equals(t)) { r.type = detect(src); r.detectedBy = "自动识别"; }
        else { r.type = t; r.detectedBy = "手动指定"; }

        if (JS.equals(r.type)) checkJs(src, r.issues, 0, "");
        else if (CSS.equals(r.type)) checkCss(src, r.issues, 0, "");
        else if (HTML.equals(r.type)) checkHtml(src, r.issues);
        // TEXT：只搜寻不报语法错
        return r;
    }

    /* ============================== JavaScript ============================== */

    private static final int S_NORMAL = 0, S_SQ = 1, S_DQ = 2, S_TPL = 3,
                             S_LINE_C = 4, S_BLOCK_C = 5;

    private static void checkJs(String src, List<Issue> out, int lineOffset, String prefix) {
        final String p = prefix == null ? "" : prefix;
        int line = 1 + lineOffset, col = 0, state = S_NORMAL;
        int strLine = 0, commentLine = 0;
        Deque<int[]> stack = new ArrayDeque<int[]>();  // {字符, 行, 列}
        char prev = 0;

        for (int i = 0; i < src.length(); i++) {
            char c = src.charAt(i);
            if (c == '\n') {
                if (state == S_SQ || state == S_DQ) {
                    out.add(new Issue(strLine, 0, "字符串没闭合",
                            p + "第 " + strLine + " 行的字符串引号到行尾都没配上（JS 的 ' / \" 字符串不能跨行，要换行请用 \\ 续行或模板 `）。"));
                    state = S_NORMAL;
                } else if (state == S_LINE_C) state = S_NORMAL;
                line++; col = 0; prev = 0;
                continue;
            }
            col++;
            switch (state) {
                case S_LINE_C: break;
                case S_BLOCK_C:
                    if (c == '*' && i + 1 < src.length() && src.charAt(i + 1) == '/') { state = S_NORMAL; i++; }
                    break;
                case S_SQ: case S_DQ:
                    if (c == '\\') { if (i + 1 < src.length()) i++; }
                    else if ((state == S_SQ && c == '\'') || (state == S_DQ && c == '"')) state = S_NORMAL;
                    break;
                case S_TPL:
                    if (c == '\\') { if (i + 1 < src.length()) i++; }
                    else if (c == '`') state = S_NORMAL;   // ${} 内部不校验，写进如实边界
                    break;
                default:
                    if (c == '/' && i + 1 < src.length()) {
                        char d = src.charAt(i + 1);
                        if (d == '/') { state = S_LINE_C; i++; continue; }
                        if (d == '*') { state = S_BLOCK_C; commentLine = line; i++; continue; }
                        if (isRegexStart(prev)) {   // 正则字面量：整段跳到行尾的 /
                            int j = i + 1; boolean esc = false;
                            while (j < src.length() && src.charAt(j) != '\n') {
                                char x = src.charAt(j);
                                if (esc) esc = false;
                                else if (x == '\\') esc = true;
                                else if (x == '/') break;
                                j++;
                            }
                            if (j < src.length() && src.charAt(j) == '/') {
                                // 跳过 flags
                                while (j + 1 < src.length() && Character.isLetter(src.charAt(j + 1))) j++;
                                col += j - i; i = j; prev = '/'; continue;
                            }
                        }
                    }
                    if (c == '\'') { state = S_SQ; strLine = line; }
                    else if (c == '"') { state = S_DQ; strLine = line; }
                    else if (c == '`') { state = S_TPL; strLine = line; }
                    else if (c == '(' || c == '[' || c == '{') stack.push(new int[]{c, line, col});
                    else if (c == ')' || c == ']' || c == '}') closeBracket(c, line, col, stack, out, p);
                    if (!Character.isWhitespace(c)) prev = c;
                    break;
            }
        }
        if (state == S_SQ || state == S_DQ)
            out.add(new Issue(strLine, 0, "字符串没闭合",
                    p + "第 " + strLine + " 行的字符串到文件结束都没配上引号。"));
        if (state == S_TPL)
            out.add(new Issue(strLine, 0, "模板字符串没闭合",
                    p + "第 " + strLine + " 行开的反引号 ` 到文件结束都没关。"));
        if (state == S_BLOCK_C)
            out.add(new Issue(commentLine, 0, "注释没闭合",
                    p + "第 " + commentLine + " 行开的 /* 到文件结束都没写 */。"));
        while (!stack.isEmpty()) {
            int[] o = stack.pop();
            out.add(new Issue(o[1], o[2], "括号没闭合",
                    p + "第 " + o[1] + " 行开的 '" + (char) o[0] + "' 到文件结束都没关上。"));
        }
        checkEmptyCondition(src, out, lineOffset, p);
    }

    private static boolean isRegexStart(char prev) {
        return prev == 0 || prev == '(' || prev == ',' || prev == '=' || prev == ':'
            || prev == '[' || prev == '!' || prev == '&' || prev == '|' || prev == '?'
            || prev == '{' || prev == '}' || prev == ';' || prev == '\n' || prev == '\r'
            || prev == '+' || prev == '*' || prev == '-';
    }

    private static void closeBracket(char c, int line, int col, Deque<int[]> stack,
                                     List<Issue> out, String prefix) {
        char want = c == ')' ? '(' : (c == ']' ? '[' : '{');
        if (stack.isEmpty()) {
            out.add(new Issue(line, col, "多了一个闭合括号",
                    prefix + "第 " + line + " 行遇到 '" + c + "'，前面没有对应的 '" + want + "'。"));
            return;
        }
        int[] top = stack.pop();
        if ((char) top[0] != want) {
            out.add(new Issue(line, col, "括号闭合顺序反了",
                    prefix + "第 " + line + " 行遇到 '" + c + "'，但最近没闭合的是第 " + top[1]
                    + " 行开的 '" + (char) top[0] + "' —— 得先关 '" + matching((char) top[0]) + "' 再关 '" + c + "'。"));
        }
    }
    private static char matching(char open) { return open == '(' ? ')' : (open == '[' ? ']' : '}'); }

    private static final Pattern EMPTY_COND =
            Pattern.compile("\\b(if|while|for|switch)\\s*\\(\\s*\\)");
    private static void checkEmptyCondition(String src, List<Issue> out, int lineOffset, String prefix) {
        String[] lines = src.split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            String ln = lines[i];
            int ci = ln.indexOf("//");
            if (ci >= 0) ln = ln.substring(0, ci);   // 行注释里的 if () 不算
            Matcher m = EMPTY_COND.matcher(ln);
            if (m.find())
                out.add(new Issue(i + 1 + lineOffset, m.start() + 1, "条件为空",
                        prefix + "第 " + (i + 1 + lineOffset) + " 行的 "
                        + m.group(1) + " () 圆括号里是空的，得填条件。"));
        }
    }

    /* ================================= HTML ================================= */

    private static final Set<String> VOID = new HashSet<String>(Arrays.asList(
            "area", "base", "br", "col", "embed", "hr", "img", "input", "link",
            "meta", "param", "source", "track", "wbr"));

    private static void checkHtml(String src, List<Issue> out) {
        int line = 1, i = 0;
        Deque<String[]> stack = new ArrayDeque<String[]>();  // {标签名, 行}
        while (i < src.length()) {
            char c = src.charAt(i);
            if (c == '\n') { line++; i++; continue; }
            if (c != '<') { i++; continue; }

            if (src.startsWith("<!--", i)) {
                int end = src.indexOf("-->", i + 4);
                if (end < 0) {
                    out.add(new Issue(line, 0, "注释没闭合", "第 " + line + " 行开的 <!-- 到文件结束都没写 -->。"));
                    return;
                }
                line += countNewlines(src, i, end + 3); i = end + 3; continue;
            }
            if (i + 1 < src.length() && (src.charAt(i + 1) == '!' || src.charAt(i + 1) == '?')) {
                int end = src.indexOf('>', i + 2);
                if (end < 0) { out.add(new Issue(line, 0, "声明没闭合", "第 " + line + " 行的 <!…> 没有 > 结束。")); return; }
                line += countNewlines(src, i, end + 1); i = end + 1; continue;
            }
            int startLine = line;
            int end = findTagEnd(src, i);
            if (end < 0) {
                String rest = src.substring(i);
                char q = 0;
                for (int k = 0; k < rest.length(); k++) {
                    char x = rest.charAt(k);
                    if (q == 0) { if (x == '\'' || x == '"') q = x; }
                    else if (x == q) q = 0;
                }
                if (q != 0) {
                    out.add(new Issue(startLine, 0, "属性引号没闭合",
                            "第 " + startLine + " 行开的 '<' 里属性引号 '" + q
                            + "' 到文件结束都没配上，所以这个标签也一直找不到 '>'。"));
                } else {
                    out.add(new Issue(startLine, 0, "标签没闭合",
                            "第 " + startLine + " 行开的 '<' 到文件结束都没有 '>'（标签没写完）。"));
                }
                return;
            }
            String tag = src.substring(i + 1, end).trim();   // 不含 < >
            line += countNewlines(src, i, end + 1);
            i = end + 1;

            if (tag.length() == 0) continue;
            boolean closing = tag.charAt(0) == '/';
            String body = closing ? tag.substring(1).trim() : tag;
            String name = tagName(body);
            if (name.length() == 0) continue;

            if (closing) {
                if (stack.isEmpty()) {
                    out.add(new Issue(startLine, 0, "多了一个闭合标签",
                            "第 " + startLine + " 行有个 </" + name + ">，前面没有对应的 <" + name + ">。"));
                } else {
                    String[] top = stack.peek();
                    if (top[0].equals(name)) {
                        stack.pop();
                    } else {
                        int idx = -1, k = 0;
                        for (String[] x : stack) { if (x[0].equals(name)) { idx = k; break; } k++; }
                        if (idx >= 0) {
                            out.add(new Issue(startLine, 0, "标签闭合顺序反了",
                                    "第 " + startLine + " 行的 </" + name + "> 关不掉第 " + top[1]
                                    + " 行开的 <" + top[0] + ">；栈里更深处有 <" + name
                                    + ">，按嵌套顺序得先关 </" + top[0] + "> 再关 </" + name + ">。"));
                            for (int j = 0; j <= idx && !stack.isEmpty(); j++) {
                                String[] z = stack.pop();
                                if (!z[0].equals(name))
                                    out.add(new Issue(parseInt(z[1]), 0, "标签没闭合",
                                            "第 " + z[1] + " 行开的 <" + z[0] + "> 在 </" + name
                                            + "> 之前都没写 </" + z[0] + ">。"));
                            }
                        } else {
                            out.add(new Issue(startLine, 0, "多了一个闭合标签",
                                    "第 " + startLine + " 行的 </" + name + "> 找不到对应的开始标签"
                                    + "（最近开着的是第 " + top[1] + " 行的 <" + top[0] + ">）。"));
                            stack.pop();  // 弹掉避免连锁误报
                        }
                    }
                }
                continue;
            }

            // 属性引号：标签体内 ' / " 必须成对
            if (!quotesBalanced(body, out, startLine)) { /* 已记错，继续 */ }
            boolean selfClose = body.endsWith("/") || body.endsWith("/ ");
            String low = name.toLowerCase(Locale.US);
            if (!selfClose && !VOID.contains(low)) {
                stack.push(new String[]{low, String.valueOf(startLine)});
                if (low.equals("script") || low.equals("style")) {
                    // 抽出内嵌内容，按内嵌 JS / CSS 再查一遍，行号映射回整份
                    String closeTag = "</" + low;
                    int close = indexOfIgnoreCase(src, closeTag, i);
                    int stop = close < 0 ? src.length() : close;
                    String inner = src.substring(i, stop);
                    if (inner.trim().length() > 0) {
                        int offset = line - 1;  // inner 第一行对应的整份行号
                        if (low.equals("script")) checkJs(inner, out, offset, "内嵌 <script> ");
                        else checkCss(inner, out, offset, "内嵌 <style> ");
                    }
                    if (close < 0) {
                        out.add(new Issue(startLine, 0, "内嵌块没闭合",
                                "第 " + startLine + " 行开的 <" + low + "> 到文件结束都没写 </" + low + ">。"));
                        return;
                    }
                    int closeEnd = src.indexOf('>', close);
                    if (closeEnd < 0) closeEnd = src.length() - 1;
                    line += countNewlines(src, i, closeEnd + 1);
                    i = closeEnd + 1;
                    if (!stack.isEmpty()) stack.pop();  // 内嵌标签自己闭合
                }
            }
        }
        while (!stack.isEmpty()) {
            String[] o = stack.pop();
            out.add(new Issue(parseInt(o[1]), 0, "标签没闭合",
                    "第 " + o[1] + " 行开的 <" + o[0] + "> 到文件结束都没写 </" + o[0] + ">。"));
        }
    }

    private static int findTagEnd(String s, int from) {
        char q = 0;
        for (int i = from + 1; i < s.length(); i++) {
            char c = s.charAt(i);
            if (q != 0) { if (c == q) q = 0; continue; }
            if (c == '\'' || c == '"') { q = c; continue; }
            if (c == '>') return i;
        }
        return -1;
    }
    private static String tagName(String body) {
        int n = 0;
        while (n < body.length() && (Character.isLetterOrDigit(body.charAt(n))
                || body.charAt(n) == '-' || body.charAt(n) == ':')) n++;
        return body.substring(0, n).toLowerCase(Locale.US);
    }
    private static boolean quotesBalanced(String body, List<Issue> out, int line) {
        char q = 0;
        for (int i = 0; i < body.length(); i++) {
            char c = body.charAt(i);
            if (q == 0) { if (c == '\'' || c == '"') q = c; }
            else if (c == q) q = 0;
        }
        if (q != 0) {
            out.add(new Issue(line, 0, "属性引号没闭合",
                    "第 " + line + " 行这个标签的属性引号 '" + q + "' 没配上（例如 href=\"… 少了后半个引号）。"));
            return false;
        }
        return true;
    }
    private static int indexOfIgnoreCase(String s, String k, int from) {
        return s.toLowerCase(Locale.US).indexOf(k.toLowerCase(Locale.US), from);
    }
    private static int countNewlines(String s, int from, int to) {
        int n = 0;
        for (int i = from; i < to && i < s.length(); i++) if (s.charAt(i) == '\n') n++;
        return n;
    }
    private static int parseInt(String s) { try { return Integer.parseInt(s); } catch (Exception e) { return 1; } }

    /* ================================== CSS ================================== */

    private static final class Frame { int startIdx, openLine; Frame(int s, int l) { startIdx = s; openLine = l; } }

    private static void checkCss(String src, List<Issue> out, int lineOffset, String prefix) {
        final String p = prefix == null ? "" : prefix;
        int line = 1 + lineOffset, col = 0, state = S_NORMAL;
        int strLine = 0, commentLine = 0;
        Deque<int[]> stack = new ArrayDeque<int[]>();
        Deque<Frame> frames = new ArrayDeque<Frame>();
        int lastBoundary = 0;

        for (int i = 0; i < src.length(); i++) {
            char c = src.charAt(i);
            if (c == '\n') { line++; col = 0; continue; }
            col++;
            if (state == S_BLOCK_C) {
                if (c == '*' && i + 1 < src.length() && src.charAt(i + 1) == '/') { state = S_NORMAL; i++; }
                continue;
            }
            if (state == S_SQ || state == S_DQ) {
                if (c == '\\') { if (i + 1 < src.length()) i++; }
                else if ((state == S_SQ && c == '\'') || (state == S_DQ && c == '"')) state = S_NORMAL;
                continue;
            }
            if (c == '/' && i + 1 < src.length() && src.charAt(i + 1) == '*') {
                state = S_BLOCK_C; commentLine = line; i++; continue;
            }
            if (c == '\'') { state = S_SQ; strLine = line; continue; }
            if (c == '"') { state = S_DQ; strLine = line; continue; }
            if (c == '{') {
                String sel = stripComments(src.substring(lastBoundary, i)).trim();
                if (sel.length() == 0)
                    out.add(new Issue(line, col, "缺选择器",
                            p + "第 " + line + " 行的 { 前面没有选择器（比如 body { 或 .box {）。"));
                stack.push(new int[]{c, line, col});
                frames.push(new Frame(i + 1, line));
                lastBoundary = i + 1;
            } else if (c == '}') {
                closeBracket(c, line, col, stack, out, p);
                if (!frames.isEmpty()) {
                    Frame fr = frames.pop();
                    String block = src.substring(fr.startIdx, i);
                    if (block.indexOf('{') < 0) checkDeclarations(block, fr.startIdx, src, lineOffset, out, p);
                }
                lastBoundary = i + 1;
            } else if (c == '(' || c == '[') stack.push(new int[]{c, line, col});
            else if (c == ')' || c == ']') closeBracket(c, line, col, stack, out, p);
            else if (c == ';') lastBoundary = i + 1;
        }
        if (state == S_BLOCK_C)
            out.add(new Issue(commentLine, 0, "注释没闭合",
                    p + "第 " + commentLine + " 行开的 /* 到文件结束都没写 */。"));
        if (state == S_SQ || state == S_DQ)
            out.add(new Issue(strLine, 0, "字符串没闭合",
                    p + "第 " + strLine + " 行的引号到文件结束都没配上。"));
        while (!stack.isEmpty()) {
            int[] o = stack.pop();
            out.add(new Issue(o[1], o[2], "括号没闭合",
                    p + "第 " + o[1] + " 行开的 '" + (char) o[0] + "' 到文件结束都没关上。"));
        }
    }

    /** 只切最外层分号：跳开引号与 url(...) 之类括号里的分号，避免 data: 误报。 */
    private static void checkDeclarations(String block, int blockAbsStart, String src,
                                          int lineOffset, List<Issue> out, String prefix) {
        int depth = 0, q = 0, segStart = 0;
        List<int[]> segs = new ArrayList<int[]>();  // {相对起, 相对止}
        for (int i = 0; i < block.length(); i++) {
            char c = block.charAt(i);
            if (q != 0) { if (c == q) q = 0; continue; }
            if (c == '\'' || c == '"') { q = c; continue; }
            if (c == '(' || c == '[') depth++;
            else if (c == ')' || c == ']') { if (depth > 0) depth--; }
            else if (c == ';' && depth == 0) { segs.add(new int[]{segStart, i}); segStart = i + 1; }
        }
        segs.add(new int[]{segStart, block.length()});
        for (int[] s : segs) {
            String d = stripComments(block.substring(s[0], s[1])).trim();
            if (d.length() == 0) continue;
            if (d.indexOf('{') >= 0 || d.indexOf('}') >= 0) continue;
            int abs = blockAbsStart + s[0];
            while (abs < src.length() && abs < blockAbsStart + s[1]
                   && Character.isWhitespace(src.charAt(abs))) abs++;
            int ln = 1 + lineOffset + countNewlines(src, 0, abs);
            int ci = d.indexOf(':');
            if (ci < 0) {
                out.add(new Issue(ln, 0, "声明缺冒号",
                        prefix + "第 " + ln + " 行的 '" + shortIt(d) + "' 像是条声明，但没写冒号（正确写法：属性: 值;）。"));
            } else if (ci == 0) {
                out.add(new Issue(ln, 0, "声明缺属性名",
                        prefix + "第 " + ln + " 行的声明 ':' 前面没有属性名。"));
            } else if (d.substring(ci + 1).trim().length() == 0) {
                out.add(new Issue(ln, 0, "声明缺值",
                        prefix + "第 " + ln + " 行的 '" + d.substring(0, ci).trim() + ":' 后面没有值。"));
            }
        }
    }
    private static String shortIt(String s) { return s.length() > 60 ? s.substring(0, 60) + "…" : s; }
    private static String stripComments(String s) {
        StringBuilder b = new StringBuilder();
        boolean in = false;
        for (int i = 0; i < s.length(); i++) {
            if (!in && i + 1 < s.length() && s.charAt(i) == '/' && s.charAt(i + 1) == '*') { in = true; i++; continue; }
            if (in && i + 1 < s.length() && s.charAt(i) == '*' && s.charAt(i + 1) == '/') { in = false; i++; continue; }
            if (!in) b.append(s.charAt(i));
        }
        return b.toString();
    }

    public static String note() {
        return "0.125：贴一段 JS / HTML / CSS，写错就报「第几行 · 什么错」——"
             + "括号 / 引号 / 注释闭合、HTML 标签配对与闭合顺序、CSS 花括号与声明冒号，"
             + "内嵌 <script> / <style> 也按内嵌行号映射再查一遍；自动识别类型，可手动指定。"
             + "如实：轻量词法 / 结构检查，不是 ESLint / 浏览器编译器，不查变量与运行时错误。";
    }
}

